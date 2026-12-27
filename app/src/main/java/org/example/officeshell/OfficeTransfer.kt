package org.example.officeshell

import java.util.Base64

/** Exact bounded transfer from the local editor, acknowledged one chunk at a
 * time. Owned by one controller/request; never allocates whole-file Base64. */
internal class OfficeTransfer(private val limit:Int) {
    companion object {
        const val CHUNK_BYTES = 96 * 1024
        const val MAX_CHUNK_BASE64 = CHUNK_BYTES / 3 * 4
        const val MAX_CHUNK_MESSAGE = MAX_CHUNK_BASE64 + 1024
    }
    private var owner:String?=null
    private var bytes:ByteArray?=null
    private var offset=0
    private var sequence=0
    fun active(id:String)=owner==id
    fun begin(id:String,total:Int) {
        require(owner==null && id.isNotEmpty() && total in 1..limit){"Invalid Office transfer size or state"}
        bytes=ByteArray(total);owner=id;offset=0;sequence=0
    }
    fun append(id:String,index:Int,data:String) {
        require(active(id)&&index==sequence){"Out-of-order Office transfer"}
        val destination=checkNotNull(bytes)
        val expected=minOf(CHUNK_BYTES,destination.size-offset)
        require(expected>0 && data.length==((expected+2)/3)*4){"Invalid Office chunk size"}
        val decoded=Base64.getDecoder().decode(data)
        try {
            require(decoded.size==expected){"Invalid Office chunk length"}
            decoded.copyInto(destination,offset);offset+=expected;sequence++
        } finally {decoded.fill(0)}
    }
    /** Ownership of the sole whole-file byte array is moved to the caller. */
    fun finish(id:String,count:Int):ByteArray {
        require(active(id)&&count==sequence&&offset==bytes?.size){"Incomplete Office transfer"}
        val result=checkNotNull(bytes);bytes=null;owner=null;offset=0;sequence=0
        return result
    }
    fun abort(id:String?=null) {
        if(id!=null&&!active(id))return
        bytes?.fill(0);bytes=null;owner=null;offset=0;sequence=0
    }
}
