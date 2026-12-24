package org.example.officeshell
import org.junit.Test
import org.junit.Assert.*
import java.io.File
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import java.util.zip.ZipEntry
class OdfPackagePolicyTest {
    private fun fixture(n:String)=File(javaClass.getResource("/odf/$n")!!.toURI())
    private fun change(src:File,out:File,part:String,mutate:(ByteArray)->ByteArray){ZipFile(src).use{z->ZipOutputStream(out.outputStream()).use{w->for(e in z.entries().toList()){val bytes=z.getInputStream(e).use{it.readBytes()};val b=if(e.name==part)mutate(bytes)else bytes;val item=ZipEntry(e.name);if(e.name=="mimetype"){item.method=ZipEntry.STORED;item.size=b.size.toLong();item.crc=java.util.zip.CRC32().apply{update(b)}.value};w.putNextEntry(item);w.write(b);w.closeEntry()}}}}
    @Test fun genuineExportsPass(){for(e in listOf("odt","ods")){OdfPackagePolicy.validate(fixture("fixtures/fixture.$e"),e);OdfPackagePolicy.verify(fixture("fixtures/fixture.$e"),fixture("edited.$e"),e)}}
    @Test fun imageLossRejected(){val f=File.createTempFile("odf-bad",".ods");try{val src=fixture("fixtures/fixture.ods");change(src,f,"content.xml"){it.toString(Charsets.UTF_8).replace(Regex("<draw:frame[\\s\\S]*?</draw:frame>"),"").toByteArray()};assertThrows(IllegalArgumentException::class.java){OdfPackagePolicy.verify(src,f,"ods")}}finally{f.delete()}}
    @Test fun unsafeContentRejected(){val f=File.createTempFile("odf-bad",".odt");try{val src=fixture("fixtures/fixture.odt");for(fn in listOf<(String)->String>({"<!DOCTYPE x [<!ENTITY x SYSTEM 'file:///no'>]>"+it},{it.replace("Pictures/fixture.png","https://example.invalid/never")},{it.replace("</office:text>","<office:script/></office:text>")})){change(src,f,"content.xml"){fn(it.toString(Charsets.UTF_8)).toByteArray()};assertThrows(IllegalArgumentException::class.java){OdfPackagePolicy.validate(f,"odt")}}}finally{f.delete()}}
}
