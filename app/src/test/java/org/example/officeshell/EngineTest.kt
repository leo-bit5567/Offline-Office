package org.example.officeshell

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream

class EngineTest {
    @Test fun routesAndDoesNotOpenUnimplementedEngines() {
        listOf("a.pdf" to Family.PDF, "a.epub" to Family.EPUB, "a.docx" to Family.OFFICE,
            "a.xlsx" to Family.OFFICE, "a.pptx" to Family.OFFICE, "a.xopp" to Family.NOTEBOOK).forEach { (name, family) ->
            assertEquals(family, Router.family(name, null))
            assertTrue(EngineRegistry.open(family) { error("Opened unsupported input") } is PendingSession)
        }
    }
    @Test fun utf8RoundTrip() {
        val bytes = "Arabic: العربية\r\nHello".toByteArray(Charsets.UTF_8)
        val session = TextAdapter.load(ByteArrayInputStream(bytes))
        assertTrue(session.editable)
        assertArrayEquals(bytes, session.encode(session.text))
        assertEquals("new العربية", String(session.encode("new العربية"), Charsets.UTF_8))
    }
    @Test fun largePreviewAndInvalidUtf8() {
        val large = ByteArray(TextAdapter.EDIT_LIMIT + 100) { 65 }
        val preview = TextAdapter.load(ByteArrayInputStream(large))
        assertFalse(preview.editable)
        assertEquals(TextAdapter.EDIT_LIMIT, preview.text.length)
        assertFalse(TextAdapter.load(ByteArrayInputStream(byteArrayOf(0xFF.toByte()))).editable)
    }
    @Test fun utf8BomPreserved() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val data = bom + "text".toByteArray()
        val session = TextAdapter.load(ByteArrayInputStream(data))
        assertTrue(session.utf8Bom)
        assertEquals("text", session.text)
        assertArrayEquals(data, session.encode(session.text))
    }
}
