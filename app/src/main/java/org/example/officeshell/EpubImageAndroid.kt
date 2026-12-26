package org.example.officeshell

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Process
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.activity.result.contract.ActivityResultContracts

/** Existing SAF OpenDocument flow restricted to a local/openable PNG request.
 * EXTRA_LOCAL_ONLY is a provider hint, not a provider/network guarantee. */
internal class EpubLocalPngPicker:ActivityResultContracts.OpenDocument(){
 override fun createIntent(context:Context,input:Array<String>):Intent =
  super.createIntent(context,arrayOf(EpubImagePolicy.MIME)).apply {
   type=EpubImagePolicy.MIME
   addCategory(Intent.CATEGORY_OPENABLE)
   putExtra(Intent.EXTRA_LOCAL_ONLY,true)
  }
}

internal fun readGrantedEpubPng(ctx:Context,uri:Uri):ByteArray {
 val resolver=ctx.contentResolver
 require(ImportPolicy.acceptableUri(uri.scheme,uri.authority)){"Only granted local content documents are supported"}
 val granted=ctx.checkUriPermission(uri,Process.myPid(),Process.myUid(),Intent.FLAG_GRANT_READ_URI_PERMISSION)==PackageManager.PERMISSION_GRANTED
 require(granted&&DocumentsContract.isDocumentUri(ctx,uri)){"PNG picker read grant unavailable"}
 val mime=resolver.getType(uri)
 var size:Long?=null
 resolver.query(uri,arrayOf(OpenableColumns.SIZE),null,null,null)?.use{cursor->
  if(cursor.moveToFirst()){val i=cursor.getColumnIndex(OpenableColumns.SIZE);if(i>=0&&!cursor.isNull(i))size=cursor.getLong(i)}
 }
 require(EpubImagePolicy.acceptedInput(uri.scheme,uri.authority,mime,granted,true,size)){"Only bounded PNG documents are supported"}
 // Never request persistence or write access. Exact PNG payload validation
 // occurs inside the same existing model transaction before mutation.
 return EpubImagePolicy.readBounded(resolver.openInputStream(uri)?:error("Could not read selected PNG"))
}

internal data class EpubRenderedBlock(val text:String,val direction:String,val bitmap:Bitmap?=null,
                                      val selection:EpubImageSelection?=null,val imageError:Boolean=false)
internal data class EpubRenderedChapter(val base:EpubSession.Snapshot,val blocks:List<EpubRenderedBlock>,val richUnavailable:Boolean)

/** Decode only bytes returned by the strict model, never raw XHTML or a URL. */
internal object EpubImageRenderer {
 fun render(snapshot:EpubSession.ImageUiSnapshot):EpubRenderedChapter {
  val rich=snapshot.rich
  if(rich==null||rich.none{it.resourcePath!=null||it.text.startsWith("[Image: ")}){
   // Preserve the previous text grouping/RTL behavior for text-only chapters.
   // When a rich chapter is over budget/unavailable, no image action is exposed.
   val base=snapshot.base.blocks.map{(text,dir)->EpubRenderedBlock(text,dir)}
   return EpubRenderedChapter(snapshot.base,base,rich==null)
  }
  var remaining=EpubImagePolicy.BITMAP_BUDGET
  val blocks=rich.map{item->
   if(item.resourcePath==null)EpubRenderedBlock(item.text,item.direction)
   else {
    val png=item.png()
    val alt=item.text.ifBlank{"Chapter image"}
    var bitmap:Bitmap?=null
    try{
     if(png!=null&&png.size in 1..EpubImagePolicy.ENCODED_CAP&&EpubImagePolicy.canAllocate(item.width,item.height,remaining)){
      val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true;inScaled=false;inSampleSize=1}
      BitmapFactory.decodeByteArray(png,0,png.size,bounds)
      if(bounds.outWidth==item.width&&bounds.outHeight==item.height&&bounds.outMimeType==EpubImagePolicy.MIME){
       val options=BitmapFactory.Options().apply{inScaled=false;inSampleSize=1;inPreferredConfig=Bitmap.Config.ARGB_8888;inMutable=false}
       bitmap=BitmapFactory.decodeByteArray(png,0,png.size,options)
       val decoded=bitmap
       if(decoded!=null&&(decoded.width!=item.width||decoded.height!=item.height||decoded.config!=Bitmap.Config.ARGB_8888||
           decoded.allocationByteCount !in 1..remaining)){
        decoded.recycle();bitmap=null
       }
      }
     }
    }catch(_:Exception){bitmap?.recycle();bitmap=null}
    catch(_:OutOfMemoryError){bitmap?.recycle();bitmap=null}
    finally{png?.fill(0)}
    val decoded=bitmap
    if(decoded==null)EpubRenderedBlock(alt,item.direction,imageError=true)
    else {
     remaining-=decoded.allocationByteCount
     val selected=snapshot.eligible.firstOrNull{it.path==item.resourcePath&&it.digest==item.sha256&&it.width==item.width&&it.height==item.height}
     EpubRenderedBlock(alt,item.direction,decoded,selected)
    }
   }
  }
  return EpubRenderedChapter(snapshot.base,blocks,false)
 }
}
