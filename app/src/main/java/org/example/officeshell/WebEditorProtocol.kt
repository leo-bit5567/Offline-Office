package org.example.officeshell

/** A readiness hint is not an opened document. Late messages cannot reopen a closed or failed session. */
enum class WebEditorPhase { LOADING_MODULE, OPENING_DOCUMENT, WAITING_FOR_SURFACE, READY, FAILED, CLOSED }
class WebEditorProtocol {
    var phase=WebEditorPhase.LOADING_MODULE; private set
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
            WebEditorPhase.WAITING_FOR_SURFACE->"The XLSX grid did not become ready in time. Retry or open another file. Your original is unchanged."
            else->fallback
        }
    }
    fun fail():Boolean { if(phase==WebEditorPhase.CLOSED||phase==WebEditorPhase.FAILED)return false;phase=WebEditorPhase.FAILED;return true }
    fun close(){phase=WebEditorPhase.CLOSED}
}
