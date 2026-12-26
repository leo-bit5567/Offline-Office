package org.example.officeshell

import android.os.Bundle
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Process
import androidx.activity.compose.BackHandler
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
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
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred

class MainActivity : ComponentActivity() {
    private val incoming=mutableStateListOf<IncomingOpen>()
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
        // Recovery snapshots live in private noBackupFilesDir; never delete that directory on launch.
        // Each live session owns its staging file and explicitly closes it.
        if(savedInstanceState==null)enqueue(intent)
        setContent { OfficeShell(incoming) }
    }
}
private data class Active(val name: String, val source: Uri, val session: DocumentSession)
private data class SaveSnapshot(val source:Uri, val bytes:ByteArray, val kind:OfficeKind?, val epub:Boolean=false,val pdf:Boolean=false,val revision:Long=0,val owner:DocumentSession?=null)

@Composable
private fun OfficeShell(incoming:MutableList<IncomingOpen>) {
    val ctx = LocalContext.current
    val resolver = ctx.contentResolver
    val scope = rememberCoroutineScope()
    var active by remember { mutableStateOf<Active?>(null) }
    var text by remember { mutableStateOf("") }
    val textHistory=remember{TextEditHistory()}
    var undoAvailable by remember{mutableStateOf(false)}
    var editRevision by remember{mutableLongStateOf(0L)}
    var exportedRevision by remember{mutableLongStateOf(0L)}
    var busy by remember { mutableStateOf(false) }
    var epubImagePick by remember { mutableStateOf<EpubImagePickTicket?>(null) }
    var epubImageRefresh by remember { mutableLongStateOf(0L) }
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
    var tabManager by remember { mutableStateOf<TabSessionManager?>(null) }
    var tabState by remember { mutableStateOf<TabSessionManager.State?>(null) }
    var managerStarting by remember{mutableStateOf(true)}
    val recoveries=tabState?.savedRecoveries.orEmpty()
    val factoryScope=remember{CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)}
    val hostAlive=remember{AtomicBoolean(true)}
    var recoveryCoordinator by remember { mutableStateOf<RecoveryCoordinator?>(null) }
    var recoveryLabel by remember { mutableStateOf<String?>(null) }
    var pendingRecoveryDelete by remember { mutableStateOf<NativeRecoveryIndex.Entry?>(null) }
    val mainThread=remember{Handler(Looper.getMainLooper())}
    var pendingExternal by remember { mutableStateOf<IncomingOpen?>(null) }
    var saveSnapshot by remember { mutableStateOf<SaveSnapshot?>(null) }
    var failedSaveSnapshot by remember { mutableStateOf<SaveSnapshot?>(null) }
    var docxController by remember { mutableStateOf<DocxController?>(null) }
    val currentActive by rememberUpdatedState(active)
    // Ownership is installed synchronously before the first suspended
    // snapshot, not copied only when Compose next recomposes.
    val ownedManager=remember{AtomicReference<TabSessionManager?>(null)}
    DisposableEffect(Unit) { onDispose {
        hostAlive.set(false)
        epubImagePick?.cancel()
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
    suspend fun parkRecovery(){
        val manager=tabManager?:return
        if(tabState?.hotId!=null)awaitTab{manager.parkHot(it)}
    }
    fun restoreRecovery(id:String){
        if(epubImagePick!=null)return
        val manager=tabManager?:return;busy=true
        scope.launch {
            try{awaitTab{manager.activate(id,it)};homeMessage=null}
            catch(e:Exception){message="Recovery could not be opened: ${e.message.orEmpty().take(140)}";if(active==null)homeMessage=message}
            finally{busy=false}
        }
    }

    fun closeCurrent() {
        epubImagePick?.cancel();epubImagePick=null
        docxController?.close(); docxController=null
        pdfPrepared?.fill(0);pdfPrepared=null;pdfDraftDirty=false
        recoveryCoordinator=null;recoveryLabel=null
        active?.session?.close(); active=null; text="";editRevision=0L;exportedRevision=0L;textHistory.clear();undoAvailable=false; saveSnapshot?.bytes?.fill(0); saveSnapshot=null
        failedSaveSnapshot?.bytes?.fill(0);failedSaveSnapshot=null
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
        val stream=resolver.openInputStream(uri)?:error("Cannot read selected document; grant may have expired")
        return stream.use{input->
            val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192)
            val limit=cap+1
            while(out.size()<limit){val n=input.read(buffer,0,minOf(buffer.size,limit-out.size()));if(n<0)break;if(n==0)error("Document read stalled");out.write(buffer,0,n)}
            val bytes=out.toByteArray();if(!preview)require(bytes.size<=cap){"Document exceeds the supported size limit"};bytes
        }
    }
    fun open(uri: Uri,mimeHint:String?=null,explicitPicker:Boolean=false) {
        if(epubImagePick!=null)return
        if(!ImportPolicy.acceptableUri(uri.scheme,uri.authority)){message="Only granted content documents are supported.";if(active==null)homeMessage=message;return}
        busy=true;message="Opening document…"
        scope.launch{
            try{
                val picked=withContext(Dispatchers.IO){
                    var rawName:String?=null;var length:Long?=null
                    try{resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE),null,null,null)?.use{cursor->
                        if(cursor.moveToFirst()){val n=cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);val z=cursor.getColumnIndex(OpenableColumns.SIZE);if(n>=0&&!cursor.isNull(n))rawName=cursor.getString(n);if(z>=0&&!cursor.isNull(z))length=cursor.getLong(z)}
                    }}catch(_:IllegalArgumentException){}
                    val fallback=uri.lastPathSegment?.takeIf{ImportPolicy.recognizedSuffix(it)}
                    ImportPolicy.select(rawName?:fallback,resolver.getType(uri),mimeHint,length)
                }
                if(picked.kind==ImportPolicy.Kind.NOTEBOOK){parkRecovery();closeCurrent();notebookIncoming=uri;notebookOpen=true;return@launch}
                if(picked.kind==ImportPolicy.Kind.PDF){
                    val engine=withContext(Dispatchers.IO){PdfSession.load(resolver.openInputStream(uri)?:error("Unable to read PDF"),File(ctx.cacheDir,"office-sessions"))}
                    try{parkRecovery()}catch(e:Exception){engine.close();throw e}
                    closeCurrent();active=Active(picked.name,uri,engine);message="Starting local PDF preview. Edits are verified before export."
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
                    val cap=if(kind==NativeRecoveryIndex.Kind.EPUB)EpubSession.LIMIT else DocxPolicy.MAX_BYTES
                    awaitTab{done->manager.open(picked.name,kind,uri.toString(),{readBounded(uri,cap)},done)}
                }
                val format=OfficeFormat.detect(picked.name,active?.session?.family?:Family.OTHER)
                val entry=try{withContext(Dispatchers.IO){recentStore.record(uri,picked.name,format,explicitPicker)}}catch(_:Exception){OfficeRecent(picked.name,uri,format)}
                recent=(listOf(entry)+recent.filter{it.source!=uri}).take(RecentFilesStore.MAX);homeMessage=null
            }catch(e:Exception){message="Could not open file: ${e.message.orEmpty().take(220)}";if(active==null)homeMessage=message}
            finally{busy=false}
        }
    }
    fun retainFailed(snapshot:SaveSnapshot){
        if(failedSaveSnapshot !== snapshot) failedSaveSnapshot?.bytes?.fill(0)
        failedSaveSnapshot=snapshot
    }
    fun saveTo(uri:Uri?) {
        val snapshot=saveSnapshot ?: return
        saveSnapshot=null
        // Cancel/refusal keeps the exact verified stage for another Save copy.
        if(uri==null){retainFailed(snapshot);return}
        if(active?.session!==snapshot.owner){snapshot.bytes.fill(0);message="Document changed; choose Save copy again.";return}
        busy=true
        scope.launch {
            try {
                val result=withContext(Dispatchers.IO){SafDocumentCopy.write(ctx.applicationContext,snapshot.source,uri,snapshot.bytes)}
                if(result.status==SafCopyGate.Status.VERIFIED){
                    val current=active
                    if(current!=null && current.session===snapshot.owner){
                        exportedRevision=maxOf(exportedRevision,snapshot.revision)
                        if(current.session is TextSession && recoveryCoordinator==null) active=current.copy(session=current.session.copy(text=text))
                        if(snapshot.epub)(current.session as? EpubSession)?.verifiedExport()
                    }
                    if(failedSaveSnapshot!==snapshot)failedSaveSnapshot?.bytes?.fill(0)
                    failedSaveSnapshot=null;snapshot.bytes.fill(0)
                    message=if(editRevision>exportedRevision)"Saved an earlier verified copy. Newer edits remain in the editor." else "Saved copy verified byte-for-byte. The original source was not modified."
                }else {
                    retainFailed(snapshot)
                    message=SafCopyGate.failureMessage(result,snapshot.epub)
                }
            }catch(e:kotlinx.coroutines.CancellationException){
                // Cancellation is not verification; keep existing private checkpoint/stage.
                retainFailed(snapshot);throw e
            }catch(e:Exception){
                retainFailed(snapshot)
                message="Save not verified: provider operation failed. Destination may be partial; original unchanged; working copy retained."
            }finally{busy=false}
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
                val bytes=withContext(Dispatchers.IO){readGrantedEpubPng(ctx.applicationContext,uri)}
                supplied=bytes
                check(hostAlive.get()&&epubImagePick===ticket&&!managerStarting&&tabState?.busy!=true&&saveSnapshot==null&&ticket.reading(active,recoveryCoordinator,tabState?.hotId,editRevision)){"Image selection expired"}
                withContext(Dispatchers.IO){
                    engine.replacePngForUi(ticket.selection,bytes,
                        stillCurrent={hostAlive.get()&&ticket.workerActive()},
                        changed={coord.changed()},commitOwner={hostAlive.get()&&ticket.committed()})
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
            catch(_:Exception){
                if(hostAlive.get()&&epubImagePick===ticket)message="Image replacement rejected; choose a valid PNG of the same dimensions and color type. Original unchanged."
            }finally{
                supplied?.fill(0)
                if(epubImagePick===ticket){ticket.cancel();epubImagePick=null;busy=false}
            }
        }
    }
    fun beginEpubImagePick(book:EpubSession,selection:EpubImageSelection){
        val owner=active;val coord=recoveryCoordinator;val hot=tabState?.hotId
        if(!hostAlive.get()||owner==null||owner.session!==book||coord==null||hot==null||busy||managerStarting||
            tabState?.busy==true||saveSnapshot!=null||epubImagePick!=null||confirmDiscard||pendingRecoveryDelete!=null||notebookOpen)return
        val ticket=EpubImagePickTicket(owner,coord,hot,editRevision,selection)
        epubImagePick=ticket
        try{imagePicker.launch(arrayOf(EpubImagePolicy.MIME))}
        catch(_:Exception){if(epubImagePick===ticket){ticket.cancel();epubImagePick=null;message="Could not open the PNG picker."}}
    }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let{u->open(u,explicitPicker=true)} }
    val textSaver=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { saveTo(it) }
    val docxSaver=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(DocxPolicy.MIME)) { saveTo(it) }
    val xlsxSaver=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(OfficeKind.XLSX.mime)) { saveTo(it) }
    val pptxSaver=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(OfficeKind.PPTX.mime)) { saveTo(it) }
    val odtSaver=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(OfficeKind.ODT.mime)) { saveTo(it) }
    val odsSaver=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(OfficeKind.ODS.mime)) { saveTo(it) }
    val pdfSaver=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { saveTo(it) }
    val epubSaver=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(EpubSession.MIME)) { saveTo(it) }
    fun saveEpub() {
        val selected=active ?: return; val book=selected.session as? EpubSession ?: return;val requestedRevision=editRevision;busy=true
        scope.launch { try {val bytes=withContext(Dispatchers.IO){book.export()};if(active !== selected){bytes.fill(0);return@launch};saveSnapshot=SaveSnapshot(selected.source,bytes,null,true,revision=requestedRevision,owner=selected.session);epubSaver.launch("edited-${selected.name.substringBeforeLast('.')}.epub")}catch(e:Exception){saveSnapshot?.bytes?.fill(0);saveSnapshot=null;message="EPUB export rejected: ${e.message.orEmpty().take(200)}"}finally{busy=false} }
    }
    fun fromDocx(data:String) {
        val selected=active ?: return
        if(selected.session !is WebDocumentSession || busy) return
        val kind=selected.session.kind
        val requestedRevision=editRevision;busy=true
        scope.launch {
            try {
                val bytes=withContext(Dispatchers.IO) {
                    val result=DocxPolicy.decodeSave(data)
                    val dir=File(ctx.cacheDir,"office-sessions"); dir.mkdirs()
                    val check=File.createTempFile("output-",".${kind.extension}",dir)
                    try { check.writeBytes(result); DocxPolicy.validate(check,kind); when(kind){OfficeKind.PPTX->DeckExportPolicy.verify(selected.session.staged,check);OfficeKind.ODT,OfficeKind.ODS->OdfPackagePolicy.verify(selected.session.staged,check,kind.extension);else->OfficePreservationPolicy.verify(selected.session.staged,check,kind)} } finally { check.delete() }
                    result
                }
                if(active !== selected) { bytes.fill(0); return@launch }
                saveSnapshot=SaveSnapshot(selected.source,bytes,kind,revision=requestedRevision,owner=selected.session)
                val destination="edited-${selected.name.substringBeforeLast('.')}.${kind.extension}"
                when(kind) { OfficeKind.DOCX -> docxSaver.launch(destination); OfficeKind.XLSX -> xlsxSaver.launch(destination); OfficeKind.PPTX -> pptxSaver.launch(destination); OfficeKind.ODT -> odtSaver.launch(destination); OfficeKind.ODS -> odsSaver.launch(destination) }
            } catch(e:Exception) { message="${kind.label} save blocked: ${e.message.orEmpty().take(240)}" }
            finally { busy=false }
        }
    }
    val session=active?.session as? TextSession
    val docx=active?.session as? WebDocumentSession
    val epub=active?.session as? EpubSession
    val pdf=active?.session as? PdfSession
    val dirty=editRevision>exportedRevision||pdfDraftDirty
    fun choose(close:Boolean=false,types:Array<String> = arrayOf("*/*"),recentUri:Uri?=null,newBlank:Boolean=false) {
        if(epubImagePick!=null)return
        val action:()->Unit = {
            when {
                close -> { busy=true;scope.launch{try{val manager=tabManager;val id=tabState?.hotId;if(manager!=null&&id!=null)awaitTab{manager.close(id,it)}else closeCurrent()}catch(e:Exception){message="Cannot close safely: ${e.message.orEmpty().take(140)}. Retry recovery or save a copy."}finally{busy=false}} }
                newBlank -> {busy=true;scope.launch{try{val manager=tabManager?:error("Private tabs unavailable");awaitTab{done->manager.open("Untitled.txt",NativeRecoveryIndex.Kind.TEXT,"",{ByteArray(0)},done)}}catch(e:Exception){message="Could not create text: ${e.message.orEmpty().take(140)}";if(active==null)homeMessage=message}finally{busy=false}}}
                recentUri!=null -> open(recentUri)
                else -> picker.launch(types)
            }
        }
        if(dirty&&tabState?.hotId==null) { afterDiscard=action; confirmDiscard=true } else action()
    }
    fun saveCurrent() {
        if(epubImagePick!=null)return
        val retry=failedSaveSnapshot
        val current=active
        if(retry!=null && current!=null && retry.owner===current.session && retry.revision==editRevision){
            failedSaveSnapshot=null;saveSnapshot=retry
            val base=current.name.substringBeforeLast('.')
            when{
                retry.pdf->pdfSaver.launch("edited-$base.pdf")
                retry.epub->epubSaver.launch("edited-$base.epub")
                retry.kind==null->textSaver.launch(if(current.source==Uri.EMPTY)current.name else "edited-${current.name}")
                else->{
                    val destination="edited-$base.${retry.kind.extension}"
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
                        is EpubSession->{saveSnapshot=SaveSnapshot(selected.source,bytes,null,true,revision=requestedRevision,owner=selected.session);epubSaver.launch("edited-${selected.name.substringBeforeLast('.')}.epub")}
                        is WebDocumentSession->{saveSnapshot=SaveSnapshot(selected.source,bytes,e.kind,revision=requestedRevision,owner=selected.session);val destination="edited-${selected.name.substringBeforeLast('.')}.${e.kind.extension}";when(e.kind){OfficeKind.DOCX->docxSaver.launch(destination);OfficeKind.XLSX->xlsxSaver.launch(destination);OfficeKind.PPTX->pptxSaver.launch(destination);OfficeKind.ODT->odtSaver.launch(destination);OfficeKind.ODS->odsSaver.launch(destination)}}
                        else->{bytes.fill(0);message="No verified export for this editor."}
                    }
                },onFailure={message="Private recovery could not be verified. Retry Save copy; original unchanged."})
           }
           return
        }
        if(pdf != null){val selected=active?:return;val result=pdfPrepared?:return;saveSnapshot=SaveSnapshot(selected.source,result.copyOf(),null,pdf=true,revision=editRevision,owner=selected.session);pdfSaver.launch("edited-${selected.name.substringBeforeLast('.')}.pdf")} else if(epub != null) saveEpub() else if(docx != null) docxController?.requestSave() else if(session != null) {
            val selected=active ?: return
            val bytes=session.encode(text)
            if(bytes.size>TextAdapter.EDIT_LIMIT) message="Text exceeds 256 KiB save limit."
            else { saveSnapshot=SaveSnapshot(selected.source,bytes,null,revision=editRevision,owner=selected.session); textSaver.launch(if(selected.source==Uri.EMPTY) selected.name else "edited-${selected.name}") }
        }
    }
    val awaiting=busy || epubImagePick!=null || managerStarting || tabState?.busy==true || docxController?.awaitingSave==true || docxController?.awaitingSnapshot==true || saveSnapshot!=null
    // Intake is serialized; never discard an active document while another grant is being staged.
    val nextRequest=incoming.firstOrNull()
    LaunchedEffect(nextRequest,awaiting,confirmDiscard,notebookOpen) {
        if(nextRequest!=null&&epubImagePick==null&&!awaiting&&!confirmDiscard&&!notebookOpen){
            incoming.removeAt(0)
            if(nextRequest.error!=null){message=nextRequest.error;if(active==null)homeMessage=message}
            else if(nextRequest.uri!=null){
                if(active?.source==nextRequest.uri){message="This document is already open.";return@LaunchedEffect}
                if(dirty&&tabState?.hotId==null){pendingExternal=nextRequest;afterDiscard=null;confirmDiscard=true}
                else open(nextRequest.uri,nextRequest.mime)
            }
        }
    }
    BackHandler(enabled=active!=null||awaiting||confirmDiscard||notebookOpen){if(notebookOpen) return@BackHandler;if(awaiting)message="Please wait for the current document operation." else if(confirmDiscard){confirmDiscard=false;pendingExternal=null;afterDiscard=null}else choose(true)}
    fun activateTab(id:String){
        if(epubImagePick!=null)return
        val manager=tabManager?:return
        val action:()->Unit={busy=true;scope.launch{try{awaitTab{manager.activate(id,it)}}catch(e:Exception){message="Could not switch tab: ${e.message.orEmpty().take(120)}"}finally{busy=false}}}
        if(dirty&&tabState?.hotId==null){afterDiscard=action;confirmDiscard=true}else action()
    }
    fun closeTab(id:String){
        if(epubImagePick!=null)return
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
    val colors=if(isSystemInDarkTheme()) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    MaterialTheme(colorScheme=colors) {
        Surface(Modifier.fillMaxSize()) {
            val current=active
            val window=Modifier.fillMaxSize().systemBarsPadding().imePadding()
            if(notebookOpen) org.example.officeshell.notebook.NotebookPanel(window,onClose={notebookOpen=false;notebookIncoming=null},incomingUri=notebookIncoming,onIncomingHandled={notebookIncoming=null})
            else Column(window){
              tabState?.tabs?.takeIf{it.isNotEmpty()}?.let{tabs->OfficeTabsBar(tabs,tabState?.hotId,awaiting,{activateTab(it)},{closeTab(it)})}
              Box(Modifier.weight(1f)) {
              if(current==null) OfficeHome(recent,awaiting,homeMessage,status,{choose(types=it)},{choose(newBlank=true)},{choose(recentUri=it)},
                onNotebook={notebookOpen=true},pdfEnabled=true,
                recoveries=recoveries.map{r->RecoveryRow(r.id,r.name,OfficeFormat.detect(r.name,if(r.kind==NativeRecoveryIndex.Kind.TEXT)Family.TEXT else if(r.kind==NativeRecoveryIndex.Kind.EPUB)Family.EPUB else Family.OFFICE))},
                onRecover={restoreRecovery(it)},onDiscardRecovery={id->pendingRecoveryDelete=recoveries.firstOrNull{it.id==id}},modifier=Modifier.fillMaxSize(),onForgetRecent={forgetRecent(it)})
            else OfficeWorkspace(current.name,OfficeFormat.detect(current.name,current.session.family),
                session?.editable==true || docxController?.ready==true || epub!=null || pdfPrepared!=null,pending,busy || docxController?.awaitingSave==true,
                message,status,{choose()},{saveCurrent()},{choose(true)},Modifier.fillMaxSize(),recoveryLabel=recoveryLabel,
                saveStateLabel=when{pending->"Working…";dirty->"Unsaved changes";exportedRevision>0->"Verified copy saved";else->"Original unchanged"},
                onUndo=if(session?.editable==true)({textHistory.pop()?.let{previous->text=previous;undoAvailable=textHistory.canUndo;noteEdit()}})else null,
                canUndo=undoAvailable) {
                if(docx!=null) key(docx) {
                    DocxEditor(docx,Modifier.fillMaxWidth().weight(1f),{ docxController=it },{ message=it },::fromDocx,onDirty={noteEdit()})
                } else if(epub!=null) key(epub){
                    EpubPanel(epub,Modifier.fillMaxWidth().weight(1f),busy || saveSnapshot!=null || epubImagePick!=null,{busy=it},{message=it},onDirty={noteEdit()},imageRefresh=epubImageRefresh,onReplaceImage={selection->beginEpubImagePick(epub,selection)})
                } else if(pdf!=null) key(pdf){
                    PdfPanel(pdf,Modifier.fillMaxWidth().weight(1f),pending,{busy=it},{message=it},onDraftChanged={changed->if(active?.session===pdf)pdfDraftDirty=changed}){result->if(active?.session===pdf){pdfPrepared?.fill(0);pdfPrepared=result;if(result!=null)editRevision=Math.addExact(editRevision,1L) else {editRevision=0L;exportedRevision=0L}}else result?.fill(0)}
                } else if(session!=null) {
                    OutlinedTextField(text,{ if(session.encode(it).size<=TextAdapter.EDIT_LIMIT && it!=text){textHistory.push(text);undoAvailable=textHistory.canUndo;text=it;noteEdit()} },Modifier.fillMaxWidth().weight(1f),label={Text(if(session.editable) "Text editor" else "Read-only preview")},readOnly=!session.editable,enabled=!busy)
                } else Text("This file cannot be edited in this build. Your original is unchanged.",Modifier.padding(16.dp))
            }
              }
            }
        }
        pendingRecoveryDelete?.let{entry->
            AlertDialog(onDismissRequest={pendingRecoveryDelete=null},title={Text("Discard private recovery?")},
                text={Text("The verified private copy of ${entry.name} will be deleted from this device. The original source is not affected.")},
                confirmButton={TextButton(onClick={pendingRecoveryDelete=null;busy=true;scope.launch{try{val manager=tabManager?:error("Private tabs unavailable");awaitTab{manager.discardConfirmed(entry.id,it)}}catch(e:Exception){homeMessage="Could not discard recovery: ${e.message.orEmpty().take(100)}"}finally{busy=false}}}){Text("Discard")}},
                dismissButton={TextButton(onClick={pendingRecoveryDelete=null}){Text("Cancel")}})
        }
        if(confirmDiscard) AlertDialog(onDismissRequest={confirmDiscard=false;pendingExternal=null;afterDiscard=null},title={Text("Leave this document?")},text={Text("Save a new copy first if you need your edits. The original source stays unchanged.")},confirmButton={TextButton(onClick={ confirmDiscard=false; val ext=pendingExternal;pendingExternal=null;val action=afterDiscard;afterDiscard=null;if(ext?.uri!=null)open(ext.uri,ext.mime) else action?.invoke() }) { Text("Continue") }},dismissButton={TextButton(onClick={confirmDiscard=false;pendingExternal=null;afterDiscard=null}){Text("Cancel")}})
    }
}
