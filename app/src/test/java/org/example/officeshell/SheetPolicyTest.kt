package org.example.officeshell
import org.junit.Test
import org.junit.Assert.*
import java.io.File
import java.util.zip.ZipOutputStream
import java.util.zip.ZipEntry
class SheetPolicyTest {
    private fun pack(file:File,extra:String?=null,rels:String="<Relationships/>",types:String="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml") {
        ZipOutputStream(file.outputStream()).use{z-> val entries=mutableMapOf("[Content_Types].xml" to types,"_rels/.rels" to rels,"xl/workbook.xml" to "<workbook/>");extra?.let{entries[it]="<xml/>"};entries.forEach{(n,v)->z.putNextEntry(ZipEntry(n));z.write(v.toByteArray());z.closeEntry()}}
    }
    @Test fun stageAndCloseXlsx(){val d=kotlin.io.path.createTempDirectory("sheet-test-").toFile();try{val f=File(d,"input.xlsx");pack(f);val s=SheetSession.load(f.inputStream(),d);assertEquals(OfficeKind.XLSX,s.kind);assertArrayEquals(f.readBytes(),s.staged.readBytes());s.close();assertFalse(s.staged.exists());assertTrue(f.exists())}finally{d.deleteRecursively()}}
    @Test fun crossEngineAndPaths(){assertEquals(OfficeKind.DOCX,OfficeKind.forFile("a.docx",null));assertEquals(OfficeKind.XLSX,OfficeKind.forFile("a.xlsx",OfficeKind.XLSX.mime));assertNull(OfficeKind.forFile("a.xlsm",null));assertNull(OfficeKind.forFile("a.xls",null));assertEquals("sheet/index.html",DocxPolicy.assetPath("/assets/sheet/index.html",OfficeKind.XLSX));assertNull(DocxPolicy.assetPath("/assets/docx/index.html",OfficeKind.XLSX));assertNull(DocxPolicy.assetPath("/assets/sheet/index.html",OfficeKind.DOCX));assertNull(DocxPolicy.assetPath("/assets/sheet/../docx/index.html",OfficeKind.XLSX))}
    @Test fun rejectUnsupportedActiveParts(){val f=File.createTempFile("xlsx-guard",".xlsx");try{for(n in listOf("xl/vbaProject.bin","xl/activeX/activeX1.xml","xl/embeddings/object.bin","xl/externalLinks/externalLink1.xml","xl/connections.xml","xl/queryTables/queryTable1.xml","customXml/item1.xml","xl/model/item.data","xl/queries/query.xml","xl/webextensions/webextension1.xml")){pack(f,n);assertThrows(n,IllegalArgumentException::class.java){DocxPolicy.validate(f,OfficeKind.XLSX)}}}finally{f.delete()}}
    @Test fun rejectEncodedExternalRelationshipAndDtd(){val f=File.createTempFile("xlsx-guard",".xlsx");try{for(rel in listOf("<Relationship TargetMode='Ext&#101;rnal' Target='remote' />","<Relationship Target='https://example.invalid' />","<!DOCTYPE Relationships [<!ENTITY x SYSTEM 'file:///bad'>]><Relationships>&x;</Relationships>")){pack(f,rels=rel);assertThrows(IllegalArgumentException::class.java){DocxPolicy.validate(f,OfficeKind.XLSX)}}}finally{f.delete()}}
    @Test fun rejectWrongTypeAndRemoteRelationship(){val f=File.createTempFile("xlsx-guard",".xlsx");try{pack(f,types="macroEnabled.main+xml");assertThrows(IllegalArgumentException::class.java){DocxPolicy.validate(f,OfficeKind.XLSX)};pack(f,rels="<Relationship TargetMode='External' Target='https://example.invalid' />");assertThrows(IllegalArgumentException::class.java){DocxPolicy.validate(f,OfficeKind.XLSX)};pack(f);assertThrows(IllegalArgumentException::class.java){DocxPolicy.validate(f,OfficeKind.DOCX)}}finally{f.delete()}}
}
