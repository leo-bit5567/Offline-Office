package org.example.officeshell

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Pure pixel geometry for a single bounded visible-region raster, never a zoomed full page. */
internal object PdfDetailPolicy {
    const val MAX_SIDE=1536
    const val MAX_PIXELS=1_572_864L // 6 MiB at ARGB_8888, independent of page dimensions.
    const val SETTLE_MS=180L

    data class Placement(val left:Int,val top:Int,val width:Int,val height:Int)
    data class Plan(val pageWidth:Int,val pageHeight:Int,val placement:Placement,
                    val left:Int,val top:Int,val width:Int,val height:Int,
                    val rasterWidth:Int,val rasterHeight:Int,
                    val scaleX:Float,val scaleY:Float,val translateX:Float,val translateY:Float)

    /** Match the fit bitmap's integer destination path exactly (including pan rounding). */
    fun placement(base:PdfViewportPolicy.Size,viewport:PdfViewportPolicy.Size,clamped:PdfViewportPolicy.Transform):Placement {
        val w=(base.width*clamped.zoom).roundToInt().coerceAtLeast(1)
        val h=(base.height*clamped.zoom).roundToInt().coerceAtLeast(1)
        return Placement(((viewport.width-w)/2f+clamped.x).roundToInt(),
                         ((viewport.height-h)/2f+clamped.y).roundToInt(),w,h)
    }

    fun plan(pageWidth:Int,pageHeight:Int,previewWidth:Int,previewHeight:Int,
             base:PdfViewportPolicy.Size,viewport:PdfViewportPolicy.Size,clamped:PdfViewportPolicy.Transform):Plan? {
        if(pageWidth<=0||pageHeight<=0||previewWidth !in 1..PdfReadPolicy.MAX_BITMAP_SIDE||
           previewHeight !in 1..PdfReadPolicy.MAX_BITMAP_SIDE||clamped.zoom<=1.05f)return null
        val dest=placement(base,viewport,clamped)
        // Reproduce the preview renderer's original centered uniform page transform;
        // then account for the (possibly independently rounded) Canvas destination axes.
        val previewScale=min(previewWidth.toFloat()/pageWidth,previewHeight.toFloat()/pageHeight)
        val mx=dest.width.toDouble()/previewWidth
        val my=dest.height.toDouble()/previewHeight
        val sx=previewScale*mx
        val sy=previewScale*my
        val ox=dest.left+(previewWidth-pageWidth*previewScale)/2.0*mx
        val oy=dest.top+(previewHeight-pageHeight*previewScale)/2.0*my
        val left=ceil(maxOf(0.0,ox)).toInt()
        val top=ceil(maxOf(0.0,oy)).toInt()
        val right=floor(min(viewport.width.toDouble(),ox+pageWidth*sx)).toInt()
        val bottom=floor(min(viewport.height.toDouble(),oy+pageHeight*sy)).toInt()
        val w=right-left
        val h=bottom-top
        if(w<=0||h<=0)return null
        val ratio=min(1.0,min(MAX_SIDE.toDouble()/w,min(MAX_SIDE.toDouble()/h,sqrt(MAX_PIXELS.toDouble()/(w.toLong()*h)))))
        val rw=floor(w*ratio).toInt().coerceAtLeast(1)
        val rh=floor(h*ratio).toInt().coerceAtLeast(1)
        if(rw !in 1..MAX_SIDE||rh !in 1..MAX_SIDE||rw.toLong()*rh>MAX_PIXELS)return null
        val rx=rw.toDouble()/w
        val ry=rh.toDouble()/h
        // Skip requests that would only resample the already sharper preview.
        if(sx*rx<=previewScale*1.05||sy*ry<=previewScale*1.05)return null
        return Plan(pageWidth,pageHeight,dest,left,top,w,h,rw,rh,
                    (sx*rx).toFloat(),(sy*ry).toFloat(),((ox-left)*rx).toFloat(),((oy-top)*ry).toFloat())
            .takeIf(::valid)
    }

    /** A tile belongs to this generation, exact drawn placement, and current viewport only. */
    fun mayDisplay(frameToken:Any,currentToken:Any,plan:Plan,placement:Placement,
                   viewportWidth:Float,viewportHeight:Float):Boolean =
        frameToken===currentToken&&plan.placement==placement&&
        plan.left.toLong()+plan.width<=viewportWidth&&plan.top.toLong()+plan.height<=viewportHeight

    /** Boundary check repeated on the rendering worker before any allocation. */
    fun valid(p:Plan):Boolean =
        p.pageWidth>0&&p.pageHeight>0&&p.left>=0&&p.top>=0&&p.width>0&&p.height>0&&
        p.rasterWidth in 1..MAX_SIDE&&p.rasterHeight in 1..MAX_SIDE&&
        p.rasterWidth.toLong()*p.rasterHeight<=MAX_PIXELS&&
        p.scaleX.isFinite()&&p.scaleX>0f&&p.scaleY.isFinite()&&p.scaleY>0f&&
        p.translateX.isFinite()&&p.translateY.isFinite()
}
