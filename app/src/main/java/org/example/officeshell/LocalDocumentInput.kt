package org.example.officeshell

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipException

/** Provider metadata is only a hint. Every actual input is bounded by bytes
 * read, and a complete supported package must pass the independent validator. */
internal object LocalDocumentInput {
    enum class Code { EMPTY, SIZE_LIMIT, STALLED_READ, INCOMPLETE_ZIP, LEGACY_OR_ENCRYPTED, WRONG_FORMAT, ACCESS, READ_FAILED }
    class Refusal(val code:Code,detail:String,cause:Throwable?=null):IllegalArgumentException(detail,cause)
    private val ole=byteArrayOf(0xd0.toByte(),0xcf.toByte(),0x11,0xe0.toByte(),0xa1.toByte(),0xb1.toByte(),0x1a,0xe1.toByte())
    private val zipLocal=byteArrayOf(0x50,0x4b,0x03,0x04)
    private val pdf="%PDF-".toByteArray(Charsets.US_ASCII)
    private val notebook1="ONB1".toByteArray(Charsets.US_ASCII)
    private val notebook2="ONB2".toByteArray(Charsets.US_ASCII)
    private fun starts(bytes:ByteArray,prefix:ByteArray)=bytes.size>=prefix.size&&prefix.indices.all{bytes[it]==prefix[it]}
    private fun sizeLabel(cap:Int)=if(cap>=1024*1024&&cap%(1024*1024)==0)"${cap/(1024*1024)} MiB" else "${cap/1024} KiB"

    /** A short positive read is normal for Android providers. Retry a small
     * bounded number of invalid zero-progress reads, but never silently treat
     * one as EOF or return a partial package. Read one extra byte for the cap. */
    fun copy(input:InputStream,out:OutputStream,cap:Int,preview:Boolean=false,allowEmpty:Boolean=false):Int {
        require(cap in 1..(32*1024*1024))
        val buffer=ByteArray(8192);var total=0;var zeros=0
        while(total<=cap){
            val requested=minOf(buffer.size,cap+1-total)
            if(requested==0)break
            val count=try{input.read(buffer,0,requested)}catch(e:SecurityException){throw Refusal(Code.ACCESS,"File access expired. Choose the file again from local storage.",e)}
                catch(e:IOException){throw Refusal(Code.READ_FAILED,"The file could not be completely read. Download or copy it to local storage, then try again.",e)}
            if(count==-1)break
            if(count==0){if(++zeros>=3)throw Refusal(Code.STALLED_READ,"The file provider stopped sending data. Download or copy the full file locally and try again.");continue}
            if(count<0||count>requested)throw Refusal(Code.READ_FAILED,"The file provider returned an invalid read. Choose a local copy.")
            zeros=0;total+=count
            if(total>cap&&!preview)throw Refusal(Code.SIZE_LIMIT,"File exceeds the safe ${sizeLabel(cap)} limit on this device.")
            out.write(buffer,0,count)
        }
        if(total==0&&!allowEmpty)throw Refusal(Code.EMPTY,"The selected file is empty. Download or select the complete document.")
        return total
    }
    fun read(input:InputStream,cap:Int,preview:Boolean=false,allowEmpty:Boolean=false):ByteArray {
        val out=ByteArrayOutputStream(minOf(cap,32*1024));copy(input,out,cap,preview,allowEmpty);return out.toByteArray()
    }
    fun requireZip(file:File,label:String) {
        val head=file.inputStream().use{input->val b=ByteArray(8);var n=0;while(n<b.size){val k=input.read(b,n,b.size-n);if(k<=0)break;n+=k};b.copyOf(n)}
        if(head.isEmpty())throw Refusal(Code.EMPTY,"The selected $label file is empty. Download or select the complete document.")
        if(starts(head,ole))throw Refusal(Code.LEGACY_OR_ENCRYPTED,"This is an older binary Office file or an encrypted document, not an editable $label package. Open it in a compatible editor and save an unencrypted modern copy.")
        if(starts(head,zipLocal))return
        if(starts(head,pdf)||starts(head,notebook1)||starts(head,notebook2))throw Refusal(Code.WRONG_FORMAT,"The file contents do not match $label. Choose the correct PDF or notebook file format.")
        if(head.size<4||head[0]==0x50.toByte()&&head[1]==0x4b.toByte())throw brokenZip(label)
        throw Refusal(Code.WRONG_FORMAT,"The file is not a valid $label package. Make sure it was saved in that format, rather than only renamed.")
    }
    fun brokenZip(label:String,cause:Throwable?=null)=Refusal(Code.INCOMPLETE_ZIP,"The $label archive is incomplete or damaged. Download or copy the complete document again, or open a known-good copy. Original unchanged.",cause)
    fun wrongOfficeKind(label:String,actual:String)=Refusal(Code.WRONG_FORMAT,"This file contains a $actual package rather than $label. Choose the correct file extension; renaming alone does not convert a document.")
    fun userDetail(error:Throwable):String {
        var e:Throwable?=error
        val chain=mutableListOf<Throwable>()
        repeat(8){val current=e?:return@repeat;if(current in chain)return@repeat;chain+=current;e=current.cause}
        chain.filterIsInstance<Refusal>().firstOrNull()?.let{return it.message.orEmpty()}
        if(chain.any{it is SecurityException||it is FileNotFoundException})return "File access is unavailable. Choose the existing file again from local storage."
        if(chain.any{it is ZipException})return brokenZip("document").message.orEmpty()
        return error.message?.take(180)?.takeIf{it.isNotBlank()}?:"Unable to open this file safely. Original unchanged."
    }
}
