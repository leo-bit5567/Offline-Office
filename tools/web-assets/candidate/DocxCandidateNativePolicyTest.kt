package org.example.officeshell
import org.junit.Test
import org.junit.Assert.*
import java.io.File
import java.util.zip.*
class DocxCandidateNativePolicyTest {
 private val root=File(System.getProperty("candidate.fixtures"))
 private val original=File(root,"two-notes-wingdings.docx")
 @Test fun genuineCandidateExportsPass(){for(n in listOf("no-op.docx","body-edited.docx","first-note-edited.docx"))OfficePreservationPolicy.verify(original,File(root,n),OfficeKind.DOCX)}
 @Test fun protectedNoteLossRejected(){val f=File.createTempFile("candidate-negative",".docx");try{ZipFile(original).use{a->ZipOutputStream(f.outputStream()).use{b->for(e in a.entries().toList()){b.putNextEntry(ZipEntry(e.name));val data=a.getInputStream(e).use{it.readBytes()};b.write(if(e.name=="word/footnotes.xml")data.toString(Charsets.UTF_8).replace(Regex("<w:footnote w:id=\"2\">[\\s\\S]*?</w:footnote>"),"").toByteArray() else data);b.closeEntry()}}};assertThrows(IllegalArgumentException::class.java){OfficePreservationPolicy.verify(original,f,OfficeKind.DOCX)}}finally{f.delete()}}
}
