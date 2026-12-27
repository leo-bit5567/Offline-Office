package org.example.officeshell

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Color
import android.net.Uri
import android.os.Process
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/** Existing SAF OpenDocument flow restricted to a local/openable PNG request.
 * EXTRA_LOCAL_ONLY is a provider hint, not a provider/network guarantee. */
internal class EpubLocalPngPicker:ActivityResultContracts.OpenDocument(){
 override fun createIntent(context:Context,input:Array<String>):Intent =
  super.createIntent(context,if(input.contains("image/jpeg"))arrayOf(EpubImagePolicy.MIME,"image/jpeg") else arrayOf(EpubImagePolicy.MIME)).apply {
   type=if(input.contains("image/jpeg"))"image/*" else EpubImagePolicy.MIME
   addCategory(Intent.CATEGORY_OPENABLE)
   putExtra(Intent.EXTRA_LOCAL_ONLY,true)
  }
}

internal fun readGrantedEpubPng(ctx:Context,uri:Uri):ByteArray = readGrantedEpubPicture(ctx,uri,null)
internal fun readGrantedEpubPicture(ctx:Context,uri:Uri,selection:EpubImageSelection?):ByteArray {
 val resolver=ctx.contentResolver
 require(ImportPolicy.acceptableUri(uri.scheme,uri.authority)){"Only granted local content documents are supported"}
 val granted=ctx.checkUriPermission(uri,Process.myPid(),Process.myUid(),Intent.FLAG_GRANT_READ_URI_PERMISSION)==PackageManager.PERMISSION_GRANTED
 require(granted&&DocumentsContract.isDocumentUri(ctx,uri)){"PNG picker read grant unavailable"}
 val mime=resolver.getType(uri)
 var size:Long?=null
 resolver.query(uri,arrayOf(OpenableColumns.SIZE),null,null,null)?.use{cursor->
  if(cursor.moveToFirst()){val i=cursor.getColumnIndex(OpenableColumns.SIZE);if(i>=0&&!cursor.isNull(i))size=cursor.getLong(i)}
 }
 val convert=selection?.fit==true
 require(if(convert)EpubImagePolicy.acceptedImport(uri.scheme,uri.authority,mime,granted,true,size) else EpubImagePolicy.acceptedInput(uri.scheme,uri.authority,mime,granted,true,size)){"Only bounded local PNG/JPEG documents are supported"}
 // Never request persistence or write access. Exact PNG payload validation
 // occurs inside the same existing model transaction before mutation.
 val raw=EpubImagePolicy.readBounded(resolver.openInputStream(uri)?:error("Could not read selected image"))
 if(!convert)return raw
 try{return convertPicture(raw,requireNotNull(mime),requireNotNull(selection))}finally{raw.fill(0)}
}

/** The picker source is explicitly selected, size/mime/grant checked. Decode at bounded size,
 * fit without crop, encode metadata-free strict PNG. The model repeats package validation. */
private fun convertPicture(raw:ByteArray,mime:String,selection:EpubImageSelection):ByteArray {
 val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true;inScaled=false}
 BitmapFactory.decodeByteArray(raw,0,raw.size,bounds)
 require(bounds.outMimeType==mime&&bounds.outWidth in 1..4096&&bounds.outHeight in 1..4096&&bounds.outWidth.toLong()*bounds.outHeight<=16L*1024*1024){"Image dimensions or type exceed import limits"}
 var sample=1;while((bounds.outWidth+sample-1)/sample>1024||(bounds.outHeight+sample-1)/sample>1024)sample*=2
 val options=BitmapFactory.Options().apply{inScaled=false;inSampleSize=sample;inPreferredConfig=Bitmap.Config.ARGB_8888;inMutable=false}
 val decoded=BitmapFactory.decodeByteArray(raw,0,raw.size,options)?:error("Cannot decode image")
 try{
  require(EpubImagePolicy.validDimensions(decoded.width,decoded.height)&&decoded.allocationByteCount<=4*1024*1024){"Image decode limit"}
  val size=if(selection.insertion)EpubImageFitPolicy.fit(decoded.width,decoded.height,minOf(decoded.width,640),minOf(decoded.height,640)) else EpubImageFitPolicy.Fit(selection.width,selection.height)
  val fitted=EpubImageFitPolicy.fit(decoded.width,decoded.height,size.width,size.height)
  val result=Bitmap.createBitmap(size.width,size.height,Bitmap.Config.ARGB_8888)
  try{
   val canvas=Canvas(result);canvas.drawColor(if(selection.channels==3)Color.WHITE else Color.TRANSPARENT)
   val left=(size.width-fitted.width)/2;val top=(size.height-fitted.height)/2
   canvas.drawBitmap(decoded,null,Rect(left,top,left+fitted.width,top+fitted.height),Paint(Paint.FILTER_BITMAP_FLAG))
   val pixels=IntArray(size.width*size.height);try{result.getPixels(pixels,0,size.width,0,0,size.width,size.height);return EpubPng.encodeArgb(size.width,size.height,selection.channels,pixels)}finally{pixels.fill(0)}
  }finally{result.recycle()}
 }finally{decoded.recycle()}
}

internal data class EpubRenderedBlock(val text:String,val direction:String,val bitmap:Bitmap?=null,
                                      val selection:EpubImageSelection?=null,val imageError:Boolean=false,val styled:AnnotatedString?=null,val role:String="p",val alignment:String?=null)
internal data class EpubRenderedChapter(val base:EpubSession.Snapshot,val blocks:List<EpubRenderedBlock>,val richUnavailable:Boolean)

/** Decode only bytes returned by the strict model, never raw XHTML or a URL. */
internal object EpubImageRenderer {
 fun render(snapshot:EpubSession.ImageUiSnapshot):EpubRenderedChapter {
  val rich=snapshot.rich
  if(rich==null){
   // When rich chapter is over budget or unavailable, retain the bounded local text preview.
   val base=snapshot.base.blocks.map{(text,dir)->EpubRenderedBlock(text,dir)}
   return EpubRenderedChapter(snapshot.base,base,rich==null)
  }
  var remaining=EpubImagePolicy.BITMAP_BUDGET
  val blocks=mutableListOf<EpubRenderedBlock>();val pending=mutableListOf<EpubEditor.PreviewBlock>()
  fun flush(){
   val first=pending.firstOrNull()?:return
   val styled=buildAnnotatedString{for(run in pending){
    val decoration=when{run.underline&&run.strike->TextDecoration.combine(listOf(TextDecoration.Underline,TextDecoration.LineThrough));run.underline->TextDecoration.Underline;run.strike->TextDecoration.LineThrough;else->null}
    val family=when(run.fontFamily){"serif"->FontFamily.Serif;"sans-serif"->FontFamily.SansSerif;"monospace"->FontFamily.Monospace;else->null}
    withStyle(SpanStyle(fontWeight=if(run.strong)FontWeight.Bold else null,fontStyle=if(run.italic)FontStyle.Italic else null,fontFamily=family,fontSize=if(run.fontSize>0)(16f*run.fontSize).sp else TextUnit.Unspecified,textDecoration=decoration)){append(run.text)}
   }}
   if(styled.text.isNotBlank())blocks.add(EpubRenderedBlock(styled.text,first.direction,styled=styled,role=first.role,alignment=first.alignment));pending.clear()
  }
  for(item in rich){
   if(item.group>=0){if(pending.isNotEmpty()&&(pending[0].group!=item.group||pending[0].direction!=item.direction))flush();pending.add(item);continue}
   flush()
   if(item.resourcePath==null)blocks.add(EpubRenderedBlock(item.text,item.direction))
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
    if(decoded==null)blocks.add(EpubRenderedBlock(alt,item.direction,imageError=true))
    else {
     remaining-=decoded.allocationByteCount
     val selected=snapshot.eligible.firstOrNull{it.path==item.resourcePath&&it.digest==item.sha256&&it.width==item.width&&it.height==item.height}
     blocks.add(EpubRenderedBlock(alt,item.direction,decoded,selected))
    }
   }
  }
  flush();return EpubRenderedChapter(snapshot.base,blocks,false)
 }
}
