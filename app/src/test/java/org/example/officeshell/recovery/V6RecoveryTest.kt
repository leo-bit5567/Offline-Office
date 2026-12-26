package org.example.officeshell.recovery
import org.example.officeshell.*
import org.junit.Test
import org.junit.Assert.*
import java.nio.file.Files
import java.io.File

class V6RecoveryTest {
 private fun fixture(name:String)=checkNotNull(javaClass.getResourceAsStream("/"+name)).use{it.readBytes()}
 @Test fun actualOfficeEditReopenAndRejectUnrelatedPackage() {
   val root=Files.createTempDirectory("v6-recover").toFile()
   try {
     val r=V6Recovery(root)
     val original=fixture("adversarial.pptx")
     r.openOffice("p",OfficeKind.PPTX,original).use {
       val edit=fixture("multi-edited.pptx")
       assertEquals(RecoveryStore.Commit.VERIFIED,it.checkpoint(it.markDirty(),edit))
       assertArrayEquals(edit,it.restore().bytes)
     }
     r.openOffice("p",OfficeKind.PPTX,null).use {
       assertArrayEquals(fixture("multi-edited.pptx"),it.restore().bytes)
       val dirty=it.markDirty()
       try {it.checkpoint(dirty,fixture("deck-rich-original.pptx"));fail()} catch (_:Exception){}
       assertFalse(it.mayUnload())
       it.checkpoint(dirty,fixture("table-edited.pptx"))
     }
     r.openOffice("p",OfficeKind.PPTX,null).use {assertArrayEquals(fixture("table-edited.pptx"),it.restore().bytes)}
   } finally {root.deleteRecursively()}
 }
 @Test fun actualEpubEditRecover() {
   val root=Files.createTempDirectory("v6-epub").toFile()
   try {
     val original=fixture("book.epub")
     val r=V6Recovery(root)
     val edit=EpubSession.load(original.inputStream(),File(root,"working")).use { book ->
       book.edit("Book title",null,"Recovery title","","","",false);book.export()
     }
     r.openEpub("e",original).use {assertEquals(RecoveryStore.Commit.VERIFIED,it.checkpoint(it.markDirty(),edit))}
     r.openEpub("e",null).use { restored ->
        EpubSession.load(restored.restore().bytes.inputStream(),File(root,"readback")).use { assertEquals("Recovery title",it.snapshot().title) }
     }
   } finally {root.deleteRecursively()}
 }

 @Test fun actualEpubApplyFlushVerifiedCopyAndReopenThroughCoordinator(){
   val root=Files.createTempDirectory("epub-save-flush").toFile()
   val ui=java.util.concurrent.Executors.newSingleThreadExecutor();val io=java.util.concurrent.Executors.newSingleThreadExecutor()
   var coordinator:RecoveryCoordinator?=null
   var book:EpubSession?=null
   try{
     val original=fixture("book.epub");val source=File(root,"source.epub").apply{writeBytes(original)}
     val index=NativeRecoveryIndex(File(root,"recovery"),20);val opened=index.start("book.epub",NativeRecoveryIndex.Kind.EPUB,"content://fixture/book",original)
     val editor=EpubSession.load(opened.restored.bytes.inputStream(),File(root,"working"));book=editor
     val states=java.util.concurrent.CopyOnWriteArrayList<RecoveryCoordinator.State>();val captures=java.util.concurrent.atomic.AtomicInteger()
     val coord=RecoveryCoordinator(opened.session,{task->ui.execute(task)},{done->io.execute{captures.incrementAndGet();done(runCatching{editor.export()})}},{states.add(it)})
     coordinator=coord;val result=java.util.concurrent.CompletableFuture<Result<RecoveryStore.Restored>>()
     ui.submit{val snap=editor.edit("Replace text","OEBPS/one.xhtml","EPUB-EDIT-ME-001","QA EPUB edit العربية","","",false);assertTrue(snap.blocks.any{it.first.contains("QA EPUB edit العربية")});coord.changed();coord.flush{result.complete(it)}}.get(5,java.util.concurrent.TimeUnit.SECONDS)
     val saved=result.get(20,java.util.concurrent.TimeUnit.SECONDS).getOrThrow().bytes
     assertEquals(1,captures.get());assertTrue(states.contains(RecoveryCoordinator.State.VERIFIED));assertTrue(opened.session.mayUnload())
     val copy=File(root,"copy.epub");opened.session.exportVerified({bytes->Files.write(copy.toPath(),bytes,java.nio.file.StandardOpenOption.CREATE_NEW)},{copy.inputStream()})
     assertArrayEquals(saved,copy.readBytes());assertArrayEquals(original,source.readBytes())
     fun parts(bytes:ByteArray)=java.util.zip.ZipInputStream(bytes.inputStream()).use{zip->val result=linkedMapOf<String,ByteArray>();while(true){val e=zip.nextEntry?:break;result[e.name]=zip.readBytes()};result}
     val old=parts(original);val edited=parts(saved);assertEquals(old.keys,edited.keys)
     old.keys.filter{it!="OEBPS/content.opf"&&it!="OEBPS/one.xhtml"}.forEach{assertArrayEquals(old[it],edited[it])}
     val repeated=java.util.concurrent.CompletableFuture<Result<RecoveryStore.Restored>>();coord.flush{repeated.complete(it)}
     assertArrayEquals(saved,repeated.get(5,java.util.concurrent.TimeUnit.SECONDS).getOrThrow().bytes);assertEquals(1,captures.get())
     val released=java.util.concurrent.CountDownLatch(1);coord.releaseAfterHostDestroyed{released.countDown()};assertTrue(released.await(5,java.util.concurrent.TimeUnit.SECONDS));coordinator=null;editor.close();book=null
     val restored=index.restore(opened.entry.id);assertArrayEquals(saved,restored.restored.bytes)
     EpubSession.load(restored.restored.bytes.inputStream(),File(root,"reopened")).use{check->val snap=check.snapshot("OEBPS/one.xhtml");assertEquals("Fixture Book",snap.title);assertTrue(snap.blocks.any{it.first.contains("QA EPUB edit العربية")});assertTrue(snap.blocks.any{it.first.contains("اللغة العربية — اختبار")&&it.second=="rtl"});assertTrue(check.snapshot("OEBPS/two.xhtml").blocks.any{it.first.contains("PRESERVE-CHAPTER-TWO")})};restored.session.close()
     assertArrayEquals(original,source.readBytes())
   }finally{coordinator?.let{val released=java.util.concurrent.CountDownLatch(1);it.releaseAfterHostDestroyed{released.countDown()};released.await(5,java.util.concurrent.TimeUnit.SECONDS)};book?.close();ui.shutdownNow();io.shutdownNow();root.deleteRecursively()}
 }
}
