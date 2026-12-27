package org.example.officeshell

import java.util.concurrent.atomic.AtomicBoolean

/** The bridge confirmation acknowledges external SAF success, not merely an export. */
internal class PdfCraftSaveConfirmation(private val callback:(Boolean)->Unit) {
    private val done=AtomicBoolean(false)
    fun finish(verified:Boolean){
        if(done.compareAndSet(false,true))runCatching{callback(verified)}
    }
}
internal object PdfCraftRoutePolicy {
    /** A failed renderer must never silently discard a visible or altered editor. */
    fun automaticFallback(failed:Boolean,everReady:Boolean,dirty:Boolean,everEdited:Boolean,awaitingSave:Boolean):Boolean=
        failed&&!everReady&&!dirty&&!everEdited&&!awaitingSave
    fun warnBeforeNative(everEdited:Boolean,hasDraft:Boolean)=everEdited||hasDraft
    /** A failed external copy can retry exact verified bytes only if its
     * owner and revision still match. A live Craft controller must re-export
     * to receive a fresh native confirmation for the current web revision. */
    fun canRetryVerified(ownerMatches:Boolean,snapshotRevision:Long,currentRevision:Long,craft:Boolean,craftReady:Boolean)=
        ownerMatches&&snapshotRevision==currentRevision&&(!craft||!craftReady)
}
