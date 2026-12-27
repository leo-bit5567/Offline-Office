package org.example.officeshell

import org.junit.Assert.*
import org.junit.Test
import java.nio.charset.CharacterCodingException

class OfflineNoticeReaderTest {
    @Test fun pathPolicy() {
        assertTrue(OfflineNoticeReader.allowed("deck/licenses/verified-source-notices/a/LICENSE"))
        assertTrue(OfflineNoticeReader.allowed("pdf/FONT-LICENSE.txt"))
        assertTrue(OfflineNoticeReader.allowed("pdfcraft/licenses/LICENSE-MIT"))
        assertFalse(OfflineNoticeReader.allowed("pdfcraft/assets/engine.wasm"))
        assertFalse(OfflineNoticeReader.allowed("docx/index.html"))
        assertFalse(OfflineNoticeReader.allowed("deck/licenses/../assets/a"))
        assertFalse(OfflineNoticeReader.allowed("/pdf/licenses/a"))
    }

    @Test fun preservesTextAndSupplementaryCharacters() {
        val value = "a".repeat(11999) + "𐀀" + "عربية" + "\r\n" + "last"
        val pages = OfflineNoticeReader.pages(value.toByteArray(), "deck/licenses/LICENSE")
        assertEquals(value, pages.joinToString(""))
        assertEquals(11999, pages.first().length)
        assertTrue(Character.isHighSurrogate(pages[1][0]))
    }

    @Test fun onlyFreetypeHasLatin1Exception() {
        val b = byteArrayOf(0xff.toByte(), 0x0a)
        assertEquals("ÿ\n", OfflineNoticeReader.pages(b, "pdf/licenses/pdfium/freetype.txt").single())
        try { OfflineNoticeReader.pages(b, "pdf/licenses/other"); fail("bad UTF8 accepted") }
        catch (_: CharacterCodingException) { }
    }

    @Test fun boundedFileLength() {
        try {
            OfflineNoticeReader.pages(ByteArray(2 * 1024 * 1024 + 1), "deck/licenses/license")
            fail("oversize notice accepted")
        } catch (_: IllegalArgumentException) {}
    }
}
