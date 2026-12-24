package org.example.officeshell.notebook
import org.junit.Test
import org.junit.Assert.*
import java.io.File
import java.io.ByteArrayInputStream

class NotebookTest {
    private val stroke=InkStroke(0xff000000.toInt(), .006f, listOf(InkPoint(.2f,.3f,.2f),InkPoint(.8f,.9f,.9f)))
    private val book=Notebook("العربية & English",listOf(NotebookPage("ملاحظات",listOf(stroke)),NotebookPage("Second page")))
    @Test fun vectorRoundTrip() {
        val bytes=NotebookCodec.encode(book)
        assertEquals(book,NotebookCodec.decode(bytes))
        assertArrayEquals(bytes,NotebookCodec.encode(NotebookCodec.decode(bytes)))
    }
    @Test fun corruptTruncatedTrailingRefused() {
        val encoded=NotebookCodec.encode(book)
        val corrupt=encoded.clone().also { it[8]=(it[8].toInt() xor 8).toByte() }
        for(b in listOf(corrupt,encoded.copyOf(encoded.size-1),encoded+0.toByte())) {
            try { NotebookCodec.decode(b);fail("Malformed file accepted") } catch(_:IllegalArgumentException) {}
        }
    }
    @Test fun limits() {
        for(invalid in listOf(book.copy(pages=emptyList()),book.copy(pages=List(101){NotebookPage()}),
            book.copy(pages=listOf(NotebookPage(strokes=listOf(stroke.copy(points=listOf(InkPoint(Float.NaN,.1f,.2f))))))),
            book.copy(title="x".repeat(1025)))) {
            try { NotebookCodec.encode(invalid);fail("Unbounded data accepted") }catch(_:IllegalArgumentException){}
        }
        try { NotebookCodec.readBounded(ByteArrayInputStream(ByteArray(NotebookCodec.MAX_BYTES+1)));fail("Oversized input accepted") }catch(_:IllegalArgumentException){}
    }
    @Test fun recoveryFallbackAndBadSavePreservesPrevious() {
        val dir=java.nio.file.Files.createTempDirectory("notebook-test").toFile()
        try {
            val journal=NotebookJournal(dir)
            assertEquals(null,journal.load())
            assertEquals(1L,journal.save(book).generation)
            val second=book.copy(title="New title")
            assertEquals(2L,journal.save(second).generation)
            assertEquals(second,journal.load()!!.book)
            try { journal.save(second.copy(pages=emptyList()));fail() }catch(_:IllegalArgumentException){}
            assertEquals(second,journal.load()!!.book)
            File(dir,"notebook-0.onj").writeBytes(byteArrayOf(1,2))
            assertEquals(book,journal.load()!!.book)
        }finally{dir.deleteRecursively()}
    }
    @Test fun twoDamagedCopiesFailClosed() {
        val dir=java.nio.file.Files.createTempDirectory("notebook-corrupt-test").toFile()
        try {
            val a=File(dir,"notebook-0.onj"); val b=File(dir,"notebook-1.onj")
            val damaged=byteArrayOf(1,2,3);a.writeBytes(damaged);b.writeBytes(damaged)
            val j=NotebookJournal(dir)
            try { j.load();fail("Corruption silently ignored") }catch(_:java.io.IOException){}
            try { j.save(book);fail("Overwrote damaged recovery") }catch(_:java.io.IOException){}
            assertArrayEquals(damaged,a.readBytes());assertArrayEquals(damaged,b.readBytes())
        }finally{dir.deleteRecursively()}
    }
    @Test fun editUndoRedoPages() {
        val s=NotebookSession(book)
        s.addPage(); assertEquals(3,s.book.pages.size)
        s.page(2,NotebookPage("Editable", listOf(stroke)))
        val edited=s.book
        s.undo();assertEquals("".toString(),s.book.pages[2].note)
        s.redo();assertEquals(edited,s.book)
        s.removePage(0);assertEquals(2,s.book.pages.size)
        s.undo();assertEquals(edited,s.book)
    }
}
