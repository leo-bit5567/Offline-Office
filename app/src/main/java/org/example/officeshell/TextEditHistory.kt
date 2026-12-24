package org.example.officeshell
/** Small native text undo stack: no duplicate states, at most eight snapshots and 512 KiB UTF-8. */
class TextEditHistory(private val maxEntries:Int=8,private val maxBytes:Int=512*1024) {
    init{require(maxEntries>0&&maxBytes>0)}
    private data class Entry(val text:String,val bytes:Int)
    private val values=ArrayDeque<Entry>()
    private var bytes=0
    val canUndo get()=values.isNotEmpty()
    val retainedBytes get()=bytes
    fun push(previous:String){
        if(values.lastOrNull()?.text==previous)return
        val size=previous.toByteArray(Charsets.UTF_8).size.coerceAtLeast(1)
        if(size>maxBytes){clear();return}
        values.addLast(Entry(previous,size));bytes+=size
        while(values.size>maxEntries || bytes>maxBytes)bytes-=values.removeFirst().bytes
    }
    fun pop():String?{val item=values.removeLastOrNull()?:return null;bytes-=item.bytes;return item.text}
    fun clear(){values.clear();bytes=0}
}
