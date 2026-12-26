package org.example.officeshell

/** A readiness hint is not an opened document. Late messages cannot reopen a closed or failed session. */
enum class WebEditorPhase { LOADING_MODULE, OPENING_DOCUMENT, WAITING_FOR_SURFACE, READY, FAILED, CLOSED }
// The true path is the pre-existing first-primary readiness predicate. Only
// false replies carry finite observations; no DOM content, size or coordinate.
internal const val XLSX_SURFACE_PROBE = "(function(){const e=document.querySelector('.sheetedit-grid');if(!e)return 'MISSING_PRIMARY';const r=e.getBoundingClientRect();if(r.width>0&&r.height>0)return true;if(!Number.isFinite(r.width)||!Number.isFinite(r.height)||r.width<0||r.height<0)return false;if(r.width===0&&r.height===0)return 'ZERO_BOTH';if(r.width===0)return 'ZERO_WIDTH';if(r.height===0)return 'ZERO_HEIGHT';return false;})()"
private enum class XlsxSurfaceObservation { UNAVAILABLE, NO_REPLY, MISSING_PRIMARY, ZERO_WIDTH, ZERO_HEIGHT, ZERO_BOTH, INVALID_REPLY }
class WebEditorProtocol {
    var phase=WebEditorPhase.LOADING_MODULE; private set
    // The existing loop has one evaluation in flight. This token is for the
    // observation only: it cannot approve, block or retry a readiness probe.
    private var observationSerial=0
    private var pendingObservation:Int?=null
    private var lastSurfaceObservation=XlsxSurfaceObservation.UNAVAILABLE
    internal fun beginXlsxSurfaceObservation():Int? {
        if(phase!=WebEditorPhase.WAITING_FOR_SURFACE||pendingObservation!=null)return null
        if(observationSerial==0)lastSurfaceObservation=XlsxSurfaceObservation.NO_REPLY
        return (++observationSerial).also{pendingObservation=it}
    }
    internal fun observeXlsxSurfaceReply(id:Int?,result:String?) {
        if(phase!=WebEditorPhase.WAITING_FOR_SURFACE||id==null||id!=pendingObservation)return
        pendingObservation=null
        // evaluateJavascript returns JSON: only these exact quoted tokens
        // are evidence, and the original unquoted boolean true is not one.
        lastSurfaceObservation=when(result) {
            "\"MISSING_PRIMARY\""->XlsxSurfaceObservation.MISSING_PRIMARY
            "\"ZERO_WIDTH\""->XlsxSurfaceObservation.ZERO_WIDTH
            "\"ZERO_HEIGHT\""->XlsxSurfaceObservation.ZERO_HEIGHT
            "\"ZERO_BOTH\""->XlsxSurfaceObservation.ZERO_BOTH
            "false","true"->XlsxSurfaceObservation.UNAVAILABLE
            else->XlsxSurfaceObservation.INVALID_REPLY
        }
    }
    fun moduleAvailable():Boolean { if(phase!=WebEditorPhase.LOADING_MODULE)return false;phase=WebEditorPhase.OPENING_DOCUMENT;return true }
    fun documentOpened():Boolean { if(phase!=WebEditorPhase.OPENING_DOCUMENT)return false;phase=WebEditorPhase.WAITING_FOR_SURFACE;return true }
    fun surfaceVisible():Boolean { if(phase!=WebEditorPhase.WAITING_FOR_SURFACE)return false;phase=WebEditorPhase.READY;return true }
    /** Describe the actual still-pending startup phase without changing it.
     * Other format messages and the generic fallback remain exactly as before. */
    fun startupTimeoutMessage(label:String):String {
        val fallback="The $label editor did not finish loading. Retry or open another file."
        if(label!="XLSX")return fallback
        return when(phase){
            WebEditorPhase.LOADING_MODULE->"The XLSX editor did not finish starting. Retry or open another file. Your original is unchanged."
            WebEditorPhase.OPENING_DOCUMENT->"The XLSX workbook did not finish opening. Retry or open another file. Your original is unchanged."
            WebEditorPhase.WAITING_FOR_SURFACE->when(lastSurfaceObservation) {
                XlsxSurfaceObservation.UNAVAILABLE->"The XLSX grid did not become ready in time. Retry or open another file. Your original is unchanged."
                XlsxSurfaceObservation.NO_REPLY->"The XLSX editor did not return a display check in time. Retry or open another file. Your original is unchanged."
                XlsxSurfaceObservation.MISSING_PRIMARY->"The XLSX grid was not found during the last display check. Retry or open another file. Your original is unchanged."
                XlsxSurfaceObservation.ZERO_WIDTH->"The XLSX grid had no width during the last display check. Retry or open another file. Your original is unchanged."
                XlsxSurfaceObservation.ZERO_HEIGHT->"The XLSX grid had no height during the last display check. Retry or open another file. Your original is unchanged."
                XlsxSurfaceObservation.ZERO_BOTH->"The XLSX grid had no display size during the last display check. Retry or open another file. Your original is unchanged."
                XlsxSurfaceObservation.INVALID_REPLY->"The XLSX editor returned an unrecognized display check. Retry or open another file. Your original is unchanged."
            }
            else->fallback
        }
    }
    fun fail():Boolean { if(phase==WebEditorPhase.CLOSED||phase==WebEditorPhase.FAILED)return false;phase=WebEditorPhase.FAILED;return true }
    fun close(){phase=WebEditorPhase.CLOSED}
}
