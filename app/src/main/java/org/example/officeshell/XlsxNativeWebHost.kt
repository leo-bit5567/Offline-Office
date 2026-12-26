package org.example.officeshell

import android.content.Context
import android.graphics.Rect
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout

/** A real native child slot, rather than a WebView hidden by a Compose alpha layer.
 * No size is invented here: MATCH_PARENT receives the existing workspace constraints.
 * All calls occur on the UI thread. */
internal class XlsxNativeWebHost(context:Context,private val web:WebView):FrameLayout(context) {
    private var gate:XlsxHostStartup?=null
    private var configuration:(()->Boolean)?=null
    private var pending:(()->Unit)?=null
    private var observer:ViewTreeObserver?=null
    private var interactive=false
    private var interactionApplied=false
    private var closed=false
    private val originalFocusable=web.focusable
    private val originalTouchFocusable=web.isFocusableInTouchMode
    private val preDraw=ViewTreeObserver.OnPreDrawListener {
        val attempt=gate
        if(attempt!=null&&attempt.waiting&&!closed){
            val visible=Rect()
            val hasVisible=web.getGlobalVisibleRect(visible)
            val frame=XlsxHostFrame(isAttachedToWindow&&web.isAttachedToWindow, isShown&&web.isShown,
                windowVisibility==View.VISIBLE&&web.windowVisibility==View.VISIBLE, true,
                isLayoutRequested||web.isLayoutRequested,width,height,web.measuredWidth,web.measuredHeight,
                web.width,web.height,if(hasVisible)visible.width() else 0,if(hasVisible)visible.height() else 0)
            when(attempt.take(SystemClock.uptimeMillis(),frame)){
                XlsxHostStartup.Step.CONFIGURE->{
                    val configure=configuration
                    configuration=null
                    if(configure?.invoke()!=true)cancelPendingStart()
                    else postInvalidateOnAnimation() // a fresh naturally measured pre-draw before loading
                }
                XlsxHostStartup.Step.LOAD->{
                    val start=pending
                    pending=null
                    unlisten()
                    start?.invoke()
                }
                XlsxHostStartup.Step.NONE->if(!attempt.waiting)cancelPendingStart()
            }
        }
        true
    }
    init {
        addView(web,LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT))
        setInteractive(false)
    }
    /** Arm once per session attempt. Actual startup is exclusively from a valid pre-draw. */
    fun arm(startedAt:Long,configure:()->Boolean,start:()->Unit){
        check(!closed&&gate==null)
        gate=XlsxHostStartup(startedAt)
        configuration=configure
        pending=start
        listen()
    }
    private fun listen(){
        if(closed||gate?.waiting!=true||!isAttachedToWindow||observer!=null)return
        val tree=viewTreeObserver
        if(tree.isAlive){tree.addOnPreDrawListener(preDraw);observer=tree}
    }
    private fun unlisten(){
        observer?.let{if(it.isAlive)it.removeOnPreDrawListener(preDraw)}
        observer=null
    }
    fun cancelPendingStart(){gate?.cancel();configuration=null;pending=null;unlisten()}
    override fun onAttachedToWindow(){super.onAttachedToWindow();listen()}
    override fun onDetachedFromWindow(){unlisten();super.onDetachedFromWindow()}
    fun setInteractive(ready:Boolean){
        val enabled=ready&&!closed
        if(interactionApplied&&interactive==enabled)return
        interactive=enabled;interactionApplied=true
        descendantFocusability=if(interactive)FOCUS_AFTER_DESCENDANTS else FOCUS_BLOCK_DESCENDANTS
        if(web.parent!==this)return
        if(!interactive)web.clearFocus()
        web.isFocusableInTouchMode=interactive&&originalTouchFocusable
        web.focusable=if(interactive)originalFocusable else View.NOT_FOCUSABLE
        web.importantForAccessibility=if(interactive)View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }
    override fun dispatchTouchEvent(event:MotionEvent):Boolean=if(interactive)super.dispatchTouchEvent(event) else true
    override fun dispatchGenericMotionEvent(event:MotionEvent):Boolean=if(interactive)super.dispatchGenericMotionEvent(event) else true
    override fun dispatchHoverEvent(event:MotionEvent):Boolean=if(interactive)super.dispatchHoverEvent(event) else true
    override fun dispatchDragEvent(event:android.view.DragEvent):Boolean=if(interactive)super.dispatchDragEvent(event) else false
    override fun dispatchKeyEvent(event:KeyEvent):Boolean=if(interactive)super.dispatchKeyEvent(event) else true
    fun closeHost(){closed=true;cancelPendingStart();setInteractive(false);removeView(web)}
}
