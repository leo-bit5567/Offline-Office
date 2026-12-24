package org.example.officeshell
import org.junit.Assert.*
import org.junit.Test
class WebEditorProtocolTest {
 @Test fun requiresDistinctPhases(){val p=WebEditorProtocol();assertFalse(p.documentOpened());assertTrue(p.moduleAvailable());assertFalse(p.moduleAvailable());assertFalse(p.surfaceVisible());assertTrue(p.documentOpened());assertFalse(p.documentOpened());assertTrue(p.surfaceVisible());assertEquals(WebEditorPhase.READY,p.phase)}
 @Test fun failRejectsLateSignals(){for(n in 0..2){val p=WebEditorProtocol();if(n>0)p.moduleAvailable();if(n>1)p.documentOpened();assertTrue(p.fail());assertFalse(p.moduleAvailable());assertFalse(p.documentOpened());assertFalse(p.surfaceVisible());assertFalse(p.fail());assertEquals(WebEditorPhase.FAILED,p.phase)}}
 @Test fun closeRejectsAllSignals(){val p=WebEditorProtocol();p.moduleAvailable();p.documentOpened();p.surfaceVisible();p.close();assertFalse(p.fail());assertFalse(p.surfaceVisible());assertFalse(p.moduleAvailable());assertEquals(WebEditorPhase.CLOSED,p.phase)}
}
