package org.example.officeshell

import org.junit.Test
import org.junit.Assert.*
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipInputStream
import org.example.officeshell.recovery.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class EpubAuthoringTest {
 private fun fixture()=javaClass.getResourceAsStream("/book.epub")!!.use{it.readBytes()}
 private fun parts(bytes:ByteArray)=ZipInputStream(bytes.inputStream()).use{z->val out=linkedMapOf<String,ByteArray>();while(true){val e=z.nextEntry?:break;out[e.name]=z.readBytes()};out}
 private fun png()=EpubPng.encodeArgb(64,32,4,IntArray(64*32){i->if(i%64<32)0xFFEE7722.toInt() else 0x804488CC.toInt()})
 private fun <T> await(call:((Result<T>)->Unit)->Unit):T{val ready=CountDownLatch(1);val result=AtomicReference<Result<T>>();call{result.set(it);ready.countDown()};check(ready.await(10,TimeUnit.SECONDS));return result.get().getOrThrow()}
 @Test fun actualAuthoringRecoveryExportAndColdReopen(){
  val root=Files.createTempDirectory("epub-authoring").toFile()
  try{
   val original=fixture();val source=File(root,"source.epub").apply{writeBytes(original)};val index=NativeRecoveryIndex(File(root,"index"));val opened=index.start("book.epub",NativeRecoveryIndex.Kind.EPUB,"content://synthetic/book",original)
   EpubSession.load(opened.restored.bytes.inputStream(),File(root,"working")).use{book->
    val coord=RecoveryCoordinator(opened.session,{it()},{done->done(runCatching{book.export()})},{},10,30,30000,1000)
    try{
     val chapter="OEBPS/one.xhtml";val selected=book.directRuns(chapter).first{it.text.contains("EPUB-EDIT-ME-001")}
     var dirty=0
     fun edit(request:EpubSession.AuthorRequest)=book.authorForUi(request,{true},{dirty++;coord.changed()})
     edit(EpubSession.AuthorRequest("Edit selected text",chapter,"Direct text العربية",run=selected,tag=selected.block,emphasis="both"))
     val direct=book.directRuns(chapter).single{it.text=="Direct text العربية"}
     edit(EpubSession.AuthorRequest("Edit selected text",chapter,"Refined text العربية",run=direct,tag=direct.block,emphasis="remove"))
     val plain=book.directRuns(chapter).first{it.headingEligible}
     edit(EpubSession.AuthorRequest("Edit selected text",chapter,"Chapter heading العربية",run=plain,tag="h2",direction="rtl"))
     edit(EpubSession.AuthorRequest("Add paragraph",chapter,"One line\nSecond line العربية",tag="p",direction="rtl",emphasis="strong"))
     val new=edit(EpubSession.AuthorRequest("New chapter",chapter,"الفصل الجديد","أول سطر\nSecond line",rtl=true)).selected!!
     val move=edit(EpubSession.AuthorRequest("Move earlier",new));assertEquals(listOf(chapter,new,"OEBPS/two.xhtml"),move.chapters)
     edit(EpubSession.AuthorRequest("Rename chapter title",new,"New title العربية"))
     edit(EpubSession.AuthorRequest("Book metadata",new,"creator","Independent author"))
     val insertion=EpubImageSelection(chapter,"","",0,0,fit=true,insertion=true,alt="Imported illustration");val image=png()
     book.replacePngForUi(insertion,image,{true},{dirty++;coord.changed()},{true})
     assertEquals(9,dirty)
     val preview=book.richPreview(chapter);val heading=preview.single{it.text=="Chapter heading العربية"};assertEquals("h2",heading.role);assertEquals("rtl",heading.direction)
     val firstLine=preview.single{it.text=="One line"};val group=preview.filter{it.group==firstLine.group};assertEquals("One line\nSecond line العربية",group.joinToString(""){it.text});assertTrue(group.all{it.strong&&it.direction=="rtl"})
     val verified=await<RecoveryStore.Restored>{coord.flush(it)};assertTrue(verified.differsFromOriginal)
     val output=File(root,"edited.epub");await<Unit>{done->coord.exportVerified({bytes->output.writeBytes(bytes)},{output.inputStream()},done)}
     val saved=parts(output.readBytes());val initial=parts(original)
     assertArrayEquals(initial["OEBPS/two.xhtml"],saved["OEBPS/two.xhtml"]);assertArrayEquals(initial["OEBPS/chart.png"],saved["OEBPS/chart.png"]);assertArrayEquals(initial["OEBPS/style.css"],saved["OEBPS/style.css"]);assertArrayEquals(initial["META-INF/container.xml"],saved["META-INF/container.xml"]);assertArrayEquals(image,saved["OEBPS/image-1.png"])
     val xhtml=String(saved.getValue(chapter),Charsets.UTF_8);assertTrue(xhtml.contains("Chapter heading العربية")&&xhtml.contains("<h2")&&xhtml.contains("dir=\"rtl\"")&&xhtml.contains("<strong")&&xhtml.contains("Imported illustration")&&xhtml.contains("<br"));assertTrue(String(saved.getValue(new),Charsets.UTF_8).contains("New title العربية"))
     assertArrayEquals(original,source.readBytes())
     await<Unit>{coord.park(it)}
     EpubSession.load(output.inputStream(),File(root,"reopen")).use{reopen->assertEquals(move.chapters,reopen.snapshot().chapters);assertTrue(reopen.richPreview(chapter).any{it.resourcePath=="OEBPS/image-1.png"&&it.png().contentEquals(image)})}
     System.getProperty("epub.authoring.output")?.let{File(it).writeBytes(output.readBytes())}
    }catch(t:Throwable){coord.releaseAfterHostDestroyed();throw t}
   }
  }finally{root.deleteRecursively()}
 }
 @Test fun expiredSelectionRefusalsAndOriginalCopyRemainExact(){
  val root=Files.createTempDirectory("epub-authoring-guard").toFile();try{
   val original=fixture();EpubSession.load(original.inputStream(),root).use{book->
    val chapter="OEBPS/one.xhtml";val run=book.directRuns(chapter).first();val request=EpubSession.AuthorRequest("Edit selected text",chapter,"New text",run=run,tag=run.block)
    val before=book.export();var checks=0;var commits=0
    assertThrows(IllegalStateException::class.java){book.authorForUi(request,{++checks==1},{commits++})};assertEquals(0,commits);assertArrayEquals(before,book.export())
    assertThrows(IllegalStateException::class.java){book.authorForUi(request,{true},{error("Commit failed")})};assertArrayEquals(before,book.export())
    book.authorForUi(request,{true},{commits++});assertEquals(1,commits);val edited=book.export()
    assertThrows(IllegalArgumentException::class.java){book.authorForUi(request,{true},{commits++})};assertEquals(1,commits);assertArrayEquals(edited,book.export())
    val insert=EpubImageSelection(chapter,"","",0,0,fit=true,insertion=true,alt="Image")
    assertThrows(IllegalArgumentException::class.java){book.replacePngForUi(insert,byteArrayOf(1,2,3),{true},{commits++},{true})};assertArrayEquals(edited,book.export())
    assertThrows(IllegalStateException::class.java){book.replacePngForUi(insert,png(),{true},{commits++},{false})};assertEquals(1,commits);assertArrayEquals(edited,book.export())
    assertArrayEquals(original,book.originalBytes())
   }
  }finally{root.deleteRecursively()}
 }
}
