package org.example.officeshell.recovery

import org.junit.Test
import org.junit.Assert.*
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class TabSessionManagerTest {
    private class Harness(val root:File) {
        val active=AtomicReference<FakeEditor?>()
        val peak=AtomicInteger(0)
        val count=AtomicInteger(0)
        class FakeEditor(val opened:NativeRecoveryIndex.Opened,val h:Harness):TabSessionManager.HotEditor{
            var failPark=false
            var candidate:ByteArray?=null
            override fun park(done:(Result<Unit>)->Unit){
                done(runCatching {
                    if(failPark) error("Disk full")
                    candidate?.let{opened.session.checkpoint(opened.session.token(),it)}
                    opened.session.close()
                })
            }
            override fun dispose(){h.count.decrementAndGet();h.active.compareAndSet(this,null)}
            override fun releaseAfterHostDestroyed(done:()->Unit){opened.session.releaseAfterHostDestroyed();dispose();done()}
            fun dirty(text:String){opened.session.markDirty();candidate=text.toByteArray()}
        }
        private fun create(opened:NativeRecoveryIndex.Opened,done:(Result<TabSessionManager.HotEditor>)->Unit){
            val e=FakeEditor(opened,this);val n=count.incrementAndGet();peak.updateAndGet{maxOf(it,n)}
            active.set(e);done(Result.success(e))
        }
        fun manager()=TabSessionManager(root,{it()},::create)
        fun acquireForHost(alive:()->Boolean,waitMillis:Long=5000L)=
            TabSessionManager.acquireForHost(root,{it()},::create,{},alive,waitMillis)
        fun await(action:((Result<TabSessionManager.State>)->Unit)->Unit):Result<TabSessionManager.State>{
            val latch=CountDownLatch(1);val result=AtomicReference<Result<TabSessionManager.State>>()
            action{result.set(it);latch.countDown()};assertTrue("operation timed out",latch.await(5,TimeUnit.SECONDS));return result.get()
        }
        fun release(manager:TabSessionManager){ val ended=CountDownLatch(1);manager.releaseAfterHostDestroyed{ended.countDown()};assertTrue(ended.await(5,TimeUnit.SECONDS)) }
        fun open(manager:TabSessionManager,name:String,uri:String,load:()->ByteArray={name.toByteArray()}) =
            await{manager.open(name,NativeRecoveryIndex.Kind.TEXT,uri,load,it)}
    }
    private fun withRoot(block:(Harness)->Unit){val root=Files.createTempDirectory("tabs").toFile();try{block(Harness(root))}finally{root.deleteRecursively()}}
    @Test fun repeatUriOpenDoesNotReloadOrCreateSecondTab()=withRoot{h->
        val m=h.manager()
        try{
            val a=h.open(m,"A","content://fixtures/a").getOrThrow()
            val id=a.hotId
            h.active.get()!!.dirty("latest")
            val b=h.open(m,"A again","content://fixtures/a"){error("must not reload")}.getOrThrow()
            assertEquals(id,b.hotId);assertEquals(1,b.tabs.size);assertEquals(1,h.peak.get())
        }finally{h.release(m)}
    }
    @Test fun failedCheckpointKeepsHotAndRetryLoadsNewAfterPark()=withRoot{h->
        val m=h.manager()
        try{
            val a=h.open(m,"A","content://fixtures/a").getOrThrow()
            val editor=h.active.get()!!;editor.dirty("dirty text");editor.failPark=true
            val loadCount=AtomicInteger(0)
            val bad=h.open(m,"B","content://fixtures/b"){loadCount.incrementAndGet();"B".toByteArray()}
            assertTrue(bad.isFailure);assertSame(editor,h.active.get());assertEquals(0,loadCount.get())
            val s=h.await(m::snapshot).getOrThrow();assertEquals(a.hotId,s.hotId);assertEquals(1,s.tabs.size)
            editor.failPark=false
            val b=h.open(m,"B","content://fixtures/b").getOrThrow()
            assertEquals(2,b.tabs.size);assertEquals(1,h.peak.get())
            h.await{m.activate(a.hotId!!,it)}.getOrThrow()
            assertEquals("dirty text",h.active.get()!!.opened.restored.bytes.toString(Charsets.UTF_8))
        }finally{h.release(m)}
    }
    @Test fun twentyTabCapAndExplicitConfirmedDiscardFreesSpace()=withRoot{h->
        val m=h.manager()
        try{
            repeat(20){h.open(m,"Tab$it","content://fixtures/$it").getOrThrow()}
            val state=h.await(m::snapshot).getOrThrow();assertEquals(20,state.tabs.size);assertEquals(1,h.peak.get())
            assertTrue(h.open(m,"Extra","content://fixtures/extra"){error("cap should precede load")}.isFailure)
            val id=state.tabs.first().entry.id
            h.await{m.close(id,it)}.getOrThrow()
            assertTrue(h.open(m,"Extra","content://fixtures/extra").isFailure) // Closed recovery still occupies bounded private storage.
            h.await{m.discardConfirmed(id,it)}.getOrThrow()
            val result=h.open(m,"Extra","content://fixtures/extra").getOrThrow()
            assertEquals(20,result.tabs.size);assertEquals(1,h.peak.get())
        }finally{h.release(m)}
    }
    @Test fun restartRestoresOnlyLastActiveAndKeepsColdEditedOtherTab()=withRoot{h->
        val m=h.manager()
        val a=h.open(m,"A","content://fixtures/a").getOrThrow()
        h.active.get()!!.dirty("A checkpoint")
        val b=h.open(m,"B","content://fixtures/b").getOrThrow()
        h.active.get()!!.opened.session.checkpoint(h.active.get()!!.opened.session.markDirty(),"B checkpoint".toByteArray())
        h.release(m)
        val restarted=h.manager()
        try{
            val cold=h.await(restarted::snapshot).getOrThrow();assertNull(cold.hotId);assertEquals(2,cold.tabs.size)
            val hot=h.await(restarted::restoreLast).getOrThrow();assertEquals(b.hotId,hot.hotId);assertEquals(1,hot.tabs.count{it.hot})
            assertEquals("B checkpoint",h.active.get()!!.opened.restored.bytes.toString(Charsets.UTF_8))
            h.await{restarted.activate(a.hotId!!,it)}.getOrThrow()
            assertEquals("A checkpoint",h.active.get()!!.opened.restored.bytes.toString(Charsets.UTF_8));assertEquals(1,h.peak.get())
        }finally{h.release(restarted)}
    }
    @Test fun simultaneousExportAndSwitchWaitForVerifiedBytesAndRejectDiscardDuringTransition()=withRoot{h->
        val m=h.manager()
        try{
            val a=h.open(m,"A","content://fixtures/a").getOrThrow()
            val session=h.active.get()!!.opened.session
            session.checkpoint(session.markDirty(),"saved".toByteArray())
            val writing=CountDownLatch(1);val allow=CountDownLatch(1);val error=AtomicReference<Throwable?>()
            val writer=Thread{
                try { var copied=byteArrayOf();session.exportVerified({copied=it;writing.countDown();allow.await()},{copied.inputStream()}) }
                catch(e:Throwable){error.set(e)}
            }
            writer.start();assertTrue(writing.await(2,TimeUnit.SECONDS))
            val switched=CountDownLatch(1);val result=AtomicReference<Result<TabSessionManager.State>>()
            m.open("B",NativeRecoveryIndex.Kind.TEXT,"content://fixtures/b",{"B".toByteArray()}){result.set(it);switched.countDown()}
            assertFalse(switched.await(100,TimeUnit.MILLISECONDS))
            allow.countDown();writer.join();assertNull(error.get());assertTrue(switched.await(5,TimeUnit.SECONDS));assertTrue(result.get().isSuccess)
            val restored=h.await{m.activate(a.hotId!!,it)}.getOrThrow()
            assertEquals(a.hotId,restored.hotId);assertEquals("saved",h.active.get()!!.opened.restored.bytes.toString(Charsets.UTF_8))
            h.await{m.discardConfirmed(a.hotId!!,it)}.getOrThrow();assertTrue(h.await(m::snapshot).getOrThrow().tabs.none{it.entry.id==a.hotId})
        }finally{h.release(m)}
    }
    @Test fun blankDocumentsUseDistinctIdentity()=withRoot{h->
        val m=h.manager()
        try{
            val a=h.open(m,"Untitled",""){byteArrayOf()}.getOrThrow()
            val b=h.open(m,"Untitled",""){byteArrayOf()}.getOrThrow()
            assertNotEquals(a.hotId,b.hotId);assertEquals(2,b.tabs.size)
        }finally{h.release(m)}
    }

    @Test fun delayedParkRejectsOtherTransitionAndDiscardUntilComplete()=withRoot{h->
        val parked=java.util.concurrent.LinkedBlockingQueue<()->Unit>()
        val m=TabSessionManager(h.root,{it()},{opened,done->
            done(Result.success(object:TabSessionManager.HotEditor {
                override fun park(done:(Result<Unit>)->Unit){parked.add{done(runCatching{opened.session.close()})}}
                override fun dispose(){}
                override fun releaseAfterHostDestroyed(done:()->Unit){opened.session.releaseAfterHostDestroyed();done()}
            }))
        })
        try{
            val a=h.open(m,"A","content://fixtures/a").getOrThrow()
            val switched=CountDownLatch(1)
            m.open("B",NativeRecoveryIndex.Kind.TEXT,"content://fixtures/b",{"B".toByteArray()}){assertTrue(it.isSuccess);switched.countDown()}
            val complete=parked.poll(2,TimeUnit.SECONDS)!!
            val rejected=h.await{m.discardConfirmed(a.hotId!!,it)}
            assertTrue(rejected.isFailure)
            assertEquals(a.hotId,h.await(m::snapshot).getOrThrow().hotId)
            complete()
            assertTrue(switched.await(5,TimeUnit.SECONDS))
        }finally{h.release(m)}
    }

    @Test fun parkHotPreservesColdRowAndLastActive()=withRoot{h->
        val m=h.manager()
        try{
            val a=h.open(m,"A","content://fixtures/a").getOrThrow()
            h.active.get()!!.dirty("latest")
            val parked=h.await(m::parkHot).getOrThrow()
            assertNull(parked.hotId);assertEquals(a.hotId,parked.lastActiveId)
            assertEquals(1,parked.tabs.size);assertFalse(parked.tabs.single().hot)
            assertNull(h.active.get());assertEquals(0,h.count.get())
            h.await(m::restoreLast).getOrThrow()
            assertEquals("latest",h.active.get()!!.opened.restored.bytes.toString(Charsets.UTF_8))
        }finally{h.release(m)}
    }
    @Test fun destroyDuringFactoryWaitsForLateSuccessAndSingleRelease()=withRoot{h->
        val pending=java.util.concurrent.LinkedBlockingQueue<Pair<NativeRecoveryIndex.Opened,(Result<TabSessionManager.HotEditor>)->Unit>>()
        val m=TabSessionManager(h.root,{it()},{opened,done->pending.add(opened to done)})
        val userCallback=AtomicInteger(0)
        m.open("A",NativeRecoveryIndex.Kind.TEXT,"content://fixtures/a",{"A".toByteArray()}){userCallback.incrementAndGet()}
        val (opened,complete)=pending.poll(2,TimeUnit.SECONDS)!!
        val released=CountDownLatch(1)
        m.releaseAfterHostDestroyed{released.countDown()}
        assertFalse(released.await(100,TimeUnit.MILLISECONDS))
        try{h.manager();fail("Manager ownership released during factory")}catch(_:Exception){}
        val teardown=AtomicInteger(0)
        val editor=object:TabSessionManager.HotEditor{
            override fun park(done:(Result<Unit>)->Unit)=error("No park expected")
            override fun dispose()=error("Unexpected normal dispose")
            override fun releaseAfterHostDestroyed(done:()->Unit){teardown.incrementAndGet();opened.session.releaseAfterHostDestroyed();done()}
        }
        complete(Result.success(editor));complete(Result.success(editor))
        assertTrue(released.await(2,TimeUnit.SECONDS))
        assertEquals(1,teardown.get());assertEquals(0,userCallback.get())
        val restarted=h.manager()
        try{
            val state=h.await(restarted::snapshot).getOrThrow()
            assertEquals(1,state.tabs.size);assertNull(state.hotId)
            h.await{restarted.activate(opened.entry.id,it)}.getOrThrow()
            assertEquals("A",h.active.get()!!.opened.restored.bytes.toString(Charsets.UTF_8))
        }finally{h.release(restarted)}
    }
    @Test fun lateFactoryFailureReleasesPendingSession()=withRoot{h->
        val pending=java.util.concurrent.LinkedBlockingQueue<Pair<NativeRecoveryIndex.Opened,(Result<TabSessionManager.HotEditor>)->Unit>>()
        val m=TabSessionManager(h.root,{it()},{opened,done->pending.add(opened to done)})
        m.open("A",NativeRecoveryIndex.Kind.TEXT,"content://fixtures/a",{"A".toByteArray()}){fail("Late callback delivered")}
        val (opened,complete)=pending.poll(2,TimeUnit.SECONDS)!!
        val released=CountDownLatch(1);m.releaseAfterHostDestroyed{released.countDown()}
        complete(Result.failure(IllegalStateException("Activity canceled")))
        assertTrue(released.await(2,TimeUnit.SECONDS))
        NativeRecoveryIndex(h.root,20).restore(opened.entry.id).session.close()
    }
    @Test fun destroyDuringParkIgnoresLateCallbackAndReleasesOnce()=withRoot{h->
        val pending=java.util.concurrent.LinkedBlockingQueue<(Result<Unit>)->Unit>()
        val count=AtomicInteger(0)
        val m=TabSessionManager(h.root,{it()},{opened,done->done(Result.success(object:TabSessionManager.HotEditor{
            override fun park(done:(Result<Unit>)->Unit){pending.add(done)}
            override fun dispose(){fail("Normal dispose after destruction")}
            override fun releaseAfterHostDestroyed(done:()->Unit){count.incrementAndGet();opened.session.releaseAfterHostDestroyed();done()}
        }))})
        h.open(m,"A","content://fixtures/a").getOrThrow()
        m.parkHot{fail("Late park callback delivered")}
        val park=pending.poll(2,TimeUnit.SECONDS)!!
        val released=CountDownLatch(1);m.releaseAfterHostDestroyed{released.countDown()}
        assertTrue(released.await(2,TimeUnit.SECONDS))
        park(Result.success(Unit))
        assertEquals(1,count.get())
        val restarted=h.manager();try{h.await(restarted::restoreLast).getOrThrow()}finally{h.release(restarted)}
    }

    @Test fun startupWaitsForOwnerWithoutForcingDirtySessionOrLosingVerifiedBytes()=withRoot{h->
        val old=h.manager();var released=false
        val pending=java.util.concurrent.CompletableFuture<TabSessionManager?>()
        val waiting=CountDownLatch(1);val checks=AtomicInteger(0)
        var next:TabSessionManager?=null
        try{
            val first=h.open(old,"A","content://fixtures/a").getOrThrow()
            val editor=h.active.get()!!
            editor.opened.session.checkpoint(editor.opened.session.markDirty(),"last verified".toByteArray())
            editor.dirty("latest pending")
            // A still-live manager remains exclusive at the bounded timeout.
            assertThrows(TabSessionManager.OwnerUnavailableException::class.java){h.acquireForHost({true},100)}
            assertSame(editor,h.active.get());assertFalse(editor.opened.session.mayUnload())
            assertEquals("last verified",editor.opened.session.restore().bytes.toString(Charsets.UTF_8))
            editor.opened.session.checkpoint(editor.opened.session.token(),"latest pending".toByteArray())
            val starter=Thread{try{pending.complete(h.acquireForHost({if(checks.incrementAndGet()>1)waiting.countDown();true}))}catch(t:Throwable){pending.completeExceptionally(t)}}
            starter.isDaemon=true;starter.start()
            assertTrue(waiting.await(2,TimeUnit.SECONDS));assertFalse(pending.isDone)
            h.release(old);released=true
            next=pending.get(5,TimeUnit.SECONDS)!!
            starter.join(2000);assertFalse(starter.isAlive)
            val cold=h.await(next::snapshot).getOrThrow();assertEquals(first.hotId,cold.lastActiveId);assertNull(cold.hotId)
            h.await(next::restoreLast).getOrThrow()
            assertEquals("latest pending",h.active.get()!!.opened.restored.bytes.toString(Charsets.UTF_8))
            assertEquals(1,h.peak.get())
        }finally{if(!released)h.release(old);next?.let{h.release(it)}}
    }

    @Test fun startupCancellationAndCorruptLayoutAreNotAnOwnershipBypass()=withRoot{h->
        val old=h.manager();val polls=AtomicInteger(0)
        try{
            assertNull(h.acquireForHost({polls.incrementAndGet()<3},1000))
            assertTrue(polls.get()>=3)
            val started=CountDownLatch(1);val interrupted=AtomicReference<Throwable?>()
            val waiter=Thread{try{h.acquireForHost({started.countDown();true})?.let{h.release(it)};interrupted.set(AssertionError("Interrupted startup returned"))}catch(t:Throwable){interrupted.set(t)}}
            waiter.isDaemon=true;waiter.start();assertTrue(started.await(2,TimeUnit.SECONDS));waiter.interrupt();waiter.join(2000)
            assertFalse(waiter.isAlive);assertTrue(interrupted.get() is InterruptedException)
            val first=h.open(old,"A","content://fixtures/a").getOrThrow()
            assertNotNull(first.hotId)
            assertEquals(1,h.await(old::snapshot).getOrThrow().tabs.size)
            assertNull(h.acquireForHost({false}))
        }finally{h.release(old)}
        // A different recovery index lock is not manager-owner contention.
        // The partially constructed manager must close its own owner handle.
        java.io.RandomAccessFile(File(h.root,"index/index.lock"),"rw").use{file->
            file.channel.tryLock()!!.use{
                val checks=AtomicInteger(0)
                assertThrows(java.nio.channels.OverlappingFileLockException::class.java){h.acquireForHost({checks.incrementAndGet();true},100)}
                assertEquals(1,checks.get())
            }
        }
        val retry=h.acquireForHost({true})!!
        try{assertEquals(1,h.await(retry::snapshot).getOrThrow().tabs.size)}finally{h.release(retry)}
        val layout=File(h.root,"tabs.bin");val corrupt=layout.readBytes().also{it[it.lastIndex]=(it.last().toInt() xor 1).toByte()};layout.writeBytes(corrupt)
        val attempts=AtomicInteger(0)
        val error=assertThrows(IllegalArgumentException::class.java){h.acquireForHost({attempts.incrementAndGet();true},100)}
        assertEquals("Tab metadata checksum mismatch",error.message)
        assertEquals(1,attempts.get());assertArrayEquals(corrupt,layout.readBytes())
        assertEquals(1,NativeRecoveryIndex(h.root).list().size)
    }
}
