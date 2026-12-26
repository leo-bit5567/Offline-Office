package org.example.officeshell

import org.example.officeshell.recovery.NativeRecoveryIndex
import org.example.officeshell.recovery.RecoveryCoordinator
import org.example.officeshell.recovery.RecoveryStore
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.CRC32
import java.util.zip.DeflaterOutputStream
import java.util.zip.ZipInputStream

class EpubImageUiModelTest {
 private fun fixture()=javaClass.getResourceAsStream("/book.epub")!!.use{it.readBytes()}
 private fun parts(bytes:ByteArray):Map<String,ByteArray> = ZipInputStream(bytes.inputStream()).use{z->
  val out=linkedMapOf<String,ByteArray>();while(true){val e=z.nextEntry?:break;out[e.name]=z.readBytes()};out
 }
 private fun png(w:Int=800,h:Int=480,offset:Int=0):ByteArray {
  val out=ByteArrayOutputStream();val data=DataOutputStream(out)
  data.write(byteArrayOf(0x89.toByte(),80,78,71,13,10,26,10))
  fun chunk(tag:String,payload:ByteArray){val t=tag.toByteArray(Charsets.US_ASCII);val crc=CRC32();crc.update(t);crc.update(payload);data.writeInt(payload.size);data.write(t);data.write(payload);data.writeInt(crc.value.toInt())}
  val header=ByteArrayOutputStream();DataOutputStream(header).use{it.writeInt(w);it.writeInt(h);it.write(byteArrayOf(8,2,0,0,0))}
  chunk("IHDR",header.toByteArray())
  val body=ByteArrayOutputStream();DeflaterOutputStream(body).use{def->
   val row=ByteArray(w*3+1)
   for(y in 0 until h){for(x in 0 until w){row[1+3*x]=(if(x<w/2) 220 else 30).plus(offset).toByte();row[2+3*x]=(if(y<h/2) 20 else 180).toByte();row[3+3*x]=80};def.write(row)}
  }
  chunk("IDAT",body.toByteArray());chunk("IEND",byteArrayOf());return out.toByteArray()
 }
 private fun selected(book:EpubSession)=book.imageUiSnapshot("OEBPS/one.xhtml").eligible.single()
 private fun <T> await(action:((Result<T>)->Unit)->Unit):Result<T>{
  val latch=CountDownLatch(1);val answer=AtomicReference<Result<T>>();action{answer.set(it);latch.countDown()}
  assertTrue(latch.await(10,TimeUnit.SECONDS));return checkNotNull(answer.get())
 }
 @Test fun actualChapterPreviewBytesAndOrdinaryEligibilityPreserveText(){
  val root=Files.createTempDirectory("epub-ui-preview").toFile();try{
   val original=fixture();EpubSession.load(original.inputStream(),root).use{book->
    val v=book.imageUiSnapshot("OEBPS/one.xhtml");val image=v.rich!!.single{it.resourcePath=="OEBPS/chart.png"}
    assertArrayEquals(parts(original)["OEBPS/chart.png"],image.png());assertEquals(800,image.width);assertEquals(480,image.height)
    assertEquals(setOf(selected(book)),v.eligible);assertTrue(v.base.blocks.any{it.second=="rtl"&&it.first.contains("اللغة العربية")})
    assertTrue(book.imageUiSnapshot("OEBPS/two.xhtml").eligible.isEmpty())
    val copy=image.png();copy[0]=0;assertArrayEquals(parts(original)["OEBPS/chart.png"],book.imageUiSnapshot("OEBPS/one.xhtml").rich!!.single{it.resourcePath=="OEBPS/chart.png"}.png())
    book.edit("Replace CSS","OEBPS/one.xhtml","OEBPS/style.css","body { background-image: url('chart.png'); }","","",false)
    val shared=book.imageUiSnapshot("OEBPS/one.xhtml");assertTrue(shared.eligible.isEmpty());assertNotNull(shared.rich!!.single{it.resourcePath=="OEBPS/chart.png"}.png())
   }
  }finally{root.deleteRecursively()}
 }
 @Test fun expiredDuringVerifiedModelEditRollsBackAndDoesNotSignalDirty(){
  val root=Files.createTempDirectory("epub-ui-expired").toFile();try{
   val original=fixture();EpubSession.load(original.inputStream(),root).use{book->
    val selection=selected(book);val before=book.export();var checks=0;var changed=0
    assertThrows(IllegalArgumentException::class.java){book.replacePngForUi(selection,png(),{++checks<3},{changed++},commitOwner={true})}
    assertEquals(0,changed);assertArrayEquals(before,book.export());assertEquals(selection,selected(book));assertArrayEquals(original,book.originalBytes())
    assertThrows(IllegalArgumentException::class.java){book.replacePngForUi(selection,png(),{true},{changed++},commitOwner={false})}
    assertEquals(0,changed);assertArrayEquals(before,book.export());assertEquals(selection,selected(book))
   }
  }finally{root.deleteRecursively()}
 }
 @Test fun callbackFailureRollsBackModelAndRetainedExport(){
  val root=Files.createTempDirectory("epub-ui-callback-failure").toFile();try{
   val original=fixture();EpubSession.load(original.inputStream(),root).use{book->
    var notifications=0
    // Both pristine and already edited sessions retain the exact prior copy.
    for(priorEdit in listOf(false,true)){
     if(priorEdit)book.replacePngForUi(selected(book),png(offset=5),{true},{notifications++},commitOwner={true})
     val before=book.export();val selection=selected(book)
     val retained=root.listFiles()!!.single{it.isDirectory&&it.name.startsWith("epub-output-")}.resolve("copy.epub")
     val priorNotifications=notifications;val owner=Any();val recovery=Any();val ticket=EpubImagePickTicket(owner,recovery,"tab",0,selection)
     assertTrue(ticket.start(owner,recovery,"tab",0));val fault=IllegalStateException("synthetic callback failure")
     val refused=assertThrows(IllegalStateException::class.java){book.replacePngForUi(selection,png(offset=10),{ticket.workerActive()},{notifications++;throw fault},commitOwner={ticket.committed()})}
     assertSame(fault,refused);assertEquals(priorNotifications+1,notifications);assertFalse(ticket.workerActive());ticket.cancel()
     assertEquals(selection,selected(book));assertArrayEquals(parts(before)["OEBPS/chart.png"],book.imageUiSnapshot("OEBPS/one.xhtml").rich!!.single{it.resourcePath==selection.path}.png())
     assertTrue(retained.isFile);assertArrayEquals(before,retained.readBytes());assertArrayEquals(before,book.export());assertArrayEquals(original,book.originalBytes())
    }
    val finalPng=png(offset=15);val previous=notifications;book.replacePngForUi(selected(book),finalPng,{true},{notifications++},commitOwner={true})
    assertEquals(previous+1,notifications);assertArrayEquals(finalPng,parts(book.export())["OEBPS/chart.png"]);assertArrayEquals(original,book.originalBytes())
   }
  }finally{root.deleteRecursively()}
 }
 @Test fun closedOrStalePreviewCannotMutateOrSignalDirty(){
  val root=Files.createTempDirectory("epub-ui-closed").toFile();try{
   val original=fixture();val book=EpubSession.load(original.inputStream(),root);val selection=selected(book);var changed=0
   book.replacePngForUi(selection,png(),{true},{changed++},commitOwner={true});assertEquals(1,changed);val latest=book.export()
   assertThrows(IllegalArgumentException::class.java){book.replacePngForUi(selection,png(offset=5),{true},{changed++},commitOwner={true})}
   assertEquals(1,changed);assertArrayEquals(latest,book.export());val current=selected(book);book.close()
   assertThrows(IllegalStateException::class.java){book.replacePngForUi(current,png(offset=10),{true},{changed++},commitOwner={true})}
   assertThrows(IllegalStateException::class.java){book.imageUiSnapshot("OEBPS/one.xhtml")};assertEquals(1,changed)
  }finally{root.deleteRecursively()}
 }
 @Test fun actualUiCommitSignalsExistingRecoveryAndVerifiedNewCopy(){
  val root=Files.createTempDirectory("epub-ui-recovery").toFile();try{
   val original=fixture();val src=File(root,"original.epub").apply{writeBytes(original)};val index=NativeRecoveryIndex(File(root,"index"))
   val opened=index.start("book.epub",NativeRecoveryIndex.Kind.EPUB,"content://fixture/book",original)
   EpubSession.load(opened.restored.bytes.inputStream(),File(root,"working")).use{book->
    val coord=RecoveryCoordinator(opened.session,{it()},{done->done(runCatching{book.export()})},{},10,30,30000,1000)
    try{
     val bytes=png();var changed=0;val owner=Any();val selection=selected(book);val ticket=EpubImagePickTicket(owner,coord,opened.entry.id,0,selection)
     assertTrue(ticket.start(owner,coord,opened.entry.id,0))
     book.replacePngForUi(selection,bytes,{ticket.workerActive()},{changed++;coord.changed()},commitOwner={ticket.committed()})
     assertTrue(ticket.completed(owner,coord,opened.entry.id,0));assertEquals(1,changed)
     val snapshot=await<RecoveryStore.Restored>{coord.flush(it)}.getOrThrow();assertTrue(snapshot.differsFromOriginal);assertArrayEquals(bytes,parts(snapshot.bytes)["OEBPS/chart.png"])
     assertTrue(await<Unit>{d->coord.exportVerified({}, {original.inputStream()},d)}.exceptionOrNull() is IOException)
     val out=File(root,"new-copy.epub")
     await<Unit>{d->coord.exportVerified({b->Files.write(out.toPath(),b,StandardOpenOption.CREATE_NEW)},{out.inputStream()},d)}.getOrThrow()
     assertArrayEquals(snapshot.bytes,out.readBytes());assertArrayEquals(original,src.readBytes())
     await<Unit>{coord.park(it)}.getOrThrow()
     NativeRecoveryIndex(File(root,"index")).restore(opened.entry.id).session.use{cold->assertArrayEquals(snapshot.bytes,cold.restore().bytes)}
     EpubSession.load(out.inputStream(),File(root,"reopen")).use{reopen->assertArrayEquals(bytes,reopen.imageUiSnapshot("OEBPS/one.xhtml").rich!!.single{it.resourcePath=="OEBPS/chart.png"}.png())}
    }catch(t:Throwable){coord.releaseAfterHostDestroyed();throw t}
   }
  }finally{root.deleteRecursively()}
 }
}
