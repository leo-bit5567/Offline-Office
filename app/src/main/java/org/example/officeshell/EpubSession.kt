package org.example.officeshell
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.attribute.BasicFileAttributes
class EpubSession private constructor(private val stage:File, private val model:EpubEditor, private val dir:File):DocumentSession {
 override val family=Family.EPUB
 private var modified=false
 private var closed=false
 private data class Retained(val file:File,val proof:EpubEditor.PrivateCopyProof,val directoryOwner:Any)
 private var retained:Retained?=null
 private data class Unfinished(val directory:File,val owner:Any?)
 private var unfinished:Unfinished?=null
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
  check(!closed);val selected=legacyEdit(operation,chapter,a,b,c,d,rtl);modified=true;deleteRetained();return snapshot(selected)
 }
 private fun legacyEdit(operation:String,chapter:String?,a:String,b:String,c:String,d:String,rtl:Boolean):String? {
  var selected=chapter
  when(operation){"Replace text"->model.replaceText(requireNotNull(chapter),a,b);"Rename resource"->{model.rename(a,b);if(chapter==a)selected=b};"Add chapter"->{model.addChapter(a,b,c,d,rtl);selected=a};"Remove chapter"->{model.removeChapter(requireNotNull(chapter));selected=null};"Book title"->model.title(a);"Replace CSS"->model.css(a,b);else->error("Unknown operation")}
  return selected
 }
 /** New editor commands carry the exact selected text identity from the chapter snapshot. */
 internal data class AuthorRequest(val mode:String,val chapter:String?,val a:String="",val b:String="",val c:String="",val d:String="",val rtl:Boolean=false,val run:EpubAuthoring.Run?=null,val tag:String="p",val direction:String="auto",val emphasis:String="none",val paragraph:EpubRichAuthoring.Paragraph?=null,val start:Int=0,val end:Int=0,val replaceRange:Boolean=false,val rangeFormat:String="keep",val family:String="keep",val size:String="keep",val alignment:String="keep")
 @Synchronized internal fun paragraphs(chapter:String):List<EpubRichAuthoring.Paragraph>{check(!closed);return EpubRichAuthoring(model).paragraphs(chapter)}
 @Synchronized internal fun directRuns(chapter:String):List<EpubAuthoring.Run>{check(!closed);return EpubAuthoring(model).runs(chapter)}
 /** Host-owned transaction: checked against the live owner and recovery commit before exposing any change. */
 @Synchronized internal fun authorForUi(request:AuthorRequest,stillCurrent:()->Boolean,commit:()->Unit):Snapshot {
  check(!closed&&stillCurrent()){"Book selection expired"}
  val before=LinkedHashMap(model.files);val opf=model.opf;val nav=model.nav;val oldModified=modified
  try{
   val author=EpubAuthoring(model);var selected=request.chapter
   when(request.mode){
    "Format or replace range"->{val paragraph=requireNotNull(request.paragraph);require(paragraph.chapter==selected);EpubRichAuthoring(model).editRange(paragraph,request.start,request.end,request.replaceRange,request.a,request.rangeFormat,request.family,request.size,request.alignment)}
    "Delete paragraph"->{val paragraph=requireNotNull(request.paragraph);require(paragraph.chapter==selected);EpubRichAuthoring(model).deleteParagraph(paragraph)}
    "Remove chapter"->{author.removeChapter(requireNotNull(selected));selected=null}
    "Edit selected text"->{val run=requireNotNull(request.run);require(run.chapter==selected);author.edit(run,request.a,request.tag,request.direction,request.emphasis)}
    "Add paragraph"->author.appendParagraph(requireNotNull(selected),request.a,request.tag,request.direction,request.emphasis)
    "New chapter"->selected=author.addChapter(request.a,request.b,request.rtl)
    "Book metadata"->author.setMetadata(request.a,request.b)
    "Rename chapter title"->author.renameChapter(requireNotNull(selected),request.a)
    "Move earlier"->author.moveChapter(requireNotNull(selected),-1)
    "Move later"->author.moveChapter(requireNotNull(selected),1)
    else->selected=legacyEdit(request.mode,selected,request.a,request.b,request.c,request.d,request.rtl)
   }
   val result=snapshot(selected);check(!closed&&stillCurrent()){"Book selection expired"};commit()
   modified=true;deleteRetained();return result
  }catch(e:Throwable){model.files.clear();model.files.putAll(before);model.opf=opf;model.nav=nav;modified=oldModified;throw e}
 }
 /** Typed local PNG preview and authoring model. */
 @Synchronized fun richPreview(chapter:String):List<EpubEditor.PreviewBlock> = model.richPreview(chapter)
 @Synchronized fun replacePng(chapter:String,path:String,expectedSha:String,png:ByteArray):List<EpubEditor.PreviewBlock> {
  val result=model.replacePng(chapter,path,expectedSha,png)
  modified=true;deleteRetained()
  return result
 }
 internal data class ImageUiSnapshot(val base:Snapshot,val rich:List<EpubEditor.PreviewBlock>?,val eligible:Set<EpubImageSelection>)
 @Synchronized internal fun imageUiSnapshot(preferred:String?):ImageUiSnapshot {
  check(!closed){"EPUB session closed"};val base=snapshot(preferred);val chapter=base.selected
  val rich=if(chapter==null)null else try{model.richPreview(chapter)}catch(_:Exception){null}catch(_:OutOfMemoryError){null}
  val eligible=if(chapter==null||rich==null)emptySet() else rich.mapNotNull{block->
   val path=block.resourcePath;val digest=block.sha256
   if(path!=null&&digest!=null&&model.ordinaryPngEligible(chapter,path,digest))EpubImageSelection(chapter,path,digest,block.width,block.height,channels=block.channels) else null
  }.toSet()
  return ImageUiSnapshot(base,rich,eligible)
 }
 /** The picker is a host-owned one-shot operation. The outer transaction
  * rolls the approved model edit back if its host/session ticket expires
  * while PNG decoding/validation runs, or if commit notification fails.
  * Schedule recovery inside the rollback-capable transaction; concurrent
  * synchronized export cannot observe the model before retained state is
  * finalized. A closed session never starts an edit. */
 @Synchronized internal fun replacePngForUi(selection:EpubImageSelection,png:ByteArray,stillCurrent:()->Boolean,changed:()->Unit,commitOwner:()->Boolean){
  check(!closed&&stillCurrent()){"Image selection expired"}
  if(selection.insertion){
   val before=LinkedHashMap(model.files);val oldOpf=model.opf;val oldNav=model.nav
   try{EpubAuthoring(model).appendImage(selection.chapter,selection.alt,png);check(!closed&&stillCurrent()&&commitOwner()){"Image selection expired"};changed()}
   catch(e:Throwable){model.files.clear();model.files.putAll(before);model.opf=oldOpf;model.nav=oldNav;throw e}
  }else model.replacePngForUi(selection.chapter,selection.path,selection.digest,png,{!closed&&stillCurrent()},{!closed&&commitOwner()},changed)
  modified=true;deleteRetained()
 }
 @Synchronized fun stylesheet(path:String)=model.stylesheet(path)
 @Synchronized fun originalBytes()=stage.readBytes()
 @Synchronized fun export():ByteArray {
  retained?.let{copy->
   val parent=copy.file.parentFile.toPath()
   if(Files.notExists(parent,LinkOption.NOFOLLOW_LINKS)){
    // Android cache may legitimately be evicted; no old path is reused.
    retained=null
   }else{
    require(sameOwnedDirectory(copy.file,copy.directoryOwner)){"Private EPUB output directory changed"}
    if(Files.notExists(copy.file.toPath(),LinkOption.NOFOLLOW_LINKS)){
     retained=null
     // Clean only the empty, recorded private directory in normal app ownership.
     try{if(sameOwnedDirectory(copy.file,copy.directoryOwner))Files.delete(parent)}catch(_:Exception){}
    }else{
     val bytes=EpubEditor.readOwnedPrivateCopy(copy.file.toPath(),copy.proof.key)
     require(copy.proof.matches(bytes)){"Private EPUB retained bytes changed"};return bytes
    }
   }
  }
  // An incomplete copy was never exposed. Reuse only a confirmed empty
  // directory already allocated by this session; otherwise refuse another
  // allocation while that unfinished directory exists.
  val previous=unfinished
  val ownedDir=if(previous==null||Files.notExists(previous.directory.toPath(),LinkOption.NOFOLLOW_LINKS)){
   Files.createTempDirectory(dir.toPath(),"epub-output-").toFile().also{unfinished=Unfinished(it,null)}
  }else{
   val path=previous.directory.toPath()
   val attrs=Files.readAttributes(path,BasicFileAttributes::class.java,LinkOption.NOFOLLOW_LINKS)
   require(previous.owner!=null&&attrs.isDirectory&&attrs.fileKey()==previous.owner&&
       Files.notExists(path.resolve("copy.epub"),LinkOption.NOFOLLOW_LINKS)&&
       Files.newDirectoryStream(path).use{!it.iterator().hasNext()}){
    "Unfinished private EPUB copy remains; reopen the recovered document to retry."
   }
   previous.directory
  }
  // Each private output directory belongs only to this synchronized session;
  // no partial candidate is exposed to the document provider.
  val directoryAttrs=Files.readAttributes(ownedDir.toPath(),BasicFileAttributes::class.java,LinkOption.NOFOLLOW_LINKS)
  val directoryOwner=checkNotNull(directoryAttrs.fileKey()){ "Private EPUB output directory identity unavailable" }
  require(directoryAttrs.isDirectory){"Private EPUB output directory unavailable"}
  if(previous!=null&&ownedDir==previous.directory)require(previous.owner==directoryOwner){"Private EPUB output directory changed"}
  unfinished=Unfinished(ownedDir,directoryOwner)
  val dest=File(ownedDir,"copy.epub")
  val verified=if(modified)model.saveVerifiedPrivateCopy(dest.toPath()) else EpubEditor.publishVerifiedPrivateCopy(stage.toPath(),dest.toPath())
  require(sameOwnedDirectory(dest,directoryOwner)){"Private EPUB output directory changed"}
  val bytes=EpubEditor.readOwnedPrivateCopy(dest.toPath(),verified.key)
  require(verified.matches(bytes)){"Private EPUB output bytes changed"}
  EpubEditor(dest.toPath());retained=Retained(dest,verified,directoryOwner);unfinished=null;return bytes
 }
 private fun sameOwnedDirectory(file:File,owner:Any):Boolean{
  val current=Files.readAttributes(file.parentFile.toPath(),BasicFileAttributes::class.java,LinkOption.NOFOLLOW_LINKS)
  return current.isDirectory&&current.fileKey()==owner
 }
 private fun deleteOwnedStage(file:File,proof:EpubEditor.PrivateCopyProof?,directoryOwner:Any){
  // No recursive directory deletion; once the original descriptor is closed,
  // require exact retained digest as well as identity before removing bytes.
  try{
   if(!sameOwnedDirectory(file,directoryOwner))return
   if(proof!=null){val bytes=EpubEditor.readOwnedPrivateCopy(file.toPath(),proof.key);if(proof.matches(bytes))EpubEditor.deleteOwnedPrivateCopy(file.toPath(),proof.key)}
   if(sameOwnedDirectory(file,directoryOwner))Files.delete(file.parentFile.toPath())
  }catch(_:Exception){ /* leave absent, replaced, changed or nonempty stage rather than remove unrelated bytes */ }
 }
 private fun deleteRetained(){retained?.let{deleteOwnedStage(it.file,it.proof,it.directoryOwner)};retained=null}
 @Synchronized fun verifiedExport(){deleteRetained()}
 @Synchronized override fun close(){closed=true;deleteRetained();stage.delete()}
 object Readback {
  fun verify(expected:ByteArray,input:InputStream){input.use{stream->val chunk=ByteArray(8192);var offset=0;while(true){val n=stream.read(chunk);if(n<0)break;if(n==0)error("Readback stalled");require(offset+n<=expected.size){"Provider returned extra bytes"};for(i in 0 until n)require(chunk[i]==expected[offset+i]){"Provider readback differs"};offset+=n};require(offset==expected.size){"Provider returned incomplete copy"}}}
 }
}
