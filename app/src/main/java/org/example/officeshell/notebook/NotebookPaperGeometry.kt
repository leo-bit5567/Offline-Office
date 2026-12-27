package org.example.officeshell.notebook

/** Fixed, allocation-free normalized paper geometry shared by the canvas and export. */
internal object NotebookPaperGeometry {
    private const val COLUMNS = 24
    private const val ROWS = 32
    fun marks(paper: NotebookPaper, line: (Float, Float, Float, Float) -> Unit, dot: (Float, Float) -> Unit) {
        when (paper) {
            NotebookPaper.BLANK -> Unit
            NotebookPaper.RULED -> for (row in 2 until ROWS step 2) line(.04f, row.toFloat()/ROWS, .96f, row.toFloat()/ROWS)
            NotebookPaper.GRID -> {
                for (i in 1 until COLUMNS) line(i.toFloat()/COLUMNS, 0f, i.toFloat()/COLUMNS, 1f)
                for (i in 1 until ROWS) line(0f, i.toFloat()/ROWS, 1f, i.toFloat()/ROWS)
            }
            NotebookPaper.DOTS -> for (y in 1 until ROWS) for (x in 1 until COLUMNS)
                dot(x.toFloat()/COLUMNS, y.toFloat()/ROWS)
        }
    }
}
