package org.example.officeshell

import org.junit.Assert.*
import org.junit.Test
import org.example.officeshell.XlsxHostStartup.Step.*

class XlsxHostStartupTest {
    private val valid=XlsxHostFrame(true,true,true,true,false,800,600,800,600,800,600,800,600)
    private val invalid=listOf(valid.copy(attached=false),valid.copy(shown=false),valid.copy(windowVisible=false),
        valid.copy(preDraw=false),valid.copy(layoutPending=true),valid.copy(width=0),valid.copy(height=0),
        valid.copy(hostHeight=599),valid.copy(hostWidth=799),valid.copy(measuredWidth=799),
        valid.copy(measuredHeight=599),valid.copy(visibleWidth=799),valid.copy(visibleHeight=599))
    @Test fun actualFullPredrawRequiredForConfigurationAndLoad(){
        val gate=XlsxHostStartup(100)
        for(frame in invalid){assertEquals(NONE,gate.take(101,frame));assertTrue(gate.waiting)}
        assertEquals(CONFIGURE,gate.take(102,valid))
        for(frame in invalid){assertEquals(NONE,gate.take(103,frame));assertTrue(gate.waiting)}
        assertEquals(LOAD,gate.take(104,valid));assertFalse(gate.waiting)
        assertEquals(NONE,gate.take(105,valid.copy(hostHeight=400,measuredHeight=400,height=400,visibleHeight=400)))
    }
    @Test fun measurementMayRecoverNaturallyAfterConfiguration(){
        val gate=XlsxHostStartup(100)
        assertEquals(NONE,gate.take(101,valid.copy(hostHeight=0,measuredHeight=0,height=0,visibleHeight=0)))
        assertEquals(CONFIGURE,gate.take(102,valid))
        val resized=valid.copy(hostHeight=320,measuredHeight=320,height=320,visibleHeight=320)
        assertEquals(NONE,gate.take(103,resized.copy(layoutPending=true)))
        assertEquals(LOAD,gate.take(29_999,resized))
        assertEquals(NONE,gate.take(30_000,valid))
    }
    @Test fun timeoutIncludesBothWaitsAndCannotReset(){
        val gate=XlsxHostStartup(100)
        assertEquals(NONE,gate.take(30_099,valid.copy(layoutPending=true)));assertTrue(gate.waiting)
        assertEquals(NONE,gate.take(30_100,valid));assertFalse(gate.waiting)
        assertEquals(NONE,gate.take(30_101,valid))
        val configured=XlsxHostStartup(100)
        assertEquals(CONFIGURE,configured.take(30_099,valid))
        assertEquals(NONE,configured.take(30_100,valid));assertFalse(configured.waiting)
    }
    @Test fun cancellationAndInvalidClockDoNotStart(){
        for(configured in listOf(false,true)){
            val disposed=XlsxHostStartup(100)
            if(configured)assertEquals(CONFIGURE,disposed.take(101,valid))
            disposed.cancel();disposed.cancel()
            assertEquals(NONE,disposed.take(102,valid));assertFalse(disposed.waiting)
        }
        val expired=XlsxHostStartup(100)
        assertEquals(NONE,expired.take(99,valid));assertEquals(NONE,expired.take(101,valid))
    }
}
