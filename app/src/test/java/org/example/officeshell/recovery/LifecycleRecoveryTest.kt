package org.example.officeshell.recovery

import org.example.officeshell.OfficeKind
import org.junit.Test
import org.junit.Assert.*
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking

class LifecycleRecoveryTest {
    private fun fixture(name:String)=checkNotNull(javaClass.getResourceAsStream("/$name")).use{it.readBytes()}

    @Test fun backgroundStartsDocxCaptureImmediatelyAndRejectsLateRevision() {
        val root=Files.createTempDirectory("lifecycle-docx").toFile()
        val original=fixture("complex.docx")
        val edited=fixture("complex-edited.docx")
        val store=V6Recovery(root)
        val session=store.openOffice("doc",OfficeKind.DOCX,original)
        val captures=LinkedBlockingQueue<(Result<ByteArray>)->Unit>()
        val c=RecoveryCoordinator(session,{it()},{captures.add(it)},{},60_000,60_000,5000,5000)
        try {
            c.changed();c.checkpointOnBackground()
            val pending=checkNotNull(captures.poll(3,TimeUnit.SECONDS))
            c.changed() // Second mutation while the first web snapshot is in flight.
            pending(Result.success(original))
            val latest=checkNotNull(captures.poll(3,TimeUnit.SECONDS)) // No 60-second debounce.
            assertArrayEquals(original,session.restore().bytes)
            latest(Result.success(edited))
            val saved=CountDownLatch(1)
            c.flush { assertTrue(it.isSuccess);assertArrayEquals(edited,it.getOrThrow().bytes);saved.countDown() }
            assertTrue(saved.await(5,TimeUnit.SECONDS))
            val released=CountDownLatch(1)
            c.releaseAfterHostDestroyed { assertFalse(it);released.countDown() }
            assertTrue(released.await(5,TimeUnit.SECONDS))
            store.openOffice("doc",OfficeKind.DOCX,null).use { assertArrayEquals(edited,it.restore().bytes) }
        } finally { c.releaseAfterHostDestroyed();root.deleteRecursively() }
    }

    @Test fun failedBackgroundSnapshotDoesNotBecomeVerifiedAndReopenKeepsLastCommit() {
        val root=Files.createTempDirectory("lifecycle-failed").toFile()
        val original=fixture("complex.docx")
        val edited=fixture("complex-edited.docx")
        val store=V6Recovery(root)
        val session=store.openOffice("doc",OfficeKind.DOCX,original)
        session.checkpoint(session.markDirty(),edited)
        val captures=LinkedBlockingQueue<(Result<ByteArray>)->Unit>()
        val failed=CountDownLatch(1)
        val c=RecoveryCoordinator(session,{it()},{captures.add(it)},{if(it==RecoveryCoordinator.State.FAILED)failed.countDown()},60_000,60_000,5000,60_000)
        try {
            c.changed();c.checkpointOnBackground()
            checkNotNull(captures.poll(3,TimeUnit.SECONDS))(Result.failure(IOException("snapshot unavailable")))
            assertTrue(failed.await(5,TimeUnit.SECONDS));assertFalse(session.mayUnload())
            val released=CountDownLatch(1)
            c.releaseAfterHostDestroyed { assertTrue(it);released.countDown() }
            assertTrue(released.await(5,TimeUnit.SECONDS))
            store.openOffice("doc",OfficeKind.DOCX,null).use { assertArrayEquals(edited,it.restore().bytes) }
        } finally { c.releaseAfterHostDestroyed();root.deleteRecursively() }
    }

    @Test fun newManagerWaitsForPreviousOwnerInsteadOfLosingPrivateState()=runBlocking {
        val root=Files.createTempDirectory("lifecycle-owner").toFile()
        fun manager()=TabSessionManager(root,{it()},{_,_->error("unused")})
        val prior=manager()
        var attempts=0
        val released=CountDownLatch(1)
        try {
            val next=retryPreviousHostRelease(attempts=3,pauseMs=0) {
                ++attempts
                if(attempts==2){prior.releaseAfterHostDestroyed { released.countDown() };assertTrue(released.await(5,TimeUnit.SECONDS))}
                manager()
            }
            assertEquals(2,attempts)
            val nextReleased=CountDownLatch(1);next.releaseAfterHostDestroyed { nextReleased.countDown() }
            assertTrue(nextReleased.await(5,TimeUnit.SECONDS))
        } finally {prior.releaseAfterHostDestroyed();root.deleteRecursively()}
    }

    @Test fun unrelatedIoNeverRetriesAndContentionIsBounded()=runBlocking {
        var attempts=0
        try { retryPreviousHostRelease(attempts=3,pauseMs=0){++attempts;throw IOException("corrupt layout")};fail() }
        catch(e:IOException){assertEquals("corrupt layout",e.message)}
        assertEquals(1,attempts)
        attempts=0
        try {retryPreviousHostRelease(attempts=3,pauseMs=0){++attempts;throw PreviousHostStillReleasing()};fail()}
        catch(_:PreviousHostStillReleasing){}
        assertEquals(3,attempts)
    }

    @Test fun restoredEntryIsIdentifiedEvenIfStillGenerationZero() {
        val root=Files.createTempDirectory("lifecycle-reopened").toFile()
        try {
            val index=NativeRecoveryIndex(root)
            val first=index.start("untitled.txt",NativeRecoveryIndex.Kind.TEXT,"",byteArrayOf())
            assertFalse(first.reopened);first.session.close()
            val reopened=index.restore(first.entry.id)
            assertTrue(reopened.reopened);assertEquals(0L,reopened.restored.generation);reopened.session.close()
        }finally{root.deleteRecursively()}
    }
}
