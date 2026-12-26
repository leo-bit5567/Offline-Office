package org.example.officeshell

import android.annotation.SuppressLint
import android.util.Log
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.webkit.*
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.graphics.graphicsLayer
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

private const val CHANNEL = "AndroidDocChannel"
private val CSP = "default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; font-src 'self' data: blob:; connect-src 'self'; frame-src 'none'; child-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'; worker-src 'none'; media-src 'none'"
private fun policy(kind:OfficeKind)=if(kind==OfficeKind.PPTX) CSP.replace("script-src 'self';", "script-src 'self' 'wasm-unsafe-eval';").replace("worker-src 'none';", "worker-src 'self';") else CSP
private const val TAG="OfflineOfficeWeb"

class DocxController(private val view: WebView, private val kind:OfficeKind, private val status:(String)->Unit, private val changed:()->Unit={}) {
    private val protocol=WebEditorProtocol()
    var phase by mutableStateOf(WebEditorPhase.LOADING_MODULE); private set
    val ready get()=phase==WebEditorPhase.READY
    var detail by mutableStateOf("Loading the local ${kind.label} editor…"); private set
    private val token=UUID.randomUUID().toString()
    private var saveGeneration=0
    private var saveId:String?=null
    private var snapshotId:String?=null
    var awaitingSnapshot by mutableStateOf(false); private set
    private var snapshotDone:((Result<ByteArray>)->Unit)?=null
    var awaitingSave by mutableStateOf(false); private set
    var rendererGone by mutableStateOf(false); private set
    private val disposed=AtomicBoolean(false)
    private var polling=false
    private var xlsxDeadline:Runnable?=null
    private val xlsxHandler=if(kind==OfficeKind.XLSX)Handler(Looper.getMainLooper()) else null
    private fun update(message:String){phase=protocol.phase;detail=message;status(message);Log.i(TAG,"${kind.label} state=${phase.name}")}
    fun fail(code:String,message:String){if(!live()||!protocol.fail())return;awaitingSave=false;saveId=null;snapshotId?.let{finishSnapshot(it,Result.failure(IllegalStateException("Editor failed")))};Log.w(TAG,"${kind.label} failure=$code");update(message)}
    // startup signal may arrive before onPageFinished, or may be missed on older WebViews.
    fun onReady(){probeModule()}
    fun probeModule(){
        if(!live()||phase!=WebEditorPhase.LOADING_MODULE||polling)return
        polling=true
        view.evaluateJavascript("(function(){return location.origin==='${DocxPolicy.ORIGIN}' && typeof window.OfficeDoc==='object' && typeof window.OfficeDoc.open==='function' && typeof window.AndroidDocChannel==='object' && typeof window.AndroidDocChannel.postMessage==='function';})()") { result ->
            polling=false
            if(!live()||phase!=WebEditorPhase.LOADING_MODULE)return@evaluateJavascript
            if(result=="true"&&protocol.moduleAvailable()){
                update("Opening the ${kind.label} document…")
                // No document data crosses the evaluation callback. The nonce separates module boot from actual open completion.
                view.evaluateJavascript("(function(){const c=window.AndroidDocChannel;Promise.resolve().then(()=>window.OfficeDoc.open('${kind.documentUrl}')).then(()=>c.postMessage(JSON.stringify({type:'opened',token:'$token'}))).catch(()=>c.postMessage(JSON.stringify({type:'openFailed',token:'$token'})));return true;})()") { ack ->
                    if(live()&&phase==WebEditorPhase.OPENING_DOCUMENT&&ack!="true")fail("OPEN_EVAL","Could not start the local document reader. Retry opening the file.")
                }
            }else view.postDelayed({probeModule()},250)
        }
    }
    fun opened(received:String){if(!live()||received!=token||!protocol.documentOpened())return;update("Preparing the document view…");probeSurface()}
    fun openFailed(received:String){if(received==token)fail("OPEN_FAILED","This ${kind.label} could not be opened safely. Try another local file or retry.")}
    private fun xlsxNativeSize():XlsxNativeSurfaceSize? =
        if(view.isAttachedToWindow&&!view.isLayoutRequested)XlsxNativeSurfaceSize(view.measuredWidth,view.measuredHeight,view.width,view.height) else null
    private fun probeSurface(){
        if(!live()||phase!=WebEditorPhase.WAITING_FOR_SURFACE)return
        val selector=when(kind){OfficeKind.DOCX,OfficeKind.ODT->".docxedit-doc";OfficeKind.XLSX,OfficeKind.ODS->".sheetedit-grid";OfficeKind.PPTX->"#preview"}
        val observation=if(kind==OfficeKind.XLSX)protocol.beginXlsxSurfaceObservation() else null
        val issued=if(kind==OfficeKind.XLSX&&observation!=null)xlsxNativeSize() else null
        val probe=if(kind==OfficeKind.XLSX)XLSX_SURFACE_PROBE else "(function(){const e=document.querySelector('$selector');if(!e)return false;const r=e.getBoundingClientRect();return r.width>0&&r.height>0;})()"
        view.evaluateJavascript(probe) { result ->
            if(!live()||phase!=WebEditorPhase.WAITING_FOR_SURFACE)return@evaluateJavascript
            if(kind==OfficeKind.XLSX)protocol.observeXlsxSurfaceReply(observation,result,issued,if(result?.startsWith("\"ZERO_HEIGHT|")==true)xlsxNativeSize() else null)
            if(result=="true"&&protocol.surfaceVisible())update("${kind.label} ready. Save a separate copy when finished.") else view.postDelayed({probeSurface()},250)
        }
    }
    fun startDeadline(){view.postDelayed({if(live()&&!ready&&phase!=WebEditorPhase.FAILED){
        if(kind==OfficeKind.XLSX)protocol.xlsxZeroHeightLayout()?.let{Log.i(TAG,"XLSX zero_height_layout=$it")}
        fail("TIMEOUT",protocol.startupTimeoutMessage(kind.label))
    }},30_000)}
    // XLSX starts its original 30s startup budget before the first native pre-draw,
    // not when an as-yet unattached View eventually dispatches its queued work.
    fun startXlsxDeadline(startedAt:Long,onTimeout:()->Unit){
        check(kind==OfficeKind.XLSX&&xlsxDeadline==null)
        val task=Runnable{if(live()&&!ready&&phase!=WebEditorPhase.FAILED){
            onTimeout()
            protocol.xlsxZeroHeightLayout()?.let{Log.i(TAG,"XLSX zero_height_layout=$it")}
            fail("TIMEOUT",protocol.startupTimeoutMessage(kind.label))
        }}
        xlsxDeadline=task;checkNotNull(xlsxHandler).postAtTime(task,startedAt+30_000L)
    }
    fun requestSave(){if(snapshotId!=null){status("Finishing a local recovery checkpoint. Please wait a moment.");return};if(!ready||awaitingSave||!live())return;awaitingSave=true;val generation=++saveGeneration;val id=UUID.randomUUID().toString();saveId=id;view.postDelayed({if(live()&&awaitingSave&&generation==saveGeneration){awaitingSave=false;saveId=null;status("Save timed out. Your document is still open; retry Save copy.");Log.w(TAG,"${kind.label} save timeout")}},30_000)
        view.evaluateJavascript("(function(){Promise.resolve().then(()=>window.OfficeDoc.save('$id')).catch(()=>window.AndroidDocChannel.postMessage(JSON.stringify({type:'saveFailed',requestId:'$id'})));return true;})()") { ack -> if(live()&&awaitingSave&&ack!="true")saveFailed(id) }
    }
    fun acceptSave(id:String):Boolean{if(!ready||!awaitingSave||!live()||id!=saveId)return false;awaitingSave=false;saveId=null;return true}
    fun saveFailed(id:String){if(!live()||!awaitingSave||id!=saveId)return;awaitingSave=false;saveId=null;status("Could not prepare the copy. Your original is unchanged; retry Save copy.");Log.w(TAG,"${kind.label} save failed")}
    fun markDirty(){if(ready&&live())changed()}
    fun requestRecoverySnapshot(done:(Result<ByteArray>)->Unit){if(!ready||awaitingSave||snapshotId!=null||!live()){done(Result.failure(IllegalStateException("Editor busy or unavailable")));return};val id=UUID.randomUUID().toString();snapshotId=id;snapshotDone=done;awaitingSnapshot=true
        view.postDelayed({finishSnapshot(id,Result.failure(IllegalStateException("Snapshot timed out")))},30_000)
        view.evaluateJavascript("(function(){if(typeof window.OfficeDoc.snapshot!=='function')return false;window.OfficeDoc.snapshot('$id');return true;})()") { ack->if(ack!="true")finishSnapshot(id,Result.failure(IllegalStateException("Snapshot unavailable"))) }
    }
    private fun finishSnapshot(id:String,result:Result<ByteArray>){if(id!=snapshotId){result.getOrNull()?.fill(0);return};val callback=snapshotDone;snapshotId=null;snapshotDone=null;awaitingSnapshot=false;callback?.invoke(result)}
    fun snapshotReceived(id:String,data:String){if(id!=snapshotId||!live())return;finishSnapshot(id,runCatching{DocxPolicy.decodeSave(data)})}
    fun snapshotFailed(id:String){finishSnapshot(id,Result.failure(IllegalStateException("Snapshot failed")))}
    fun onError(){if(!ready)fail("MODULE_ERROR","Could not initialize the ${kind.label} editor. Retry or open another file.") else Log.w(TAG,"${kind.label} module reported an untagged error; pending operations require their own request ID")}
    fun rendererStopped(){fail("RENDERER_GONE","The editor stopped unexpectedly. Retry to reopen your unchanged original.");rendererGone=true;runCatching{(view.parent as? ViewGroup)?.removeView(view);view.destroy()}}
    fun close(){if(!disposed.compareAndSet(false,true))return;xlsxDeadline?.let{xlsxHandler?.removeCallbacks(it)};xlsxDeadline=null;protocol.close();phase=protocol.phase;awaitingSave=false;saveId=null;snapshotId?.let{finishSnapshot(it,Result.failure(IllegalStateException("Editor closed")))}
        runCatching{if(WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER))WebViewCompat.removeWebMessageListener(view,CHANNEL)}
        if(!rendererGone)runCatching{view.stopLoading();view.settings.javaScriptEnabled=false;view.clearHistory();view.removeAllViews();view.destroy()}
    }
    fun live() = !disposed.get()
}
private fun reply(mime:String,body:InputStream,status:Int=200,phrase:String="OK",kind:OfficeKind=OfficeKind.DOCX,length:Long?=null)=WebResourceResponse(mime,if(mime.startsWith("text/")||mime=="application/javascript")"UTF-8" else null,status,phrase,buildMap{put("Content-Security-Policy",policy(kind));put("Cache-Control","no-store");put("X-Content-Type-Options","nosniff");put("Referrer-Policy","no-referrer");if(length!=null)put("Content-Length",length.toString())},body)
private fun blocked()=reply("text/plain",ByteArrayInputStream(ByteArray(0)),403,"Forbidden")
private fun resourceClass(req:WebResourceRequest,kind:OfficeKind):String {
    val u=req.url
    return WebLocalResourcePolicy.classify(req.isForMainFrame,u.scheme,u.host,u.encodedPath,kind.assetFolder,kind.extension)
}
private fun rejectResource(req:WebResourceRequest,kind:OfficeKind,reason:String):WebResourceResponse {
    // Never log arbitrary URLs, document content, query values or file names.
    Log.w(TAG,"${kind.label} local request blocked reason=$reason route=${resourceClass(req,kind)}")
    return blocked()
}

private fun mime(path:String)=when(path.substringAfterLast('.').lowercase()){"html"->"text/html";"js","mjs"->"application/javascript";"css"->"text/css";"json"->"application/json";"svg"->"image/svg+xml";"png"->"image/png";"jpg","jpeg"->"image/jpeg";"webp"->"image/webp";"woff"->"font/woff";"woff2"->"font/woff2";"ttf"->"font/ttf";"wasm"->"application/wasm";else->"application/octet-stream"}
@SuppressLint("SetJavaScriptEnabled")
@Suppress("DEPRECATION")
@Composable
fun DocxEditor(session:WebDocumentSession,modifier:Modifier,onController:(DocxController?)->Unit,onMessage:(String)->Unit,onSave:(String)->Unit,onDirty:()->Unit={}){
    val ctx=LocalContext.current;val currentMessage by rememberUpdatedState(onMessage);val currentSave by rememberUpdatedState(onSave);val currentController by rememberUpdatedState(onController);val currentDirty by rememberUpdatedState(onDirty)
    val supported=remember{WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)}
    if(!supported){LaunchedEffect(session){currentMessage("Android System WebView is too old for safe local editing.")};Surface(modifier){Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.Center){Text("Editor unavailable",style=MaterialTheme.typography.titleLarge);Text("Update Android System WebView, then reopen the document. Your original file is unchanged.")}};return}
    val providerVersion=remember{WebViewCompat.getCurrentWebViewPackage(ctx)?.versionName}
    if(session.kind==OfficeKind.PPTX&&!DeckProviderCompatibility.supportsStrictWasm(providerVersion)){
        LaunchedEffect(session){Log.w(TAG,"PPTX provider incompatible version=${providerVersion?:"unknown"}");currentMessage("PPTX preview requires Android System WebView 97 or later.")}
        Surface(modifier){Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.Center){Text("PowerPoint preview unavailable",style=MaterialTheme.typography.titleLarge);Spacer(Modifier.height(8.dp));Text("Update Android System WebView (or your device’s WebView provider), then reopen the presentation. Your original file is unchanged.")}};return
    }
    var attempt by remember(session){mutableIntStateOf(0)}
    key(session,attempt){
        val view=remember{WebView(ctx)};val controller=remember{DocxController(view,session.kind,{currentMessage(it)},{currentDirty()})}
        val xlsxHost=remember(view){if(session.kind==OfficeKind.XLSX)XlsxNativeWebHost(ctx,view) else null}
        DisposableEffect(view){
            val web=view
            var xlsxNavigationStarted=false
            fun configure(){try{
                val pkg=WebViewCompat.getCurrentWebViewPackage(ctx);Log.i(TAG,"${session.kind.label} WebView version=${pkg?.versionName?:"unknown"}")
                web.settings.apply{javaScriptEnabled=true;allowFileAccess=false;allowContentAccess=false;allowFileAccessFromFileURLs=false;allowUniversalAccessFromFileURLs=false;javaScriptCanOpenWindowsAutomatically=false;setSupportMultipleWindows(false);blockNetworkLoads=true;mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW;domStorageEnabled=false;databaseEnabled=false;cacheMode=WebSettings.LOAD_NO_CACHE;mediaPlaybackRequiresUserGesture=true}
                CookieManager.getInstance().setAcceptThirdPartyCookies(web,false)
                ServiceWorkerController.getInstance().apply{serviceWorkerWebSettings.apply{blockNetworkLoads=true;allowFileAccess=false;allowContentAccess=false};setServiceWorkerClient(object:ServiceWorkerClient(){override fun shouldInterceptRequest(request:WebResourceRequest)=blocked()})}
                web.webChromeClient=object:WebChromeClient(){override fun onConsoleMessage(message:ConsoleMessage):Boolean{if(message.messageLevel()==ConsoleMessage.MessageLevel.ERROR)Log.w(TAG,"${session.kind.label} script console error (content omitted)");return true}}
                web.webViewClient=object:WebViewClient(){
                    override fun shouldOverrideUrlLoading(v:WebView,req:WebResourceRequest)=true
                    override fun shouldInterceptRequest(v:WebView,req:WebResourceRequest):WebResourceResponse{
                        if(!controller.live())return rejectResource(req,session.kind,"disposed");if(req.method!="GET")return rejectResource(req,session.kind,"method");val url=req.url
                        if(url.scheme!="https"||url.host!="appassets.androidplatform.net"||url.port !in setOf(-1,443)||url.userInfo!=null||url.query!=null||url.fragment!=null)return rejectResource(req,session.kind,"origin_or_components")
                        if(req.isForMainFrame&&url.encodedPath!="/assets/${session.kind.assetFolder}/index.html")return rejectResource(req,session.kind,"main_frame_path")
                        if(url.encodedPath=="/document/current.${session.kind.extension}"&&!req.isForMainFrame)return try{Log.i(TAG,"${session.kind.label} staged document response");reply(session.kind.mime,session.staged.inputStream(),kind=session.kind,length=session.staged.length())}catch(_:Exception){web.post{controller.fail("STAGED_READ","The local file could not be read. Retry opening it.")};blocked()}
                        val path=DocxPolicy.assetPath(url.encodedPath,session.kind)?:return rejectResource(req,session.kind,"path")
                        return try{Log.d(TAG,"${session.kind.label} local resource ${path.substringAfterLast('.')}");reply(mime(path),ctx.assets.open(path),kind=session.kind)}catch(_:Exception){if(path.endsWith(".js")||path.endsWith(".html")||path.endsWith(".css")||path.endsWith(".br")||path.endsWith(".wasm"))web.post{if(!controller.ready)controller.fail("ASSET_MISSING","An editor resource is missing. Retry; if it persists, update the app.") else Log.w(TAG,"${session.kind.label} optional local asset unavailable") };blocked()}
                    }
                    override fun onPageFinished(v:WebView,url:String){if(controller.live()&&(xlsxHost==null||xlsxNavigationStarted))controller.probeModule()}
                    override fun onReceivedError(v:WebView,req:WebResourceRequest,error:WebResourceError){if(!controller.live())return;val route=resourceClass(req,session.kind);Log.w(TAG,"${session.kind.label} resource load error route=$route code=${error.errorCode}");if(req.isForMainFrame||(!controller.ready&&WebLocalResourcePolicy.isRequired(route)))controller.fail(if(req.isForMainFrame)"MAIN_LOAD_${error.errorCode}" else "LOCAL_LOAD_${error.errorCode}","Could not load the local editor or document. Retry opening it.")}
                    override fun onReceivedHttpError(v:WebView,req:WebResourceRequest,response:WebResourceResponse){if(!controller.live())return;val route=resourceClass(req,session.kind);Log.w(TAG,"${session.kind.label} resource HTTP route=$route status=${response.statusCode}");if(req.isForMainFrame||(!controller.ready&&WebLocalResourcePolicy.isRequired(route)))controller.fail("LOCAL_HTTP_${response.statusCode}","Could not load a local editor resource. Retry opening it.")}
                    override fun onRenderProcessGone(v:WebView,detail:RenderProcessGoneDetail):Boolean{controller.rendererStopped();return true}
                }
                WebViewCompat.addWebMessageListener(web,CHANNEL,setOf(DocxPolicy.ORIGIN)){_,message,origin,mainFrame,_->
                    if(!controller.live()||(xlsxHost!=null&&!xlsxNavigationStarted)||!mainFrame||origin.scheme!="https"||origin.host!="appassets.androidplatform.net"||origin.port !in setOf(-1,443))return@addWebMessageListener
                    val raw=message.data?:return@addWebMessageListener
                    if(raw.length>((DocxPolicy.MAX_BYTES+2)/3)*4+1024){controller.onError();currentMessage("The document exceeds the safe save limit.");return@addWebMessageListener}
                    try{val obj=JSONObject(raw);when(obj.optString("type")){"ready"->controller.onReady();"opened"->controller.opened(obj.optString("token"));"openFailed"->controller.openFailed(obj.optString("token"));"error"->controller.onError();"saveFailed"->controller.saveFailed(obj.optString("requestId"));"saveBase64"->if(controller.acceptSave(obj.optString("requestId")))currentSave(obj.getString("base64"));"dirty"->controller.markDirty();"snapshot"->controller.snapshotReceived(obj.optString("requestId"),obj.getString("base64"));"snapshotFailed"->controller.snapshotFailed(obj.optString("requestId"))}}catch(_:Exception){controller.onError()}
                }
                currentController(controller)
                if(!session.staged.isFile||session.staged.length()<=0)controller.fail("STAGED_MISSING","The local document is missing. Reopen it from your files.") else {
                    if(xlsxHost==null){controller.startDeadline();web.post{if(controller.live())web.loadUrl(session.kind.indexUrl)}}
                }
            }catch(_:Exception){controller.fail("WEBVIEW_SETUP","The local editor could not start. Retry or update Android System WebView.")}}
            if(xlsxHost!=null){
                val startedAt=SystemClock.uptimeMillis()
                controller.startXlsxDeadline(startedAt){xlsxHost.cancelPendingStart()}
                xlsxHost.arm(startedAt,configure={
                    if(controller.live()&&controller.phase==WebEditorPhase.LOADING_MODULE)configure()
                    controller.live()&&controller.phase==WebEditorPhase.LOADING_MODULE
                },start={
                    if(controller.live()&&controller.phase==WebEditorPhase.LOADING_MODULE){
                        try{xlsxNavigationStarted=true;web.loadUrl(session.kind.indexUrl)}
                        catch(_:Exception){controller.fail("WEBVIEW_SETUP","The local editor could not start. Retry or update Android System WebView.")}
                    }
                })
            }else configure()
            onDispose{xlsxHost?.closeHost();controller.close();currentController(null)}
        }
        Box(modifier){
            if(!controller.rendererGone&&xlsxHost!=null)AndroidView(factory={xlsxHost},modifier=Modifier.fillMaxSize(),update={it.setInteractive(controller.ready)})
            else if(!controller.rendererGone)AndroidView(factory={view},modifier=Modifier.fillMaxSize().graphicsLayer{alpha=if(controller.ready)1f else 0f},update={it.importantForAccessibility=if(controller.ready)View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS})
            if(xlsxHost!=null&&!controller.ready&&controller.phase!=WebEditorPhase.FAILED)
                Surface(Modifier.align(Alignment.TopCenter).padding(8.dp),shape=MaterialTheme.shapes.medium,tonalElevation=4.dp){
                    Row(Modifier.padding(12.dp).semantics{liveRegion=LiveRegionMode.Polite},verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                        CircularProgressIndicator(Modifier.size(24.dp))
                        Column{Text("Opening XLSX",style=MaterialTheme.typography.titleMedium);Text(controller.detail)}
                    }
                }
            else if(!controller.ready)Surface(Modifier.fillMaxSize()){Column(Modifier.fillMaxSize().padding(24.dp).semantics{liveRegion=LiveRegionMode.Polite},verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){if(controller.phase!=WebEditorPhase.FAILED)CircularProgressIndicator();Spacer(Modifier.height(16.dp));Text(if(controller.phase==WebEditorPhase.FAILED)"Unable to open document" else "Opening ${session.kind.label}",style=MaterialTheme.typography.titleLarge);Spacer(Modifier.height(8.dp));Text(controller.detail);if(controller.phase==WebEditorPhase.FAILED){Spacer(Modifier.height(12.dp));Button(onClick={attempt++}){Text("Retry")}}}}
        }
    }
}
