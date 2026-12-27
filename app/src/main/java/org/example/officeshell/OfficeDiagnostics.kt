package org.example.officeshell

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.webkit.WebView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipException

/** Fixed diagnostic vocabulary; deliberately cannot accept user filenames, document data or raw messages. */
internal enum class DiagnosticEvent {
    APP_STARTED, OPEN_REQUEST, OPEN_READY, OPEN_REFUSED, OPEN_FAILURE, WEB_STATE, WEB_FAILURE,
    PDF_READER_READY, PDF_READER_FAILURE, PDF_RENDER_FAILURE, PDF_EDIT_CHECK, PDF_EDIT_READY,
    PDF_EDIT_UNSUPPORTED, SAVE_REQUEST, SAVE_VERIFIED, SAVE_FAILURE
}
internal enum class DiagnosticFormat {
    GENERAL, TEXT, DOCX, XLSX, PPTX, EPUB, ODT, ODS, PDF, NOTEBOOK;
    companion object {
        fun fromName(name:String?):DiagnosticFormat=entries.firstOrNull{it.name==name}?:GENERAL
        fun fromSession(session:DocumentSession?):DiagnosticFormat=when(session){
            is WebDocumentSession->fromName(session.kind.name)
            is PdfSession->PDF
            is EpubSession->EPUB
            is TextSession->TEXT
            else->GENERAL
        }
    }
}
internal object DiagnosticCodePolicy {
    private val web=setOf("OPEN_EVAL","OPEN_FAILED","MODULE_ERROR","TIMEOUT","RENDERER_GONE",
        "STAGED_READ","ASSET_MISSING","STAGED_MISSING","WEBVIEW_SETUP","OTHER",
        "BUNDLE_LOAD","BUNDLE_BOOT","PREVIEW_INIT","PROVIDER","PROVIDER_UNSUPPORTED",
        "JS_BOOT","JS_MODULE","BRIDGE_READY","BRIDGE_TIMEOUT","EDITOR_INIT","INIT_ERROR",
        "WORKER_INIT","DOCUMENT_INVALID","RENDERER_CRASH","ASSET_BLOCKED",
        "OPEN_URL","OPEN_FETCH","OPEN_STREAM","OPEN_LENGTH","OPEN_LIMIT","OPEN_ZIP","OPEN_PACKAGE","OPEN_UNSAFE","OPEN_ENCODING","OPEN_MOUNT","OPEN_READONLY","OPEN_PROTOCOL","OPEN_TRANSFER","BRIDGE_MESSAGE","MODULE_PROBE")
    private val pdf=setOf("OTHER","ENCRYPTED","EMPTY","NOT_PDF","MALFORMED","UNSUPPORTED",
        "IO","RENDER","PAGE_RANGE","LIMIT","CLOSED","MEMORY","PASSWORD_REQUIRED",
        "PASSWORD_OR_ENCRYPTION","INVALID_OR_UNSUPPORTED","STORAGE_LIMIT","READ_IO","PAGE_FAILURE","MEMORY_LIMIT")
    private val open=setOf("ZIP_INVALID","GRANT","IO","NOT_FOUND","UNSUPPORTED","OTHER","INVALID_URI",
        "EMPTY","SIZE_LIMIT","STALLED_READ","INCOMPLETE_ZIP","LEGACY_OR_ENCRYPTED","WRONG_FORMAT","ACCESS","READ_FAILED")
    fun web(code:String):String {
        if(code in web)return code
        if(code.matches(Regex("(MAIN_LOAD|LOCAL_LOAD)_[+-]?[0-9]{1,4}")) ||
            code.matches(Regex("LOCAL_HTTP_[1-5][0-9]{2}"))) return code
        return "OTHER"
    }
    fun pdf(code:String):String=if(code in pdf)code else "OTHER"
    fun open(error:Throwable):String {
        // Diagnostic classification only. Never copy a raw exception message into the report.
        var current:Throwable?=error
        repeat(6){
            val e=current?:return@repeat
            if(e is LocalDocumentInput.Refusal)return e.code.name.takeIf{it in open}?:"OTHER"
            if(e is ZipException || e.message?.contains("zip END header not found",ignoreCase=true)==true)return "ZIP_INVALID"
            if(e is SecurityException)return "GRANT"
            if(e is FileNotFoundException)return "NOT_FOUND"
            current=e.cause
        }
        return when(error){is IOException->"IO";is IllegalArgumentException->"UNSUPPORTED";else->"OTHER"}
    }
    fun valid(event:DiagnosticEvent,code:String):Boolean=when(event){
        DiagnosticEvent.WEB_FAILURE->web(code)==code
        DiagnosticEvent.WEB_STATE->WebEditorPhase.entries.any{it.name==code}
        DiagnosticEvent.OPEN_FAILURE,DiagnosticEvent.OPEN_REFUSED->code in open
        DiagnosticEvent.PDF_READER_FAILURE,DiagnosticEvent.PDF_RENDER_FAILURE->pdf(code)==code
        DiagnosticEvent.PDF_EDIT_UNSUPPORTED->code.isEmpty()||code=="OTHER"||PdfEditReason.entries.any{it!=PdfEditReason.READY&&it.name==code}
        DiagnosticEvent.SAVE_FAILURE->SafCopyGate.Status.values().any{status->
            status!=SafCopyGate.Status.VERIFIED && SafCopyGate.Reason.values().any{reason->code==status.name+"_"+reason.name}
        } || code=="OTHER"
        else->code.isEmpty()
    }
}
internal object OfficeDiagnostics {
    private const val MAX=120
    private const val KEY="events"
    private data class Event(val at:Long,val event:DiagnosticEvent,val format:DiagnosticFormat,val code:String){
        fun encoded()="$at\t${event.name}\t${format.name}\t$code"
    }
    private val events=ArrayDeque<Event>()
    private var prefs:SharedPreferences?=null
    @Synchronized fun initialize(context:Context){
        if(prefs!=null)return
        val store=context.applicationContext.getSharedPreferences("local_diagnostics_v1",Context.MODE_PRIVATE)
        prefs=store
        runCatching{store.getString(KEY,"")}.getOrNull()?.takeIf{it.length<=24000}?.lineSequence()?.takeLastSafe(MAX)?.forEach{line->
            val p=line.split('\t',limit=4);if(p.size!=4)return@forEach
            val at=p[0].toLongOrNull()?:return@forEach
            val event=DiagnosticEvent.entries.firstOrNull{it.name==p[1]}?:return@forEach
            val format=DiagnosticFormat.entries.firstOrNull{it.name==p[2]}?:return@forEach
            if(at>=0&&DiagnosticCodePolicy.valid(event,p[3]))events.addLast(Event(at,event,format,p[3]))
        }
        record(DiagnosticEvent.APP_STARTED)
    }
    private fun Sequence<String>.takeLastSafe(limit:Int):List<String>{
        val rows=ArrayDeque<String>()
        for(line in this){if(rows.size>=limit)rows.removeFirst();rows.addLast(line)}
        return rows.toList()
    }
    @Synchronized fun record(event:DiagnosticEvent,format:DiagnosticFormat=DiagnosticFormat.GENERAL,code:String=""){
        if(!DiagnosticCodePolicy.valid(event,code))return
        val at=System.currentTimeMillis()
        // Suppress repeated identical render/state failures without hiding later transitions.
        val last=events.lastOrNull()
        if(last!=null&&last.event==event&&last.format==format&&last.code==code&&at-last.at in 0..1500)return
        if(events.size>=MAX)events.removeFirst()
        events.addLast(Event(at,event,format,code))
        prefs?.edit()?.putString(KEY,events.joinToString("\n"){it.encoded()})?.apply()
    }
    fun openFailure(error:Throwable,format:DiagnosticFormat)=record(DiagnosticEvent.OPEN_FAILURE,format,DiagnosticCodePolicy.open(error))
    fun webFailure(kind:OfficeKind,code:String)=record(DiagnosticEvent.WEB_FAILURE,DiagnosticFormat.fromName(kind.name),DiagnosticCodePolicy.web(code))
    fun webState(kind:OfficeKind,phase:WebEditorPhase)=record(DiagnosticEvent.WEB_STATE,DiagnosticFormat.fromName(kind.name),phase.name)
    fun pdfFailure(event:DiagnosticEvent,code:String)=record(event,DiagnosticFormat.PDF,DiagnosticCodePolicy.pdf(code))
    fun saveFailure(result:SafCopyGate.Result,format:DiagnosticFormat)=record(DiagnosticEvent.SAVE_FAILURE,format,result.status.name+"_"+result.reason.name)
    @Synchronized fun clear(){events.clear();prefs?.edit()?.remove(KEY)?.apply()}
    private fun safeVersion(value:String?):String=value?.takeIf{it.matches(Regex("[A-Za-z0-9.()_+ -]{1,96}"))}?:"unknown"
    fun report(context:Context):String {
        val snapshot=synchronized(this){events.toList()}
        val app=runCatching{context.packageManager.getPackageInfo(context.packageName,0)}.getOrNull()
        val provider=runCatching{WebView.getCurrentWebViewPackage()}.getOrNull()
        val providerName=when(provider?.packageName){
            "com.google.android.webview"->"Android System WebView (Google)"
            "com.android.webview"->"Android System WebView (AOSP)"
            "com.android.chrome"->"Chrome WebView provider"
            null->"unknown"
            else->"other Android WebView provider"
        }
        val time=SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'",Locale.ROOT).apply{timeZone=TimeZone.getTimeZone("UTC")}
        return buildString{
            appendLine("Offline Office local diagnostic report")
            appendLine("Privacy: no file names, document contents, URIs, paths or raw error text.")
            appendLine("App: ${safeVersion(app?.versionName)} (${app?.longVersionCode ?: 0})")
            appendLine("Android API: ${Build.VERSION.SDK_INT}")
            appendLine("WebView: $providerName ${safeVersion(provider?.versionName)}")
            appendLine("Events (UTC, newest last):")
            for(e in snapshot){append(time.format(Date(e.at)));append(' ');append(e.format.name);append(' ');append(e.event.name);if(e.code.isNotEmpty()){append(' ');append(e.code)};appendLine()}
            if(snapshot.isEmpty())appendLine("(No recorded events)")
        }
    }
}
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OfficeDiagnosticDialog(onClose:()->Unit){
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    var report by remember{mutableStateOf(OfficeDiagnostics.report(ctx))}
    var pending by remember{mutableStateOf<ByteArray?>(null)}
    var working by remember{mutableStateOf(false)}
    var result by remember{mutableStateOf<Int?>(null)}
    var confirmClear by remember{mutableStateOf(false)}
    val latestPending by rememberUpdatedState(pending)
    DisposableEffect(Unit){onDispose{latestPending?.fill(0)}}
    val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")){uri->
        val bytes=pending;pending=null
        if(uri==null||bytes==null){bytes?.fill(0);return@rememberLauncherForActivityResult}
        working=true
        scope.launch{
            try{
                val r=withContext(Dispatchers.IO){SafDocumentCopy.write(ctx.applicationContext,null,uri,bytes)}
                result=if(r.status==SafCopyGate.Status.VERIFIED)R.string.office_debug_exported else R.string.office_debug_export_failed
            }catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(_:Exception){result=R.string.office_debug_export_failed}
            finally{bytes.fill(0);working=false}
        }
    }
    Dialog(onDismissRequest={if(!working&&pending==null)onClose()},properties=DialogProperties(usePlatformDefaultWidth=false)){
        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.surface){
            Box(Modifier.fillMaxSize().systemBarsPadding(),contentAlignment=Alignment.TopCenter){
                Column(Modifier.widthIn(max=900.dp).fillMaxSize().padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Text(stringResource(R.string.office_debug_title),style=MaterialTheme.typography.titleLarge,modifier=Modifier.weight(1f))
                        TextButton(onClick=onClose,enabled=!working&&pending==null,modifier=Modifier.heightIn(min=48.dp)){Text(stringResource(R.string.office_close))}
                    }
                    Text(stringResource(R.string.office_debug_privacy),style=MaterialTheme.typography.bodyMedium)
                    FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        OutlinedButton(onClick={report=OfficeDiagnostics.report(ctx);result=null},enabled=!working&&pending==null,modifier=Modifier.heightIn(min=48.dp)){Text(stringResource(R.string.office_debug_refresh))}
                        FilledTonalButton(onClick={
                            result=try{
                                val clipboard=ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("Offline Office diagnostics",report))
                                R.string.office_debug_copied
                            }catch(_:Exception){R.string.office_debug_copy_failed}
                        },enabled=!working&&pending==null,modifier=Modifier.heightIn(min=48.dp)){Text(stringResource(R.string.office_debug_copy))}
                        Button(onClick={
                            pending=report.toByteArray(Charsets.UTF_8)
                            try{export.launch("Offline-Office-diagnostics.txt")}catch(_:Exception){pending?.fill(0);pending=null;result=R.string.office_debug_export_failed}
                        },enabled=!working&&pending==null,modifier=Modifier.heightIn(min=48.dp)){Text(stringResource(R.string.office_debug_export))}
                        TextButton(onClick={confirmClear=true},enabled=!working&&pending==null,modifier=Modifier.heightIn(min=48.dp)){Text(stringResource(R.string.office_debug_clear))}
                    }
                    result?.let{Text(stringResource(it),color=MaterialTheme.colorScheme.onSurfaceVariant)}
                    if(working)LinearProgressIndicator(Modifier.fillMaxWidth())
                    Surface(Modifier.fillMaxWidth().weight(1f),color=MaterialTheme.colorScheme.surfaceContainerLow,shape=MaterialTheme.shapes.large){
                        Text(report,Modifier.verticalScroll(rememberScrollState()).padding(12.dp),style=MaterialTheme.typography.bodyMedium.copy(textDirection=TextDirection.Ltr))
                    }
                }
            }
        }
    }
    if(confirmClear)AlertDialog(onDismissRequest={confirmClear=false},title={Text(stringResource(R.string.office_debug_clear_question))},
        text={Text(stringResource(R.string.office_debug_clear_help))},confirmButton={TextButton(onClick={OfficeDiagnostics.clear();report=OfficeDiagnostics.report(ctx);confirmClear=false;result=null}){Text(stringResource(R.string.office_debug_clear))}},
        dismissButton={TextButton(onClick={confirmClear=false}){Text(stringResource(R.string.office_cancel))}})
}
