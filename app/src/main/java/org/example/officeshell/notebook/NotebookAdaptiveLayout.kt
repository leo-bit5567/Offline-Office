package org.example.officeshell.notebook

/** The available editor window, after system-bar and IME insets, measured in dp.
 * No device/orientation assumptions: a bounded wide, short window can place its controls
 * beside the paper. The rail is at the layout start, independent of text direction. */
internal object NotebookAdaptiveLayout {
    const val PADDING_DP=12f
    const val GAP_DP=12f
    const val MIN_WIDTH_DP=560f
    const val MAX_HEIGHT_DP=480f
    const val MAX_RAIL_DP=300f
    const val RAIL_FRACTION=.45f

    data class SideRail(val widthDp:Float,val paperSlotWidthDp:Float,val paperSlotHeightDp:Float) {
        // Do not give a nearly hidden canvas touch ownership when the IME consumes
        // its usable space. Notes remain editable in the real measured slot.
        val inkUsable:Boolean
            get()=minOf(paperSlotWidthDp,paperSlotHeightDp*NotebookGeometry.ASPECT)>=48f
    }

    fun sideRail(widthDp:Float,heightDp:Float):SideRail? {
        if(!widthDp.isFinite()||!heightDp.isFinite()||widthDp<MIN_WIDTH_DP||heightDp<0f||heightDp>MAX_HEIGHT_DP)
            return null
        val contentWidth=(widthDp-2*PADDING_DP).coerceAtLeast(0f)
        val contentHeight=(heightDp-2*PADDING_DP).coerceAtLeast(0f)
        val rail=minOf(MAX_RAIL_DP,contentWidth*RAIL_FRACTION)
        return SideRail(rail,(contentWidth-rail-GAP_DP).coerceAtLeast(0f),contentHeight)
    }
}
