package org.example.officeshell

/** Pixel geometry of the actual described image, not of its wider centering
 * container. Fit the entire decoded image within both real available width
 * and existing height cap, rounding the unconstrained edge to a pixel. */
internal object EpubImageFitPolicy {
    data class Fit(val width:Int,val height:Int)
    fun fit(sourceWidth:Int,sourceHeight:Int,availableWidth:Int,heightCap:Int):Fit {
        require(EpubImagePolicy.validDimensions(sourceWidth,sourceHeight))
        require(availableWidth>=0&&heightCap>=0)
        if(availableWidth==0||heightCap==0)return Fit(0,0)
        fun rounded(n:Long,d:Int)=((n+d/2L)/d).toInt()
        return if(availableWidth.toLong()*sourceHeight<=heightCap.toLong()*sourceWidth){
            Fit(availableWidth,rounded(availableWidth.toLong()*sourceHeight,sourceWidth).coerceIn(1,heightCap))
        }else{
            Fit(rounded(heightCap.toLong()*sourceWidth,sourceHeight).coerceIn(1,availableWidth),heightCap)
        }
    }
}
