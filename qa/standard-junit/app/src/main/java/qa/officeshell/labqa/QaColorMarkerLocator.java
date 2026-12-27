package qa.officeshell.labqa;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.UiAutomation;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.Display;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.List;
import java.util.concurrent.*;

/** Source-owned unique synthetic color-key proof only. No OCR dependency, no screenshot persistence,
 * no image sharing, no production app code, no generic document text assertion. */
final class QaColorMarkerLocator {
    enum Code { FOUND, NO_WEBVIEW, AMBIGUOUS_WEBVIEW, WRONG_WINDOW, WINDOW_OCCLUDED, SCREENSHOT_UNAVAILABLE, PROFILE_MISMATCH, SHAPE_REJECTED, NOT_EXPANDED, REOPEN_MISMATCH, STALE, TIMEOUT, MODE_UNAVAILABLE, RESTORE_FAILED, ERROR }
    enum Phase { ORIGINAL, EDITED, REOPENED }
    static final String ORIGINAL_SHA256="6ddfdcd0bf94b4ba8a5f39d6f5f8abe57c056f16b6752dde23604323dbf0adbf";
    enum Shape { NOT_CHECKED, FOUND, NO_COLOR, BAD_VIEWPORT, PIXEL_LIMIT, EDGE, MULTIPLE_ROWS, SHAPE, NOT_EXPANDED, REOPEN_MISMATCH, STALE, ERROR, ORIGINAL_PROFILE }
    enum Scale { NOT_CHECKED, LOW, MEDIUM, HIGH }
    enum Viewport { NOT_CHECKED, SMALL, MEDIUM, LARGE }
    static final class Result {
        final Code code;final QaColorMarkerGeometry.Region region;final int window;
        final Shape shape;final Scale scale;final Viewport viewport;
        Result(Code c,QaColorMarkerGeometry.Region r,int w,Shape shape,Scale scale,Viewport viewport){code=c;region=r;window=w;this.shape=shape;this.scale=scale;this.viewport=viewport;}
        static Result fail(Code c){return new Result(c,null,-1,Shape.NOT_CHECKED,Scale.NOT_CHECKED,Viewport.NOT_CHECKED);}
        Result failure(Code c,Shape s){return new Result(c,null,-1,s,scale,viewport);}
    }
    private static Scale scale(float density){
        if(!Float.isFinite(density)||density<=0)return Scale.NOT_CHECKED;
        return density<=1.5f?Scale.LOW:density<=2.5f?Scale.MEDIUM:Scale.HIGH;
    }
    private static Viewport viewportSize(Rect viewport){
        if(viewport==null||viewport.isEmpty())return Viewport.NOT_CHECKED;
        int min=Math.min(viewport.width(),viewport.height());return min<=320?Viewport.SMALL:min<=720?Viewport.MEDIUM:Viewport.LARGE;
    }
    private static final String QA_APP="org.example.officeshell.office.qa",WEB="android.webkit.WebView";
    private static final long WALK_MS=3500,SCAN_MS=6000;private static final int MAX_NODES=768,MAX_DEPTH=24,MAX_CHILD=1536;
    private static boolean ours(AccessibilityNodeInfo n,String app){return n!=null&&n.getPackageName()!=null&&app.contentEquals(n.getPackageName());}
    private static QaExactMarkerGeometry.Box box(Rect b){return new QaExactMarkerGeometry.Box(b.left,b.top,b.right,b.bottom);}
    private static Rect bounds(AccessibilityNodeInfo n){Rect r=new Rect();n.getBoundsInScreen(r);return r;}
    private static final class Walker {
        final int window;final Rect root;final String app;final long deadline=SystemClock.elapsedRealtime()+WALK_MS;int nodes,children,found;boolean limited;Rect viewport;
        Walker(int window,Rect root,String app){this.window=window;this.root=root;this.app=app;}
        void walk(AccessibilityNodeInfo n,int depth,Rect clip){
            if(n==null)return;if(++nodes>MAX_NODES||depth>MAX_DEPTH||SystemClock.elapsedRealtime()>deadline||Thread.currentThread().isInterrupted()){limited=true;return;}
            if(!n.isVisibleToUser())return;
            Rect branch=bounds(n);if(!branch.intersect(clip)||branch.isEmpty())return;
            if(ours(n,app)&&n.getWindowId()==window&&n.getClassName()!=null&&WEB.contentEquals(n.getClassName())&&n.isVisibleToUser()&&!n.getExtras().getBoolean("AccessibilityNodeInfo.offscreen",false)){
                Rect v=bounds(n);if(v.intersect(branch)&&v.width()>40&&v.height()>40){found++;viewport=v;}return;
            }
            for(int i=0,end=n.getChildCount();i<end&&!limited;i++){
                if(++children>MAX_CHILD||SystemClock.elapsedRealtime()>deadline||Thread.currentThread().isInterrupted()){limited=true;return;}
                AccessibilityNodeInfo c=n.getChild(i);try{walk(c,depth+1,branch);}finally{if(c!=null)c.recycle();}
            }
        }
    }
    private static Walker viewport(UiAutomation automation,String app){AccessibilityNodeInfo root=automation.getRootInActiveWindow();if(root==null)return null;try{if(!ours(root,app)||!root.isVisibleToUser())return null;Rect bounds=bounds(root);if(bounds.isEmpty())return null;Walker w=new Walker(root.getWindowId(),bounds,app);w.walk(root,0,bounds);return w;}finally{root.recycle();}}
    private static boolean windowClear(UiAutomation automation,int window,QaExactMarkerGeometry.Box region){
        List<AccessibilityWindowInfo> windows=automation.getWindows();if(windows==null||windows.isEmpty())return false;
        try{AccessibilityWindowInfo target=null;for(AccessibilityWindowInfo w:windows)if(w.getId()==window){if(target!=null)return false;target=w;}
            if(target==null||target.getDisplayId()!=Display.DEFAULT_DISPLAY)return false;Rect t=new Rect();target.getBoundsInScreen(t);if(!box(t).contains(region,1))return false;
            for(AccessibilityWindowInfo w:windows){if(w.getId()==window||w.getDisplayId()!=Display.DEFAULT_DISPLAY||w.getLayer()<=target.getLayer())continue;Rect b=new Rect();w.getBoundsInScreen(b);if(box(b).intersection(region).valid())return false;}return true;
        }finally{for(AccessibilityWindowInfo w:windows)if(w!=null)w.recycle();}
    }
    private static Result scan(UiAutomation automation,float density,String app){
        Walker first=viewport(automation,app);if(first==null)return Result.fail(Code.WRONG_WINDOW);if(first.limited)return Result.fail(Code.TIMEOUT);if(first.found==0)return Result.fail(Code.NO_WEBVIEW);if(first.found!=1)return Result.fail(Code.AMBIGUOUS_WEBVIEW);
        Bitmap raw=null,copy=null;QaColorMarkerGeometry.Region region;
        try{
            raw=automation.takeScreenshot();if(raw==null)return Result.fail(Code.SCREENSHOT_UNAVAILABLE);
            int w=raw.getWidth(),h=raw.getHeight();if(!QaMarkerProfile.screenshot(w,h))return new Result(Code.PROFILE_MISMATCH,null,-1,Shape.NOT_CHECKED,scale(density),viewportSize(first.viewport));
            if(raw.getConfig()==Bitmap.Config.HARDWARE){copy=raw.copy(Bitmap.Config.ARGB_8888,false);if(copy==null)return Result.fail(Code.SCREENSHOT_UNAVAILABLE);}final Bitmap image=copy==null?raw:copy;
            QaColorMarkerGeometry.Pixels px=new QaColorMarkerGeometry.Pixels(){public int width(){return image.getWidth();}public int height(){return image.getHeight();}public void row(int y,int x,int count,int[] into){image.getPixels(into,0,count,x,y,count,1);}};
            region=QaColorMarkerGeometry.scan(px,box(first.viewport),density);
        }catch(RuntimeException e){return Result.fail(Code.SCREENSHOT_UNAVAILABLE);}finally{if(copy!=null)copy.recycle();if(raw!=null)raw.recycle();}
        Result measured=new Result(Code.FOUND,region,first.window,Shape.valueOf(region.code.name()),scale(density),viewportSize(first.viewport));
        if(!QaColorMarkerGeometry.good(region))return measured.failure(Code.SHAPE_REJECTED,measured.shape);
        Walker second=viewport(automation,app);if(second==null||second.limited||second.found!=1||second.window!=first.window||!first.viewport.equals(second.viewport))return measured.failure(Code.STALE,Shape.STALE);
        if(!windowClear(automation,second.window,region.box()))return measured.failure(Code.WINDOW_OCCLUDED,measured.shape);
        return measured;
    }
    private static Result bounded(UiAutomation automation,float density,String app){
        ExecutorService worker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"qa-color-marker");t.setDaemon(true);return t;});Future<Result> f=worker.submit(()->scan(automation,density,app));
        try{return f.get(SCAN_MS,TimeUnit.MILLISECONDS);}catch(TimeoutException e){return Result.fail(Code.TIMEOUT);}catch(InterruptedException e){Thread.currentThread().interrupt();return Result.fail(Code.ERROR);}catch(ExecutionException|RuntimeException e){return Result.fail(Code.ERROR);}finally{f.cancel(true);worker.shutdownNow();}
    }
    /** Existing QA-package entry point; it retains its original package binding. */
    static Result locateStable(UiAutomation automation,float density,Phase phase,QaColorMarkerGeometry.Region original,QaColorMarkerGeometry.Region edited){
        return locateStable(automation,density,phase,original,edited,QA_APP);
    }
    /** Owner-build overload; package identity is supplied explicitly, not weakened. */
    static Result locateStable(UiAutomation automation,float density,Phase phase,QaColorMarkerGeometry.Region original,QaColorMarkerGeometry.Region edited,String app){
        if(app==null||app.isEmpty())return Result.fail(Code.PROFILE_MISMATCH);
        if(!QaMarkerProfile.density(density))return new Result(Code.PROFILE_MISMATCH,null,-1,Shape.NOT_CHECKED,scale(density),Viewport.NOT_CHECKED);
        AccessibilityServiceInfo info;try{info=automation.getServiceInfo();}catch(RuntimeException e){return Result.fail(Code.MODE_UNAVAILABLE);}if(info==null)return Result.fail(Code.MODE_UNAVAILABLE);
        int orig=info.flags,mask=AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS|AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;Result result=Result.fail(Code.ERROR);boolean restored=false;
        try{info.flags=orig|mask;automation.setServiceInfo(info);AccessibilityServiceInfo check=automation.getServiceInfo();
            if(check==null||(check.flags&mask)!=mask)result=Result.fail(Code.MODE_UNAVAILABLE);
            else {Result a=bounded(automation,density,app);if(a.code!=Code.FOUND)result=a;else{SystemClock.sleep(120);Result b=bounded(automation,density,app);
                if(b.code!=Code.FOUND)result=b;else if(a.window!=b.window||!QaColorMarkerGeometry.stable(a.region,b.region))result=b.failure(Code.STALE,Shape.STALE);
                else if(phase==Phase.ORIGINAL)result=QaColorMarkerGeometry.original(b.region)?b:b.failure(Code.SHAPE_REJECTED,Shape.ORIGINAL_PROFILE);
                else if(phase==Phase.EDITED)result=QaColorMarkerGeometry.expanded(original,b.region)?b:b.failure(Code.NOT_EXPANDED,Shape.NOT_EXPANDED);
                else result=QaColorMarkerGeometry.reopened(original,edited,b.region)?b:b.failure(Code.REOPEN_MISMATCH,Shape.REOPEN_MISMATCH);
            }}
        }catch(RuntimeException e){result=Result.fail(Code.ERROR);}finally{try{AccessibilityServiceInfo restore=automation.getServiceInfo();if(restore!=null){restore.flags=orig;automation.setServiceInfo(restore);AccessibilityServiceInfo verified=automation.getServiceInfo();restored=verified!=null&&verified.flags==orig;}}catch(RuntimeException e){restored=false;}}
        return restored?result:result.failure(Code.RESTORE_FAILED,result.shape);
    }
}
