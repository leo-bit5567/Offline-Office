package org.example.officeshell

import org.junit.Assert.*
import org.junit.Test
import java.util.zip.ZipException

class DiagnosticCodePolicyTest {
    @Test fun webCodesAreFixedAndRawDetailNeverRetained(){
        assertEquals("OPEN_URL",DiagnosticCodePolicy.web("OPEN_URL"))
        assertEquals("LOCAL_HTTP_403",DiagnosticCodePolicy.web("LOCAL_HTTP_403"))
        assertEquals("MAIN_LOAD_-7",DiagnosticCodePolicy.web("MAIN_LOAD_-7"))
        for(raw in listOf("/storage/private/document.docx","secret text","LOCAL_HTTP_999","OPEN_URL content://private","OPEN_URL\nsecret"))
            assertEquals("OTHER",DiagnosticCodePolicy.web(raw))
    }
    @Test fun inputAndPdfFailuresOnlyExposeTypedReason(){
        assertEquals("ZIP_INVALID",DiagnosticCodePolicy.open(ZipException("zip END header not found: private path")))
        assertEquals("INCOMPLETE_ZIP",DiagnosticCodePolicy.open(LocalDocumentInput.Refusal(LocalDocumentInput.Code.INCOMPLETE_ZIP,"user document")))
        assertEquals("PAGE_FAILURE",DiagnosticCodePolicy.pdf("PAGE_FAILURE"))
        assertEquals("OTHER",DiagnosticCodePolicy.pdf("file://secret"))
    }
    @Test fun pdfEditingUsesOnlyFiniteReasons(){
        for(reason in PdfEditReason.entries)
            assertEquals(reason!=PdfEditReason.READY,DiagnosticCodePolicy.valid(DiagnosticEvent.PDF_EDIT_UNSUPPORTED,reason.name))
        assertTrue(DiagnosticCodePolicy.valid(DiagnosticEvent.PDF_EDIT_UNSUPPORTED,"OTHER"))
        assertFalse(DiagnosticCodePolicy.valid(DiagnosticEvent.PDF_EDIT_UNSUPPORTED,"TOO_LARGE /storage/private.pdf"))
        assertFalse(DiagnosticCodePolicy.valid(DiagnosticEvent.PDF_EDIT_READY,"TOO_LARGE"))
    }
    @Test fun ringRecordsCannotAcceptArbitraryCodes(){
        assertTrue(DiagnosticCodePolicy.valid(DiagnosticEvent.WEB_STATE,WebEditorPhase.READY.name))
        assertTrue(DiagnosticCodePolicy.valid(DiagnosticEvent.SAVE_FAILURE,"REFUSED_ORIGINAL"))
        assertFalse(DiagnosticCodePolicy.valid(DiagnosticEvent.SAVE_FAILURE,"VERIFIED_NONE"))
        assertFalse(DiagnosticCodePolicy.valid(DiagnosticEvent.APP_STARTED,"SECRET"))
        assertFalse(DiagnosticCodePolicy.valid(DiagnosticEvent.WEB_FAILURE,"PRIVATE_NAME"))
        assertFalse(DiagnosticCodePolicy.valid(DiagnosticEvent.OPEN_FAILURE,"filename.docx"))
    }
}
