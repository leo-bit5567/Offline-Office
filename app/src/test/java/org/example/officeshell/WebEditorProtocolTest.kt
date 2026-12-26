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
}
