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

 @Test fun invalidEpubPreflightCannotConsumeQuotaOrDiscardExistingRecovery() {
  val root=Files.createTempDirectory("index-invalid-epub").toFile()
  try{
   val valid=javaClass.getResourceAsStream("/book.epub")!!.use{it.readBytes()}
   fun variant(drm:Boolean):ByteArray {
    val sink=java.io.ByteArrayOutputStream()
    java.util.zip.ZipInputStream(valid.inputStream()).use{input->java.util.zip.ZipOutputStream(sink).use{output->
     while(true){val part=input.nextEntry?:break;var bytes=input.readBytes()
      if(!drm&&part.name=="OEBPS/content.opf"){
       val xml=bytes.toString(Charsets.UTF_8);require(xml.contains("version=\"3.0\""));bytes=xml.replace("version=\"3.0\"","version=\"2.0\"").toByteArray()
      }
      val entry=java.util.zip.ZipEntry(part.name)
      if(part.name=="mimetype"){entry.method=java.util.zip.ZipEntry.STORED;entry.size=bytes.size.toLong();entry.compressedSize=entry.size;entry.crc=java.util.zip.CRC32().also{it.update(bytes)}.value}
      output.putNextEntry(entry);output.write(bytes);output.closeEntry()
     }
     if(drm){output.putNextEntry(java.util.zip.ZipEntry("META-INF/encryption.xml"));output.write("<encryption/>".toByteArray());output.closeEntry()}
    }}
    return sink.toByteArray()
   }
   val epub2=variant(false);val drm=variant(true)
   val index=NativeRecoveryIndex(root,20)
   val existing=index.start("existing.epub",NativeRecoveryIndex.Kind.EPUB,"content://fixture/existing",valid)
   val edit=org.example.officeshell.EpubSession.load(valid.inputStream(),java.io.File(root,"work")).use{book->book.edit("Book title",null,"Preserved", "", "", "",false);book.export()}
   existing.session.checkpoint(existing.session.markDirty(),edit)
   existing.session.markDirty() // Don't touch a concurrently open dirty writer.
   val previousOrphan=java.io.File(root,"documents/00000000-0000-0000-0000-000000000001").apply{check(mkdir())}
   val retained=java.io.File(previousOrphan,"original.bin").apply{writeBytes(byteArrayOf(1,2,3))}
   repeat(24){i->
    val error=assertThrows(IllegalArgumentException::class.java){index.start("invalid.epub",NativeRecoveryIndex.Kind.EPUB,"content://fixture/invalid-$i",if(i%2==0)epub2 else drm)}
    assertEquals(if(i%2==0)"EPUB3 only" else "DRM/scripts/unsupported",error.message)
    assertEquals(setOf(existing.entry.id,previousOrphan.name),java.io.File(root,"documents").listFiles()!!.map{it.name}.toSet())
    assertEquals(listOf(existing.entry),index.list());assertArrayEquals(edit,existing.session.restore().bytes);assertFalse(existing.session.mayUnload())
    assertArrayEquals(byteArrayOf(1,2,3),retained.readBytes())
   }
   existing.session.checkpoint(existing.session.token(),edit);existing.session.close()
   val reopened=index.restore(existing.entry.id);assertArrayEquals(edit,reopened.restored.bytes);reopened.session.close()
   val next=index.start("valid.epub",NativeRecoveryIndex.Kind.EPUB,"content://fixture/valid",valid);assertArrayEquals(valid,next.restored.bytes);next.session.close()
   assertEquals(2,index.list().size);assertArrayEquals(byteArrayOf(1,2,3),retained.readBytes())
  }finally{root.deleteRecursively()}
 }
 @Test fun invalidOfficeCannotExhaustNewDocumentQuotaAndOldEmptyFailedStartsReclaimed() {
  val root=Files.createTempDirectory("index-office-bad").toFile()
  try {
   val index=NativeRecoveryIndex(root,20)
   val keep=index.start("keep.txt",NativeRecoveryIndex.Kind.TEXT,"content://fixture/keep","preserved".toByteArray())
   val changed="saved private edits".toByteArray();keep.session.checkpoint(keep.session.markDirty(),changed);keep.session.close()
   val docs=java.io.File(root,"documents")
   // Reproduce the old invalid ZIP failure's exact lock-only orphan form.
   val empty=(1..19).map{n->java.io.File(docs,"00000000-0000-0000-0000-%012d".format(n)).apply{check(mkdir());java.io.File(this,"writer.lock").createNewFile()}}
   // One potentially recoverable orphan is always retained and still counted.
   val retained=empty.last();val data=java.io.File(retained,"original.bin").apply{writeBytes(byteArrayOf(7,8,9))}
   val activeOrphan=empty[17]
   java.io.RandomAccessFile(java.io.File(activeOrphan,"writer.lock"),"rw").use{holder->holder.channel.lock().use{
    repeat(25){n->
     val error=assertThrows(IllegalArgumentException::class.java){index.start("bad.docx",NativeRecoveryIndex.Kind.DOCX,"content://fixture/bad-$n",byteArrayOf(0x50,0x4b,3,4,1))}
     assertTrue(error.message.orEmpty().contains("incomplete or damaged"))
    }
    assertTrue(activeOrphan.isDirectory);assertTrue(empty.take(17).none{it.exists()})
    assertArrayEquals(byteArrayOf(7,8,9),data.readBytes())
    assertEquals(setOf(keep.entry.id,retained.name,activeOrphan.name),docs.listFiles()!!.map{it.name}.toSet())
   }}
   assertEquals(listOf(keep.entry),index.list());index.restore(keep.entry.id).session.use{assertArrayEquals(changed,it.restore().bytes)}
   val new=index.start("Untitled.txt",NativeRecoveryIndex.Kind.TEXT,"",ByteArray(0));new.session.close()
   assertEquals(2,index.list().size);assertFalse(activeOrphan.exists())
  }finally{root.deleteRecursively()}
 }

}
