package org.example.officeshell

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

/**
 * Native copy boundary: never hand WebView transfer bytes to the SAF saver
 * until the immutable source, exact no-op, bounded active/container policy,
 * and actual platform PDF reopen/page count have verified. The caller still
 * must use the existing distinct-document SafDocumentCopy/SafCopyGate and
 * acknowledge success only after exact destination readback.
 */
object PdfCraftExportValidator {
    fun validate(source:PdfSession,expectedSourceSha:String,output:ByteArray,changeClaim:Boolean,
                 expectedPageCount:Int,lowRam:Boolean){
        if(!PdfCraftPolicy.eligible(source,lowRam))
            throw PdfCraftFailure(PdfCraftFailure.Kind.LIMIT,"PDFCraft copy exceeds its verified device limits.")
        val original=source.readEditSource()
        val proof=try{
            PdfCraftSaveContract.prove(original,expectedSourceSha,output,changeClaim,source.reader.pageCount,expectedPageCount,lowRam)
        }finally{original.fill(0)}
        var file:File?=null
        try{
            val parent=source.staged.parentFile?:throw IOException("Private PDF staging directory unavailable")
            if(!parent.isDirectory)throw IOException("Private PDF staging directory unavailable")
            val temporary=File.createTempFile("pdfcraft-verified-copy-",".pdf",parent)
            file=temporary
            FileOutputStream(temporary).use{out->out.write(output);out.flush();out.fd.sync()}
            // Read back the exact private stage that the platform decoder opens.
            val digest=MessageDigest.getInstance("SHA-256")
            val buffer=ByteArray(64*1024);var total=0L
            try{
                temporary.inputStream().use{input->
                    while(true){val n=input.read(buffer);if(n<0)break
                        if(n<=0||total>output.size.toLong()-n)throw IOException("Private PDF stage readback mismatch")
                        digest.update(buffer,0,n);total+=n}
                }
            }finally{buffer.fill(0)}
            val hex=digest.digest().joinToString(""){v->val n=v.toInt() and 255;"0123456789abcdef"[n ushr 4].toString()+"0123456789abcdef"[n and 15]}
            if(total!=output.size.toLong()||hex!=proof.outputSha)
                throw PdfCraftFailure(PdfCraftFailure.Kind.OUTPUT_INVALID,"Private PDF copy readback did not match the editor snapshot.")
            // Check the actual native reader, not only web metadata. Opening
            // one page at a time validates page availability without raster
            // bitmaps or an unbounded whole-document image allocation.
            PdfReadDocument.open(temporary).use{reader->
                PdfCraftSaveContract.requireReopenedPageCount(proof,reader.pageCount)
                for(i in 0 until reader.pageCount)reader.pageInfo(i,false)
            }
            if(!source.staged.isFile||source.staged.length()!=source.sourceSize)
                throw PdfCraftFailure(PdfCraftFailure.Kind.SOURCE_CHANGED,"The original session closed before copy verification.")
        }catch(e:PdfCraftFailure){throw e}
         catch(e:IOException){throw PdfCraftFailure(PdfCraftFailure.Kind.OUTPUT_INVALID,"The prepared PDF could not be reopened and verified. Original unchanged.",e)}
         catch(e:OutOfMemoryError){throw PdfCraftFailure(PdfCraftFailure.Kind.LIMIT,"Not enough memory to verify the prepared PDF copy.",e)}
         catch(e:Exception){throw PdfCraftFailure(PdfCraftFailure.Kind.OUTPUT_INVALID,"The prepared PDF could not be verified. Original unchanged.",e)}
        finally{file?.delete()}
    }
    fun validate(source:PdfSession,expectedSourceSha:String,output:ByteArray,changeClaim:Boolean)=
        validate(source,expectedSourceSha,output,changeClaim,source.reader.pageCount,false)
}
