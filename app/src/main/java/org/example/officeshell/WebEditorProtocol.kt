package org.example.officeshell

/** A readiness hint is not an opened document. Late messages cannot reopen a closed or failed session. */
enum class WebEditorPhase { LOADING_MODULE, OPENING_DOCUMENT, WAITING_FOR_SURFACE, READY, FAILED, CLOSED }
// The true path is the pre-existing first-primary readiness predicate. Only
// false replies carry finite observations; no DOM content, size or coordinate.
internal const val XLSX_SURFACE_PROBE = "(function(){const e=document.querySelector('.sheetedit-grid');if(!e)return 'MISSING_PRIMARY';const r=e.getBoundingClientRect();if(r.width>0&&r.height>0)return true;if(!Number.isFinite(r.width)||!Number.isFinite(r.height)||r.width<0||r.height<0)return false;if(r.width===0&&r.height===0)return 'ZERO_BOTH';if(r.width===0)return 'ZERO_WIDTH';if(r.height===0){try{const band=e.parentElement,area=band?.parentElement,wrap=area?.parentElement,mount=wrap?.parentElement,body=document.body,root=document.documentElement;if(band?.firstElementChild!==e||!band.classList.contains('sheetedit-colband')||band.classList.contains('sheetedit-colband-right')||!area?.classList.contains('sheetedit-gridarea')||!wrap?.classList.contains('sheetedit-wrap')||mount?.tagName!=='MAIN'||mount.id!=='editor'||mount.parentElement!==body||body?.parentElement!==root||root?.parentElement!==null)return 'ZERO_HEIGHT';const bin=h=>!Number.isFinite(h)||h<0?'X':h===0?'Z':h<180?'S':h<=340?'C':'T';const height=n=>{const h=n.getBoundingClientRect().height;return !Number.isFinite(h)||h<0?'X':h===0?'Z':'P';};return 'ZERO_HEIGHT|'+bin(window.innerHeight)+':'+bin(window.visualViewport?.height)+':'+(window.matchMedia('(min-height:180px) and (max-height:340px)').matches?'Y':'N')+':'+[root,body,mount,wrap,area,band].map(height).join('');}catch(_){return 'ZERO_HEIGHT';}}return false;})()"
// Physical native View dimensions are compared only in-memory; no raw sizes cross the diagnostic boundary.
internal data class XlsxNativeSurfaceSize(val measuredWidth:Int,val measuredHeight:Int,val width:Int,val height:Int) {
    // Equal issue/callback samples, not a claim of continuous size stability.
    fun stability(other:XlsxNativeSurfaceSize?):String {
        if(other==null)return "UNAVAILABLE"
        val dimensions=listOf(measuredWidth,measuredHeight,width,height)
        if(dimensions.any{it<0}||listOf(other.measuredWidth,other.measuredHeight,other.width,other.height).any{it<0})return "UNAVAILABLE"
        if(this!=other)return "STALE"
        return dimensions.joinToString(""){if(it==0)"Z" else "P"}
    }
}
private val XLSX_ZERO_LAYOUT=Regex("[ZXSCT]:[ZXSCT]:[YN]:[ZPX]{6}")
// A visible message describes a witnessed size, not the cause of a layout failure.
private fun xlsxZeroHeightMessage(layout:String?):String? {
    val fields=layout?.split(':')?:return null
    if(fields.size!=5)return null
    val (inner,visual,media,chain,native)=fields
    if(native.length==4&&(native[1]=='Z'||native[3]=='Z'))return "The XLSX Android editor reported a zero height during the last display check. Retry or open another file. Your original is unchanged."
    if(inner=="Z"&&visual=="Z")return "The XLSX editor viewport had no height during the last display check. Retry or open another file. Your original is unchanged."
    if(chain.any{it=='X'})return null
    // Both viewport values are short, the media rule is off, and its
    // outer CSS ancestors are positive; this is an observed short layout.
    if(inner=="S"&&visual=="S"&&media=="N"&&chain.startsWith("PPPP"))return "The XLSX editor had a very short display and no grid height during the last display check. Retry or open another file. Your original is unchanged."
    return when(chain.indexOf('Z')){
        0,1->"The XLSX document display had no height during the last display check. Retry or open another file. Your original is unchanged."
        2->"The XLSX editor workspace had no height during the last display check. Retry or open another file. Your original is unchanged."
        3->"The XLSX spreadsheet container had no height during the last display check. Retry or open another file. Your original is unchanged."
        4->"The XLSX grid area had no height during the last display check. Retry or open another file. Your original is unchanged."
        5->"The XLSX spreadsheet column area had no height during the last display check. Retry or open another file. Your original is unchanged."
        else->null
    }
}
private enum class XlsxSurfaceObservation { UNAVAILABLE, NO_REPLY, MISSING_PRIMARY, ZERO_WIDTH, ZERO_HEIGHT, ZERO_BOTH, INVALID_REPLY }
class WebEditorProtocol {
    var phase=WebEditorPhase.LOADING_MODULE; private set
    // The existing loop has one evaluation in flight. This token is for the
    // observation only: it cannot approve, block or retry a readiness probe.
    private var observationSerial=0
    private var pendingObservation:Int?=null
    private var lastSurfaceObservation=XlsxSurfaceObservation.UNAVAILABLE
    private var lastZeroHeightLayout:String?=null
    internal fun beginXlsxSurfaceObservation():Int? {
        if(phase!=WebEditorPhase.WAITING_FOR_SURFACE||pendingObservation!=null)return null
        if(observationSerial==0)lastSurfaceObservation=XlsxSurfaceObservation.NO_REPLY
        return (++observationSerial).also{pendingObservation=it}
    }
    internal fun observeXlsxSurfaceReply(id:Int?,result:String?,issued:XlsxNativeSurfaceSize?=null,received:XlsxNativeSurfaceSize?=null) {
        if(phase!=WebEditorPhase.WAITING_FOR_SURFACE||id==null||id!=pendingObservation)return
        pendingObservation=null
        lastZeroHeightLayout=null
        // The extra payload is finite, exact, and only reachable from the original zero-height false branch.
        val prefix="\"ZERO_HEIGHT|"
        if(result!=null&&result.length<=40&&result.startsWith(prefix)&&result.endsWith("\"")){
            val css=result.substring(prefix.length,result.length-1)
            if(XLSX_ZERO_LAYOUT.matches(css)){
                lastSurfaceObservation=XlsxSurfaceObservation.ZERO_HEIGHT
                lastZeroHeightLayout=css+":"+(issued?.stability(received)?:"UNAVAILABLE")
                return
            }
        }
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
    /** Last completed failed observation, not an assertion of the geometry at timeout. */
    internal fun xlsxZeroHeightLayout():String? =
        if(phase==WebEditorPhase.WAITING_FOR_SURFACE&&lastSurfaceObservation==XlsxSurfaceObservation.ZERO_HEIGHT)lastZeroHeightLayout else null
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
                XlsxSurfaceObservation.ZERO_HEIGHT->xlsxZeroHeightMessage(lastZeroHeightLayout) ?: "The XLSX grid had no height during the last display check. Retry or open another file. Your original is unchanged."
                XlsxSurfaceObservation.ZERO_BOTH->"The XLSX grid had no display size during the last display check. Retry or open another file. Your original is unchanged."
                XlsxSurfaceObservation.INVALID_REPLY->"The XLSX editor returned an unrecognized display check. Retry or open another file. Your original is unchanged."
            }
            else->fallback
        }
    }
    fun fail():Boolean { if(phase==WebEditorPhase.CLOSED||phase==WebEditorPhase.FAILED)return false;phase=WebEditorPhase.FAILED;return true }
    fun close(){phase=WebEditorPhase.CLOSED}
}
