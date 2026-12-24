package org.example.officeshell.recovery
import org.example.officeshell.*
import org.junit.Test
import org.junit.Assert.*
import java.nio.file.Files
import java.io.File

class V6RecoveryTest {
 private fun fixture(name:String)=checkNotNull(javaClass.getResourceAsStream("/"+name)).use{it.readBytes()}
 @Test fun actualOfficeEditReopenAndRejectUnrelatedPackage() {
   val root=Files.createTempDirectory("v6-recover").toFile()
   try {
     val r=V6Recovery(root)
     val original=fixture("adversarial.pptx")
     r.openOffice("p",OfficeKind.PPTX,original).use {
       val edit=fixture("multi-edited.pptx")
       assertEquals(RecoveryStore.Commit.VERIFIED,it.checkpoint(it.markDirty(),edit))
       assertArrayEquals(edit,it.restore().bytes)
     }
     r.openOffice("p",OfficeKind.PPTX,null).use {
       assertArrayEquals(fixture("multi-edited.pptx"),it.restore().bytes)
       val dirty=it.markDirty()
       try {it.checkpoint(dirty,fixture("deck-rich-original.pptx"));fail()} catch (_:Exception){}
       assertFalse(it.mayUnload())
       it.checkpoint(dirty,fixture("table-edited.pptx"))
     }
     r.openOffice("p",OfficeKind.PPTX,null).use {assertArrayEquals(fixture("table-edited.pptx"),it.restore().bytes)}
   } finally {root.deleteRecursively()}
 }
 @Test fun actualEpubEditRecover() {
   val root=Files.createTempDirectory("v6-epub").toFile()
   try {
     val original=fixture("book.epub")
     val r=V6Recovery(root)
     val edit=EpubSession.load(original.inputStream(),File(root,"working")).use { book ->
       book.edit("Book title",null,"Recovery title","","","",false);book.export()
     }
     r.openEpub("e",original).use {assertEquals(RecoveryStore.Commit.VERIFIED,it.checkpoint(it.markDirty(),edit))}
     r.openEpub("e",null).use { restored ->
        EpubSession.load(restored.restore().bytes.inputStream(),File(root,"readback")).use { assertEquals("Recovery title",it.snapshot().title) }
     }
   } finally {root.deleteRecursively()}
 }
}
