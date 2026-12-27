package org.example.officeshell

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.example.officeshell.recovery.NativeRecoveryIndex
import org.example.officeshell.recovery.RecoveryStore
import org.junit.Assert.*
import org.junit.Test

class StarterDocumentsTest {
    /** Host only: model, recovery, export policy and exact verified copy. No WebView or Android picker claim. */
    private fun rewrite(source:ByteArray,root:File,member:String,old:String,new:String):ByteArray {
        val f=File(root,"before.zip");f.writeBytes(source)
        val out=ByteArrayOutputStream()
        ZipFile(f).use{z->ZipOutputStream(out).use{w->
            for(entry in z.entries().toList()){
                var body=z.getInputStream(entry).use{it.readBytes()}
                if(entry.name==member){
                    val xml=body.toString(Charsets.UTF_8)
                    assertTrue(xml.contains(old))
                    body=xml.replace(old,new).toByteArray(Charsets.UTF_8)
                }
                val item=ZipEntry(entry.name);item.time=946684800000L
                if(entry.method==ZipEntry.STORED){
                    item.method=ZipEntry.STORED;item.size=body.size.toLong();item.compressedSize=item.size
                    item.crc=CRC32().apply{update(body)}.value
                }
                w.putNextEntry(item);w.write(body);w.closeEntry()
            }
        }}
        f.delete()
        return out.toByteArray()
    }
    private fun load(kind:NativeRecoveryIndex.Kind,bytes:ByteArray,dir:File):DocumentSession = when(kind){
        NativeRecoveryIndex.Kind.TEXT->TextAdapter.load(bytes.inputStream())
        NativeRecoveryIndex.Kind.DOCX->DocxSession.load(bytes.inputStream(),dir)
        NativeRecoveryIndex.Kind.XLSX->SheetSession.load(bytes.inputStream(),dir)
        NativeRecoveryIndex.Kind.PPTX->DeckSession.load(bytes.inputStream(),dir)
        NativeRecoveryIndex.Kind.ODT->OdfSession.load(bytes.inputStream(),dir,OfficeKind.ODT)
        NativeRecoveryIndex.Kind.ODS->OdfSession.load(bytes.inputStream(),dir,OfficeKind.ODS)
        NativeRecoveryIndex.Kind.EPUB->EpubSession.load(bytes.inputStream(),dir)
    }
    private fun exercise(kind:NativeRecoveryIndex.Kind,ext:String,edit:(ByteArray,File)->ByteArray){
        val root=Files.createTempDirectory("starter-test").toFile()
        try{
            val original=StarterDocuments.create(ext)
            val dir=File(root,"editor")
            val index=NativeRecoveryIndex(File(root,"recovery"))
            val first=index.start("Untitled.$ext",kind,"",original)
            val second=index.start("Untitled.$ext",kind,"",original)
            assertNotEquals(first.entry.id,second.entry.id)
            assertEquals("",first.entry.sourceUri)
            second.session.close()
            val changed=edit(original,root)
            first.session.use{recovery->
                assertArrayEquals(original,recovery.restore().bytes)
                load(kind,original,dir).use{assertNotNull(it)}
                assertEquals(RecoveryStore.Commit.VERIFIED,recovery.checkpoint(recovery.markDirty(),changed))
                assertArrayEquals(changed,recovery.restore().bytes)
            }
            index.restore(first.entry.id).session.use{recovery->
                val snapshot=recovery.restore()
                assertTrue(snapshot.differsFromOriginal)
                load(kind,snapshot.bytes,dir).use{assertNotNull(it)}
                val output=ByteArrayOutputStream()
                val access=object:SafCopyGate.Access{
                    override fun canRead()=true
                    override fun canWrite()=true
                    override fun openWrite():OutputStream=output
                    override fun openRead():InputStream=output.toByteArray().inputStream()
                }
                val result=SafCopyGate.copy("","content://fixture/created.$ext",false,snapshot.bytes,access)
                assertEquals(SafCopyGate.Status.VERIFIED,result.status)
                assertArrayEquals(changed,output.toByteArray())
                load(kind,output.toByteArray(),dir).use{assertNotNull(it)}
            }
        }finally{root.deleteRecursively()}
    }
    @Test fun docxCreateEditSaveCopy()=exercise(NativeRecoveryIndex.Kind.DOCX,"docx"){bytes,root->
        rewrite(bytes,root,"word/document.xml","<w:t/>","<w:t>العربية edited</w:t>")
    }
    @Test fun xlsxCreateEditSaveCopy()=exercise(NativeRecoveryIndex.Kind.XLSX,"xlsx"){bytes,root->
        rewrite(bytes,root,"xl/worksheets/sheet1.xml","<c r=\"A1\"/>","<c r=\"A1\"><v>42</v></c>")
    }
    @Test fun pptxCreateEditSaveCopy()=exercise(NativeRecoveryIndex.Kind.PPTX,"pptx"){bytes,root->
        rewrite(bytes,root,"ppt/slides/slide1.xml","<a:t>Title</a:t>","<a:t>العربية edited</a:t>")
    }
    @Test fun epubCreateEditSaveCopy()=exercise(NativeRecoveryIndex.Kind.EPUB,"epub"){bytes,root->
        EpubSession.load(bytes.inputStream(),File(root,"epub")).use{session->
            val snapshot=session.snapshot()
            assertEquals(1,snapshot.chapters.size)
            session.edit("Replace text",snapshot.selected,"Start writing here.","العربية edited","","",true)
            session.export()
        }
    }
    @Test fun odtCreateEditSaveCopy()=exercise(NativeRecoveryIndex.Kind.ODT,"odt"){bytes,root->
        rewrite(bytes,root,"content.xml","<text:p/>","<text:p>العربية edited</text:p>")
    }
    @Test fun odsCreateEditSaveCopy()=exercise(NativeRecoveryIndex.Kind.ODS,"ods"){bytes,root->
        rewrite(bytes,root,"content.xml","<table:table-cell/>","<table:table-cell office:value-type=\"float\" office:value=\"42\"><text:p>42</text:p></table:table-cell>")
    }
    @Test fun textCreateEditSaveCopy()=exercise(NativeRecoveryIndex.Kind.TEXT,"txt"){bytes,_->
        assertEquals(0,bytes.size)
        "العربية edited".toByteArray()
    }
    @Test fun unsupportedNeverCreatesPackage(){
        try{StarterDocuments.create("doc");fail("unsupported legacy format")}
        catch(_:IllegalArgumentException){}
    }
}
