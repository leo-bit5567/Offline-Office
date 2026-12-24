package org.example.officeshell.recovery
import org.junit.Test
import org.junit.Assert.*
import java.io.*
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class RecoveryStoreTest {
    private fun <T> withStore(block: (File, RecoveryStore)->T): T {
        val root = Files.createTempDirectory("recover-test").toFile()
        try { return block(root, RecoveryStore(root, 32)) } finally { root.deleteRecursively() }
    }
    private val validator: (ByteArray)->Unit = { require(it.isNotEmpty() && it[0] != 0.toByte()) }
    private fun b(s:String) = s.toByteArray()
    @Test fun noOpPreservesOriginal() = withStore { root,store ->
        store.open("d", b("origin"),validator).use { s ->
            assertEquals(RecoveryStore.Commit.UNCHANGED,s.checkpoint(s.markDirty(),b("origin")))
            assertTrue(s.mayUnload()); assertFalse(s.restore().differsFromOriginal)
            var copied = byteArrayOf()
            s.exportVerified({copied=it},{copied.inputStream()})
            assertArrayEquals(b("origin"), copied)
            assertFalse(File(root,"d").listFiles()!!.any{it.name.startsWith("g-")})
        }
    }
    @Test fun staleRepeatedDirty() = withStore { _,store ->
        store.open("d",b("original"),validator).use { s ->
            val t1=s.markDirty(); val t2=s.markDirty()
            assertEquals(RecoveryStore.Commit.STALE,s.checkpoint(t1,b("old")))
            assertFalse(s.mayUnload())
            assertEquals(RecoveryStore.Commit.VERIFIED,s.checkpoint(t2,b("latest")))
            assertTrue(s.mayUnload())
        }
        store.open("d",null,validator).use { assertArrayEquals(b("latest"),it.restore().bytes) }
    }
    @Test fun corruptionFallbackAndOriginal() = withStore { root,store ->
        val s=store.open("d",b("base"),validator)
        s.checkpoint(s.markDirty(),b("one")); s.checkpoint(s.markDirty(),b("two")); s.close()
        val files=File(root,"d").listFiles()!!.filter{it.name.startsWith("g-")}.sortedByDescending{it.name.substringAfter("g-").substringBefore(".").toLong()}
        files[0].writeBytes(b("truncated"))
        store.open("d",null,validator).use {
            assertArrayEquals(b("one"),it.restore().bytes); assertEquals(1,it.restore().rejectedGenerations)
        }
        files[1].writeBytes(b("also bad"))
        store.open("d",null,validator).use {
            assertArrayEquals(b("base"),it.restore().bytes); assertEquals(2,it.restore().rejectedGenerations)
        }
    }
    @Test fun failedCommitAndCloseRefused() = withStore { _,store ->
        val s=store.open("d",b("base"),validator)
        val t=s.markDirty()
        try { s.checkpoint(t,byteArrayOf(0)); fail() } catch (_:IllegalArgumentException) {}
        assertFalse(s.mayUnload())
        try { s.close(); fail() } catch (_:IllegalStateException) {}
        assertArrayEquals(b("base"),s.restore().bytes)
        try { s.checkpoint(t,ByteArray(33){1}); fail() } catch (_:IllegalArgumentException) {}
        s.checkpoint(t,b("retry")); s.close()
        store.open("d",null,validator).use { assertArrayEquals(b("retry"),it.restore().bytes) }
    }
    @Test fun exportFailureRetryAndOriginalMismatch() = withStore { _,store ->
        val external=b("original")
        store.open("d",external,validator).use { s ->
            s.checkpoint(s.markDirty(),b("updated"))
            try { s.exportVerified({}, {b("short").inputStream()}); fail() } catch (_:IOException) {}
            assertArrayEquals(b("updated"),s.restore().bytes)
            var dst=byteArrayOf(); s.exportVerified({dst=it},{dst.inputStream()})
            assertArrayEquals(b("updated"),dst)
        }
        assertArrayEquals(b("original"),external)
        try { store.open("d",b("different"),validator); fail() } catch (_:IOException) {}
    }
    @Test fun writerExclusiveAndConcurrentExports() = withStore { _,store ->
        val s=store.open("d",b("original"),validator)
        try { store.open("d",null,validator); fail() } catch (_:Exception) {}
        s.checkpoint(s.markDirty(),b("updated"))
        val started=CountDownLatch(1); val release=CountDownLatch(1); val inside=AtomicInteger(0); val max=AtomicInteger(0)
        val failure=AtomicReference<Throwable?>()
        fun worker(first:Boolean)=Thread {
            try {
                var out=byteArrayOf()
                s.exportVerified({
                    val n=inside.incrementAndGet(); max.updateAndGet{m->maxOf(m,n)}
                    out=it; if(first){started.countDown(); release.await()}; inside.decrementAndGet()
                },{out.inputStream()})
            } catch (e:Throwable){failure.set(e)}
        }
        val a=worker(true); a.start(); started.await()
        val b=worker(false); b.start(); release.countDown(); a.join(); b.join()
        assertNull(failure.get()); assertEquals(1,max.get()); s.close()
    }
    @Test fun tokenCannotCrossSessions() = withStore { _,store ->
        val first=store.open("d",b("original"),validator)
        val token=first.token(); first.close()
        store.open("d",null,validator).use {
            assertEquals(RecoveryStore.Commit.STALE,it.checkpoint(token,b("wrong")))
        }
    }
    @Test fun collisionOrInterruptedTempKeepsLastGood() = withStore { root,store ->
        val s=store.open("d",b("original"),validator)
        s.checkpoint(s.markDirty(),b("good")); s.close()
        File(File(root,"d"),"tmp-interrupted.part").writeBytes(b("partial"))
        store.open("d",null,validator).use {
            assertArrayEquals(b("good"),it.restore().bytes)
            assertFalse(File(File(root,"d"),"tmp-interrupted.part").exists())
        }
    }
}
