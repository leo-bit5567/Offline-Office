package org.example.officeshell.notebook

import android.content.Context
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import java.util.concurrent.Executors

/** Native stylus view, one pointer owns the stroke. */
private class InkView(context: Context) : View(context) {
    var strokes: List<InkStroke> = emptyList(); set(v) { field = v; invalidate() }
    var pen = 0xff172335.toInt()
    var penWidth = 0.006f
    var erasing = false
    var fingerInk = true
    var onStroke: (InkStroke) -> Unit = {}
    var onErase: (InkPoint) -> Unit = {}
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap=Paint.Cap.ROUND; strokeJoin=Paint.Join.ROUND }
    private var active = -1
    private var activePoints = ArrayList<InkPoint>()
    private var activePen = pen
    private var activeWidth = penWidth
    private var activeEraser = false
    private fun point(x: Float, y: Float, pressure: Float) = InkPoint(
        (x / width.coerceAtLeast(1)).coerceIn(0f,1f),
        (y / height.coerceAtLeast(1)).coerceIn(0f,1f),
        (if (pressure.isFinite()) pressure else .5f).coerceIn(0f,1f))
    private fun append(p: InkPoint) {
        if (activePoints.size < NotebookCodec.MAX_STROKE_POINTS && activePoints.lastOrNull()!=p) activePoints.add(p)
    }
    private fun start(e: MotionEvent, index: Int): Boolean {
        val tool = e.getToolType(index)
        if (!fingerInk && tool != MotionEvent.TOOL_TYPE_STYLUS && tool != MotionEvent.TOOL_TYPE_ERASER) return false
        active = e.getPointerId(index); activePoints = ArrayList()
        activePen=pen; activeWidth=penWidth; activeEraser=erasing || tool==MotionEvent.TOOL_TYPE_ERASER
        append(point(e.getX(index), e.getY(index), e.getPressure(index)))
        parent?.requestDisallowInterceptTouchEvent(true)
        invalidate(); return true
    }
    private fun finish() {
        val result = activePoints.toList()
        active=-1;activePoints.clear()
        if (activeEraser) result.lastOrNull()?.let(onErase)
        else if(result.isNotEmpty()) onStroke(InkStroke(activePen,activeWidth,result))
        parent?.requestDisallowInterceptTouchEvent(false); invalidate()
    }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if(!isEnabled)return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { if (!start(event,0)) return false }
            MotionEvent.ACTION_POINTER_DOWN -> {
                val i=event.actionIndex
                if(event.getToolType(i)==MotionEvent.TOOL_TYPE_STYLUS &&
                    event.findPointerIndex(active).let { it>=0 && event.getToolType(it)==MotionEvent.TOOL_TYPE_FINGER }) {
                    activePoints.clear(); start(event,i)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val i=event.findPointerIndex(active); if(i<0) return true
                for(h in 0 until event.historySize) append(point(event.getHistoricalX(i,h),event.getHistoricalY(i,h),event.getHistoricalPressure(i,h)))
                append(point(event.getX(i),event.getY(i),event.getPressure(i)));invalidate()
            }
            MotionEvent.ACTION_UP,MotionEvent.ACTION_POINTER_UP -> {
                val i=event.actionIndex
                if(event.getPointerId(i)==active) {
                    append(point(event.getX(i),event.getY(i),event.getPressure(i)));finish();performClick()
                }
            }
            MotionEvent.ACTION_CANCEL -> { active=-1;activePoints.clear();invalidate();parent?.requestDisallowInterceptTouchEvent(false) }
        }
        return true
    }
    override fun performClick(): Boolean { super.performClick(); return true }
    private fun render(canvas: AndroidCanvas, stroke: InkStroke) {
        val pts=stroke.points; if(pts.isEmpty())return
        paint.color=stroke.color
        val base=stroke.width*minOf(width,height)
        fun w(p: Float) = (base*(.35f+.65f*p)).coerceAtLeast(.5f)
        if(pts.size==1){ paint.style=Paint.Style.FILL; canvas.drawCircle(pts[0].x*width, pts[0].y*height,w(pts[0].pressure)/2f,paint);return }
        paint.style=Paint.Style.STROKE
        for(i in 1 until pts.size) {
            val a=pts[i-1];val b=pts[i];paint.strokeWidth=w((a.pressure+b.pressure)/2)
            canvas.drawLine(a.x*width,a.y*height,b.x*width,b.y*height,paint)
        }
    }
    override fun onDraw(canvas: AndroidCanvas) {
        canvas.drawColor(0xfffaf8f3.toInt())
        for(s in strokes)render(canvas,s)
        if(!activeEraser && activePoints.isNotEmpty())render(canvas,InkStroke(activePen,activeWidth,activePoints))
    }
}

/** Serialized background writer; pending edits coalesced, close does not cancel saves. */
private class JournalWriter(private val save: (Notebook)->Unit, private val report:(Notebook, String?) -> Unit) {
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var pending: Notebook? = null
    private var running=false
    @Synchronized fun submit(book: Notebook) {
        pending=book
        if(running)return
        running=true
        worker.execute {
            while(true) {
                val next=synchronized(this){ val b=pending;pending=null;if(b==null)running=false;b } ?: break
                val error=try { save(next);null } catch(e: Exception){ e.message ?: "Notebook save failed" }
                main.post { report(next,error) }
            }
        }
    }
    fun task(block: () -> Unit) { worker.execute(block) }
    fun close() { worker.shutdown() }
}

@Composable
internal fun NotebookEditor(
    library: NotebookLibrary, id: String, initial: NotebookLibrary.Loaded, importedUri: android.net.Uri?,
    modifier: Modifier = Modifier, onClose: () -> Unit = {}
) {
    val context=LocalContext.current
    val app=context.applicationContext
    val main=remember{Handler(Looper.getMainLooper())}
    val session=remember { NotebookSession(initial.book) }
    var book by remember { mutableStateOf(initial.book) }
    var pageIndex by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf(if(initial.recovered) "Recovered previous generation; damaged versions kept" else "Saved on this device") }
    var failure by remember { mutableStateOf<String?>(null) }
    var alive by remember { mutableStateOf(true) }
    var dirty by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var exportedCopy by remember { mutableStateOf<Notebook?>(null) }
    var confirmLeave by remember { mutableStateOf(false) }
    var fingerInk by remember { mutableStateOf(true) }
    var erasing by remember { mutableStateOf(false) }
    var pen by remember { mutableIntStateOf(0xff172335.toInt()) }
    var penWidth by remember { mutableFloatStateOf(.006f) }
    var editText by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val generation=remember { java.util.concurrent.atomic.AtomicLong(initial.generation) }
    val writer=remember { JournalWriter({ generation.set(library.save(id,it,generation.get()).generation) }) { saved,err ->
        if(alive && book==saved) {
            dirty=err!=null; status=if(err==null) "Saved on this device" else "Not saved"
            if(err!=null) failure=err
        }
    }}
    DisposableEffect(Unit) { onDispose { alive=false;writer.close() } }
    fun publish() {
        book=session.book;pageIndex=pageIndex.coerceIn(0,book.pages.lastIndex)
        dirty=true;status="Saving…";writer.submit(book)
    }
    fun mutate(block: (NotebookSession) -> Unit) {
        try { block(session);publish() } catch(e: Exception){ failure=e.message ?: "Edit cannot be applied" }
    }
    val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.offlineoffice.notebook")) { uri ->
        if(uri!=null) {
            val snapshot=book
            val source=importedUri
            busy=true;status="Exporting…"
            writer.task {
                try {
                    val bytes=NotebookCodec.encode(snapshot)
                    try {
                        val result=org.example.officeshell.SafDocumentCopy.write(app,source,uri,bytes)
                        main.post {
                            if(alive){
                                busy=false
                                if(result.status==org.example.officeshell.SafCopyGate.Status.VERIFIED){
                                    status=if(dirty)"Copy verified; original notebook not saved" else "Export verified"
                                    exportedCopy=snapshot
                                }else{
                                    status="Local notebook retained"
                                    failure=org.example.officeshell.SafCopyGate.failureMessage(result,false)
                                }
                            }
                        }
                    } finally {bytes.fill(0)}
                } catch(e:Exception) { main.post { if(alive){status="Local notebook retained";failure=e.message ?: "Export failed";busy=false} } }
            }
        }
    }
    if(confirmDelete) AlertDialog(onDismissRequest={confirmDelete=false}, title={Text("Remove this page?")},
        text={Text("You can undo this until the notebook is closed.")},
        confirmButton={TextButton(onClick={confirmDelete=false;mutate{it.removePage(pageIndex)}}){Text("Remove")}},
        dismissButton={TextButton(onClick={confirmDelete=false}){Text("Cancel")}})
    if(failure!=null) AlertDialog(onDismissRequest={failure=null},title={Text("Notebook")},text={Text(failure.orEmpty())},
        confirmButton={TextButton(onClick={failure=null}){Text("OK")}})
    fun leave() {
        if(!busy&&!dirty)onClose()
        else if(!busy&&exportedCopy==book)confirmLeave=true
        else failure="Wait for saving, retry, or keep these edits as a separate notebook or verified export."
    }
    if(confirmLeave)AlertDialog(onDismissRequest={confirmLeave=false},title={Text("Return to library?")},
        text={Text("Your edits are in the verified exported copy. The previous locally saved notebook will remain unchanged.")},
        confirmButton={TextButton(onClick={confirmLeave=false;onClose()}){Text("Return")}},
        dismissButton={TextButton(onClick={confirmLeave=false}){Text("Stay")}})
    BackHandler(enabled=true) { leave() }
    val ready=!busy
    Column(modifier.fillMaxSize().padding(12.dp)) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
            TextButton(onClick={leave()},enabled=!busy) { Text("Library") }
            TextButton(onClick={export.launch("Notebook.onb")},enabled=ready){Text("Save copy")}
        }
        Text(status, style=MaterialTheme.typography.labelMedium)
        if(dirty) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            TextButton(onClick={writer.submit(book)},enabled=!busy){Text("Retry save")}
            TextButton(enabled=!busy,onClick={
                val snapshot=book;busy=true
                writer.task {
                    try {
                        library.create(snapshot)
                        main.post { if(alive){busy=false;dirty=false;onClose()} }
                    }catch(e:Exception){main.post{if(alive){busy=false;failure=e.message ?: "Unable to keep separate notebook"}}}
                }
            }) {Text("Keep as new notebook")}
        }
        OutlinedTextField(book.title,{v->if(v.toByteArray().size<=1024)mutate{it.edit(it.book.copy(title=v))}},
            enabled=ready,label={Text("Notebook title")},singleLine=true,modifier=Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
            TextButton(onClick={pageIndex--},enabled=ready&&pageIndex>0){Text("Previous")}
            Text("Page ${pageIndex+1} / ${book.pages.size}",modifier=Modifier.padding(top=14.dp))
            TextButton(onClick={pageIndex++},enabled=ready&&pageIndex<book.pages.lastIndex){Text("Next")}
            TextButton(onClick={mutate{it.addPage()};pageIndex=book.pages.lastIndex},enabled=ready&&book.pages.size<NotebookCodec.MAX_PAGES){Text("Add")}
            TextButton(onClick={confirmDelete=true},enabled=ready&&book.pages.size>1){Text("Remove")}
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
            TextButton(onClick={mutate{it.undo()}},enabled=ready&&session.canUndo){Text("Undo")}
            TextButton(onClick={mutate{it.redo()}},enabled=ready&&session.canRedo){Text("Redo")}
            FilterChip(selected=!erasing,onClick={erasing=false},label={Text("Pen")})
            FilterChip(selected=erasing,onClick={erasing=true},label={Text("Eraser")})
            TextButton(onClick={editText=!editText},enabled=ready){Text(if(editText)"Ink" else "Text")}
        }
        if(editText) {
            OutlinedTextField(book.pages[pageIndex].note,{v->
                if(v.toByteArray().size<=NotebookCodec.MAX_TEXT_BYTES) mutate { it.page(pageIndex,it.book.pages[pageIndex].copy(note=v)) }
            },label={Text("Page notes")},enabled=ready,modifier=Modifier.fillMaxWidth().weight(1f))
        }else{
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                FilterChip(selected=fingerInk,onClick={fingerInk=!fingerInk},label={Text(if(fingerInk)"Touch ink" else "Stylus only")})
                FilterChip(selected=penWidth>.01f,onClick={penWidth=if(penWidth>.01f).006f else .015f},label={Text("Wide pen")})
                FilterChip(selected=pen==0xff3366cc.toInt(),onClick={pen=if(pen==0xff3366cc.toInt())0xff172335.toInt() else 0xff3366cc.toInt()},label={Text("Blue")})
            }
            AndroidView(factory={InkView(it).apply { contentDescription="Editable handwriting canvas" }},
                modifier=Modifier.fillMaxWidth().weight(1f),update={v->
                    v.isEnabled=ready;v.strokes=book.pages[pageIndex].strokes;v.pen=pen;v.penWidth=penWidth;v.fingerInk=fingerInk;v.erasing=erasing
                    v.onStroke={s->if(ready)mutate { it.page(pageIndex,it.book.pages[pageIndex].let{p->p.copy(strokes=p.strokes+s)}) }}
                    v.onErase={p->if(ready)mutate { s->
                        val page=s.book.pages[pageIndex]
                        val index=page.strokes.indexOfLast { stroke -> stroke.points.any { q -> val x=p.x-q.x;val y=p.y-q.y; x*x+y*y<.0016f } }
                        if(index>=0)s.page(pageIndex,page.copy(strokes=page.strokes.toMutableList().apply{removeAt(index)}))
                    }}
                })
        }
    }
}
