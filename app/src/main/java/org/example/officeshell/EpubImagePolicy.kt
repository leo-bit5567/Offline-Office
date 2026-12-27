package org.example.officeshell

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.atomic.AtomicReference

/** Immutable identity from the current verified chapter preview, never from a filename guess. */
internal data class EpubImageSelection(val chapter:String,val path:String,val digest:String,val width:Int,val height:Int,val fit:Boolean=false,val insertion:Boolean=false,val alt:String="",val channels:Int=4) {
 init {
  require(chapter.isNotEmpty()&&alt.length<=512&&channels in 3..4)
  if(insertion)require(path.isEmpty()&&digest.isEmpty()&&width==0&&height==0&&fit)
  else{require(path.endsWith(".png")&&digest.matches(Regex("[0-9a-f]{64}")));require(EpubImagePolicy.validDimensions(width,height))}
 }
}

/** One non-persisted picker ticket, bound to exact active owner, recovery coordinator, hot tab and revision. */
internal class EpubImagePickTicket(val owner:Any,val recovery:Any,val tabId:String,val revision:Long,val selection:EpubImageSelection) {
 private enum class Phase { WAITING,READING,COMMITTED,CANCELLED }
 private val phase=AtomicReference(Phase.WAITING)
 private fun matches(owner:Any?,recovery:Any?,tabId:String?,revision:Long)=this.owner===owner&&this.recovery===recovery&&this.tabId==tabId&&this.revision==revision
 fun start(owner:Any?,recovery:Any?,tabId:String?,revision:Long)=matches(owner,recovery,tabId,revision)&&phase.compareAndSet(Phase.WAITING,Phase.READING)
 fun waiting()=phase.get()==Phase.WAITING
 fun reading(owner:Any?,recovery:Any?,tabId:String?,revision:Long)=matches(owner,recovery,tabId,revision)&&workerActive()
 fun workerActive()=phase.get()==Phase.READING
 fun committed()=phase.compareAndSet(Phase.READING,Phase.COMMITTED)
 fun completed(owner:Any?,recovery:Any?,tabId:String?,revision:Long)=matches(owner,recovery,tabId,revision)&&phase.get()==Phase.COMMITTED
 fun cancel(){phase.set(Phase.CANCELLED)}
}

/** Platform-free input and render budgets, used by the Android adapter and JVM controls. */
internal object EpubImagePolicy {
 const val MIME="image/png"
 const val ENCODED_CAP=2*1024*1024
 const val BITMAP_BUDGET=8*1024*1024
 fun validDimensions(w:Int,h:Int)=w in 1..1024&&h in 1..1024&&w.toLong()*h<=1024*1024
 fun canAllocate(w:Int,h:Int,remaining:Int)=validDimensions(w,h)&&remaining in 0..BITMAP_BUDGET&&4L*w*h<=remaining
 fun acceptedInput(scheme:String?,authority:String?,mime:String?,granted:Boolean,document:Boolean,declaredSize:Long?)=
  scheme=="content"&&!authority.isNullOrBlank()&&mime==MIME&&granted&&document&&
  (declaredSize==null||declaredSize in 1..ENCODED_CAP.toLong())
 fun acceptedImport(scheme:String?,authority:String?,mime:String?,granted:Boolean,document:Boolean,declaredSize:Long?)=
  scheme=="content"&&!authority.isNullOrBlank()&&mime in setOf("image/png","image/jpeg")&&granted&&document&&
  (declaredSize==null||declaredSize in 1..ENCODED_CAP.toLong())
 fun readBounded(input:InputStream):ByteArray {
  input.use{stream->
   val out=ByteArrayOutputStream();val buf=ByteArray(8192)
   while(true){
    val n=stream.read(buf);if(n<0)break
    require(n>0&&out.size()<=ENCODED_CAP-n){"PNG input exceeds limit or read stalled"}
    out.write(buf,0,n)
   }
   require(out.size()>0){"Empty PNG"};return out.toByteArray()
  }
 }
}
