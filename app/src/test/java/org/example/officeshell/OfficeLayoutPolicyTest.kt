package org.example.officeshell
import org.junit.Assert.*
import org.junit.Test
class OfficeLayoutPolicyTest {
 @Test fun smallPhone(){val l=OfficeLayoutPolicy.choose(320f,1f);assertFalse(l.expanded);assertEquals(2,l.formatColumns);assertTrue(l.stackActions)}
 @Test fun largeType(){val l=OfficeLayoutPolicy.choose(360f,2f);assertEquals(1,l.formatColumns);assertTrue(l.stackActions);assertFalse(l.compactToolbar)}
 @Test fun tablet(){val l=OfficeLayoutPolicy.choose(1024f,1f);assertTrue(l.expanded);assertEquals(3,l.formatColumns);assertTrue(l.compactToolbar)}
 @Test fun tabletLargeType(){assertFalse(OfficeLayoutPolicy.choose(760f,2f).expanded);assertTrue(OfficeLayoutPolicy.choose(1000f,2f).expanded)}
}
