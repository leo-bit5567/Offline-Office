package qa.officeshell.labqa;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.UiAutomation;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Bitmap;
import android.util.Log;
import android.view.accessibility.AccessibilityWindowInfo;
import android.view.Display;
import android.os.Bundle;
import android.os.Parcelable;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

/** Private test-only proposed locator. No DOM/JS, description fallback, rectangle-only match,
 * coordinate guessing, screenshot persistence, click, logging, or production app changes. Not device-tested. */
final class QaCharacterMarkerLocator {
    enum Marker { ORIGINAL("EDIT-ME-001"), INSERTED("QAJUNITINSERT2026"); final String token;Marker(String s){token=s;} }
    enum ResultCode { FOUND, NO_ROOT, WRONG_WINDOW, NO_WEBVIEW, MULTIPLE_WEBVIEWS, NO_TEXT, DUPLICATE_TEXT, NO_CHARACTER_DATA, INVALID_GEOMETRY, PIXEL_NOT_CORROBORATED, SCREENSHOT_UNAVAILABLE, PROFILE_MISMATCH, WINDOW_OCCLUDED, AMBIGUOUS, LIMIT, TIMEOUT, MODE_UNAVAILABLE, RESTORE_FAILED, STALE, ERROR }
    enum Pixel { NOT_CHECKED, CORROBORATED, INVALID_RANGE, OUTSIDE_SCREEN, PIXEL_LIMIT, LOW_RESOLUTION, BLANK_OR_OCCLUDED, NO_GLYPH_LIKE_INK, ERROR }
    static final class Result {
        final ResultCode code;final QaExactMarkerGeometry.Hit hit;final int window;
        final QaVirtualAncestorPolicy.Path path;final Pixel pixel;final boolean rejectedLeaf,rejectedRepresentation;
        final RevealWitness reveal;
        Result(ResultCode c,QaExactMarkerGeometry.Hit h,int window,QaVirtualAncestorPolicy.Path path,Pixel pixel,boolean rejectedLeaf,boolean rejectedRepresentation){this(c,h,window,path,pixel,rejectedLeaf,rejectedRepresentation,null);}
        Result(ResultCode c,QaExactMarkerGeometry.Hit h,int window,QaVirtualAncestorPolicy.Path path,Pixel pixel,boolean rejectedLeaf,boolean rejectedRepresentation,RevealWitness reveal){code=c;hit=h;this.window=window;this.path=path;this.pixel=pixel;this.rejectedLeaf=rejectedLeaf;this.rejectedRepresentation=rejectedRepresentation;this.reveal=reveal;}
        static Result fail(ResultCode c){return new Result(c,null,-1,QaVirtualAncestorPolicy.Path.NONE,Pixel.NOT_CHECKED,false,false);}
        Result failure(ResultCode c){return new Result(c,null,-1,path,pixel,rejectedLeaf,rejectedRepresentation,reveal);}
        Result withPixels(Pixel p){return new Result(code,hit,window,path,p,rejectedLeaf,rejectedRepresentation,reveal);}
        Result withContradiction(boolean rejected){return new Result(code,hit,window,path,pixel,rejectedLeaf,rejectedRepresentation||rejected,reveal);}
        boolean contradictoryTarget(){return rejectedLeaf||rejectedRepresentation||QaVirtualAncestorPolicy.targetRejection(path);}
    }
    private static final class PixelResult {
        final ResultCode code;final Pixel detail;final DomRefusal inlineRefusal;
        PixelResult(ResultCode code,Pixel detail){this(code,detail,null);}
        PixelResult(ResultCode code,Pixel detail,DomRefusal inlineRefusal){this.code=code;this.detail=detail;this.inlineRefusal=inlineRefusal;}
        static PixelResult fail(ResultCode c){return new PixelResult(c,Pixel.NOT_CHECKED);}
    }
    private static final String APP="org.example.officeshell.office.qa",WEB="android.webkit.WebView";
    private static final String OFFSCREEN="AccessibilityNodeInfo.offscreen";
    private static final String KEY=AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY;
    private static final int MAX_NODES=768,MAX_CHILD_QUERIES=1536,MAX_DEPTH=24,MAX_REQUESTS=12;
    private static final long WALK_MS=3500,SCAN_MS=6000,REVEAL_MS=8000;
    private static final String ORIGINAL_PARAGRAPH="EDIT-ME-001: replace this sentence.";
    private static QaExactMarkerGeometry.Box box(Rect b){return new QaExactMarkerGeometry.Box(b.left,b.top,b.right,b.bottom);}
    private static QaExactMarkerGeometry.Box box(RectF b){return new QaExactMarkerGeometry.Box(b.left,b.top,b.right,b.bottom);}
    private static boolean ours(AccessibilityNodeInfo n){return n!=null&&n.getPackageName()!=null&&APP.contentEquals(n.getPackageName());}
    private static boolean web(AccessibilityNodeInfo n){return ours(n)&&n.getClassName()!=null&&WEB.contentEquals(n.getClassName());}
    private static boolean offscreen(AccessibilityNodeInfo n){return n.getExtras().getBoolean(OFFSCREEN,false);}
    private static Rect bounds(AccessibilityNodeInfo n){Rect b=new Rect();n.getBoundsInScreen(b);return b;}
    private static String boundedText(AccessibilityNodeInfo n){CharSequence t=n.getText();return t==null?null:t.length()>QaExactMarkerGeometry.MAX_TEXT?null:t.toString();}
    private static boolean exactRevealLeaf(AccessibilityNodeInfo n){return exactMarkerLeaf(n,Marker.ORIGINAL);}
    private static boolean exactMarkerLeaf(AccessibilityNodeInfo n,Marker marker){
        if(n==null||marker==null||n.getChildCount()!=0||n.isEditable()||n.isScrollable()||n.getClassName()==null||
            !"android.widget.TextView".contentEquals(n.getClassName()))return false;
        String t=boundedText(n);if(marker==Marker.ORIGINAL)return ORIGINAL_PARAGRAPH.equals(t);
        int i=QaExactMarkerGeometry.uniqueIndex(t,marker.token);
        return i>=0&&ORIGINAL_PARAGRAPH.equals(t.substring(0,i)+t.substring(i+marker.token.length()));
    }
    private static boolean showAction(AccessibilityNodeInfo n){
        return n!=null&&n.getActionList()!=null&&n.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN);
    }
    private static QaTargetRevealPolicy.Target offscreenKind(AccessibilityNodeInfo n){
        if(n==null)return QaTargetRevealPolicy.Target.NOT_CHECKED;
        Bundle e=n.getExtras();if(e==null||!e.containsKey(OFFSCREEN))return QaTargetRevealPolicy.Target.LEAF_OFFSCREEN_ABSENT;
        Object value=e.get(OFFSCREEN);
        if(Boolean.TRUE.equals(value))return QaTargetRevealPolicy.Target.LEAF_OFFSCREEN_TRUE;
        if(Boolean.FALSE.equals(value))return QaTargetRevealPolicy.Target.LEAF_OFFSCREEN_FALSE;
        return QaTargetRevealPolicy.Target.LEAF_OFFSCREEN_INVALID;
    }
    // API35 AccessibilityNodeInfo equality compares exact window/source-node identity.
    // Copies are memory-only and never logged or exported. API33+ recycle is a no-op.
    private static final class RevealWitness {
        final AccessibilityNodeInfo root,web,leaf;final Rect rootBounds,viewport,leafBounds;
        final QaExactMarkerGeometry.Box observedScrollClip;final boolean observedScrollBlocked;
        final QaTargetRevealPolicy.Probe probe;
        RevealWitness(Marker marker,AccessibilityNodeInfo root,AccessibilityNodeInfo web,AccessibilityNodeInfo leaf,
                      Rect rootBounds,Rect viewport,int webviews,int matches,boolean complete,boolean duplicate,boolean foreign,
                      QaExactMarkerGeometry.Box observedScrollClip,boolean observedScrollBlocked){
            this.root=AccessibilityNodeInfo.obtain(root);this.web=web;this.leaf=leaf;
            this.rootBounds=new Rect(rootBounds);this.viewport=viewport==null?null:new Rect(viewport);
            leafBounds=leaf==null?null:bounds(leaf);this.observedScrollClip=observedScrollClip;this.observedScrollBlocked=observedScrollBlocked;
            probe=new QaTargetRevealPolicy.Probe(webviews,matches,complete,duplicate,foreign,exactMarkerLeaf(leaf,marker),
                leaf!=null&&leaf.isVisibleToUser(),offscreenKind(leaf),showAction(leaf));
        }
        boolean same(RevealWitness other){
            return other!=null&&web!=null&&leaf!=null&&other.web!=null&&other.leaf!=null&&viewport!=null&&leafBounds!=null&&
                root.equals(other.root)&&web.equals(other.web)&&leaf.equals(other.leaf)&&rootBounds.equals(other.rootBounds)&&
                viewport.equals(other.viewport)&&leafBounds.equals(other.leafBounds);
        }
    }
    private static final class Walker {
        final long deadline=SystemClock.elapsedRealtime()+WALK_MS;final Marker marker;final int window;
        final Rect rootBounds;final boolean navigationOnly;final List<QaExactMarkerGeometry.Hit> candidates=new ArrayList<>(),leafCandidates=new ArrayList<>();
        int nodes,queries,requests,webviews,matches,leafMatches;boolean limited,duplicate,invalid,rejectedLeaf,stale;
        final QaVirtualAncestorPolicy.Evidence evidence=new QaVirtualAncestorPolicy.Evidence();
        int revealMatches,revealAggregates,revealAncestorsAtLeaf;boolean revealDuplicate,revealForeign;AccessibilityNodeInfo revealWeb,revealLeaf;Rect revealViewport;QaExactMarkerGeometry.Box observedScrollClip;boolean observedScrollBlocked;
        Walker(Marker marker,int window,Rect rootBounds){this(marker,window,rootBounds,false);}
        Walker(Marker marker,int window,Rect rootBounds,boolean navigationOnly){this.marker=marker;this.window=window;this.rootBounds=rootBounds;this.navigationOnly=navigationOnly;}
        RevealWitness witness(AccessibilityNodeInfo root){
            return new RevealWitness(marker,root,revealWeb,revealLeaf,rootBounds,revealViewport,
                webviews,revealMatches,!limited,revealDuplicate||QaTargetRevealPolicy.competingAggregate(revealLeaf!=null,revealAggregates,revealAncestorsAtLeaf),revealForeign,observedScrollClip,observedScrollBlocked);
        }
        boolean step(int depth){if(++nodes>MAX_NODES||depth>MAX_DEPTH||SystemClock.elapsedRealtime()>deadline||Thread.currentThread().isInterrupted()){limited=true;return false;}return true;}
        boolean childStep(){if(++queries>MAX_CHILD_QUERIES||SystemClock.elapsedRealtime()>deadline||Thread.currentThread().isInterrupted()){limited=true;return false;}return true;}
        void discover(AccessibilityNodeInfo n,int depth){
            if(n==null||!step(depth))return;
            if(web(n)&&n.getWindowId()==window&&n.isVisibleToUser()&&!offscreen(n)){
                Rect v=bounds(n);if(!v.intersect(rootBounds)||v.width()<20||v.height()<40)return;
                webviews++;if(webviews>1)return;
                revealWeb=AccessibilityNodeInfo.obtain(n);revealViewport=new Rect(v);
                inspect(n,v,QaVirtualAncestorPolicy.root(box(v)),depth,0);return;
            }
            for(int i=0,end=n.getChildCount();i<end&&!limited&&childStep();i++){
                AccessibilityNodeInfo c=n.getChild(i);try{discover(c,depth+1);}finally{if(c!=null)c.recycle();}
            }
        }
        void inspect(AccessibilityNodeInfo n,Rect viewport,QaVirtualAncestorPolicy.State state,int depth,int matchingAncestors){
            if(n==null||!step(depth))return;
            // Keep the app/window boundary. Chromium virtual-node bounds are not
            // necessarily descendant clips; visit semantic descendants even when an
            // intermediate own rectangle is empty/disjoint/offscreen. Actual candidate
            // and scrollable ancestors retain independent visibility checks.
            if(!ours(n)||n.getWindowId()!=window){revealForeign=true;return;}
            QaExactMarkerGeometry.Box initial=box(bounds(n));
            boolean visible=n.isVisibleToUser(),off=offscreen(n);
            CharSequence raw=n.getText();
            if(raw!=null&&raw.length()>QaExactMarkerGeometry.MAX_TEXT){limited=true;return;}
            String value=boundedText(n);int at=QaExactMarkerGeometry.uniqueIndex(value,marker.token);
            boolean matchingAggregate=false;
            if(at>=0||at==-2){
                boolean terminal=n.getChildCount()==0&&!n.isEditable()&&!n.isScrollable();
                // Count all terminal token matches, including hidden/rejected ones;
                // same-path duplicates are NOT collapsed for navigation.
                {
                    if(at==-2)revealDuplicate=true;
                    if(terminal){revealMatches++;if(exactMarkerLeaf(n,marker)&&revealLeaf==null){
                        revealLeaf=AccessibilityNodeInfo.obtain(n);revealAncestorsAtLeaf=matchingAncestors;observedScrollClip=state.clip;observedScrollBlocked=state.blocked;}}
                    else{revealAggregates++;matchingAggregate=true;}
                }
                evidence.observe(QaVirtualAncestorPolicy.candidatePath(state,box(viewport),initial,visible,off),terminal);
                if(QaVirtualAncestorPolicy.eligible(state,initial,visible,off)){
                    if(at==-2)duplicate=true;
                    else{
                        matches++;
                        if(terminal&&++leafMatches>1)duplicate=true;
                        if(!navigationOnly)request(n,viewport,state.clip,value,at);
                    }
                }else if(terminal)rejectedLeaf=true;
            }
            QaVirtualAncestorPolicy.State next=QaVirtualAncestorPolicy.descend(state,initial,visible,off,n.isScrollable());
            for(int i=0,end=n.getChildCount();i<end&&!limited&&childStep();i++){
                AccessibilityNodeInfo c=n.getChild(i);try{inspect(c,viewport,next,depth+1,matchingAncestors+(matchingAggregate?1:0));}finally{if(c!=null)c.recycle();}
            }
        }
        void request(AccessibilityNodeInfo n,Rect viewport,QaExactMarkerGeometry.Box ancestorClip,String before,int at){
            Rect initial=bounds(n);if(initial.isEmpty()||ancestorClip==null||!box(initial).intersection(ancestorClip).valid())return;
            boolean leaf=n.getChildCount()==0&&!n.isScrollable()&&n.getClassName()!=null&&"android.widget.TextView".contentEquals(n.getClassName());
            if(n.getAvailableExtraData()==null||!n.getAvailableExtraData().contains(KEY))return;
            if(++requests>MAX_REQUESTS||SystemClock.elapsedRealtime()>deadline){limited=true;return;}
            Bundle args=new Bundle();args.putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX,at);
            args.putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH,marker.token.length());
            // Framework refresh writes fresh extras. Reject stale text/window/visibility or changed bounds.
            if(!n.refreshWithExtraData(KEY,args)){invalid=true;return;}
            if(!ours(n)||n.getWindowId()!=window||!n.isVisibleToUser()||offscreen(n)||!before.equals(boundedText(n))||!initial.equals(bounds(n))){stale=true;return;}
            Parcelable[] data=n.getExtras().getParcelableArray(KEY);
            if(data==null||data.length!=marker.token.length()){invalid=true;return;}
            List<QaExactMarkerGeometry.Box> glyphs=new ArrayList<>(data.length);
            for(Parcelable p:data){if(!(p instanceof RectF)){invalid=true;return;}glyphs.add(box((RectF)p));}
            QaExactMarkerGeometry.Hit hit=QaExactMarkerGeometry.range(box(viewport),ancestorClip,box(initial),glyphs,marker.token.length());
            if(hit.code==QaExactMarkerGeometry.Code.FOUND){candidates.add(hit);if(leaf)leafCandidates.add(hit);}
            else {
                invalid=true;
                if(hit.code==QaExactMarkerGeometry.Code.OUTSIDE_VISIBLE_BOUNDS&&QaVirtualAncestorPolicy.positiveGlyphClip(box(viewport),ancestorClip,box(initial),glyphs)){
                    boolean scrollClip=false;
                    if(!ancestorClip.exact(box(viewport)))for(QaExactMarkerGeometry.Box glyph:glyphs)if(!ancestorClip.contains(glyph,0))scrollClip=true;
                    evidence.recordGlyphClip(scrollClip?QaVirtualAncestorPolicy.Path.TARGET_SCROLL_CLIPPED:QaVirtualAncestorPolicy.Path.TARGET_GEOMETRY);
                }
            }
        }
    }
    private static Result scan(UiAutomation automation,Marker marker){
        AccessibilityNodeInfo root=automation.getRootInActiveWindow();if(root==null)return Result.fail(ResultCode.NO_ROOT);
        try{
            if(!ours(root)||!root.isVisibleToUser())return Result.fail(ResultCode.WRONG_WINDOW);
            Rect rb=bounds(root);if(rb.isEmpty())return Result.fail(ResultCode.WRONG_WINDOW);
            Walker w=new Walker(marker,root.getWindowId(),rb);w.discover(root,0);
            Result facts=new Result(ResultCode.ERROR,null,-1,w.evidence.reportedPath(),Pixel.NOT_CHECKED,w.rejectedLeaf,w.evidence.targetRejected(),w.witness(root));
            if(w.limited)return facts.failure(ResultCode.LIMIT);
            if(w.webviews==0)return facts.failure(ResultCode.NO_WEBVIEW);if(w.webviews!=1)return facts.failure(ResultCode.MULTIPLE_WEBVIEWS);
            if(w.duplicate)return facts.failure(ResultCode.DUPLICATE_TEXT);if(w.stale)return facts.failure(ResultCode.STALE);if(w.matches==0)return facts.failure(ResultCode.NO_TEXT);
            if(w.rejectedLeaf||w.evidence.targetRejected())return facts.failure(ResultCode.INVALID_GEOMETRY);
            QaExactMarkerGeometry.Hit hit=QaExactMarkerGeometry.unique(w.candidates);
            if(hit.code==QaExactMarkerGeometry.Code.AMBIGUOUS)return facts.failure(ResultCode.AMBIGUOUS);
            if(hit.code!=QaExactMarkerGeometry.Code.FOUND)return facts.failure(w.invalid?ResultCode.INVALID_GEOMETRY:ResultCode.NO_CHARACTER_DATA);
            // Prefer a narrow exact leaf when available. Aggregate-only exact character geometry
            // is not a public result until the screenshot corroboration below succeeds.
            QaExactMarkerGeometry.Hit leaf=QaExactMarkerGeometry.unique(w.leafCandidates);
            if(leaf.code==QaExactMarkerGeometry.Code.AMBIGUOUS)return facts.failure(ResultCode.AMBIGUOUS);
            if(leaf.code==QaExactMarkerGeometry.Code.FOUND){if(!QaExactMarkerGeometry.sameVisualRange(hit,leaf))return facts.failure(ResultCode.AMBIGUOUS);hit=leaf;}
            return new Result(ResultCode.FOUND,hit,w.window,w.evidence.reportedPath(),Pixel.NOT_CHECKED,w.rejectedLeaf,w.evidence.targetRejected());
        }finally{root.recycle();}
    }
    private static Result boundedScan(UiAutomation automation,Marker marker){
        ExecutorService worker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"qa-marker-range");t.setDaemon(true);return t;});
        Future<Result> future=worker.submit(()->scan(automation,marker));
        try{return future.get(SCAN_MS,TimeUnit.MILLISECONDS);}
        catch(TimeoutException e){return Result.fail(ResultCode.TIMEOUT);}
        catch(InterruptedException e){Thread.currentThread().interrupt();return Result.fail(ResultCode.ERROR);}
        catch(ExecutionException|RuntimeException e){return Result.fail(ResultCode.ERROR);}
        finally{future.cancel(true);worker.shutdownNow();}
    }
    /** Reject any higher-layer visible window intersecting the exact range. Default display only. */
    private static boolean windowClear(UiAutomation automation,Result result){return windowClear(automation,result.window,result.hit.range,1f,false);}
    private static boolean windowClear(UiAutomation automation,int window,QaExactMarkerGeometry.Box range,float pad,boolean requireActive){
        List<AccessibilityWindowInfo> windows=automation.getWindows();if(windows==null||windows.isEmpty())return false;
        try{
            AccessibilityWindowInfo target=null;for(AccessibilityWindowInfo w:windows)if(w.getId()==window){if(target!=null)return false;target=w;}
            if(target==null||target.getDisplayId()!=Display.DEFAULT_DISPLAY||(requireActive&&!target.isActive()))return false;
            Rect rb=new Rect();target.getBoundsInScreen(rb);
            if(!box(rb).contains(range,pad))return false;
            for(AccessibilityWindowInfo w:windows){
                if(w.getDisplayId()!=Display.DEFAULT_DISPLAY||w.getId()==target.getId()||w.getLayer()<=target.getLayer())continue;
                Rect wb=new Rect();w.getBoundsInScreen(wb);if(box(wb).intersection(range).valid())return false;
            }
            return true;
        }finally{for(AccessibilityWindowInfo w:windows)if(w!=null)w.recycle();}
    }
    /** Never persist pixels, never return a bitmap or OCR contents from the worker. */
    private static PixelResult pixels(UiAutomation automation,Marker marker,Result result){return pixels(automation,marker,result,false,null);}
    private static boolean activeWitness(UiAutomation automation,RevealWitness witness){
        AccessibilityNodeInfo root=automation.getRootInActiveWindow();try{
            return root!=null&&witness!=null&&ours(root)&&root.isVisibleToUser()&&root.equals(witness.root)&&bounds(root).equals(witness.rootBounds);
        }finally{if(root!=null)root.recycle();}
    }
    private static PixelResult pixels(UiAutomation automation,Marker marker,Result result,boolean strictDom,QaDomExactRange.InlineEvidence inline){
        ExecutorService worker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"qa-marker-pixels");t.setDaemon(true);return t;});
        Future<PixelResult> future=worker.submit(()->{
            Bitmap raw=null,copy=null;
            try{
                QaExactMarkerGeometry.Box windowRange=QaDomExactRange.windowRange(result.hit,inline);
                if(strictDom?(windowRange==null||!activeWitness(automation,result.reveal)||!windowClear(automation,result.window,windowRange,1f,true)):
                    !windowClear(automation,result))return PixelResult.fail(ResultCode.WINDOW_OCCLUDED);
                raw=automation.takeScreenshot();if(raw==null)return PixelResult.fail(ResultCode.SCREENSHOT_UNAVAILABLE);
                int w=raw.getWidth(),h=raw.getHeight();if(!QaMarkerProfile.screenshot(w,h))return PixelResult.fail(ResultCode.PROFILE_MISMATCH);
                if(raw.getConfig()==Bitmap.Config.HARDWARE){copy=raw.copy(Bitmap.Config.ARGB_8888,false);if(copy==null)return PixelResult.fail(ResultCode.SCREENSHOT_UNAVAILABLE);}
                final Bitmap image=copy==null?raw:copy;
                QaMarkerPixelEvidence.Pixels source=new QaMarkerPixelEvidence.Pixels(){public int width(){return image.getWidth();}public int height(){return image.getHeight();}public int argb(int x,int y){return image.getPixel(x,y);}};
                QaMarkerPixelEvidence.Code evidence=QaMarkerPixelEvidence.check(source,result.hit,marker.token);
                DomRefusal inlineRefusal=null;
                if(strictDom&&inline!=null&&evidence==QaMarkerPixelEvidence.Code.CORROBORATED){
                    QaColorMarkerGeometry.Pixels rows=new QaColorMarkerGeometry.Pixels(){
                        public int width(){return image.getWidth();}public int height(){return image.getHeight();}
                        public void row(int y,int x,int count,int[] into){image.getPixels(into,0,count,x,y,count,1);}
                    };
                    DomRefusal checked=QaDomExactRange.inlinePixels(rows,result.hit,inline);
                    if(checked!=DomRefusal.NONE)inlineRefusal=checked;
                }
                if(strictDom&&(!activeWitness(automation,result.reveal)||!windowClear(automation,result.window,windowRange,1f,true)))return PixelResult.fail(ResultCode.WINDOW_OCCLUDED);
                return new PixelResult(evidence==QaMarkerPixelEvidence.Code.CORROBORATED&&inlineRefusal==null?ResultCode.FOUND:ResultCode.PIXEL_NOT_CORROBORATED,Pixel.valueOf(evidence.name()),inlineRefusal);
            }catch(RuntimeException e){return PixelResult.fail(ResultCode.SCREENSHOT_UNAVAILABLE);}
            finally{if(copy!=null)copy.recycle();if(raw!=null)raw.recycle();}
        });
        try{return future.get(SCAN_MS,TimeUnit.MILLISECONDS);}
        catch(TimeoutException e){return PixelResult.fail(ResultCode.TIMEOUT);}
        catch(InterruptedException e){Thread.currentThread().interrupt();return PixelResult.fail(ResultCode.ERROR);}
        catch(ExecutionException|RuntimeException e){return PixelResult.fail(ResultCode.ERROR);}
        finally{future.cancel(true);worker.shutdownNow();}
    }
    // Independent exact DOM character-range proof, restricted to fully visible,
    // unique AX terminal identity that has NO_CHARACTER_DATA (not invalid data).
    // No action or fallback is attempted after a refused/unsafe proof.
    static boolean domEligible(Result ax){
        if(ax==null||ax.code!=ResultCode.NO_CHARACTER_DATA||ax.path!=QaVirtualAncestorPolicy.Path.ALL_VISIBLE||
            ax.pixel!=Pixel.NOT_CHECKED||ax.contradictoryTarget()||ax.reveal==null)return false;
        RevealWitness w=ax.reveal;QaTargetRevealPolicy.Probe p=w.probe;
        return p.complete&&!p.foreign&&!p.duplicate&&p.webviews==1&&p.leafMatches==1&&p.exactLeaf&&p.visible&&
            (p.offscreen==QaTargetRevealPolicy.Target.LEAF_OFFSCREEN_FALSE||p.offscreen==QaTargetRevealPolicy.Target.LEAF_OFFSCREEN_ABSENT)&&
            w.viewport!=null&&w.leafBounds!=null&&!w.observedScrollBlocked&&w.observedScrollClip!=null&&w.observedScrollClip.valid();
    }
    static boolean domRow(Result ax,QaColorMarkerLocator.Result color,QaTargetRevealPolicy.Result navigation,boolean original){
        if(!domEligible(ax)||navigation==null||navigation.code!=QaTargetRevealPolicy.Code.NOT_CHECKED||navigation.target!=QaTargetRevealPolicy.Target.NOT_CHECKED)return false;
        if(color==null)return !original;
        return color.code==QaColorMarkerLocator.Code.SHAPE_REJECTED&&
          (color.shape==QaColorMarkerLocator.Shape.MULTIPLE_ROWS||color.shape==QaColorMarkerLocator.Shape.SHAPE)&&
          color.scale!=null&&color.scale!=QaColorMarkerLocator.Scale.NOT_CHECKED&&color.viewport!=null&&color.viewport!=QaColorMarkerLocator.Viewport.NOT_CHECKED;
    }
    private static boolean sameDomWitness(Result a,Result b){
        return domEligible(a)&&domEligible(b)&&a.reveal.same(b.reveal)&&a.reveal.observedScrollClip.exact(b.reveal.observedScrollClip)&&a.reveal.probe.offscreen==b.reveal.probe.offscreen;
    }
    private static Result freshDom(UiAutomation automation,Marker marker,Result prior){
        Result next=boundedScan(automation,marker);return sameDomWitness(prior,next)?next:null;
    }
    private static QaDomExactRange.Sample domSample(Result ax,Marker marker,long deadline,DomDiagnostic diagnostic){
        RevealWitness w=ax.reveal;return QaDomExactRange.sample(marker,w.viewport,w.leafBounds,w.observedScrollClip,deadline,diagnostic);
    }
    private static boolean domPixels(UiAutomation automation,Marker marker,Result ax,QaDomExactRange.Sample sample,DomDiagnostic diagnostic,DomRefusal fallback){
        if(sample==null){diagnostic.reason=fallback;return false;}int window=ax.reveal.root.getWindowId();
        Result r=new Result(ResultCode.FOUND,sample.hit,window,ax.path,Pixel.NOT_CHECKED,false,false,ax.reveal);
        PixelResult evidence=pixels(automation,marker,r,true,sample.inline);
        if(evidence.code==ResultCode.FOUND&&evidence.detail==Pixel.CORROBORATED)return true;
        diagnostic.reason=evidence.inlineRefusal!=null?evidence.inlineRefusal:domPixelReason(evidence.code,evidence.detail,fallback);return false;
    }
    private static final class DomProof {
        final Result ax;final QaDomExactRange.Sample end;
        DomProof(Result a,QaDomExactRange.Sample s){ax=a;end=s;}
    }
    enum DomRefusal { NOT_CHECKED, NONE, ENTRY, MODE_UNAVAILABLE, DEADLINE, AX_FIRST, AX_SECOND, AX_THIRD, AX_FINAL,
        NATIVE_BEFORE, NATIVE_AFTER, NATIVE_RESUMED, NATIVE_ACTIVITY, NATIVE_DECOR, NATIVE_WEB_COUNT, NATIVE_WEB_STATE, NATIVE_MATRIX, NATIVE_DISPLAY, NATIVE_PROFILE, NATIVE_GLOBAL_FRAME, NATIVE_AX_FRAME, NATIVE_SCREEN_BOUNDS, DOM_SCRIPT, DOM_ANCESTOR_STYLE, DOM_CLIP_RECT, DOM_CLIP_TRANSFORM, DOM_GLYPH_CLIPPED, DOM_GLYPH_ANCESTOR_BOTH, DOM_GLYPH_ANCESTOR_X, DOM_GLYPH_ANCESTOR_Y, DOM_GLYPH_INVALID, DOM_GLYPH_PARAGRAPH_BOTH, DOM_GLYPH_PARAGRAPH_BOTTOM_FAR, DOM_GLYPH_PARAGRAPH_BOTTOM_NEAR, DOM_GLYPH_PARAGRAPH_TOP_FAR, DOM_GLYPH_PARAGRAPH_TOP_NEAR, DOM_GLYPH_PARAGRAPH_X, DOM_GLYPH_PARAGRAPH_Y_FAR, DOM_GLYPH_PARAGRAPH_Y_NEAR, DOM_GLYPH_VIEWPORT_BOTH, DOM_GLYPH_VIEWPORT_X, DOM_GLYPH_VIEWPORT_Y, DOM_HIT, DOM_INLINE_STYLE, DOM_INLINE_WITNESS, DOM_INLINE_MAPPING,
        DOM_INLINE_MAP_VIEWPORT_INPUT, DOM_INLINE_MAP_DPR, DOM_INLINE_MAP_CSS_VIEWPORT, DOM_INLINE_MAP_PHYSICAL_WIDTH, DOM_INLINE_MAP_PHYSICAL_HEIGHT, DOM_INLINE_MAP_HEIGHT_SOURCE_INNER_ONLY, DOM_INLINE_MAP_HEIGHT_SOURCE_VISUAL_ONLY, DOM_INLINE_MAP_HEIGHT_BOTH_ABOVE, DOM_INLINE_MAP_HEIGHT_BOTH_BELOW, DOM_INLINE_MAP_HEIGHT_BOTH_OPPOSITE, DOM_INLINE_MAP_HEIGHT_INNER_ABOVE, DOM_INLINE_MAP_HEIGHT_INNER_BELOW, DOM_INLINE_MAP_HEIGHT_VISUAL_ABOVE, DOM_INLINE_MAP_HEIGHT_VISUAL_BELOW, DOM_INLINE_MAP_NODE_INTERSECTION, DOM_INLINE_MAP_REAL_CLIP, DOM_INLINE_MAP_RANGE_INVALID, DOM_INLINE_MAP_RANGE_VIEWPORT, DOM_INLINE_MAP_RANGE_CLIP, DOM_INLINE_MAP_RANGE_NODE, DOM_INLINE_MAP_RANGE_AGGREGATE, DOM_INLINE_MAP_RANGE_ORDER, DOM_INLINE_MAP_RANGE_OTHER, DOM_INLINE_MAP_INPUT, DOM_INLINE_MAP_SOURCE_CLIP, DOM_INLINE_MAP_SOURCE_WIDTH, DOM_INLINE_MAP_NODE, DOM_INLINE_MAP_ALL_GLYPH, DOM_INLINE_MAP_ALL_ORDER, DOM_INLINE_MAP_UNION, DOM_INLINE_MAP_TOKEN, DOM_INLINE_MAP_TOKEN_CENTER, DOM_INLINE_MAP_TOKEN_WIDTH, DOM_INLINE_MAP_SPILL, DOM_INLINE_MAP_POST_GEOMETRY, DOM_INLINE_MAP_PARAGRAPH_LEAF, DOM_INLINE_MAP_EXTENT_VIEWPORT, DOM_INLINE_MAP_EXTENT_CLIP, DOM_INLINE_MAP_PARAGRAPH_CLIP, DOM_INLINE_MAP_TAP, DOM_INLINE_MAP_PARAGRAPH_AGGREGATE, DOM_INLINE_MAP_ALL_AX, DOM_INLINE_MAP_ALL_CLIP, DOM_INLINE_MAP_ALL_EXTENT, DOM_INLINE_MAP_DECODE, DOM_INLINE_AX_TOKEN_LEFT_NEAR_P_MODEL, DOM_INLINE_AX_TOKEN_LEFT_NEAR_TEXT_MODEL, DOM_INLINE_AX_TOKEN_LEFT_NEAR_OTHER, DOM_INLINE_AX_TOKEN_LEFT_FAR_P_MODEL, DOM_INLINE_AX_TOKEN_LEFT_FAR_TEXT_MODEL, DOM_INLINE_AX_TOKEN_LEFT_FAR_OTHER, DOM_INLINE_AX_TOKEN_TOP_NEAR_P_MODEL, DOM_INLINE_AX_TOKEN_TOP_NEAR_TEXT_MODEL, DOM_INLINE_AX_TOKEN_TOP_NEAR_OTHER, DOM_INLINE_AX_TOKEN_TOP_FAR_P_MODEL, DOM_INLINE_AX_TOKEN_TOP_FAR_TEXT_MODEL, DOM_INLINE_AX_TOKEN_TOP_FAR_OTHER, DOM_INLINE_AX_TOKEN_RIGHT_NEAR_P_MODEL, DOM_INLINE_AX_TOKEN_RIGHT_NEAR_TEXT_MODEL, DOM_INLINE_AX_TOKEN_RIGHT_NEAR_OTHER, DOM_INLINE_AX_TOKEN_RIGHT_FAR_P_MODEL, DOM_INLINE_AX_TOKEN_RIGHT_FAR_TEXT_MODEL, DOM_INLINE_AX_TOKEN_RIGHT_FAR_OTHER, DOM_INLINE_AX_TOKEN_BOTTOM_NEAR_P_MODEL, DOM_INLINE_AX_TOKEN_BOTTOM_NEAR_TEXT_MODEL, DOM_INLINE_AX_TOKEN_BOTTOM_NEAR_OTHER, DOM_INLINE_AX_TOKEN_BOTTOM_FAR_P_MODEL, DOM_INLINE_AX_TOKEN_BOTTOM_FAR_TEXT_MODEL, DOM_INLINE_AX_TOKEN_BOTTOM_FAR_OTHER, DOM_INLINE_AX_EXTENT_LEFT_NEAR_P_MODEL, DOM_INLINE_AX_EXTENT_LEFT_NEAR_TEXT_MODEL, DOM_INLINE_AX_EXTENT_LEFT_NEAR_OTHER, DOM_INLINE_AX_EXTENT_LEFT_FAR_P_MODEL, DOM_INLINE_AX_EXTENT_LEFT_FAR_TEXT_MODEL, DOM_INLINE_AX_EXTENT_LEFT_FAR_OTHER, DOM_INLINE_AX_EXTENT_TOP_NEAR_P_MODEL, DOM_INLINE_AX_EXTENT_TOP_NEAR_TEXT_MODEL, DOM_INLINE_AX_EXTENT_TOP_NEAR_OTHER, DOM_INLINE_AX_EXTENT_TOP_FAR_P_MODEL, DOM_INLINE_AX_EXTENT_TOP_FAR_TEXT_MODEL, DOM_INLINE_AX_EXTENT_TOP_FAR_OTHER, DOM_INLINE_AX_EXTENT_RIGHT_NEAR_P_MODEL, DOM_INLINE_AX_EXTENT_RIGHT_NEAR_TEXT_MODEL, DOM_INLINE_AX_EXTENT_RIGHT_NEAR_OTHER, DOM_INLINE_AX_EXTENT_RIGHT_FAR_P_MODEL, DOM_INLINE_AX_EXTENT_RIGHT_FAR_TEXT_MODEL, DOM_INLINE_AX_EXTENT_RIGHT_FAR_OTHER, DOM_INLINE_AX_EXTENT_BOTTOM_NEAR_P_MODEL, DOM_INLINE_AX_EXTENT_BOTTOM_NEAR_TEXT_MODEL, DOM_INLINE_AX_EXTENT_BOTTOM_NEAR_OTHER, DOM_INLINE_AX_EXTENT_BOTTOM_FAR_P_MODEL, DOM_INLINE_AX_EXTENT_BOTTOM_FAR_TEXT_MODEL, DOM_INLINE_AX_EXTENT_BOTTOM_FAR_OTHER,
        DOM_INLINE_COLOR_ERROR, DOM_INLINE_COLOR_LIMIT, DOM_INLINE_COLOR_CLIP, DOM_INLINE_COLOR_AX, DOM_INLINE_COLOR_OUTSIDE,
        DOM_INLINE_COLOR_AX_LEFT_NEAR_LINE_NEAR_MATCH, DOM_INLINE_COLOR_AX_LEFT_NEAR_LINE_NEAR_PALE_MODEL, DOM_INLINE_COLOR_AX_LEFT_NEAR_LINE_NEAR_OTHER,
        DOM_INLINE_COLOR_AX_LEFT_NEAR_LINE_FAR_MATCH, DOM_INLINE_COLOR_AX_LEFT_NEAR_LINE_FAR_PALE_MODEL, DOM_INLINE_COLOR_AX_LEFT_NEAR_LINE_FAR_OTHER,
        DOM_INLINE_COLOR_AX_LEFT_FAR_LINE_FAR_MATCH, DOM_INLINE_COLOR_AX_LEFT_FAR_LINE_FAR_PALE_MODEL, DOM_INLINE_COLOR_AX_LEFT_FAR_LINE_FAR_OTHER,
        DOM_INLINE_COLOR_AX_TOP_NEAR_LINE_NEAR_MATCH, DOM_INLINE_COLOR_AX_TOP_NEAR_LINE_NEAR_PALE_MODEL, DOM_INLINE_COLOR_AX_TOP_NEAR_LINE_NEAR_OTHER,
        DOM_INLINE_COLOR_AX_TOP_NEAR_LINE_FAR_MATCH, DOM_INLINE_COLOR_AX_TOP_NEAR_LINE_FAR_PALE_MODEL, DOM_INLINE_COLOR_AX_TOP_NEAR_LINE_FAR_OTHER,
        DOM_INLINE_COLOR_AX_TOP_FAR_LINE_FAR_MATCH, DOM_INLINE_COLOR_AX_TOP_FAR_LINE_FAR_PALE_MODEL, DOM_INLINE_COLOR_AX_TOP_FAR_LINE_FAR_OTHER,
        DOM_INLINE_COLOR_AX_RIGHT_NEAR_LINE_NEAR_MATCH, DOM_INLINE_COLOR_AX_RIGHT_NEAR_LINE_NEAR_PALE_MODEL, DOM_INLINE_COLOR_AX_RIGHT_NEAR_LINE_NEAR_OTHER,
        DOM_INLINE_COLOR_AX_RIGHT_NEAR_LINE_FAR_MATCH, DOM_INLINE_COLOR_AX_RIGHT_NEAR_LINE_FAR_PALE_MODEL, DOM_INLINE_COLOR_AX_RIGHT_NEAR_LINE_FAR_OTHER,
        DOM_INLINE_COLOR_AX_RIGHT_FAR_LINE_FAR_MATCH, DOM_INLINE_COLOR_AX_RIGHT_FAR_LINE_FAR_PALE_MODEL, DOM_INLINE_COLOR_AX_RIGHT_FAR_LINE_FAR_OTHER,
        DOM_INLINE_COLOR_AX_BOTTOM_NEAR_LINE_NEAR_MATCH, DOM_INLINE_COLOR_AX_BOTTOM_NEAR_LINE_NEAR_PALE_MODEL, DOM_INLINE_COLOR_AX_BOTTOM_NEAR_LINE_NEAR_OTHER,
        DOM_INLINE_COLOR_AX_BOTTOM_NEAR_LINE_FAR_MATCH, DOM_INLINE_COLOR_AX_BOTTOM_NEAR_LINE_FAR_PALE_MODEL, DOM_INLINE_COLOR_AX_BOTTOM_NEAR_LINE_FAR_OTHER,
        DOM_INLINE_COLOR_AX_BOTTOM_FAR_LINE_FAR_MATCH, DOM_INLINE_COLOR_AX_BOTTOM_FAR_LINE_FAR_PALE_MODEL, DOM_INLINE_COLOR_AX_BOTTOM_FAR_LINE_FAR_OTHER,
        DOM_INLINE_COLOR_OUTSIDE_LEFT_NEAR_MATCH, DOM_INLINE_COLOR_OUTSIDE_LEFT_NEAR_PALE_MODEL, DOM_INLINE_COLOR_OUTSIDE_LEFT_NEAR_OTHER,
        DOM_INLINE_COLOR_OUTSIDE_LEFT_FAR_MATCH, DOM_INLINE_COLOR_OUTSIDE_LEFT_FAR_PALE_MODEL, DOM_INLINE_COLOR_OUTSIDE_LEFT_FAR_OTHER,
        DOM_INLINE_COLOR_OUTSIDE_TOP_NEAR_MATCH, DOM_INLINE_COLOR_OUTSIDE_TOP_NEAR_PALE_MODEL, DOM_INLINE_COLOR_OUTSIDE_TOP_NEAR_OTHER,
        DOM_INLINE_COLOR_OUTSIDE_TOP_FAR_MATCH, DOM_INLINE_COLOR_OUTSIDE_TOP_FAR_PALE_MODEL, DOM_INLINE_COLOR_OUTSIDE_TOP_FAR_OTHER,
        DOM_INLINE_COLOR_OUTSIDE_RIGHT_NEAR_MATCH, DOM_INLINE_COLOR_OUTSIDE_RIGHT_NEAR_PALE_MODEL, DOM_INLINE_COLOR_OUTSIDE_RIGHT_NEAR_OTHER,
        DOM_INLINE_COLOR_OUTSIDE_RIGHT_FAR_MATCH, DOM_INLINE_COLOR_OUTSIDE_RIGHT_FAR_PALE_MODEL, DOM_INLINE_COLOR_OUTSIDE_RIGHT_FAR_OTHER,
        DOM_INLINE_COLOR_OUTSIDE_BOTTOM_NEAR_MATCH, DOM_INLINE_COLOR_OUTSIDE_BOTTOM_NEAR_PALE_MODEL, DOM_INLINE_COLOR_OUTSIDE_BOTTOM_NEAR_OTHER,
        DOM_INLINE_COLOR_OUTSIDE_BOTTOM_FAR_MATCH, DOM_INLINE_COLOR_OUTSIDE_BOTTOM_FAR_PALE_MODEL, DOM_INLINE_COLOR_OUTSIDE_BOTTOM_FAR_OTHER,
        DOM_INLINE_COLOR_MISSING, DOM_PARAGRAPH, DOM_RANGE_COUNT, DOM_SCRIPT_ERROR, DOM_TEXT_NODES, DOM_TOKEN_IDENTITY, DOM_TRANSFORM, DOM_TREE, DOM_VISUAL_PROFILE, DOM_DECODE, DOM_MAPPING, DOM_VIEWPORT_MAPPING, DOM_CLIP_MAPPING, DOM_GLYPH_MAPPING, SAMPLE_TIMEOUT, SAMPLE_ERROR,
        PIXELS_FIRST, PIXELS_SECOND, PIXEL_WINDOW_OCCLUDED, PIXEL_SCREENSHOT_UNAVAILABLE, PIXEL_PROFILE_MISMATCH, PIXEL_TIMEOUT, PIXEL_ERROR, PIXEL_INVALID_RANGE, PIXEL_OUTSIDE_SCREEN, PIXEL_LIMIT, PIXEL_LOW_RESOLUTION, PIXEL_BLANK_OR_OCCLUDED, PIXEL_NO_GLYPH_LIKE_INK, TARGET_SECOND, GEOMETRY_SECOND, TARGET_FINAL, GEOMETRY_FINAL,
        WINDOW_FINAL, RESTORE_FAILED, RESTORED_WINDOW_WITHOUT_FLAG, RESTORED_WINDOW_BEFORE, RESTORED_TARGET, RESTORED_GEOMETRY, RESTORED_WINDOW_AFTER, ERROR }
    static DomRefusal domPixelReason(ResultCode code,Pixel detail,DomRefusal fallback){
        return switch(code){
            case WINDOW_OCCLUDED -> DomRefusal.PIXEL_WINDOW_OCCLUDED;
            case SCREENSHOT_UNAVAILABLE -> DomRefusal.PIXEL_SCREENSHOT_UNAVAILABLE;
            case PROFILE_MISMATCH -> DomRefusal.PIXEL_PROFILE_MISMATCH;
            case TIMEOUT -> DomRefusal.PIXEL_TIMEOUT;
            case ERROR -> DomRefusal.PIXEL_ERROR;
            case PIXEL_NOT_CORROBORATED -> switch(detail){
                case INVALID_RANGE -> DomRefusal.PIXEL_INVALID_RANGE;
                case OUTSIDE_SCREEN -> DomRefusal.PIXEL_OUTSIDE_SCREEN;
                case PIXEL_LIMIT -> DomRefusal.PIXEL_LIMIT;
                case LOW_RESOLUTION -> DomRefusal.PIXEL_LOW_RESOLUTION;
                case BLANK_OR_OCCLUDED -> DomRefusal.PIXEL_BLANK_OR_OCCLUDED;
                case NO_GLYPH_LIKE_INK -> DomRefusal.PIXEL_NO_GLYPH_LIKE_INK;
                case ERROR -> DomRefusal.PIXEL_ERROR;
                default -> fallback;
            };
            default -> fallback;
        };
    }
    static final class DomDiagnostic {
        DomRefusal reason=DomRefusal.NOT_CHECKED;boolean inlineCorroborated=false;
        <T> T refuse(DomRefusal reason){this.reason=reason;return null;}
    }
    private static DomProof domStable(UiAutomation automation,Marker marker,Result prior,long deadline,DomDiagnostic diagnostic){
        if(SystemClock.elapsedRealtime()>=deadline)return diagnostic.refuse(DomRefusal.DEADLINE);
        Result a=freshDom(automation,marker,prior);if(a==null)return diagnostic.refuse(DomRefusal.AX_FIRST);
        if(SystemClock.elapsedRealtime()>=deadline)return diagnostic.refuse(DomRefusal.DEADLINE);
        QaDomExactRange.Sample first=domSample(a,marker,deadline,diagnostic);
        if(first==null)return null;
        if(SystemClock.elapsedRealtime()>=deadline)return diagnostic.refuse(DomRefusal.DEADLINE);
        if(!domPixels(automation,marker,a,first,diagnostic,DomRefusal.PIXELS_FIRST))return null;
        if(SystemClock.elapsedRealtime()>=deadline)return diagnostic.refuse(DomRefusal.DEADLINE);
        Result b=freshDom(automation,marker,a);if(b==null)return diagnostic.refuse(DomRefusal.AX_SECOND);
        if(SystemClock.elapsedRealtime()>=deadline)return diagnostic.refuse(DomRefusal.DEADLINE);
        QaDomExactRange.Sample second=domSample(b,marker,deadline,diagnostic);if(second==null)return null;
        if(!first.sameTarget(second))return diagnostic.refuse(DomRefusal.TARGET_SECOND);
        if(SystemClock.elapsedRealtime()>=deadline)return diagnostic.refuse(DomRefusal.DEADLINE);
        if(!first.sameGeometry(second))return diagnostic.refuse(DomRefusal.GEOMETRY_SECOND);
        if(!domPixels(automation,marker,b,second,diagnostic,DomRefusal.PIXELS_SECOND))return null;
        if(SystemClock.elapsedRealtime()>=deadline)return diagnostic.refuse(DomRefusal.DEADLINE);
        Result c=freshDom(automation,marker,b);if(c==null)return diagnostic.refuse(DomRefusal.AX_THIRD);
        if(SystemClock.elapsedRealtime()>=deadline)return diagnostic.refuse(DomRefusal.DEADLINE);
        QaDomExactRange.Sample end=domSample(c,marker,deadline,diagnostic);if(end==null)return null;
        if(!second.sameTarget(end))return diagnostic.refuse(DomRefusal.TARGET_FINAL);
        if(SystemClock.elapsedRealtime()>=deadline)return diagnostic.refuse(DomRefusal.DEADLINE);
        if(!second.sameGeometry(end)||!first.sameGeometry(end))return diagnostic.refuse(DomRefusal.GEOMETRY_FINAL);
        Result finalAx=freshDom(automation,marker,c);if(finalAx==null)return diagnostic.refuse(DomRefusal.AX_FINAL);
        if(SystemClock.elapsedRealtime()>=deadline)return diagnostic.refuse(DomRefusal.DEADLINE);
        if(!boundedActiveWindow(automation,finalAx.reveal,QaDomExactRange.windowRange(end.hit,end.inline),deadline))return diagnostic.refuse(DomRefusal.WINDOW_FINAL);
        return SystemClock.elapsedRealtime()<deadline?new DomProof(finalAx,end):diagnostic.refuse(DomRefusal.DEADLINE);
    }
    private static boolean boundedActiveWindow(UiAutomation automation,RevealWitness witness,QaExactMarkerGeometry.Box range,long deadline){
        if(range==null||!range.valid())return false;long allowed=Math.min(SCAN_MS,deadline-SystemClock.elapsedRealtime());if(allowed<=0)return false;
        ExecutorService worker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"qa-dom-final-window");t.setDaemon(true);return t;});
        Future<Boolean> f=worker.submit(()->activeWitness(automation,witness)&&windowClear(automation,witness.root.getWindowId(),range,1f,true));
        try{return f.get(allowed,TimeUnit.MILLISECONDS)&&SystemClock.elapsedRealtime()<deadline;}
        catch(InterruptedException e){Thread.currentThread().interrupt();return false;}
        catch(TimeoutException|ExecutionException|RuntimeException e){return false;}
        finally{f.cancel(true);worker.shutdownNow();}
    }
    static QaExactMarkerGeometry.Hit proveDomStable(UiAutomation automation,Marker marker,String syntheticSourceSha,Result first,Result second,long deadline,DomDiagnostic diagnostic){
        if(marker==null)return diagnostic.refuse(DomRefusal.ENTRY);
        if(SystemClock.elapsedRealtime()>=deadline)return diagnostic.refuse(DomRefusal.DEADLINE);
        if(!QaColorMarkerLocator.ORIGINAL_SHA256.equals(syntheticSourceSha)||!sameDomWitness(first,second))return diagnostic.refuse(DomRefusal.ENTRY);
        AccessibilityServiceInfo info;
        try{info=automation.getServiceInfo();}catch(RuntimeException e){return diagnostic.refuse(DomRefusal.MODE_UNAVAILABLE);}
        if(info==null)return diagnostic.refuse(DomRefusal.MODE_UNAVAILABLE);
        int original=info.flags,flag=AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS|AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        DomProof result=null;boolean restored=false;
        try{
            info.flags=original|flag;automation.setServiceInfo(info);
            AccessibilityServiceInfo check=automation.getServiceInfo();
            if(check!=null&&(check.flags&flag)==flag)result=domStable(automation,marker,second,deadline,diagnostic);
            else diagnostic.reason=DomRefusal.MODE_UNAVAILABLE;
        }catch(RuntimeException e){result=null;diagnostic.reason=DomRefusal.ERROR;}
        finally{
            try{AccessibilityServiceInfo restore=automation.getServiceInfo();
                if(restore!=null){restore.flags=original;automation.setServiceInfo(restore);
                    AccessibilityServiceInfo check=automation.getServiceInfo();restored=check!=null&&check.flags==original;}
            }catch(RuntimeException e){restored=false;}
        }
        if(!restored)return diagnostic.refuse(DomRefusal.RESTORE_FAILED);
        if(result==null)return null;
        if(SystemClock.elapsedRealtime()>=deadline)return diagnostic.refuse(DomRefusal.DEADLINE);
        // Existing fail-closed post-restore checks retained; only classify the reason.
        if(!boundedActiveWindow(automation,result.ax.reveal,QaDomExactRange.windowRange(result.end.hit,result.end.inline),deadline))
            return diagnostic.refuse((original&AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS)==0?DomRefusal.RESTORED_WINDOW_WITHOUT_FLAG:DomRefusal.RESTORED_WINDOW_BEFORE);
        QaDomExactRange.Sample afterRestore=domSample(result.ax,marker,deadline,diagnostic);
        if(afterRestore==null)return null;
        if(!result.end.sameTarget(afterRestore))return diagnostic.refuse(DomRefusal.RESTORED_TARGET);
        if(!result.end.sameGeometry(afterRestore))return diagnostic.refuse(DomRefusal.RESTORED_GEOMETRY);
        if(!boundedActiveWindow(automation,result.ax.reveal,QaDomExactRange.windowRange(afterRestore.hit,afterRestore.inline),deadline))return diagnostic.refuse(DomRefusal.RESTORED_WINDOW_AFTER);
        if(SystemClock.elapsedRealtime()>=deadline)return diagnostic.refuse(DomRefusal.DEADLINE);
        diagnostic.reason=DomRefusal.NONE;diagnostic.inlineCorroborated=afterRestore.inline!=null;return afterRestore.hit;
    }
    /** One exact target-scoped navigation request, never a click, a coordinate,
     * or evidence of visibility. The prior failure's identity/geometry witness must
     * match the entirely fresh unique terminal and visible WebView before action. */
    private static QaTargetRevealPolicy.Result revealScan(UiAutomation automation,RevealWitness before){
        long deadline=SystemClock.elapsedRealtime()+REVEAL_MS-1000;
        // Profile screenshot is asynchronous. Perform it BEFORE the fresh complete
        // uniqueness traversal so no stale leaf count authorizes an action.
        boolean profile=false;Bitmap shot=automation.takeScreenshot();try{profile=shot!=null&&QaMarkerProfile.screenshot(shot.getWidth(),shot.getHeight());}
        finally{if(shot!=null)shot.recycle();}
        if(!profile)return new QaTargetRevealPolicy.Result(QaTargetRevealPolicy.Code.PROFILE_MISMATCH,before.probe.target());
        AccessibilityNodeInfo root=automation.getRootInActiveWindow();
        if(root==null)return QaTargetRevealPolicy.Result.fail(QaTargetRevealPolicy.Code.WRONG_WINDOW);
        try{
            if(!ours(root)||!root.isVisibleToUser()||!before.root.equals(root)||!before.rootBounds.equals(bounds(root)))
                return QaTargetRevealPolicy.Result.fail(QaTargetRevealPolicy.Code.WRONG_WINDOW);
            // Non-pointer navigation may touch the viewport/window boundary; the
            // glyph proof's independent 1px inward pad remains unchanged.
            if(before.viewport==null||!windowClear(automation,root.getWindowId(),box(before.viewport),0f,true))
                return new QaTargetRevealPolicy.Result(QaTargetRevealPolicy.Code.WINDOW_OCCLUDED,before.probe.target());
            Walker w=new Walker(Marker.ORIGINAL,root.getWindowId(),bounds(root),true);w.discover(root,0);
            RevealWitness fresh=w.witness(root);
            if(w.limited)return new QaTargetRevealPolicy.Result(QaTargetRevealPolicy.Code.LIMIT,fresh.probe.target());
            if(!before.same(fresh)||!fresh.probe.eligible()||!fresh.probe.action)
                return QaTargetRevealPolicy.request(before.probe,fresh.probe,before.same(fresh),true,true,true,true,()->false);
            // Revalidate exact source identities, action, affirmative offscreen,
            // and immutable geometry after the post-screenshot full traversal.
            if(!fresh.root.refresh()||!fresh.web.refresh()||!fresh.leaf.refresh())
                return new QaTargetRevealPolicy.Result(QaTargetRevealPolicy.Code.CHANGED,fresh.probe.target());
            Rect liveView=bounds(fresh.web);boolean viewClipped=liveView.intersect(bounds(fresh.root));
            boolean same=before.same(fresh)&&fresh.rootBounds.equals(bounds(fresh.root))&&viewClipped&&fresh.viewport.equals(liveView)&&
                fresh.leafBounds.equals(bounds(fresh.leaf))&&web(fresh.web)&&fresh.web.isVisibleToUser()&&!offscreen(fresh.web)&&
                ours(fresh.leaf)&&fresh.leaf.getWindowId()==root.getWindowId()&&fresh.web.getWindowId()==root.getWindowId();
            QaTargetRevealPolicy.Probe checked=new QaTargetRevealPolicy.Probe(w.webviews,w.revealMatches,!w.limited,fresh.probe.duplicate,w.revealForeign,
                exactRevealLeaf(fresh.leaf),fresh.leaf.isVisibleToUser(),offscreenKind(fresh.leaf),showAction(fresh.leaf));
            boolean clear=windowClear(automation,root.getWindowId(),box(fresh.viewport),0f,true);
            AccessibilityNodeInfo active=automation.getRootInActiveWindow();boolean current=false;
            try{current=active!=null&&ours(active)&&active.isVisibleToUser()&&fresh.root.equals(active)&&fresh.rootBounds.equals(bounds(active));}
            finally{if(active!=null)active.recycle();}
            return QaTargetRevealPolicy.request(before.probe,checked,same,current,profile,clear,
                SystemClock.elapsedRealtime()<deadline&&!Thread.currentThread().isInterrupted(),
                ()->!Thread.currentThread().isInterrupted()&&SystemClock.elapsedRealtime()<deadline&&
                    fresh.leaf.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.getId()));
        }finally{root.recycle();}
    }
    static QaTargetRevealPolicy.Result revealOriginal(UiAutomation automation,Result failure){
        if(failure.code!=ResultCode.NO_TEXT||failure.path!=QaVirtualAncestorPolicy.Path.TARGET_OFFSCREEN||!failure.contradictoryTarget()||failure.reveal==null)
            return QaTargetRevealPolicy.Result.none();
        RevealWitness witness=failure.reveal;
        if(!witness.probe.eligible())return new QaTargetRevealPolicy.Result(QaTargetRevealPolicy.Code.TARGET_REFUSED,witness.probe.target());
        if(!witness.probe.action)return new QaTargetRevealPolicy.Result(QaTargetRevealPolicy.Code.NO_ACTION,witness.probe.target());
        AccessibilityServiceInfo info;
        try{info=automation.getServiceInfo();}catch(RuntimeException e){return QaTargetRevealPolicy.Result.fail(QaTargetRevealPolicy.Code.MODE_UNAVAILABLE);}
        if(info==null)return QaTargetRevealPolicy.Result.fail(QaTargetRevealPolicy.Code.MODE_UNAVAILABLE);
        int original=info.flags,flag=AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS|AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        QaTargetRevealPolicy.Result result=QaTargetRevealPolicy.Result.fail(QaTargetRevealPolicy.Code.ERROR);boolean restored=false;
        try{
            info.flags=original|flag;automation.setServiceInfo(info);
            AccessibilityServiceInfo check=automation.getServiceInfo();
            if(check==null||(check.flags&flag)!=flag)result=QaTargetRevealPolicy.Result.fail(QaTargetRevealPolicy.Code.MODE_UNAVAILABLE);
            else{
                ExecutorService worker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"qa-target-reveal");t.setDaemon(true);return t;});
                Future<QaTargetRevealPolicy.Result> future=worker.submit(()->revealScan(automation,witness));
                try{result=future.get(REVEAL_MS,TimeUnit.MILLISECONDS);}
                catch(TimeoutException e){result=QaTargetRevealPolicy.Result.fail(QaTargetRevealPolicy.Code.TIMEOUT);}
                catch(InterruptedException e){Thread.currentThread().interrupt();result=QaTargetRevealPolicy.Result.fail(QaTargetRevealPolicy.Code.ERROR);}
                catch(ExecutionException|RuntimeException e){result=QaTargetRevealPolicy.Result.fail(QaTargetRevealPolicy.Code.ERROR);}
                finally{future.cancel(true);worker.shutdownNow();}
            }
        }catch(RuntimeException e){result=QaTargetRevealPolicy.Result.fail(QaTargetRevealPolicy.Code.ERROR);}
        finally{
            try{AccessibilityServiceInfo restore=automation.getServiceInfo();if(restore!=null){restore.flags=original;automation.setServiceInfo(restore);
                AccessibilityServiceInfo check=automation.getServiceInfo();restored=check!=null&&check.flags==original;}}
            catch(RuntimeException e){restored=false;}
        }
        return QaTargetRevealPolicy.restored(result,restored);
    }
    private static final String[] UNCLIPPED_KEYS={"AccessibilityNodeInfo.unclippedTop","AccessibilityNodeInfo.unclippedBottom",
        "AccessibilityNodeInfo.unclippedLeft","AccessibilityNodeInfo.unclippedRight","AccessibilityNodeInfo.unclippedWidth","AccessibilityNodeInfo.unclippedHeight"};
    private static QaViewportEvidence.Box observedBox(Rect rect){return rect==null?null:new QaViewportEvidence.Box(rect.left,rect.top,rect.right,rect.bottom);}
    private static QaViewportEvidence.Box observedBox(QaExactMarkerGeometry.Box b){
        if(b==null||!b.valid()||b.l!=(int)b.l||b.t!=(int)b.t||b.r!=(int)b.r||b.b!=(int)b.b)return null;
        return new QaViewportEvidence.Box((int)b.l,(int)b.t,(int)b.r,(int)b.b);
    }
    private static QaViewportEvidence.Frame viewportFrame(RevealWitness w){
        if(w==null)return QaViewportEvidence.Frame.unavailable(QaTargetRevealPolicy.Target.NOT_CHECKED);
        QaTargetRevealPolicy.Target target=w.probe.target();
        if(!w.probe.complete||w.probe.webviews!=1||w.probe.duplicate||w.probe.foreign||!w.probe.exactLeaf||w.leaf==null||w.viewport==null)
            return QaViewportEvidence.Frame.unavailable(target);
        QaViewportEvidence.Unclipped unclip;
        try{Bundle extras=w.leaf.getExtras();boolean[] present=new boolean[UNCLIPPED_KEYS.length];Object[] values=new Object[present.length];
            for(int i=0;i<present.length;i++)if(extras!=null&&extras.containsKey(UNCLIPPED_KEYS[i])){present[i]=true;values[i]=extras.get(UNCLIPPED_KEYS[i]);}
            unclip=QaViewportEvidence.unclipped(present,values);}
        catch(RuntimeException malformed){unclip=QaViewportEvidence.Unclipped.empty(QaViewportEvidence.Unclip.MALFORMED);}
        QaViewportEvidence.Box view=observedBox(w.viewport),scroll=observedBox(w.observedScrollClip);
        QaViewportEvidence.ScrollClip scrollKind=QaViewportEvidence.scrollClip(view,scroll,w.observedScrollBlocked);
        if(scrollKind!=QaViewportEvidence.ScrollClip.WEBVIEW_ONLY&&scrollKind!=QaViewportEvidence.ScrollClip.NARROWER)scroll=null;
        QaViewportEvidence.Frame f=new QaViewportEvidence.Frame(target,observedBox(w.rootBounds),view,observedBox(w.leafBounds),unclip,scroll,scrollKind,w.probe.offscreen);
        return f.available()?f:QaViewportEvidence.Frame.unavailable(target);
    }
    private static QaViewportEvidence.Identity viewportIdentity(RevealWitness a,RevealWitness b){
        if(a==null||b==null||a.web==null||b.web==null||a.leaf==null||b.leaf==null||!viewportFrame(a).available()||!viewportFrame(b).available())return QaViewportEvidence.Identity.NOT_CHECKED;
        return a.root.equals(b.root)&&a.web.equals(b.web)&&a.leaf.equals(b.leaf)?QaViewportEvidence.Identity.SAME:QaViewportEvidence.Identity.CHANGED;
    }
    private static final class LateViewport {
        final QaViewportEvidence.Status status;final RevealWitness witness;final QaViewportEvidence.Raster raster;final QaViewportEvidence.Frame frame;
        LateViewport(QaViewportEvidence.Status status,RevealWitness witness,QaViewportEvidence.Raster raster){this(status,witness,viewportFrame(witness),raster);}
        LateViewport(QaViewportEvidence.Status status,RevealWitness witness,QaViewportEvidence.Frame frame,QaViewportEvidence.Raster raster){this.status=status;this.witness=witness;this.frame=frame;this.raster=raster;}
        static LateViewport unavailable(QaViewportEvidence.Status status){return new LateViewport(status,null,QaViewportEvidence.Raster.NOT_CHECKED);}
        boolean safe(){return status!=QaViewportEvidence.Status.TIMEOUT&&status!=QaViewportEvidence.Status.MODE_UNAVAILABLE&&status!=QaViewportEvidence.Status.RESTORE_FAILED&&status!=QaViewportEvidence.Status.ERROR;}
    }
    /** Pixel classification after a terminal visibility failure, never a locator or pointer.
     * Only the exact source-owned ORIGINAL can reach here. No Region/coordinates escape. */
    private static QaViewportEvidence.Raster diagnosticRaster(UiAutomation automation,RevealWitness expected,QaViewportEvidence.Frame observed){
        if(expected==null||!viewportFrame(expected).available())return QaViewportEvidence.Raster.NOT_CHECKED;
        if(observed.unclip.kind==QaViewportEvidence.Unclip.MALFORMED||expected.probe.offscreen==QaTargetRevealPolicy.Target.LEAF_OFFSCREEN_INVALID)return QaViewportEvidence.Raster.STALE;
        if(!windowClear(automation,expected.root.getWindowId(),box(expected.viewport),0f,true))return QaViewportEvidence.Raster.WINDOW_OCCLUDED;
        Bitmap shot=null,copy=null;
        try{
            shot=automation.takeScreenshot();if(shot==null)return QaViewportEvidence.Raster.SCREENSHOT_UNAVAILABLE;
            if(!QaMarkerProfile.screenshot(shot.getWidth(),shot.getHeight()))return QaViewportEvidence.Raster.PROFILE_MISMATCH;
            // Corroborate that this raster was obtained against the same app window,
            // source identities and immutable geometry. No action, no extra-data request.
            if(!expected.root.refresh()||!expected.web.refresh()||!expected.leaf.refresh())return QaViewportEvidence.Raster.STALE;
            Rect view=bounds(expected.web);boolean clipped=view.intersect(bounds(expected.root));
            if(!expected.rootBounds.equals(bounds(expected.root))||!clipped||!expected.viewport.equals(view)||!expected.leafBounds.equals(bounds(expected.leaf))||
                !web(expected.web)||!expected.web.isVisibleToUser()||offscreen(expected.web)||!ours(expected.leaf)||expected.leaf.getWindowId()!=expected.root.getWindowId()||!exactRevealLeaf(expected.leaf)||
                expected.leaf.isVisibleToUser()!=expected.probe.visible||offscreenKind(expected.leaf)!=expected.probe.offscreen||
                !observed.unclip.same(viewportFrame(expected).unclip))return QaViewportEvidence.Raster.STALE;
            if(!windowClear(automation,expected.root.getWindowId(),box(expected.viewport),0f,true))return QaViewportEvidence.Raster.WINDOW_OCCLUDED;
            AccessibilityNodeInfo active=automation.getRootInActiveWindow();boolean current=false;
            try{current=active!=null&&ours(active)&&active.isVisibleToUser()&&expected.root.equals(active)&&expected.rootBounds.equals(bounds(active));}
            finally{if(active!=null)active.recycle();}
            if(!current)return QaViewportEvidence.Raster.STALE;
            if(shot.getConfig()==Bitmap.Config.HARDWARE){copy=shot.copy(Bitmap.Config.ARGB_8888,false);if(copy==null)return QaViewportEvidence.Raster.SCREENSHOT_UNAVAILABLE;}
            final Bitmap image=copy==null?shot:copy;
            QaColorMarkerGeometry.Pixels source=new QaColorMarkerGeometry.Pixels(){
                public int width(){return image.getWidth();}public int height(){return image.getHeight();}
                public void row(int y,int x,int count,int[] row){image.getPixels(row,0,count,x,y,count,1);}
            };
            return QaViewportEvidence.raster(QaColorMarkerGeometry.scan(source,box(expected.viewport),QaMarkerProfile.DENSITY).code);
        }catch(RuntimeException e){return QaViewportEvidence.Raster.ERROR;}
        finally{if(copy!=null)copy.recycle();if(shot!=null)shot.recycle();}
    }
    private static LateViewport lateViewport(UiAutomation automation,RevealWitness post){
        // Bounded delayed read ONLY after failed post-request strict locator. No
        // retries can resume editing or upgrade the already failed test.
        SystemClock.sleep(500);
        AccessibilityNodeInfo root=automation.getRootInActiveWindow();if(root==null)return LateViewport.unavailable(QaViewportEvidence.Status.NO_ROOT);
        try{
            if(!ours(root)||!root.isVisibleToUser()||bounds(root).isEmpty())return LateViewport.unavailable(QaViewportEvidence.Status.WRONG_WINDOW);
            Walker w=new Walker(Marker.ORIGINAL,root.getWindowId(),bounds(root),true);w.discover(root,0);
            RevealWitness late=w.witness(root);
            if(w.limited)return new LateViewport(QaViewportEvidence.Status.LIMIT,late,QaViewportEvidence.Raster.NOT_CHECKED);
            if(w.webviews==0)return new LateViewport(QaViewportEvidence.Status.NO_WEBVIEW,late,QaViewportEvidence.Raster.NOT_CHECKED);
            if(w.webviews!=1)return new LateViewport(QaViewportEvidence.Status.MULTIPLE_WEBVIEWS,late,QaViewportEvidence.Raster.NOT_CHECKED);
            // Snapshot the late AX fields before screenshot/refresh; never mix the
            // initial clipped bounds with later refreshed unclipped extras.
            QaViewportEvidence.Frame frame=viewportFrame(late);
            if(!frame.available())return new LateViewport(QaViewportEvidence.Status.TARGET_UNAVAILABLE,late,frame,QaViewportEvidence.Raster.NOT_CHECKED);
            // Geometry observation is independent; do not scan pixels on a new node/window.
            QaViewportEvidence.Raster raster=viewportIdentity(post,late)==QaViewportEvidence.Identity.SAME?
                diagnosticRaster(automation,late,frame):QaViewportEvidence.Raster.STALE;
            return new LateViewport(QaViewportEvidence.Status.COMPLETE,late,frame,raster);
        }finally{root.recycle();}
    }
    static boolean reportViewportFailure(UiAutomation automation,Result before,Result post){
        if(before==null||post==null||before.code!=ResultCode.NO_TEXT||post.code!=ResultCode.NO_TEXT||
            before.path!=QaVirtualAncestorPolicy.Path.TARGET_OFFSCREEN||post.path!=QaVirtualAncestorPolicy.Path.TARGET_OFFSCREEN)return true;
        LateViewport late=LateViewport.unavailable(QaViewportEvidence.Status.ERROR);boolean restored=false;
        AccessibilityServiceInfo info=null;try{info=automation.getServiceInfo();}catch(RuntimeException ignored){}
        if(info==null)late=LateViewport.unavailable(QaViewportEvidence.Status.MODE_UNAVAILABLE);
        else{
            int original=info.flags,flag=AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS|AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
            try{
                info.flags=original|flag;automation.setServiceInfo(info);AccessibilityServiceInfo check=automation.getServiceInfo();
                if(check==null||(check.flags&flag)!=flag)late=LateViewport.unavailable(QaViewportEvidence.Status.MODE_UNAVAILABLE);
                else{
                    ExecutorService worker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"qa-failed-viewport");t.setDaemon(true);return t;});
                    Future<LateViewport> future=worker.submit(()->lateViewport(automation,post.reveal));
                    try{late=future.get(8000,TimeUnit.MILLISECONDS);}
                    catch(TimeoutException e){late=LateViewport.unavailable(QaViewportEvidence.Status.TIMEOUT);}
                    catch(InterruptedException e){Thread.currentThread().interrupt();late=LateViewport.unavailable(QaViewportEvidence.Status.ERROR);}
                    catch(ExecutionException|RuntimeException e){late=LateViewport.unavailable(QaViewportEvidence.Status.ERROR);}
                    finally{future.cancel(true);worker.shutdownNow();}
                }
            }catch(RuntimeException e){late=LateViewport.unavailable(QaViewportEvidence.Status.ERROR);}
            finally{try{AccessibilityServiceInfo current=automation.getServiceInfo();if(current!=null){current.flags=original;automation.setServiceInfo(current);
                AccessibilityServiceInfo check=automation.getServiceInfo();restored=check!=null&&check.flags==original;}}catch(RuntimeException ignored){restored=false;}}
            if(!restored)late=LateViewport.unavailable(QaViewportEvidence.Status.RESTORE_FAILED);
        }
        QaViewportEvidence.Frame a=viewportFrame(before.reveal),b=viewportFrame(post.reveal),c=late.frame;
        Log.i("OfflineOfficeMarker","QA_VIEWPORT1 status="+late.status.name()+a.fields("initial")+b.fields("post")+c.fields("late")+
            QaViewportEvidence.changes("immediate",a,b,viewportIdentity(before.reveal,post.reveal))+
            QaViewportEvidence.changes("delayed",b,c,viewportIdentity(post.reveal,late.witness))+
            " raster="+late.raster.name()+" presence="+QaViewportEvidence.presence(late.raster).name());
        return late.safe();
    }
    /** Return screen coordinates only after two stable bounded AX scans and two in-memory glyph-contrast corroborations. Caller must independently
     * establish visible editor/Save readiness and verify intended paragraph edit/export/reopen.
     * Missing or ambiguous range is failure; a caller must never use aggregate rectangle center. */
    static Result locateStable(UiAutomation automation,Marker marker){
        AccessibilityServiceInfo info;
        try{info=automation.getServiceInfo();}catch(RuntimeException e){return Result.fail(ResultCode.MODE_UNAVAILABLE);}
        if(info==null)return Result.fail(ResultCode.MODE_UNAVAILABLE);
        int original=info.flags,flag=AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS|AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        Result result=Result.fail(ResultCode.ERROR);boolean restored=false;
        try{
            info.flags=original|flag;automation.setServiceInfo(info);
            AccessibilityServiceInfo check=automation.getServiceInfo();
            if(check==null||(check.flags&flag)!=flag)result=Result.fail(ResultCode.MODE_UNAVAILABLE);
            else {
                Result first=boundedScan(automation,marker);
                // Chromium can load inline text boxes asynchronously on the first extra-data
                // request. One bounded same-viewport refresh for only missing/invalid data.
                if(!first.contradictoryTarget()&&(first.code==ResultCode.NO_CHARACTER_DATA||first.code==ResultCode.INVALID_GEOMETRY)){
                    SystemClock.sleep(150);first=boundedScan(automation,marker);
                }
                if(first.code!=ResultCode.FOUND)result=first;
                else {PixelResult p1=pixels(automation,marker,first);
                    if(p1.code!=ResultCode.FOUND)result=first.withPixels(p1.detail).failure(p1.code);
                    else {SystemClock.sleep(120);Result second=boundedScan(automation,marker).withContradiction(first.contradictoryTarget());
                        if(second.code!=ResultCode.FOUND)result=second;
                        else if(first.window!=second.window)result=second.failure(ResultCode.STALE);
                        else {QaExactMarkerGeometry.Hit both=QaExactMarkerGeometry.stable(first.hit,second.hit);
                            if(both.code!=QaExactMarkerGeometry.Code.FOUND)result=second.failure(ResultCode.STALE);
                            else {PixelResult p2=pixels(automation,marker,second);result=p2.code==ResultCode.FOUND
                                ?new Result(ResultCode.FOUND,both,second.window,second.path,p2.detail,second.rejectedLeaf,second.rejectedRepresentation)
                                :second.withPixels(p2.detail).failure(p2.code);}
                        }
                    }
                }
            }
        }catch(RuntimeException e){result=Result.fail(ResultCode.ERROR);}
        finally{
            try{
                AccessibilityServiceInfo restore=automation.getServiceInfo();
                if(restore!=null){restore.flags=original;automation.setServiceInfo(restore);AccessibilityServiceInfo check=automation.getServiceInfo();restored=check!=null&&check.flags==original;}
            }catch(RuntimeException e){restored=false;}
        }
        return restored?result:result.failure(ResultCode.RESTORE_FAILED);
    }
}
