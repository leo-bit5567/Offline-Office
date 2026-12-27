package org.example.officeshell

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.ViewGroup
import android.webkit.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

private const val PDF_CHANNEL="AndroidDocChannel"

/** Native policy failures are fixed, user-readable reasons; never expose a raw
 * parser exception or document data in the UI/diagnostic bridge. */
private fun craftFailure(kind:PdfCraftFailure.Kind):Pair<String,String> = when(kind){
    PdfCraftFailure.Kind.LIMIT->"OPEN_LIMIT" to "This PDF exceeds the safe advanced editing limits on this device."
    PdfCraftFailure.Kind.SOURCE_CHANGED->"STAGED_READ" to "The private PDF source is no longer available. Reopen the original."
    PdfCraftFailure.Kind.ACTIVE_CONTENT->"OPEN_UNSAFE" to "This PDF contains active or protected content that cannot safely be edited here."
    PdfCraftFailure.Kind.UNVERIFIED_CONTAINER->"OPEN_PACKAGE" to "This PDF structure could not be independently verified for advanced editing."
    PdfCraftFailure.Kind.NOOP_MISMATCH->"OPEN_PACKAGE" to "The editor changed an untouched PDF. The copy was refused."
    PdfCraftFailure.Kind.OUTPUT_INVALID->"OPEN_PACKAGE" to "The prepared PDF copy could not be reopened and verified."
    PdfCraftFailure.Kind.PAGE_COUNT->"OPEN_PACKAGE" to "The prepared PDF pages did not match the saved editor snapshot."
}


/** One controller, one immutable private session, one nonce per open/save. No external paths. */
class PdfCraftController internal constructor(private val web:WebView, private val session:PdfSession,
    private val lowRam:Boolean, private val sha:String, private val message:(String)->Unit,
    private val dirtyChanged:(Boolean)->Unit, private val saveRequested:()->Unit, private val prepared:(ByteArray,(Boolean)->Unit)->Unit) {
    private val protocol=WebEditorProtocol()
    var phase by mutableStateOf(WebEditorPhase.LOADING_MODULE);private set
    var detail by mutableStateOf("Loading the local PDF editor…");private set
    val ready get()=phase==WebEditorPhase.READY
    var dirty by mutableStateOf(false);private set
    var everReady by mutableStateOf(false);private set
    var awaitingSave by mutableStateOf(false);private set
    var checkingDraft by mutableStateOf(false);private set
    internal var draftGate:((Boolean)->Unit)?=null
    private var parentBlockedState by mutableStateOf(false)
    val parentBlocked get()=parentBlockedState
    internal val interactionAllowed get()=ready&&!awaitingSave&&!checkingDraft&&!parentBlocked
    /** Parent must lock before asynchronous import/close/switch starts. */
    fun setParentBlocked(blocked:Boolean){parentBlockedState=blocked;refreshGate()}
    private fun refreshGate(){if(live())draftGate?.invoke(interactionAllowed)}
    var rendererGone by mutableStateOf(false);private set
    private val disposed=AtomicBoolean(false)
    private val transfer=OfficeTransfer(PdfCraftPolicy.limit(lowRam))
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val handler=Handler(Looper.getMainLooper())
    private val token=UUID.randomUUID().toString()
    private var pending:String?=null
    private var preparedPending=false
    private var expectedPages=0
    private var everEdited=false
    private var probed=false
    private var started=false
    private var deadline:Runnable?=null
    private fun status(s:String){detail=s;message(s)}
    private fun state(s:String){phase=protocol.phase;OfficeDiagnostics.record(DiagnosticEvent.WEB_STATE,DiagnosticFormat.PDF,phase.name);status(s)}
    internal fun live()=!disposed.get()
    internal fun begin(startedAt:Long,cancel:()->Unit){
        deadline=Runnable{if(live()&&!ready&&phase!=WebEditorPhase.FAILED){cancel();fail("TIMEOUT","The PDF editor did not open in time.")}}.also{handler.postAtTime(it,startedAt+30_000L)}
    }
    internal fun navigationStarted(){started=true}
    internal fun fail(code:String,s:String){
        if(!live()||!protocol.fail())return
        OfficeDiagnostics.record(DiagnosticEvent.WEB_FAILURE,DiagnosticFormat.PDF,DiagnosticCodePolicy.web(code))
        pending?.let{transfer.abort(it)};pending=null;preparedPending=false;awaitingSave=false
        state("$s Your original is unchanged. ($code)");refreshGate()
    }
    internal fun probe(){
        if(!live()||!started||phase!=WebEditorPhase.LOADING_MODULE||probed)return
        probed=true
        try{web.evaluateJavascript("(function(){return location.origin==='${PdfCraftLocalPolicy.ORIGIN}' && typeof window.OfficePdf?.nativeOpen==='function' && typeof window.OfficePdf?.saveNative==='function' && typeof window.OfficePdf?.confirmSave==='function' && typeof window.AndroidDocChannel?.postMessage==='function'})()") {result->
            probed=false
            if(!live()||phase!=WebEditorPhase.LOADING_MODULE)return@evaluateJavascript
            if(result=="true"&&protocol.moduleAvailable()){
                state("Opening the private PDF…")
                eval("(function(){Promise.resolve().then(()=>window.OfficePdf.nativeOpen('$token','${PdfCraftLocalPolicy.DOCUMENT}',${session.sourceSize},'$sha','document.pdf',${PdfCraftPolicy.pageLimit(lowRam)})).catch(()=>window.AndroidDocChannel.postMessage(JSON.stringify({type:'openFailed',token:'$token',reason:'OPEN_FAILED'})));return true})()") {ok->if(!ok&&phase==WebEditorPhase.OPENING_DOCUMENT)fail("OPEN_EVAL","Could not start the local PDF reader.")}
            }else handler.postDelayed({probe()},250)
        }}catch(_:Exception){probed=false;fail("MODULE_PROBE","The local PDF module did not respond.")}
    }
    private fun eval(js:String,done:(Boolean)->Unit){try{web.evaluateJavascript(js){result->if(live())done(result=="true")}}catch(_:Exception){if(live())done(false)}}
    private fun opened(received:String){if(received!=token||!protocol.documentOpened())return;state("Preparing the PDF pages…");surface()}
    private fun surface(){
        if(!live()||phase!=WebEditorPhase.WAITING_FOR_SURFACE)return
        eval("(function(){const c=document.querySelector('#surface canvas[width]:not([width=\"0\"])');if(!c||c.height<=0)return false;const r=c.getBoundingClientRect();return r.width>0&&r.height>0})()") {ok->
            if(phase!=WebEditorPhase.WAITING_FOR_SURFACE)return@eval
            if(ok&&web.isAttachedToWindow&&web.width>0&&web.height>0&&protocol.surfaceVisible()){everReady=true;state("PDF editor ready. Save a separate copy when finished.")}
            else handler.postDelayed({surface()},250)
        }
    }
    /** Ask before leave/switch; uncommitted web text/dialog drafts are not yet dirty events.
     * Unknown/missing reply is a draft witness, not permission to discard. */
    fun checkDraft(done:(Boolean)->Unit){
        if(!live()||!ready){done(dirty||everReady);return}
        if(dirty||awaitingSave||checkingDraft||parentBlocked){done(true);return}
        checkingDraft=true;refreshGate()
        val once=AtomicBoolean(false)
        fun finish(draft:Boolean){
            if(!once.compareAndSet(false,true))return
            // Keep touch/keyboard blocked through the caller’s navigation decision.
            try{done(draft)}finally{checkingDraft=false;refreshGate()}
        }
        val timeout=Runnable{finish(true)}
        handler.postDelayed(timeout,2000)
        eval("(typeof window.OfficePdf?.hasDraft==='function' && window.OfficePdf.hasDraft()===false)"){clear->
            handler.removeCallbacks(timeout);finish(!clear||dirty||awaitingSave||!ready)
        }
    }
    fun requestSave(){
        if(!ready||awaitingSave||checkingDraft||parentBlocked||!live())return
        val id=UUID.randomUUID().toString();pending=id;awaitingSave=true;preparedPending=false;expectedPages=0;refreshGate()
        status("Preparing PDF copy…")
        OfficeDiagnostics.record(DiagnosticEvent.SAVE_REQUEST,DiagnosticFormat.PDF)
        handler.postDelayed({if(live()&&pending==id&&!preparedPending)saveFailed(id)},45_000)
        // Native is authoritative for operation/nonce; a JS error is not success.
        eval("(function(){Promise.resolve().then(()=>window.OfficePdf.saveNative('$id')).catch(()=>window.AndroidDocChannel.postMessage(JSON.stringify({type:'saveFailed',requestId:'$id'})));return true})()") {ok->if(!ok)saveFailed(id)}
    }
    private fun saveFailed(id:String,reason:Pair<String,String>?=null){
        if(pending!=id||!live())return
        transfer.abort(id);pending=null;preparedPending=false;awaitingSave=false;refreshGate()
        eval("window.OfficePdf?.confirmSave('$id',false)===true"){}
        if(reason!=null){OfficeDiagnostics.record(DiagnosticEvent.WEB_FAILURE,DiagnosticFormat.PDF,reason.first);status("${reason.second} Your changes stay open; original unchanged.")}
        else status("Could not prepare the PDF copy. Finish the active edit or retry Save Copy. Your changes stay open.")
    }
    private fun confirm(id:String,ok:Boolean){
        if(!live()||pending!=id||!preparedPending)return
        // The caller owns bytes after onPrepared. Confirmation must be from the
        // independently verified native SAF operation, never from transport success.
        eval("(function(){const o=window.OfficePdf;return o?.confirmSave('$id',$ok)===true && (!$ok || o.hasDraft()===false)})()"){accepted->
            if(pending!=id)return@eval
            pending=null;preparedPending=false;awaitingSave=false;refreshGate()
            if(ok&&accepted){dirty=false;dirtyChanged(false);detail="Saved PDF copy."}
            else if(ok)status("Copy saved, but the editor did not confirm its revision. Your draft remains marked unsaved.")
            else detail="Copy not saved. Your changes stay open."
        }
    }
    internal fun message(raw:String,ack:(String)->Unit){
        if(!live()||!started||raw.length>OfficeTransfer.MAX_CHUNK_MESSAGE)return
        try{val obj=JSONObject(raw);when(obj.optString("type")){
            "ready"->probe()
            "opened"->opened(obj.optString("token"))
            "openFailed"->if(obj.optString("token")==token&&phase==WebEditorPhase.OPENING_DOCUMENT)fail("OPEN_FAILED","The PDF editor could not decode this document.")
            "dirty"->if(ready){everEdited=true;dirty=true;dirtyChanged(true)}
            "requestSave"->if(interactionAllowed)saveRequested()
            "saveFailed"->saveFailed(obj.optString("requestId"))
            "transferStart","transferChunk","transferEnd"->{val id=obj.optString("requestId");if(!ready||pending!=id||!awaitingSave||preparedPending)return
                try{when(obj.getString("type")){
                    "transferStart"->{require(obj.getString("operation")=="save");val count=obj.get("pageCount");require(count is Int&&count in 1..PdfCraftPolicy.pageLimit(lowRam));expectedPages=count;transfer.begin(id,obj.getInt("size"));ack("$id:-1")}
                    "transferChunk"->{val index=obj.getInt("index");transfer.append(id,index,obj.getString("base64"));ack("$id:$index")}
                    "transferEnd"->{val count=obj.getInt("count");val bytes=transfer.finish(id,count)
                        try{ack("$id:$count")}catch(e:Exception){bytes.fill(0);throw e}
                        preparedPending=true
                        val edited=everEdited;val pages=expectedPages
                        scope.launch{
                            var handed=false
                            try{withContext(Dispatchers.IO){PdfCraftExportValidator.validate(session,sha,bytes,edited,pages,lowRam)}
                                if(live()&&pending==id){prepared(bytes){ok->handler.post{confirm(id,ok)}};handed=true}
                            }catch(e:CancellationException){throw e}catch(e:PdfCraftFailure){saveFailed(id,craftFailure(e.kind))}catch(_:Exception){saveFailed(id)}catch(_:OutOfMemoryError){saveFailed(id,craftFailure(PdfCraftFailure.Kind.LIMIT))}finally{if(!handed)bytes.fill(0)}
                        }
                    }
                }}catch(_:Exception){saveFailed(id)}catch(_:OutOfMemoryError){saveFailed(id)}
            }
        }}catch(_:Exception){if(phase==WebEditorPhase.LOADING_MODULE||phase==WebEditorPhase.OPENING_DOCUMENT)fail("BRIDGE_MESSAGE","The local PDF editor sent an invalid response.")}
    }
    internal fun rendererStopped(){fail("RENDERER_GONE","The PDF editor stopped unexpectedly.");rendererGone=true;runCatching{(web.parent as? ViewGroup)?.removeView(web);web.destroy()}}
    fun close(){if(!disposed.compareAndSet(false,true))return;deadline?.let(handler::removeCallbacks);handler.removeCallbacksAndMessages(null);scope.cancel();transfer.abort();pending=null;awaitingSave=false;protocol.close();phase=protocol.phase
        if(!rendererGone)runCatching{WebViewCompat.removeWebMessageListener(web,PDF_CHANNEL);web.stopLoading();web.settings.javaScriptEnabled=false;web.clearHistory();web.removeAllViews();web.destroy()}}
}

private fun pdfResponse(mime:String,input:InputStream,status:Int=200,reason:String="OK",length:Long?=null)=WebResourceResponse(mime,if(mime.startsWith("text/")||mime=="application/javascript")"UTF-8" else null,status,reason,buildMap{put("Content-Security-Policy",PdfCraftLocalPolicy.CSP);put("Cache-Control","no-store");put("X-Content-Type-Options","nosniff");put("Referrer-Policy","no-referrer");if(length!=null)put("Content-Length",length.toString())},input)
private fun pdfBlocked()=pdfResponse("text/plain",ByteArrayInputStream(ByteArray(0)),403,"Forbidden")
@SuppressLint("SetJavaScriptEnabled")
@Suppress("DEPRECATION")
private fun configurePdfWeb(ctx:Context,web:WebView,controller:PdfCraftController,session:PdfSession):Boolean {
    return try{
        val assets=ctx.assets.list("pdfcraft/assets")?.filter(PdfCraftLocalPolicy::packagedName)?.toSet().orEmpty()
        require(assets.any{it.endsWith(".wasm")}&&assets.any{it.startsWith("worker-")});ctx.assets.open("pdfcraft/index.html").close()
        web.settings.apply{javaScriptEnabled=true;allowFileAccess=false;allowContentAccess=false;allowFileAccessFromFileURLs=false;allowUniversalAccessFromFileURLs=false;javaScriptCanOpenWindowsAutomatically=false;setSupportMultipleWindows(false);blockNetworkLoads=true;mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW;domStorageEnabled=false;databaseEnabled=false;cacheMode=WebSettings.LOAD_NO_CACHE;mediaPlaybackRequiresUserGesture=true}
        CookieManager.getInstance().setAcceptThirdPartyCookies(web,false)
        ServiceWorkerController.getInstance().apply{serviceWorkerWebSettings.apply{blockNetworkLoads=true;allowFileAccess=false;allowContentAccess=false};setServiceWorkerClient(object:ServiceWorkerClient(){override fun shouldInterceptRequest(request:WebResourceRequest)=pdfBlocked()})}
        web.webChromeClient=object:WebChromeClient(){override fun onConsoleMessage(message:ConsoleMessage)=true
            override fun onShowFileChooser(webView:WebView?,callback:ValueCallback<Array<Uri>>?,params:FileChooserParams?):Boolean{callback?.onReceiveValue(null);return true}}
        web.setDownloadListener{_,_,_,_,_->}
        web.webViewClient=object:WebViewClient(){
            override fun shouldOverrideUrlLoading(v:WebView,req:WebResourceRequest)=true
            override fun shouldInterceptRequest(v:WebView,req:WebResourceRequest):WebResourceResponse{
                if(!controller.live())return pdfBlocked()
                val u=req.url;val path=PdfCraftLocalPolicy.route(req.method,u.scheme,u.host,u.port,u.userInfo,u.query,u.fragment,u.encodedPath,req.isForMainFrame,assets)?:return pdfBlocked()
                return try{if(path==PdfCraftLocalPolicy.DOCUMENT){require(session.staged.length()==session.sourceSize);pdfResponse("application/pdf",session.staged.inputStream(),length=session.sourceSize)}else pdfResponse(PdfCraftLocalPolicy.mime(path),ctx.assets.open(path))}
                catch(_:Exception){v.post{if(!controller.ready)controller.fail(if(path==PdfCraftLocalPolicy.DOCUMENT)"STAGED_READ" else "ASSET_MISSING","A private PDF resource was unavailable.")};pdfBlocked()}
            }
            override fun onPageFinished(v:WebView,url:String){if(url==PdfCraftLocalPolicy.INDEX)controller.probe()}
            override fun onReceivedError(v:WebView,req:WebResourceRequest,error:WebResourceError){if(req.isForMainFrame)controller.fail("MAIN_LOAD_${error.errorCode}","Could not load the local PDF editor.")}
            override fun onReceivedHttpError(v:WebView,req:WebResourceRequest,response:WebResourceResponse){if(req.isForMainFrame)controller.fail("LOCAL_HTTP_${response.statusCode}","Could not load the local PDF editor.")}
            override fun onRenderProcessGone(v:WebView,detail:RenderProcessGoneDetail):Boolean{controller.rendererStopped();return true}
        }
        WebViewCompat.addWebMessageListener(web,PDF_CHANNEL,setOf(PdfCraftLocalPolicy.ORIGIN)){_,event,origin,main,reply->
            if(main&&origin.scheme=="https"&&origin.host=="appassets.androidplatform.net"&&origin.port in setOf(-1,443)&&origin.userInfo==null)event.data?.let{controller.message(it){value->reply.postMessage(value)}}
        }
        true
    }catch(_:Exception){controller.fail("WEBVIEW_SETUP","The local PDF engine or its resources are unavailable.");false}
}

/** Keep this composed for one selected PDF; the parent owns fallback/close confirmation. */
@Composable
fun PdfCraftEditor(session:PdfSession,modifier:Modifier,onController:(PdfCraftController?)->Unit,onMessage:(String)->Unit,onDirty:(Boolean)->Unit,onSaveRequested:()->Unit,onPrepared:(ByteArray,(Boolean)->Unit)->Unit){
    val ctx=LocalContext.current
    val message by rememberUpdatedState(onMessage);val dirty by rememberUpdatedState(onDirty);val prepared by rememberUpdatedState(onPrepared);val saveRequested by rememberUpdatedState(onSaveRequested);val controllerChanged by rememberUpdatedState(onController)
    val lowRam=remember(session){officeLowRam(ctx)}
    var sha by remember(session){mutableStateOf<String?>(null)};var failure by remember(session){mutableStateOf<String?>(null)}
    LaunchedEffect(session){
        fun unavailable(code:String,why:String){failure="$why Use the native reader instead. Original unchanged.";OfficeDiagnostics.record(DiagnosticEvent.WEB_FAILURE,DiagnosticFormat.PDF,code);message(checkNotNull(failure))}
        try{
            if(!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)||!DeckProviderCompatibility.supportsStrictWasm(WebViewCompat.getCurrentWebViewPackage(ctx)?.versionName)){
                unavailable("PROVIDER_UNSUPPORTED","The advanced PDF editor requires an updated Android System WebView.");return@LaunchedEffect
            }
            sha=withContext(Dispatchers.IO){PdfCraftPolicy.prepare(session,lowRam)}
        }catch(e:CancellationException){throw e}catch(e:PdfCraftFailure){val reason=craftFailure(e.kind);unavailable(reason.first,reason.second)}catch(_:Exception){unavailable("OPEN_FAILED","The advanced PDF editor could not verify the private file.")}catch(_:LinkageError){unavailable("PROVIDER","The local PDF WebView provider is unavailable.")}catch(_:OutOfMemoryError){unavailable("OPEN_LIMIT","Not enough working memory for the advanced PDF editor.")}
    }
    val digest=sha
    if(digest==null){Box(modifier.fillMaxSize(),contentAlignment=Alignment.Center){Column(horizontalAlignment=Alignment.CenterHorizontally,modifier=Modifier.padding(16.dp)){if(failure==null)CircularProgressIndicator();Text(failure?:"Checking the private PDF…")}};return}
    val web=remember(session){runCatching{WebView(ctx)}.getOrNull()}
    if(web==null){LaunchedEffect(session){message("Could not initialize the local WebView. Use the native PDF reader.")};Box(modifier,contentAlignment=Alignment.Center){Text("Advanced PDF editor unavailable")};return}
    val controller=remember(web){PdfCraftController(web,session,lowRam,digest,{message(it)},{dirty(it)},{saveRequested()},{bytes,confirm->prepared(bytes,confirm)})}
    val host=remember(web){XlsxNativeWebHost(ctx,web)}
    DisposableEffect(web){controller.draftGate=host::setInteractive;controllerChanged(controller);val startedAt=SystemClock.uptimeMillis();controller.begin(startedAt){host.cancelPendingStart()};host.arm(startedAt,configure={configurePdfWeb(ctx,web,controller,session)},start={controller.navigationStarted();runCatching{web.loadUrl(PdfCraftLocalPolicy.INDEX)}.onFailure{controller.fail("WEBVIEW_SETUP","The local PDF editor could not start.")}})
        onDispose{controller.draftGate=null;host.closeHost();controller.close();controllerChanged(null)}}
    Box(modifier.fillMaxSize()){
        if(!controller.rendererGone)AndroidView(factory={host},modifier=Modifier.fillMaxSize(),update={it.setInteractive(controller.interactionAllowed)})
        if(!controller.ready)Surface(Modifier.align(Alignment.TopCenter).padding(8.dp),tonalElevation=4.dp){Column(Modifier.padding(12.dp)){if(controller.phase!=WebEditorPhase.FAILED)CircularProgressIndicator(Modifier.size(24.dp));Text(controller.detail)}}
        else if(controller.awaitingSave)Surface(Modifier.align(Alignment.TopCenter).padding(8.dp),tonalElevation=4.dp){Text(controller.detail,Modifier.padding(8.dp))}
    }
}
