package qa.officeshell.labqa;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.UiAutomation;
import android.graphics.Rect;
import android.os.SystemClock;
import android.util.Log;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.*;
import java.util.concurrent.*;

/**
 * Private test-harness diagnostic only. Invoked after original documentText lookup failed;
 * never returns a node, clicks, alters document state, exposes text, or changes the PASS gate.
 */
final class QaAxProbe {
    enum Phase {
        INITIAL("EDIT-ME-001"), REOPEN("QAJUNITINSERT2026");
        final String token;Phase(String token){this.token=token;}
    }
    private enum Mode { COMPRESSED, UNCOMPRESSED }
    private enum Scan { COMPLETE, NO_ROOT, OTHER_WINDOW, NO_WEBVIEW, MULTIPLE_WEBVIEWS,
        LIMIT, TIMEOUT, ERROR, MODE_UNAVAILABLE, SKIPPED_AFTER_TIMEOUT, RESTORE_FAILED }
    private static final String APP="org.example.officeshell.office.qa", WEBVIEW="android.webkit.WebView";
    private static final int MAX_NODES=768, MAX_DEPTH=24, MAX_CHILD_QUERIES=1536;
    private static final long WALK_MS=3500, WAIT_MS=6000;
    private static final class Result {
        final Scan scan;final AxVisibleText.Facts facts;
        Result(Scan scan,AxVisibleText.Facts facts){this.scan=scan;this.facts=facts;}
        static Result empty(Scan s){return new Result(s,new AxVisibleText.Facts());}
    }
    private static final class Walker {
        final long deadline=SystemClock.elapsedRealtime()+WALK_MS;
        final AxVisibleText.Facts facts=new AxVisibleText.Facts();
        final List<AccessibilityNodeInfo> webviews=new ArrayList<>(2);
        int seen,childQueries;
        boolean limited;
        boolean tick(int depth){
            if(depth>MAX_DEPTH||++seen>MAX_NODES||SystemClock.elapsedRealtime()>deadline||Thread.currentThread().isInterrupted()){
                limited=true;return false;
            }
            return true;
        }
        boolean childStep(){
            if(++childQueries>MAX_CHILD_QUERIES||SystemClock.elapsedRealtime()>deadline||Thread.currentThread().isInterrupted()){
                limited=true;return false;
            }
            return true;
        }
        void find(AccessibilityNodeInfo n,int depth){
            if(n==null||!tick(depth))return;
            if(WEBVIEW.contentEquals(n.getClassName()==null?"":n.getClassName())&&
               APP.contentEquals(n.getPackageName()==null?"":n.getPackageName())){
                Rect bounds=new Rect();n.getBoundsInScreen(bounds);
                if(n.isVisibleToUser()&&!bounds.isEmpty()){facts.webviews++;if(webviews.size()<2)webviews.add(n);return;}
            }
            for(int i=0,nChildren=n.getChildCount();i<nChildren&&!limited&&childStep();i++)find(n.getChild(i),depth+1);
        }
        private boolean visible(AccessibilityNodeInfo n,Rect viewport,Rect bounds){
            n.getBoundsInScreen(bounds);
            return n.isVisibleToUser()&&!bounds.isEmpty()&&Rect.intersects(bounds,viewport);
        }
        private String bounded(CharSequence value){
            if(value==null)return null;
            // Do not materialize giant contenteditable values. A truncated observation is a LIMIT.
            if(value.length()>AxVisibleText.MAX_TEXT){limited=true;return null;}
            return value.toString();
        }
        void inspect(AccessibilityNodeInfo n,Rect viewport,String token,int depth){
            if(n==null||!tick(depth))return;
            facts.nodes++;
            Rect bounds=new Rect();boolean vis=visible(n,viewport,bounds);
            boolean ours=APP.contentEquals(n.getPackageName()==null?"":n.getPackageName());
            String text=bounded(n.getText()),desc=bounded(n.getContentDescription());
            // Editable/scrollable/container node bounds are aggregate; exact marker may be offscreen.
            facts.observe(ours,vis,n.isEditable(),n.isScrollable(),n.getChildCount()>0,text,desc,token);
            List<AxVisibleText.Leaf> siblings=new ArrayList<>();
            for(int i=0,nChildren=n.getChildCount();i<nChildren&&!limited&&childStep();i++){
                AccessibilityNodeInfo child=n.getChild(i);
                AxVisibleText.Leaf leaf=null;
                if(child!=null&&child.getChildCount()==0&&!child.isEditable()&&!child.isScrollable()&&APP.contentEquals(child.getPackageName()==null?"":child.getPackageName())){
                    Rect cb=new Rect();
                    if(visible(child,viewport,cb)){
                        String t=bounded(child.getText());
                        if(t!=null&&!t.isEmpty())leaf=new AxVisibleText.Leaf(t,cb.left,cb.top,cb.right,cb.bottom);
                    }
                }
                siblings.add(leaf); // null marks a barrier; never join across hidden/unrelated children
                inspect(child,viewport,token,depth+1);
            }
            if(AxVisibleText.splitMarker(siblings,token))facts.visibleSplit=true;
        }
    }
    private static Result scan(UiAutomation automation,Phase phase){
        Walker w=new Walker();
        AccessibilityNodeInfo root=automation.getRootInActiveWindow();
        if(root==null)return Result.empty(Scan.NO_ROOT);
        if(!APP.contentEquals(root.getPackageName()==null?"":root.getPackageName()))return Result.empty(Scan.OTHER_WINDOW);
        w.find(root,0);
        if(w.limited)return new Result(Scan.LIMIT,w.facts);
        if(w.webviews.isEmpty())return new Result(Scan.NO_WEBVIEW,w.facts);
        if(w.facts.webviews!=1)return new Result(Scan.MULTIPLE_WEBVIEWS,w.facts);
        AccessibilityNodeInfo web=w.webviews.get(0);Rect viewport=new Rect();web.getBoundsInScreen(viewport);
        w.inspect(web,viewport,phase.token,0);
        return new Result(w.limited?Scan.LIMIT:Scan.COMPLETE,w.facts);
    }
    private static Result boundedScan(UiAutomation automation,Phase phase){
        ExecutorService worker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"qa-ax-probe");t.setDaemon(true);return t;});
        Future<Result> future=worker.submit(()->scan(automation,phase));
        try{return future.get(WAIT_MS,TimeUnit.MILLISECONDS);}
        catch(TimeoutException e){return Result.empty(Scan.TIMEOUT);}
        catch(InterruptedException e){Thread.currentThread().interrupt();return Result.empty(Scan.ERROR);}
        catch(ExecutionException|RuntimeException e){return Result.empty(Scan.ERROR);}
        finally{future.cancel(true);worker.shutdownNow();}
    }
    // Count buckets are fixed finite vocabulary; no bounds, text, URL, path, screenshot or hierarchy.
    private static String bucket(int n){return n==0?"ZERO":n==1?"ONE":"MANY";}
    private static String yes(boolean value){return value?"YES":"NO";}
    private static void emit(Phase p,Mode mode,Result r){
        AxVisibleText.Facts f=r.facts;
        Log.i("OfflineOfficeAX","QA_AX1 phase="+p.name()+" mode="+mode.name()+" scan="+r.scan.name()+
            " web="+bucket(f.webviews)+" nodes="+bucket(f.nodes)+" visible_text="+bucket(f.visibleText)+
            " editable="+bucket(f.visibleEditable)+" descriptions="+bucket(f.descriptions)+" marker="+f.markerKind()+
            " leaf="+yes(f.visibleLeafText)+" aggregate="+yes(f.visibleAggregateText)+" split="+yes(f.visibleSplit)+
            " offscreen="+yes(f.offscreenMarker)+" desc_match="+yes(f.descriptionMarker)+" other_pkg="+yes(f.wrongPackageMarker));
    }
    private static Result observe(UiAutomation automation,Phase phase,boolean includeUnimportant){
        try{
            AccessibilityServiceInfo info=automation.getServiceInfo();
            if(info==null)return Result.empty(Scan.MODE_UNAVAILABLE);
            int flag=AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
            info.flags=includeUnimportant?info.flags|flag:info.flags&~flag;
            automation.setServiceInfo(info);
            AccessibilityServiceInfo checked=automation.getServiceInfo();
            if(checked==null||((checked.flags&flag)!=0)!=includeUnimportant)return Result.empty(Scan.MODE_UNAVAILABLE);
            return boundedScan(automation,phase);
        }catch(RuntimeException unavailable){return Result.empty(Scan.MODE_UNAVAILABLE);}
    }
    static boolean reportFailure(UiAutomation automation,Phase phase){
        AccessibilityServiceInfo info;
        try{info=automation.getServiceInfo();}catch(RuntimeException unavailable){info=null;}
        if(info==null){emit(phase,Mode.COMPRESSED,Result.empty(Scan.MODE_UNAVAILABLE));emit(phase,Mode.UNCOMPRESSED,Result.empty(Scan.MODE_UNAVAILABLE));return false;}
        int original=info.flags;
        Result compressed=Result.empty(Scan.ERROR),uncompressed=Result.empty(Scan.ERROR);
        try{
            compressed=observe(automation,phase,false);
            uncompressed=compressed.scan==Scan.TIMEOUT?Result.empty(Scan.SKIPPED_AFTER_TIMEOUT):observe(automation,phase,true);
        }finally{
            try{
                AccessibilityServiceInfo current=automation.getServiceInfo();
                if(current==null)throw new IllegalStateException();
                current.flags=original;automation.setServiceInfo(current);
                AccessibilityServiceInfo checked=automation.getServiceInfo();
                if(checked==null||checked.flags!=original)throw new IllegalStateException();
            }catch(RuntimeException unavailable){uncompressed=Result.empty(Scan.RESTORE_FAILED);}
        }
        emit(phase,Mode.COMPRESSED,compressed);emit(phase,Mode.UNCOMPRESSED,uncompressed);
        // A pre-fallback observation must not leave the service in altered state or have
        // a timed-out/uncertain asynchronous scan in flight. Its contents never prove a pass.
        return safeToResume(compressed.scan)&&safeToResume(uncompressed.scan);
    }
    private static boolean safeToResume(Scan s){return s==Scan.COMPLETE||s==Scan.NO_ROOT||s==Scan.NO_WEBVIEW||s==Scan.MULTIPLE_WEBVIEWS||s==Scan.LIMIT;}
    private QaAxProbe(){}
}
