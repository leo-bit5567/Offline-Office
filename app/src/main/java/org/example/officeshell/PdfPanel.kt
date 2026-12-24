package org.example.officeshell

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.example.officeshell.pdf.NativePdf
import java.io.File
import java.io.InputStream

/** No remote sources and no source mutation. The native gate is allowed to reject entire documents. */
data class PdfSession(val staged:File):DocumentSession {
    override val family=Family.PDF
    override fun close(){staged.delete()}
    companion object {
        const val LIMIT=16*1024*1024
        fun load(input:InputStream,dir:File):PdfSession {
            require(dir.mkdirs() || dir.isDirectory)
            val file=File.createTempFile("pdf-",".pdf",dir)
            try {
                input.use { stream ->
                    file.outputStream().use { out ->
                        val b=ByteArray(8192);var total=0
                        while(true){ val n=stream.read(b);if(n<0)break;if(n==0)error("PDF input read stalled");total+=n;require(total<=LIMIT){"PDF exceeds 16 MiB limit."};out.write(b,0,n) }
                    }
                }
                check(file.length()>=5 && file.inputStream().use { stream -> ByteArray(5).also { require(stream.read(it)==5) }.toString(Charsets.US_ASCII) }=="%PDF-"){"Not a supported PDF."}
                return PdfSession(file)
            }catch(e:Exception){file.delete();throw e}
        }
    }
}
private data class PdfRun(val page:Int,val objectId:Int,val text:String,val label:String)
private data class PdfEdit(val source:PdfRun,val replacement:String)
private fun parseRun(raw:String):PdfRun {
    val a=raw.split('\t',limit=7);require(a.size==7)
    val page=a[0].toInt();val id=a[1].toInt();val coords=a.subList(2,6).map{it.toDouble()};require(page>=0&&id>=0&&coords.all{it.isFinite()})
    return PdfRun(page,id,a[6],"Page ${page+1} · text object ${id+1}")
}
private fun preview(file:File,page:Int):Pair<Int,Bitmap> {
    ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
        PdfRenderer(fd).use { renderer ->
            require(page in 0 until renderer.pageCount)
            renderer.openPage(page).use { p ->
                val max=1024f;val scale=(max/maxOf(p.width,p.height)).coerceAtMost(1.5f)
                val bmp=Bitmap.createBitmap((p.width*scale).toInt().coerceAtLeast(1),(p.height*scale).toInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888)
                bmp.eraseColor(android.graphics.Color.WHITE)
                p.render(bmp,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                return renderer.pageCount to bmp
            }
        }
    }
}

/** Internal candidate route; enable only after Android end-to-end gating. */
@Composable
fun PdfPanel(book:PdfSession,modifier:Modifier,busy:Boolean,onBusy:(Boolean)->Unit,onMessage:(String)->Unit,
             onDraftChanged:(Boolean)->Unit={},onPrepared:(ByteArray?)->Unit) {
    val ctx=androidx.compose.ui.platform.LocalContext.current
    val scope=rememberCoroutineScope()
    var runs by remember(book){mutableStateOf<List<PdfRun>>(emptyList())}
    var sourceHash by remember(book){mutableStateOf<String?>(null)}
    var selected by remember(book){mutableStateOf<PdfRun?>(null)}
    var edit by remember(book){mutableStateOf("")}
    var page by remember(book){mutableIntStateOf(0)}
    var count by remember(book){mutableIntStateOf(0)}
    var bitmap by remember(book){mutableStateOf<Bitmap?>(null)}
    var detail by remember(book){mutableStateOf("Checking supported text objects…")}
    var previewFailure by remember(book){mutableStateOf<String?>(null)}
    var enumerated by remember(book){mutableStateOf(false)}
    var prepared by remember(book){mutableStateOf(false)}
    val queued=remember(book){mutableStateListOf<PdfEdit>()}
    var preparedFile by remember(book){mutableStateOf<File?>(null)}
    val latestPrepared by rememberUpdatedState(preparedFile)
    DisposableEffect(book){onDispose{latestPrepared?.delete();onDraftChanged(false);onPrepared(null)}}
    LaunchedEffect(book){
        onBusy(true)
        try{
            val (hash,found)=withContext(Dispatchers.IO){
                val data=book.staged.readBytes()
                try{NativePdf.sha256(data) to NativePdf.enumerate(data).map(::parseRun)}finally{data.fill(0)}
            }
            sourceHash=hash;runs=found
            detail=if(found.isEmpty())"Read-only: no verified editable text objects." else "Select up to eight verified text objects from this original. Verify the edits together and save a separate copy."
        }catch(e:LinkageError){detail="Read-only: native PDF editing is unavailable on this device."}
         catch(e:Exception){detail="Read-only: this PDF has unsupported or unverified content."}
        finally{enumerated=true;onMessage(detail);onBusy(false)}
    }
    LaunchedEffect(book,page,enumerated,preparedFile){
        if(!enumerated)return@LaunchedEffect
        previewFailure=null
        try{
            val (n,b)=withContext(Dispatchers.IO){preview(preparedFile?:book.staged,page)}
            bitmap=b;count=n
        }catch(_:Exception){previewFailure="Page preview unavailable."}
    }
    LazyColumn(modifier,verticalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(vertical=8.dp)){
        item {
            Text("PDF preview",style=MaterialTheme.typography.titleLarge)
            Text(if(prepared)"Verified edited preview · save a separate copy." else "Original page · queue changes and verify them together.",style=MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                OutlinedButton(onClick={page--;selected=null;edit=""},enabled=page>0&&!busy){Text("Previous")}
                Text("Page ${page+1}" + if(count>0) " / $count" else "",Modifier.padding(top=14.dp))
                OutlinedButton(onClick={page++;selected=null;edit=""},enabled=page+1<count&&!busy){Text("Next")}
            }
        }
        item { val img=bitmap;if(img!=null && !img.isRecycled)Image(img.asImageBitmap(),contentDescription=(if(prepared)"Verified edited page " else "Original page ")+(page+1),modifier=Modifier.fillMaxWidth().heightIn(max=440.dp)) else Text(previewFailure?:"Loading preview…") }
        item { OfficeMessage(detail,OfficeStatus.INFO);if(!prepared)Text("Editable text on this page",style=MaterialTheme.typography.titleMedium) }
        if(!prepared) items(runs.filter{it.page==page},key={it.objectId}){run->
            OutlinedCard(onClick={selected=run;edit=queued.firstOrNull{it.source==run}?.replacement?:run.text;onPrepared(null)},enabled=!busy,modifier=Modifier.fillMaxWidth()){
                Column(Modifier.padding(12.dp)){Text(run.label,style=MaterialTheme.typography.labelMedium);Text(run.text,style=MaterialTheme.typography.bodyLarge);queued.firstOrNull{it.source==run}?.let{q->Text("Queued: ${q.replacement}",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.primary)}}
            }
        }
        val run=selected
        if(run!=null && !prepared) item{
            Text("Original: ${run.text}",style=MaterialTheme.typography.bodyMedium)
            OutlinedTextField(edit,{if(it.length<=80)edit=it},label={Text("Replacement text")},enabled=!busy,modifier=Modifier.fillMaxWidth())
            Button(onClick={
                val existing=queued.indexOfFirst{it.source==run}
                if(edit==run.text){if(existing>=0)queued.removeAt(existing)}
                else if(existing>=0)queued[existing]=PdfEdit(run,edit)
                else if(queued.size<8)queued.add(PdfEdit(run,edit))
                onDraftChanged(queued.isNotEmpty());selected=null;edit="";detail="${queued.size} changes queued; original unchanged."
            },enabled=!busy&&edit.isNotEmpty()&&(edit!=run.text||queued.any{it.source==run})&&(queued.size<8||queued.any{it.source==run}),modifier=Modifier.fillMaxWidth()){Text("Queue replacement")}
        }
        if(!prepared&&queued.isNotEmpty()) item{
            Text("Pending edits (${queued.size}/8)",style=MaterialTheme.typography.titleLarge)
            Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
                queued.toList().forEach{q->
                    OutlinedCard(Modifier.fillMaxWidth()){
                        Column(Modifier.padding(12.dp)){
                            Text(q.source.label,style=MaterialTheme.typography.labelMedium)
                            Text(q.source.text+" → "+q.replacement)
                            TextButton(onClick={queued.remove(q);onDraftChanged(queued.isNotEmpty());if(selected==q.source){selected=null;edit=""}},enabled=!busy){Text("Remove")}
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
                            val source=book.staged.readBytes()
                            val font=ctx.assets.open("pdf/DejaVuSans.ttf").use{it.readBytes()}
                            try{NativePdf.stageBatch(source,font,hash,edits.map{it.source.page}.toIntArray(),edits.map{it.source.objectId}.toIntArray(),edits.map{it.source.text}.toTypedArray(),edits.map{it.replacement}.toTypedArray())}finally{font.fill(0);source.fill(0)}
                        }
                        require(result.size in 1..PdfSession.LIMIT)
                        val copy=withContext(Dispatchers.IO){
                            val file=File.createTempFile("verified-preview-",".pdf",book.staged.parentFile)
                            try{java.io.FileOutputStream(file).use{it.write(result);it.fd.sync()};file}catch(e:Exception){file.delete();throw e}
                        }
                        preparedFile?.delete();preparedFile=copy
                        prepared=true;queued.clear();onDraftChanged(false);onPrepared(result);detail="All edits passed native verification. Save a separate copy to keep them.";onMessage(detail)
                    }catch(_:LinkageError){onMessage("PDF editing library unavailable. Original unchanged.")}
                    catch(_:Exception){onMessage("Batch rejected by verification. No edits committed; queued changes retained.")}
                    finally{onBusy(false)}
                }
            },enabled=!busy&&sourceHash!=null,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("Verify ${queued.size} changes")}
        }
        if(prepared) item{OutlinedButton(onClick={prepared=false;preparedFile?.delete();preparedFile=null;onPrepared(null);onDraftChanged(false);selected=null;detail="Prepared copy discarded. Original unchanged."},enabled=!busy){Text("Discard prepared copy")}}
    }
}
