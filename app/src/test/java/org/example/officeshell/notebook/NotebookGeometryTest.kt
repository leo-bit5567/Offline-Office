package org.example.officeshell.notebook

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.math.abs
import kotlin.math.hypot

class NotebookGeometryTest {
    private fun p(x:Float,y:Float,pressure:Float=.5f)=InkPoint(x,y,pressure)
    private fun s(vararg p:InkPoint,width:Float=.006f)=InkStroke(0xff172335.toInt(),width,p.toList())
    private val crossA=s(p(.25f,.2f,.2f),p(.25f,.8f,.9f))
    private val crossB=s(p(.75f,.2f),p(.75f,.8f))
    private val upper=s(p(.10f,.10f),p(.90f,.10f))
    private val lower=s(p(.10f,.90f),p(.90f,.90f))
    private val original=Notebook("العربية",listOf(NotebookPage("حبر",listOf(upper,crossA,lower,crossB)),NotebookPage("Keep page 2",listOf(crossA))))
    private val gesture=listOf(p(.10f,.5f,.1f),p(.90f,.5f,.9f))

    @Test fun stableCanonicalAspectAcrossResizeRotationAndThumbnail(){
        val data=listOf(360.0 to 640.0,640.0 to 360.0,800.0 to 700.0,68.0 to 88.0,944.0 to 1890.0,377.0 to 491.0)
        for((w,h) in data){
            val fit=NotebookGeometry.fit(w,h)!!
            assertEquals(.75,fit.width/fit.height,1e-10)
            assertEquals(w/2,fit.left+fit.width/2,1e-8);assertEquals(h/2,fit.top+fit.height/2,1e-8)
            assertTrue(fit.left>=0&&fit.top>=0&&fit.right<=w+1e-8&&fit.bottom<=h+1e-8)
            val base=p(.5f,.5f,.63f)
            val xEnd=p(.7f,.5f,.63f);val yEnd=p(.5f,.65f,.63f)
            assertEquals(abs(fit.x(xEnd)-fit.x(base)),abs(fit.y(yEnd)-fit.y(base)),.0002f)
            for(point in listOf(base,xEnd,yEnd,p(0f,0f,.1f),p(1f,1f,.9f))){
                val inverse=fit.point(fit.x(point),fit.y(point),point.pressure)!!
                assertEquals(point.x,inverse.x,1e-6f);assertEquals(point.y,inverse.y,1e-6f)
                assertEquals(point.pressure,inverse.pressure,0f)
            }
            assertTrue(fit.strokePixels(.006f,1f)>fit.strokePixels(.006f,0f))
            assertEquals(.006,fit.strokePixels(.006f,1f)/fit.width,1e-6)
        }
        for((w,h) in listOf(0.0 to 400.0,400.0 to -1.0,Double.NaN to 10.0,10.0 to Double.POSITIVE_INFINITY))
            assertNull(NotebookGeometry.fit(w,h))
    }
    @Test fun gutterIsRejectedAndOnlyTerminalSegmentClipsAtPaperBoundary(){
        val fit=NotebookGeometry.fit(800.0,400.0)!!
        val inside=p(.5f,.5f,.2f)
        assertNull(fit.point((fit.left-1).toFloat(),fit.y(inside),.5f))
        assertNull(fit.point((fit.right+1).toFloat(),fit.y(inside),.5f))
        assertNull(fit.point(Float.NaN,fit.y(inside),.5f))
        assertEquals(.5f,fit.point(fit.x(inside),fit.y(inside),Float.NaN)!!.pressure,0f)
        val edge=fit.clipEnd(inside,(fit.right+fit.width/2).toFloat(),fit.y(inside),.8f)!!
        assertEquals(1f,edge.x,0f);assertEquals(.5f,edge.y,1e-6f);assertEquals(.5f,edge.pressure,1e-6f)
        val diagonal=fit.clipEnd(inside,(fit.right+fit.width/2).toFloat(),(fit.bottom+fit.height/2).toFloat(),1f)!!
        assertEquals(1f,diagonal.x,1e-6f);assertEquals(1f,diagonal.y,1e-6f)
        assertNull(fit.clipEnd(inside,Float.POSITIVE_INFINITY,0f,.5f))
        val bound=NotebookGeometry.fit(360.0,640.0)!!
        assertNull(bound.point(bound.x(inside),(bound.top-1).toFloat(),.5f))
    }
    @Test fun continuousSparseGestureHitsStrokeSegmentsAndKeepsPaintOrder(){
        val bytes=NotebookCodec.encode(original);val session=NotebookSession(original)
        assertTrue(session.erase(0,session.book.pages[0],gesture))
        assertEquals(listOf(upper,lower),session.book.pages[0].strokes)
        assertSame(upper,session.book.pages[0].strokes[0]);assertSame(lower,session.book.pages[0].strokes[1])
        assertSame(original.pages[1],session.book.pages[1])
        assertArrayEquals(bytes,NotebookCodec.encode(original))
        val erased=NotebookCodec.encode(session.book)
        assertTrue(session.canUndo);session.undo();assertArrayEquals(bytes,NotebookCodec.encode(session.book))
        assertFalse(session.canUndo);assertTrue(session.canRedo);session.redo()
        assertArrayEquals(erased,NotebookCodec.encode(session.book))
    }
    @Test fun tapAndDegenerateSegmentsAndLogicalAspectMetric(){
        val tap=p(.5f,.5f)
        val horizontal=s(p(.535f,.5f))
        val vertical=s(p(.5f,.535f)) // .035 normalized Y = .0467 logical, outside thin radius
        val crossing=s(p(.5f,.1f),p(.5f,.9f))
        val result=NotebookGeometry.erase(listOf(horizontal,vertical,crossing),listOf(tap))
        assertEquals(listOf(vertical),result)
        assertEquals(listOf(vertical),NotebookGeometry.erase(listOf(horizontal,vertical,crossing),listOf(tap,tap)))
        val thin=s(p(.555f,.5f,1f))
        val thick=s(p(.555f,.5f,1f),width=.04f)
        assertEquals(listOf(thin),NotebookGeometry.erase(listOf(thin,thick),listOf(tap)))
    }
    @Test fun noHitAndRefusalsNeverCreateUndoOrMutate(){
        val session=NotebookSession(original);val bytes=NotebookCodec.encode(original)
        assertFalse(session.erase(0,session.book.pages[0],listOf(p(.5f,.05f))))
        assertFalse(session.canUndo);assertArrayEquals(bytes,NotebookCodec.encode(session.book))
        for(path in listOf(emptyList(),listOf(p(Float.NaN,.5f)),listOf(p(1.1f,.5f)),listOf(p(.1f,.2f,Float.NaN)))){
            try{session.erase(0,session.book.pages[0],path);fail("Invalid gesture accepted")}catch(_:IllegalArgumentException){}
            assertFalse(session.canUndo);assertArrayEquals(bytes,NotebookCodec.encode(session.book))
        }
        val dense=List(NotebookCodec.MAX_STROKE_POINTS){if(it%2==0)p(0f,0f)else p(1f,1f)}
        try{session.erase(0,session.book.pages[0],dense);fail("Unbounded eraser accepted")}catch(_:IllegalArgumentException){}
        assertFalse(session.canUndo);assertArrayEquals(bytes,NotebookCodec.encode(session.book))
        assertTrue(session.erase(0,session.book.pages[0],gesture));session.undo()
        assertFalse(session.erase(0,session.book.pages[0],listOf(p(.5f,.05f))));assertTrue(session.canRedo)
    }
    @Test fun terminalClippedEraserPathCannotEraseAlongGutter(){
        val fit=NotebookGeometry.fit(800.0,400.0)!!
        val start=p(.5f,.5f,.2f)
        val edge=fit.clipEnd(start,(fit.right+fit.width).toFloat(),fit.y(start),.8f)!!
        val across=s(p(.95f,.5f))
        val boundaryDecoy=s(p(.99f,.8f))
        assertEquals(listOf(boundaryDecoy),NotebookGeometry.erase(listOf(across,boundaryDecoy),listOf(start,edge)))
    }
    @Test fun comparisonBudgetRefusesWithoutPartialModelMutation(){
        // Ordinary dense but non-intersecting neighboring gestures fit the
        // spatial index yet exceed the deterministic narrow-comparison budget.
        val near=s(*List(100){p(if(it%2==0).1f else .11f,.155f)}.toTypedArray())
        val page=NotebookPage(strokes=listOf(near))
        val book=Notebook("Budget",listOf(page));val session=NotebookSession(book)
        val bytes=NotebookCodec.encode(book)
        val dense=List(NotebookCodec.MAX_STROKE_POINTS){p(if(it%2==0).1f else .1001f,.1f)}
        try{session.erase(0,session.book.pages[0],dense);fail("Unbounded narrow-comparison accepted")}catch(e:IllegalArgumentException){assertTrue(e.message.orEmpty().contains("complex"))}
        assertFalse(session.canUndo);assertArrayEquals(bytes,NotebookCodec.encode(session.book))
    }
    @Test fun stalePageIdentityCannotEraseReplacementAtSameIndex(){
        val session=NotebookSession(original)
        val captured=session.book.pages[0]
        session.page(0,captured.copy(note="Changed page"))
        val current=session.book;val encoded=NotebookCodec.encode(current)
        // Even the same stroke list is not authority for a replaced page.
        assertSame(captured.strokes,current.pages[0].strokes)
        try{session.erase(0,captured,gesture);fail("Stale page accepted")}catch(_:IllegalArgumentException){}
        assertSame(current,session.book);assertArrayEquals(encoded,NotebookCodec.encode(session.book))
        session.undo();assertEquals(original,session.book);assertFalse(session.canUndo)
    }
    @Test fun independentlyEncodedLegacyOnb1RemainsExact(){
        val hex="4f4e4231000000154c656761637920d8a7d984d8b9d8b1d8a8d98ad8a9000000020000000cd985d984d8a7d8add8b8d8a900000001ff1723353bc49ba6000000023e8000003e8000003e4ccccd3f4000003f4000003f666666000000065365636f6e64000000000845f99a"
        val bytes=hex.chunked(2).map{it.toInt(16).toByte()}.toByteArray()
        val book=NotebookCodec.decode(bytes)
        assertEquals("Legacy العربية",book.title);assertEquals("ملاحظة",book.pages[0].note)
        assertEquals(listOf(p(.25f,.25f,.2f),p(.75f,.75f,.9f)),book.pages[0].strokes.single().points)
        assertArrayEquals(bytes,NotebookCodec.encode(book))
    }
    @Test fun eraserColdReloadUndoRedoAndDistinctExportImportRetainOriginal(){
        val root=Files.createTempDirectory("notebook-geometry").toFile()
        try{
            val source=File(root,"original.onb");val originalBytes=NotebookCodec.encode(original);source.writeBytes(originalBytes)
            val lib=NotebookLibrary(File(root,"library"));val entry=lib.create(NotebookCodec.decode(source.readBytes()))
            val initial=lib.open(entry.id);val session=NotebookSession(initial.book)
            val first=File(root,"library/book-${entry.id}/g-1.onb");assertArrayEquals(originalBytes,first.readBytes())
            assertTrue(session.erase(0,session.book.pages[0],gesture));val erased=NotebookCodec.encode(session.book)
            var saved=lib.save(entry.id,session.book,initial.generation)
            assertArrayEquals(originalBytes,first.readBytes())
            assertArrayEquals(erased,NotebookCodec.encode(NotebookLibrary(File(root,"library")).open(entry.id).book))
            val exported=File(root,"exported.onb");exported.writeBytes(erased)
            val imported=lib.create(NotebookCodec.decode(exported.readBytes()));assertNotEquals(entry.id,imported.id)
            assertArrayEquals(erased,NotebookCodec.encode(lib.open(imported.id).book))
            session.undo();saved=lib.save(entry.id,session.book,saved.generation)
            assertArrayEquals(originalBytes,NotebookCodec.encode(NotebookLibrary(File(root,"library")).open(entry.id).book))
            session.redo();lib.save(entry.id,session.book,saved.generation)
            assertArrayEquals(erased,NotebookCodec.encode(NotebookLibrary(File(root,"library")).open(entry.id).book))
            assertArrayEquals(erased,exported.readBytes());assertArrayEquals(originalBytes,source.readBytes())
        }finally{root.deleteRecursively()}
    }
    @Test fun damagedNewEraserGenerationRecoversPriorVerifiedVectors(){
        val root=Files.createTempDirectory("notebook-erase-recovery").toFile()
        try{
            val lib=NotebookLibrary(root);val entry=lib.create(original);val initial=lib.open(entry.id)
            val session=NotebookSession(initial.book);assertTrue(session.erase(0,session.book.pages[0],gesture));val saved=lib.save(entry.id,session.book,initial.generation)
            val dir=File(root,"book-${entry.id}");val prior=File(dir,"g-1.onb").readBytes()
            val bad=File(dir,"g-${saved.generation}.onb");bad.writeBytes(byteArrayOf(1,2,3))
            val recovered=NotebookLibrary(root).open(entry.id)
            assertTrue(recovered.recovered);assertEquals(original,recovered.book)
            assertArrayEquals(prior,File(dir,"g-1.onb").readBytes());assertArrayEquals(byteArrayOf(1,2,3),bad.readBytes())
        }finally{root.deleteRecursively()}
    }
}
