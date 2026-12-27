package org.example.officeshell

import org.junit.Assert.*
import org.junit.Test
import java.io.InputStream
import java.io.OutputStream

class PdfReadPolicyTest {
    @Test fun portraitLandscapeAndViewportPixelCaps(){
        val portrait=PdfReadPolicy.rasterSize(612,792,1080,2100)
        assertEquals(1080,portrait.width);assertEquals(1398,portrait.height)
        val landscape=PdfReadPolicy.rasterSize(792,612,2400,1080)
        assertEquals(1398,landscape.width);assertEquals(1080,landscape.height)
        val zoom=PdfReadPolicy.rasterSize(612,792,100000,100000)
        assertEquals(2048,zoom.height);assertTrue(zoom.width<=2048)
        assertTrue(zoom.bytes<=16L*1024*1024)
        val giant=PdfReadPolicy.rasterSize(Int.MAX_VALUE,1,Int.MAX_VALUE,Int.MAX_VALUE)
        assertEquals(2048,giant.width);assertEquals(1,giant.height)
        val e=assertThrows(PdfReadFailure::class.java){PdfReadPolicy.rasterSize(0,792,1080,1920)}
        assertEquals(PdfReadFailure.Kind.PAGE_FAILURE,e.kind)
    }
    @Test fun headerProbeSupportsLeadingBytesButNotWrongType(){
        assertTrue(PdfReadPolicy.hasPdfHeader("%PDF-1.7\n".toByteArray()))
        assertTrue(PdfReadPolicy.hasPdfHeader(byteArrayOf(0xef.toByte(),0xbb.toByte(),0xbf.toByte())+"%PDF-2.0".toByteArray()))
        assertFalse(PdfReadPolicy.hasPdfHeader("not a PDF".toByteArray()))
        assertFalse(PdfReadPolicy.hasPdfHeader(ByteArray(1024)+"%PDF-1.7".toByteArray()))
        assertFalse(PdfReadPolicy.hasPdfHeader(byteArrayOf()))
    }
    private class VirtualSource(private var remaining:Long):InputStream() {
        override fun read():Int=if(remaining<=0)-1 else {remaining--;0}
        override fun read(b:ByteArray,off:Int,len:Int):Int {
            if(remaining<=0)return -1
            val n=minOf(remaining,len.toLong()).toInt()
            remaining-=n;return n
        }
    }
    private class CountingSink:OutputStream(){
        var size=0L
        override fun write(b:Int){size++}
        override fun write(b:ByteArray,off:Int,len:Int){size+=len}
    }
    @Test fun largeReaderUsesStreamingAndSeparateEditCap(){
        assertEquals(16*1024*1024,PdfReadPolicy.EDIT_LIMIT)
        assertEquals(256*1024*1024,PdfReadPolicy.READ_LIMIT)
        val large=17L*1024*1024;val sink=CountingSink()
        assertEquals(large,PdfReadPolicy.copyBounded(VirtualSource(large),sink))
        assertEquals(large,sink.size)
        val exact=CountingSink()
        assertEquals(PdfReadPolicy.READ_LIMIT.toLong(),PdfReadPolicy.copyBounded(VirtualSource(PdfReadPolicy.READ_LIMIT.toLong()),exact))
        assertEquals(PdfReadPolicy.READ_LIMIT.toLong(),exact.size)
        val over=CountingSink()
        val e=assertThrows(PdfReadFailure::class.java){
            PdfReadPolicy.copyBounded(VirtualSource(PdfReadPolicy.READ_LIMIT.toLong()+1),over)
        }
        assertEquals(PdfReadFailure.Kind.STORAGE_LIMIT,e.kind)
        assertTrue(over.size<=PdfReadPolicy.READ_LIMIT)
    }
    @Test fun stalledProviderRefusedWithoutSpin(){
        val stalled=object:InputStream(){override fun read()=0;override fun read(b:ByteArray,off:Int,len:Int)=0}
        val e=assertThrows(PdfReadFailure::class.java){PdfReadPolicy.copyBounded(stalled,CountingSink())}
        assertEquals(PdfReadFailure.Kind.READ_IO,e.kind)
    }
}
