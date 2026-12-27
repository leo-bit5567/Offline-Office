package org.example.officeshell

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Locale

class PdfCraftSaveContractTest {
    private fun pdf(extra:String="",text:String="Ordinary document"):ByteArray {
        val body="BT /F1 12 Tf 20 50 Td ($text) Tj ET"
        val objects=listOf(
            "<< /Type /Catalog /Pages 2 0 R $extra >>",
            "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 200 200] /Resources << /Font << /F1 5 0 R >> >> /Contents 4 0 R >>",
            "<< /Length ${body.length} >>\nstream\n$body\nendstream",
            "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>")
        val out=ByteArrayOutputStream();fun put(s:String){out.write(s.toByteArray(Charsets.ISO_8859_1))}
        put("%PDF-1.7\n%synthetic\n");val offsets=mutableListOf(0)
        for((i,o) in objects.withIndex()){offsets.add(out.size());put("${i+1} 0 obj\n$o\nendobj\n")}
        val at=out.size();put("xref\n0 ${offsets.size}\n0000000000 65535 f \n")
        offsets.drop(1).forEach{put(String.format(Locale.ROOT,"%010d 00000 n \n",it))}
        put("trailer\n<< /Size ${offsets.size} /Root 1 0 R >>\nstartxref\n$at\n%%EOF\n")
        return out.toByteArray()
    }
    @Test fun noOpMustBeExactAndSourceShaImmutable(){
        val source=pdf();val hash=PdfCraftSaveContract.sha256(source)
        val noOp=PdfCraftSaveContract.prove(source,hash,source.clone(),false,1,1,false)
        assertTrue(noOp.exactOriginal);assertEquals(hash,noOp.outputSha)
        val changed=pdf(text="Edited existing text")
        val e=assertThrows(PdfCraftFailure::class.java){PdfCraftSaveContract.prove(source,hash,changed,false,1,1,false)}
        assertEquals(PdfCraftFailure.Kind.NOOP_MISMATCH,e.kind)
        val stale=assertThrows(PdfCraftFailure::class.java){PdfCraftSaveContract.prove(source,"0".repeat(64),changed,true,1,1,false)}
        assertEquals(PdfCraftFailure.Kind.SOURCE_CHANGED,stale.kind)
        assertFalse(PdfCraftSaveContract.prove(source,hash,changed,true,1,1,false).exactOriginal)
    }
    @Test fun pageCountMetadataMustMatchIndependentReopen(){
        val source=pdf();val hash=PdfCraftSaveContract.sha256(source);val edited=pdf(text="Changed")
        val proof=PdfCraftSaveContract.prove(source,hash,edited,true,1,2,false)
        PdfCraftSaveContract.requireReopenedPageCount(proof,2)
        assertEquals(PdfCraftFailure.Kind.PAGE_COUNT,assertThrows(PdfCraftFailure::class.java){
            PdfCraftSaveContract.requireReopenedPageCount(proof,1)}.kind)
        assertEquals(PdfCraftFailure.Kind.PAGE_COUNT,assertThrows(PdfCraftFailure::class.java){
            PdfCraftSaveContract.prove(source,hash,source,true,1,2,false)}.kind)
        assertEquals(PdfCraftFailure.Kind.LIMIT,assertThrows(PdfCraftFailure::class.java){
            PdfCraftSaveContract.prove(source,hash,edited,true,1,101,true)}.kind)
    }
    @Test fun activeNamesEscapesAndBenignLocalDestinations(){
        PdfCraftActionGate.requireInactive(pdf(extra="/OpenAction [3 0 R /Fit]"))
        // A literal string containing the name is not an executable PDF action.
        PdfCraftActionGate.requireInactive(pdf(extra="/ViewerPreferences << /DisplayDocTitle true >>",text="Quoted /JavaScript"))
        val active=pdf(extra="/OpenAction << /S /J#61vaScript /JS (synthetic) >>")
        val e=assertThrows(PdfCraftFailure::class.java){PdfCraftSaveContract.requireDocument(active,PdfCraftPolicy.MAX_BYTES)}
        assertEquals(PdfCraftFailure.Kind.ACTIVE_CONTENT,e.kind)
        assertEquals(PdfCraftFailure.Kind.ACTIVE_CONTENT,assertThrows(PdfCraftFailure::class.java){
            PdfCraftSaveContract.requireDocument(pdf(extra="/AA << /WC << /S /Launch >> >>"),PdfCraftPolicy.MAX_BYTES)}.kind)
    }
    @Test fun corruptAndDeviceLimitsFailClosed(){
        val source=pdf()
        assertEquals(PdfCraftFailure.Kind.UNVERIFIED_CONTAINER,assertThrows(PdfCraftFailure::class.java){
            PdfCraftSaveContract.requireDocument(source.copyOf(source.size-12),PdfCraftPolicy.MAX_BYTES)}.kind)
        assertEquals(PdfCraftFailure.Kind.OUTPUT_INVALID,assertThrows(PdfCraftFailure::class.java){
            PdfCraftSaveContract.requireDocument(ByteArray(100),PdfCraftPolicy.MAX_BYTES)}.kind)
        assertEquals(16*1024*1024,PdfCraftPolicy.limit(false));assertEquals(4*1024*1024,PdfCraftPolicy.limit(true))
        assertEquals(200,PdfCraftPolicy.pageLimit(false));assertEquals(100,PdfCraftPolicy.pageLimit(true))
    }
}
