package org.example.officeshell
import android.content.Intent
import android.net.Uri
import android.os.Build

/** Transient content URI handoff, never a file path or a write grant. */
data class IncomingOpen(val uri:Uri?,val mime:String?,val error:String?=null,val id:Long=System.nanoTime()) {
 companion object {
  @Suppress("DEPRECATION") fun parse(intent:Intent?):IncomingOpen? {
   val action=intent?.action ?: return null
   if(action!=Intent.ACTION_VIEW&&action!=Intent.ACTION_SEND&&action!=Intent.ACTION_SEND_MULTIPLE)return null
   if(action==Intent.ACTION_SEND_MULTIPLE)return IncomingOpen(null,null,"Open or share one document at a time.")
   val uri:Uri?=try {
    if(action==Intent.ACTION_VIEW)intent.data else {
     val clip=intent.clipData
     if(clip!=null&&clip.itemCount!=1)return IncomingOpen(null,null,"Share one document at a time.")
     val stream=if(Build.VERSION.SDK_INT>=33)intent.getParcelableExtra(Intent.EXTRA_STREAM,Uri::class.java) else intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
     val other=clip?.getItemAt(0)?.uri
     if(stream!=null&&other!=null&&stream!=other)return IncomingOpen(null,null,"Conflicting shared file references.")
     stream?:other?:intent.data
    }
   }catch(_:Exception){return IncomingOpen(null,null,"Invalid shared document reference.")}
   if(uri==null||!ImportPolicy.acceptableUri(uri.scheme,uri.authority))return IncomingOpen(null,null,"Only granted local content documents can be opened; file and web URLs are unsupported.")
   return IncomingOpen(uri,intent.type)
  }
 }
}
