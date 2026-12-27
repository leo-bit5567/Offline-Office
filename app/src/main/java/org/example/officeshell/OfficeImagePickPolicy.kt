package org.example.officeshell

import java.io.InputStream
import java.io.OutputStream

/** A deliberately small raster-only selection surface for offline WebView editors. */
internal object OfficeImagePickPolicy {
    const val PNG="image/png"
    const val JPEG="image/jpeg"
    const val MAX_BYTES=2*1024*1024
    const val MAX_DIM=2048
    const val MAX_PIXELS=2_500_000L
    val mimeTypes get()=arrayOf(PNG,JPEG)

    fun chooserTypes(types:Array<String>):Array<String> {
        val tokens=types.flatMap{it.split(',')}.map{it.trim().lowercase(java.util.Locale.ROOT)}.filter{it.isNotEmpty()}
        if(tokens.isEmpty()||tokens.any{!it.startsWith("image/")})return emptyArray()
        return mimeTypes.filter{it in tokens||"image/*" in tokens}.toTypedArray()
    }
    fun acceptedTypes(types:Array<String>):Boolean=chooserTypes(types).isNotEmpty()
    fun extension(mime:String?)=when(mime){PNG->"png";JPEG->"jpg";else->null}
    fun acceptsSize(size:Long?)=size==null || size in 1L..MAX_BYTES.toLong()
    fun acceptsDimensions(mime:String,decodedMime:String?,width:Int,height:Int)=
        extension(mime)!=null && decodedMime==mime && width in 1..MAX_DIM && height in 1..MAX_DIM &&
            width.toLong()*height.toLong()<=MAX_PIXELS
    private fun hasMagic(mime:String,header:ByteArray,count:Int):Boolean=when(mime){
        PNG->count>=8 && header.copyOfRange(0,8).contentEquals(byteArrayOf(0x89.toByte(),0x50,0x4e,0x47,0x0d,0x0a,0x1a,0x0a))
        JPEG->count>=3 && (header[0].toInt() and 255)==255 && (header[1].toInt() and 255)==216 && (header[2].toInt() and 255)==255
        else->false
    }

    /** Read the stream once, stage exactly these validated bytes, never re-read the provider URI. */
    fun copyBounded(input:InputStream,output:OutputStream,mime:String):Int {
        require(extension(mime)!=null)
        val chunk=ByteArray(16*1024)
        val header=ByteArray(8)
        var size=0
        var count=0
        try{
            while(true){
                val n=input.read(chunk)
                if(n<0)break
                require(n>0 && n<=chunk.size && size<=MAX_BYTES-n){"Picture exceeds encoded size limit"}
                if(count<header.size){
                    val copy=minOf(n,header.size-count)
                    chunk.copyInto(header,count,0,copy)
                    count+=copy
                }
                output.write(chunk,0,n);size+=n
            }
            require(size>0&&hasMagic(mime,header,count)){"Picture data does not match selected type"}
            output.flush()
            return size
        }finally{chunk.fill(0);header.fill(0)}
    }
}
