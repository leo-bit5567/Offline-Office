package org.example.officeshell
import java.io.File
import java.io.InputStream
class EpubSession private constructor(private val stage:File, private val model:EpubEditor, private val dir:File):DocumentSession {
 override val family=Family.EPUB
 private var modified=false
 private var retained:File?=null
 companion object {
  const val LIMIT=4*1024*1024
  const val MIME="application/epub+zip"
  fun load(input:InputStream,dir:File):EpubSession {
   dir.mkdirs();require(dir.isDirectory)
   val stage=File.createTempFile("book-",".epub",dir)
   try { input.use { from -> stage.outputStream().use { out -> val b=ByteArray(8192);var total=0;while(true){val n=from.read(b);if(n<0)break;if(n==0)error("Read failed");total+=n;require(total<=LIMIT){"EPUB compressed limit 4 MiB"};out.write(b,0,n)} } };return EpubSession(stage,EpubEditor(stage.toPath()),dir) } catch(e:Exception){stage.delete();throw e}
  }
 }
 data class Snapshot(val title:String,val chapters:List<String>,val resources:List<String>,val selected:String?,val blocks:List<Pair<String,String>>)
 @Synchronized fun snapshot(preferred:String?=null):Snapshot { val chapters=model.chapters();val p=preferred?.takeIf{it in chapters}?:chapters.firstOrNull();val blocks=mutableListOf<Pair<String,String>>();var count=0;var truncated=false
  p?.let{for(b in model.preview(it)){val t=b[0];if(blocks.size>=512||count>=131072){truncated=true;break};val shown=t.take(minOf(8192,131072-count));if(shown.length<t.length)truncated=true;blocks.add(shown to b[1]);count+=shown.length}}
  if(truncated)blocks.add("[Preview truncated; exported book retains all supported content.]" to "auto")
  return Snapshot(model.bookTitle(),chapters,model.resources(),p,blocks) }
 @Synchronized fun edit(operation:String,chapter:String?,a:String,b:String,c:String,d:String,rtl:Boolean):Snapshot {
  var selected=chapter
  when(operation){"Replace text"->model.replaceText(requireNotNull(chapter),a,b);"Rename resource"->{model.rename(a,b);if(chapter==a)selected=b};"Add chapter"->{model.addChapter(a,b,c,d,rtl);selected=a};"Remove chapter"->{model.removeChapter(requireNotNull(chapter));selected=null};"Book title"->model.title(a);"Replace CSS"->model.css(a,b);else->error("Unknown operation")}
  modified=true;retained?.delete();retained=null
  return snapshot(selected)
 }
 @Synchronized fun stylesheet(path:String)=model.stylesheet(path)
 @Synchronized fun originalBytes()=stage.readBytes()
 @Synchronized fun export():ByteArray {
  retained?.takeIf{it.isFile}?.let{return it.readBytes()}
  val dest=File.createTempFile("epub-output-",".epub",dir);require(dest.delete());try{
   if(modified)model.save(dest.toPath()) else stage.copyTo(dest)
   java.io.FileOutputStream(dest,true).use{it.fd.sync()}
   require(dest.length() in 1..LIMIT.toLong());EpubEditor(dest.toPath());retained=dest;return dest.readBytes()
  }catch(e:Exception){dest.delete();throw e}
 }
 @Synchronized fun verifiedExport(){retained?.delete();retained=null}
 @Synchronized override fun close(){retained?.delete();retained=null;stage.delete()}
 object Readback {
  fun verify(expected:ByteArray,input:InputStream){input.use{stream->val chunk=ByteArray(8192);var offset=0;while(true){val n=stream.read(chunk);if(n<0)break;if(n==0)error("Readback stalled");require(offset+n<=expected.size){"Provider returned extra bytes"};for(i in 0 until n)require(chunk[i]==expected[offset+i]){"Provider readback differs"};offset+=n};require(offset==expected.size){"Provider returned incomplete copy"}}}
 }
}
