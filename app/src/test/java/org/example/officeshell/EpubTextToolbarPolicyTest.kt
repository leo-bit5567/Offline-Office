package org.example.officeshell

import org.junit.Assert.*
import org.junit.Test

class EpubTextToolbarPolicyTest {
    @Test fun normalPaneKeepsReplaceTextCommandsTogether() {
        assertTrue(EpubTextToolbarPolicy.inlineActions(343.6f,1f))
        assertTrue(EpubTextToolbarPolicy.inlineActions(336f,1.29f))
        assertTrue(EpubTextToolbarPolicy.inlineActions(720f,1f))
    }
    @Test fun constrainedOrLargeTextPaneUsesFullWidthStackedControls() {
        assertFalse(EpubTextToolbarPolicy.inlineActions(335.9f,1f))
        assertFalse(EpubTextToolbarPolicy.inlineActions(320f,1f))
        assertFalse(EpubTextToolbarPolicy.inlineActions(0f,1f))
        assertFalse(EpubTextToolbarPolicy.inlineActions(343.6f,1.30f))
        assertFalse(EpubTextToolbarPolicy.inlineActions(900f,2f))
    }
    @Test fun invalidLayoutInputRefused() {
        assertThrows(IllegalArgumentException::class.java){EpubTextToolbarPolicy.inlineActions(Float.NaN,1f)}
        assertThrows(IllegalArgumentException::class.java){EpubTextToolbarPolicy.inlineActions(-1f,1f)}
        assertThrows(IllegalArgumentException::class.java){EpubTextToolbarPolicy.inlineActions(360f,0f)}
        assertThrows(IllegalArgumentException::class.java){EpubTextToolbarPolicy.inlineActions(360f,Float.POSITIVE_INFINITY)}
    }
}
