package org.example.officeshell.recovery
import org.junit.Test
import org.junit.Assert.*
import java.nio.file.Files
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicReference

class RecoveryCoordinatorTest {
  @Test fun staleAsyncCaptureDoesNotParkOrOverwrite() {
    val root=Files.createTempDirectory("coord").toFile()
    val session=RecoveryStore(root,64).open("book","base".toByteArray()){}
    val pending=LinkedBlockingQueue<(Result<ByteArray>)->Unit>()
    val states=LinkedBlockingQueue<RecoveryCoordinator.State>()
    val c=RecoveryCoordinator(session,{it()},{pending.add(it)},{states.add(it)},10,30,1000,100)
    try{
      c.changed()
      val first=pending.poll(2,TimeUnit.SECONDS)!!
      c.changed()
      first(Result.success("old".toByteArray()))
      val second=pending.poll(2,TimeUnit.SECONDS)!!
      assertArrayEquals("base".toByteArray(),session.restore().bytes)
      second(Result.success("latest".toByteArray()))
      val parked=AtomicReference<Result<Unit>>()
      val latch=CountDownLatch(1)
      c.park {parked.set(it);latch.countDown()}
      assertTrue(latch.await(2,TimeUnit.SECONDS));assertTrue(parked.get().isSuccess)
      RecoveryStore(root,64).open("book",null){}.use{assertArrayEquals("latest".toByteArray(),it.restore().bytes)}
    }finally{root.deleteRecursively()}
  }
  @Test fun failureKeepsDirtyAndRetrySucceeds() {
    val root=Files.createTempDirectory("coord").toFile()
    val s=RecoveryStore(root,64).open("book","base".toByteArray()){}
    val pending=LinkedBlockingQueue<(Result<ByteArray>)->Unit>()
    val c=RecoveryCoordinator(s,{it()},{pending.add(it)},{},10,30,1000,5000)
    try{
      c.changed();val cap=pending.poll(2,TimeUnit.SECONDS)!!
      val failed=CountDownLatch(1)
      c.flush {assertTrue(it.isFailure);failed.countDown()}
      cap(Result.failure(IllegalStateException("engine stopped")))
      assertTrue(failed.await(2,TimeUnit.SECONDS));assertFalse(s.mayUnload())
      val parked=CountDownLatch(1)
      c.park {assertTrue(it.isSuccess);parked.countDown()}
      pending.poll(2,TimeUnit.SECONDS)!!(Result.success("retry".toByteArray()))
      assertTrue(parked.await(2,TimeUnit.SECONDS))
    }finally{root.deleteRecursively()}
  }

 @Test fun destructionReleasesDirtyLockAndKeepsLastVerified() {
    val root=Files.createTempDirectory("coord-death").toFile()
    val s=RecoveryStore(root,64).open("book","base".toByteArray()){}
    s.checkpoint(s.markDirty(),"safe".toByteArray())
    val pending=LinkedBlockingQueue<(Result<ByteArray>)->Unit>()
    val c=RecoveryCoordinator(s,{it()},{pending.add(it)},{},10,30,1000,100)
    try{
       c.changed();val capture=pending.poll(2,TimeUnit.SECONDS)!!
       val latch=CountDownLatch(1)
       val lost=AtomicReference<Boolean>()
       c.releaseAfterHostDestroyed { lost.set(it); latch.countDown() }
       assertTrue(latch.await(2,TimeUnit.SECONDS));assertEquals(true,lost.get())
       capture(Result.success("late".toByteArray()))
       RecoveryStore(root,64).open("book",null){}.use { assertArrayEquals("safe".toByteArray(),it.restore().bytes) }
    }finally{root.deleteRecursively()}
 }
}
