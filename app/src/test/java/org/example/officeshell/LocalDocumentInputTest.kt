package org.example.officeshell

import org.junit.Assert.*
import org.junit.Test
import java.io.*
import java.nio.file.Files
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class LocalDocumentInputTest {
    private val docxType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"
    private fun packageBytes(main:String="word/document.xml",type:String=docxType):ByteArray {
        val sink=ByteArrayOutputStream()
        ZipOutputStream(sink).use{out->
            for((name,text) in linkedMapOf("[Content_Types].xml" to "<Types><Override ContentType=\"$type\"/></Types>","_rels/.rels" to "<Relationships/>",main to "<document/>","word/media/data.bin" to "ABCDEF")){
                val bytes=text.toByteArray(); val entry=ZipEntry(name).apply{method=ZipEntry.STORED;size=bytes.size.toLong();compressedSize=size;crc=CRC32().apply{update(bytes)}.value}
                out.putNextEntry(entry);out.write(bytes);out.closeEntry()
            }
        };return sink.toByteArray()
    }
    @Test fun shortReadsAndTransientZerosAreNotTruncation() {
        val original=packageBytes();var offset=0;var count=0
        val provider=object:InputStream(){
            override fun read():Int=error("bulk read only")
            override fun read(b:ByteArray,off:Int,len:Int):Int {
                if(++count%4==0)return 0
                if(offset==original.size)return -1
                val n=minOf(7,len,original.size-offset);original.copyInto(b,off,offset,offset+n);offset+=n;return n
            }
        }
        assertArrayEquals(original,LocalDocumentInput.read(provider,original.size))
        val stalled=object:InputStream(){override fun read()=0;override fun read(b:ByteArray,off:Int,len:Int)=0}
        assertEquals(LocalDocumentInput.Code.STALLED_READ,assertThrows(LocalDocumentInput.Refusal::class.java){LocalDocumentInput.read(stalled,4096)}.code)
        assertEquals(LocalDocumentInput.Code.SIZE_LIMIT,assertThrows(LocalDocumentInput.Refusal::class.java){LocalDocumentInput.read(original.inputStream(),original.size-1)}.code)
        assertEquals(LocalDocumentInput.Code.EMPTY,assertThrows(LocalDocumentInput.Refusal::class.java){LocalDocumentInput.read(ByteArray(0).inputStream(),100)}.code)
        assertArrayEquals(ByteArray(0),LocalDocumentInput.read(ByteArray(0).inputStream(),100,allowEmpty=true))
    }
    @Test fun providerFamilyMimeIsHintNotConversion() {
        assertEquals(ImportPolicy.Kind.DOCX,ImportPolicy.select("word.docx","application/msword",null,null).kind)
        assertEquals(ImportPolicy.Kind.XLSX,ImportPolicy.select("sheet.xlsx","application/vnd.ms-excel",null,null).kind)
        assertEquals(ImportPolicy.Kind.PPTX,ImportPolicy.select("slides.pptx","application/vnd.ms-powerpoint",null,null).kind)
        assertEquals(ImportPolicy.Kind.DOCX,ImportPolicy.select("word.docx","application/x-zip-compressed",null,null).kind)
        assertEquals(ImportPolicy.Kind.DOCX,ImportPolicy.select(null,"application/msword",null,null).kind)
        assertThrows(IllegalStateException::class.java){ImportPolicy.select("legacy.doc","application/msword",null,null)}
        assertThrows(IllegalStateException::class.java){ImportPolicy.select("wrong.docx","application/vnd.ms-excel",null,null)}
        assertEquals(ImportPolicy.Kind.PDF,ImportPolicy.select("large.pdf","application/pdf",null,32L*1024*1024).kind)
        assertThrows(IllegalArgumentException::class.java){ImportPolicy.select("large.pdf","application/pdf",null,256L*1024*1024+1)}
    }
    @Test fun actualPackageTruncatedMislabeledLegacyAndCrcRefusals() {
        val root=Files.createTempDirectory("office-import-test").toFile()
        try {
            val f=File(root,"document.docx");val valid=packageBytes();f.writeBytes(valid)
            DocxPolicy.validate(f);val stage=DocxSession.load(valid.inputStream(),root);assertArrayEquals(valid,stage.staged.readBytes());stage.close()
            fun refusal(bytes:ByteArray,code:LocalDocumentInput.Code):String {
                f.writeBytes(bytes);val failure=assertThrows(LocalDocumentInput.Refusal::class.java){DocxPolicy.validate(f)};assertEquals(code,failure.code);return failure.message.orEmpty()
            }
            assertTrue(refusal(valid.copyOf(valid.size-10),LocalDocumentInput.Code.INCOMPLETE_ZIP).contains("complete document"))
            assertFalse(LocalDocumentInput.userDetail(java.util.zip.ZipException("zip END header not found")).contains("END header"))
            val cfb=byteArrayOf(0xd0.toByte(),0xcf.toByte(),0x11,0xe0.toByte(),0xa1.toByte(),0xb1.toByte(),0x1a,0xe1.toByte())
            refusal(cfb,LocalDocumentInput.Code.LEGACY_OR_ENCRYPTED)
            refusal("%PDF-1.7\n".toByteArray(),LocalDocumentInput.Code.WRONG_FORMAT)
            assertTrue(refusal(packageBytes("xl/workbook.xml","application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"),LocalDocumentInput.Code.WRONG_FORMAT).contains("XLSX"))
            val corrupted=valid.copyOf();val text="ABCDEF".toByteArray();val offset=(0..corrupted.size-text.size).single{i->text.indices.all{corrupted[i+it]==text[it]}};corrupted[offset]=0x61
            refusal(corrupted,LocalDocumentInput.Code.INCOMPLETE_ZIP)
            f.writeBytes(valid.copyOf(valid.size-10));assertThrows(LocalDocumentInput.Refusal::class.java){DocxSession.load(f.inputStream(),root)}
            assertEquals(listOf(f.name),root.listFiles()!!.map{it.name})
        } finally {root.deleteRecursively()}
    }
}
