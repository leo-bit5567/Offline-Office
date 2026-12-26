package org.example.officeshell
import org.example.officeshell.recovery.*
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
private fun <T> await(call:((Result<T>)->Unit)->Unit):T {
 val latch=CountDownLatch(1);val result=AtomicReference<Result<T>>()
 call{result.set(it);latch.countDown()};check(latch.await(10,TimeUnit.SECONDS));return checkNotNull(result.get()).getOrThrow()
}
fun main(args:Array<String>){
 val root=File(args[2]);check(root.mkdir());val source=File(args[0]);val original=source.readBytes();val png=File(args[1]).readBytes()
 val index=NativeRecoveryIndex(File(root,"index"));val opened=index.start("book.epub",NativeRecoveryIndex.Kind.EPUB,"content://synthetic/book",original)
 EpubSession.load(opened.restored.bytes.inputStream(),File(root,"working")).use{book->
  val coord=RecoveryCoordinator(opened.session,{it()},{done->done(runCatching{book.export()})},{},10,30,30000,1000)
  try{
   val active=Any();val key=book.imageUiSnapshot("OEBPS/one.xhtml").eligible.single();val ticket=EpubImagePickTicket(active,coord,opened.entry.id,0,key)
   check(ticket.start(active,coord,opened.entry.id,0));check(!ticket.start(active,coord,opened.entry.id,0))
   book.replacePngForUi(key,png,{ticket.workerActive()},{coord.changed()},commitOwner={ticket.committed()})
   check(ticket.completed(active,coord,opened.entry.id,0))
   val actual=await<RecoveryStore.Restored>{coord.flush(it)};check(actual.differsFromOriginal)
   val output=File(root,"image-ui-output.epub")
   await<Unit>{d->coord.exportVerified({b->Files.write(output.toPath(),b,StandardOpenOption.CREATE_NEW)},{output.inputStream()},d)}
   check(output.readBytes().contentEquals(actual.bytes))
   await<Unit>{coord.park(it)}
   NativeRecoveryIndex(File(root,"index")).restore(opened.entry.id).session.use{cold->
    EpubSession.load(cold.restore().bytes.inputStream(),File(root,"reopen")).use{s->check(s.imageUiSnapshot("OEBPS/one.xhtml").rich!!.single{it.resourcePath=="OEBPS/chart.png"}.png().contentEquals(png))}
   }
   check(source.readBytes().contentEquals(original))
   println("Actual UI-model ticket -> verified image mutation -> existing coordinator dirty/flush/new-copy -> cold indexed reopen PASS")
  }catch(t:Throwable){coord.releaseAfterHostDestroyed();throw t}
 }
}
