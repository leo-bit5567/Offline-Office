package org.example.officeshell

import org.junit.Test
import org.junit.Assert.*
import java.util.Base64
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.io.File

class OfficeTransferTest {
    private fun msg(bytes:ByteArray)=Base64.getEncoder().encodeToString(bytes)
    @Test fun exactEightMiBTransferAndOwnership() {
        val size=8*1024*1024;val data=ByteArray(size){(it xor (it ushr 9)).toByte()}
        val r=OfficeTransfer(size);r.begin("one",size);var index=0
        for(off in 0 until size step OfficeTransfer.CHUNK_BYTES){
            val encoded=msg(data.copyOfRange(off,minOf(off+OfficeTransfer.CHUNK_BYTES,size)))
            assertTrue(encoded.length<=OfficeTransfer.MAX_CHUNK_BASE64);r.append("one",index++,encoded)
        }
        val received=r.finish("one",index);assertArrayEquals(data,received);r.abort();assertArrayEquals(data,received)
        r.begin("next",1);r.append("next",0,"AQ==");assertArrayEquals(byteArrayOf(1),r.finish("next",1))
    }
    @Test fun invalidTransfersCannotFinishOrStealCurrentOwner() {
        val r=OfficeTransfer(2*1024*1024);assertThrows(IllegalArgumentException::class.java){r.begin("one",2*1024*1024+1)}
        r.begin("one",OfficeTransfer.CHUNK_BYTES+1)
        assertThrows(IllegalArgumentException::class.java){r.begin("two",1)}
        r.abort("stale");assertTrue(r.active("one"))
        assertThrows(IllegalArgumentException::class.java){r.append("two",0,msg(ByteArray(OfficeTransfer.CHUNK_BYTES)))}
        assertThrows(IllegalArgumentException::class.java){r.append("one",1,msg(ByteArray(OfficeTransfer.CHUNK_BYTES)))}
        assertThrows(IllegalArgumentException::class.java){r.finish("one",0)}
        r.append("one",0,msg(ByteArray(OfficeTransfer.CHUNK_BYTES)))
        assertThrows(IllegalArgumentException::class.java){r.append("one",0,msg(ByteArray(OfficeTransfer.CHUNK_BYTES)))}
        assertThrows(IllegalArgumentException::class.java){r.append("one",1,"====")}
        r.abort("one");assertFalse(r.active("one"));assertThrows(IllegalArgumentException::class.java){r.finish("one",1)}
    }
    @Test fun perKindAndMemoryLimitsRemainDistinct() {
        for(k in OfficeKind.entries){assertEquals(2*1024*1024,DocxPolicy.maxBytes(k,true));assertEquals(if(k in setOf(OfficeKind.DOCX,OfficeKind.XLSX))8*1024*1024 else 2*1024*1024,DocxPolicy.maxBytes(k))}
        assertThrows(IllegalArgumentException::class.java){DocxPolicy.decodeSave(msg(ByteArray(2*1024*1024+1)))}
    }
    @Test fun practicalLargeInputsRetainExpansionAndEntryGates() {
        val dir=Files.createTempDirectory("large-office-test").toFile()
        try {
            val large=ByteArray(8*1024*1024-4096).also{java.util.Random(170).nextBytes(it)}
            val file=File(dir,"large.docx")
            fun create(extra:Int,expanded:Boolean=false,largeMedia:Boolean=true){ZipOutputStream(file.outputStream()).use{out->
                fun part(name:String,bytes:ByteArray){out.putNextEntry(ZipEntry(name));out.write(bytes);out.closeEntry()}
                part("[Content_Types].xml","<Types><Override ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/></Types>".toByteArray());part("_rels/.rels","<Relationships/>".toByteArray());part("word/document.xml","<document/>".toByteArray());if(largeMedia)part("word/media/test.bin",large)
                if(expanded)part("word/media/bomb.bin",ByteArray(24*1024*1024))
                repeat(extra){part("word/media/$it",byteArrayOf(1))}
            }}
            create(0);assertTrue(file.length()>7*1024*1024&&file.length()<=DocxPolicy.maxBytes(OfficeKind.DOCX));DocxPolicy.validate(file,OfficeKind.DOCX)
            create(0,true,false);assertTrue(file.length()<2*1024*1024);assertTrue(assertThrows(IllegalArgumentException::class.java){DocxPolicy.validate(file,OfficeKind.DOCX)}.message.orEmpty().contains("expanded size"))
            create(510,false,false);assertTrue(file.length()<2*1024*1024);assertTrue(assertThrows(IllegalArgumentException::class.java){DocxPolicy.validate(file,OfficeKind.DOCX)}.message.orEmpty().contains("Too many"))
        }finally{dir.deleteRecursively()}
    }
}
