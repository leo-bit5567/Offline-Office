package org.example.officeshell.notebook

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import org.example.officeshell.SafCopyGate
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

/** Conventional multipage PDF (vector ink and searchable typed notes), built and
 * independently reopened in the private cache before invoking the file picker. */
internal object NotebookPdfExport {
    private const val WIDTH = 540
    private const val HEIGHT = 720
    private const val MAX_PDF_PAGES = 300
    private const val MARGIN = 24
    private const val NOTES_TOP = 54
    private const val NOTES_BOTTOM = 688

    private class BoundedOutput(private val sink: OutputStream): OutputStream() {
        private var count = 0
        override fun write(b: Int) { reserve(1); sink.write(b) }
        override fun write(b: ByteArray, off: Int, len: Int) { reserve(len); sink.write(b,off,len) }
        override fun flush() = sink.flush()
        private fun reserve(len: Int) {
            require(len >= 0 && len <= SafCopyGate.MAX_BYTES-count) { "PDF exceeds the 16 MiB copy limit" }
            count += len
        }
    }

    fun create(book: Notebook, cacheDir: File): ByteArray {
        NotebookCodec.validate(book)
        val temp = File.createTempFile("notebook-pdf-", ".tmp", cacheDir)
        try {
            var number = 0
            val renderer = NotebookCanvasRenderer()
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 13f }
            val doc=PdfDocument()
            try {
                fun page(draw: (Canvas) -> Unit) {
                    require(number < MAX_PDF_PAGES) { "Notebook PDF needs more than $MAX_PDF_PAGES pages" }
                    val p = doc.startPage(PdfDocument.PageInfo.Builder(WIDTH,HEIGHT,++number).create())
                    try { p.canvas.drawColor(Color.WHITE); draw(p.canvas) } finally { doc.finishPage(p) }
                }
                for ((index, sheet) in book.pages.withIndex()) {
                    page { canvas ->
                        val fit = NotebookGeometry.fit(WIDTH.toDouble(),HEIGHT.toDouble()) ?: error("Invalid PDF page size")
                        renderer.paper(canvas,fit,sheet.paper,white=true)
                        val save = canvas.save()
                        try {
                            canvas.clipRect(fit.left.toFloat(),fit.top.toFloat(),fit.right.toFloat(),fit.bottom.toFloat())
                            for (stroke in sheet.strokes) renderer.stroke(canvas,fit,stroke)
                        } finally { canvas.restoreToCount(save) }
                    }
                    if (sheet.note.isEmpty()) continue
                    // Lay out the exact paragraph once using Android's Unicode shaping,
                    // then print whole lines only, including explicit blank lines.
                    val layout = StaticLayout.Builder.obtain(sheet.note,0,sheet.note.length,
                        TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.BLACK; textSize=13f },WIDTH-2*MARGIN)
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
                        .setIncludePad(true).setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE).build()
                    var line = 0
                    while (line < layout.lineCount) {
                        val top = layout.getLineTop(line)
                        var end = line+1
                        while (end < layout.lineCount && layout.getLineTop(end+1)-top <= NOTES_BOTTOM-NOTES_TOP) end++
                        val bottom = layout.getLineTop(end)
                        require(bottom-top <= NOTES_BOTTOM-NOTES_TOP) { "A note line is too tall to export" }
                        val continuation = line > 0
                        page { canvas ->
                            canvas.drawText("Page ${index+1} notes" + if (continuation) " (continued)" else "",MARGIN.toFloat(),32f,titlePaint)
                            val save=canvas.save()
                            try {
                                canvas.clipRect(MARGIN.toFloat(),NOTES_TOP.toFloat(),(WIDTH-MARGIN).toFloat(),(NOTES_TOP+bottom-top).toFloat())
                                canvas.translate(MARGIN.toFloat(),(NOTES_TOP-top).toFloat())
                                layout.draw(canvas)
                            } finally { canvas.restoreToCount(save) }
                        }
                        line=end
                    }
                }
                FileOutputStream(temp).use { file ->
                    val limited=BoundedOutput(file); doc.writeTo(limited); limited.flush(); file.fd.sync()
                }
            } finally { doc.close() }
            require(temp.length() in 1..SafCopyGate.MAX_BYTES.toLong()) { "Invalid PDF length" }
            // Native Android's read path (not the writing object) verifies the
            // independently opened PDF's page inventory and actual raster entry.
            val fd=ParcelFileDescriptor.open(temp,ParcelFileDescriptor.MODE_READ_ONLY)
            val opened=try { PdfRenderer(fd) } catch(e:Exception) { fd.close(); throw e }
            opened.use { reader ->
                require(reader.pageCount==number) { "Exported PDF page count differs" }
                for(i in 0 until number) reader.openPage(i).use { p ->
                    require(p.width==WIDTH&&p.height==HEIGHT) { "Exported PDF page size differs" }
                    if(i==0||i==number-1) {
                        val bitmap=Bitmap.createBitmap(135,180,Bitmap.Config.ARGB_8888)
                        try { p.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) } finally { bitmap.recycle() }
                    }
                }
            }
            return temp.readBytes().also { require(it.size.toLong()==temp.length()) { "PDF changed while reading" } }
        } finally { temp.delete() }
    }
}
