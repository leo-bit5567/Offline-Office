package qa.officeshell.labqa;

import android.app.Activity;
import android.content.Intent;
import android.content.Context;
import android.graphics.Rect;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/** DUMP-guarded QA-owned local control only; never loads a user URI or a workbook. */
public final class XlsxHostControlActivity extends Activity {
    static final String ACTION="qa.officeshell.labqa.XLSX_HOST_CONTROL";
    static final String URL="https://appassets.androidplatform.net/xlsx-host-control/index.html";
    static final String MARKER="OFFICE CONTROL VISIBLE",CELL="Synthetic control cell B2",EXPAND="Expand synthetic viewport",VERIFY="Verify synthetic input";
    private static final String PAGE="<!doctype html><html lang='en'><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>"+
            "<style>html,body{height:100%;margin:0;background:#fff;color:#171717}body{display:flex;flex-direction:column;box-sizing:border-box;padding:8px;gap:12px;font:18px sans-serif}"+
            "#marker{color:#1839c4;font:bold 24px sans-serif;margin:0}input{font:20px sans-serif;min-width:0;max-width:100%;box-sizing:border-box;background:white;color:#171717}</style>"+
            "</head><body><p id='marker'>"+MARKER+"</p><label for='cell'>B2</label><input id='cell' aria-label='"+CELL+"' type='text' value='1'></body></html>";
    // Static page has no script, network or mutable test hook. This is an exact read-only DOM witness.
    private static String probe(String value){
        if(!"1".equals(value)&&!"10".equals(value))throw new IllegalArgumentException("VALUE");
        return "(function(){const m=document.getElementById('marker'),c=document.getElementById('cell');const inside=e=>{if(!e)return false;const r=e.getBoundingClientRect();return r.width>0&&r.height>0&&r.left>=0&&r.top>=0&&r.right<=innerWidth&&r.bottom<=innerHeight&&document.elementFromPoint((r.left+r.right)/2,(r.top+r.bottom)/2)===e;};return location.href==='"+URL+"'&&innerWidth>0&&innerHeight>0&&document.documentElement.getBoundingClientRect().height>0&&document.body.getBoundingClientRect().height>0&&m?.textContent==='"+MARKER+"'&&c?.value==='"+value+"'&&inside(m)&&inside(c);})()";
    }
    /** Native input/AX barrier for this control only; chrome outside the slot remains actionable. */
    private static final class LockedSlot extends FrameLayout {
        private final WebView child;private final int oldFocusable;private final boolean oldTouchFocusable;private boolean interactive;
        LockedSlot(Context c,WebView child){
            super(c);this.child=child;oldFocusable=child.getFocusable();oldTouchFocusable=child.isFocusableInTouchMode();
            addView(child,new FrameLayout.LayoutParams(-1,-1));setInteractive(false);
        }
        void setInteractive(boolean ready){
            interactive=ready;
            setFocusable(View.NOT_FOCUSABLE);
            setDescendantFocusability(ready?FOCUS_AFTER_DESCENDANTS:FOCUS_BLOCK_DESCENDANTS);
            if(!ready)child.clearFocus();
            child.setFocusableInTouchMode(ready&&oldTouchFocusable);
            child.setFocusable(ready?oldFocusable:View.NOT_FOCUSABLE);
            child.setImportantForAccessibility(ready?View.IMPORTANT_FOR_ACCESSIBILITY_AUTO:View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            setImportantForAccessibility(ready?View.IMPORTANT_FOR_ACCESSIBILITY_AUTO:View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
        boolean lockedState(WindowInsets insets){
            return XlsxHostControlIdentity.lockedFacts(!interactive,getDescendantFocusability()==FOCUS_BLOCK_DESCENDANTS,
                    !child.hasFocus(),!hasFocus(),!child.isFocusable(),!child.isFocusableInTouchMode(),!isFocusable(),
                    child.getImportantForAccessibility()==View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS,
                    getImportantForAccessibility()==View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS,
                    insets!=null,insets!=null&&insets.isVisible(WindowInsets.Type.ime()));
        }
        @Override public boolean dispatchTouchEvent(MotionEvent e){return interactive?super.dispatchTouchEvent(e):true;}
        @Override public boolean dispatchGenericMotionEvent(MotionEvent e){return interactive?super.dispatchGenericMotionEvent(e):true;}
        @Override public boolean dispatchHoverEvent(MotionEvent e){return interactive?super.dispatchHoverEvent(e):true;}
        @Override public boolean dispatchDragEvent(DragEvent e){return interactive&&super.dispatchDragEvent(e);}
        @Override public boolean dispatchKeyEvent(KeyEvent e){return interactive?super.dispatchKeyEvent(e):true;}
        @Override public boolean performAccessibilityAction(int action,Bundle args){return interactive&&super.performAccessibilityAction(action,args);}
    }
    private enum Phase{ZERO,WAIT_CONFIGURE,WAIT_LOAD,LOADING,READY,VERIFYING,VERIFIED,FAILED,CLOSED}
    private Phase phase=Phase.ZERO;private int zeroFrames,configurations,loads;private boolean pageFinished,probeIssued,verifyIssued,focusRefusalWitnessed;private long deadlineAt;
    private String nonce,provider;private LinearLayout root;private LockedSlot slot;private WebView web;private TextView status;private Button button;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final AtomicInteger pageRequests=new AtomicInteger();
    private final Runnable timeout=()->fail();
    private final ViewTreeObserver.OnPreDrawListener draw=()->{
        if((phase==Phase.ZERO||phase==Phase.WAIT_CONFIGURE||phase==Phase.WAIT_LOAD||phase==Phase.LOADING||phase==Phase.VERIFYING)&&SystemClock.uptimeMillis()>=deadlineAt){fail();return true;}
        if(phase==Phase.ZERO){
            if(zeroFrame()&&lockedState()&&configurations==0&&loads==0&&pageRequests.get()==0){
                if(!focusRefusalWitnessed){
                    // QA-owned direct native focus requests, not pointer guesses or product input.
                    if(web.requestFocus()||slot.requestFocus()||!lockedState()){fail();return true;}
                    focusRefusalWitnessed=true;
                }
                if(++zeroFrames==2){if(!providerMatches()){fail();return true;}publish("ZERO");button.setEnabled(true);}
                else if(zeroFrames==1)root.postInvalidateOnAnimation();
            }else zeroFrames=0;
        }else if(phase==Phase.WAIT_CONFIGURE&&fullFrame()){
            if(!focusRefusalWitnessed||!lockedState()||++configurations!=1){fail();return true;}
            try{configure();phase=Phase.WAIT_LOAD;root.postInvalidateOnAnimation();}catch(RuntimeException refused){fail();}
        }else if(phase==Phase.WAIT_LOAD&&fullFrame()){
            if(!focusRefusalWitnessed||!lockedState()||++loads!=1||configurations!=1||!providerMatches()){fail();return true;}
            phase=Phase.LOADING;
            try{web.loadUrl(URL);}catch(RuntimeException refused){fail();}
        }else if(phase==Phase.LOADING&&pageFinished&&fullFrame()&&!probeIssued){
            if(!focusRefusalWitnessed||!lockedState()){fail();return true;}
            probeIssued=true;proveReady();
        }else if(phase==Phase.VERIFYING&&fullFrame()&&!verifyIssued){
            verifyIssued=true;
            web.evaluateJavascript(probe("10"),result->{if(phase!=Phase.VERIFYING)return;if(SystemClock.uptimeMillis()<deadlineAt&&"true".equals(result)&&providerMatches()&&fullFrame()&&pageRequests.get()==1&&loads==1){main.removeCallbacks(timeout);phase=Phase.VERIFIED;publish("VERIFIED");}else fail();});
        }
        return true;
    };
    @Override protected void onCreate(Bundle saved){
        super.onCreate(saved);
        Intent i=getIntent();nonce=i.getStringExtra("nonce");
        if(saved!=null||!ACTION.equals(i.getAction())||i.getData()!=null||i.getClipData()!=null||
                i.getExtras()==null||i.getExtras().size()!=1||!QaLaunchProtocol.validNonce(nonce)){finish();return;}
        // API35 edge-to-edge: reserve only real delivered system/cutout/IME insets.
        getWindow().setDecorFitsSystemWindows(false);
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets safe=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            v.setPadding(safe.left,safe.top,safe.right,safe.bottom);return insets;
        });
        status=new TextView(this);status.setText("Preparing synthetic control");status.setTextSize(16);root.addView(status,new LinearLayout.LayoutParams(-1,-2));
        button=new Button(this);button.setText(EXPAND);button.setEnabled(false);root.addView(button,new LinearLayout.LayoutParams(-1,-2));
        web=new WebView(this);slot=new LockedSlot(this,web);root.addView(slot,new LinearLayout.LayoutParams(-1,0,0));
        provider=XlsxHostControlIdentity.tag(WebView.getCurrentWebViewPackage());
        button.setOnClickListener(v->{
            if(phase==Phase.ZERO&&SystemClock.uptimeMillis()<deadlineAt&&zeroFrames>=2&&zeroFrame()&&focusRefusalWitnessed&&lockedState()&&loads==0&&configurations==0&&pageRequests.get()==0&&providerMatches()){
                phase=Phase.WAIT_CONFIGURE;button.setEnabled(false);status.setText("Opening synthetic control");status.setContentDescription(null);
                armDeadline(30_000L);
                slot.setLayoutParams(new LinearLayout.LayoutParams(-1,0,1));
            }else if(phase==Phase.READY&&providerMatches()){
                phase=Phase.VERIFYING;button.setEnabled(false);armDeadline(10_000L);root.postInvalidateOnAnimation();
            }else fail();
        });
        setContentView(root);root.requestApplyInsets();
        armDeadline(10_000L);
        root.getViewTreeObserver().addOnPreDrawListener(draw);
        if(provider==null)fail();
    }
    private void armDeadline(long ms){main.removeCallbacks(timeout);deadlineAt=SystemClock.uptimeMillis()+ms;main.postAtTime(timeout,deadlineAt);}
    private boolean lockedState(){return slot!=null&&web!=null&&root!=null&&slot.lockedState(root.getRootWindowInsets());}
    private boolean attached(){return web!=null&&slot!=null&&web.isAttachedToWindow()&&slot.isAttachedToWindow()&&web.isShown()&&slot.isShown()&&web.getWindowVisibility()==View.VISIBLE&&!slot.isLayoutRequested()&&!web.isLayoutRequested();}
    private boolean zeroFrame(){Rect r=new Rect();return attached()&&slot.getWidth()>0&&slot.getHeight()==0&&web.getMeasuredWidth()==slot.getWidth()&&web.getWidth()==slot.getWidth()&&web.getMeasuredHeight()==0&&web.getHeight()==0&&(!web.getGlobalVisibleRect(r)||r.isEmpty());}
    private boolean fullFrame(){Rect r=new Rect();return attached()&&web.getWidth()>0&&web.getHeight()>0&&web.getMeasuredWidth()==web.getWidth()&&web.getMeasuredHeight()==web.getHeight()&&slot.getWidth()==web.getWidth()&&slot.getHeight()==web.getHeight()&&web.getGlobalVisibleRect(r)&&r.width()==web.getWidth()&&r.height()==web.getHeight();}
    private boolean providerMatches(){return provider!=null&&provider.equals(XlsxHostControlIdentity.tag(WebView.getCurrentWebViewPackage()));}
    private void publish(String phaseName){
        String receipt=XlsxHostControlIdentity.receipt(nonce,provider,phaseName);
        if(receipt==null){fail();return;}
        status.setText(switch(phaseName){case "ZERO"->"Synthetic zero viewport observed";case "READY"->"Synthetic native control ready";default->"Synthetic input verified";});
        status.setContentDescription(receipt);
    }
    private static WebResourceResponse denied(){return new WebResourceResponse("text/plain","UTF-8",403,"Forbidden",Map.of("Cache-Control","no-store"),new ByteArrayInputStream(new byte[0]));}
    private void configure(){
        WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setAllowFileAccessFromFileURLs(false);s.setAllowUniversalAccessFromFileURLs(false);s.setJavaScriptCanOpenWindowsAutomatically(false);s.setSupportMultipleWindows(false);s.setBlockNetworkLoads(true);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);s.setDomStorageEnabled(false);s.setDatabaseEnabled(false);s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest req){return true;}
            @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest req){
                if(!req.isForMainFrame()||!"GET".equals(req.getMethod())||!URL.equals(req.getUrl().toString())||pageRequests.incrementAndGet()!=1)return denied();
                return new WebResourceResponse("text/html","UTF-8",200,"OK",Map.of("Content-Security-Policy","default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'; frame-src 'none'","Cache-Control","no-store","X-Content-Type-Options","nosniff"),new ByteArrayInputStream(PAGE.getBytes(StandardCharsets.UTF_8)));
            }
            @Override public void onPageFinished(WebView v,String url){
                if(phase!=Phase.LOADING||v!=web||!URL.equals(url)||pageFinished)return;
                pageFinished=true;root.postInvalidateOnAnimation();
            }
            @Override public void onReceivedError(WebView v,WebResourceRequest req,WebResourceError error){if(req.isForMainFrame())fail();}
            @Override public void onReceivedHttpError(WebView v,WebResourceRequest req,WebResourceResponse response){if(req.isForMainFrame())fail();}
            @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail detail){fail();if(web!=null){slot.removeView(web);web.destroy();web=null;}return true;}
        });
    }
    private void proveReady(){
        web.evaluateJavascript(probe("1"),result->{
            if(phase!=Phase.LOADING)return;
            if(SystemClock.uptimeMillis()>=deadlineAt||!"true".equals(result)||!providerMatches()||!fullFrame()||!focusRefusalWitnessed||!lockedState()||pageRequests.get()!=1||loads!=1){fail();return;}
            web.postVisualStateCallback(1,new WebView.VisualStateCallback(){
                @Override public void onComplete(long id){if(phase!=Phase.LOADING)return;if(SystemClock.uptimeMillis()>=deadlineAt||id!=1||!fullFrame()||!providerMatches()||!focusRefusalWitnessed||!lockedState()||pageRequests.get()!=1){fail();return;}
                    main.removeCallbacks(timeout);phase=Phase.READY;slot.setInteractive(true);button.setText(VERIFY);button.setEnabled(true);publish("READY");
                }
            });
        });
    }
    private void fail(){if(phase==Phase.CLOSED||phase==Phase.FAILED)return;phase=Phase.FAILED;main.removeCallbacks(timeout);if(status!=null){status.setText("Synthetic control failed");status.setContentDescription(null);}if(button!=null)button.setEnabled(false);if(web!=null&&slot!=null)slot.setInteractive(false);}
    @Override protected void onDestroy(){phase=Phase.CLOSED;main.removeCallbacks(timeout);if(root!=null&&root.getViewTreeObserver().isAlive())root.getViewTreeObserver().removeOnPreDrawListener(draw);if(web!=null){slot.removeView(web);web.stopLoading();web.destroy();web=null;}super.onDestroy();}
}
