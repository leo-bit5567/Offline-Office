package org.example.officeshell

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Reader limits are independent from the stricter lossless editing and copy limits. */
object PdfReadPolicy {
    const val READ_LIMIT:Int=256*1024*1024
    const val EDIT_LIMIT:Int=16*1024*1024
    const val PURE_EDIT_PAGES:Int=128
    const val NATIVE_EDIT_PAGES:Int=16
    const val MAX_BITMAP_SIDE:Int=2048
    const val MAX_BITMAP_PIXELS:Long=2048L*2048L
    const val DISK_RESERVE_BYTES:Long=32L*1024*1024
    const val HEADER_PROBE_BYTES:Int=1024

    data class RasterSize(val width:Int,val height:Int) {
        val bytes:Long get()=width.toLong()*height*4L
    }
    /** Fits the current page to physical pixels, without unbounded zoom allocation. */
    fun rasterSize(pageWidth:Int,pageHeight:Int,requestedWidth:Int,requestedHeight:Int):RasterSize {
        if(pageWidth<=0||pageHeight<=0||requestedWidth<=0||requestedHeight<=0)
            throw PdfReadFailure(PdfReadFailure.Kind.PAGE_FAILURE,"Invalid PDF page or viewport dimensions.")
        val w=pageWidth.toDouble();val h=pageHeight.toDouble()
        val scale=min(min(requestedWidth.toDouble()/w,requestedHeight.toDouble()/h),
            min(min(MAX_BITMAP_SIDE/w,MAX_BITMAP_SIDE/h),sqrt(MAX_BITMAP_PIXELS.toDouble()/(w*h))))
        if(!scale.isFinite()||scale<=0)
            throw PdfReadFailure(PdfReadFailure.Kind.MEMORY_LIMIT,"PDF page is too large to render at this size.")
        val outW=(w*scale).roundToInt().coerceIn(1,min(requestedWidth,MAX_BITMAP_SIDE))
        val outH=(h*scale).roundToInt().coerceIn(1,min(requestedHeight,MAX_BITMAP_SIDE))
        val result=RasterSize(outW,outH)
        if(outW.toLong()*outH>MAX_BITMAP_PIXELS)
            throw PdfReadFailure(PdfReadFailure.Kind.MEMORY_LIMIT,"PDF rendering exceeds the bitmap memory limit.")
        return result
    }
    /** A small leading signature probe; the platform renderer independently validates the full file. */
    fun hasPdfHeader(prefix:ByteArray):Boolean {
        val n=min(prefix.size,HEADER_PROBE_BYTES)
        for(i in 0..n-5)if(prefix[i]=='%'.code.toByte()&&prefix[i+1]=='P'.code.toByte()&&
            prefix[i+2]=='D'.code.toByte()&&prefix[i+3]=='F'.code.toByte()&&prefix[i+4]=='-'.code.toByte())return true
        return false
    }
    /** Bounded streaming copy. Provider SIZE is advisory; never write beyond actual cap. */
    fun copyBounded(input:InputStream,output:OutputStream,limit:Long=READ_LIMIT.toLong(),beforeWrite:(Long)->Unit={}):Long {
        require(limit in 1..READ_LIMIT.toLong())
        val chunk=ByteArray(64*1024);var count=0L
        try{
            while(true){
                val requested=min(chunk.size.toLong(),limit-count+1).toInt()
                val n=input.read(chunk,0,requested)
                if(n<0)break
                if(n==0||n>requested)throw PdfReadFailure(PdfReadFailure.Kind.READ_IO,"The document provider stopped supplying PDF data.")
                if(count>limit-n)throw PdfReadFailure(PdfReadFailure.Kind.STORAGE_LIMIT,"PDF exceeds the 256 MiB reading limit.")
                beforeWrite(count+n);output.write(chunk,0,n);count+=n
            }
            return count
        }finally{chunk.fill(0)}
    }
}

class PdfReadFailure(val kind:Kind,message:String,cause:Throwable?=null):IOException(message,cause) {
    enum class Kind { NOT_PDF,PASSWORD_OR_ENCRYPTION,INVALID_OR_UNSUPPORTED,STORAGE_LIMIT,READ_IO,PAGE_FAILURE,MEMORY_LIMIT,CLOSED }
}

enum class PdfPageContent { TEXT,IMAGE_ONLY,MIXED,NO_TEXT_DETECTED,UNKNOWN }
data class PdfReadPageInfo(val index:Int,val width:Int,val height:Int,val content:PdfPageContent)
