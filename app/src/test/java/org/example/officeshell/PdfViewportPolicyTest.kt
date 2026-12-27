package org.example.officeshell

import org.junit.Assert.*
import org.junit.Test

class PdfViewportPolicyTest {
    private val page=PdfViewportPolicy.Size(612f,792f)
    private val tall=PdfViewportPolicy.Size(360f,300f)
    @Test fun widthFitFillsViewportAndPansLongPage(){
        val base=PdfViewportPolicy.fit(page,tall,PdfViewportPolicy.Fit.WIDTH)
        assertEquals(360f,base.width,0.01f)
        assertEquals(792f/612f,base.height/base.width,0.001f)
        val p=PdfViewportPolicy.clamp(base,tall,PdfViewportPolicy.Transform(1f,88f,999f))
        assertEquals(0f,p.x,0.01f)
        assertEquals((base.height-tall.height)/2f,p.y,0.01f)
    }
    @Test fun fitPageNeverCropsUnzoomedLandscapeOrPortrait(){
        for(view in listOf(tall,PdfViewportPolicy.Size(800f,360f),PdfViewportPolicy.Size(300f,1000f))){
            val fit=PdfViewportPolicy.fit(page,view,PdfViewportPolicy.Fit.PAGE)
            assertTrue(fit.width<=view.width+0.01f && fit.height<=view.height+0.01f)
            assertEquals(page.width/page.height,fit.width/fit.height,0.001f)
        }
    }
    @Test fun pinchAnchorsAndNeverPansPastPage(){
        val view=PdfViewportPolicy.Size(400f,400f)
        val base=PdfViewportPolicy.Size(400f,400f)
        val zoom=PdfViewportPolicy.gesture(base,view,PdfViewportPolicy.Transform(),2f,0f,0f,50f,-30f)
        assertEquals(2f,zoom.zoom,0.01f)
        assertEquals(-50f,zoom.x,0.01f);assertEquals(30f,zoom.y,0.01f)
        val bounded=PdfViewportPolicy.gesture(base,view,zoom,100f,10000f,-10000f,0f,0f)
        assertEquals(4f,bounded.zoom,0.01f);assertEquals(600f,bounded.x,0.01f);assertEquals(-600f,bounded.y,0.01f)
    }
    @Test fun resizeClampsWithoutResettingZoom(){
        val old=PdfViewportPolicy.Transform(2f,1000f,-1000f)
        val new=PdfViewportPolicy.clamp(PdfViewportPolicy.Size(450f,600f),PdfViewportPolicy.Size(450f,720f),old)
        assertEquals(2f,new.zoom,0.01f);assertEquals(225f,new.x,0.01f);assertEquals(-240f,new.y,0.01f)
    }
    @Test fun extremeAspectRatioKeepsCanvasGeometryBounded(){
        val fit=PdfViewportPolicy.fit(PdfViewportPolicy.Size(1f,Int.MAX_VALUE.toFloat()),PdfViewportPolicy.Size(1000f,2000f),PdfViewportPolicy.Fit.WIDTH)
        assertTrue(fit.height<=32768f)
        assertTrue(fit.width>0f&&fit.width.isFinite())
    }
    @Test fun jumpSupportsArabicDigitsAndBounds(){
        assertEquals(76,PdfViewportPolicy.parsePage("٧٧",77))
        assertEquals(76,PdfViewportPolicy.parsePage("۷۷",77))
        assertEquals(0,PdfViewportPolicy.parsePage(" 1 ",77))
        for(value in listOf("","0","78","-1","1/2","a","999999999999","1 1")) assertNull(PdfViewportPolicy.parsePage(value,77))
    }
}
