package org.example.officeshell.notebook

import android.content.Context
import android.graphics.Canvas
import android.graphics.RenderNode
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
    var highlighting=false
    var selecting=false
    var onSelection:(Set<Int>)->Unit={}
    var onMoveSelection:(Set<Int>,Float,Float)->Unit={_,_,_->}
    private var selected=emptySet<Int>()
    private var selectedBounds:NotebookSelection.Bounds?=null
    private val selectionPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=0xff1264bc.toInt();style=Paint.Style.STROKE}
    var fingerInk=true
    var onStroke:(InkStroke)->Unit={}
    var onErase:(List<InkPoint>)->Unit={}
    var onFailure:(String)->Unit={}
    private val renderer=NotebookCanvasRenderer()
    // Only the active visible page has a display list. Record it on committed
    // edits/viewport changes, not on each MotionEvent. No full-screen bitmap
    // allocation, and software canvases or exceptionally dense pages use
    // the existing direct drawing path.
    private val committedInk=RenderNode("NotebookCommittedPage")
    private var committedDirty=true
    private var cacheable=true
    private var active=-1
    private var activePoints=ArrayList<InkPoint>()
    private var activePen=pen
    private var activeWidth=penWidth
    private var activeEraser=false
    private var activeHighlighter=false
    private var activeSelection=false
    private var activeMove=false
    private var activeSelected=emptySet<Int>()

    fun updatePage(id:Int,value:NotebookPage){
        if(pageId!=id||pageSnapshot!==value){
            cancelGesture();pageId=id;pageSnapshot=value;strokes=value.strokes
            selected=emptySet();selectedBounds=null
            cacheable=strokes.sumOf { it.points.size.toLong() }<=50_000
            committedDirty=true;committedInk.discardDisplayList();invalidate()
        }
    }
    fun updateSelection(value:Set<Int>){
        if(selected!=value){cancelGesture();selected=value;selectedBounds=NotebookSelection.bounds(strokes,value);invalidate()}
    }
    fun setInputEnabled(ready:Boolean){
        if(!ready)cancelGesture()
        isEnabled=ready
    }
    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int){
        super.onSizeChanged(w,h,oldw,oldh)
        if(w!=oldw||h!=oldh){cancelGesture();committedDirty=true;committedInk.discardDisplayList()}
        if(w>0&&h>0)committedInk.setPosition(0,0,w,h)
        fit=NotebookGeometry.fit(w.toDouble(),h.toDouble())
    }
    override fun onDetachedFromWindow(){cancelGesture();committedDirty=true;committedInk.discardDisplayList();super.onDetachedFromWindow()}
    private fun cancelGesture(){
        if(active>=0){active=-1;activePoints.clear();parent?.requestDisallowInterceptTouchEvent(false);invalidate()}
    }
    private fun start(e:MotionEvent,index:Int):Boolean {
        val tool=e.getToolType(index)
        if(!fingerInk&&tool!=MotionEvent.TOOL_TYPE_STYLUS&&tool!=MotionEvent.TOOL_TYPE_ERASER)return false
        val point=fit?.point(e.getX(index),e.getY(index),e.getPressure(index))?:return false
        active=e.getPointerId(index);activePoints=ArrayList()
        activeEraser=erasing||tool==MotionEvent.TOOL_TYPE_ERASER
        activeSelection=selecting&&!activeEraser
        activeMove=activeSelection&&(selectedBounds?.contains(point,.01f)==true)
        activeSelected=if(activeMove)selected else emptySet()
        activeHighlighter=highlighting&&!activeEraser&&!activeSelection
        activePen=if(activeHighlighter) (pen and 0x00ffffff) or 0x66000000 else pen
        activeWidth=if(activeHighlighter) .026f else penWidth
        activePoints.add(if(activeHighlighter) point.copy(pressure=1f) else point)
        parent?.requestDisallowInterceptTouchEvent(true);invalidate()
        return true
    }
    private fun append(p:InkPoint):Boolean{
        if(activePoints.lastOrNull()==p)return true
        // Rectangle gestures need only the first and most recent samples.
        if(activeSelection&&activePoints.size==2){activePoints[1]=p;return true}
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
        if(activeEraser)onErase(result)
        else if(activeSelection) {
            val first=result.first();val last=result.last()
            if(activeMove)onMoveSelection(activeSelected,last.x-first.x,last.y-first.y)
            else onSelection(NotebookSelection.select(strokes,first,last))
        } else onStroke(InkStroke(activePen,activeWidth,result))
    }
    private fun sample(x:Float,y:Float,pressure:Float):Boolean{
        if(active<0)return false
        val page=fit?:run{cancelGesture();return false}
        val point=page.point(x,y,pressure)
        if(point!=null)return append(if(activeHighlighter)point.copy(pressure=1f) else point)
        // Finish once at the first paper edge. Never clamp successive samples
        // along the gutter or connect a later re-entry across outside paper.
        val last=activePoints.lastOrNull()?:run{cancelGesture();return false}
        val edge=page.clipEnd(last,x,y,pressure)?:run{cancelGesture();return false}
        if(append(if(activeHighlighter)edge.copy(pressure=1f) else edge))finish()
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
    override fun onDraw(canvas:Canvas){
        canvas.drawColor(0xffe6eaf0.toInt())
        val page=fit?:return
        val save=canvas.save()
        canvas.clipRect(page.left.toFloat(),page.top.toFloat(),page.right.toFloat(),page.bottom.toFloat())
        fun committed(target:Canvas) {
            renderer.paper(target,page,pageSnapshot?.paper ?: NotebookPaper.BLANK)
            for(s in strokes)renderer.stroke(target,page,s)
        }
        if(canvas.isHardwareAccelerated&&cacheable&&width>0&&height>0) {
            if(committedDirty||!committedInk.hasDisplayList()) {
                val recording=committedInk.beginRecording()
                try { committed(recording) } finally { committedInk.endRecording() }
                committedDirty=false
            }
            canvas.drawRenderNode(committedInk)
        }else committed(canvas)
        if(active>=0&&!activeEraser&&!activeSelection&&activePoints.isNotEmpty())renderer.stroke(canvas,page,InkStroke(activePen,activeWidth,activePoints))
        if(selecting) {
            var box=selectedBounds
            if(active>=0&&activeSelection&&activePoints.isNotEmpty()) {
                val first=activePoints.first(); val last=activePoints.last()
                box=if(activeMove&&box!=null) {
                    val(dx,dy)=box.clampDelta(last.x-first.x,last.y-first.y);box.move(dx,dy)
                } else NotebookSelection.rectangle(first,last)
            }
            box?.let {
                selectionPaint.strokeWidth=(page.width*.004).toFloat().coerceAtLeast(1f)
                val l=(it.left-.006f).coerceAtLeast(0f);val r=(it.right+.006f).coerceAtMost(1f)
                val t=(it.top-.006f).coerceAtLeast(0f);val b=(it.bottom+.006f).coerceAtMost(1f)
                canvas.drawRect(page.x(InkPoint(l,t,1f)),page.y(InkPoint(l,t,1f)),page.x(InkPoint(r,b,1f)),page.y(InkPoint(r,b,1f)),selectionPaint)
            }
        }
        canvas.restoreToCount(save)
    }
}
