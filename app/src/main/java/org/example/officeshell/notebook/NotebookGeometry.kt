package org.example.officeshell.notebook

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** ONB1 normalized coordinates are unchanged. The logical paper is now
 * a canonical 3:4 portrait rectangle: legacy viewport aspect was never stored. */
internal object NotebookGeometry {
    const val ASPECT = .75f
    private const val LOGICAL_HEIGHT = 4.0 / 3.0
    private const val ERASER_RADIUS = .04 // fraction of the logical shorter side
    private const val MAX_STROKE_HALF_WIDTH = .050001
    private const val CELL = .10
    private const val COLS = 10
    private const val ROWS = 14
    private const val MAX_WORK = 1_000_000
    private const val MAX_INDEX_ENTRIES = 200_000
    private data class Point(val x: Double,val y: Double)
    private data class Segment(val a: Point,val b: Point)
    private fun valid(p:InkPoint)=p.x.isFinite()&&p.y.isFinite()&&p.pressure.isFinite()&&
        p.x in 0f..1f&&p.y in 0f..1f&&p.pressure in 0f..1f
    private fun logical(p:InkPoint)=Point(p.x.toDouble(),p.y.toDouble()*LOGICAL_HEIGHT)
    private fun pressure(p:Float)=if(p.isFinite())p.coerceIn(0f,1f) else .5f

    class Fit internal constructor(val left:Double,val top:Double,val width:Double,val height:Double) {
        val right get()=left+width
        val bottom get()=top+height
        // Android Canvas and MotionEvent coordinates are floats. Use the
        // exact rounded drawn edges for both mapping directions.
        private val l get()=left.toFloat().toDouble()
        private val t get()=top.toFloat().toDouble()
        private val r get()=right.toFloat().toDouble()
        private val b get()=bottom.toFloat().toDouble()
        fun x(p:InkPoint)=(l+p.x*(r-l)).toFloat()
        fun y(p:InkPoint)=(t+p.y*(b-t)).toFloat()
        fun strokePixels(widthFraction:Float,pressure:Float)=(width*strokeWidth(widthFraction,pressure)).toFloat()
        /** Gutter input is not clamped or accepted as a new point. */
        fun point(x:Float,y:Float,pressure:Float):InkPoint? {
            if(!x.isFinite()||!y.isFinite()||x<l||x>r||y<t||y>b||r<=l||b<=t)return null
            return InkPoint(((x-l)/(r-l)).toFloat().coerceIn(0f,1f),((y-t)/(b-t)).toFloat().coerceIn(0f,1f),NotebookGeometry.pressure(pressure))
        }
        /** A segment starting on paper may terminate at its first edge.
         * Do not synthesize a path along the gutter or resume on re-entry. */
        fun clipEnd(last:InkPoint,x:Float,y:Float,pressure:Float):InkPoint? {
            require(valid(last))
            if(!x.isFinite()||!y.isFinite()||r<=l||b<=t)return null
            point(x,y,pressure)?.let{return it}
            val tx=(x-l)/(r-l);val ty=(y-t)/(b-t)
            val dx=tx-last.x;val dy=ty-last.y
            var t=1.0
            if(dx>0&&tx>1)t=min(t,(1-last.x)/dx)
            if(dx<0&&tx<0)t=min(t,-last.x/dx)
            if(dy>0&&ty>1)t=min(t,(1-last.y)/dy)
            if(dy<0&&ty<0)t=min(t,-last.y/dy)
            if(!t.isFinite()||t !in 0.0..1.0)return null
            return InkPoint((last.x+dx*t).toFloat().coerceIn(0f,1f),(last.y+dy*t).toFloat().coerceIn(0f,1f),
                (last.pressure+(NotebookGeometry.pressure(pressure)-last.pressure)*t).toFloat().coerceIn(0f,1f))
        }
    }
    fun fit(width:Double,height:Double):Fit? {
        if(!width.isFinite()||!height.isFinite()||width<=0||height<=0||width>1_000_000||height>1_000_000)return null
        val w=min(width,height*ASPECT);val h=w/ASPECT
        if(w<=0||h<=0)return null
        return Fit((width-w)/2,(height-h)/2,w,h)
    }
    // One shared pressure law for drawing and logical eraser capsule radius.
    private fun strokeWidth(width:Float,pressure:Float)=width.toDouble()*(.35+.65*pressure)

    private fun cross(a:Point,b:Point,c:Point)=(b.x-a.x)*(c.y-a.y)-(b.y-a.y)*(c.x-a.x)
    private fun within(p:Point,s:Segment)=p.x>=min(s.a.x,s.b.x)&&p.x<=max(s.a.x,s.b.x)&&
        p.y>=min(s.a.y,s.b.y)&&p.y<=max(s.a.y,s.b.y)
    private fun intersects(a:Segment,b:Segment):Boolean {
        val x=cross(a.a,a.b,b.a);val y=cross(a.a,a.b,b.b)
        val u=cross(b.a,b.b,a.a);val v=cross(b.a,b.b,a.b)
        if ((x>0&&y<0||x<0&&y>0)&&(u>0&&v<0||u<0&&v>0))return true
        return (x==0.0&&within(b.a,a))||(y==0.0&&within(b.b,a))||
            (u==0.0&&within(a.a,b))||(v==0.0&&within(a.b,b))
    }
    private fun pointDistance(p:Point,s:Segment):Double {
        val dx=s.b.x-s.a.x;val dy=s.b.y-s.a.y
        val length=dx*dx+dy*dy
        val t=if(length==0.0)0.0 else (((p.x-s.a.x)*dx+(p.y-s.a.y)*dy)/length).coerceIn(0.0,1.0)
        val x=p.x-(s.a.x+t*dx);val y=p.y-(s.a.y+t*dy)
        return x*x+y*y
    }
    private fun distance(a:Segment,b:Segment):Double {
        if(intersects(a,b))return 0.0
        return min(min(pointDistance(a.a,b),pointDistance(a.b,b)),min(pointDistance(b.a,a),pointDistance(b.b,a)))
    }
    private class Budget {
        var work=0
        fun step(){require(++work<=MAX_WORK){"Eraser gesture too complex; use a shorter gesture."}}
    }
    private fun cell(value:Double,maxCell:Int)=floor(value/CELL).toInt().coerceIn(0,maxCell-1)
    private inline fun cells(s:Segment,pad:Double,block:(Int)->Unit) {
        val x0=cell(min(s.a.x,s.b.x)-pad,COLS);val x1=cell(max(s.a.x,s.b.x)+pad,COLS)
        val y0=cell(min(s.a.y,s.b.y)-pad,ROWS);val y1=cell(max(s.a.y,s.b.y)+pad,ROWS)
        for(y in y0..y1)for(x in x0..x1)block(y*COLS+x)
    }

    /** Remove whole intersected strokes (not partial trimming) in original
     * paint order. Grid indexing and a global deterministic work limit prevent
     * a dense gesture from turning into unbounded pairwise comparisons.
     * Nothing is mutated or returned on refusal. */
    fun erase(strokes:List<InkStroke>,gesture:List<InkPoint>):List<InkStroke> {
        require(gesture.size in 1..NotebookCodec.MAX_STROKE_POINTS&&gesture.all(::valid)){"Invalid eraser gesture"}
        require(strokes.size<=NotebookCodec.MAX_STROKES)
        var points=0
        for(s in strokes){
            require(s.width.isFinite()&&s.width in .0005f.. .1f&&s.points.size in 1..NotebookCodec.MAX_STROKE_POINTS)
            points+=s.points.size;require(points<=NotebookCodec.MAX_POINTS&&s.points.all(::valid))
        }
        if(strokes.isEmpty())return strokes
        val budget=Budget()
        val path=if(gesture.size==1){val p=logical(gesture[0]);listOf(Segment(p,p))}
            else List(gesture.size-1){i->Segment(logical(gesture[i]),logical(gesture[i+1]))}
        val grid=Array(COLS*ROWS){ArrayList<Int>()}
        var entries=0
        for(i in path.indices)cells(path[i],ERASER_RADIUS+MAX_STROKE_HALF_WIDTH){cell->
            budget.step();require(++entries<=MAX_INDEX_ENTRIES){"Eraser gesture too complex; use a shorter gesture."}
            grid[cell].add(i)
        }
        val seen=IntArray(path.size);var stamp=0
        fun hit(segment:Segment,halfWidth:Double):Boolean {
            stamp++;val radius=ERASER_RADIUS+halfWidth;val threshold=radius*radius
            cells(segment,0.0){cell->
                budget.step()
                for(i in grid[cell]){
                    budget.step()
                    if(seen[i]!=stamp){seen[i]=stamp;if(distance(segment,path[i])<=threshold)return true}
                }
            }
            return false
        }
        val kept=ArrayList<InkStroke>(strokes.size)
        for(s in strokes){
            val p=s.points
            var found=false
            if(p.size==1){
                val q=logical(p[0])
                found=hit(Segment(q,q),strokeWidth(s.width,p[0].pressure)/2)
            }else for(i in 1 until p.size){
                val a=p[i-1];val b=p[i]
                if(hit(Segment(logical(a),logical(b)),strokeWidth(s.width,(a.pressure+b.pressure)/2)/2)){found=true;break}
            }
            if(!found)kept.add(s)
        }
        return if(kept.size==strokes.size)strokes else kept
    }
}
