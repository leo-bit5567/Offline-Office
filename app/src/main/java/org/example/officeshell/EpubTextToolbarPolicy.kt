package org.example.officeshell

/** Only the Replace text authoring command row. Width is the real pane's
 * available dp, not physical screen width. Larger text or constrained pane
 * width gets two full-width controls rather than clipped action labels. */
internal object EpubTextToolbarPolicy {
    fun inlineActions(widthDp: Float, fontScale: Float): Boolean {
        require(widthDp.isFinite() && widthDp >= 0f && fontScale.isFinite() && fontScale > 0f)
        return widthDp >= 336f && fontScale < 1.30f
    }
}
