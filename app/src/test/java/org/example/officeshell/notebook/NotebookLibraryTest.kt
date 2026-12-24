package org.example.officeshell.notebook
import org.junit.Test
import org.junit.Assert.*
import java.io.File

class NotebookLibraryTest {
    private val point=InkPoint(.2f,.3f,.9f)
    private val ink=InkStroke(0xff112233.toInt(),.006f,listOf(point,point.copy(x=.8f)))
    private val book=Notebook("العربية",listOf(NotebookPage("English العربية",listOf(ink)),NotebookPage("Page 2")))
    private fun fixture(block:(File)->Unit) {
        val dir=java.nio.file.Files.createTempDirectory("notebook-library-test").toFile()
        try {block(dir)} finally{dir.deleteRecursively()}
    }
    @Test fun independentBooksAndImmutableGenerations()=fixture { root ->
        val l=NotebookLibrary(root)
        val a=l.create(book);val b=l.create(book.copy(title="B"))
        assertNotEquals(a.id,b.id);assertEquals(2,l.list().size)
        val path=File(root,"book-${a.id}/g-1.onb");val original=path.readBytes()
        l.rename(a.id,"Renamed")
        assertArrayEquals(original,path.readBytes())
        assertEquals(book.copy(title="Renamed"),l.open(a.id).book)
        assertEquals("B",l.open(b.id).book.title)
        l.save(a.id,l.open(a.id).book.copy(title="Third"))
        assertFalse(path.exists()) // after third valid generation, retain 2
        assertEquals(2,File(root,"book-${a.id}").listFiles()!!.count{it.name.endsWith(".onb")})
        assertArrayEquals(NotebookCodec.encode(book.copy(title="Third")),File(root,"book-${a.id}/g-3.onb").readBytes())
    }
    @Test fun lastValidCorruptLatestAndNoOverwrite()=fixture { root ->
        val l=NotebookLibrary(root);val a=l.create(book)
        l.rename(a.id,"Updated")
        val dir=File(root,"book-${a.id}")
        val corrupted=byteArrayOf(1,2,3)
        File(dir,"g-2.onb").writeBytes(corrupted)
        assertTrue(l.open(a.id).recovered);assertEquals(book,l.open(a.id).book)
        l.save(a.id,book.copy(title="Recovered edit"))
        assertArrayEquals(corrupted,File(dir,"g-2.onb").readBytes())
        assertEquals("Recovered edit",l.open(a.id).book.title)
        File(dir,"g-3.onb").writeBytes(corrupted)
        File(dir,"g-1.onb").writeBytes(corrupted)
        assertNull(l.list().single().generation)
        try {l.save(a.id,book);fail("Overwrote damaged notebook")}catch(_:java.io.IOException){}
        assertArrayEquals(corrupted,File(dir,"g-3.onb").readBytes())
    }
    @Test fun trashRestorePurgeAndLimits()=fixture { root ->
        val l=NotebookLibrary(root,maxItems=1)
        val a=l.create(book)
        try { l.create(book);fail("Max count exceeded") }catch(_:IllegalArgumentException){}
        try {l.purge(a.id);fail("Permanent delete of live book")}catch(_:java.io.IOException){}
        l.trash(a.id);assertTrue(l.list().single().trashed)
        try {l.open(a.id);fail("Trashed opened")}catch(_:java.io.IOException){}
        l.restore(a.id);assertEquals(book,l.open(a.id).book)
        l.trash(a.id);l.purge(a.id);assertTrue(l.list().isEmpty())
    }
    @Test fun quotaRejectsAndLeavesPrevious()=fixture { root ->
        val size=NotebookCodec.encode(book).size
        val l=NotebookLibrary(root,maxBytes=size.toLong()+1)
        val a=l.create(book)
        try{l.rename(a.id,"Cannot fit");fail("Quota ignored")}catch(_:IllegalArgumentException){}
        assertEquals(book,l.open(a.id).book)
        assertEquals(1L,l.open(a.id).generation)
    }
    @Test fun idempotentLegacyMigrationAndOriginalUnchanged()=fixture { root ->
        val legacy=NotebookJournal(File(root,"legacy"))
        legacy.save(book)
        val source=File(root,"legacy/notebook-1.onj").readBytes()
        val l=NotebookLibrary(File(root,"library"))
        assertTrue(l.migrateLegacy(legacy));assertFalse(l.migrateLegacy(legacy))
        val entry=l.list().single()
        assertEquals(book,l.open(entry.id).book)
        assertArrayEquals(source,File(root,"legacy/notebook-1.onj").readBytes())
        l.trash(entry.id);l.purge(entry.id)
        assertFalse(l.migrateLegacy(legacy));assertTrue(l.list().isEmpty())
    }
    @Test fun rejectsStaleSessionWithoutLosingNewerEdits()=fixture {root->
        val l=NotebookLibrary(root)
        val a=l.create(book)
        val first=l.open(a.id)
        val concurrent=l.open(a.id)
        l.save(a.id,first.book.copy(title="Winner"),first.generation)
        try{l.save(a.id,concurrent.book.copy(title="Stale"),concurrent.generation);fail("Stale session overwrote newer edit")}catch(_:IllegalArgumentException){}
        assertEquals("Winner",l.open(a.id).book.title)
    }
    @Test fun rejectsPathIdsAndMalformedImports()=fixture {root->
        val l=NotebookLibrary(root)
        try{l.open("../wrong");fail("Traversal")}catch(_:IllegalArgumentException){}
        val bad=NotebookCodec.encode(book).clone().also{it[5]=(it[5].toInt() xor 4).toByte()}
        try{l.create(NotebookCodec.decode(bad));fail("Bad bytes")}catch(_:IllegalArgumentException){}
        assertTrue(l.list().isEmpty())
    }
}
