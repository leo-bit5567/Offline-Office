package org.example.officeshell

/** Layout decisions independent of Android; widths in dp, not pixels. */
object OfficeLayoutPolicy {
    const val EDITOR_CHROME_MAX_WIDTH=1200f
    /** Reading and library chrome stay comfortable on wide tablets/landscape.
     * Actual editor/canvas width is deliberately not restricted here. */
    fun libraryMaxWidth(settings:Boolean):Float=if(settings)760f else 1024f

    data class Layout(val expanded:Boolean,val formatColumns:Int,val stackActions:Boolean,val compactToolbar:Boolean)
    fun choose(widthDp:Float,fontScale:Float):Layout {
        require(widthDp.isFinite()&&widthDp>0f&&fontScale.isFinite()&&fontScale>0f)
        val large=fontScale>=1.30f
        val expanded=widthDp>=720f && (!large || widthDp>=900f)
        val columns=when{
            widthDp<320f || (large&&widthDp<620f)->1
            expanded&&widthDp>=1000f&&!large->3
            else->2
        }
        return Layout(expanded,columns,widthDp<340f || large&&widthDp<900f,widthDp>=680f&&!large)
    }
}
