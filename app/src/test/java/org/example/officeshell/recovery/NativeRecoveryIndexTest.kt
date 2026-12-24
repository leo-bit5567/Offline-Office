package org.example.officeshell.recovery
import org.junit.Test
import org.junit.Assert.*
import java.nio.file.Files
class NativeRecoveryIndexTest {
 @Test fun restoreExplicitWithoutOriginalProvider() {
   val root=Files.createTempDirectory("index").toFile()
   try {
    val index=NativeRecoveryIndex(root)
    val x=index.start("Arabic + English.txt",NativeRecoveryIndex.Kind.TEXT,"content://fixture/source","hello".toByteArray())
    x.session.checkpoint(x.session.markDirty(),"مرحبا test".toByteArray());x.session.close()
    val restarted=NativeRecoveryIndex(root)
    assertEquals(x.entry,restarted.list().single())
    val restored=restarted.restore(x.entry.id)
    assertEquals("content://fixture/source",restored.entry.sourceUri)
    assertEquals("مرحبا test",restored.restored.bytes.toString(Charsets.UTF_8))
    assertTrue(restored.restored.differsFromOriginal)
    restored.session.close()
   }finally{root.deleteRecursively()}
 }
 @Test fun refusesNonContentSourceAndBound() {
   val root=Files.createTempDirectory("index").toFile()
   try {
    val index=NativeRecoveryIndex(root)
    try {index.start("bad",NativeRecoveryIndex.Kind.TEXT,"file:///bad","x".toByteArray()); fail()}catch(_:IllegalArgumentException){}
    repeat(16) {
      index.start("file $it",NativeRecoveryIndex.Kind.TEXT,"content://fixture/$it","hello".toByteArray()).session.close()
    }
    try{index.start("overflow",NativeRecoveryIndex.Kind.TEXT,"content://fixture/overflow","x".toByteArray());fail()}catch(_:IllegalArgumentException){}
    assertEquals(16,index.list().size)
   }finally{root.deleteRecursively()}
 }

 @Test fun explicitDiscardAndNoOriginalOrActiveLoss() {
  val root=Files.createTempDirectory("index-discard").toFile()
  try {
   val index=NativeRecoveryIndex(root)
   val original="blank local".toByteArray()
   val x=index.start("new.txt",NativeRecoveryIndex.Kind.TEXT,"",original)
   try { index.discard(x.entry.id);fail() } catch (_:Exception) {}
   assertEquals(1,index.list().size)
   val token=x.session.markDirty();x.session.checkpoint(token,"updated".toByteArray())
   x.session.close()
   index.discard(x.entry.id)
   assertTrue(index.list().isEmpty());assertEquals("blank local",original.toString(Charsets.UTF_8))
   assertFalse(java.io.File(root,"documents/"+x.entry.id).exists())
  }finally{root.deleteRecursively()}
 }
 @Test fun interruptedDiscardRestoresIndexedDataAndWebKinds() {
  val root=Files.createTempDirectory("index-web").toFile()
  try {
   val index=NativeRecoveryIndex(root)
   val original=javaClass.getResourceAsStream("/adversarial.pptx")!!.use{it.readBytes()}
   val edit=javaClass.getResourceAsStream("/multi-edited.pptx")!!.use{it.readBytes()}
   val x=index.start("deck.pptx",NativeRecoveryIndex.Kind.PPTX,"content://fixture/deck",original)
   x.session.checkpoint(x.session.markDirty(),edit);x.session.close()
   val doc=java.io.File(root,"documents/"+x.entry.id)
   assertTrue(doc.renameTo(java.io.File(doc.parentFile,"discard-"+x.entry.id)))
   val restored=index.restore(x.entry.id)
   assertEquals(NativeRecoveryIndex.Kind.PPTX,restored.entry.kind)
   assertArrayEquals(edit,restored.restored.bytes)
   restored.session.close();index.discard(x.entry.id)
  }finally{root.deleteRecursively()}
 }

 @Test fun auditedDocxAndXlsxSnapshotsRecoverWithoutOriginalProvider() {
  val root=Files.createTempDirectory("index-office").toFile()
  try {
   val index=NativeRecoveryIndex(root)
   for((ext,kind) in listOf("docx" to NativeRecoveryIndex.Kind.DOCX,"xlsx" to NativeRecoveryIndex.Kind.XLSX)){
    val source=javaClass.getResourceAsStream("/complex.$ext")!!.use{it.readBytes()}
    val edit=javaClass.getResourceAsStream("/complex-edited.$ext")!!.use{it.readBytes()}
    val x=index.start("complex.$ext",kind,"content://fixture/$ext",source)
    assertEquals(RecoveryStore.Commit.VERIFIED,x.session.checkpoint(x.session.markDirty(),edit))
    x.session.close()
    val restored=index.restore(x.entry.id)
    assertArrayEquals(edit,restored.restored.bytes)
    restored.session.close();index.discard(x.entry.id)
   }
  }finally{root.deleteRecursively()}
 }
}
