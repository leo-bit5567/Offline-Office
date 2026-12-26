package org.example.officeshell

import java.io.ByteArrayInputStream
import java.io.InputStream
import org.junit.Assert.*
import org.junit.Test

class EpubImageUiPolicyTest {
 private fun selection()=EpubImageSelection("OEBPS/one.xhtml","OEBPS/chart.png","a".repeat(64),800,480)
 @Test fun exactLocalDocumentPngAndReadGrantRequired(){
  fun accept(s:String?="content",a:String?="fixture",m:String?="image/png",g:Boolean=true,d:Boolean=true,z:Long?=4)=EpubImagePolicy.acceptedInput(s,a,m,g,d,z)
  assertTrue(accept());assertTrue(accept(z=null))
  assertFalse(accept(s="file"));assertFalse(accept(s="https"));assertFalse(accept(a=""));assertFalse(accept(m="image/jpeg"))
  assertFalse(accept(m="application/octet-stream"));assertFalse(accept(g=false));assertFalse(accept(d=false))
  assertFalse(accept(z=0));assertFalse(accept(z=-1));assertFalse(accept(z=EpubImagePolicy.ENCODED_CAP.toLong()+1))
 }
 @Test fun boundedPngStreamClosesAndRefusesStallsOrOversize(){
  var closed=false;val exact=ByteArray(EpubImagePolicy.ENCODED_CAP){7}
  val input=object:ByteArrayInputStream(exact){override fun close(){closed=true}}
  assertArrayEquals(exact,EpubImagePolicy.readBounded(input));assertTrue(closed)
  assertThrows(IllegalArgumentException::class.java){EpubImagePolicy.readBounded(ByteArrayInputStream(ByteArray(0)))}
  assertThrows(IllegalArgumentException::class.java){EpubImagePolicy.readBounded(ByteArrayInputStream(ByteArray(exact.size+1)))}
  closed=false;val stalled=object:InputStream(){override fun read()=0;override fun read(b:ByteArray,off:Int,len:Int)=0;override fun close(){closed=true}}
  assertThrows(IllegalArgumentException::class.java){EpubImagePolicy.readBounded(stalled)};assertTrue(closed)
 }
 @Test fun strictBitmapDimensionsAndAggregateAllocation(){
  assertTrue(EpubImagePolicy.canAllocate(1024,1024,EpubImagePolicy.BITMAP_BUDGET))
  assertTrue(EpubImagePolicy.canAllocate(1024,1024,4*1024*1024))
  assertFalse(EpubImagePolicy.canAllocate(1024,1024,4*1024*1024-1));assertFalse(EpubImagePolicy.canAllocate(1025,1,EpubImagePolicy.BITMAP_BUDGET))
  assertFalse(EpubImagePolicy.canAllocate(Int.MAX_VALUE,1,EpubImagePolicy.BITMAP_BUDGET));assertFalse(EpubImagePolicy.canAllocate(0,8,EpubImagePolicy.BITMAP_BUDGET))
  assertThrows(IllegalArgumentException::class.java){selection().copy(digest="stale")}
  assertThrows(IllegalArgumentException::class.java){selection().copy(width=1025)}
 }
 @Test fun exactOwnerRecoveryTabRevisionAndSinglePickerResult(){
  val owner=Any();val recovery=Any();val ticket=EpubImagePickTicket(owner,recovery,"tab",7,selection())
  assertTrue(ticket.waiting());assertFalse(ticket.start(Any(),recovery,"tab",7));assertFalse(ticket.start(owner,Any(),"tab",7))
  assertFalse(ticket.start(owner,recovery,"other",7));assertFalse(ticket.start(owner,recovery,"tab",8))
  assertTrue(ticket.start(owner,recovery,"tab",7));assertFalse(ticket.start(owner,recovery,"tab",7));assertTrue(ticket.workerActive())
  assertFalse(ticket.reading(owner,recovery,"tab",8));assertTrue(ticket.reading(owner,recovery,"tab",7))
  assertTrue(ticket.committed());assertFalse(ticket.workerActive());assertFalse(ticket.committed())
  assertTrue(ticket.completed(owner,recovery,"tab",7));assertFalse(ticket.completed(owner,recovery,"tab",8))
 }
 @Test fun cancelledOrOrphanedPickerCannotStartOrCommit(){
  val owner=Any();val recovery=Any();val waiting=EpubImagePickTicket(owner,recovery,"tab",1,selection())
  waiting.cancel();assertFalse(waiting.start(owner,recovery,"tab",1));assertFalse(waiting.committed())
  val reading=EpubImagePickTicket(owner,recovery,"tab",1,selection());assertTrue(reading.start(owner,recovery,"tab",1))
  reading.cancel();assertFalse(reading.workerActive());assertFalse(reading.committed());assertFalse(reading.completed(owner,recovery,"tab",1))
 }
}
