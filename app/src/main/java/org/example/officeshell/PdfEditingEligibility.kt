package org.example.officeshell

import org.example.officeshell.pdf.NativePdf
import java.io.IOException

enum class PdfEditReason { READY,TOO_LARGE,TOO_MANY_PAGES,UNSUPPORTED_STRUCTURE,NO_EDITABLE_OBJECTS,ENGINE_UNAVAILABLE,READ_IO }
data class PdfEditAvailability(
    val reason:PdfEditReason,val message:String,
    val pure:PdfContentEditor.Inspection?=null,
    val modern:PdfContentEditor.Inspection?=null,
    val legacyRows:List<String> = emptyList(),
    val sourceHash:String?=null
) {val ready:Boolean get()=reason==PdfEditReason.READY}

/** Explicit edit eligibility is separate from making a valid PDF readable. */
object PdfEditingEligibility {
    fun inspect(book:PdfSession):PdfEditAvailability {
        if(book.sourceSize>PdfSession.EDIT_LIMIT)return PdfEditAvailability(PdfEditReason.TOO_LARGE,
            "This PDF is open for reading. Verified object editing is limited to 16 MiB; the original can still be viewed.")
        if(book.reader.pageCount>PdfReadPolicy.PURE_EDIT_PAGES)return PdfEditAvailability(PdfEditReason.TOO_MANY_PAGES,
            "This PDF is open for reading. Its page count exceeds the verified editing limit.")
        var pure:PdfContentEditor.Inspection?=null
        var modern:PdfContentEditor.Inspection?=null
        var legacy=emptyList<String>()
        var nativeUnavailable=false
        try{
            val source=book.readEditSource()
            try{
                pure=try{PdfContentEditor.inspect(source)}catch(_:IllegalArgumentException){null}
                if(book.reader.pageCount<=PdfReadPolicy.NATIVE_EDIT_PAGES&&pure?.nativeTextSafe==true){
                    legacy=try{NativePdf.enumerate(source).toList()}catch(_:IllegalArgumentException){emptyList()}
                        catch(_:LinkageError){nativeUnavailable=true;emptyList()}
                }
                if(book.reader.pageCount<=PdfReadPolicy.NATIVE_EDIT_PAGES&&pure?.targets.isNullOrEmpty()&&legacy.isEmpty()){
                    modern=try{ModernPdfEditor.inspect(source)}catch(_:IllegalArgumentException){null}
                        catch(_:LinkageError){nativeUnavailable=true;null}
                }
            }finally{source.fill(0)}
        }catch(_:IOException){return PdfEditAvailability(PdfEditReason.READ_IO,"The PDF reader is open, but its private edit source could not be read. Reopen it before trying edits.")
        }catch(_:OutOfMemoryError){return PdfEditAvailability(PdfEditReason.TOO_LARGE,"The PDF reader is open. There is not enough memory for safe object editing.")
        }catch(_:Exception){return PdfEditAvailability(PdfEditReason.UNSUPPORTED_STRUCTURE,"The PDF is readable, but verified editing is unavailable for its structure. Original unchanged.")}
        val hash=pure?.sourceHash?:modern?.sourceHash
        if(!pure?.targets.isNullOrEmpty()||!modern?.targets.isNullOrEmpty()||legacy.isNotEmpty())
            return PdfEditAvailability(PdfEditReason.READY,"Verified editable objects are available. Changes are saved only to a separate copy.",pure,modern,legacy,hash)
        val reason=when{
            nativeUnavailable->PdfEditReason.ENGINE_UNAVAILABLE
            pure!=null->PdfEditReason.NO_EDITABLE_OBJECTS
            else->PdfEditReason.UNSUPPORTED_STRUCTURE
        }
        val message=when(reason){
            PdfEditReason.ENGINE_UNAVAILABLE->"This PDF is readable. The native object editor is unavailable on this device."
            PdfEditReason.NO_EDITABLE_OBJECTS->"This PDF is readable. No verified editable objects were found."
            else->"This PDF is readable, but its structure is not supported for verified object editing."
        }
        return PdfEditAvailability(reason,message,pure,modern,legacy,hash)
    }
    fun inspectModern(book:PdfSession):PdfContentEditor.Inspection? {
        if(book.reader.pageCount>PdfReadPolicy.NATIVE_EDIT_PAGES||book.sourceSize>PdfSession.EDIT_LIMIT)return null
        val bytes=try{book.readEditSource()}catch(_:IOException){return null}
        return try{ModernPdfEditor.inspect(bytes)}catch(_:IllegalArgumentException){null}catch(_:LinkageError){null}
         catch(_:Exception){null}catch(_:OutOfMemoryError){null}finally{bytes.fill(0)}
    }
}
