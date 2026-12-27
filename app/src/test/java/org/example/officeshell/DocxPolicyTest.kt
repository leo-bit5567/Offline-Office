package org.example.officeshell
import org.junit.Test
import org.junit.Assert.*
import java.io.ByteArrayInputStream
import java.io.File
import java.util.Base64
import java.util.zip.ZipOutputStream
import java.util.zip.ZipEntry
class DocxPolicyTest {
    private fun pack(file:File, extra:String?=null) { ZipOutputStream(file.outputStream()).use { z -> (listOf("[Content_Types].xml","_rels/.rels","word/document.xml")+listOfNotNull(extra)).forEach { z.putNextEntry(ZipEntry(it)); z.write((if(it=="[Content_Types].xml")"<Types><Override ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/></Types>" else "<xml/>").toByteArray()); z.closeEntry() } } }
    @Test fun stageAndClose() { val dir=kotlin.io.path.createTempDirectory("docx-policy-").toFile(); val f=File(dir,"input.docx"); try { pack(f); val s=DocxSession.load(f.inputStream(),dir); assertTrue(s.staged.exists()); assertArrayEquals(f.readBytes(),s.staged.readBytes()); s.close(); assertFalse(s.staged.exists()); assertTrue(f.exists()) } finally {dir.deleteRecursively()} }
    @Test fun rejectsOversizeInputAndOutput() { val dir=kotlin.io.path.createTempDirectory("docx-policy-").toFile();try { assertThrows(IllegalArgumentException::class.java){ DocxSession.load(ByteArrayInputStream(ByteArray(DocxPolicy.MAX_BYTES+1)),dir) }; assertTrue(dir.listFiles()!!.isEmpty()); assertThrows(IllegalArgumentException::class.java){ DocxPolicy.decodeSave(Base64.getEncoder().encodeToString(ByteArray(DocxPolicy.MAX_BYTES+1))) } }finally{dir.deleteRecursively()} }
    @Test fun rejectsUnsafePackage() { val f=File.createTempFile("docx-test",".docx");try { pack(f,"../oops"); assertThrows(IllegalArgumentException::class.java){DocxPolicy.validate(f)}; pack(f,"word/vbaProject.bin"); assertThrows(IllegalArgumentException::class.java){DocxPolicy.validate(f)} } finally{f.delete()} }
    @Test fun assetPathsRestricted(){ assertEquals("docx/index.html",DocxPolicy.assetPath("/assets/docx/index.html")); for(p in listOf("/assets/docx/../bad","/assets/docx/%2e%2e/bad","/assets/other/x","/document/current.docx","/assets/docx//x")) assertNull(DocxPolicy.assetPath(p)) }
    @Test fun routingAndSaveLimits(){ assertTrue(DocxPolicy.supported("A.DOCX",DocxPolicy.MIME)); assertFalse(DocxPolicy.supported("x.docm",DocxPolicy.MIME)); assertArrayEquals(byteArrayOf(1,2),DocxPolicy.decodeSave("AQI=")); assertThrows(IllegalArgumentException::class.java){DocxPolicy.decodeSave("bad@@")}}
}
