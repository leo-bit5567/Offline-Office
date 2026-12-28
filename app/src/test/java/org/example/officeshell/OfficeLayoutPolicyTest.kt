package org.example.officeshell
import org.junit.Assert.*
import org.junit.Test
class OfficeLayoutPolicyTest {
 @Test fun smallPhone(){val l=OfficeLayoutPolicy.choose(320f,1f);assertFalse(l.expanded);assertEquals(2,l.formatColumns);assertTrue(l.stackActions)}
 @Test fun largeType(){val l=OfficeLayoutPolicy.choose(360f,2f);assertEquals(1,l.formatColumns);assertTrue(l.stackActions);assertFalse(l.compactToolbar)}
 @Test fun tablet(){val l=OfficeLayoutPolicy.choose(1024f,1f);assertTrue(l.expanded);assertEquals(3,l.formatColumns);assertTrue(l.compactToolbar)}
 @Test fun tabletLargeType(){assertFalse(OfficeLayoutPolicy.choose(760f,2f).expanded);assertTrue(OfficeLayoutPolicy.choose(1000f,2f).expanded)}
 @Test fun stackingBoundaries(){
     assertTrue(OfficeLayoutPolicy.choose(339f,1f).stackActions)
     assertFalse(OfficeLayoutPolicy.choose(340f,1f).stackActions)
     assertFalse(OfficeLayoutPolicy.choose(720f,1.29f).stackActions)
     assertTrue(OfficeLayoutPolicy.choose(720f,1.30f).stackActions)
     assertTrue(OfficeLayoutPolicy.choose(899f,2f).stackActions)
     assertFalse(OfficeLayoutPolicy.choose(900f,2f).stackActions)
 }
 @Test fun invalidDimensions(){
     for ((w,f) in listOf(0f to 1f, Float.NaN to 1f, 400f to Float.POSITIVE_INFINITY))
         assertThrows(IllegalArgumentException::class.java){OfficeLayoutPolicy.choose(w,f)}
 }
 @Test fun completeActionLabels(){
     val filename="ملاحظات الفصل.txt"
     for(action in listOf("Open","Forget","Recover","Discard private copy of","Close tab"))
         assertEquals("$action $filename", OfficeAccessibilityPolicy.actionLabel(action,filename))
     assertEquals("Close tab",OfficeAccessibilityPolicy.actionLabel("Close tab","   "))
 }
}
