package org.example.officeshell
import org.example.officeshell.recovery.RecoveryStore
import org.junit.Test
import org.junit.Assert.*
import java.io.*
import java.nio.file.Files

class SafRecoveryIntegrationTest {
    @Test fun failedOutputLeavesVerifiedPrivateRecoveryForRetryAfterReopen(){
        val root=Files.createTempDirectory("saf-recovery").toFile()
        val orig="original".toByteArray();val edited="edited العربية".toByteArray()
        try{
            val store=RecoveryStore(root)
            fun copy(stage:ByteArray,broken:Boolean):Pair<SafCopyGate.Result,ByteArray>{
                val output=ByteArrayOutputStream()
                val access=object:SafCopyGate.Access{
                    override fun canRead()=true
                    override fun canWrite()=true
                    override fun openWrite():OutputStream=output
                    override fun openRead():InputStream=(if(broken)byteArrayOf(1,2,3,4) else output.toByteArray()).inputStream()
                }
                return SafCopyGate.copy("content://fixture/source","content://fixture/new",false,stage,access) to output.toByteArray()
            }
            store.open("test",orig){}.use { s->
                s.checkpoint(s.markDirty(),edited)
                val failed=copy(s.restore().bytes,true)
                assertEquals(SafCopyGate.Status.NOT_VERIFIED,failed.first.status)
                assertArrayEquals(edited,s.restore().bytes)
                assertTrue(s.mayUnload())
            }
            store.open("test",null){}.use { s->
                val retry=copy(s.restore().bytes,false)
                assertEquals(SafCopyGate.Status.VERIFIED,retry.first.status)
                assertArrayEquals(edited,retry.second)
            }
            assertArrayEquals("original".toByteArray(),orig)
        }finally{root.deleteRecursively()}
    }
}
