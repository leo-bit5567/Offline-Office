package org.example.officeshell.notebook

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path

/** Shared ink and paper appearance. Reuse the Paint/Path on every frame. */
internal class NotebookCanvasRenderer {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val path = Path()
    private val paperPath = Path()
    private var lastFit: NotebookGeometry.Fit?=null
    private var lastKind: NotebookPaper?=null
    fun paper(canvas: Canvas, fit: NotebookGeometry.Fit, kind: NotebookPaper, white: Boolean = false) {
        val l = fit.left.toFloat(); val t = fit.top.toFloat()
        val w = fit.width.toFloat(); val h = fit.height.toFloat()
        paint.style = Paint.Style.FILL; paint.color = if (white) 0xffffffff.toInt() else 0xfffaf8f3.toInt()
        canvas.drawRect(l,t,fit.right.toFloat(),fit.bottom.toFloat(),paint)
        if (kind == NotebookPaper.BLANK) return
        // Rebuild at most on paper/viewport change. Dotted paper is a single
        // cached draw call, not hundreds of new per-frame point allocations.
        if(lastFit !== fit || lastKind != kind) {
            lastFit=fit;lastKind=kind;paperPath.rewind()
            NotebookPaperGeometry.marks(kind,
                { x,y,u,v -> paperPath.moveTo(l+x*w,t+y*h);paperPath.lineTo(l+u*w,t+v*h) },
                { x,y -> paperPath.addCircle(l+x*w,t+y*h,(w*.002f).coerceAtLeast(.5f),Path.Direction.CW) })
        }
        paint.color = 0xffd6dce2.toInt(); paint.strokeWidth = (w*.0012f).coerceAtLeast(.5f)
        paint.style=if(kind==NotebookPaper.DOTS)Paint.Style.FILL else Paint.Style.STROKE
        canvas.drawPath(paperPath,paint)
    }
    fun stroke(canvas: Canvas, fit: NotebookGeometry.Fit, stroke: InkStroke) {
        val points = stroke.points; if (points.isEmpty()) return
        paint.color = stroke.color
        fun width(p: Float) = fit.strokePixels(stroke.width,p).coerceAtLeast(.5f)
        if (points.size == 1) {
            val p = points[0]; paint.style = Paint.Style.FILL
            canvas.drawCircle(fit.x(p),fit.y(p),width(p.pressure)/2,paint); return
        }
        paint.style = Paint.Style.STROKE
        // A marker gesture is drawn once (rather than alpha-blending every
        // segment into the next). Marker input deliberately has constant pressure.
        if ((stroke.color ushr 24) < 255 && points.all { it.pressure == points[0].pressure }) {
            path.rewind(); path.moveTo(fit.x(points[0]),fit.y(points[0]))
            for (i in 1 until points.size) path.lineTo(fit.x(points[i]),fit.y(points[i]))
            paint.strokeWidth = width(points[0].pressure)
            canvas.drawPath(path,paint)
        } else for (i in 1 until points.size) {
            val a=points[i-1]; val b=points[i]
            paint.strokeWidth=width((a.pressure+b.pressure)/2)
            canvas.drawLine(fit.x(a),fit.y(a),fit.x(b),fit.y(b),paint)
        }
    }
}
