package org.example.officeshell

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Process
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** Open only a local/openable PNG/JPEG. LOCAL_ONLY is a provider hint; the
 * offline app itself never receives a network permission or fetches a URL. */
class OfficeImageFileProvider:FileProvider()

internal class OfficeLocalPicturePicker:ActivityResultContracts.OpenDocument(){
    override fun createIntent(context:Context,input:Array<String>):Intent=
        super.createIntent(context,input.filter{OfficeImagePickPolicy.extension(it)!=null}.also{require(it.isNotEmpty())}.toTypedArray()).apply{
            addCategory(Intent.CATEGORY_OPENABLE)
            putExtra(Intent.EXTRA_LOCAL_ONLY,true)
            flags=flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION.inv() and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION.inv()
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
}

/** One picker ticket per live editor. A SAF URI is never handed through to JS.
 * Copy exact bounded PNG/JPEG bytes to private cache, validate their raster
 * dimensions, and grant the file chooser only our app's staged content URI.
 * All chooser callbacks and ticket ownership checks are on the main thread. */
internal class WebOfficeImageChooser(
    context:Context,
    private val scope:CoroutineScope,
    private val notify:(String)->Unit,
){
    private val ctx=context.applicationContext
    private val directory=File(File(ctx.cacheDir,"office-image-picks"),UUID.randomUUID().toString())
    private val retained=mutableListOf<File>()
    private var pending:ValueCallback<Array<Uri>>?=null
    private var pendingTypes:Array<String> = emptyArray()
    private var job:Job?=null
    private var closed=false
    private val maxRetained=12

    fun launch(params:WebChromeClient.FileChooserParams?,callback:ValueCallback<Array<Uri>>?,show:(Array<String>)->Unit):Boolean{
        if(callback==null)return true
        val types=OfficeImagePickPolicy.chooserTypes(params?.acceptTypes?:emptyArray())
        if(closed||pending!=null||job!=null||retained.size>=maxRetained||params==null||
            params.mode!=WebChromeClient.FileChooserParams.MODE_OPEN||params.isCaptureEnabled||types.isEmpty()){
            runCatching{callback.onReceiveValue(null)}
            if(!closed)notify(if(retained.size>=maxRetained)"Image selection budget reached. Save a copy and reopen to continue." else "Only one bounded local PNG or JPEG image can be selected at a time.")
            return true
        }
        pending=callback;pendingTypes=types
        try{show(types)}catch(_:Exception){
            pending=null;pendingTypes=emptyArray();runCatching{callback.onReceiveValue(null)}
            notify("Could not open the local image picker.")
        }
        return true
    }

    fun result(uri:Uri?){
        val ticket=pending?:return
        if(closed||job!=null)return
        if(uri==null){finish(ticket,null);return}
        val allowed=pendingTypes.copyOf()
        job=scope.launch{
            var staged:File?=null
            var keep=false
            try{
                val selected=withContext(Dispatchers.IO){stage(uri,allowed).also{staged=it}}
                if(closed||pending!==ticket)return@launch
                val local=FileProvider.getUriForFile(ctx,ctx.packageName+".office.imagepicker",selected)
                retained.add(selected);keep=true
                finish(ticket,local)
            }catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(_:Exception){
                if(!closed&&pending===ticket){
                    notify("Image unavailable or exceeds the local PNG/JPEG size or pixel limit.")
                    finish(ticket,null)
                }
            }catch(_:OutOfMemoryError){
                if(!closed&&pending===ticket){
                    notify("Image exceeds the local editor memory limit.")
                    finish(ticket,null)
                }
            }finally{
                if(!keep)withContext(NonCancellable+Dispatchers.IO){staged?.delete()}
                if(pending===ticket)finish(ticket,null)
                job=null
            }
        }
    }

    private fun finish(ticket:ValueCallback<Array<Uri>>,uri:Uri?){
        if(pending!==ticket)return
        pending=null;pendingTypes=emptyArray()
        runCatching{ticket.onReceiveValue(uri?.let{arrayOf(it)})}
    }

    private fun stage(uri:Uri,allowed:Array<String>):File{
        require(ImportPolicy.acceptableUri(uri.scheme,uri.authority))
        require(DocumentsContract.isDocumentUri(ctx,uri))
        require(ctx.checkUriPermission(uri,Process.myPid(),Process.myUid(),Intent.FLAG_GRANT_READ_URI_PERMISSION)==PackageManager.PERMISSION_GRANTED)
        val resolver=ctx.contentResolver
        val mime=resolver.getType(uri)?:error("Image MIME unavailable")
        require(mime in allowed)
        val ext=OfficeImagePickPolicy.extension(mime)?:error("Unsupported image")
        var declared:Long?=null
        resolver.query(uri,arrayOf(OpenableColumns.SIZE),null,null,null)?.use{c->
            if(c.moveToFirst()){val i=c.getColumnIndex(OpenableColumns.SIZE);if(i>=0&&!c.isNull(i))declared=c.getLong(i)}
        }
        require(OfficeImagePickPolicy.acceptsSize(declared))
        require(directory.mkdirs()||directory.isDirectory)
        val file=File(directory,"picture-"+UUID.randomUUID()+"."+ext)
        try{
            val bytes=resolver.openInputStream(uri)?.use{stream->
                file.outputStream().use{out->OfficeImagePickPolicy.copyBounded(stream,out,mime)}
            }?:error("Image unavailable")
            require(declared==null||declared==bytes.toLong())
            val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true;inScaled=false;inSampleSize=1}
            BitmapFactory.decodeFile(file.absolutePath,bounds)
            require(OfficeImagePickPolicy.acceptsDimensions(mime,bounds.outMimeType,bounds.outWidth,bounds.outHeight))
            return file
        }catch(e:Throwable){file.delete();throw e}
    }

    fun close(){
        if(closed)return
        closed=true
        pending?.let{finish(it,null)}
        job?.cancel()
        retained.clear()
        directory.deleteRecursively()
    }
}
