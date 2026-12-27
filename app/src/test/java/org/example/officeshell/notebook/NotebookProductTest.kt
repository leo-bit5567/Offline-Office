package org.example.officeshell.notebook

import org.junit.Test
import org.junit.Assert.*
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.util.zip.CRC32

class NotebookProductTest {
    private val stroke=InkStroke(0x66ffc928,.026f,listOf(InkPoint(.1f,.2f,1f), InkPoint(.8f,.8f,1f)))
    private val book=Notebook("Mixed العربية",listOf(NotebookPage("First",listOf(stroke)),NotebookPage("Second",paper=NotebookPaper.GRID)))
    @Test fun paperCodecVersionAndOnb1Compatibility() {
        val simple=Notebook("B",listOf(NotebookPage()))
        // Independent original ONB1 byte structure and CRC (not the production codec).
        val old=ByteArrayOutputStream().also { buffer ->
            DataOutputStream(buffer).apply { writeInt(0x4f4e4231); writeInt(1);writeByte('B'.code);writeInt(1);writeInt(0);writeInt(0);flush() }
        }.toByteArray()
        val crc=CRC32().apply { update(old) }.value.toInt()
        val legacy=old+ByteBuffer.allocate(4).putInt(crc).array()
        assertEquals(legacy.size, NotebookCodec.validate(simple));assertArrayEquals(legacy,NotebookCodec.encode(simple));assertEquals(simple,NotebookCodec.decode(legacy))
        val bytes=NotebookCodec.encode(book)
        assertEquals(bytes.size, NotebookCodec.validate(book))
        assertEquals(0x4f4e4232,ByteBuffer.wrap(bytes).int)
        assertEquals(book,NotebookCodec.decode(bytes))
        assertArrayEquals(bytes,NotebookCodec.encode(NotebookCodec.decode(bytes)))
    }
    @Test fun unsupportedPaperRefusedEvenWithValidCrc() {
        val bytes=NotebookCodec.encode(Notebook("B",listOf(NotebookPage(paper=NotebookPaper.DOTS))))
        bytes[13]=99
        ByteBuffer.wrap(bytes).putInt(bytes.size-4, CRC32().apply{update(bytes,0,bytes.size-4)}.value.toInt())
        try { NotebookCodec.decode(bytes);fail("Unknown paper accepted") } catch(_:IllegalArgumentException) {}
    }
    @Test fun pageDuplicationReorderingUndoAndCopyIsolation() {
        val session=NotebookSession(book)
        session.duplicatePage(0);assertEquals(listOf("First","First","Second"),session.book.pages.map{it.note})
        session.changePaper(1,NotebookPaper.RULED)
        assertEquals(NotebookPaper.BLANK,session.book.pages[0].paper)
        session.movePage(2,0)
        assertEquals(listOf("Second","First","First"),session.book.pages.map{it.note})
        assertEquals(stroke,session.book.pages[2].strokes.single())
        session.undo();assertEquals("First",session.book.pages[0].note)
        session.redo();assertEquals("Second",session.book.pages[0].note)
        session.undo();session.undo();session.undo();assertEquals(book,session.book)
        val full=NotebookSession(Notebook(pages=List(NotebookCodec.MAX_PAGES){NotebookPage()}))
        try { full.duplicatePage(0);fail("Page limit was ignored") } catch(_:IllegalArgumentException) {}
        assertFalse(full.canUndo);assertEquals(NotebookCodec.MAX_PAGES,full.book.pages.size)
    }
    @Test fun persistentPaperSurvivesCloseAndLibraryPreview() {
        val dir=java.nio.file.Files.createTempDirectory("onb-paper-test").toFile()
        try {
            val library=NotebookLibrary(dir)
            val item=library.create(book)
            val session=NotebookSession(library.open(item.id).book)
            session.movePage(1,0);library.save(item.id,session.book,item.generation!!)
            val reopened=NotebookLibrary(dir)
            assertEquals(session.book,reopened.open(item.id).book)
            assertEquals(NotebookPaper.GRID,reopened.list().single().paper)
        } finally {dir.deleteRecursively()}
    }
    @Test fun paperMarksBoundedAndConsistentWithThreeByFourPage() {
        data class Marks(val lines:List<List<Float>>,val dots:List<Pair<Float,Float>>)
        fun marks(paper:NotebookPaper):Marks {
            val lines=mutableListOf<List<Float>>();val dots=mutableListOf<Pair<Float,Float>>()
            NotebookPaperGeometry.marks(paper,{x,y,u,v->lines.add(listOf(x,y,u,v))},{x,y->dots.add(x to y)})
            assertTrue(lines.flatten().all{it in 0f..1f});assertTrue(dots.all{it.first in 0f..1f&&it.second in 0f..1f})
            return Marks(lines,dots)
        }
        assertEquals(Marks(emptyList(),emptyList()),marks(NotebookPaper.BLANK))
        assertEquals(15,marks(NotebookPaper.RULED).lines.size)
        assertEquals(54,marks(NotebookPaper.GRID).lines.size)
        assertEquals(713,marks(NotebookPaper.DOTS).dots.size)
    }
    @Test fun rectangleSelectMoveClampedAndDeleteAreUndoable() {
        val a=stroke.copy(points=listOf(InkPoint(.15f,.2f,.4f),InkPoint(.4f,.5f,.9f)))
        val b=stroke.copy(points=listOf(InkPoint(.6f,.7f,.5f)))
        val page=NotebookPage(strokes=listOf(a,b))
        val selected=NotebookSelection.select(page.strokes,InkPoint(.1f,.1f,1f),InkPoint(.5f,.6f,1f))
        assertEquals(setOf(0),selected)
        val session=NotebookSession(Notebook(pages=listOf(page)))
        assertTrue(session.moveSelection(0,page,selected,.9f,.9f))
        val moved=session.book.pages[0]
        assertEquals(1f,moved.strokes[0].points.last().x,.00001f)
        assertEquals(1f,moved.strokes[0].points.last().y,.00001f)
        assertEquals(a.points.map{it.pressure},moved.strokes[0].points.map{it.pressure})
        assertSame(b,moved.strokes[1]);assertEquals(.15f,page.strokes[0].points[0].x,0f)
        try { session.deleteSelection(0,page,selected);fail("Stale selection changed page") } catch(_:IllegalArgumentException){}
        assertTrue(session.deleteSelection(0,moved,selected));assertEquals(listOf(b),session.book.pages[0].strokes)
        session.undo();assertEquals(moved,session.book.pages[0]);session.undo();assertEquals(page,session.book.pages[0])
    }

}
