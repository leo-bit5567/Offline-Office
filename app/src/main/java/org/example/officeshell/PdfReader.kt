package org.example.officeshell

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock
import kotlin.math.min

data class PdfRenderedPage(val info:PdfReadPageInfo,val bitmap:Bitmap)

/**
 * One proven platform PDF renderer over a seekable local private file. Reading
 * neither invokes editing preflight nor eagerly renders/extracts every page.
 * Open/render/page-info calls belong on a worker thread; each access owns exactly
 * one platform Page. Returned bitmaps belong to caller. Close marks owner closed
 * immediately; an in-flight worker releases the renderer, not the UI thread.
 */
class PdfReadDocument private constructor(initial:PdfRenderer,val pageCount:Int):AutoCloseable {
    private val lock=ReentrantLock()
    private val closed=AtomicBoolean(false)
    private var renderer:PdfRenderer?=initial

    private fun releaseIfClosed(){
        if(!closed.get()||!lock.tryLock())return
        try{val current=renderer;renderer=null;if(current!=null)try{current.close()}catch(_:Exception){}}
        finally{lock.unlock()}
    }
    override fun close(){closed.set(true);releaseIfClosed()}

    private inline fun <T> withPage(index:Int,operation:(PdfRenderer.Page)->T):T {
        lock.lock()
        try{
            if(closed.get())throw PdfReadFailure(PdfReadFailure.Kind.CLOSED,"This PDF is closed.")
            if(index !in 0 until pageCount)throw PdfReadFailure(PdfReadFailure.Kind.PAGE_FAILURE,"That PDF page is unavailable.")
            val current=renderer?:throw PdfReadFailure(PdfReadFailure.Kind.CLOSED,"This PDF is closed.")
            return try{current.openPage(index).use{operation(it)}}catch(e:PdfReadFailure){throw e}
            catch(e:OutOfMemoryError){throw PdfReadFailure(PdfReadFailure.Kind.MEMORY_LIMIT,"Not enough memory to render this PDF page. Try a smaller view.",e)}
            catch(e:Exception){throw PdfReadFailure(PdfReadFailure.Kind.PAGE_FAILURE,"This page could not be displayed. Other pages may still open.",e)}
        }finally{
            lock.unlock();releaseIfClosed()
        }
    }
    private fun info(p:PdfRenderer.Page,index:Int,inspectContent:Boolean):PdfReadPageInfo {
        if(p.width<=0||p.height<=0)throw PdfReadFailure(PdfReadFailure.Kind.PAGE_FAILURE,"PDF page dimensions are invalid.")
        // Android 12–14's platform PdfRenderer cannot expose text/image classification.
        val content=if(inspectContent&&Build.VERSION.SDK_INT>=35)Api35PdfContent.classify(p) else PdfPageContent.UNKNOWN
        return PdfReadPageInfo(index,p.width,p.height,content)
    }
    fun pageInfo(page:Int,inspectContent:Boolean=true):PdfReadPageInfo=withPage(page){info(it,page,inspectContent)}
    fun render(page:Int,requestedWidth:Int,requestedHeight:Int):Bitmap=
        renderPage(page,requestedWidth,requestedHeight,false).bitmap
    fun renderPage(page:Int,requestedWidth:Int,requestedHeight:Int,inspectContent:Boolean=true):PdfRenderedPage=
        withPage(page){p->
            val size=PdfReadPolicy.rasterSize(p.width,p.height,requestedWidth,requestedHeight)
            var bitmap:Bitmap?=null
            try {
                val result=Bitmap.createBitmap(size.width,size.height,Bitmap.Config.ARGB_8888)
                bitmap=result;result.eraseColor(Color.WHITE)
                val scale=min(size.width.toFloat()/p.width,size.height.toFloat()/p.height)
                val matrix=Matrix().apply {
                    setScale(scale,scale)
                    postTranslate((size.width-p.width*scale)/2f,(size.height-p.height*scale)/2f)
                }
                p.render(result,null,matrix,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                val pageInfo=info(p,page,inspectContent)
                if(closed.get())throw PdfReadFailure(PdfReadFailure.Kind.CLOSED,"This PDF is closed.")
                bitmap=null
                PdfRenderedPage(pageInfo,result)
            }finally{bitmap?.recycle()}
        }

    /** Exact display-region rendering with an independently bounded allocation. */
    internal fun renderDetail(page:Int,plan:PdfDetailPolicy.Plan):Bitmap=withPage(page){p->
        if(!PdfDetailPolicy.valid(plan)||p.width!=plan.pageWidth||p.height!=plan.pageHeight)
            throw PdfReadFailure(PdfReadFailure.Kind.PAGE_FAILURE,"PDF detail geometry is invalid.")
        var bitmap:Bitmap?=null
        try{
            val result=Bitmap.createBitmap(plan.rasterWidth,plan.rasterHeight,Bitmap.Config.ARGB_8888)
            bitmap=result;result.eraseColor(Color.WHITE)
            val matrix=Matrix().apply{
                setScale(plan.scaleX,plan.scaleY)
                postTranslate(plan.translateX,plan.translateY)
            }
            p.render(result,Rect(0,0,result.width,result.height),matrix,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            if(closed.get())throw PdfReadFailure(PdfReadFailure.Kind.CLOSED,"This PDF is closed.")
            bitmap=null
            result
        }finally{bitmap?.recycle()}
    }

    companion object {
        /** PdfRenderer owns the descriptor on successful construction. */
        fun open(file:File):PdfReadDocument {
            if(!file.isFile||file.length()<=0)throw PdfReadFailure(PdfReadFailure.Kind.READ_IO,"The local PDF file is unavailable.")
            if(file.length()>PdfReadPolicy.READ_LIMIT)throw PdfReadFailure(PdfReadFailure.Kind.STORAGE_LIMIT,"PDF exceeds the 256 MiB reading limit.")
            var descriptor:ParcelFileDescriptor?=null
            var opened:PdfRenderer?=null
            try{
                val fd=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY)
                descriptor=fd
                val renderer=PdfRenderer(fd)
                opened=renderer;descriptor=null
                val count=renderer.pageCount
                if(count<=0)throw PdfReadFailure(PdfReadFailure.Kind.INVALID_OR_UNSUPPORTED,"This PDF contains no readable pages.")
                val document=PdfReadDocument(renderer,count)
                opened=null
                return document
            }catch(e:PdfReadFailure){throw e}
             catch(e:SecurityException){throw PdfReadFailure(PdfReadFailure.Kind.PASSWORD_OR_ENCRYPTION,"This PDF requires a password or uses unsupported encryption.",e)}
             catch(e:OutOfMemoryError){throw PdfReadFailure(PdfReadFailure.Kind.MEMORY_LIMIT,"Not enough memory to open this PDF.",e)}
             catch(e:IOException){throw PdfReadFailure(PdfReadFailure.Kind.INVALID_OR_UNSUPPORTED,"The PDF reader could not open this document. It may be damaged or use an unsupported PDF feature.",e)}
             catch(e:Exception){throw PdfReadFailure(PdfReadFailure.Kind.INVALID_OR_UNSUPPORTED,"The PDF reader could not open this document.",e)}
            finally{try{opened?.close()}catch(_:Exception){};try{descriptor?.close()}catch(_:Exception){}}
        }
    }
}
@android.annotation.TargetApi(35)
private object Api35PdfContent {
    fun classify(page:PdfRenderer.Page):PdfPageContent=try{
        // API 35 PdfProcessor can return a singleton with an empty text string.
        val text=page.textContents.any{it.text?.isNotBlank()==true}
        val images=page.imageContents.isNotEmpty()
        when{
            text&&images->PdfPageContent.MIXED
            text->PdfPageContent.TEXT
            images->PdfPageContent.IMAGE_ONLY
            else->PdfPageContent.NO_TEXT_DETECTED
        }
    }catch(_:Exception){PdfPageContent.UNKNOWN}catch(_:LinkageError){PdfPageContent.UNKNOWN}catch(_:OutOfMemoryError){PdfPageContent.UNKNOWN}
}
