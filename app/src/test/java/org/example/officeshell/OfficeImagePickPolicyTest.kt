package org.example.officeshell

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class OfficeImagePickPolicyTest {
    @Test fun acceptOnlyRasterChooserRequests(){
        assertTrue(OfficeImagePickPolicy.acceptedTypes(arrayOf("image/png,image/jpeg,image/webp")))
        assertTrue(OfficeImagePickPolicy.acceptedTypes(arrayOf("image/*")))
        assertArrayEquals(arrayOf(OfficeImagePickPolicy.PNG),OfficeImagePickPolicy.chooserTypes(arrayOf("image/png")))
        assertFalse(OfficeImagePickPolicy.acceptedTypes(arrayOf("*/*")))
        assertFalse(OfficeImagePickPolicy.acceptedTypes(arrayOf("image/svg+xml")))
        assertFalse(OfficeImagePickPolicy.acceptedTypes(arrayOf("image/png","application/pdf")))
        assertFalse(OfficeImagePickPolicy.acceptedTypes(emptyArray()))
    }
    @Test fun rejectMismatchedAndOversizedStreams(){
        val p=OfficeImagePickPolicy
        val png=byteArrayOf(0x89.toByte(),0x50,0x4e,0x47,0x0d,0x0a,0x1a,0x0a,0x01)
        val jpeg=byteArrayOf(0xff.toByte(),0xd8.toByte(),0xff.toByte(),0x01)
        for((mime,bytes) in listOf(p.PNG to png,p.JPEG to jpeg)){
            val out=ByteArrayOutputStream()
            assertEquals(bytes.size,p.copyBounded(ByteArrayInputStream(bytes),out,mime))
            assertArrayEquals(bytes,out.toByteArray())
        }
        assertThrows(IllegalArgumentException::class.java){p.copyBounded(ByteArrayInputStream(png),ByteArrayOutputStream(),p.JPEG)}
        assertThrows(IllegalArgumentException::class.java){p.copyBounded(ByteArrayInputStream(png.copyOf(p.MAX_BYTES+1)),ByteArrayOutputStream(),p.PNG)}
        assertFalse(p.acceptsSize(0));assertTrue(p.acceptsSize(null));assertFalse(p.acceptsSize(p.MAX_BYTES+1L))
    }
    @Test fun enforceDecodeBoundsAndMime(){
        val p=OfficeImagePickPolicy
        assertTrue(p.acceptsDimensions(p.PNG,p.PNG,1024,1024))
        assertTrue(p.acceptsDimensions(p.JPEG,p.JPEG,2048,1200))
        assertFalse(p.acceptsDimensions(p.PNG,p.JPEG,1,1))
        assertFalse(p.acceptsDimensions(p.PNG,p.PNG,2048,2048))
        assertFalse(p.acceptsDimensions(p.JPEG,p.JPEG,0,1))
        assertFalse(p.acceptsDimensions(p.JPEG,p.JPEG,2049,1))
    }
}
