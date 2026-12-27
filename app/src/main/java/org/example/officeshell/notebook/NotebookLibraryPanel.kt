package org.example.officeshell.notebook

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private data class Active(val id:String,val initial:NotebookLibrary.Loaded,val source:Uri?=null)
private data class Decision(val entry: NotebookLibrary.Entry,val purge:Boolean)

@Composable
fun NotebookPanel(
    modifier: Modifier = Modifier,
    onClose: () -> Unit = {},
    incomingUri: Uri? = null,
    onIncomingHandled: () -> Unit = {}
) {
    val context=LocalContext.current.applicationContext
    val library=remember { NotebookLibrary(File(context.noBackupFilesDir,"notebook-library-v2")) }
    val scope=rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<NotebookLibrary.Entry>>(emptyList()) }
    var active by remember { mutableStateOf<Active?>(null) }
    var busy by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var decision by remember { mutableStateOf<Decision?>(null) }
    var rename by remember { mutableStateOf<NotebookLibrary.Entry?>(null) }
    var renameText by remember { mutableStateOf("") }
    var newDialog by remember { mutableStateOf(false) }
    var newTitle by remember { mutableStateOf("Untitled notebook") }
    var pendingUri by remember { mutableStateOf<Uri?>(null) }
    var showTrash by remember { mutableStateOf(false) }

    fun runJob(job: suspend () -> Active?) {
        if(busy)return
        busy=true
        scope.launch {
            try {
                val result=withContext(Dispatchers.IO) { job() }
                entries=withContext(Dispatchers.IO) { library.list() }
                if(result!=null)active=result
                loaded=true
            } catch(e:Exception) {
                failure=e.message ?: "Notebook action failed"
                try { entries=withContext(Dispatchers.IO) { library.list() };loaded=true }catch(_:Exception){}
            } finally { busy=false }
        }
    }
    fun refresh()=runJob { null }
    LaunchedEffect(Unit) {
        runJob {
            library.migrateLegacy(NotebookJournal(File(context.noBackupFilesDir,"notebooks")))
            null
        }
    }
    LaunchedEffect(incomingUri) {
        if(incomingUri!=null && incomingUri!=pendingUri)pendingUri=incomingUri
    }
    fun import(uri:Uri) = runJob {
        require(uri.scheme=="content"){"Unsupported notebook document source"}
        val bytes=context.contentResolver.openInputStream(uri)?.use(NotebookCodec::readBounded)
            ?: error("Unable to read notebook")
        val item=library.create(NotebookCodec.decode(bytes))
        Active(item.id,library.open(item.id),uri)
    }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null)pendingUri=uri
    }
    BackHandler(enabled=true) {
        if(active!=null) { /* Editor registers a later, more specific handler. */ }
        else if(busy) failure="Wait for the notebook storage operation to finish."
        else onClose()
    }
    active?.let { a ->
        key(a.id) { NotebookEditor(library,a.id,a.initial,a.source,modifier,onClose={active=null;refresh()}) }
        return
    }

    val uri=pendingUri
    if(uri!=null) AlertDialog(onDismissRequest={pendingUri=null;onIncomingHandled()},title={Text("Import notebook?")},
        text={Text("An editable local notebook will be created. Your existing notebooks and original file remain unchanged.")},
        confirmButton={TextButton(enabled=!busy,onClick={pendingUri=null;onIncomingHandled();import(uri)}){Text("Import")}},
        dismissButton={TextButton(onClick={pendingUri=null;onIncomingHandled()}){Text("Cancel")}})
    if(newDialog) AlertDialog(onDismissRequest={newDialog=false},title={Text("New notebook")},
        text={OutlinedTextField(newTitle,{newTitle=it.take(200)},singleLine=true,label={Text("Title")})},
        confirmButton={TextButton(enabled=!busy&&newTitle.isNotBlank(),onClick={
            val title=newTitle.trim();newDialog=false
            runJob { val item=library.create(Notebook(title));Active(item.id,library.open(item.id)) }
        }){Text("Create")}},dismissButton={TextButton(onClick={newDialog=false}){Text("Cancel")}})
    rename?.let { entry ->
        AlertDialog(onDismissRequest={rename=null},title={Text("Rename notebook")},
            text={OutlinedTextField(renameText,{renameText=it.take(200)},singleLine=true,label={Text("Title")})},
            confirmButton={TextButton(enabled=!busy&&renameText.isNotBlank(),onClick={
                val title=renameText.trim();rename=null;runJob {library.rename(entry.id,title);null}
            }){Text("Rename")}},dismissButton={TextButton(onClick={rename=null}){Text("Cancel")}})
    }
    decision?.let { d ->
        AlertDialog(onDismissRequest={decision=null},
            title={Text(if(d.purge)"Permanently delete notebook?" else "Move notebook to trash?")},
            text={Text(if(d.purge)"All local generations of this notebook will be deleted. This cannot be undone." else "Its editable pages and generations are kept in Trash. You can restore it later.")},
            confirmButton={TextButton(enabled=!busy,onClick={decision=null;runJob {
                if(d.purge)library.purge(d.entry.id) else library.trash(d.entry.id)
                null
            }}){Text(if(d.purge)"Delete permanently" else "Move to trash")}},
            dismissButton={TextButton(onClick={decision=null}){Text("Cancel")}})
    }
    failure?.let { text ->
        AlertDialog(onDismissRequest={failure=null},title={Text("Notebook storage")},text={Text(text)},
            confirmButton={TextButton(onClick={failure=null}){Text("OK")}})
    }

    Column(modifier.fillMaxSize().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
            TextButton(onClick=onClose,enabled=!busy){Text("Back")}
            Text("Notebooks",style=MaterialTheme.typography.headlineSmall,modifier=Modifier.padding(top=6.dp))
            TextButton(onClick={showTrash=!showTrash},enabled=!busy){Text(if(showTrash)"Library" else "Trash")}
        }
        if(!showTrash) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)){
            Button(onClick={newTitle="Untitled notebook";newDialog=true},enabled=!busy&&loaded){Text("New notebook")}
            OutlinedButton(onClick={picker.launch(arrayOf("application/octet-stream","application/*"))},enabled=!busy&&loaded){Text("Import")}
        }
        if(busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical=8.dp))
        val displayed=entries.filter{it.trashed==showTrash}
        if(displayed.isEmpty()&&!busy&&loaded) Text(if(showTrash)"Trash is empty." else "Create a notebook or import an editable copy.",Modifier.padding(vertical=24.dp))
        if(!loaded&&!busy) OutlinedButton(onClick={refresh()}){Text("Retry")}
        LazyColumn(Modifier.fillMaxWidth().weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp),contentPadding=PaddingValues(vertical=12.dp)){
            items(displayed,key={it.id}) { entry ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(12.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)){
                        NotebookThumbnail(entry.preview,entry.paper)
                        Column(Modifier.weight(1f)) {
                            Text(entry.title?.ifBlank{"Untitled notebook"} ?: "Damaged notebook",style=MaterialTheme.typography.titleMedium,maxLines=2,overflow=TextOverflow.Ellipsis)
                            Text(if(entry.generation==null)"No readable generation; data preserved" else "${entry.pages} page(s) · generation ${entry.generation}",style=MaterialTheme.typography.bodySmall)
                            if(entry.recovered)Text("Recovered previous version",style=MaterialTheme.typography.labelSmall)
                            if(showTrash) {
                                Row(Modifier.horizontalScroll(rememberScrollState())) {
                                    TextButton(enabled=!busy,onClick={runJob {library.restore(entry.id);null}}){Text("Restore")}
                                    TextButton(enabled=!busy,onClick={decision=Decision(entry,true)}){Text("Delete")}
                                }
                            }else{
                                Row(Modifier.horizontalScroll(rememberScrollState())) {
                                    TextButton(enabled=!busy&&entry.generation!=null,onClick={runJob{Active(entry.id,library.open(entry.id))}}){Text("Open")}
                                    TextButton(enabled=!busy&&entry.generation!=null,onClick={renameText=entry.title.orEmpty();rename=entry}){Text("Rename")}
                                    TextButton(enabled=!busy,onClick={decision=Decision(entry,false)}){Text("Trash")}
                                }
                            }
                        }
                    }
                }
            }
        }
        Text("Private offline library · Up to 100 notebooks · 64 MiB generation storage",style=MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun NotebookThumbnail(ink:List<InkStroke>,paper:NotebookPaper) {
    Canvas(Modifier.size(68.dp,88.dp).background(Color(0xffe6eaf0))) {
        val page=NotebookGeometry.fit(size.width.toDouble(),size.height.toDouble())?:return@Canvas
        drawRect(Color(0xfffaf8f3),topLeft=Offset(page.left.toFloat(),page.top.toFloat()),
            size=androidx.compose.ui.geometry.Size(page.width.toFloat(),page.height.toFloat()))
        // Same logical page and pressure widths as the editable paper.
        clipRect(page.left.toFloat(),page.top.toFloat(),page.right.toFloat(),page.bottom.toFloat()){
            val l=page.left.toFloat();val t=page.top.toFloat();val w=page.width.toFloat();val h=page.height.toFloat()
            NotebookPaperGeometry.marks(paper,
                { x,y,u,v -> drawLine(Color(0xffd6dce2),Offset(l+x*w,t+y*h),Offset(l+u*w,t+v*h),strokeWidth=.5f) },
                { x,y -> drawCircle(Color(0xffd6dce2),radius=.5f,center=Offset(l+x*w,t+y*h)) })
            for(stroke in ink) {
                val color=Color(stroke.color)
                val points=stroke.points
                if(points.size==1) drawCircle(color,radius=page.strokePixels(stroke.width,points[0].pressure).coerceAtLeast(.5f)/2,center=Offset(page.x(points[0]),page.y(points[0])))
                for(i in 1 until points.size) {
                    val a=points[i-1];val b=points[i]
                    drawLine(color,Offset(page.x(a),page.y(a)),Offset(page.x(b),page.y(b)),
                        strokeWidth=page.strokePixels(stroke.width,(a.pressure+b.pressure)/2).coerceAtLeast(.5f),cap=StrokeCap.Round)
                }
            }
        }
    }
}
