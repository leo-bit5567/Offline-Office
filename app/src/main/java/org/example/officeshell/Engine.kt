package org.example.officeshell

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

enum class Family(val title: String) {
    TEXT("Text"), PDF("PDF"), EPUB("EPUB"), OFFICE("Office"), NOTEBOOK("Notebook"), OTHER("Unknown")
}

object Router {
    private val office = setOf("doc","docx","docm","dot","dotx","rtf","odt","ott","xls","xlsx","xlsm","ods","ots","ppt","pptx","pptm","odp","otp")
    private val text = setOf("txt","md","markdown","csv","tsv","json","xml","yaml","yml","html","htm","css","js","ts","kt","java","py","c","cpp","h","rs","go","log","ini","conf","toml")
    fun family(name: String, mime: String?): Family {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when {
            ext == "pdf" || mime == "application/pdf" -> Family.PDF
            ext == "epub" || mime == "application/epub+zip" -> Family.EPUB
            ext == "xopp" || ext == "notebook" -> Family.NOTEBOOK
            ext in office -> Family.OFFICE
            ext in text || mime?.startsWith("text/") == true -> Family.TEXT
            else -> Family.OTHER
        }
    }
}

sealed interface DocumentSession : AutoCloseable {
    val family: Family
    override fun close() {}
}
data class TextSession(val text: String, val editable: Boolean, val explanation: String? = null,
                       val utf8Bom: Boolean = false) : DocumentSession {
    override val family = Family.TEXT
    fun encode(updated: String): ByteArray {
        check(editable)
        val bytes = updated.toByteArray(Charsets.UTF_8)
        return if (utf8Bom) byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + bytes else bytes
    }
}
data class PendingSession(override val family: Family) : DocumentSession

object TextAdapter {
    // Deliberately bounded proof, not a production large-file editor.
    const val EDIT_LIMIT = 256 * 1024
    fun load(input: InputStream): TextSession {
        val sink = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (sink.size() < EDIT_LIMIT + 1) {
            val count = input.read(buffer, 0, minOf(buffer.size, EDIT_LIMIT + 1 - sink.size()))
            if (count < 0) break
            if (count == 0) break
            sink.write(buffer, 0, count)
        }
        val bytes = sink.toByteArray()
        val oversized = bytes.size > EDIT_LIMIT
        val bom = bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        val offset = if (bom) 3 else 0
        val len = minOf(bytes.size, EDIT_LIMIT) - offset
        val content = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(if (oversized) CodingErrorAction.REPLACE else CodingErrorAction.REPORT)
                .onUnmappableCharacter(if (oversized) CodingErrorAction.REPLACE else CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes, offset, len)).toString()
        } catch (_: java.nio.charset.CharacterCodingException) {
            return TextSession("", false, "Not valid UTF-8. Editing disabled to preserve the original bytes.")
        }
        if ('\u0000' in content) return TextSession("", false, "Binary content. Editing disabled.")
        return TextSession(content, !oversized, if (oversized) "Read-only preview of first 256 KiB. Large-file editing is a future adapter." else null, bom)
    }
}

object EngineRegistry {
    /** Only instantiate one adapter for the selected document family. */
    fun open(family: Family, stream: () -> InputStream): DocumentSession =
        when (family) {
            Family.TEXT -> stream().use(TextAdapter::load)
            else -> PendingSession(family) // Never read or render unsupported input.
        }
}
