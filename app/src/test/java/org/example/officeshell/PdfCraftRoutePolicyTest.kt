package org.example.officeshell

import org.junit.Assert.*
import org.junit.Test

class PdfCraftRoutePolicyTest {
    @Test fun onlyNeverReadyPristineFailureCanAutoFallback(){
        assertTrue(PdfCraftRoutePolicy.automaticFallback(true,false,false,false,false))
        assertFalse(PdfCraftRoutePolicy.automaticFallback(false,false,false,false,false))
        assertFalse(PdfCraftRoutePolicy.automaticFallback(true,true,false,false,false))
        assertFalse(PdfCraftRoutePolicy.automaticFallback(true,false,true,false,false))
        assertFalse(PdfCraftRoutePolicy.automaticFallback(true,false,false,true,false))
        assertFalse(PdfCraftRoutePolicy.automaticFallback(true,false,false,false,true))
    }
    @Test fun manualOriginalSwitchRequiresWarningAfterEditOrDraft(){
        assertFalse(PdfCraftRoutePolicy.warnBeforeNative(false,false))
        assertTrue(PdfCraftRoutePolicy.warnBeforeNative(true,false))
        assertTrue(PdfCraftRoutePolicy.warnBeforeNative(false,true))
    }
    @Test fun retryRequiresSameOwnerAndRevisionAndFreshWebConfirmationIfLive(){
        assertTrue(PdfCraftRoutePolicy.canRetryVerified(true,3,3,true,false))
        assertTrue(PdfCraftRoutePolicy.canRetryVerified(true,3,3,false,true))
        assertFalse(PdfCraftRoutePolicy.canRetryVerified(false,3,3,true,false))
        assertFalse(PdfCraftRoutePolicy.canRetryVerified(true,3,4,true,false))
        assertFalse(PdfCraftRoutePolicy.canRetryVerified(true,3,3,true,true))
    }
    @Test fun confirmationIsExactlyOnceAndFailureCannotBecomeSuccess(){
        val values=mutableListOf<Boolean>()
        val cancelled=PdfCraftSaveConfirmation{values.add(it)}
        cancelled.finish(false);cancelled.finish(true)
        assertEquals(listOf(false),values)
        val verified=PdfCraftSaveConfirmation{values.add(it)}
        verified.finish(true);verified.finish(false)
        assertEquals(listOf(false,true),values)
    }
}
