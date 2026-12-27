package org.example.officeshell

import java.io.File
import java.util.Base64

/** Native-to-local editor fallback only, using the exact existing Office chunk
 * bound. Reads the private staged file once; one acknowledged chunk at a time.
 * No arbitrary file URI, content URI, or unbounded document string reaches JS. */
internal object OfficeOpenPump {
    suspend fun send(file:File,limit:Int,token:String,exchange:suspend (String)->Boolean) {
        require(limit==DocxPolicy.LEGACY_MAX_BYTES||limit==DocxPolicy.LARGE_MAX_BYTES)
        require(token.matches(Regex("[0-9a-f-]{36}")))
        require(file.isFile)
        val length=file.length();require(length in 1..limit.toLong())
        val buffer=ByteArray(OfficeTransfer.CHUNK_BYTES)
        try{
            require(exchange("window.OfficeDoc.openStart('$token',$length,$limit)"))
            file.inputStream().use{input->
                var off=0L
                var index=0
                while(off<length){
                    val count=minOf(buffer.size.toLong(),length-off).toInt()
                    var read=0
                    while(read<count){val n=input.read(buffer,read,count-read);require(n>0);read+=n}
                    val bytes=if(count==buffer.size)buffer else buffer.copyOf(count)
                    val encoded=try{Base64.getEncoder().encodeToString(bytes)}finally{if(bytes!==buffer)bytes.fill(0)}
                    require(exchange("window.OfficeDoc.openChunk('$token',$index,'$encoded')"))
                    buffer.fill(0)
                    off+=count;index++
                }
                require(input.read()==-1&&file.length()==length)
                require(exchange("window.OfficeDoc.openEnd('$token',$index)"))
            }
        }finally{buffer.fill(0)}
    }
}
