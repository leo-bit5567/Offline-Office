package org.example.officeshell
import org.junit.Assert.*
import org.junit.Test
class TextEditHistoryTest {
 @Test fun undoArabicAndEmpty(){val h=TextEditHistory();h.push("");h.push("العربية");h.push("العربية");assertEquals("العربية",h.pop());assertEquals("",h.pop());assertNull(h.pop());assertFalse(h.canUndo)}
 @Test fun boundBytesAndEntries(){val h=TextEditHistory(2,5);h.push("a");h.push("ب");h.push("c");assertTrue(h.retainedBytes<=5);assertEquals("c",h.pop());assertEquals("ب",h.pop());assertNull(h.pop());h.push("too long");assertFalse(h.canUndo)}
}
