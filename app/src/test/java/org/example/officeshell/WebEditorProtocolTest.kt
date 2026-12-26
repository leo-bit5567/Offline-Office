package org.example.officeshell
import org.junit.Assert.*
import org.junit.Test
class WebEditorProtocolTest {
 @Test fun requiresDistinctPhases(){val p=WebEditorProtocol();assertFalse(p.documentOpened());assertTrue(p.moduleAvailable());assertFalse(p.moduleAvailable());assertFalse(p.surfaceVisible());assertTrue(p.documentOpened());assertFalse(p.documentOpened());assertTrue(p.surfaceVisible());assertEquals(WebEditorPhase.READY,p.phase)}
 @Test fun failRejectsLateSignals(){for(n in 0..2){val p=WebEditorProtocol();if(n>0)p.moduleAvailable();if(n>1)p.documentOpened();assertTrue(p.fail());assertFalse(p.moduleAvailable());assertFalse(p.documentOpened());assertFalse(p.surfaceVisible());assertFalse(p.fail());assertEquals(WebEditorPhase.FAILED,p.phase)}}
 @Test fun closeRejectsAllSignals(){val p=WebEditorProtocol();p.moduleAvailable();p.documentOpened();p.surfaceVisible();p.close();assertFalse(p.fail());assertFalse(p.surfaceVisible());assertFalse(p.moduleAvailable());assertEquals(WebEditorPhase.CLOSED,p.phase)}
 @Test fun xlsxStartupTimeoutLabelsIdentifyNativePhases(){
    val p=WebEditorProtocol()
    assertEquals("The XLSX editor did not finish starting. Retry or open another file. Your original is unchanged.",p.startupTimeoutMessage("XLSX"))
    assertTrue(p.moduleAvailable())
    assertEquals("The XLSX workbook did not finish opening. Retry or open another file. Your original is unchanged.",p.startupTimeoutMessage("XLSX"))
    assertTrue(p.documentOpened())
    assertEquals("The XLSX grid did not become ready in time. Retry or open another file. Your original is unchanged.",p.startupTimeoutMessage("XLSX"))
    val generic="The XLSX editor did not finish loading. Retry or open another file."
    assertTrue(p.surfaceVisible());assertEquals(generic,p.startupTimeoutMessage("XLSX"))
    assertTrue(p.fail());assertEquals(generic,p.startupTimeoutMessage("XLSX"))
    p.close();assertEquals(generic,p.startupTimeoutMessage("XLSX"))
 }
 @Test fun startupTimeoutLabelsPreserveOtherFormats(){
    val p=WebEditorProtocol()
    fun unchanged(){for(label in listOf("DOCX","ODT","ODS","PPTX"))assertEquals("The $label editor did not finish loading. Retry or open another file.",p.startupTimeoutMessage(label))}
    unchanged();assertTrue(p.moduleAvailable());unchanged();assertTrue(p.documentOpened());unchanged()
    assertTrue(p.surfaceVisible());unchanged();assertTrue(p.fail());unchanged();p.close();unchanged()
 }
 @Test fun startupTimeoutDescriptionDoesNotAdvanceOrReopenProtocol(){
    for(n in 0..2){
        val p=WebEditorProtocol();if(n>0)assertTrue(p.moduleAvailable());if(n>1)assertTrue(p.documentOpened())
        val before=p.phase;val message=p.startupTimeoutMessage("XLSX");assertEquals(before,p.phase)
        assertEquals(message,p.startupTimeoutMessage("XLSX"));assertEquals(before,p.phase)
        assertTrue(p.fail());assertEquals(WebEditorPhase.FAILED,p.phase)
        assertFalse(p.moduleAvailable());assertFalse(p.documentOpened());assertFalse(p.surfaceVisible());assertFalse(p.fail())
        assertEquals(WebEditorPhase.FAILED,p.phase)
    }
 }

 private fun waiting():WebEditorProtocol=WebEditorProtocol().also{assertTrue(it.moduleAvailable());assertTrue(it.documentOpened())}
 @Test fun xlsxSurfaceObserverExactFailureRepliesNeverAdvance(){
    val p=waiting();val suffix=" Retry or open another file. Your original is unchanged."
    val observations=listOf(
        "\"MISSING_PRIMARY\"" to "The XLSX grid was not found during the last display check.",
        "\"ZERO_WIDTH\"" to "The XLSX grid had no width during the last display check.",
        "\"ZERO_HEIGHT\"" to "The XLSX grid had no height during the last display check.",
        "\"ZERO_BOTH\"" to "The XLSX grid had no display size during the last display check.",
        "false" to "The XLSX grid did not become ready in time.",
        "true" to "The XLSX grid did not become ready in time.")
    for((raw,message) in observations){
        val id=p.beginXlsxSurfaceObservation();assertNotNull(id)
        p.observeXlsxSurfaceReply(id,raw)
        assertEquals(WebEditorPhase.WAITING_FOR_SURFACE,p.phase)
        assertEquals(message+suffix,p.startupTimeoutMessage("XLSX"))
    }
    assertTrue(p.surfaceVisible());assertEquals(WebEditorPhase.READY,p.phase)
 }
 @Test fun xlsxSurfaceObserverDistinguishesNoReplyAndInvalidReplyWithoutRawLabel(){
    val p=waiting()
    val first=p.beginXlsxSurfaceObservation()
    assertNotNull(first)
    assertEquals("The XLSX editor did not return a display check in time. Retry or open another file. Your original is unchanged.",p.startupTimeoutMessage("XLSX"))
    val invalid=listOf(null,"null","ZERO_HEIGHT","\"ZERO_HEIGHT\" ","\"true\"","{}", "private content", "x".repeat(10000))
    var id=first
    for(raw in invalid){
        p.observeXlsxSurfaceReply(id,raw)
        assertEquals("The XLSX editor returned an unrecognized display check. Retry or open another file. Your original is unchanged.",p.startupTimeoutMessage("XLSX"))
        assertEquals(WebEditorPhase.WAITING_FOR_SURFACE,p.phase)
        id=p.beginXlsxSurfaceObservation()
        assertNotNull(id)
    }
    // A later in-flight check does not erase the last completed observation.
    assertEquals("The XLSX editor returned an unrecognized display check. Retry or open another file. Your original is unchanged.",p.startupTimeoutMessage("XLSX"))
 }
 @Test fun xlsxSurfaceObserverRejectsStaleAndClosedTransactions(){
    val p=WebEditorProtocol();assertNull(p.beginXlsxSurfaceObservation());p.observeXlsxSurfaceReply(1,"\"ZERO_HEIGHT\"")
    assertTrue(p.moduleAvailable());assertTrue(p.documentOpened())
    val first=p.beginXlsxSurfaceObservation();assertNotNull(first);assertNull(p.beginXlsxSurfaceObservation())
    p.observeXlsxSurfaceReply(first,"\"MISSING_PRIMARY\"")
    val old=p.startupTimeoutMessage("XLSX")
    val second=p.beginXlsxSurfaceObservation();assertNotEquals(first,second)
    p.observeXlsxSurfaceReply(first,"\"ZERO_HEIGHT\"");p.observeXlsxSurfaceReply(null,"\"ZERO_WIDTH\"")
    assertEquals(old,p.startupTimeoutMessage("XLSX"))
    p.observeXlsxSurfaceReply(second,"\"ZERO_BOTH\"")
    val later=p.startupTimeoutMessage("XLSX");assertTrue(later.contains("no display size"))
    p.observeXlsxSurfaceReply(second,"\"ZERO_WIDTH\"");assertEquals(later,p.startupTimeoutMessage("XLSX"))
    for(label in listOf("DOCX","ODT","ODS","PPTX"))assertEquals("The $label editor did not finish loading. Retry or open another file.",p.startupTimeoutMessage(label))
    val pending=p.beginXlsxSurfaceObservation();assertTrue(p.fail());p.observeXlsxSurfaceReply(pending,"\"ZERO_HEIGHT\"")
    assertEquals(WebEditorPhase.FAILED,p.phase);assertNull(p.beginXlsxSurfaceObservation());assertFalse(p.surfaceVisible())
    p.close();p.observeXlsxSurfaceReply(pending,"\"ZERO_HEIGHT\"");assertEquals(WebEditorPhase.CLOSED,p.phase);assertNull(p.beginXlsxSurfaceObservation())
    val q=waiting();q.observeXlsxSurfaceReply(pending,"\"ZERO_HEIGHT\"")
    assertEquals("The XLSX grid did not become ready in time. Retry or open another file. Your original is unchanged.",q.startupTimeoutMessage("XLSX"))
 }
 @Test fun xlsxZeroHeightLayoutClassifiesOnlyObservedAreasAndPreservesFailure(){
    val p=waiting();val positive=XlsxNativeSurfaceSize(944,1000,944,1000)
    val zero=XlsxNativeSurfaceSize(944,0,944,0)
    val vectors=listOf(
        Triple("T:T:N:PPPPPP",zero,"Android editor reported a zero height"),
        Triple("T:T:N:PPPPPP",positive.copy(measuredHeight=0),"Android editor reported a zero height"),
        Triple("T:T:N:PPPPPP",positive.copy(height=0),"Android editor reported a zero height"),
        Triple("Z:Z:N:ZZZZZZ",positive,"editor viewport had no height"),
        Triple("S:S:N:PPPPZZ",positive,"editor had a very short display and no grid height"),
        Triple("T:T:N:ZPPPPP",positive,"document display had no height"),
        Triple("T:T:N:PZZZZZ",positive,"document display had no height"),
        Triple("T:T:N:PPZZZZ",positive,"editor workspace had no height"),
        Triple("T:T:N:PPPZZZ",positive,"spreadsheet container had no height"),
        Triple("C:C:Y:PPPPZZ",positive,"grid area had no height"),
        Triple("C:C:Y:PPPPPZ",positive,"spreadsheet column area had no height"),
        Triple("T:T:N:PPPPPP",positive,"grid had no height"),
        Triple("C:C:Y:PPXPZZ",positive,"grid had no height"),
        Triple("S:T:N:PPPPZZ",positive,"grid area had no height"))
    for((vector,native,label) in vectors){
        val id=p.beginXlsxSurfaceObservation();p.observeXlsxSurfaceReply(id,"\"ZERO_HEIGHT|$vector\"",native,native)
        assertEquals(vector+":"+native.stability(native),p.xlsxZeroHeightLayout())
        assertTrue(p.startupTimeoutMessage("XLSX").contains(label));assertEquals(WebEditorPhase.WAITING_FOR_SURFACE,p.phase)
        assertEquals("The DOCX editor did not finish loading. Retry or open another file.",p.startupTimeoutMessage("DOCX"))
    }
    assertTrue(p.fail());assertNull(p.xlsxZeroHeightLayout());assertFalse(p.surfaceVisible())
 }
 @Test fun xlsxZeroHeightLayoutStaleMalformedOrFallbackNeverFabricateNativeSize(){
    val p=waiting();val positive=XlsxNativeSurfaceSize(944,1000,944,1000);val changed=positive.copy(height=999)
    val wire="\"ZERO_HEIGHT|T:T:N:PPPPZZ\""
    val id=p.beginXlsxSurfaceObservation();p.observeXlsxSurfaceReply(id,wire,positive,changed)
    assertEquals("T:T:N:PPPPZZ:STALE",p.xlsxZeroHeightLayout())
    val pending=p.beginXlsxSurfaceObservation()
    p.observeXlsxSurfaceReply(id,"\"ZERO_HEIGHT|Z:Z:N:ZZZZZZ\"",positive,positive)
    assertEquals("T:T:N:PPPPZZ:STALE",p.xlsxZeroHeightLayout())
    p.observeXlsxSurfaceReply(pending,wire,null,positive);assertEquals("T:T:N:PPPPZZ:UNAVAILABLE",p.xlsxZeroHeightLayout())
    for(bad in listOf("ZERO_HEIGHT|T:T:N:PPPPZZ","\"ZERO_HEIGHT|T:T:N:PPPPZ\"","\"ZERO_HEIGHT|T:T:N:PPPPZZ:PPPP\"","\"ZERO_HEIGHT|999:0:Y:PPPPZZ\"","\"ZERO_HEIGHT|T:T:OTHER:PPPPZZ\"","\"ZERO_HEIGHT|T:T:N:secret\"")){
        val next=p.beginXlsxSurfaceObservation();p.observeXlsxSurfaceReply(next,bad,positive,positive)
        assertNull(p.xlsxZeroHeightLayout());assertTrue(p.startupTimeoutMessage("XLSX").contains("unrecognized"))
    }
    val next=p.beginXlsxSurfaceObservation();p.observeXlsxSurfaceReply(next,"\"ZERO_HEIGHT\"",positive,positive)
    assertNull(p.xlsxZeroHeightLayout());assertTrue(p.startupTimeoutMessage("XLSX").contains("grid had no height"))
    val late=p.beginXlsxSurfaceObservation();p.close();p.observeXlsxSurfaceReply(late,wire,positive,positive);assertNull(p.xlsxZeroHeightLayout())
 }
 @Test fun xlsxZeroHeightLayoutNativeDimensionsNeverLeaveFiniteStableClassifier(){
    val a=XlsxNativeSurfaceSize(1,0,1,2)
    assertEquals("PZPP",a.stability(a));assertEquals("STALE",a.stability(a.copy(width=2)))
    assertEquals("UNAVAILABLE",a.stability(null));assertEquals("UNAVAILABLE",a.stability(a.copy(height=-1)))
    val invalid=a.copy(height=-1);assertEquals("UNAVAILABLE",invalid.stability(invalid))
    for(bits in 0..15){
        val values=(0..3).map{if(bits and (1 shl it)==0)0 else Int.MAX_VALUE}
        val native=XlsxNativeSurfaceSize(values[0],values[1],values[2],values[3])
        assertEquals(values.joinToString(""){if(it==0)"Z" else "P"},native.stability(native))
    }
 }
}
