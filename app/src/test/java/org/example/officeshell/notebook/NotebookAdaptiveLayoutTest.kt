package org.example.officeshell.notebook

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToInt

/** Host-only: actual pinned Compose 1.9.4 aspect and arrangement, synthetic measured
 * constraints; this is not an Android view/IME, accessibility or rotation proof. */
class NotebookAdaptiveLayoutTest {
    @Test fun sideRailRequiresBoundedWideShortMeasuredWindow() {
        assertNull(NotebookAdaptiveLayout.sideRail(559.99f,480f))
        assertNull(NotebookAdaptiveLayout.sideRail(560f,480.01f))
        assertNull(NotebookAdaptiveLayout.sideRail(360f,720f))
        assertNull(NotebookAdaptiveLayout.sideRail(800f,600f))
        for(invalid in listOf(Float.NaN,Float.NEGATIVE_INFINITY,Float.POSITIVE_INFINITY,-1f)){
            assertNull(NotebookAdaptiveLayout.sideRail(invalid,300f))
            assertNull(NotebookAdaptiveLayout.sideRail(720f,invalid))
        }
        assertNotNull(NotebookAdaptiveLayout.sideRail(560f,480f))
        assertNotNull(NotebookAdaptiveLayout.sideRail(720f,0f))
    }

    @Test fun sideRailKeepsIndependentWorkspaceWithinRealContentBounds() {
        for((w,h) in listOf(560f to 480f,640f to 300f,720f to 359.6f,800f to 200f,1200f to 100f)) {
            val rail=checkNotNull(NotebookAdaptiveLayout.sideRail(w,h))
            val content=w-2*NotebookAdaptiveLayout.PADDING_DP
            assertEquals(minOf(300f,content*.45f),rail.widthDp,.001f)
            assertEquals(content-rail.widthDp-NotebookAdaptiveLayout.GAP_DP,rail.paperSlotWidthDp,.001f)
            assertEquals(h-2*NotebookAdaptiveLayout.PADDING_DP,rail.paperSlotHeightDp,.001f)
            assertTrue(rail.paperSlotWidthDp>rail.widthDp)
        }
        assertEquals(300f,NotebookAdaptiveLayout.sideRail(1200f,300f)!!.widthDp,.001f)
    }

    @Test fun tinyImeConstraintsRetainRailButDoNotOwnAnInkCanvas() {
        for(h in listOf(0f,1f,24f,40f,64f,87.9f)) {
            val rail=checkNotNull(NotebookAdaptiveLayout.sideRail(720f,h))
            assertFalse(rail.inkUsable)
            assertEquals((h-24f).coerceAtLeast(0f),rail.paperSlotHeightDp,.001f)
        }
        assertTrue(NotebookAdaptiveLayout.sideRail(560f,88f)!!.inkUsable)
        assertTrue(NotebookAdaptiveLayout.sideRail(720f,320f)!!.inkUsable)
    }

    // Calls the actual compiled, private Foundation Layout aspect-ratio algorithm
    // rather than asserting a copy of the round-to-pixel implementation.
    private fun actualAspect(maxWidth:Int,maxHeight:Int):Pair<Int,Int> {
        val constraints=Class.forName("androidx.compose.ui.unit.ConstraintsKt")
            .getMethod("Constraints",Int::class.javaPrimitiveType,Int::class.javaPrimitiveType,Int::class.javaPrimitiveType,Int::class.javaPrimitiveType)
            .invoke(null,0,maxWidth,0,maxHeight) as Long
        val cls=Class.forName("androidx.compose.foundation.layout.AspectRatioNode")
        val node=cls.getDeclaredConstructor(Float::class.javaPrimitiveType,Boolean::class.javaPrimitiveType)
            .apply{isAccessible=true}.newInstance(NotebookGeometry.ASPECT,false)
        val size=cls.getDeclaredMethod("findSize-ToXhtMw",Long::class.javaPrimitiveType)
            .apply{isAccessible=true}.invoke(node,constraints) as Long
        val intSize=Class.forName("androidx.compose.ui.unit.IntSize")
        return (intSize.getMethod("getWidth-impl",Long::class.javaPrimitiveType).invoke(null,size) as Int) to
            (intSize.getMethod("getHeight-impl",Long::class.javaPrimitiveType).invoke(null,size) as Int)
    }

    @Test fun actualComposePaperFitsLandscapeAndInsetConstraintsWithAspectRounding() {
        val density=2.625f // exact existing synthetic profile, not actual device measurement
        val padding=(NotebookAdaptiveLayout.PADDING_DP*density).roundToInt()
        val gap=(NotebookAdaptiveLayout.GAP_DP*density).roundToInt()
        for((windowW,windowH) in listOf(1890 to 944,1827 to 881,1758 to 813,1600 to 760,1470 to 480,1470 to 232)) {
            val plan=checkNotNull(NotebookAdaptiveLayout.sideRail(windowW/density,windowH/density))
            val rail=(plan.widthDp*density).roundToInt()
            val slotW=windowW-padding*2-rail-gap
            val slotH=windowH-padding*2
            assertTrue(plan.inkUsable)
            val(w,h)=actualAspect(slotW,slotH)
            assertTrue("actual aspect must remain in the measured box",w in 120..slotW&&h in 120..slotH)
            assertTrue("existing strict integer 3:4 condition",abs(w*4L-h*3L)<=4L)
            assertTrue("at least one actual constraint limits the paper",w==slotW||h==slotH)
            // Actual Compose start/RTL arrangement and centered paper stay inside the
            // content; no overlap with the rail, no viewport or aspect fabricated.
            for(fontScale in listOf(1f,1.3f,2f,3f)) {
                for(dir in LayoutDirection.entries) {
                    val arrangement=Arrangement.spacedBy(NotebookAdaptiveLayout.GAP_DP.dp)
                    val positions=IntArray(2)
                    with(arrangement){Density(density,fontScale).arrange(windowW-padding*2,intArrayOf(rail,slotW),dir,positions)}
                    val paperX=padding+positions[1]+(slotW-w)/2
                    val paperY=padding+(slotH-h)/2
                    assertTrue(paperX>=padding&&paperX+w<=windowW-padding)
                    assertTrue(paperY>=padding&&paperY+h<=windowH-padding)
                    val railX=padding+positions[0]
                    if(dir==LayoutDirection.Ltr)assertTrue(railX+rail<=paperX)
                    else assertTrue(paperX+w<=railX)
                }
            }
        }
    }

    @Test fun actualComposePortraitAspectAlgorithmStillUsesNaturalFiniteSlot() {
        for((width,height) in listOf(880 to 960,880 to 440,350 to 900)) {
            val(w,h)=actualAspect(width,height)
            assertTrue(w in 1..width&&h in 1..height)
            assertTrue(abs(w*4L-h*3L)<=4L)
            assertTrue(w==width||h==height)
        }
    }

    @Test fun committedOnbVectorsRemainNormalizedAcrossMeasuredPaperResize() {
        fun strokeInPaper(size:Pair<Int,Int>,x1:Float,y:Float,x2:Float):InkStroke {
            val fit=checkNotNull(NotebookGeometry.fit(size.first.toDouble(),size.second.toDouble()))
            fun fromNormalized(x:Float):InkPoint {
                val normalized=InkPoint(x,y,.5f)
                val sampled=checkNotNull(fit.point(fit.x(normalized),fit.y(normalized),normalized.pressure))
                assertEquals(normalized.x,sampled.x,1e-6f)
                assertEquals(normalized.y,sampled.y,1e-6f)
                return sampled
            }
            return InkStroke(0xff172335.toInt(),.006f,listOf(fromNormalized(x1),fromNormalized(x2)))
        }
        val session=NotebookSession(Notebook("ملاحظات",listOf(NotebookPage("حبر"),NotebookPage("Keep second"))))
        val first=strokeInPaper(actualAspect(880,960),.20f,.40f,.78f)
        session.page(0,session.book.pages[0].copy(strokes=listOf(first)))
        val before=NotebookCodec.encode(session.book)
        val priorPage=session.book.pages[0]
        val secondPage=session.book.pages[1]
        // Viewport only: geometry calculation must not alter the normalized file/model.
        for((w,h) in listOf(560f to 480f,720f to 335f,720f to 40f,720f to 300f,360f to 720f)) {
            NotebookAdaptiveLayout.sideRail(w,h)
            assertSame(priorPage,session.book.pages[0])
            assertSame(secondPage,session.book.pages[1])
            assertArrayEquals(before,NotebookCodec.encode(session.book))
        }
        val rail=checkNotNull(NotebookAdaptiveLayout.sideRail(696f,335.6f))
        val second=strokeInPaper(actualAspect((rail.paperSlotWidthDp*2.625f).roundToInt(),
            (rail.paperSlotHeightDp*2.625f).roundToInt()),.25f,.60f,.75f)
        session.page(0,session.book.pages[0].copy(strokes=priorPage.strokes+second))
        val after=NotebookCodec.encode(session.book)
        assertSame(first,session.book.pages[0].strokes[0])
        assertSame(secondPage,session.book.pages[1])
        assertEquals(listOf(first,second),NotebookCodec.decode(after).pages[0].strokes)
        assertArrayEquals(after,NotebookCodec.encode(NotebookCodec.decode(after)))
        session.undo()
        assertArrayEquals(before,NotebookCodec.encode(session.book))
        session.redo()
        assertArrayEquals(after,NotebookCodec.encode(session.book))
    }
}
