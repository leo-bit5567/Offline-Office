package org.example.officeshell

import kotlin.math.min
/** Pixel-space viewport math, independent of Android rendering or document content. */
internal object PdfViewportPolicy {
    enum class Fit { PAGE, WIDTH }
    data class Size(val width:Float,val height:Float){
        init{require(width.isFinite()&&height.isFinite()&&width>0&&height>0)}
    }
    data class Transform(val zoom:Float=1f,val x:Float=0f,val y:Float=0f)
    const val MIN_ZOOM=1f
    const val MAX_ZOOM=4f
    private const val MAX_BASE_AXIS=32768f
    fun fit(page:Size,viewport:Size,mode:Fit):Size {
        val requested=if(mode==Fit.WIDTH) viewport.width/page.width else min(viewport.width/page.width,viewport.height/page.height)
        // Extreme aspect-ratio pages must not overflow destination canvas dimensions.
        val scale=min(requested,MAX_BASE_AXIS/maxOf(page.width,page.height))
        return Size((page.width*scale).coerceAtLeast(0.001f),(page.height*scale).coerceAtLeast(0.001f))
    }
    fun clamp(base:Size,viewport:Size,state:Transform):Transform{
        val zoom=state.zoom.takeIf{it.isFinite()}?.coerceIn(MIN_ZOOM,MAX_ZOOM)?:1f
        val mx=((base.width*zoom-viewport.width)/2f).coerceAtLeast(0f)
        val my=((base.height*zoom-viewport.height)/2f).coerceAtLeast(0f)
        return Transform(zoom,state.x.takeIf{it.isFinite()}?.coerceIn(-mx,mx)?:0f,state.y.takeIf{it.isFinite()}?.coerceIn(-my,my)?:0f)
    }
    fun gesture(base:Size,viewport:Size,current:Transform,zoomChange:Float,panX:Float,panY:Float,pivotX:Float,pivotY:Float):Transform {
        val factor=zoomChange.takeIf{it.isFinite()&&it>0}?:1f
        val old=clamp(base,viewport,current)
        val zoom=(old.zoom*factor).coerceIn(MIN_ZOOM,MAX_ZOOM)
        val ratio=zoom/old.zoom
        return clamp(base,viewport,Transform(zoom,pivotX+(old.x-pivotX)*ratio+panX,pivotY+(old.y-pivotY)*ratio+panY))
    }
    /** Accept Unicode decimal digits, including Arabic and Persian. */
    fun parsePage(value:String,count:Int):Int?{
        if(count<=0||value.isBlank()||value.length>12)return null
        var page=0L
        for(c in value.trim()){
            val digit=Character.digit(c,10)
            if(digit<0)return null
            page=page*10+digit
            if(page>count)return null
        }
        return (page.toInt()-1).takeIf{it in 0 until count}
    }
}
