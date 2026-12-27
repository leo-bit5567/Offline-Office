package org.example.officeshell

import java.io.IOException
import java.security.MessageDigest

/** PDFCraft is a separate, local WebView editing route. Larger PDFs remain
 * available in the existing 256 MiB file-backed native reader. */
object PdfCraftPolicy {
    const val MAX_BYTES:Int=16*1024*1024
    const val LOW_RAM_BYTES:Int=4*1024*1024
    const val MAX_PAGES:Int=200
    const val LOW_RAM_PAGES:Int=100

    fun limit(lowRam:Boolean):Int=if(lowRam)LOW_RAM_BYTES else MAX_BYTES
    fun pageLimit(lowRam:Boolean):Int=if(lowRam)LOW_RAM_PAGES else MAX_PAGES
    /** Cheap UI selection only; native SHA/action preflight is performed on IO
     * immediately before the WebView receives its exact local staged bytes. */
    fun eligible(session:PdfSession,lowRam:Boolean):Boolean=
        session.sourceSize in 40L..limit(lowRam).toLong()&&session.reader.pageCount in 1..pageLimit(lowRam)&&
            session.staged.isFile&&session.staged.length()==session.sourceSize

    fun prepare(session:PdfSession,lowRam:Boolean):String {
        if(!eligible(session,lowRam))throw PdfCraftFailure(PdfCraftFailure.Kind.LIMIT,
            "This PDF remains readable in the native viewer; PDFCraft editing exceeds its device limits.")
        val source=session.readEditSource()
        try{
            PdfCraftSaveContract.requireDocument(source,limit(lowRam))
            return PdfCraftSaveContract.sha256(source)
        }finally{source.fill(0)}
    }
}

class PdfCraftFailure(val kind:Kind,message:String,cause:Throwable?=null):IOException(message,cause){
    enum class Kind { LIMIT,SOURCE_CHANGED,ACTIVE_CONTENT,UNVERIFIED_CONTAINER,NOOP_MISMATCH,OUTPUT_INVALID,PAGE_COUNT }
}

/** Pure bounded save-side proof, separately testable from Android rendering. */
object PdfCraftSaveContract {
    data class Proof(val outputSha:String,val exactOriginal:Boolean,val expectedPageCount:Int)
    fun sha256(bytes:ByteArray):String=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){
        val n=it.toInt() and 255
        "0123456789abcdef"[n ushr 4].toString()+"0123456789abcdef"[n and 15]
    }
    fun requireDocument(bytes:ByteArray,maxBytes:Int){
        if(bytes.size !in 40..maxBytes)
            throw PdfCraftFailure(PdfCraftFailure.Kind.LIMIT,"PDFCraft input or output exceeds the device size limit.")
        // Exact first-byte signature matches the pinned WebView transport.
        if(!(bytes[0]=='%'.code.toByte()&&bytes[1]=='P'.code.toByte()&&bytes[2]=='D'.code.toByte()&&
                bytes[3]=='F'.code.toByte()&&bytes[4]=='-'.code.toByte()))
            throw PdfCraftFailure(PdfCraftFailure.Kind.OUTPUT_INVALID,"The supplied bytes are not a verified PDF.")
        try{PdfCraftActionGate.requireInactive(bytes)}
        catch(e:PdfCraftActionGate.Refused){
            val active=e.reason==PdfCraftActionGate.Reason.ACTIVE_OR_PROTECTED
            throw PdfCraftFailure(if(active)PdfCraftFailure.Kind.ACTIVE_CONTENT else PdfCraftFailure.Kind.UNVERIFIED_CONTAINER,
                if(active)"PDFCraft editing cannot safely carry active actions, attachments or protected content. Original unchanged."
                else "The PDF container could not be independently verified for PDFCraft editing. Original unchanged.",e)
        }catch(e:OutOfMemoryError){
            throw PdfCraftFailure(PdfCraftFailure.Kind.LIMIT,"Not enough memory to verify this PDF safely.",e)
        }
    }
    /**
     * The immutable staged source SHA must still match native open. For an
     * untouched document, the output is required to be byte-for-byte equal,
     * not just semantically equivalent or reserialized by the web engine.
     * Dirty includes any edit since the original was opened, even after a prior
     * verified copy; unchanged repeated copies of the edited state are allowed.
     */
    fun prove(original:ByteArray,expectedSourceSha:String,output:ByteArray,changeClaim:Boolean,
              originalPageCount:Int,expectedPageCount:Int,lowRam:Boolean):Proof {
        val cap=PdfCraftPolicy.limit(lowRam);val pages=PdfCraftPolicy.pageLimit(lowRam)
        if(original.size !in 40..cap||output.size !in 40..minOf(cap,SafCopyGate.MAX_BYTES)||
            originalPageCount !in 1..pages||expectedPageCount !in 1..pages)
            throw PdfCraftFailure(PdfCraftFailure.Kind.LIMIT,"PDFCraft copy exceeds the verified device limits.")
        if(!expectedSourceSha.matches(Regex("[a-f0-9]{64}"))||sha256(original)!=expectedSourceSha)
            throw PdfCraftFailure(PdfCraftFailure.Kind.SOURCE_CHANGED,"The private original changed; reopen it before Save Copy.")
        val same=original.contentEquals(output)
        if(!changeClaim&&!same)
            throw PdfCraftFailure(PdfCraftFailure.Kind.NOOP_MISMATCH,"An untouched PDF must save the exact original bytes. Copy not prepared.")
        if((same||!changeClaim)&&expectedPageCount!=originalPageCount)
            throw PdfCraftFailure(PdfCraftFailure.Kind.PAGE_COUNT,"An unchanged PDF cannot have a different page count.")
        // Validate the original independently again and the actually returned
        // object container; no strict old native image/font/page edit profiles.
        requireDocument(original,cap)
        if(!same)requireDocument(output,cap)
        return Proof(sha256(output),same,expectedPageCount)
    }
    fun requireReopenedPageCount(proof:Proof,actualCount:Int){
        if(proof.expectedPageCount!=actualCount)
            throw PdfCraftFailure(PdfCraftFailure.Kind.PAGE_COUNT,"The prepared PDF page count does not match the editor snapshot. Copy not prepared.")
    }
}
