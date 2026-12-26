package org.example.officeshell
import org.junit.Test
import org.junit.Assert.*
import java.io.File
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import java.nio.file.Files
class EpubSessionTest {
 private fun fixture()=javaClass.getResourceAsStream("/book.epub")!!.readBytes()
 private fun parts(bytes:ByteArray):Map<String,ByteArray> = ZipInputStream(ByteArrayInputStream(bytes)).use{z->val out=linkedMapOf<String,ByteArray>();while(true){val e=z.nextEntry?:break;out[e.name]=z.readBytes()};out}
 @Test fun actualOpenEditExportAndRtl(){ val dir=Files.createTempDirectory("epub-session").toFile();try{val original=fixture();val file=File(dir,"original.epub").apply{writeBytes(original)};val book=EpubSession.load(file.inputStream(),dir);val initial=book.snapshot();assertEquals(listOf("OEBPS/one.xhtml","OEBPS/two.xhtml"),initial.chapters);assertTrue(initial.blocks.any{it.first.contains("اللغة العربية")&&it.second=="rtl"});book.edit("Replace text",initial.selected,"EPUB-EDIT-ME-001","Edited English","","",false);book.edit("Replace text",initial.selected,"اللغة العربية — اختبار","العربية — تعديل محفوظ","","",false);book.edit("Book title",initial.selected,"Edited title","","","",false);book.edit("Rename resource",initial.selected,"OEBPS/one.xhtml","OEBPS/chapter-one.xhtml","","",false);book.edit("Rename resource","OEBPS/chapter-one.xhtml","OEBPS/chart.png","OEBPS/figure.png","","",false);book.edit("Replace CSS","OEBPS/chapter-one.xhtml","OEBPS/style.css","body { margin: 1em; } img { max-width: 100%; }","","",false);val add=book.edit("Add chapter",null,"OEBPS/three.xhtml","c3","الفصل الثالث","نص عربي جديد — English 123",true);assertTrue(add.blocks.any{it.second=="rtl"&&it.first.contains("English 123")});val done=book.edit("Remove chapter","OEBPS/two.xhtml","","","","",false);assertEquals(listOf("OEBPS/chapter-one.xhtml","OEBPS/three.xhtml"),done.chapters);val exported=book.export();val a=parts(original);val b=parts(exported);assertArrayEquals(a["OEBPS/chart.png"],b["OEBPS/figure.png"]);assertArrayEquals(a["META-INF/container.xml"],b["META-INF/container.xml"]);assertFalse(b.containsKey("OEBPS/two.xhtml"));assertArrayEquals(original,file.readBytes());assertEquals("mimetype",ZipInputStream(ByteArrayInputStream(exported)).use{z->val first=z.nextEntry;assertEquals(0,first.method);first.name});val exportedPath=File(dir,"real-export.epub").apply{writeBytes(exported)};val reopened=EpubEditor(exportedPath.toPath());assertEquals("Edited title",reopened.bookTitle());assertTrue(reopened.preview("OEBPS/chapter-one.xhtml").any{it[0].contains("Edited English")});book.close();System.getProperty("epub.test.output")?.let{File(it).writeBytes(exported)} }finally{dir.deleteRecursively()} }
 @Test fun invalidEditRollsBackAndInputLimits(){val dir=Files.createTempDirectory("epub-guard").toFile();try{val s=EpubSession.load(ByteArrayInputStream(fixture()),dir);val a=s.snapshot();assertThrows(IllegalArgumentException::class.java){s.edit("Add chapter",null,"OEBPS/new.xhtml","c1","Bad","Bad",false)};assertEquals(a,s.snapshot());assertThrows(IllegalArgumentException::class.java){s.edit("Replace CSS",null,"OEBPS/style.css","body{background:url(https://example.invalid/x)}","","",false)};assertEquals(a,s.snapshot());assertThrows(IllegalArgumentException::class.java){EpubSession.load(ByteArrayInputStream(ByteArray(EpubSession.LIMIT+1)),dir)};s.close();assertTrue(dir.listFiles()!!.isEmpty())}finally{dir.deleteRecursively()}}
 @Test fun noOpAndFailedReadbackRecovery(){val dir=Files.createTempDirectory("epub-recovery").toFile();try{val original=fixture();val book=EpubSession.load(ByteArrayInputStream(original),dir);val bytes=book.export();assertArrayEquals(original,bytes);assertEquals(2,dir.listFiles()!!.size);assertThrows(IllegalArgumentException::class.java){EpubSession.Readback.verify(bytes,ByteArrayInputStream(bytes.copyOf(bytes.size-1)))};assertThrows(IllegalArgumentException::class.java){EpubSession.Readback.verify(bytes,ByteArrayInputStream(bytes+byteArrayOf(1)))};assertThrows(java.io.IOException::class.java){EpubSession.Readback.verify(bytes,object:java.io.InputStream(){override fun read():Int=throw java.io.IOException("grant revoked")})};assertEquals(2,dir.listFiles()!!.size);assertArrayEquals(bytes,book.export());EpubSession.Readback.verify(bytes,ByteArrayInputStream(bytes));book.verifiedExport();assertEquals(1,dir.listFiles()!!.size);book.close();assertTrue(dir.listFiles()!!.isEmpty())}finally{dir.deleteRecursively()}}

 @Test fun exclusivePublicationRejectsExistingSymlinkAndConcurrentDestination(){
  val dir=Files.createTempDirectory("epub-exclusive").toFile()
  try{
   val original=fixture();val source=File(dir,"source.epub").apply{writeBytes(original)}
   val editor=EpubEditor(source.toPath());editor.replaceText("OEBPS/one.xhtml","EPUB-EDIT-ME-001","QA EPUB edit العربية")
   val edited=File(dir,"edited.epub");editor.save(edited.toPath());assertFalse(edited.readBytes().contentEquals(original))
   val existing=File(dir,"existing.epub").apply{writeText("existing sentinel")}
   assertThrows(java.nio.file.FileAlreadyExistsException::class.java){EpubEditor.publishVerifiedPrivateCopy(edited.toPath(),existing.toPath())}
   assertEquals("existing sentinel",existing.readText())
   val dangling=File(dir,"missing-target.epub");val link=File(dir,"dangling.epub");Files.createSymbolicLink(link.toPath(),dangling.toPath())
   assertThrows(java.nio.file.FileAlreadyExistsException::class.java){EpubEditor.publishVerifiedPrivateCopy(edited.toPath(),link.toPath())}
   assertTrue(Files.isSymbolicLink(link.toPath()));assertFalse(dangling.exists())
   val samePath=File(dir,"same-destination.epub");val start=java.util.concurrent.CountDownLatch(1)
   val worker=java.util.concurrent.Executors.newFixedThreadPool(2)
   try{
    val alternatives=listOf(source,edited)
    val attempts=alternatives.map{candidate->worker.submit<Boolean>{start.await();try{EpubEditor.publishVerifiedPrivateCopy(candidate.toPath(),samePath.toPath());true}catch(_:java.nio.file.FileAlreadyExistsException){false}}}
    start.countDown();val won=attempts.map{it.get(10,java.util.concurrent.TimeUnit.SECONDS)}
    assertEquals(1,won.count{it});assertArrayEquals(alternatives[won.indexOf(true)].readBytes(),samePath.readBytes())
    assertArrayEquals(original,source.readBytes());assertEquals("existing sentinel",existing.readText())
   }finally{worker.shutdownNow()}
  }finally{dir.deleteRecursively()}
 }
 @Test fun retainedCopyRejectsReplacementSymlinkAndChangedBytesWithoutDeletingThem(){
  val root=Files.createTempDirectory("epub-retained-identity").toFile()
  try{
   val original=fixture();val target=File(root,"source.epub").apply{writeBytes(original)}
   for(case in listOf("replacement","symlink","changed")){
    val dir=File(root,case).apply{check(mkdir())};val book=EpubSession.load(original.inputStream(),dir)
    try{
     val exported=book.export();assertArrayEquals(original,exported)
     val owned=dir.listFiles()!!.single{it.isDirectory};val copy=File(owned,"copy.epub");val displaced=File(dir,"displaced.epub")
     when(case){
      "replacement"->{Files.move(copy.toPath(),displaced.toPath());copy.writeText("replacement sentinel")}
      "symlink"->{Files.move(copy.toPath(),displaced.toPath());Files.createSymbolicLink(copy.toPath(),target.toPath())}
      "changed"->copy.writeText("changed sentinel")
     }
     assertThrows(Exception::class.java){book.export()}
     book.verifiedExport()
     when(case){
      "replacement"->{assertEquals("replacement sentinel",copy.readText());assertArrayEquals(exported,displaced.readBytes())}
      "symlink"->{assertTrue(Files.isSymbolicLink(copy.toPath()));assertArrayEquals(exported,displaced.readBytes())}
      "changed"->assertEquals("changed sentinel",copy.readText())
     }
     assertArrayEquals(original,target.readBytes())
    }finally{book.close()}
   }
  }finally{root.deleteRecursively()}
 }
 @Test fun verifiedPrivateCopyRegeneratesAfterCacheEviction(){
  val root=Files.createTempDirectory("epub-cache-eviction").toFile()
  try{
   val original=fixture();val source=File(root,"original.epub").apply{writeBytes(original)}
   for(edited in listOf(false,true)){
    val dir=File(root,if(edited)"edited" else "unchanged").apply{check(mkdir())}
    val book=EpubSession.load(source.inputStream(),dir)
    try{
     if(edited)book.edit("Replace text","OEBPS/one.xhtml","EPUB-EDIT-ME-001","QA EPUB edit العربية","","",true)
     val first=book.export();val firstDir=dir.listFiles()!!.single{it.isDirectory}
     assertTrue(File(firstDir,"copy.epub").delete())
     val second=book.export();val secondDir=dir.listFiles()!!.single{it.isDirectory}
     assertNotEquals(firstDir,secondDir);assertArrayEquals(second,book.export())
     assertTrue(File(secondDir,"copy.epub").delete());assertTrue(secondDir.delete())
     val third=book.export();assertArrayEquals(third,book.export())
     if(!edited){assertArrayEquals(original,first);assertArrayEquals(original,second);assertArrayEquals(original,third)}
     else for(bytes in listOf(first,second,third)){
      assertTrue(String(parts(bytes).getValue("OEBPS/one.xhtml"),Charsets.UTF_8).contains("QA EPUB edit العربية"))
      assertArrayEquals(parts(original)["OEBPS/two.xhtml"],parts(bytes)["OEBPS/two.xhtml"])
      EpubSession.Readback.verify(bytes,bytes.inputStream())
     }
     assertArrayEquals(original,source.readBytes());book.verifiedExport()
    }finally{book.close()}
    assertTrue(dir.listFiles()!!.isEmpty())
   }
  }finally{root.deleteRecursively()}
 }

 @Test fun emptyUnfinishedPrivateSaveCanRetryAfterSourceRestored(){
  val root=Files.createTempDirectory("epub-empty-stage-retry").toFile()
  try{
   val original=fixture();val source=File(root,"original.epub").apply{writeBytes(original)}
   val dir=File(root,"private").apply{check(mkdir())};val book=EpubSession.load(source.inputStream(),dir)
   try{
    val stage=dir.listFiles()!!.single()
    assertTrue(stage.delete()) // ordinary cache loss before the first private copy
    assertThrows(java.nio.file.NoSuchFileException::class.java){book.export()}
    val pending=dir.listFiles()!!.single();assertTrue(pending.isDirectory);assertTrue(pending.listFiles()!!.isEmpty())
    assertThrows(java.nio.file.NoSuchFileException::class.java){book.export()}
    assertEquals(listOf(pending),dir.listFiles()!!.toList())
    stage.writeBytes(original) // restore synthetic private cache from known original
    assertArrayEquals(original,book.export());assertEquals(pending,dir.listFiles()!!.single{it.isDirectory})
    assertArrayEquals(original,source.readBytes());book.verifiedExport()
   }finally{book.close()}
   assertTrue(dir.listFiles()!!.isEmpty())
  }finally{root.deleteRecursively()}
 }

}
