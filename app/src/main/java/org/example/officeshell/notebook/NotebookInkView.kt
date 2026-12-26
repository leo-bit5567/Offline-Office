package org.example.officeshell.notebook

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import org.example.officeshell.R

/** One pointer owns one gesture on a single immutable page/viewport.
 * Gutter input cannot become a stroke; resizing or page replacement cancels it. */
internal class InkView(context: Context):View(context) {
    init { id=R.id.notebook_ink_canvas }
    private var strokes:List<InkStroke> = emptyList()
    private var pageId = -1
    private var pageSnapshot:NotebookPage? = null
    private var fit:NotebookGeometry.Fit? = null
    var pen=0xff172335.toInt()
    var penWidth=.006f
    var erasing=false
    var fingerInk=true
    var onStroke:(InkStroke)->Unit={}
    var onErase:(List<InkPoint>)->Unit={}
    var onFailure:(String)->Unit={}
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND}
    private var active=-1
    private var activePoints=ArrayList<InkPoint>()
    private var activePen=pen
    private var activeWidth=penWidth
    private var activeEraser=false

    fun updatePage(id:Int,value:NotebookPage){
        if(pageId!=id||pageSnapshot!==value){cancelGesture();pageId=id;pageSnapshot=value;strokes=value.strokes;invalidate()}
    }
    fun setInputEnabled(ready:Boolean){
        if(!ready)cancelGesture()
        isEnabled=ready
    }
    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int){
        super.onSizeChanged(w,h,oldw,oldh)
        if(w!=oldw||h!=oldh)cancelGesture()
        fit=NotebookGeometry.fit(w.toDouble(),h.toDouble())
    }
    override fun onDetachedFromWindow(){cancelGesture();super.onDetachedFromWindow()}
    private fun cancelGesture(){
        if(active>=0){active=-1;activePoints.clear();parent?.requestDisallowInterceptTouchEvent(false);invalidate()}
    }
    private fun start(e:MotionEvent,index:Int):Boolean {
        val tool=e.getToolType(index)
        if(!fingerInk&&tool!=MotionEvent.TOOL_TYPE_STYLUS&&tool!=MotionEvent.TOOL_TYPE_ERASER)return false
        val point=fit?.point(e.getX(index),e.getY(index),e.getPressure(index))?:return false
        active=e.getPointerId(index);activePoints=ArrayList()
        activePen=pen;activeWidth=penWidth;activeEraser=erasing||tool==MotionEvent.TOOL_TYPE_ERASER
        activePoints.add(point)
        parent?.requestDisallowInterceptTouchEvent(true);invalidate()
        return true
    }
    private fun append(p:InkPoint):Boolean{
        if(activePoints.lastOrNull()==p)return true
        if(activePoints.size>=NotebookCodec.MAX_STROKE_POINTS){
            cancelGesture();onFailure("Gesture too long; use a shorter stroke.");return false
        }
        activePoints.add(p);return true
    }
    private fun finish(){
        if(active<0)return
        val result=activePoints.toList()
        active=-1;activePoints.clear();parent?.requestDisallowInterceptTouchEvent(false);invalidate()
        if(result.isEmpty())return
        if(activeEraser)onErase(result) else onStroke(InkStroke(activePen,activeWidth,result))
    }
    private fun sample(x:Float,y:Float,pressure:Float):Boolean{
        if(active<0)return false
        val page=fit?:run{cancelGesture();return false}
        val point=page.point(x,y,pressure)
        if(point!=null)return append(point)
        // Finish once at the first paper edge. Never clamp successive samples
        // along the gutter or connect a later re-entry across outside paper.
        val last=activePoints.lastOrNull()?:run{cancelGesture();return false}
        val edge=page.clipEnd(last,x,y,pressure)?:run{cancelGesture();return false}
        if(append(edge))finish()
        return false
    }
    override fun onTouchEvent(event:MotionEvent):Boolean{
        if(!isEnabled){cancelGesture();return false}
        when(event.actionMasked){
            MotionEvent.ACTION_DOWN->{cancelGesture();if(!start(event,0))return false}
            MotionEvent.ACTION_POINTER_DOWN->{
                val i=event.actionIndex
                if(event.getToolType(i)==MotionEvent.TOOL_TYPE_STYLUS&&
                    event.findPointerIndex(active).let{it>=0&&event.getToolType(it)==MotionEvent.TOOL_TYPE_FINGER}){
                    cancelGesture();start(event,i)
                }
            }
            MotionEvent.ACTION_MOVE->{
                if(active<0)return true
                val i=event.findPointerIndex(active);if(i<0){cancelGesture();return true}
                for(h in 0 until event.historySize)
                    if(!sample(event.getHistoricalX(i,h),event.getHistoricalY(i,h),event.getHistoricalPressure(i,h)))return true
                sample(event.getX(i),event.getY(i),event.getPressure(i));invalidate()
            }
            MotionEvent.ACTION_UP,MotionEvent.ACTION_POINTER_UP->{
                val i=event.actionIndex
                if(event.getPointerId(i)==active){
                    // Include any batched history on terminal events as well.
                    for(h in 0 until event.historySize)
                        if(!sample(event.getHistoricalX(i,h),event.getHistoricalY(i,h),event.getHistoricalPressure(i,h)))return true
                    if(sample(event.getX(i),event.getY(i),event.getPressure(i))){finish();performClick()}
                }
            }
            MotionEvent.ACTION_CANCEL->cancelGesture()
        }
        return true
    }
    override fun performClick():Boolean{super.performClick();return true}
    private fun render(canvas:Canvas,page:NotebookGeometry.Fit,stroke:InkStroke){
        val points=stroke.points;if(points.isEmpty())return
        paint.color=stroke.color
        fun w(p:Float)=page.strokePixels(stroke.width,p).coerceAtLeast(.5f)
        if(points.size==1){
            val p=points[0];paint.style=Paint.Style.FILL;canvas.drawCircle(page.x(p),page.y(p),w(p.pressure)/2,paint);return
        }
        paint.style=Paint.Style.STROKE
        for(i in 1 until points.size){
            val a=points[i-1];val b=points[i];paint.strokeWidth=w((a.pressure+b.pressure)/2)
            canvas.drawLine(page.x(a),page.y(a),page.x(b),page.y(b),paint)
        }
    }
    override fun onDraw(canvas:Canvas){
        canvas.drawColor(0xffe6eaf0.toInt())
        val page=fit?:return
        val save=canvas.save()
        canvas.clipRect(page.left.toFloat(),page.top.toFloat(),page.right.toFloat(),page.bottom.toFloat())
        canvas.drawColor(0xfffaf8f3.toInt())
        for(s in strokes)render(canvas,page,s)
        if(active>=0&&!activeEraser&&activePoints.isNotEmpty())render(canvas,page,InkStroke(activePen,activeWidth,activePoints))
        canvas.restoreToCount(save)
    }
}
