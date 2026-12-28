package org.example.officeshell

import org.junit.Assert.*
import org.junit.Test

class PdfDetailPolicyTest {
    private val page=PdfViewportPolicy.Size(600f,800f)
    @Test fun fitAndAlreadySharpPreviewDoNotAllocateTile(){
        val screen=PdfViewportPolicy.Size(600f,800f)
        val base=PdfViewportPolicy.fit(page,screen,PdfViewportPolicy.Fit.PAGE)
        assertNull(PdfDetailPolicy.plan(600,800,600,800,base,screen,PdfViewportPolicy.Transform()))
        assertNull(PdfDetailPolicy.plan(600,800,1200,1600,base,screen,PdfViewportPolicy.Transform(1.25f)))
    }
    @Test fun centeredZoomRendersOnlyVisibleRegionWithExactMatrix(){
        val screen=PdfViewportPolicy.Size(600f,800f)
        val plan=PdfDetailPolicy.plan(600,800,600,800,screen,screen,PdfViewportPolicy.Transform(3f))!!
        assertEquals(PdfDetailPolicy.Placement(-600,-800,1800,2400),plan.placement)
        assertEquals(600,plan.rasterWidth);assertEquals(800,plan.rasterHeight)
        assertEquals(3f,plan.scaleX,0.001f);assertEquals(3f,plan.scaleY,0.001f)
        assertEquals(-600f,plan.translateX,0.001f);assertEquals(-800f,plan.translateY,0.001f)
        assertEquals(0,plan.left);assertEquals(0,plan.top)
    }
    @Test fun panningChangesDetailMatrixAndPlacement(){
        val screen=PdfViewportPolicy.Size(600f,800f)
        val first=PdfDetailPolicy.plan(600,800,600,800,screen,screen,PdfViewportPolicy.Transform(3f))!!
        val next=PdfDetailPolicy.plan(600,800,600,800,screen,screen,PdfViewportPolicy.Transform(3f,251f,-121f))!!
        assertNotEquals(first,next);assertNotEquals(first.placement,next.placement)
        assertEquals(-349f,next.translateX,0.001f);assertEquals(-921f,next.translateY,0.001f)
    }
    @Test fun letterboxAndBitmapRoundingStayAligned(){
        val screen=PdfViewportPolicy.Size(1000f,1000f)
        val base=PdfViewportPolicy.Size(1000f,500f)
        val plan=PdfDetailPolicy.plan(1001,500,100,50,base,screen,PdfViewportPolicy.Transform(2f))!!
        assertEquals(1000,plan.width)
        // Raster preview used a uniform scale and centered the page in its rounded height.
        assertTrue(plan.top>=0);assertTrue(plan.top+plan.height<=1000)
        assertTrue(plan.translateY<=0f)
    }
    @Test fun tabletCapsPixelsAndDoesNotAllocateWholeZoomedPage(){
        val screen=PdfViewportPolicy.Size(2400f,2400f)
        val plan=PdfDetailPolicy.plan(600,800,600,800,screen,screen,PdfViewportPolicy.Transform(4f))!!
        assertEquals(9600,plan.placement.width)
        assertTrue(plan.rasterWidth<=PdfDetailPolicy.MAX_SIDE)
        assertTrue(plan.rasterHeight<=PdfDetailPolicy.MAX_SIDE)
        assertTrue(plan.rasterWidth.toLong()*plan.rasterHeight<=PdfDetailPolicy.MAX_PIXELS)
        assertFalse(PdfDetailPolicy.valid(plan.copy(rasterWidth=2048)))
        assertFalse(PdfDetailPolicy.valid(plan.copy(scaleX=Float.NaN)))
    }
    @Test fun sameGeometryCannotResurrectAnOlderGeneration(){
        val screen=PdfViewportPolicy.Size(600f,800f)
        val plan=PdfDetailPolicy.plan(600,800,600,800,screen,screen,PdfViewportPolicy.Transform(3f))!!
        val first=Any()
        val afterJump=Any()
        assertTrue(PdfDetailPolicy.mayDisplay(first,first,plan,plan.placement,600f,800f))
        assertFalse(PdfDetailPolicy.mayDisplay(first,afterJump,plan,plan.placement,600f,800f))
        assertFalse(PdfDetailPolicy.mayDisplay(first,first,plan,plan.placement.copy(left=123),600f,800f))
        assertFalse(PdfDetailPolicy.mayDisplay(first,first,plan,plan.placement,599f,800f))
    }
    @Test fun extremeAspectAndEmptyIntersectionRefuseOrBound(){
        val screen=PdfViewportPolicy.Size(300f,2000f)
        val base=PdfViewportPolicy.fit(PdfViewportPolicy.Size(1f,2_000_000f),screen,PdfViewportPolicy.Fit.WIDTH)
        val detail=PdfDetailPolicy.plan(1,2_000_000,1,2048,base,screen,PdfViewportPolicy.Transform(4f))
        assertTrue(detail==null||PdfDetailPolicy.valid(detail))
        assertNull(PdfDetailPolicy.plan(0,800,600,800,screen,screen,PdfViewportPolicy.Transform(3f)))
    }
}
