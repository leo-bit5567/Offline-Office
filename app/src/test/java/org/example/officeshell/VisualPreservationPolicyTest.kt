package org.example.officeshell
import org.junit.Test
import org.junit.Assert.*
import java.io.File
import java.util.zip.*
class VisualPreservationPolicyTest {
 private val root=File(requireNotNull(javaClass.getResource("/focused-office/fixtures/complex.docx")).toURI()).parentFile.parentFile
 private fun original(ext:String)=File(root,"fixtures/complex.$ext")
 private fun output(n:String)=File(root,"outputs/$n")
 @Test fun genuineActualMixedExports(){for((kind,ext) in listOf(OfficeKind.DOCX to "docx",OfficeKind.XLSX to "xlsx"))OfficePreservationPolicy.verify(original(ext),output("edited.$ext"),kind)}
 @Test fun orphanedImageTableDrawingChartRejected(){for((kind,ext,name) in listOf(Triple(OfficeKind.DOCX,"docx","docx-image-reference-loss"),Triple(OfficeKind.DOCX,"docx","docx-table-loss"),Triple(OfficeKind.XLSX,"xlsx","xlsx-drawing-reference-loss"),Triple(OfficeKind.XLSX,"xlsx","xlsx-chart-reference-loss")))assertThrows(IllegalArgumentException::class.java){OfficePreservationPolicy.verify(original(ext),output("$name.$ext"),kind)}}
 @Test fun actualSpreadsheetImageCommentMerge(){OfficePreservationPolicy.verify(File(root,"complex-media-fixture/complex.xlsx"),File(root,"media-outputs/edited.xlsx"),OfficeKind.XLSX)}
 @Test fun mergedRangeAndCommentLossRejected(){for(n in listOf("xlsx-merge-loss.xlsx","xlsx-comment-loss.xlsx"))assertThrows(IllegalArgumentException::class.java){OfficePreservationPolicy.verify(File(root,"complex-media-fixture/complex.xlsx"),output(n),OfficeKind.XLSX)}}
 @Test fun visualRelationshipRenumberAllowed(){OfficePreservationPolicy.verify(original("docx"),output("docx-image-id-renumber.docx"),OfficeKind.DOCX)}
 @Test fun visualRetargetRejected(){assertThrows(IllegalArgumentException::class.java){OfficePreservationPolicy.verify(original("docx"),output("docx-image-retarget.docx"),OfficeKind.DOCX)}}
 @Test fun changedMediaRejected(){val f=File.createTempFile("visual-media",".docx");try{ZipFile(original("docx")).use{a->ZipOutputStream(f.outputStream()).use{b->for(e in a.entries().toList()){b.putNextEntry(ZipEntry(e.name));val data=a.getInputStream(e).use{it.readBytes()};b.write(if(e.name=="word/media/image1.png")data.copyOf().apply{this[lastIndex]=(this[lastIndex].toInt() xor 1).toByte()}else data);b.closeEntry()}}};assertThrows(IllegalArgumentException::class.java){OfficePreservationPolicy.verify(original("docx"),f,OfficeKind.DOCX)}}finally{f.delete()}}
}
