package org.example.officeshell
import org.junit.Assert.*
import org.junit.Test
class TextEditHistoryTest {
 @Test fun undoArabicAndEmpty(){val h=TextEditHistory();h.push("");h.push("العربية");h.push("العربية");assertEquals("العربية",h.pop());assertEquals("",h.pop());assertNull(h.pop());assertFalse(h.canUndo)}
 @Test fun boundBytesAndEntries(){val h=TextEditHistory(2,5);h.push("a");h.push("ب");h.push("c");assertTrue(h.retainedBytes<=5);assertEquals("c",h.pop());assertEquals("ب",h.pop());assertNull(h.pop());h.push("too long");assertFalse(h.canUndo)}
}

class TextGestureHistoryTest {
 @Test fun coalescedTypingAndRedo() {
   val h=TextEditHistory()
   h.record("","a",0);h.record("a","ab",100);h.record("ab","abc",200)
   assertEquals("",h.undo("abc"));assertTrue(h.canRedo);assertEquals("abc",h.redo(""))
 }
 @Test fun timeBoundaryCursorJumpAndPasteSeparate() {
   val h=TextEditHistory()
   h.record("","a",0);h.record("a","ab",900);h.record("ab","xab",910);h.record("xab","xab\nnew",920)
   assertEquals("xab",h.undo("xab\nnew"));assertEquals("ab",h.undo("xab"));assertEquals("a",h.undo("ab"));assertEquals("",h.undo("a"))
 }
 @Test fun newTypingInvalidatesRedoAndBounds() {
   val h=TextEditHistory(3,20)
   h.record("","ع",0);h.record("ع","عر",100);h.record("عر","عرب",200)
   assertEquals("",h.undo("عرب"));h.record("","x",300);assertFalse(h.canRedo)
   assertTrue(h.retainedBytes<=20)
 }
 @Test fun backspaceCoalescesAndSurrogatePairsStayIntact() {
   val h=TextEditHistory()
   h.record("abcd","abc",0);h.record("abc","ab",100);assertEquals("abcd",h.undo("ab"))
   h.clear();h.record("","𐐀",0);h.record("𐐀","𐐀a",200);assertEquals("",h.undo("𐐀a"))
 }
}
