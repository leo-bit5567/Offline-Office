package org.example.officeshell

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import java.util.concurrent.atomic.AtomicReference
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.example.officeshell.pdf.NativePdf
import java.io.File

private data class PdfRun(val page:Int,val objectId:Int,val text:String,val label:String)
private data class PdfEdit(val source:PdfRun,val replacement:String)
private fun parseRun(raw:String):PdfRun {
    val a=raw.split('\t',limit=7);require(a.size==7)
    val page=a[0].toInt();val id=a[1].toInt();val coords=a.subList(2,6).map{it.toDouble()};require(page>=0&&id>=0&&coords.all{it.isFinite()})
    return PdfRun(page,id,a[6],"Page ${page+1} · text object ${id+1}")
}
/** Reading is immediate and independent of strict edit eligibility. The edit route
 * remains composed after entry, preserving drafts and verified staged copies when
 * the user switches to the immersive reader. */
/** Actual upstream PDF surface for eligible local documents. The native reader
 * remains a separate engine, so fallback always opens the immutable original. */
@Composable
fun PdfPanel(book:PdfSession,modifier:Modifier,busy:Boolean,onBusy:(Boolean)->Unit,onMessage:(String)->Unit,
             onDraftChanged:(Boolean)->Unit={},onCraftController:(PdfCraftController?)->Unit={},
             onCraftDirty:(Boolean)->Unit={},onCraftSaveRequested:()->Unit={},onCraftExport:(ByteArray,(Boolean)->Unit)->Unit={bytes,confirm->bytes.fill(0);confirm(false)},
             onCraftAbandoned:()->Unit={},onPrepared:(ByteArray?)->Unit) {
    val ctx=LocalContext.current
    val eligible=remember(book){PdfCraftPolicy.eligible(book,officeLowRam(ctx))}
    var craft by remember(book){mutableStateOf(eligible)}
    var controller by remember(book){mutableStateOf<PdfCraftController?>(null)}
    var everEdited by remember(book){mutableStateOf(false)}
    var checkingFallback by remember(book){mutableStateOf(false)}
    var confirmFallback by remember(book){mutableStateOf(false)}
    var failedStart by remember(book){mutableStateOf(false)}
    val fallbackMessage=stringResource(R.string.office_pdf_native_fallback_status)
    fun switchToNative(){
        if(busy||controller?.awaitingSave==true||controller?.parentBlocked==true)return
        controller?.close();controller=null;onCraftController(null)
        onCraftAbandoned()
        craft=false;confirmFallback=false
    }
    fun requestNative(){
        if(busy||checkingFallback||controller?.awaitingSave==true||controller?.checkingDraft==true||controller?.parentBlocked==true)return
        val selected=controller
        if(selected==null||!selected.everReady){
            if(PdfCraftRoutePolicy.warnBeforeNative(everEdited,selected?.dirty==true))confirmFallback=true else switchToNative()
            return
        }
        checkingFallback=true;onBusy(true)
        selected.checkDraft{draft->
            // A late callback cannot switch a different controller/session.
            if(controller===selected&&craft){
                onBusy(false);checkingFallback=false
                if(PdfCraftRoutePolicy.warnBeforeNative(everEdited,draft))confirmFallback=true else switchToNative()
            }
        }
    }
    val current=controller
    val phase=current?.phase
    LaunchedEffect(book,phase,current?.dirty,current?.everReady,everEdited,busy,current?.parentBlocked){
        if(craft&&!busy&&current!=null&&!current.parentBlocked&&PdfCraftRoutePolicy.automaticFallback(phase==WebEditorPhase.FAILED,current.everReady,current.dirty,everEdited,current.awaitingSave)){
            failedStart=true;switchToNative();onMessage(fallbackMessage)
        }
    }
    if(confirmFallback)AlertDialog(onDismissRequest={confirmFallback=false},
        title={Text(stringResource(R.string.office_pdf_native_switch_title))},
        text={Text(stringResource(R.string.office_pdf_native_switch_warning))},
        confirmButton={TextButton(onClick={switchToNative()},enabled=!busy&&controller?.awaitingSave!=true&&controller?.parentBlocked!=true){Text(stringResource(R.string.office_pdf_native_switch_confirm))}},
        dismissButton={TextButton(onClick={confirmFallback=false}){Text(stringResource(R.string.office_cancel))}})
    if(craft){
        Column(modifier.fillMaxSize().testTag("pdfcraft_route")){
            // One escape action, not a second set of PDF viewer controls.
            Row(Modifier.fillMaxWidth().padding(horizontal=4.dp),horizontalArrangement=Arrangement.End){
                TextButton(onClick={requestNative()},enabled=!busy&&!checkingFallback&&current?.awaitingSave!=true,
                    modifier=Modifier.heightIn(min=48.dp).testTag("pdf_native_fallback")){
                    Text(stringResource(R.string.office_pdf_native_reader))
                }
            }
            Box(Modifier.fillMaxWidth().weight(1f).then(if(current?.ready==true)Modifier.testTag("pdfcraft_ready") else Modifier)){
                PdfCraftEditor(book,Modifier.fillMaxSize(),onController={value->
                    // The dedicated editor owns disposal and invalidates its own nonce.
                    controller=value;onCraftController(value)
                },onMessage=onMessage,onDirty={changed->
                    if(changed)everEdited=true
                    onCraftDirty(changed)
                },onSaveRequested=onCraftSaveRequested,onPrepared=onCraftExport)
            }
        }
    }else{
        Column(modifier.fillMaxSize()){
            if(failedStart)Text(fallbackMessage,Modifier.padding(horizontal=8.dp,vertical=4.dp),style=MaterialTheme.typography.labelMedium)
            NativePdfReaderPanel(book,Modifier.fillMaxWidth().weight(1f),busy,onBusy,onMessage,onDraftChanged,onPrepared)
        }
    }
}

/** Reading remains available independent of strict native edit eligibility. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NativePdfReaderPanel(book:PdfSession,modifier:Modifier,busy:Boolean,onBusy:(Boolean)->Unit,onMessage:(String)->Unit,
             onDraftChanged:(Boolean)->Unit={},onPrepared:(ByteArray?)->Unit) {
    var page by rememberSaveable(book.staged.name){mutableIntStateOf(0)}
    val readerState=rememberSaveableStateHolder()
    var editRequested by remember(book){mutableStateOf(false)}
    var editing by remember(book){mutableStateOf(false)}
    var availability by remember(book){mutableStateOf<PdfEditAvailability?>(null)}
    var checking by remember(book){mutableStateOf(false)}
    var editRetry by remember(book){mutableIntStateOf(0)}
    var modernInspection by remember(book){mutableStateOf<PdfContentEditor.Inspection?>(null)}
    var modernChecked by remember(book){mutableStateOf(false)}
    var checkingModern by remember(book){mutableStateOf(false)}
    var mode by remember(book){mutableIntStateOf(1)}
    var draftLocked by remember(book){mutableStateOf(false)}
    var selectionLocked by remember(book){mutableStateOf(false)}
    var preparedLocked by remember(book){mutableStateOf(false)}
    var previewFile by remember(book){mutableStateOf<File?>(null)}
    var previewReader by remember(book){mutableStateOf<PdfReadDocument?>(null)}
    var previewError by remember(book){mutableStateOf(false)}
    var retryPrepared by remember(book){mutableIntStateOf(0)}
    val latestReader by rememberUpdatedState(previewReader)
    val scope=rememberCoroutineScope()
    DisposableEffect(book){onDispose{latestReader?.close()}}
    LaunchedEffect(book,previewFile,retryPrepared){
        previewReader?.close();previewReader=null;previewError=false
        val file=previewFile?:return@LaunchedEffect
        val pending=AtomicReference<PdfReadDocument?>(null)
        var handed=false
        try{
            val reader=withContext(Dispatchers.IO){PdfReadDocument.open(file).also{pending.set(it)}}
            previewReader=reader;handed=true
        }catch(e:CancellationException){throw e}
        catch(e:PdfReadFailure){previewError=true;OfficeDiagnostics.pdfFailure(DiagnosticEvent.PDF_READER_FAILURE,e.kind.name)}
        catch(_:Exception){previewError=true;OfficeDiagnostics.pdfFailure(DiagnosticEvent.PDF_READER_FAILURE,"OTHER")}
        finally{if(!handed)pending.get()?.close()}
    }
    LaunchedEffect(book,editRequested,editRetry){
        if(!editRequested||availability!=null)return@LaunchedEffect
        checking=true;onBusy(true);OfficeDiagnostics.record(DiagnosticEvent.PDF_EDIT_CHECK,DiagnosticFormat.PDF)
        try{
            val result=withContext(Dispatchers.IO){PdfEditingEligibility.inspect(book)}
            availability=result
            modernInspection=result.modern
            modernChecked=result.modern!=null || result.pure==null
            mode=when {
                result.legacyRows.isNotEmpty()->0
                result.pure?.targets?.isNotEmpty()==true->1
                result.modern?.targets?.isNotEmpty()==true->2
                else->1
            }
            if(result.ready)OfficeDiagnostics.record(DiagnosticEvent.PDF_EDIT_READY,DiagnosticFormat.PDF)
            else OfficeDiagnostics.record(DiagnosticEvent.PDF_EDIT_UNSUPPORTED,DiagnosticFormat.PDF,result.reason.name)
        }catch(e:CancellationException){throw e}
        catch(_:Exception){OfficeDiagnostics.record(DiagnosticEvent.PDF_EDIT_UNSUPPORTED,DiagnosticFormat.PDF,"OTHER")}
        catch(_:LinkageError){OfficeDiagnostics.record(DiagnosticEvent.PDF_EDIT_UNSUPPORTED,DiagnosticFormat.PDF,"OTHER")}
        finally{checking=false;onBusy(false)}
    }
    val count=book.reader.pageCount
    val selectedPage=page.coerceIn(0,(count-1).coerceAtLeast(0))
    val safePage:(Int)->Unit={if(it in 0 until count && !selectionLocked)page=it}
    val unlocked=!busy&&!checkingModern&&!draftLocked&&!selectionLocked&&!preparedLocked
    val proof=availability
    // Keep the current editing state alive, but do not render the edit list/controls
    // when reading. This avoids deleting prepared output or discarding queued edits.
    Column(modifier.fillMaxSize()) {
        if(!editing){
            val reader=if(previewFile==null)book.reader else previewReader
            if(reader!=null){
                readerState.SaveableStateProvider(if(previewFile==null)"original-reader" else "edited-reader"){
                    PdfReadView(reader,selectedPage,canNavigate=!selectionLocked,onPage=safePage,
                        modifier=Modifier.weight(1f),edited=previewFile!=null,
                        onEdit={editing=true;editRequested=true},editPending=checking)
                }
            }else Box(Modifier.fillMaxWidth().weight(1f),contentAlignment=Alignment.Center){
                if(previewError)Column(horizontalAlignment=Alignment.CenterHorizontally){
                    Text(stringResource(R.string.office_pdf_preview_failed))
                    Button(onClick={retryPrepared++}){Text(stringResource(R.string.office_pdf_retry))}
                    TextButton(onClick={editing=true}){Text(stringResource(R.string.office_pdf_edit))}
                }else CircularProgressIndicator()
            }
        }else{
            Row(Modifier.fillMaxWidth().padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                TextButton(onClick={editing=false},modifier=Modifier.heightIn(min=48.dp).testTag("pdf_view_mode")){Text(stringResource(R.string.office_pdf_view))}
                Text(stringResource(R.string.office_pdf_edit),style=MaterialTheme.typography.titleMedium,modifier=Modifier.weight(1f))
            }
            if(checking||proof==null){
                if(checking)LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(stringResource(if(checking)R.string.office_pdf_check_edit else R.string.office_pdf_edit_unavailable),Modifier.padding(12.dp))
                if(!checking)TextButton(onClick={editRetry++}){Text(stringResource(R.string.office_pdf_retry))}
            }else if(!proof.ready){
                Text(stringResource(R.string.office_pdf_edit_unavailable),style=MaterialTheme.typography.titleMedium,modifier=Modifier.padding(12.dp))
                Text(stringResource(when(proof.reason){
                    PdfEditReason.TOO_LARGE->R.string.office_pdf_edit_large
                    PdfEditReason.TOO_MANY_PAGES->R.string.office_pdf_edit_pages
                    PdfEditReason.UNSUPPORTED_STRUCTURE->R.string.office_pdf_edit_structure
                    PdfEditReason.NO_EDITABLE_OBJECTS->R.string.office_pdf_edit_objects
                    PdfEditReason.ENGINE_UNAVAILABLE->R.string.office_pdf_edit_engine
                    PdfEditReason.READ_IO->R.string.office_pdf_edit_io
                    PdfEditReason.READY->R.string.office_pdf_edit_unavailable
                }),Modifier.padding(horizontal=12.dp))
                Button(onClick={editing=false},modifier=Modifier.padding(12.dp).heightIn(min=48.dp)){Text(stringResource(R.string.office_pdf_view))}
            }else{
                FlowRow(Modifier.fillMaxWidth().padding(horizontal=8.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    if(proof.legacyRows.isNotEmpty()&&mode!=0)TextButton(onClick={mode=0},enabled=unlocked){Text(stringResource(R.string.office_pdf_shaped_text))}
                    if(proof.pure?.targets?.isNotEmpty()==true&&mode!=1)TextButton(onClick={mode=1},enabled=unlocked){Text(stringResource(R.string.office_pdf_page_layout))}
                    if(mode!=2&&(modernInspection!=null||!modernChecked))TextButton(
                        onClick={
                            if(modernInspection!=null){mode=2}
                            else{
                                checkingModern=true;onBusy(true)
                                scope.launch{
                                    try{modernInspection=withContext(Dispatchers.IO){PdfEditingEligibility.inspectModern(book)};if(modernInspection!=null)mode=2
                                        else onMessage("No additional verified native PDF objects. The current editor remains available.")}
                                    catch(e:CancellationException){throw e}
                                    catch(_:Exception){onMessage("Could not inspect native PDF objects.")}
                                    finally{modernChecked=true;checkingModern=false;onBusy(false)}
                                }
                            }
                        },enabled=unlocked){Text(stringResource(if(checkingModern)R.string.office_pdf_check_native else R.string.office_pdf_native_objects))}
                }
            }
        }
        if(proof?.ready==true){
            val draft:(Boolean)->Unit={value->draftLocked=value;onDraftChanged(value)}
            val prepared:(ByteArray?)->Unit={bytes->preparedLocked=bytes!=null;onPrepared(bytes)}
            // These calls stay at the same composition position in read and edit mode.
            val editModifier=if(editing)Modifier.fillMaxWidth().weight(1f) else Modifier.height(0.dp)
            if(mode==0)NativePdfPanel(book,proof.legacyRows,proof.sourceHash,selectedPage,count,safePage,editing,editModifier,busy,onBusy,onMessage,draft,{selectionLocked=it},prepared,{previewFile=it})
            else key(mode){PdfContentPanel(book,if(mode==2)modernInspection else proof.pure,mode==2,selectedPage,count,safePage,editing,editModifier,busy||checkingModern,onBusy,onMessage,draft,{selectionLocked=it},prepared,{previewFile=it})}
        }
    }
}

@Composable
private fun NativePdfPanel(book:PdfSession,legacyRows:List<String>,proofHash:String?,page:Int,count:Int,onPage:(Int)->Unit,visible:Boolean,
             modifier:Modifier,busy:Boolean,onBusy:(Boolean)->Unit,onMessage:(String)->Unit,
             onDraftChanged:(Boolean)->Unit,onSelectionChanged:(Boolean)->Unit,onPrepared:(ByteArray?)->Unit,onReadSource:(File?)->Unit) {
    val ctx=androidx.compose.ui.platform.LocalContext.current
    val scope=rememberCoroutineScope()
    val runs=remember(book,legacyRows){runCatching{legacyRows.map(::parseRun)}.getOrDefault(emptyList())}
    val sourceHash=proofHash
    var selected by remember(book){mutableStateOf<PdfRun?>(null)}
    var edit by remember(book){mutableStateOf("")}
    var detail by remember(book){mutableStateOf(if(runs.isEmpty())"Read-only: no verified editable text objects." else "Select existing text objects, verify the edits together and save a separate copy.")}
    var prepared by remember(book){mutableStateOf(false)}
    val queued=remember(book){mutableStateListOf<PdfEdit>()}
    var preparedFile by remember(book){mutableStateOf<File?>(null)}
    val latestPrepared by rememberUpdatedState(preparedFile)
    DisposableEffect(book){onDispose{latestPrepared?.delete();onDraftChanged(false);onSelectionChanged(false);onPrepared(null)}}
    LaunchedEffect(selected){onSelectionChanged(selected!=null)}
    if(!visible)return
    LazyColumn(modifier,verticalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(vertical=8.dp)){
        item{
            PdfEditPageBar(page,count,!busy&&selected==null,onPage)
        }
        item { OfficeMessage(detail,OfficeStatus.INFO);if(!prepared)Text("Editable text on this page",style=MaterialTheme.typography.titleMedium) }
        if(!prepared) items(runs.filter{it.page==page},key={it.objectId}){run->
            OutlinedCard(onClick={selected=run;edit=queued.firstOrNull{it.source==run}?.replacement?:run.text;onPrepared(null)},enabled=!busy&&(selected==null||edit==selected?.text),modifier=Modifier.fillMaxWidth()){
                Column(Modifier.padding(12.dp)){Text(run.label,style=MaterialTheme.typography.labelMedium);Text(run.text,style=MaterialTheme.typography.bodyLarge);queued.firstOrNull{it.source==run}?.let{q->Text("Queued: ${q.replacement}",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.primary)}}
            }
        }
        val run=selected
        if(run!=null && !prepared) item{
            Text("Original: ${run.text}",style=MaterialTheme.typography.bodyMedium)
            OutlinedTextField(edit,{if(it.length<=80){edit=it;onDraftChanged(queued.isNotEmpty()||it!=run.text)}},label={Text("Replacement text")},enabled=!busy,modifier=Modifier.fillMaxWidth())
            Button(onClick={
                val existing=queued.indexOfFirst{it.source==run}
                if(edit==run.text){if(existing>=0)queued.removeAt(existing)}
                else if(existing>=0)queued[existing]=PdfEdit(run,edit)
                else if(queued.size<8)queued.add(PdfEdit(run,edit))
                onDraftChanged(queued.isNotEmpty());selected=null;edit="";detail="${queued.size} changes queued; original unchanged."
            },enabled=!busy&&edit.isNotEmpty()&&(edit!=run.text||queued.any{it.source==run})&&(queued.size<8||queued.any{it.source==run}),modifier=Modifier.fillMaxWidth()){Text("Queue replacement")}
            TextButton(onClick={selected=null;edit="";onDraftChanged(queued.isNotEmpty())},enabled=!busy){Text("Cancel selection")}
        }
        if(!prepared&&queued.isNotEmpty()) item{
            Text("Pending edits (${queued.size}/8)",style=MaterialTheme.typography.titleLarge)
            Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
                queued.toList().forEach{q->
                    OutlinedCard(Modifier.fillMaxWidth()){
                        Column(Modifier.padding(12.dp)){
                            Text(q.source.label,style=MaterialTheme.typography.labelMedium)
                            Text(q.source.text+" → "+q.replacement)
                            TextButton(onClick={queued.remove(q);if(selected==q.source){selected=null;edit=""};onDraftChanged(queued.isNotEmpty()||(selected!=null&&edit!=selected?.text))},enabled=!busy){Text("Remove")}
                        }
                    }
                }
            }
            Button(onClick={
                val hash=sourceHash?:return@Button
                val edits=queued.toList()
                scope.launch{
                    onBusy(true)
                    try{
                        val result=withContext(Dispatchers.IO){
                            val source=book.readEditSource()
                            val font=ctx.assets.open("pdf/DejaVuSans.ttf").use{it.readBytes()}
                            try{NativePdf.stageBatch(source,font,hash,edits.map{it.source.page}.toIntArray(),edits.map{it.source.objectId}.toIntArray(),edits.map{it.source.text}.toTypedArray(),edits.map{it.replacement}.toTypedArray())}finally{font.fill(0);source.fill(0)}
                        }
                        require(result.size in 1..PdfSession.LIMIT)
                        val copy=withContext(Dispatchers.IO){
                            val file=File.createTempFile("verified-preview-",".pdf",book.staged.parentFile)
                            try{java.io.FileOutputStream(file).use{it.write(result);it.fd.sync()};file}catch(e:Exception){file.delete();throw e}
                        }
                        preparedFile?.delete();preparedFile=copy;onReadSource(copy)
                        prepared=true;queued.clear();onDraftChanged(false);onPrepared(result);detail="All edits passed native verification. Save a separate copy to keep them.";onMessage(detail)
                    }catch(_:LinkageError){onMessage("PDF editing library unavailable. Original unchanged.")}
                    catch(_:Exception){onMessage("Batch rejected by verification. No edits committed; queued changes retained.")}
                    finally{onBusy(false)}
                }
            },enabled=!busy&&sourceHash!=null&&selected==null,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("Verify ${queued.size} changes")}
        }
        if(prepared) item{OutlinedButton(onClick={prepared=false;preparedFile?.delete();preparedFile=null;onReadSource(null);onPrepared(null);onDraftChanged(false);selected=null;detail="Prepared copy discarded. Original unchanged."},enabled=!busy){Text("Discard prepared copy")}}
    }
}

/** Edits actual existing page text operators and image XObjects; preview and Save Copy use
 * exactly the verified PDF bytes. No alternate overlay or rasterized PDF export. */
@Composable
private fun PdfContentPanel(book:PdfSession,inspection:PdfContentEditor.Inspection?,modern:Boolean,page:Int,count:Int,onPage:(Int)->Unit,visible:Boolean,
                            modifier:Modifier,busy:Boolean,onBusy:(Boolean)->Unit,onMessage:(String)->Unit,onDraftChanged:(Boolean)->Unit,
                            onSelectionChanged:(Boolean)->Unit,onPrepared:(ByteArray?)->Unit,onReadSource:(File?)->Unit){
    val ctx=androidx.compose.ui.platform.LocalContext.current
    val scope=rememberCoroutineScope()
    var preparedFile by remember(book){mutableStateOf<File?>(null)}
    var working by remember(book){mutableStateOf(false)}
    var selected by remember(book){mutableStateOf<PdfContentEditor.Target?>(null)}
    var text by remember(book){mutableStateOf("")}
    var x by remember(book){mutableStateOf("")};var y by remember(book){mutableStateOf("")}
    var width by remember(book){mutableStateOf("")};var height by remember(book){mutableStateOf("")}
    var png by remember(book){mutableStateOf<ByteArray?>(null)}
    var queuedPickerId by remember(book){mutableStateOf<String?>(null)}
    val queued=remember(book){mutableStateListOf<Pair<PdfContentEditor.Target,PdfContentEditor.Edit>>()}
    val latestPrepared by rememberUpdatedState(preparedFile)
    val latestPng by rememberUpdatedState(png)
    val disabled=busy||working||queuedPickerId!=null
    val prepared=preparedFile!=null
    var detail by remember(book){mutableStateOf(
        if(inspection==null)"Read-only: unsupported or malformed PDF structure."
        else if(inspection.targets.isEmpty())"Read-only: no verified editable page text or images."
        else if(modern)"Native PDF object editing. Replace verified Latin text in its existing font, move text or images, resize images or replace eligible PNG pixels. Original stays unchanged."
        else "Select existing page text or an image. Edit text, position, size, or replace eligible image pixels. Original stays unchanged.")}
    fun clearSelection(){selected=null;text="";x="";y="";width="";height="";png?.fill(0);png=null;onSelectionChanged(false);onDraftChanged(queued.isNotEmpty())}
    fun startSelection(t:PdfContentEditor.Target){
        png?.fill(0);png=null;selected=t;text=t.text;x=numberLabel(t.x);y=numberLabel(t.y)
        width=if(t.canResize)numberLabel(t.width) else "";height=if(t.canResize)numberLabel(t.height) else "";onSelectionChanged(true);onDraftChanged(true)
    }
    // A selected field is a draft even before Queue. Keep the parent navigation/save warning active.
    LaunchedEffect(selected,queued.size,queuedPickerId){onSelectionChanged(selected!=null||queuedPickerId!=null);onDraftChanged(selected!=null||queued.isNotEmpty())}
    DisposableEffect(book){onDispose{
        latestPrepared?.delete();latestPng?.fill(0)
        onSelectionChanged(false);onDraftChanged(false);onPrepared(null)
    }}
    val picker=rememberLauncherForActivityResult(EpubLocalPngPicker()){uri->
        val owner=queuedPickerId;queuedPickerId=null
        if(uri!=null&&owner!=null&&selected?.id==owner&&!prepared){
            val target=selected?:return@rememberLauncherForActivityResult
            scope.launch{
                working=true;onBusy(true)
                try {
                    val file=withContext(Dispatchers.IO){
                        val data=readGrantedEpubPng(ctx,uri)
                        try{
                            val decoded=EpubPng.decode(data);require(decoded.width==target.pixelWidth&&decoded.height==target.pixelHeight)
                            decoded.opaqueRgb().fill(0);data
                        }catch(e:Exception){data.fill(0);throw e}
                    }
                    if(selected?.id==owner){png?.fill(0);png=file;detail="Opaque PNG selected. Queue the replacement with any position/size changes."}else file.fill(0)
                }catch(_:Exception){detail="Could not use this PNG. Choose an opaque PNG with the original pixel dimensions."}
                finally{working=false;onBusy(false)}
            }
        }
    }
    if(!visible)return
    LazyColumn(modifier,verticalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(vertical=8.dp)){
        item{PdfEditPageBar(page,count,!disabled&&selected==null,onPage)}
        item{OfficeMessage(detail,OfficeStatus.INFO)}
        if(!prepared){
            val targets=inspection?.targets?.filter{it.page==page}.orEmpty()
            item{
                Text("Editable page objects",style=MaterialTheme.typography.titleMedium)
                if(targets.isEmpty())Text("No verified editable objects on this page.")
            }
            items(targets,key={it.id}){target->
                val isQueued=queued.any{it.first.id==target.id}
                OutlinedCard(onClick={startSelection(target)},enabled=!disabled&&selected==null&&!isQueued&&queued.size<8,modifier=Modifier.fillMaxWidth()){
                    Column(Modifier.padding(12.dp)){
                        Text(target.label,style=MaterialTheme.typography.titleMedium)
                        Text("Position: ${numberLabel(target.x)}, ${numberLabel(target.y)}"+if(target.canResize)" · ${numberLabel(target.width)} × ${numberLabel(target.height)} pt" else " pt")
                        if(target.kind==PdfContentEditor.Kind.TEXT)Text(target.text)
                        if(isQueued)Text("Queued change",color=MaterialTheme.colorScheme.primary)
                    }
                }
            }
            val target=selected
            if(target!=null)item{
                Text("Edit "+if(target.kind==PdfContentEditor.Kind.TEXT)"text object" else "image object",style=MaterialTheme.typography.titleMedium)
                if(target.canReplace){
                    OutlinedTextField(text,{if(it.length<=(if(modern)160 else 512))text=it},label={Text(if(modern)"Replacement text (existing font, Latin)" else "Replacement text (standard font, Latin ASCII)")},enabled=!disabled,modifier=Modifier.fillMaxWidth())
                    Text(if(modern)"Existing font glyphs must verify on reopening; complex-script text may be moved but not replaced here." else "Existing text run only; text does not automatically reflow.",style=MaterialTheme.typography.bodySmall)
                }
                PdfCoordinateField("Horizontal position (pt)",x,{x=it},!disabled)
                PdfCoordinateField("Vertical position (pt)",y,{y=it},!disabled)
                if(target.canResize){
                    PdfCoordinateField("Width (pt)",width,{width=it},!disabled)
                    PdfCoordinateField("Height (pt)",height,{height=it},!disabled)
                }
                if(target.canReplaceImage){
                    Text("Replace this existing image with an opaque ${target.pixelWidth} × ${target.pixelHeight} PNG; the image remains a PDF image object.")
                    OutlinedButton(onClick={queuedPickerId=target.id;try{picker.launch(arrayOf("image/png"))}catch(_:Exception){queuedPickerId=null;detail="Local image selection unavailable."}},enabled=!disabled,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text(if(png==null)"Choose PNG replacement" else "Choose another PNG")}
                    if(png!=null)TextButton(onClick={png?.fill(0);png=null},enabled=!disabled){Text("Discard selected PNG")}
                }
                val nx=x.toDoubleOrNull();val ny=y.toDoubleOrNull();val nw=width.toDoubleOrNull();val nh=height.toDoubleOrNull()
                val numbers=nx!=null&&ny!=null&&nx.isFinite()&&ny.isFinite()&&nx>=0&&ny>=0&&nx<=4000&&ny<=4000&&(!target.canResize||(nw!=null&&nh!=null&&nw.isFinite()&&nh.isFinite()&&nw>0&&nh>0&&nw<=4000&&nh<=4000))
                val validText=!target.canReplace||text==target.text||(text.isNotEmpty()&&text.all{it in ' '..'~'||modern&&it in '\u00a0'..'\u00ff'})
                val changed=(target.canReplace&&text!=target.text)||nx!=target.x||ny!=target.y||(target.canResize&&(nw!=target.width||nh!=target.height))||png!=null
                Button(onClick={
                    val patch=PdfContentEditor.Edit(target.id,if(target.canReplace)text else null,nx,ny,if(target.canResize)nw else null,if(target.canResize)nh else null,png)
                    queued.add(target to patch);clearSelection();detail="${queued.size} changes queued. Original unchanged."
                },enabled=!disabled&&numbers&&validText&&changed&&queued.size<8,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("Queue object changes")}
                TextButton(onClick={clearSelection()},enabled=!disabled){Text("Cancel selection")}
            }
            if(queued.isNotEmpty())item{
                Text("Pending edits (${queued.size}/8)",style=MaterialTheme.typography.titleMedium)
                queued.toList().forEach{pair->
                    OutlinedCard(Modifier.fillMaxWidth()){
                        Column(Modifier.padding(12.dp)){
                            Text("Page ${pair.first.page+1} · ${pair.first.label}")
                            TextButton(onClick={queued.remove(pair);onDraftChanged(selected!=null||queued.isNotEmpty())},enabled=!disabled){Text("Remove change")}
                        }
                    }
                }
                Button(onClick={
                    val proof=inspection?:return@Button
                    val snapshot=queued.map{it.second}
                    scope.launch{
                        working=true;onBusy(true)
                        val pendingFile=AtomicReference<File?>(null)
                        var handed=false
                        try {
                            val (result,file)=withContext(Dispatchers.IO){
                                val source=book.readEditSource()
                                val result=try{if(modern)ModernPdfEditor.stage(source,proof,snapshot) else PdfContentEditor.stage(source,proof.sourceHash,snapshot)}finally{source.fill(0)}
                                val file=File.createTempFile("verified-layout-",".pdf",book.staged.parentFile)
                                pendingFile.set(file)
                                java.io.FileOutputStream(file).use{it.write(result);it.fd.sync()}
                                result to file
                            }
                            preparedFile=file;onReadSource(file);handed=true;queued.clear();clearSelection()
                            onDraftChanged(false);onPrepared(result)
                            detail="Verified content changes. Review the edited preview and save a separate copy.";onMessage(detail)
                        }catch(_:IllegalArgumentException){detail="Could not verify these edits. Original unchanged; queued changes retained.";onMessage(detail)}
                         catch(_:java.io.IOException){detail="Could not prepare a PDF copy. Original unchanged.";onMessage(detail)}
                         catch(_:LinkageError){detail="Native PDF object editing is unavailable. Original unchanged.";onMessage(detail)}
                        finally{if(!handed)pendingFile.get()?.delete();working=false;onBusy(false)}
                    }
                },enabled=!disabled&&selected==null&&inspection!=null,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("Verify ${queued.size} changes")}
            }
        }else item{
            OutlinedButton(onClick={preparedFile?.delete();preparedFile=null;onReadSource(null);onPrepared(null);detail="Prepared copy discarded. Original unchanged."},enabled=!disabled,modifier=Modifier.fillMaxWidth()){Text("Discard prepared copy")}
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PdfEditPageBar(page:Int,count:Int,enabled:Boolean,onPage:(Int)->Unit){
    FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){
        OutlinedButton(onClick={onPage(page-1)},enabled=enabled&&page>0,modifier=Modifier.heightIn(min=48.dp)){Text(stringResource(R.string.office_pdf_previous_page))}
        Text(stringResource(R.string.office_pdf_page_of,page+1,count),Modifier.padding(top=14.dp))
        OutlinedButton(onClick={onPage(page+1)},enabled=enabled&&page+1<count,modifier=Modifier.heightIn(min=48.dp)){Text(stringResource(R.string.office_pdf_next_page))}
    }
}
private fun numberLabel(value:Double):String=java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
@Composable
private fun PdfCoordinateField(label:String,value:String,change:(String)->Unit,enabled:Boolean){
    OutlinedTextField(value,{if(it.length<=18)change(it)},label={Text(label)},enabled=enabled,
        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),singleLine=true,modifier=Modifier.fillMaxWidth())
}
