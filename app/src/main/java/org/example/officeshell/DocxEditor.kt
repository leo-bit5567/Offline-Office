package org.example.officeshell

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.util.Log
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

private const val CHANNEL = "AndroidDocChannel"
private val CSP = "default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; font-src 'self' data: blob:; connect-src 'self'; frame-src 'none'; child-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'; worker-src 'none'; media-src 'none'"
private fun policy(kind:OfficeKind)=if(kind==OfficeKind.PPTX) CSP.replace("script-src 'self';", "script-src 'self' 'wasm-unsafe-eval';").replace("worker-src 'none';", "worker-src 'self';") else CSP
private const val TAG="OfflineOfficeWeb"
internal fun officeLowRam(context:Context)=context.getSystemService(ActivityManager::class.java)?.isLowRamDevice!=false

class DocxController(private val view: WebView, private val kind:OfficeKind, private val status:(String)->Unit, private val changed:()->Unit={}, private val byteLimit:Int=DocxPolicy.maxBytes(kind), private val staged:java.io.File?=null) {
    private val protocol=WebEditorProtocol()
    private val officeTransfer=OfficeTransfer(byteLimit)
    var phase by mutableStateOf(WebEditorPhase.LOADING_MODULE); private set
    val ready get()=phase==WebEditorPhase.READY
    var detail by mutableStateOf("Loading the local ${kind.label} editor…"); private set
    private var token=UUID.randomUUID().toString()
    private var fallbackStarted=false
    private val openScope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private var docxDeadline:Runnable?=null
    private val docxHandler=if(kind==OfficeKind.DOCX)Handler(Looper.getMainLooper()) else null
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
    private fun update(message:String){phase=protocol.phase;detail=message;status(message);OfficeDiagnostics.webState(kind,phase);Log.i(TAG,"${kind.label} state=${phase.name}")}
    fun fail(code:String,message:String){if(!live()||!protocol.fail())return;openScope.cancel();OfficeDiagnostics.webFailure(kind,code);officeTransfer.abort();awaitingSave=false;saveId=null;snapshotId?.let{finishSnapshot(it,Result.failure(IllegalStateException("Editor failed")))};Log.w(TAG,"${kind.label} failure=$code");update(message)}
    // startup signal may arrive before onPageFinished, or may be missed on older WebViews.
    fun onReady(){probeModule()}
    fun probeModule(){
        if(!live()||phase!=WebEditorPhase.LOADING_MODULE||polling)return
        polling=true
        try{view.evaluateJavascript("(function(){return location.origin==='${DocxPolicy.ORIGIN}' && typeof window.OfficeDoc==='object' && typeof window.OfficeDoc.open==='function' && typeof window.AndroidDocChannel==='object' && typeof window.AndroidDocChannel.postMessage==='function' && (typeof window.OfficeDoc.bindNative!=='function'||window.OfficeDoc.bindNative()===true);})()") { result ->
            polling=false
            if(!live()||phase!=WebEditorPhase.LOADING_MODULE)return@evaluateJavascript
            if(result=="true"&&protocol.moduleAvailable()){
                update("Opening the ${kind.label} document…")
                val id=token
                try{view.evaluateJavascript("(function(){const c=window.AndroidDocChannel,o=window.OfficeDoc;Promise.resolve().then(()=>o.open('${kind.documentUrl}',$byteLimit)).then(()=>c.postMessage(JSON.stringify({type:'opened',token:'$id'}))).catch(e=>{let reason='OPEN_FAILED';try{if(typeof o.openFailureCode==='function')reason=o.openFailureCode(e)}catch(_){}c.postMessage(JSON.stringify({type:'openFailed',token:'$id',reason:reason}));});return true;})()") { ack ->
                    if(live()&&phase==WebEditorPhase.OPENING_DOCUMENT&&id==token&&ack!="true")fail("OPEN_EVAL","Could not start the local document reader. Retry opening the file.")
                }}catch(_:Exception){fail("OPEN_EVAL","Could not start the local document reader. Retry opening the file.")}
            }else view.postDelayed({probeModule()},250)
        }}catch(_:Exception){polling=false;fail("MODULE_PROBE","The local WebView did not return an editor startup check. Retry. (MODULE_PROBE)")}
    }
    fun opened(received:String){if(!live()||received!=token||!protocol.documentOpened())return;update("Preparing the document view…");probeSurface()}
    fun openFailed(received:String,rawReason:String="OPEN_FAILED"){
        if(!live()||phase!=WebEditorPhase.OPENING_DOCUMENT||received!=token)return
        val failure=OfficeOpenFailure.parse(rawReason)
        // Only a concrete local read-transport failure can use the existing
        // private bytes through the alternate 96 KiB acknowledged route.
        // ZIP, validation, encoding, mount and policy failures never retry.
        if(DocxPolicy.chunked(kind)&&failure.fallback&&!fallbackStarted&&staged!=null){
            fallbackStarted=true
            token=UUID.randomUUID().toString()
            val id=token
            OfficeDiagnostics.webFailure(kind,failure.name)
            // The protocol remains OPENING_DOCUMENT. Do not emit a duplicate
            // state transition (strict readiness observers require one each).
            detail="Retrying the private local reader…";status(detail)
            Log.i(TAG,"${kind.label} local reader fallback")
            openScope.launch {
                try {
                    val transportAvailable=withContext(Dispatchers.Main.immediate){
                        openAck(id,"(typeof window.OfficeDoc.openStart==='function' && typeof window.OfficeDoc.openChunk==='function' && typeof window.OfficeDoc.openEnd==='function')")
                    }
                    if(!transportAvailable){
                        withContext(Dispatchers.Main.immediate){
                            if(live()&&phase==WebEditorPhase.OPENING_DOCUMENT&&token==id)
                                fail("OPEN_PROTOCOL",OfficeOpenFailure.OPEN_PROTOCOL.message(kind.label))
                        }
                        return@launch
                    }
                    OfficeOpenPump.send(staged,byteLimit,id){expression->
                        withContext(Dispatchers.Main.immediate){openAck(id,expression)}
                    }
                }catch(e:kotlinx.coroutines.CancellationException){throw e}
                catch(_:Exception){withContext(Dispatchers.Main.immediate){
                    if(live()&&phase==WebEditorPhase.OPENING_DOCUMENT&&token==id)
                        fail("OPEN_TRANSFER",OfficeOpenFailure.OPEN_TRANSFER.message(kind.label))
                }}
                catch(_:OutOfMemoryError){withContext(Dispatchers.Main.immediate){
                    if(live()&&phase==WebEditorPhase.OPENING_DOCUMENT&&token==id)
                        fail("OPEN_LIMIT",OfficeOpenFailure.OPEN_LIMIT.message(kind.label))
                }}
            }
        }else fail(failure.name,failure.message(kind.label))
    }
    private suspend fun openAck(id:String,expression:String):Boolean=suspendCancellableCoroutine{reply->
        if(!live()||phase!=WebEditorPhase.OPENING_DOCUMENT||id!=token){reply.resume(false);return@suspendCancellableCoroutine}
        try{
            view.evaluateJavascript("(function(){try{return location.origin==='${DocxPolicy.ORIGIN}' && $expression === true}catch(_){return false}})()"){result->
                if(reply.isActive)reply.resume(result=="true"&&live()&&token==id)
            }
        }catch(_:Exception){if(reply.isActive)reply.resume(false)}
    }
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
    fun startDocxDeadline(startedAt:Long,onTimeout:()->Unit){
        check(kind==OfficeKind.DOCX&&docxDeadline==null)
        val task=Runnable{
            if(live()&&!ready&&phase!=WebEditorPhase.FAILED){
                onTimeout()
                fail("TIMEOUT",protocol.startupTimeoutMessage(kind.label))
            }
        }
        docxDeadline=task
        checkNotNull(docxHandler).postAtTime(task,startedAt+30_000L)
    }
    fun requestSave(){if(snapshotId!=null){status("Finishing a local recovery checkpoint. Please wait a moment.");return};if(!ready||awaitingSave||!live())return;awaitingSave=true;val generation=++saveGeneration;val id=UUID.randomUUID().toString();saveId=id;view.postDelayed({if(live()&&awaitingSave&&generation==saveGeneration){officeTransfer.abort(id);awaitingSave=false;saveId=null;status("Save timed out. Your document is still open; retry Save copy.");Log.w(TAG,"${kind.label} save timeout")}},30_000)
        view.evaluateJavascript("(function(){Promise.resolve().then(()=>window.OfficeDoc.save('$id',true)).catch(()=>window.AndroidDocChannel.postMessage(JSON.stringify({type:'saveFailed',requestId:'$id'})));return true;})()") { ack -> if(live()&&awaitingSave&&ack!="true")saveFailed(id) }
    }
    fun acceptSave(id:String):Boolean{if(!ready||!awaitingSave||!live()||id!=saveId)return false;officeTransfer.abort(id);awaitingSave=false;saveId=null;return true}
    fun saveFailed(id:String){if(!live()||!awaitingSave||id!=saveId)return;officeTransfer.abort(id);awaitingSave=false;saveId=null;status("Could not prepare the copy. Your original is unchanged; retry Save copy.");Log.w(TAG,"${kind.label} save failed")}
    fun markDirty(){if(ready&&live())changed()}
    fun requestRecoverySnapshot(done:(Result<ByteArray>)->Unit){if(!ready||awaitingSave||snapshotId!=null||!live()){done(Result.failure(IllegalStateException("Editor busy or unavailable")));return};val id=UUID.randomUUID().toString();snapshotId=id;snapshotDone=done;awaitingSnapshot=true
        view.postDelayed({finishSnapshot(id,Result.failure(IllegalStateException("Snapshot timed out")))},30_000)
        view.evaluateJavascript("(function(){if(typeof window.OfficeDoc.snapshot!=='function')return false;window.OfficeDoc.snapshot('$id',true);return true;})()") { ack->if(ack!="true")finishSnapshot(id,Result.failure(IllegalStateException("Snapshot unavailable"))) }
    }
    private fun finishSnapshot(id:String,result:Result<ByteArray>){if(id!=snapshotId){result.getOrNull()?.fill(0);return};officeTransfer.abort(id);val callback=snapshotDone;snapshotId=null;snapshotDone=null;awaitingSnapshot=false;callback?.invoke(result)}
    fun snapshotReceived(id:String,data:String){if(id!=snapshotId||!live())return;finishSnapshot(id,runCatching{check(!DocxPolicy.chunked(kind)&&!officeTransfer.active(id));DocxPolicy.decodeSave(data)})}
    // Native authorizes the operation and ID before allocation, never a web
    // supplied arbitrary transfer. Stale messages cannot abort a new owner.
    private fun operation(id:String):String?=when {
        !ready||!live()->null
        id==snapshotId->"snapshot"
        id==saveId&&awaitingSave->"save"
        else->null
    }
    fun transfer(obj:JSONObject,ack:(String)->Unit,onSave:(ByteArray)->Unit){
        val id=obj.optString("requestId");val requested=operation(id)?:return
        try {
            when(obj.getString("type")) {
                "transferStart"->{require(obj.getString("operation")==requested);officeTransfer.begin(id,obj.getInt("size"));ack("$id:-1")}
                "transferChunk"->{val index=obj.getInt("index");officeTransfer.append(id,index,obj.getString("base64"));ack("$id:$index")}
                "transferEnd"->{
                    val count=obj.getInt("count");val bytes=officeTransfer.finish(id,count)
                    try {ack("$id:$count")} catch(e:Exception){bytes.fill(0);throw e}
                    if(requested=="snapshot")finishSnapshot(id,Result.success(bytes))
                    else if(acceptSave(id))onSave(bytes) else bytes.fill(0)
                }
            }
        }catch(_:Exception){officeTransfer.abort(id);if(requested=="snapshot")snapshotFailed(id) else saveFailed(id)}
        catch(_:OutOfMemoryError){officeTransfer.abort(id);if(requested=="snapshot")snapshotFailed(id) else saveFailed(id)}
    }
    fun legacySave(id:String,data:String,onSave:(ByteArray)->Unit){
        if(operation(id)!="save"||officeTransfer.active(id))return
        if(DocxPolicy.chunked(kind)){saveFailed(id);return}
        try {val bytes=DocxPolicy.decodeSave(data);if(acceptSave(id))onSave(bytes) else bytes.fill(0)}
        catch(_:Exception){saveFailed(id)}
    }
    fun snapshotFailed(id:String){finishSnapshot(id,Result.failure(IllegalStateException("Snapshot failed")))}
    fun onError(){
        // Opening has a nonce-tagged completion/failure promise. An untagged
        // wrapper status/error used to race it and mask the actual failure.
        if(phase==WebEditorPhase.LOADING_MODULE)fail("MODULE_ERROR","The ${kind.label} module reported a startup error. (MODULE_ERROR)")
        else Log.w(TAG,"${kind.label} untagged module status ignored; operations require their own ID")
    }
    fun malformedMessage(){
        if(phase==WebEditorPhase.LOADING_MODULE||phase==WebEditorPhase.OPENING_DOCUMENT)
            fail("BRIDGE_MESSAGE","The local editor returned an invalid startup response. (BRIDGE_MESSAGE)")
        else Log.w(TAG,"${kind.label} invalid local bridge response ignored")
    }
    fun rendererStopped(){fail("RENDERER_GONE","The editor stopped unexpectedly. Retry to reopen your unchanged original.");rendererGone=true;runCatching{(view.parent as? ViewGroup)?.removeView(view);view.destroy()}}
    fun close(){if(!disposed.compareAndSet(false,true))return;openScope.cancel();docxDeadline?.let{docxHandler?.removeCallbacks(it)};docxDeadline=null;xlsxDeadline?.let{xlsxHandler?.removeCallbacks(it)};xlsxDeadline=null;protocol.close();officeTransfer.abort();phase=protocol.phase;awaitingSave=false;saveId=null;snapshotId?.let{finishSnapshot(it,Result.failure(IllegalStateException("Editor closed")))}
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
fun DocxEditor(session:WebDocumentSession,modifier:Modifier,onController:(DocxController?)->Unit,onMessage:(String)->Unit,onSave:(ByteArray)->Unit,onDirty:()->Unit={}){
    val ctx=LocalContext.current;val currentMessage by rememberUpdatedState(onMessage);val currentSave by rememberUpdatedState(onSave);val currentController by rememberUpdatedState(onController);val currentDirty by rememberUpdatedState(onDirty)
    val byteLimit=remember(session){DocxPolicy.maxBytes(session.kind,officeLowRam(ctx))}
    if(session.staged.length()>byteLimit){
        LaunchedEffect(session){currentMessage("This device's safe ${session.kind.label} limit is ${byteLimit/(1024*1024)} MiB. Your original is unchanged.")}
        Surface(modifier){Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.Center){Text("Document exceeds safe device limit",style=MaterialTheme.typography.titleLarge);Text("Keep your original; split the file or use a device with more working memory.")}};return
    }
    val supported=remember{WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)}
    if(!supported){LaunchedEffect(session){currentMessage("Android System WebView is too old for safe local editing.")};Surface(modifier){Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.Center){Text("Editor unavailable",style=MaterialTheme.typography.titleLarge);Text("Update Android System WebView, then reopen the document. Your original file is unchanged.")}};return}
    val providerVersion=remember{WebViewCompat.getCurrentWebViewPackage(ctx)?.versionName}
    if(session.kind==OfficeKind.PPTX&&!DeckProviderCompatibility.supportsStrictWasm(providerVersion)){
        LaunchedEffect(session){Log.w(TAG,"PPTX provider incompatible version=${providerVersion?:"unknown"}");currentMessage("PPTX preview requires Android System WebView 97 or later.")}
        Surface(modifier){Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.Center){Text("PowerPoint preview unavailable",style=MaterialTheme.typography.titleLarge);Spacer(Modifier.height(8.dp));Text("Update Android System WebView (or your device’s WebView provider), then reopen the presentation. Your original file is unchanged.")}};return
    }
    var attempt by remember(session){mutableIntStateOf(0)}
    key(session,attempt){
        val view=remember{WebView(ctx)};val controller=remember{DocxController(view,session.kind,{currentMessage(it)},{currentDirty()},byteLimit,session.staged)}
        val xlsxHost=remember(view){if(session.kind==OfficeKind.XLSX)XlsxNativeWebHost(ctx,view) else null}
        // DOCX uses the same proven measured native child startup route as XLSX.
        // Never start its renderer with a zero-alpha Compose layer.
        val docxHost=remember(view){if(session.kind==OfficeKind.DOCX)XlsxNativeWebHost(ctx,view) else null}
        val measuredHost=xlsxHost?:docxHost
        val pictureScope=rememberCoroutineScope()
        val pictureChooser=remember(view){WebOfficeImageChooser(ctx,pictureScope){currentMessage(it)}}
        val pictureLauncher=rememberLauncherForActivityResult(OfficeLocalPicturePicker()){uri->pictureChooser.result(uri)}
        DisposableEffect(view){
            val web=view
            var xlsxNavigationStarted=false
            fun configure(){try{
                val pkg=WebViewCompat.getCurrentWebViewPackage(ctx);Log.i(TAG,"${session.kind.label} WebView version=${pkg?.versionName?:"unknown"}")
                web.settings.apply{javaScriptEnabled=true;allowFileAccess=false;allowContentAccess=false;allowFileAccessFromFileURLs=false;allowUniversalAccessFromFileURLs=false;javaScriptCanOpenWindowsAutomatically=false;setSupportMultipleWindows(false);blockNetworkLoads=true;mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW;domStorageEnabled=false;databaseEnabled=false;cacheMode=WebSettings.LOAD_NO_CACHE;mediaPlaybackRequiresUserGesture=true}
                CookieManager.getInstance().setAcceptThirdPartyCookies(web,false)
                ServiceWorkerController.getInstance().apply{serviceWorkerWebSettings.apply{blockNetworkLoads=true;allowFileAccess=false;allowContentAccess=false};setServiceWorkerClient(object:ServiceWorkerClient(){override fun shouldInterceptRequest(request:WebResourceRequest)=blocked()})}
                web.webChromeClient=object:WebChromeClient(){
                    override fun onConsoleMessage(message:ConsoleMessage):Boolean{if(message.messageLevel()==ConsoleMessage.MessageLevel.ERROR)Log.w(TAG,"${session.kind.label} script console error (content omitted)");return true}
                    override fun onShowFileChooser(webView:WebView?,filePathCallback:ValueCallback<Array<Uri>>?,fileChooserParams:FileChooserParams?):Boolean{
                        if(webView!==web||!controller.live()||!controller.ready||controller.awaitingSave||controller.awaitingSnapshot){
                            runCatching{filePathCallback?.onReceiveValue(null)};return true
                        }
                        return pictureChooser.launch(fileChooserParams,filePathCallback){types->pictureLauncher.launch(types)}
                    }
                }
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
                    override fun onPageFinished(v:WebView,url:String){if(controller.live()&&(measuredHost==null||xlsxNavigationStarted))controller.probeModule()}
                    override fun onReceivedError(v:WebView,req:WebResourceRequest,error:WebResourceError){if(!controller.live())return;val route=resourceClass(req,session.kind);Log.w(TAG,"${session.kind.label} resource load error route=$route code=${error.errorCode}");if(DocxPolicy.chunked(session.kind)&&route=="document"&&controller.phase==WebEditorPhase.OPENING_DOCUMENT)return;if(req.isForMainFrame||(!controller.ready&&WebLocalResourcePolicy.isRequired(route)))controller.fail(if(req.isForMainFrame)"MAIN_LOAD_${error.errorCode}" else "LOCAL_LOAD_${error.errorCode}","Could not load the local editor or document. Retry opening it.")}
                    override fun onReceivedHttpError(v:WebView,req:WebResourceRequest,response:WebResourceResponse){if(!controller.live())return;val route=resourceClass(req,session.kind);Log.w(TAG,"${session.kind.label} resource HTTP route=$route status=${response.statusCode}");if(DocxPolicy.chunked(session.kind)&&route=="document"&&controller.phase==WebEditorPhase.OPENING_DOCUMENT)return;if(req.isForMainFrame||(!controller.ready&&WebLocalResourcePolicy.isRequired(route)))controller.fail("LOCAL_HTTP_${response.statusCode}","Could not load a local editor resource. Retry opening it.")}
                    override fun onRenderProcessGone(v:WebView,detail:RenderProcessGoneDetail):Boolean{controller.rendererStopped();return true}
                }
                WebViewCompat.addWebMessageListener(web,CHANNEL,setOf(DocxPolicy.ORIGIN)){_,message,origin,mainFrame,replyProxy->
                    if(!controller.live()||(measuredHost!=null&&!xlsxNavigationStarted)||!mainFrame||origin.scheme!="https"||origin.host!="appassets.androidplatform.net"||origin.port !in setOf(-1,443))return@addWebMessageListener
                    val raw=message.data?:return@addWebMessageListener
                    val maxMessage=if(DocxPolicy.chunked(session.kind))OfficeTransfer.MAX_CHUNK_MESSAGE else ((DocxPolicy.LEGACY_MAX_BYTES+2)/3)*4+1024
                    if(raw.length>maxMessage){controller.malformedMessage();return@addWebMessageListener}
                    try{val obj=JSONObject(raw);when(obj.optString("type")){"ready"->controller.onReady();"opened"->controller.opened(obj.optString("token"));"openFailed"->controller.openFailed(obj.optString("token"),obj.optString("reason","OPEN_FAILED"));"error"->controller.onError();"saveFailed"->controller.saveFailed(obj.optString("requestId"));"saveBase64"->controller.legacySave(obj.optString("requestId"),obj.getString("base64"),currentSave);"transferStart","transferChunk","transferEnd"->{if(raw.length<=OfficeTransfer.MAX_CHUNK_MESSAGE)controller.transfer(obj,{replyProxy.postMessage(it)},currentSave)};"dirty"->controller.markDirty();"snapshot"->controller.snapshotReceived(obj.optString("requestId"),obj.getString("base64"));"snapshotFailed"->controller.snapshotFailed(obj.optString("requestId"))}}catch(_:Exception){controller.malformedMessage()}
                }
                currentController(controller)
                if(!session.staged.isFile||session.staged.length()<=0)controller.fail("STAGED_MISSING","The local document is missing. Reopen it from your files.") else {
                    if(measuredHost==null){controller.startDeadline();web.post{if(controller.live())web.loadUrl(session.kind.indexUrl)}}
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
            }else if(docxHost!=null){
                val startedAt=SystemClock.uptimeMillis()
                controller.startDocxDeadline(startedAt){docxHost.cancelPendingStart()}
                docxHost.arm(startedAt,configure={
                    if(controller.live()&&controller.phase==WebEditorPhase.LOADING_MODULE)configure()
                    controller.live()&&controller.phase==WebEditorPhase.LOADING_MODULE
                },start={
                    if(controller.live()&&controller.phase==WebEditorPhase.LOADING_MODULE){
                        try{xlsxNavigationStarted=true;web.loadUrl(session.kind.indexUrl)}
                        catch(_:Exception){controller.fail("WEBVIEW_SETUP","The local editor could not start. Retry or update Android System WebView.")}
                    }
                })
            }else configure()
            onDispose{pictureChooser.close();measuredHost?.closeHost();controller.close();currentController(null)}
        }
        Box(modifier){
            if(!controller.rendererGone&&measuredHost!=null)AndroidView(factory={measuredHost},modifier=Modifier.fillMaxSize(),update={it.setInteractive(controller.ready)})
            else if(!controller.rendererGone)AndroidView(factory={view},modifier=Modifier.fillMaxSize().graphicsLayer{alpha=if(controller.ready)1f else 0f},update={it.importantForAccessibility=if(controller.ready)View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS})
            if(measuredHost!=null&&!controller.ready&&controller.phase!=WebEditorPhase.FAILED)
                Surface(Modifier.align(Alignment.TopCenter).padding(8.dp),shape=MaterialTheme.shapes.medium,tonalElevation=4.dp){
                    Row(Modifier.padding(12.dp).semantics{liveRegion=LiveRegionMode.Polite},verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                        CircularProgressIndicator(Modifier.size(24.dp))
                        Column{Text("Opening ${session.kind.label}",style=MaterialTheme.typography.titleMedium);Text(controller.detail)}
                    }
                }
            else if(!controller.ready)Surface(Modifier.fillMaxSize()){Column(Modifier.fillMaxSize().padding(24.dp).semantics{liveRegion=LiveRegionMode.Polite},verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){if(controller.phase!=WebEditorPhase.FAILED)CircularProgressIndicator();Spacer(Modifier.height(16.dp));Text(if(controller.phase==WebEditorPhase.FAILED)"Unable to open document" else "Opening ${session.kind.label}",style=MaterialTheme.typography.titleLarge);Spacer(Modifier.height(8.dp));Text(controller.detail);if(controller.phase==WebEditorPhase.FAILED){Spacer(Modifier.height(12.dp));Button(onClick={attempt++}){Text("Retry")}}}}
        }
    }
}
