package org.example.officeshell
import java.io.File
import java.util.zip.*
import org.junit.Test
import org.junit.Assert.*
class OfficePreservationPolicyTest {
 private fun fixture(d:File,n:String)=File(d,n).also{it.writeBytes(javaClass.getResourceAsStream("/$n")!!.readBytes())}
 private inline fun temp(block:(File)->Unit){val d=kotlin.io.path.createTempDirectory().toFile();try{block(d)}finally{d.deleteRecursively()}}
 private fun mutate(source:File,out:File,part:String,remove:Boolean=false,change:(String)->String={it}){ZipFile(source).use{z->ZipOutputStream(out.outputStream()).use{o->for(e in z.entries().toList()){if(e.name==part&&remove)continue;o.putNextEntry(ZipEntry(e.name));val bytes=z.getInputStream(e).use{it.readBytes()};o.write(if(e.name==part){val old=bytes.toString(Charsets.UTF_8);val new=change(old);require(old!=new);new.toByteArray()}else bytes);o.closeEntry()}}}}
 @Test fun acceptsActualComplexEdits(){temp{d->for(k in listOf(OfficeKind.DOCX,OfficeKind.XLSX))OfficePreservationPolicy.verify(fixture(d,"complex.${k.extension}"),fixture(d,"complex-edited.${k.extension}"),k)}}
 @Test fun rejectsRemovedPart(){temp{d->val src=fixture(d,"complex.docx");val out=File(d,"bad.docx");mutate(src,out,"word/comments.xml",true);assertThrows(IllegalArgumentException::class.java){OfficePreservationPolicy.verify(src,out,OfficeKind.DOCX)}}}
 @Test fun rejectsLostRevision(){temp{d->val src=fixture(d,"complex.docx");val out=File(d,"bad.docx");mutate(src,out,"word/document.xml"){it.replaceFirst("INSERT-PRESERVE","INSERT-LOST")};assertThrows(IllegalArgumentException::class.java){OfficePreservationPolicy.verify(src,out,OfficeKind.DOCX)}}}
 @Test fun rejectsLostDataValidation(){temp{d->val src=fixture(d,"complex.xlsx");val out=File(d,"bad.xlsx");mutate(src,out,"xl/worksheets/sheet1.xml"){it.replaceFirst("sqref=\"H2:H8\"","sqref=\"H3:H8\"")};assertThrows(IllegalArgumentException::class.java){OfficePreservationPolicy.verify(src,out,OfficeKind.XLSX)}}}
 @Test fun rejectsLostDefinedName(){temp{d->val src=fixture(d,"complex.xlsx");val out=File(d,"bad.xlsx");mutate(src,out,"xl/workbook.xml"){it.replaceFirst("BenchmarkRange","DifferentName")};assertThrows(IllegalArgumentException::class.java){OfficePreservationPolicy.verify(src,out,OfficeKind.XLSX)}}}
}
