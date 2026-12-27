package org.example.officeshell

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.Base64

class OfficeOpenRepairTest {
    private val token="11111111-1111-1111-1111-111111111111"
    @Test fun fallbackIsTransportOnlyAndNoArbitraryReasonLeaks(){
        assertEquals(OfficeOpenFailure.OPEN_FAILED,OfficeOpenFailure.parse("user-private-name"))
        assertEquals(OfficeOpenFailure.OPEN_FETCH,OfficeOpenFailure.parse("OPEN_FETCH"))
        val permitted=OfficeOpenFailure.entries.filter{it.fallback}.map{it.name}.toSet()
        assertEquals(setOf("OPEN_FETCH","OPEN_STREAM","OPEN_LENGTH"),permitted)
        assertFalse(OfficeOpenFailure.OPEN_ZIP.fallback)
        assertFalse(OfficeOpenFailure.OPEN_UNSAFE.fallback)
    }

    @Test fun privateFilePumpAcknowledgesEachExactChunkAndNoPathCrossesJs()=runBlocking {
        val data=ByteArray(OfficeTransfer.CHUNK_BYTES*2+17){(it%251).toByte()}
        val file=Files.createTempFile("private-owner-document-",".docx").toFile()
        try{
            file.writeBytes(data)
            var started=false
            var ended=false
            var next=0
            val bytes=ByteArrayOutputStream()
            OfficeOpenPump.send(file,DocxPolicy.LEGACY_MAX_BYTES,token){expression->
                assertFalse(expression.contains(file.absolutePath))
                if(!started){assertEquals("window.OfficeDoc.openStart('$token',${data.size},${DocxPolicy.LEGACY_MAX_BYTES})",expression);started=true}
                else if(expression.startsWith("window.OfficeDoc.openChunk(")){
                    val prefix="window.OfficeDoc.openChunk('$token',${next++},'"
                    assertTrue(expression.startsWith(prefix)&&expression.endsWith("')"))
                    val encoded=expression.removePrefix(prefix).removeSuffix("')")
                    assertTrue(encoded.length<=OfficeTransfer.MAX_CHUNK_BASE64)
                    bytes.write(Base64.getDecoder().decode(encoded))
                }else{
                    assertEquals("window.OfficeDoc.openEnd('$token',$next)",expression);ended=true
                }
                true
            }
            assertTrue(started&&ended);assertEquals(3,next);assertArrayEquals(data,bytes.toByteArray())
        }finally{file.delete();data.fill(0)}
    }
    @Test fun failedAckDoesNotContinueOrEnd()=runBlocking {
        val file=Files.createTempFile("private-test-",".xlsx").toFile()
        try{
            file.writeBytes(ByteArray(OfficeTransfer.CHUNK_BYTES+1))
            var calls=0
            val result=runCatching{
                OfficeOpenPump.send(file,DocxPolicy.LEGACY_MAX_BYTES,token){calls++;calls<2}
            }
            assertTrue(result.isFailure);assertEquals(2,calls)
        }finally{file.delete()}
    }
}
