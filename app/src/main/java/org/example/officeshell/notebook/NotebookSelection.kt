package org.example.officeshell.notebook

import kotlin.math.abs

/** Rectangle selection of whole ink strokes. The selection owns no mutable
 * document data; movement preserves all point pressures and paint order. */
internal object NotebookSelection {
    data class Bounds(val left:Float,val top:Float,val right:Float,val bottom:Float) {
        fun contains(p:InkPoint,padding:Float=0f)=p.x>=left-padding&&p.x<=right+padding&&p.y>=top-padding&&p.y<=bottom+padding
        fun move(dx:Float,dy:Float)=Bounds(left+dx,top+dy,right+dx,bottom+dy)
        fun clampDelta(dx:Float,dy:Float):Pair<Float,Float> {
            require(dx.isFinite()&&dy.isFinite())
            return dx.coerceIn(-left,1f-right) to dy.coerceIn(-top,1f-bottom)
        }
    }
    fun rectangle(a:InkPoint,b:InkPoint)=Bounds(minOf(a.x,b.x),minOf(a.y,b.y),maxOf(a.x,b.x),maxOf(a.y,b.y))
    fun select(strokes:List<InkStroke>, a:InkPoint,b:InkPoint):Set<Int> {
        // A tap or tiny gesture is not a destructive/general selection.
        if(abs(a.x-b.x)<.005f||abs(a.y-b.y)<.005f)return emptySet()
        val area=rectangle(a,b)
        return strokes.indices.filterTo(linkedSetOf()){ i -> strokes[i].points.isNotEmpty()&&strokes[i].points.all { area.contains(it) } }
    }
    fun bounds(strokes:List<InkStroke>, selected:Set<Int>):Bounds? {
        if(selected.isEmpty()) return null
        var l=1f;var t=1f;var r=0f;var b=0f
        for(i in selected) {
            require(i in strokes.indices&&strokes[i].points.isNotEmpty())
            for(p in strokes[i].points){l=minOf(l,p.x);t=minOf(t,p.y);r=maxOf(r,p.x);b=maxOf(b,p.y)}
        }
        return Bounds(l,t,r,b)
    }
    fun move(strokes:List<InkStroke>, selected:Set<Int>, dx:Float,dy:Float):List<InkStroke> {
        val bounds=bounds(strokes,selected)?:return strokes
        val (x,y)=bounds.clampDelta(dx,dy)
        if(x==0f&&y==0f)return strokes
        return strokes.mapIndexed { i, stroke -> if(i !in selected)stroke else stroke.copy(points=stroke.points.map { p ->
            // Clamp numerical rounding only; the group delta is shared above.
            p.copy(x=(p.x+x).coerceIn(0f,1f),y=(p.y+y).coerceIn(0f,1f))
        }) }
    }
    fun remove(strokes:List<InkStroke>,selected:Set<Int>):List<InkStroke> {
        require(selected.all { it in strokes.indices })
        return if(selected.isEmpty())strokes else strokes.filterIndexed { i,_ -> i !in selected }
    }
}
