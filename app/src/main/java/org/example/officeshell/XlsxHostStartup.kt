package org.example.officeshell

/** A one-attempt startup gate. Time is supplied from the UI thread's monotonic uptime. */
internal class XlsxHostStartup(private val startedAt:Long) {
    private enum class State { WAITING, CONFIGURED, STARTED, CANCELLED }
    enum class Step { NONE, CONFIGURE, LOAD }
    private var state=State.WAITING
    val waiting get()=state==State.WAITING||state==State.CONFIGURED
    fun take(now:Long,frame:XlsxHostFrame):Step {
        if(!waiting)return Step.NONE
        if(now<startedAt||now-startedAt>=30_000L){cancel();return Step.NONE}
        if(!frame.eligible)return Step.NONE
        if(state==State.WAITING){state=State.CONFIGURED;return Step.CONFIGURE}
        state=State.STARTED
        return Step.LOAD
    }
    fun cancel(){state=State.CANCELLED}
}

/** All dimensions represent actual native measurement/layout, never requested or imposed CSS sizes. */
internal data class XlsxHostFrame(
    val attached:Boolean, val shown:Boolean, val windowVisible:Boolean,
    val preDraw:Boolean, val layoutPending:Boolean,
    val hostWidth:Int, val hostHeight:Int, val measuredWidth:Int, val measuredHeight:Int,
    val width:Int, val height:Int, val visibleWidth:Int, val visibleHeight:Int
) {
    val eligible get()=attached&&shown&&windowVisible&&preDraw&&!layoutPending&&
        width>0&&height>0&&hostWidth==width&&hostHeight==height&&
        measuredWidth==width&&measuredHeight==height&&visibleWidth==width&&visibleHeight==height
}
