package org.example.officeshell

import android.os.Bundle
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Process
import androidx.activity.compose.BackHandler
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextAlign
import android.os.SystemClock
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import android.os.Handler
import android.os.Looper
import org.example.officeshell.recovery.NativeRecoveryIndex
import org.example.officeshell.recovery.RecoveryCoordinator
import org.example.officeshell.recovery.TabSessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred

class MainActivity : ComponentActivity() {
    private val incoming=mutableStateListOf<IncomingOpen>()
    private val diagnosticsScope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private var diagnosticExport by mutableStateOf(DiagnosticsExportState.idle())
    private var diagnosticsVisible by mutableStateOf(false)
    private var diagnosticsResult by mutableStateOf<Int?>(null)
    private var restoredDiagnosticsPicker=false
    private var diagnosticsPickerToken:String?=null
    private var diagnosticsPicker:ActivityResultLauncher<String>?=null

    // Activity-owned registry key is stable for this operation across recreation. A new
    // operation gets a fresh key, so a late result from an abandoned picker cannot write it.
    private fun registerDiagnosticsPicker(token:String):ActivityResultLauncher<String>?{
        val launcher=activityResultRegistry.register("diagnostic-export-$token",ActivityResultContracts.CreateDocument("text/plain")){uri->
            receiveDiagnosticsResult(token,uri)
        }
        // Register may deliver a pending result synchronously on restoration.
        if(diagnosticsPickerToken!=token){launcher.unregister();return null}
        diagnosticsPicker=launcher
        return launcher
    }
    private fun forgetDiagnosticsPicker(){
        diagnosticsPickerToken=null
        diagnosticsPicker?.unregister()
        diagnosticsPicker=null
    }
    private fun receiveDiagnosticsResult(token:String,uri:Uri?){
        if(!DiagnosticsExportState.isCurrentToken(diagnosticsPickerToken,token))return
        restoredDiagnosticsPicker=false
        forgetDiagnosticsPicker()
        val selection=diagnosticExport.select(uri!=null)
        if(selection.action==DiagnosticsExportState.Action.IGNORE)return
        diagnosticExport=selection.next
        if(selection.action==DiagnosticsExportState.Action.CANCEL){
            diagnosticsResult=null
            return
        }
        diagnosticsVisible=true
        val report=selection.report
        if(selection.action!=DiagnosticsExportState.Action.WRITE||uri==null||report==null){
            diagnosticsResult=R.string.office_debug_export_interrupted
            return
        }
        diagnosticsScope.launch{
            val bytes=report.toByteArray(Charsets.UTF_8)
            try{
                val result=withContext(Dispatchers.IO){SafDocumentCopy.write(applicationContext,null,uri,bytes)}
                diagnosticsResult=if(result.status==SafCopyGate.Status.VERIFIED)R.string.office_debug_exported else R.string.office_debug_export_failed
            }catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(_:Exception){diagnosticsResult=R.string.office_debug_export_failed}
            finally{bytes.fill(0);diagnosticExport=DiagnosticsExportState.idle()}
        }
    }
    private fun startDiagnosticsExport(report:String){
        if(diagnosticExport.isBusy)return
        val staged=diagnosticExport.stage(report)
        if(staged==null){diagnosticsResult=R.string.office_debug_export_failed;return}
        diagnosticExport=staged
        diagnosticsResult=null
        val token=UUID.randomUUID().toString().replace("-","")
        diagnosticsPickerToken=token
        try{
            val launcher=registerDiagnosticsPicker(token)?:error("Picker registration unavailable")
            launcher.launch("Offline-Office-diagnostics.txt")
        }catch(_:Exception){
            forgetDiagnosticsPicker()
            diagnosticExport=DiagnosticsExportState.idle()
            diagnosticsResult=R.string.office_debug_export_failed
        }
    }
    private var documentSaveOperation=DocumentSaveOperation.idle()
    private var documentSavePicker:ActivityResultLauncher<String>?=null
    private var documentSaveCallback:((Uri?,()->Unit)->Unit)?=null
    private var restoredDocumentSavePicker=false
    private var documentSaveInterrupted by mutableStateOf(false)

    private fun registerDocumentSavePicker(token:String,mime:String):ActivityResultLauncher<String>?{
        val launcher=activityResultRegistry.register("document-save-$token",ActivityResultContracts.CreateDocument(mime)){uri->
            receiveDocumentSaveResult(token,uri)
        }
        if(!documentSaveOperation.matchesPicker(token)){launcher.unregister();return null}
        documentSavePicker=launcher
        return launcher
    }
    private fun forgetDocumentSavePicker(){
        documentSavePicker?.unregister()
        documentSavePicker=null
        documentSaveCallback=null
    }
    private fun receiveDocumentSaveResult(token:String,uri:Uri?){
        val live=documentSaveCallback
        val action=documentSaveOperation.select(token,uri!=null,live!=null)
        if(action==DocumentSaveOperation.Action.IGNORE)return
        restoredDocumentSavePicker=false
        forgetDocumentSavePicker()
        when(action){
            DocumentSaveOperation.Action.CANCEL->{
                documentSaveOperation=documentSaveOperation.finish(token)
                // A live cancelled copy can retain its exact unsaved snapshot, as before.
                live?.invoke(null){}
            }
            DocumentSaveOperation.Action.INTERRUPTED->{
                documentSaveOperation=documentSaveOperation.finish(token)
                documentSaveInterrupted=true
            }
            DocumentSaveOperation.Action.WRITE->{
                documentSaveOperation=documentSaveOperation.writing(token)
                if(live==null||uri==null){
                    documentSaveOperation=documentSaveOperation.finish(token)
                    documentSaveInterrupted=true
                }else{
                    live(uri){documentSaveOperation=documentSaveOperation.finish(token)}
                }
            }
            DocumentSaveOperation.Action.IGNORE->Unit
        }
    }
    private fun startDocumentSave(mime:String,name:String,callback:(Uri?,()->Unit)->Unit){
        check(!documentSaveOperation.isBusy){"Another Save copy is pending"}
        val token=UUID.randomUUID().toString().replace("-","")
        documentSaveOperation=checkNotNull(documentSaveOperation.begin(token))
        documentSaveCallback=callback
        documentSaveInterrupted=false
        try{
            val launcher=registerDocumentSavePicker(token,mime)?:error("Save picker registration unavailable")
            launcher.launch(name)
        }catch(e:Exception){
            forgetDocumentSavePicker()
            documentSaveOperation=documentSaveOperation.finish(token)
            throw e
        }
    }

    private fun enqueue(intent:Intent?) {
        val request=IncomingOpen.parse(intent) ?: return
        val uri=request.uri
        val granted=uri==null||try{checkUriPermission(uri,Process.myPid(),Process.myUid(),Intent.FLAG_GRANT_READ_URI_PERMISSION)==PackageManager.PERMISSION_GRANTED}catch(_:Exception){false}
        val checked=if(!granted) IncomingOpen(null,null,"The sending app did not grant read access. Open the document from Offline Office instead.") else request
        if(checked.uri!=null&&incoming.any{it.uri==checked.uri})return
        if(incoming.size>=4){incoming.removeAt(incoming.lastIndex);incoming.add(IncomingOpen(null,null,"Too many open requests. Open one document at a time."))}else incoming.add(checked)
    }
    override fun onNewIntent(intent:Intent){super.onNewIntent(intent);setIntent(intent);enqueue(intent)}
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        OfficeDiagnostics.initialize(applicationContext)
        diagnosticExport=DiagnosticsExportState.restore(savedInstanceState?.getString("diagnostic_export_phase"),savedInstanceState?.getString("diagnostic_export_report"))
        diagnosticsVisible=savedInstanceState?.getBoolean("diagnostic_export_visible")==true
        restoredDiagnosticsPicker=diagnosticExport.phase()==DiagnosticsExportState.Phase.PICKER
        if(diagnosticExport.phase()==DiagnosticsExportState.Phase.WRITING){
            // A prior write may have changed its selected destination. Never replay it or claim success.
            diagnosticExport=DiagnosticsExportState.idle()
            diagnosticsVisible=true
            diagnosticsResult=R.string.office_debug_export_interrupted
        }else if(restoredDiagnosticsPicker){
            diagnosticsVisible=true
            savedInstanceState?.getString("diagnostic_export_token")?.takeIf{DiagnosticsExportState.validToken(it)}?.let{token->
                diagnosticsPickerToken=token
                try{registerDiagnosticsPicker(token)}
                catch(_:Exception){forgetDiagnosticsPicker()}
            }
        }
        // Only the random operation marker/phase is restored; a document snapshot is never bundled or replayed.
        val savedCopyPhase=savedInstanceState?.getString("document_save_phase")
        documentSaveOperation=DocumentSaveOperation.restore(savedCopyPhase,savedInstanceState?.getString("document_save_token"))
        documentSaveInterrupted=savedInstanceState?.getBoolean("document_save_interrupted")==true
        restoredDocumentSavePicker=documentSaveOperation.phase()==DocumentSaveOperation.Phase.PICKER
        if(documentSaveOperation.phase()==DocumentSaveOperation.Phase.WRITING){
            documentSaveOperation=DocumentSaveOperation.idle()
            documentSaveInterrupted=true
        }else if(restoredDocumentSavePicker){
            // The CreateDocument result contract parses the same URI regardless of MIME.
            // Re-register the exact key, but never launch an old request or recreate its stage.
            val token=documentSaveOperation.token()
            if(token!=null)try{registerDocumentSavePicker(token,"application/octet-stream")}catch(_:Exception){forgetDocumentSavePicker()}
        }else if(savedCopyPhase!=null&&savedCopyPhase!=DocumentSaveOperation.Phase.IDLE.name){
            documentSaveInterrupted=true
        }
        // Recovery snapshots live in private noBackupFilesDir; never delete that directory on launch.
        // Each live session owns its staging file and explicitly closes it.
        if(savedInstanceState==null)enqueue(intent)
        setContent {
            OfficeShell(incoming,window,diagnosticsVisible,diagnosticExport.isBusy,diagnosticsResult,
                onShowDiagnostics={diagnosticsVisible=true},
                onCloseDiagnostics={if(!diagnosticExport.isBusy){diagnosticsVisible=false;diagnosticsResult=null}},
                onDiagnosticsExport=::startDiagnosticsExport,onClearDiagnosticsResult={diagnosticsResult=null},
                documentSaveInterrupted=documentSaveInterrupted,
                onDocumentSaveInterrupted={documentSaveInterrupted=true},
                onDismissDocumentSaveInterrupted={documentSaveInterrupted=false},
                onStartDocumentSave=::startDocumentSave)
        }
    }
    override fun onSaveInstanceState(outState:Bundle){
        super.onSaveInstanceState(outState)
        outState.putString("diagnostic_export_phase",diagnosticExport.phase().name)
        outState.putString("diagnostic_export_report",diagnosticExport.reportForSave())
        outState.putString("diagnostic_export_token",diagnosticsPickerToken)
        outState.putBoolean("diagnostic_export_visible",diagnosticsVisible)
        outState.putString("document_save_phase",documentSaveOperation.phase().name)
        outState.putString("document_save_token",documentSaveOperation.token())
        outState.putBoolean("document_save_interrupted",documentSaveInterrupted)
    }
    override fun onPostResume(){
        super.onPostResume()
        // A restored Activity can resume without a matching picker result (e.g. task recovery).
        // Do not leave a staged operation disabled indefinitely or replay it without a fresh choice.
        if(restoredDiagnosticsPicker){
            restoredDiagnosticsPicker=false
            forgetDiagnosticsPicker()
            diagnosticExport=DiagnosticsExportState.idle()
            diagnosticsVisible=true
            diagnosticsResult=R.string.office_debug_export_interrupted
        }
        // No pending result arrived on foreground recreation. Abandon the old key
        // and surface a retry; a later old callback cannot consume a fresh copy.
        if(restoredDocumentSavePicker){
            restoredDocumentSavePicker=false
            forgetDocumentSavePicker()
            documentSaveOperation=DocumentSaveOperation.idle()
            documentSaveInterrupted=true
        }
    }
    override fun onDestroy(){
        forgetDocumentSavePicker()
        forgetDiagnosticsPicker()
        diagnosticsScope.cancel()
        super.onDestroy()
    }
}
private data class Active(val name: String, val source: Uri, val session: DocumentSession)
private data class VerifiedCopy(val owner:DocumentSession,val uri:Uri)
private data class CraftSaveRequest(val owner:PdfSession,val controller:PdfCraftController,val revision:Long)
private data class SaveSnapshot(val source:Uri, val bytes:ByteArray, val kind:OfficeKind?, val epub:Boolean=false,val pdf:Boolean=false,val revision:Long=0,val owner:DocumentSession?=null,
                                val craft:Boolean=false,val craftConfirmation:PdfCraftSaveConfirmation?=null)

@Composable
private fun OfficeShell(incoming:MutableList<IncomingOpen>,systemWindow:android.view.Window,
                        showDiagnostics:Boolean,diagnosticExportBusy:Boolean,diagnosticsResult:Int?,
                        onShowDiagnostics:()->Unit,onCloseDiagnostics:()->Unit,onDiagnosticsExport:(String)->Unit,
                        onClearDiagnosticsResult:()->Unit,
                        documentSaveInterrupted:Boolean,onDocumentSaveInterrupted:()->Unit,
                        onDismissDocumentSaveInterrupted:()->Unit,
                        onStartDocumentSave:(String,String,(Uri?,()->Unit)->Unit)->Unit) {
    val ctx = LocalContext.current
    val resolver = ctx.contentResolver
    val scope = rememberCoroutineScope()
    val appearanceStore=remember{OfficeAppearanceStore(ctx.applicationContext)}
    var appearance by remember{mutableStateOf(appearanceStore.load())}
    var active by remember { mutableStateOf<Active?>(null) }
    var focusMode by remember(active?.session){mutableStateOf(active?.session is PdfSession)}
    var text by remember { mutableStateOf("") }
    val textHistory=remember{TextEditHistory()}
    var undoAvailable by remember{mutableStateOf(false)}
    var redoAvailable by remember{mutableStateOf(false)}
    var editRevision by remember{mutableLongStateOf(0L)}
    var exportedRevision by remember{mutableLongStateOf(0L)}
    var busy by remember { mutableStateOf(false) }
    var epubImagePick by remember { mutableStateOf<EpubImagePickTicket?>(null) }
    var epubImageRefresh by remember { mutableLongStateOf(0L) }
    var epubDraftDirty by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("Open a local text, EPUB, DOCX, XLSX or PPTX file.") }
    var confirmDiscard by remember { mutableStateOf(false) }
    var afterDiscard by remember { mutableStateOf<(() -> Unit)?>(null) }
    var recent by remember { mutableStateOf(listOf<OfficeRecent>()) }
    var homeMessage by remember { mutableStateOf<String?>(null) }
    val recentStore=remember{RecentFilesStore(ctx.applicationContext)}
    LaunchedEffect(Unit){
        runCatching{withContext(Dispatchers.IO){recentStore.load()}}.getOrNull()?.let{stored->
            recent=(recent+stored).distinctBy{it.source}.take(RecentFilesStore.MAX)
        }
    }
    fun forgetRecent(uri:Uri){
        scope.launch{
            try{withContext(Dispatchers.IO){recentStore.forget(uri)};recent=recent.filter{it.source!=uri}}
            catch(e:Exception){homeMessage="Could not forget recent file: ${e.message.orEmpty().take(100)}"}
        }
    }
    var notebookOpen by remember { mutableStateOf(false) }
    var notebookIncoming by remember { mutableStateOf<Uri?>(null) }
    var pdfPrepared by remember { mutableStateOf<ByteArray?>(null) }
    var pdfDraftDirty by remember{mutableStateOf(false)}
    var pdfCraftController by remember{mutableStateOf<PdfCraftController?>(null)}
    var craftSaveRequest by remember{mutableStateOf<CraftSaveRequest?>(null)}
    var craftCheckOwner by remember{mutableStateOf<PdfCraftController?>(null)}
    var craftPickerOwner by remember{mutableStateOf<PdfCraftController?>(null)}
    var tabManager by remember { mutableStateOf<TabSessionManager?>(null) }
    var tabState by remember { mutableStateOf<TabSessionManager.State?>(null) }
    var managerStarting by remember{mutableStateOf(true)}
    val recoveries=tabState?.savedRecoveries.orEmpty()
    val factoryScope=remember{CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)}
    val hostAlive=remember{AtomicBoolean(true)}
    val epubCommitGate=remember{Any()}
    var recoveryCoordinator by remember { mutableStateOf<RecoveryCoordinator?>(null) }
    var recoveryLabel by remember { mutableStateOf<String?>(null) }
    var pendingRecoveryDelete by remember { mutableStateOf<NativeRecoveryIndex.Entry?>(null) }
    val mainThread=remember{Handler(Looper.getMainLooper())}
    var pendingExternal by remember { mutableStateOf<IncomingOpen?>(null) }
    var saveSnapshot by remember { mutableStateOf<SaveSnapshot?>(null) }
    var failedSaveSnapshot by remember { mutableStateOf<SaveSnapshot?>(null) }
    var verifiedCopy by remember { mutableStateOf<VerifiedCopy?>(null) }
    var docxController by remember { mutableStateOf<DocxController?>(null) }
    val currentActive by rememberUpdatedState(active)
    // Ownership is installed synchronously before the first suspended
    // snapshot, not copied only when Compose next recomposes.
    val ownedManager=remember{AtomicReference<TabSessionManager?>(null)}
    DisposableEffect(Unit) { onDispose {
        synchronized(epubCommitGate){hostAlive.set(false);epubImagePick?.cancel()}
        val mgr=ownedManager.getAndSet(null)
        if(mgr!=null)mgr.releaseAfterHostDestroyed{factoryScope.cancel()}
        // A non-managed PDF or read-only text owns only its own immutable staging.
        val current=currentActive
        if(current?.session is PdfSession || (current?.session as? TextSession)?.editable==false) current?.session?.close()
        // If manager is still constructing, its factory scope completion handles release.
    } }
    suspend fun awaitTab(action:((Result<TabSessionManager.State>)->Unit)->Unit):TabSessionManager.State {
        val deferred=CompletableDeferred<Result<TabSessionManager.State>>()
        action{deferred.complete(it)}
        return deferred.await().getOrThrow()
    }
    fun installRecovery(opened:NativeRecoveryIndex.Opened,selected:Active){
        recoveryCoordinator=RecoveryCoordinator(opened.session,
            dispatchEditor={task->mainThread.post(task)},
            capture={done->
                if(active!==selected) done(Result.failure(IllegalStateException("Document changed")))
                else when(val engine=selected.session){
                    is TextSession->done(runCatching{engine.encode(text)})
                    is EpubSession->factoryScope.launch{done(runCatching{withContext(Dispatchers.IO){engine.export()}})}
                    is WebDocumentSession->docxController?.requestRecoverySnapshot(done) ?: done(Result.failure(IllegalStateException("Editor unavailable")))
                    else->done(Result.failure(IllegalStateException("Unsupported recovery format")))
                }
            },
            onState={state->
                if(active===selected) recoveryLabel=when(state){
                    RecoveryCoordinator.State.DIRTY->"Private recovery pending"
                    RecoveryCoordinator.State.CHECKPOINTING->"Saving private recovery…"
                    RecoveryCoordinator.State.VERIFIED->"Private recovery verified"
                    RecoveryCoordinator.State.FAILED->"Recovery failed; editing remains open. Save a copy or retry."
                    RecoveryCoordinator.State.PARKED->"Private recovery retained"
                }
            })
        recoveryLabel=if(opened.restored.rejectedGenerations>0) "Recovered an earlier valid generation" else "Private recovery ready"
    }
    fun noteEdit(){
        if(active==null)return
        editRevision=Math.addExact(editRevision,1L)
        recoveryCoordinator?.changed()
    }
    fun allowEpubDocumentAction():Boolean{
        if(epubDraftDirty){message="Apply or cancel the current EPUB draft first.";return false}
        return true
    }
    suspend fun parkRecovery(){
        val manager=tabManager?:return
        if(tabState?.hotId!=null)awaitTab{manager.parkHot(it)}
    }
    fun restoreRecovery(id:String){
        if(epubImagePick!=null||!allowEpubDocumentAction())return
        val manager=tabManager?:return;busy=true
        scope.launch {
            try{awaitTab{manager.activate(id,it)};homeMessage=null}
            catch(e:Exception){message="Recovery could not be opened: ${e.message.orEmpty().take(140)}";if(active==null)homeMessage=message}
            finally{busy=false}
        }
    }

    fun closeCurrent() {
        epubImagePick?.cancel();epubImagePick=null;epubDraftDirty=false
        docxController?.close(); docxController=null
        pdfCraftController?.close();pdfCraftController=null;craftSaveRequest=null;craftCheckOwner=null;craftPickerOwner=null
        saveSnapshot?.craftConfirmation?.finish(false)
        pdfPrepared?.fill(0);pdfPrepared=null;pdfDraftDirty=false
        recoveryCoordinator=null;recoveryLabel=null
        active?.session?.close(); active=null; text="";editRevision=0L;exportedRevision=0L;textHistory.clear();undoAvailable=false;redoAvailable=false; saveSnapshot?.bytes?.fill(0); saveSnapshot=null
        failedSaveSnapshot?.bytes?.fill(0);failedSaveSnapshot=null;verifiedCopy=null
        message="Open a local text, EPUB, DOCX, XLSX or PPTX file."
    }
    fun createManagedEditor(opened:NativeRecoveryIndex.Opened,done:(Result<TabSessionManager.HotEditor>)->Unit){
        factoryScope.launch{
            var partial:DocumentSession?=null
            try{
                val restored=withContext(Dispatchers.IO){
                    val dir=File(ctx.cacheDir,"office-sessions");val bytes=opened.restored.bytes
                    val engine=try{when(opened.entry.kind){
                        NativeRecoveryIndex.Kind.TEXT->TextAdapter.load(bytes.inputStream()).also{require(it.editable)}
                        NativeRecoveryIndex.Kind.EPUB->EpubSession.load(bytes.inputStream(),dir)
                        NativeRecoveryIndex.Kind.DOCX->DocxSession.load(bytes.inputStream(),dir)
                        NativeRecoveryIndex.Kind.XLSX->SheetSession.load(bytes.inputStream(),dir)
                        NativeRecoveryIndex.Kind.PPTX->DeckSession.load(bytes.inputStream(),dir)
                        NativeRecoveryIndex.Kind.ODT->OdfSession.load(bytes.inputStream(),dir,OfficeKind.ODT)
                        NativeRecoveryIndex.Kind.ODS->OdfSession.load(bytes.inputStream(),dir,OfficeKind.ODS)
                    }}finally{bytes.fill(0)}
                    partial=engine
                    Active(opened.entry.name,if(opened.entry.sourceUri.isEmpty())Uri.EMPTY else Uri.parse(opened.entry.sourceUri),engine)
                }
                check(hostAlive.get()){ "Editor host closed" }
                // Manager disposed the previous hot editor before invoking this factory.
                closeCurrent()
                active=restored;text=(restored.session as? TextSession)?.text.orEmpty()
                editRevision=if(opened.restored.differsFromOriginal)1L else 0L;exportedRevision=0L
                installRecovery(opened,restored)
                val coord=checkNotNull(recoveryCoordinator)
                message=if(opened.restored.differsFromOriginal)"Opened verified private recovery; original unchanged." else when(restored.session){is TextSession->"UTF-8 editing enabled; save to a new file.";is EpubSession->"Opening EPUB3 editor.";is WebDocumentSession->"Opening local Office editor.";else->"Opening document."}
                partial=null
                done(Result.success(object:TabSessionManager.HotEditor{
                    override fun park(done:(Result<Unit>)->Unit)=coord.park(done)
                    override fun dispose(){if(active===restored)closeCurrent()else restored.session.close()}
                    override fun releaseAfterHostDestroyed(done:()->Unit){
                        coord.releaseAfterHostDestroyed{
                            mainThread.post{try{if(active===restored)closeCurrent()else restored.session.close()}finally{done()}}
                        }
                    }
                }))
            }catch(e:Exception){partial?.close();done(Result.failure(e))}
        }
    }
    LaunchedEffect(Unit){
        // Launch a lifecycle-independent completion path; manager owns its writer until callback.
        factoryScope.launch{
            try{
                val mgr=withContext(Dispatchers.IO){TabSessionManager.acquireForHost(File(ctx.noBackupFilesDir,"recovery"),
                    dispatchEditor={task->mainThread.post(task)},
                    createEditor={opened,done->createManagedEditor(opened,done)},
                    onState={state->if(hostAlive.get())tabState=state},hostAlive={hostAlive.get()})}
                if(mgr==null){factoryScope.cancel();return@launch}
                if(!hostAlive.get()){mgr.releaseAfterHostDestroyed{factoryScope.cancel()};return@launch}
                if(!ownedManager.compareAndSet(null,mgr)){mgr.releaseAfterHostDestroyed();error("Private tab manager already installed")}
                if(!hostAlive.get()){
                    // A concurrently disposing host either owns the teardown
                    // already, or this branch must release the late owner.
                    if(ownedManager.compareAndSet(mgr,null))mgr.releaseAfterHostDestroyed{factoryScope.cancel()}
                    return@launch
                }
                tabManager=mgr
                val initialState=awaitTab{mgr.snapshot(it)}
                if(!hostAlive.get())return@launch
                tabState=initialState
                // Reopen only the last hot document, and never race an explicit incoming file.
                if(incoming.isEmpty()&&tabState?.lastActiveId!=null)awaitTab{mgr.restoreLast(it)}
            }catch(e:Exception){if(hostAlive.get())homeMessage="Private tabs unavailable: ${e.message.orEmpty().take(120)}"}
            finally{if(hostAlive.get())managerStarting=false}
        }
    }
    fun readBounded(uri:Uri,cap:Int,preview:Boolean=false):ByteArray {
        val stream=resolver.openInputStream(uri)?:throw LocalDocumentInput.Refusal(LocalDocumentInput.Code.ACCESS,"File access is unavailable. Choose the file again from local storage.")
        return stream.use{LocalDocumentInput.read(it,cap,preview,allowEmpty=preview)}
    }
    fun open(uri: Uri,mimeHint:String?=null,explicitPicker:Boolean=false) {
        if(epubImagePick!=null||!allowEpubDocumentAction())return
        OfficeDiagnostics.record(DiagnosticEvent.OPEN_REQUEST)
        if(!ImportPolicy.acceptableUri(uri.scheme,uri.authority)){OfficeDiagnostics.record(DiagnosticEvent.OPEN_REFUSED,code="INVALID_URI");message="Only granted content documents are supported.";if(active==null)homeMessage=message;return}
        val previousCraft=pdfCraftController
        previousCraft?.setParentBlocked(true)
        busy=true;message="Opening document…"
        scope.launch{
            var diagnosticFormat=DiagnosticFormat.GENERAL
            try{
                val picked=withContext(Dispatchers.IO){
                    var rawName:String?=null
                    try{resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use{cursor->
                        if(cursor.moveToFirst()){val n=cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);if(n>=0&&!cursor.isNull(n))rawName=cursor.getString(n)}
                    }}catch(_:IllegalArgumentException){}
                    val fallback=uri.lastPathSegment?.takeIf{ImportPolicy.recognizedSuffix(it)}
                    // SIZE metadata may be stale or absent. Do not reject a valid small
                    // provider stream merely because its advisory SIZE is inaccurate;
                    // all actual byte reads below enforce the independent hard cap.
                    val named=rawName?.takeIf{it.isNotBlank()}
                    val chosenName=if(named==null||named.substringAfterLast('.',"").isEmpty())fallback?:named else named
                    val reported=try{resolver.getType(uri)}catch(_:IllegalArgumentException){null}
                    ImportPolicy.select(chosenName,reported,mimeHint,null)
                }
                diagnosticFormat=DiagnosticFormat.fromName(picked.kind.name)
                if(picked.kind==ImportPolicy.Kind.NOTEBOOK){parkRecovery();closeCurrent();notebookIncoming=uri;notebookOpen=true;return@launch}
                if(picked.kind==ImportPolicy.Kind.PDF){
                    // withContext can be cancelled after the reader is created
                    // but before it is returned to this UI continuation.
                    // Retain ownership until the actual Active handoff succeeds.
                    val pending=AtomicReference<PdfSession?>(null)
                    try {
                        val engine=withContext(Dispatchers.IO){PdfSession.load(resolver.openInputStream(uri)?:error("Unable to read PDF"),File(ctx.cacheDir,"office-sessions")).also{pending.set(it)}}
                        parkRecovery()
                        closeCurrent();active=Active(picked.name,uri,engine);pending.compareAndSet(engine,null)
                        message="PDF ready to read · ${engine.reader.pageCount} pages. Edit availability is checked separately."
                        OfficeDiagnostics.record(DiagnosticEvent.PDF_READER_READY,DiagnosticFormat.PDF)
                    } finally {pending.getAndSet(null)?.close()}
                }else if(picked.kind==ImportPolicy.Kind.TEXT){
                    val bytes=withContext(Dispatchers.IO){readBounded(uri,TextAdapter.EDIT_LIMIT,preview=true)}
                    try{
                        val engine=withContext(Dispatchers.IO){TextAdapter.load(bytes.inputStream())}
                        if(!engine.editable){parkRecovery();closeCurrent();active=Active(picked.name,uri,engine);text=engine.text;message=engine.explanation?:"Read-only preview"}
                        else {
                            val manager=tabManager?:error("Private tabs unavailable; cannot safely open editable text.")
                            awaitTab{done->manager.open(picked.name,NativeRecoveryIndex.Kind.TEXT,uri.toString(),{bytes.copyOf()},done)}
                        }
                    }finally{bytes.fill(0)}
                }else{
                    val manager=tabManager?:error("Private tabs unavailable; cannot safely open editable Office documents.")
                    val kind=when(picked.kind){
                        ImportPolicy.Kind.DOCX->NativeRecoveryIndex.Kind.DOCX
                        ImportPolicy.Kind.XLSX->NativeRecoveryIndex.Kind.XLSX
                        ImportPolicy.Kind.PPTX->NativeRecoveryIndex.Kind.PPTX
                        ImportPolicy.Kind.ODT->NativeRecoveryIndex.Kind.ODT
                        ImportPolicy.Kind.ODS->NativeRecoveryIndex.Kind.ODS
                        ImportPolicy.Kind.EPUB->NativeRecoveryIndex.Kind.EPUB
                        else->error("Unsupported format")
                    }
                    val cap=if(kind==NativeRecoveryIndex.Kind.EPUB)EpubSession.LIMIT else DocxPolicy.maxBytes(OfficeKind.valueOf(kind.name),officeLowRam(ctx))
                    awaitTab{done->manager.open(picked.name,kind,uri.toString(),{readBounded(uri,cap)},done)}
                }
                // Native package/session validation succeeded; a web editor
                // has its own subsequent WEB_STATE/WEB_FAILURE readiness events.
                OfficeDiagnostics.record(DiagnosticEvent.OPEN_READY,diagnosticFormat)
                val format=OfficeFormat.detect(picked.name,active?.session?.family?:Family.OTHER)
                val entry=try{withContext(Dispatchers.IO){recentStore.record(uri,picked.name,format,explicitPicker)}}catch(_:Exception){OfficeRecent(picked.name,uri,format)}
                recent=(listOf(entry)+recent.filter{it.source!=uri}).take(RecentFilesStore.MAX);homeMessage=null
            }catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(e:Exception){
                if(e is PdfReadFailure)OfficeDiagnostics.pdfFailure(DiagnosticEvent.PDF_READER_FAILURE,e.kind.name)
                OfficeDiagnostics.openFailure(e,diagnosticFormat)
                val detail=if(e is PdfReadFailure)e.message.orEmpty() else LocalDocumentInput.userDetail(e)
                message="Could not open file: $detail";if(active==null)homeMessage=message
            }
            finally{
                busy=false
                if(pdfCraftController===previousCraft)previousCraft?.setParentBlocked(false)
            }
        }
    }
    fun retainFailed(snapshot:SaveSnapshot){
        // A canceled/failed SAF copy is never acknowledged as a web save.
        snapshot.craftConfirmation?.finish(false)
        if(failedSaveSnapshot?.bytes !== snapshot.bytes) failedSaveSnapshot?.bytes?.fill(0)
        failedSaveSnapshot=if(snapshot.craftConfirmation==null)snapshot else snapshot.copy(craftConfirmation=null)
    }
    fun saveTo(uri:Uri?,finished:()->Unit) {
        val snapshot=saveSnapshot
        if(snapshot==null){if(uri!=null)onDocumentSaveInterrupted();finished();return}
        saveSnapshot=null
        // Cancel/refusal keeps the exact verified stage for another Save copy.
        if(uri==null){retainFailed(snapshot);finished();return}
        if(active?.session!==snapshot.owner){snapshot.craftConfirmation?.finish(false);snapshot.bytes.fill(0);message="Document changed; choose Save copy again.";finished();return}
        val diagnosticFormat=DiagnosticFormat.fromSession(snapshot.owner)
        OfficeDiagnostics.record(DiagnosticEvent.SAVE_REQUEST,diagnosticFormat)
        busy=true
        scope.launch {
            try {
                val result=withContext(Dispatchers.IO){SafDocumentCopy.write(ctx.applicationContext,snapshot.source,uri,snapshot.bytes)}
                if(result.status==SafCopyGate.Status.VERIFIED){
                    OfficeDiagnostics.record(DiagnosticEvent.SAVE_VERIFIED,diagnosticFormat)
                    val current=active
                    if(current!=null && current.session===snapshot.owner){
                        exportedRevision=maxOf(exportedRevision,snapshot.revision)
                        if(snapshot.craft&&editRevision==snapshot.revision)pdfDraftDirty=false
                        if(current.session is TextSession && recoveryCoordinator==null) active=current.copy(session=current.session.copy(text=text))
                        if(snapshot.epub)(current.session as? EpubSession)?.verifiedExport()
                        // Only the exact SAF-verified output is offered for reopening.
                        // A cancelled, refused or partial destination is never listed.
                        verifiedCopy=VerifiedCopy(checkNotNull(active).session,uri)
                        val format=OfficeFormat.detect(current.name,current.session.family)
                        val fallback=if(current.source==Uri.EMPTY)current.name else "edited-${current.name}"
                        scope.launch {
                            val entry=withContext(Dispatchers.IO){
                                try{
                                    val display=resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use{cursor->
                                        if(cursor.moveToFirst()&&!cursor.isNull(0))cursor.getString(0)else null
                                    }
                                    // ACTION_CREATE_DOCUMENT is explicit owner selection. Keep
                                    // only a verified durable read grant, never write access.
                                    recentStore.record(uri,display?.takeIf{it.isNotBlank()}?:fallback,format,true)
                                }catch(_:Exception){null}
                            }
                            if(entry?.persisted==true)
                                recent=(listOf(entry)+recent.filter{it.source!=uri}).take(RecentFilesStore.MAX)
                        }
                    }
                    // Only verified provider readback is permitted to resolve the
                    // nonce-bound PDFCraft save as successful.
                    snapshot.craftConfirmation?.finish(true)
                    if(failedSaveSnapshot?.bytes!==snapshot.bytes)failedSaveSnapshot?.bytes?.fill(0)
                    failedSaveSnapshot=null;snapshot.bytes.fill(0)
                    message=if(editRevision>exportedRevision)"Saved an earlier verified copy. Newer edits remain in the editor." else "Saved copy verified byte-for-byte. The original source was not modified."
                }else {
                    OfficeDiagnostics.saveFailure(result,diagnosticFormat)
                    retainFailed(snapshot)
                    message=SafCopyGate.failureMessage(result,snapshot.epub)
                }
            }catch(e:kotlinx.coroutines.CancellationException){
                // Cancellation is not verification; keep existing private checkpoint/stage.
                retainFailed(snapshot);throw e
            }catch(e:Exception){
                OfficeDiagnostics.record(DiagnosticEvent.SAVE_FAILURE,diagnosticFormat,"OTHER")
                retainFailed(snapshot)
                message="Save not verified: provider operation failed. Destination may be partial; original unchanged; working copy retained."
            }finally{busy=false;finished()}
        }
    }
    // Separate read-only image document request. No ticket is persisted
    // across recreation; an orphaned picker result cannot edit a new session.
    val imagePicker=rememberLauncherForActivityResult(EpubLocalPngPicker()){uri->
        val ticket=epubImagePick ?: return@rememberLauncherForActivityResult
        if(!ticket.waiting())return@rememberLauncherForActivityResult
        if(uri==null){ticket.cancel();epubImagePick=null;return@rememberLauncherForActivityResult}
        val owner=active
        if(!hostAlive.get()||owner==null||owner.session !is EpubSession||uri==owner.source||busy||managerStarting||tabState?.busy==true||saveSnapshot!=null||
            !ticket.start(owner,recoveryCoordinator,tabState?.hotId,editRevision)){
            ticket.cancel();epubImagePick=null;message="Image selection expired; original unchanged."
            return@rememberLauncherForActivityResult
        }
        val engine=owner.session
        val coord=ticket.recovery as RecoveryCoordinator
        busy=true
        factoryScope.launch{
            var supplied:ByteArray?=null
            try{
                val bytes=withContext(Dispatchers.IO){readGrantedEpubPicture(ctx.applicationContext,uri,ticket.selection)}
                supplied=bytes
                check(hostAlive.get()&&epubImagePick===ticket&&!managerStarting&&tabState?.busy!=true&&saveSnapshot==null&&ticket.reading(active,recoveryCoordinator,tabState?.hotId,editRevision)){"Image selection expired"}
                withContext(Dispatchers.IO){
                    engine.replacePngForUi(ticket.selection,bytes,
                        stillCurrent={hostAlive.get()&&ticket.workerActive()},
                        changed={synchronized(epubCommitGate){check(hostAlive.get()){ "Book closed" };coord.changed()}},commitOwner={hostAlive.get()&&ticket.committed()})
                }
                // The private model signals recovery in the commit path,
                // before returning to the UI. Advance the matching host
                // revision exactly once (do not post a second dirty event).
                if(hostAlive.get()&&epubImagePick===ticket&&ticket.completed(active,recoveryCoordinator,tabState?.hotId,editRevision)){
                    editRevision=Math.addExact(editRevision,1L)
                    epubImageRefresh=Math.addExact(epubImageRefresh,1L)
                    message="Edit applied in private session. Save copy to keep it."
                }
            }catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(e:Exception){
                if(hostAlive.get()&&epubImagePick===ticket)message=if(ticket.selection.fit)"Image edit rejected: ${e.message.orEmpty().take(160)}. Original unchanged." else "Image replacement rejected; choose a valid PNG of the same dimensions and color type. Original unchanged."
            }catch(_:OutOfMemoryError){
                if(hostAlive.get()&&epubImagePick===ticket)message="Image is too large to edit. Original unchanged."
            }finally{
                supplied?.fill(0)
                if(epubImagePick===ticket){ticket.cancel();epubImagePick=null;busy=false}
            }
        }
    }
    fun beginEpubImagePick(book:EpubSession,selection:EpubImageSelection){
        val owner=active;val coord=recoveryCoordinator;val hot=tabState?.hotId
        if(!hostAlive.get()||!allowEpubDocumentAction()||owner==null||owner.session!==book||coord==null||hot==null||busy||managerStarting||
            tabState?.busy==true||saveSnapshot!=null||epubImagePick!=null||confirmDiscard||pendingRecoveryDelete!=null||notebookOpen)return
        val ticket=EpubImagePickTicket(owner,coord,hot,editRevision,selection)
        epubImagePick=ticket
        try{imagePicker.launch(if(selection.fit)arrayOf(EpubImagePolicy.MIME,"image/jpeg") else arrayOf(EpubImagePolicy.MIME))}
        catch(_:Exception){if(epubImagePick===ticket){ticket.cancel();epubImagePick=null;message="Could not open the image picker."}}
    }
    // The edit transaction runs in the host scope, not a child panel's composition.
    // A successful commit schedules recovery before it can return, even if the panel is disposed.
    fun applyEpubAuthoring(book:EpubSession,request:EpubSession.AuthorRequest,onCommitted:(EpubSession.Snapshot)->Unit){
        val owner=active;val coord=recoveryCoordinator;val hot=tabState?.hotId;val revision=editRevision
        if(!hostAlive.get()||owner==null||owner.session!==book||coord==null||hot==null||busy||managerStarting||tabState?.busy==true||saveSnapshot!=null||epubImagePick!=null)return
        busy=true
        factoryScope.launch{
            try{
                val result=withContext(Dispatchers.IO){book.authorForUi(request,stillCurrent={hostAlive.get()},commit={synchronized(epubCommitGate){check(hostAlive.get()){ "Book closed" };coord.changed()}})}
                if(hostAlive.get()&&active===owner&&recoveryCoordinator===coord&&tabState?.hotId==hot&&editRevision==revision){
                    editRevision=Math.addExact(editRevision,1L);epubDraftDirty=false;onCommitted(result);message="Edit applied in private session. Save copy to keep it."
                }
            }catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(e:Exception){if(hostAlive.get()&&active===owner)message="Edit rejected: ${e.message.orEmpty().take(180)}. Original unchanged."}
            catch(_:OutOfMemoryError){if(hostAlive.get()&&active===owner)message="Book exceeds editing memory budget. Original unchanged."}
            finally{if(hostAlive.get()&&active===owner)busy=false}
        }
    }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri->
        val owner=craftPickerOwner;craftPickerOwner=null
        // Result dispatch and open() are on the main thread. Clear the
        // picker-only lock even for an invalid/refused result; open() takes
        // its own synchronous lock before staging a valid document.
        if(pdfCraftController===owner)owner?.setParentBlocked(false)
        if(uri!=null)open(uri,explicitPicker=true)
    }
    // Each actual launch gets an Activity-owned unique operation key. The live
    // snapshot and result callback never survive process reclamation.
    class SaveLauncher(private val mime:String){
        fun launch(name:String)=onStartDocumentSave(mime,name,::saveTo)
    }
    val textSaver=SaveLauncher("text/plain")
    val docxSaver=SaveLauncher(DocxPolicy.MIME)
    val xlsxSaver=SaveLauncher(OfficeKind.XLSX.mime)
    val pptxSaver=SaveLauncher(OfficeKind.PPTX.mime)
    val odtSaver=SaveLauncher(OfficeKind.ODT.mime)
    val odsSaver=SaveLauncher(OfficeKind.ODS.mime)
    val pdfSaver=SaveLauncher("application/pdf")
    val epubSaver=SaveLauncher(EpubSession.MIME)
    fun launchPdfCopy(selected:Active,snapshot:SaveSnapshot){
        saveSnapshot=snapshot
        try{pdfSaver.launch("edited-${selected.name.substringBeforeLast('.')}.pdf")}
        catch(_:Exception){saveSnapshot=null;retainFailed(snapshot);message="Could not open Save copy. The verified working copy is retained."}
    }
    fun fromPdfCraft(book:PdfSession,bytes:ByteArray,confirm:(Boolean)->Unit){
        val ack=PdfCraftSaveConfirmation(confirm)
        val selected=active?:run{ack.finish(false);bytes.fill(0);return}
        val request=craftSaveRequest
        if(!hostAlive.get()||selected.session!==book||request==null||request.owner!==book||
            request.controller!==pdfCraftController||request.revision!=editRevision||
            saveSnapshot!=null||busy||bytes.size !in 1..PdfSession.EDIT_LIMIT||!PdfReadPolicy.hasPdfHeader(bytes)){
            ack.finish(false);bytes.fill(0)
            if(request?.owner===book)craftSaveRequest=null
            if(active?.session===book)message="PDF export was rejected. The original and current editor are unchanged."
            return
        }
        craftSaveRequest=null
        // The dedicated controller already independently validated these exact
        // bytes against the source SHA and actual readable PDF output.
        val snapshot=SaveSnapshot(selected.source,bytes,null,pdf=true,revision=request.revision,
            owner=book,craft=true,craftConfirmation=ack)
        launchPdfCopy(selected,snapshot)
    }
    fun requestPdfCraftSave(book:PdfSession,controller:PdfCraftController){
        if(controller.awaitingSave||controller.checkingDraft||controller.parentBlocked||craftCheckOwner!=null||!controller.ready||saveSnapshot!=null||busy)return
        val request=CraftSaveRequest(book,controller,editRevision)
        craftSaveRequest=request
        try{controller.requestSave()}
        catch(_:Exception){if(craftSaveRequest===request)craftSaveRequest=null;message="Could not prepare PDF copy. Your edits remain in the editor."}
        if(!controller.awaitingSave&&craftSaveRequest===request)craftSaveRequest=null
    }
    /** An unapplied web edit/dialog may not yet have sent a committed dirty
     * event. Query the actual current controller before navigation. Unknown
     * or failed queries are fail-closed and require explicit discard. */
    fun guardCraftNavigation(action:()->Unit){
        val controller=pdfCraftController
        val owner=active?.session
        if(controller==null||owner !is PdfSession||!controller.everReady){action();return}
        if(controller.awaitingSave||controller.checkingDraft||controller.parentBlocked||craftCheckOwner!=null){message="Please wait for the current document operation.";return}
        craftCheckOwner=controller
        controller.checkDraft{hasDraft->
            if(craftCheckOwner!==controller)return@checkDraft
            craftCheckOwner=null
            if(active?.session!==owner||pdfCraftController!==controller)return@checkDraft
            if(hasDraft){afterDiscard=action;pendingExternal=null;confirmDiscard=true}else action()
        }
    }
    LaunchedEffect(pdfCraftController,pdfCraftController?.awaitingSave){
        if(pdfCraftController?.awaitingSave!=true)craftSaveRequest=null
    }
    fun saveEpub() {
        val selected=active ?: return; val book=selected.session as? EpubSession ?: return;val requestedRevision=editRevision;busy=true
        scope.launch { try {val bytes=withContext(Dispatchers.IO){book.export()};if(active !== selected){bytes.fill(0);return@launch};saveSnapshot=SaveSnapshot(selected.source,bytes,null,true,revision=requestedRevision,owner=selected.session);epubSaver.launch(if(selected.source==Uri.EMPTY)selected.name else "edited-${selected.name.substringBeforeLast('.')}.epub")}catch(e:Exception){saveSnapshot?.bytes?.fill(0);saveSnapshot=null;message="EPUB export rejected: ${e.message.orEmpty().take(200)}"}finally{busy=false} }
    }
    fun fromDocx(data:ByteArray) {
        val selected=active ?: run {data.fill(0);return}
        if(selected.session !is WebDocumentSession || busy) {data.fill(0);return}
        val kind=selected.session.kind
        val requestedRevision=editRevision;busy=true
        scope.launch {
            try {
                val bytes=withContext(Dispatchers.IO) {
                    val result=data
                    val dir=File(ctx.cacheDir,"office-sessions"); dir.mkdirs()
                    val check=File.createTempFile("output-",".${kind.extension}",dir)
                    try { check.writeBytes(result); DocxPolicy.validate(check,kind); when(kind){OfficeKind.PPTX->DeckExportPolicy.verify(selected.session.staged,check);OfficeKind.ODT,OfficeKind.ODS->OdfPackagePolicy.verify(selected.session.staged,check,kind.extension);else->OfficePreservationPolicy.verify(selected.session.staged,check,kind)} } finally { check.delete() }
                    result
                }
                if(active !== selected) { bytes.fill(0); return@launch }
                saveSnapshot=SaveSnapshot(selected.source,bytes,kind,revision=requestedRevision,owner=selected.session)
                val destination=if(selected.source==Uri.EMPTY)selected.name else "edited-${selected.name.substringBeforeLast('.')}.${kind.extension}"
                when(kind) { OfficeKind.DOCX -> docxSaver.launch(destination); OfficeKind.XLSX -> xlsxSaver.launch(destination); OfficeKind.PPTX -> pptxSaver.launch(destination); OfficeKind.ODT -> odtSaver.launch(destination); OfficeKind.ODS -> odsSaver.launch(destination) }
            } catch(e:Exception) { if(saveSnapshot?.bytes===data)saveSnapshot=null;data.fill(0);message="${kind.label} save blocked: ${e.message.orEmpty().take(240)}" }
            finally { busy=false }
        }
    }
    val session=active?.session as? TextSession
    val docx=active?.session as? WebDocumentSession
    val epub=active?.session as? EpubSession
    val pdf=active?.session as? PdfSession
    val dirty=editRevision>exportedRevision||pdfDraftDirty||pdfCraftController?.dirty==true
    fun choose(close:Boolean=false,types:Array<String> = arrayOf("*/*"),recentUri:Uri?=null,newBlank:Boolean=false,newOffice:NativeRecoveryIndex.Kind?=null) {
        if(epubImagePick!=null||!allowEpubDocumentAction())return
        if(pdfCraftController?.awaitingSave==true||pdfCraftController?.checkingDraft==true||pdfCraftController?.parentBlocked==true||craftCheckOwner!=null||craftPickerOwner!=null)return
        val action:()->Unit = {
            when {
                close -> { val owner=pdfCraftController;owner?.setParentBlocked(true);busy=true;scope.launch{try{val manager=tabManager;val id=tabState?.hotId;if(manager!=null&&id!=null)awaitTab{manager.close(id,it)}else closeCurrent()}catch(e:Exception){message="Cannot close safely: ${e.message.orEmpty().take(140)}. Retry recovery or save a copy."}finally{busy=false;if(pdfCraftController===owner)owner?.setParentBlocked(false)}} }
                newBlank || newOffice!=null -> {
                    busy=true
                    scope.launch {
                        try {
                            val manager=tabManager?:error("Private tabs unavailable")
                            val kind=newOffice?:NativeRecoveryIndex.Kind.TEXT
                            val extension=if(kind==NativeRecoveryIndex.Kind.TEXT) "txt" else kind.name.lowercase(java.util.Locale.ROOT)
                            // A new package has no provider identity and goes through the same
                            // validated private session / real editor entry as an imported file.
                            awaitTab{done->manager.open("Untitled.$extension",kind,"",{StarterDocuments.create(extension)},done)}
                            homeMessage=null
                        }catch(e:Exception){message="Could not create document: ${e.message.orEmpty().take(140)}";if(active==null)homeMessage=message}
                        finally{busy=false}
                    }
                }
                recentUri!=null -> open(recentUri)
                else -> {
                    val owner=pdfCraftController
                    craftPickerOwner=owner;owner?.setParentBlocked(true)
                    try{picker.launch(types)}catch(_:Exception){
                        craftPickerOwner=null;if(pdfCraftController===owner)owner?.setParentBlocked(false)
                        message="Could not open local document picker."
                    }
                }
            }
        }
        if(dirty&&tabState?.hotId==null) { afterDiscard=action; confirmDiscard=true } else guardCraftNavigation(action)
    }
    fun saveCurrent() {
        if(epubImagePick!=null||!allowEpubDocumentAction())return
        if(pdfCraftController!=null&&(pdfCraftController?.awaitingSave==true||pdfCraftController?.checkingDraft==true||pdfCraftController?.parentBlocked==true||craftCheckOwner!=null||craftPickerOwner!=null||saveSnapshot!=null||busy))return
        val retry=failedSaveSnapshot
        val current=active
        if(retry!=null && current!=null && PdfCraftRoutePolicy.canRetryVerified(retry.owner===current.session,retry.revision,editRevision,retry.craft,pdfCraftController?.ready==true)){
            failedSaveSnapshot=null;saveSnapshot=retry
            val base=current.name.substringBeforeLast('.')
            when{
                retry.pdf->launchPdfCopy(current,retry)
                retry.epub->epubSaver.launch(if(current.source==Uri.EMPTY)current.name else "edited-$base.epub")
                retry.kind==null->textSaver.launch(if(current.source==Uri.EMPTY)current.name else "edited-${current.name}")
                else->{
                    val destination=if(current.source==Uri.EMPTY)current.name else "edited-$base.${retry.kind.extension}"
                    when(retry.kind){OfficeKind.DOCX->docxSaver.launch(destination);OfficeKind.XLSX->xlsxSaver.launch(destination);OfficeKind.PPTX->pptxSaver.launch(destination);OfficeKind.ODT->odtSaver.launch(destination);OfficeKind.ODS->odsSaver.launch(destination)}
                }
            }
            return
        }
        // Newer revision must be captured afresh; never silently export a stale failed copy.
        val coord=recoveryCoordinator
        if(coord!=null){
           val selected=active?:return
           val requestedRevision=editRevision;busy=true
           coord.flush{result->
                busy=false
                if(active!==selected)return@flush
                result.fold(onSuccess={restored->
                    val bytes=restored.bytes
                    when(val e=selected.session){
                        is TextSession->{saveSnapshot=SaveSnapshot(selected.source,bytes,null,revision=requestedRevision,owner=selected.session);textSaver.launch(if(selected.source==Uri.EMPTY)selected.name else "edited-${selected.name}")}
                        is EpubSession->{saveSnapshot=SaveSnapshot(selected.source,bytes,null,true,revision=requestedRevision,owner=selected.session);epubSaver.launch(if(selected.source==Uri.EMPTY)selected.name else "edited-${selected.name.substringBeforeLast('.')}.epub")}
                        is WebDocumentSession->{saveSnapshot=SaveSnapshot(selected.source,bytes,e.kind,revision=requestedRevision,owner=selected.session);val destination=if(selected.source==Uri.EMPTY)selected.name else "edited-${selected.name.substringBeforeLast('.')}.${e.kind.extension}";when(e.kind){OfficeKind.DOCX->docxSaver.launch(destination);OfficeKind.XLSX->xlsxSaver.launch(destination);OfficeKind.PPTX->pptxSaver.launch(destination);OfficeKind.ODT->odtSaver.launch(destination);OfficeKind.ODS->odsSaver.launch(destination)}}
                        else->{bytes.fill(0);message="No verified export for this editor."}
                    }
                },onFailure={message="Private recovery could not be verified. Retry Save copy; original unchanged."})
           }
           return
        }
        if(pdf != null){
            val selected=active?:return
            val craft=pdfCraftController
            if(craft?.ready==true){requestPdfCraftSave(pdf,craft);return}
            val result=pdfPrepared?:return
            launchPdfCopy(selected,SaveSnapshot(selected.source,result.copyOf(),null,pdf=true,revision=editRevision,owner=selected.session))
        } else if(epub != null) saveEpub() else if(docx != null) docxController?.requestSave() else if(session != null) {
            val selected=active ?: return
            val bytes=session.encode(text)
            if(bytes.size>TextAdapter.EDIT_LIMIT) message="Text exceeds 256 KiB save limit."
            else { saveSnapshot=SaveSnapshot(selected.source,bytes,null,revision=editRevision,owner=selected.session); textSaver.launch(if(selected.source==Uri.EMPTY) selected.name else "edited-${selected.name}") }
        }
    }
    val awaiting=busy || epubImagePick!=null || managerStarting || tabState?.busy==true || docxController?.awaitingSave==true || docxController?.awaitingSnapshot==true || pdfCraftController?.awaitingSave==true || pdfCraftController?.checkingDraft==true || craftCheckOwner!=null || craftPickerOwner!=null || saveSnapshot!=null
    // Intake is serialized; never discard an active document while another grant is being staged.
    val nextRequest=incoming.firstOrNull()
    LaunchedEffect(nextRequest,awaiting,confirmDiscard,notebookOpen,epubDraftDirty) {
        if(nextRequest!=null&&!epubDraftDirty&&epubImagePick==null&&!awaiting&&!confirmDiscard&&!notebookOpen){
            incoming.removeAt(0)
            if(nextRequest.error!=null){message=nextRequest.error;if(active==null)homeMessage=message}
            else if(nextRequest.uri!=null){
                if(active?.source==nextRequest.uri){message="This document is already open.";return@LaunchedEffect}
                if(dirty&&tabState?.hotId==null){pendingExternal=nextRequest;afterDiscard=null;confirmDiscard=true}
                else guardCraftNavigation{open(nextRequest.uri,nextRequest.mime)}
            }
        }
    }
    BackHandler(enabled=active!=null||awaiting||confirmDiscard||notebookOpen){if(notebookOpen) return@BackHandler;if(confirmDiscard){confirmDiscard=false;pendingExternal=null;afterDiscard=null}else if(focusMode){focusMode=false}else if(awaiting)message="Please wait for the current document operation." else choose(true)}
    fun activateTab(id:String){
        if(epubImagePick!=null||!allowEpubDocumentAction())return
        if(pdfCraftController?.awaitingSave==true||pdfCraftController?.checkingDraft==true||pdfCraftController?.parentBlocked==true||craftCheckOwner!=null||craftPickerOwner!=null)return
        val manager=tabManager?:return
        val action:()->Unit={val owner=pdfCraftController;owner?.setParentBlocked(true);busy=true;scope.launch{try{awaitTab{manager.activate(id,it)}}catch(e:Exception){message="Could not switch tab: ${e.message.orEmpty().take(120)}"}finally{busy=false;if(pdfCraftController===owner)owner?.setParentBlocked(false)}}}
        if(dirty&&tabState?.hotId==null){afterDiscard=action;confirmDiscard=true}else guardCraftNavigation(action)
    }
    fun closeTab(id:String){
        if(epubImagePick!=null||!allowEpubDocumentAction())return
        val manager=tabManager?:return
        busy=true;scope.launch{try{awaitTab{manager.close(id,it)}}catch(e:Exception){message="Could not close tab: ${e.message.orEmpty().take(120)}"}finally{busy=false}}
    }
    val pending=awaiting
    val status=when {
       message.contains("failed",true)||message.contains("rejected",true)||message.contains("blocked",true)||message.contains("Could not",true)||message.contains("not implemented",true)||message.contains("not verified",true) -> OfficeStatus.ERROR
       busy || docxController?.awaitingSave==true -> OfficeStatus.LOADING
       message.startsWith("Saved") -> OfficeStatus.SUCCESS
       else -> OfficeStatus.INFO
    }
    val systemDark=isSystemInDarkTheme()
    val colors=remember(appearance,systemDark,ctx){appearance.colors(ctx,systemDark)}
    val windowDark=appearance.isDark(systemDark)
    SideEffect {
        if(android.os.Build.VERSION.SDK_INT<35) {
            @Suppress("DEPRECATION")
            systemWindow.statusBarColor=colors.surface.toArgb()
            @Suppress("DEPRECATION")
            systemWindow.navigationBarColor=colors.surface.toArgb()
        }
        WindowCompat.getInsetsController(systemWindow,systemWindow.decorView).apply {
            isAppearanceLightStatusBars=!windowDark
            isAppearanceLightNavigationBars=!windowDark
        }
    }
    // Immersive document focus uses platform bars, not a fake oversized viewport.
    // Swiping the edge reveals transient system bars; the explicit exit stays visible.
    LaunchedEffect(focusMode,showDiagnostics){
        WindowCompat.getInsetsController(systemWindow,systemWindow.decorView).apply{
            if(focusMode&&!showDiagnostics){
                systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }else{
                show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
    MaterialTheme(colorScheme=colors,typography=OfficeTypography) {
        Surface(Modifier.fillMaxSize()) {
            val current=active
            val window=Modifier.fillMaxSize().systemBarsPadding().imePadding()
            if(notebookOpen) org.example.officeshell.notebook.NotebookPanel(window,onClose={notebookOpen=false;notebookIncoming=null},incomingUri=notebookIncoming,onIncomingHandled={notebookIncoming=null})
            else Column(window){
              tabState?.tabs?.takeIf{it.isNotEmpty()&&!focusMode}?.let{tabs->OfficeTabsBar(tabs,tabState?.hotId,awaiting,{activateTab(it)},{closeTab(it)})}
              Box(Modifier.weight(1f)) {
              if(current==null) OfficeHome(recent,awaiting,homeMessage,status,{choose(types=it)},{choose(newBlank=true)},{choose(recentUri=it)},
                onNotebook={notebookOpen=true},pdfEnabled=true,
                recoveries=recoveries.map{r->RecoveryRow(r.id,r.name,OfficeFormat.detect(r.name,if(r.kind==NativeRecoveryIndex.Kind.TEXT)Family.TEXT else if(r.kind==NativeRecoveryIndex.Kind.EPUB)Family.EPUB else Family.OFFICE))},
                onRecover={restoreRecovery(it)},onDiscardRecovery={id->pendingRecoveryDelete=recoveries.firstOrNull{it.id==id}},modifier=Modifier.fillMaxSize(),onForgetRecent={forgetRecent(it)},
                appearance=appearance,onAppearance={appearance=it;appearanceStore.save(it)},
                onNewOffice={choose(newOffice=it)},noticesContent={back->OfflineNotices(onBack=back)},onDiagnostics=onShowDiagnostics)
            else OfficeWorkspace(current.name,OfficeFormat.detect(current.name,current.session.family),
                session?.editable==true || docxController?.ready==true || epub!=null || pdfPrepared!=null ||
                    pdfCraftController?.ready==true || failedSaveSnapshot?.let{it.craft&&it.owner===pdf&&it.revision==editRevision}==true,
                pending,busy || docxController?.awaitingSave==true || pdfCraftController?.awaitingSave==true || craftCheckOwner!=null,
                message,status,{choose()},{saveCurrent()},{choose(true)},Modifier.fillMaxSize(),recoveryLabel=recoveryLabel,
                saveStateLabel=when{pending->"Working…";dirty->"Unsaved changes";exportedRevision>0->"Verified copy saved";else->"Original unchanged"},
                onUndo=if(session?.editable==true)({textHistory.undo(text)?.let{previous->text=previous;undoAvailable=textHistory.canUndo;redoAvailable=textHistory.canRedo;noteEdit()}})else null,
                canUndo=undoAvailable,
                onRedo=if(session?.editable==true)({textHistory.redo(text)?.let{next->text=next;undoAvailable=textHistory.canUndo;redoAvailable=textHistory.canRedo;noteEdit()}})else null,
                canRedo=redoAvailable,
                onOpenSaved=verifiedCopy?.takeIf{it.owner===current.session}?.let{copy->{choose(recentUri=copy.uri)}},
                focusMode=focusMode,onFocusModeChange={focusMode=it},onDiagnostics=onShowDiagnostics,
                editorOwnsError=(docxController?.phase==WebEditorPhase.FAILED&&docxController?.detail==message)||(pdfCraftController?.phase==WebEditorPhase.FAILED&&pdfCraftController?.detail==message)) {
                if(docx!=null) key(docx) {
                    DocxEditor(docx,Modifier.fillMaxWidth().weight(1f),{ docxController=it },{ message=it },::fromDocx,onDirty={noteEdit()})
                } else if(epub!=null) key(epub){
                    EpubPanel(epub,Modifier.fillMaxWidth().weight(1f),busy || saveSnapshot!=null || epubImagePick!=null,{busy=it},{message=it},imageRefresh=epubImageRefresh,onReplaceImage={selection->beginEpubImagePick(epub,selection)},onApply={request,committed->applyEpubAuthoring(epub,request,committed)},onDraftChanged={if(active?.session===epub)epubDraftDirty=it})
                } else if(pdf!=null) key(pdf){
                    PdfPanel(pdf,Modifier.fillMaxWidth().weight(1f),pending,{busy=it},{message=it},
                        onDraftChanged={changed->if(active?.session===pdf)pdfDraftDirty=changed},
                        onCraftController={controller->if(active?.session===pdf)pdfCraftController=controller},
                        onCraftDirty={changed->if(active?.session===pdf){pdfDraftDirty=changed;if(changed)noteEdit()}},
                        onCraftSaveRequested={if(active?.session===pdf)saveCurrent()},
                        onCraftExport={bytes,confirm->fromPdfCraft(pdf,bytes,confirm)},
                        onCraftAbandoned={
                            if(active?.session===pdf){
                                pdfCraftController=null;craftSaveRequest=null;craftCheckOwner=null;craftPickerOwner=null
                                // Explicit fallback always opens the immutable original;
                                // a separately verified SAF copy remains accessible.
                                if(failedSaveSnapshot?.owner===pdf&&failedSaveSnapshot?.craft==true){
                                    failedSaveSnapshot?.bytes?.fill(0);failedSaveSnapshot=null
                                }
                                pdfDraftDirty=false;editRevision=0L;exportedRevision=0L
                            }
                        }){result->if(active?.session===pdf){pdfPrepared?.fill(0);pdfPrepared=result;if(result!=null)editRevision=Math.addExact(editRevision,1L) else {editRevision=0L;exportedRevision=0L}}else result?.fill(0)}
                } else if(session!=null) {
                    OutlinedTextField(text,{ if(session.encode(it).size<=TextAdapter.EDIT_LIMIT && it!=text){textHistory.record(text,it,SystemClock.uptimeMillis());undoAvailable=textHistory.canUndo;redoAvailable=textHistory.canRedo;text=it;noteEdit()} },Modifier.fillMaxWidth().weight(1f),label={Text(stringResource(if(session.editable)R.string.office_text_editor else R.string.office_text_read_only))},readOnly=!session.editable,enabled=!busy,textStyle=MaterialTheme.typography.bodyLarge.copy(textDirection=TextDirection.Content,textAlign=TextAlign.Start))
                } else Text(stringResource(R.string.office_cannot_edit),Modifier.padding(16.dp))
            }
              }
            }
        }
        if(documentSaveInterrupted)AlertDialog(
            onDismissRequest=onDismissDocumentSaveInterrupted,
            title={Text(stringResource(R.string.office_save_interrupted_title))},
            text={Text(stringResource(R.string.office_save_interrupted_detail))},
            confirmButton={TextButton(onClick=onDismissDocumentSaveInterrupted){Text(stringResource(R.string.office_close))}})
        if(showDiagnostics)OfficeDiagnosticDialog(busy=diagnosticExportBusy,exportResult=diagnosticsResult,
            onExport=onDiagnosticsExport,onClearExportResult=onClearDiagnosticsResult,onClose=onCloseDiagnostics)
        pendingRecoveryDelete?.let{entry->
            AlertDialog(onDismissRequest={pendingRecoveryDelete=null},title={Text(stringResource(R.string.office_discard_recovery_question))},
                text={Text(stringResource(R.string.office_discard_recovery_detail,entry.name))},
                confirmButton={TextButton(onClick={pendingRecoveryDelete=null;busy=true;scope.launch{try{val manager=tabManager?:error("Private tabs unavailable");awaitTab{manager.discardConfirmed(entry.id,it)}}catch(e:Exception){homeMessage="Could not discard recovery: ${e.message.orEmpty().take(100)}"}finally{busy=false}}}){Text(stringResource(R.string.office_discard))}},
                dismissButton={TextButton(onClick={pendingRecoveryDelete=null}){Text(stringResource(R.string.office_cancel))}})
        }
        if(confirmDiscard) AlertDialog(onDismissRequest={confirmDiscard=false;pendingExternal=null;afterDiscard=null},title={Text(stringResource(R.string.office_leave_document))},text={Text(stringResource(R.string.office_leave_help))},confirmButton={TextButton(onClick={ confirmDiscard=false; val ext=pendingExternal;pendingExternal=null;val action=afterDiscard;afterDiscard=null;if(ext?.uri!=null)open(ext.uri,ext.mime) else action?.invoke() }) { Text(stringResource(R.string.office_continue)) }},dismissButton={TextButton(onClick={confirmDiscard=false;pendingExternal=null;afterDiscard=null}){Text(stringResource(R.string.office_cancel))}})
    }
}
