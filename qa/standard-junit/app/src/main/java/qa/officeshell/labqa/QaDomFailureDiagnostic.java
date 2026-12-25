package qa.officeshell.labqa;

import android.app.Activity;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;
import org.json.JSONTokener;
import java.util.ArrayList;
import java.util.Collection;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** QA-only read-only snapshot after the exact synthetic original visibility failure.
 * No production hook/debug flag, no arbitrary input, no raw geometry or DOM returned. */
final class QaDomFailureDiagnostic {
    enum Trigger { POST_REVEAL, NO_REVEAL_TERMINAL }
    enum RequestDelay { LE_250, LE_1000, LE_3000, GT_3000 }
    enum Status { COMPLETE, NO_ACTIVITY, WRONG_ACTIVITY, NO_WEBVIEW, MULTIPLE_WEBVIEWS, WRONG_URL,
        PROFILE_MISMATCH, NOT_VISIBLE, LIMIT, TARGET_UNAVAILABLE, DOM_UNAVAILABLE, STALE, TIMEOUT, ERROR }
    enum Size { NOT_CHECKED, INVALID, ZERO, LE_90, LE_220, LE_360, LE_540, GT_540 }
    enum ZoomBand { NOT_CHECKED, INVALID, LT_ONE, ONE, LE_150_PERCENT, LE_200_PERCENT, GT_200_PERCENT }
    enum ChromeStatus { NOT_CHECKED, COMPLETE, UNAVAILABLE }
    enum CssHeight { NOT_CHECKED, INVALID, AUTO, OTHER, ZERO, LE_90, LE_220, LE_360, LE_540, GT_540 }
    enum LayoutMode { NOT_CHECKED, FLEX, INLINE_FLEX, GRID, INLINE_GRID, BLOCK, NONE, OTHER }
    enum FlexBasis { NOT_CHECKED, AUTO, CONTENT, ZERO_PX, POSITIVE_PX, ZERO_PERCENT, POSITIVE_PERCENT, INVALID, OTHER }
    enum FlexGrow { NOT_CHECKED, INVALID, ZERO, POSITIVE }
    enum LockClasses { NOT_CHECKED, BOTH, HTML_ONLY, BODY_ONLY, NEITHER }
    enum LockValue { NOT_CHECKED, ABSENT, INVALID, LE_90, LE_220, LE_360, LE_540, GT_540 }
    enum LockMatch { NOT_CHECKED, NOT_APPLICABLE, BOTH, CLIENT_ONLY, INNER_ONLY, DIFFERENT }
    enum Relation { NOT_CHECKED, INVALID, INSIDE, ABOVE, BELOW, LEFT, RIGHT, OUTSIDE_DIAGONAL, PARTIAL_X, PARTIAL_Y, PARTIAL_BOTH }
    enum Scale { NOT_CHECKED, INVALID, LT_ONE, ONE, GT_ONE, OTHER }
    enum Overflow { NOT_CHECKED, HIDDEN, CLIP, AUTO, SCROLL, VISIBLE, OTHER }
    enum Offset { NOT_CHECKED, INVALID, ZERO, NEGATIVE, POSITIVE }
    enum Hit { NOT_CHECKED, TARGET, OTHER, OUTSIDE, UNAVAILABLE }
    enum Footprint { NOT_CHECKED, ALIGNED, SHORT, TALL, UNAVAILABLE }
    enum Ancestor { NOT_CHECKED, NONE, KNOWN_ONLY, OTHER_PRESENT, LIMIT }
    private static final String APP="org.example.officeshell.office.qa", ACTIVITY="org.example.officeshell.MainActivity";
    private static final String URL="https://appassets.androidplatform.net/assets/docx/index.html";
    private static final int MAX_VIEWS=768,MAX_DEPTH=24; private static final long WAIT_MS=6000;
    private static final String[] KEYS={"layout_w","layout_h","visual_w","visual_h","visual_scale","desk_w","desk_h","desk_scroll_w","desk_scroll_h","desk_ox","desk_oy","desk_x","desk_y","pagebox_w","pagebox_h","pagebox_scroll_w","pagebox_scroll_h","pagebox_ox","pagebox_oy","pagebox_x","pagebox_y","main_ox","main_oy","main_x","main_y","page_scale","page_footprint","target_desk","target_pagebox","target_viewport","hit","clip_ancestors","chrome_status","header_box_h","header_client_h","header_scroll_h","header_oy","header_y","status_box_h","host_main_box_h","wrap_box_h","toolbar_box_h","rich_main_box_h","footer_box_h","host_main_basis","host_main_grow","wrap_basis","wrap_grow","rich_main_basis","rich_main_grow","root_status","html_box_h","html_client_h","html_computed_h","body_box_h","body_client_h","body_computed_h","body_display","lock_classes","lock_inline","lock_html_computed","lock_body_computed","lock_match"};
    // Fixed source, fixed literal synthetic paragraph, no document/string interpolation,
    // no selection change, scroll, DOM write, bridge call, request or storage access.
    static final String SCRIPT="""
      (()=>{try{
        const S=n=>!Number.isFinite(n)||n<0?'INVALID':n===0?'ZERO':n<=90?'LE_90':n<=220?'LE_220':n<=360?'LE_360':n<=540?'LE_540':'GT_540';
        const O=n=>!Number.isFinite(n)?'INVALID':n===0?'ZERO':n<0?'NEGATIVE':'POSITIVE';
        const V=n=>!Number.isFinite(n)||n<=0?'INVALID':Math.abs(n-1)<0.001?'ONE':n<1?'LT_ONE':'GT_ONE';
        const F=s=>({hidden:'HIDDEN',clip:'CLIP',auto:'AUTO',scroll:'SCROLL',visible:'VISIBLE'})[s]||'OTHER';
        const valid=r=>r&&[r.left,r.top,r.right,r.bottom].every(Number.isFinite)&&r.right>r.left&&r.bottom>r.top;
        const R=(a,b)=>{if(!valid(a)||!valid(b))return 'INVALID';let u=a.bottom<=b.top,d=a.top>=b.bottom,l=a.right<=b.left,r=a.left>=b.right;if((u||d)&&(l||r))return 'OUTSIDE_DIAGONAL';if(u)return 'ABOVE';if(d)return 'BELOW';if(l)return 'LEFT';if(r)return 'RIGHT';let x=a.left<b.left||a.right>b.right,y=a.top<b.top||a.bottom>b.bottom;return x&&y?'PARTIAL_BOTH':x?'PARTIAL_X':y?'PARTIAL_Y':'INSIDE';};
        const cssNumber=s=>s.length>0&&Number.isFinite(Number(s))?Number(s):NaN;
        const cssHeight=s=>s==='auto'?'AUTO':s.endsWith('px')?S(cssNumber(s.slice(0,-2))):'OTHER';
        const flexBasis=s=>{if(s==='auto')return 'AUTO';if(s==='content')return 'CONTENT';let unit=s.endsWith('px')?'PX':s.endsWith('%')?'PERCENT':null;if(!unit)return 'OTHER';let n=cssNumber(s.slice(0,unit==='PX'?-2:-1));return !Number.isFinite(n)||n<0?'INVALID':(n===0?'ZERO_':'POSITIVE_')+unit;};
        const flexGrow=s=>{let n=cssNumber(s);return !Number.isFinite(n)||n<0?'INVALID':n===0?'ZERO':'POSITIVE';};
        const display=s=>({flex:'FLEX','inline-flex':'INLINE_FLEX',grid:'GRID','inline-grid':'INLINE_GRID',block:'BLOCK',none:'NONE'})[s]||'OTHER';
        const lockNumber=s=>{let v=s.trim();if(v==='')return null;if(!/^[0-9]+px$/.test(v))return NaN;let n=Number(v.slice(0,-2));return Number.isSafeInteger(n)&&n>0?n:NaN;};
        const lockValue=n=>n===null?'ABSENT':S(n);
        const lockMatch=(n,c,i)=>{if(!Number.isFinite(n))return 'NOT_APPLICABLE';let a=n===c,b=n===i;return a&&b?'BOTH':a?'CLIENT_ONLY':b?'INNER_ONLY':'DIFFERENT';};
        const one=s=>{let a=document.querySelectorAll(s);return a.length===1?a[0]:null;};
        const doc=one('.docxedit-doc'),desk=one('.docxedit-scroll'),box=one('.docxedit-pagebox'),page=one('.docxedit-page'),main=one('main');
        if(!doc||!desk||!box||!page||!main||!desk.contains(box)||!box.contains(page)||!page.contains(doc)||!main.contains(desk))return 'DOM_UNAVAILABLE';
        let p=null,n=0,ps=doc.querySelectorAll('p');if(ps.length>4096)return 'LIMIT';for(let x of ps){if(x.textContent.length>65536)return 'LIMIT';if(x.textContent==='EDIT-ME-001: replace this sentence.'){n++;p=x;}}
        if(n!==1)return 'TARGET_UNAVAILABLE';
        let range=document.createRange();range.selectNodeContents(p);let rect=range.getBoundingClientRect(),dr=desk.getBoundingClientRect(),br=box.getBoundingClientRect();
        let vv=window.visualViewport;if(!vv)return 'DOM_UNAVAILABLE';let vp={left:vv.offsetLeft,top:vv.offsetTop,right:vv.offsetLeft+vv.width,bottom:vv.offsetTop+vv.height};
        let ds=getComputedStyle(desk),bs=getComputedStyle(box),ms=getComputedStyle(main),pss=getComputedStyle(page),scale='OTHER',effective=null;
        if(pss.transform==='none'){scale='ONE';effective=1;}else try{let m=new DOMMatrixReadOnly(pss.transform);if(m.is2D&&m.b===0&&m.c===0&&Math.abs(m.a-m.d)<0.001&&m.a>0){scale=V(m.a);effective=m.a;}}catch(e){}
        let footprint='UNAVAILABLE';if(effective!==null&&page.offsetHeight>0&&box.clientHeight>0){let expected=Math.round(page.offsetHeight*effective),actual=box.clientHeight;if(Number.isFinite(expected)&&expected>0)footprint=Math.abs(expected-actual)<=2?'ALIGNED':actual<expected?'SHORT':'TALL';}
        let hit='UNAVAILABLE';if(V(vv.scale)==='ONE'&&vv.offsetLeft===0&&vv.offsetTop===0&&valid(rect)&&valid(vp)){hit='OUTSIDE';}if(hit==='OUTSIDE'){let x=(rect.left+rect.right)/2,y=(rect.top+rect.bottom)/2;if(x>=vp.left&&x<vp.right&&y>=vp.top&&y<vp.bottom){let h=document.elementFromPoint(x,y);hit=h&&p.contains(h)?'TARGET':'OTHER';}}
        let other=false,known=false,depth=0;for(let e=p.parentElement;e;e=e.parentElement){if(++depth>24)return 'LIMIT';let c=getComputedStyle(e);if(['hidden','clip','auto','scroll'].includes(c.overflowX)||['hidden','clip','auto','scroll'].includes(c.overflowY)){if(e===desk||e===box||e===main)known=true;else other=true;}}
        const hdr=one('body > header'),status=one('#status'),host=one('body > main#editor'),wrap=one('.docxedit-wrap'),toolbar=one('.docxedit-wrap > .docxedit-toolbar:not(.docxedit-tb-overflow)'),richMain=one('.docxedit-wrap > .docxedit-main'),footer=one('.docxedit-wrap > .docxedit-bottombar');
        let chrome=['UNAVAILABLE',...Array(17).fill('NOT_CHECKED')];
        if(hdr&&status&&host===main&&wrap&&toolbar&&richMain&&footer&&hdr.contains(status)&&wrap.parentElement===host&&toolbar.parentElement===wrap&&richMain.parentElement===wrap&&footer.parentElement===wrap&&desk.parentElement===richMain){
          const h=e=>S(e.getBoundingClientRect().height);
          const flex=e=>{let cs=getComputedStyle(e);return [flexBasis(cs.flexBasis),flexGrow(cs.flexGrow)];};
          chrome=['COMPLETE',h(hdr),S(hdr.clientHeight),S(hdr.scrollHeight),F(getComputedStyle(hdr).overflowY),O(hdr.scrollTop),h(status),h(host),h(wrap),h(toolbar),h(richMain),h(footer),...flex(host),...flex(wrap),...flex(richMain)];
        }
        const html=one('html'),body=one('html > body');
        let root=['UNAVAILABLE',...Array(12).fill('NOT_CHECKED')];
        if(html&&body&&html===document.documentElement&&body===document.body&&body.parentElement===html){
          const hc=getComputedStyle(html),bc=getComputedStyle(body);
          const lock='--docx-native-layout-height',nativeClass='docx-native-channel';
          let a=html.classList.contains(nativeClass),b=body.classList.contains(nativeClass),n=lockNumber(html.style.getPropertyValue(lock));
          let classes=a&&b?'BOTH':a?'HTML_ONLY':b?'BODY_ONLY':'NEITHER';
          root=['COMPLETE',S(html.getBoundingClientRect().height),S(html.clientHeight),cssHeight(hc.height),S(body.getBoundingClientRect().height),S(body.clientHeight),cssHeight(bc.height),display(bc.display),classes,lockValue(n),lockValue(lockNumber(hc.getPropertyValue(lock))),lockValue(lockNumber(bc.getPropertyValue(lock))),lockMatch(n,html.clientHeight,innerHeight)];
        }
        return ['COMPLETE',S(innerWidth),S(innerHeight),S(vv.width),S(vv.height),V(vv.scale),S(desk.clientWidth),S(desk.clientHeight),S(desk.scrollWidth),S(desk.scrollHeight),F(ds.overflowX),F(ds.overflowY),O(desk.scrollLeft),O(desk.scrollTop),S(box.clientWidth),S(box.clientHeight),S(box.scrollWidth),S(box.scrollHeight),F(bs.overflowX),F(bs.overflowY),O(box.scrollLeft),O(box.scrollTop),F(ms.overflowX),F(ms.overflowY),O(main.scrollLeft),O(main.scrollTop),scale,footprint,R(rect,dr),R(rect,br),R(rect,vp),hit,other?'OTHER_PRESENT':known?'KNOWN_ONLY':'NONE',...chrome,...root].join(' ');
      }catch(e){return 'ERROR';}})()
      """;
    private static Size size(float n){return !Float.isFinite(n)||n<0?Size.INVALID:n==0?Size.ZERO:n<=90?Size.LE_90:n<=220?Size.LE_220:n<=360?Size.LE_360:n<=540?Size.LE_540:Size.GT_540;}
    static ZoomBand zoomBand(float ratio){return !Float.isFinite(ratio)||ratio<=0?ZoomBand.INVALID:ratio<1?ZoomBand.LT_ONE:ratio==1?ZoomBand.ONE:ratio<=1.5f?ZoomBand.LE_150_PERCENT:ratio<=2?ZoomBand.LE_200_PERCENT:ZoomBand.GT_200_PERCENT;}
    private static final class Result {
        final Status status;final Size nativeW,nativeH,visibleW,visibleH;final String[] fields;
        final ZoomBand textZoom,fontScale;
        Result(Status s,Size w,Size h,Size vw,Size vh,String[] f,ZoomBand tz,ZoomBand fs){status=s;nativeW=w;nativeH=h;visibleW=vw;visibleH=vh;fields=f;textZoom=tz;fontScale=fs;}
        static Result fail(Status s){return new Result(s,Size.NOT_CHECKED,Size.NOT_CHECKED,Size.NOT_CHECKED,Size.NOT_CHECKED,null,ZoomBand.NOT_CHECKED,ZoomBand.NOT_CHECKED);}
        boolean safe(){return status!=Status.TIMEOUT&&status!=Status.ERROR&&status!=Status.STALE;}
    }
    private static boolean enumField(String key,String value){
        try{if(key.equals("chrome_status")||key.equals("root_status"))return ChromeStatus.valueOf(value)!=ChromeStatus.NOT_CHECKED;
            if(key.equals("lock_classes"))return LockClasses.valueOf(value)!=LockClasses.NOT_CHECKED;
            if(key.equals("lock_match"))return LockMatch.valueOf(value)!=LockMatch.NOT_CHECKED;
            if(key.startsWith("lock_"))return LockValue.valueOf(value)!=LockValue.NOT_CHECKED;
            if(key.endsWith("_computed_h"))return CssHeight.valueOf(value)!=CssHeight.NOT_CHECKED;
            if(key.equals("body_display"))return LayoutMode.valueOf(value)!=LayoutMode.NOT_CHECKED;
            if(key.endsWith("_basis"))return FlexBasis.valueOf(value)!=FlexBasis.NOT_CHECKED;
            if(key.endsWith("_grow"))return FlexGrow.valueOf(value)!=FlexGrow.NOT_CHECKED;
            if(key.endsWith("_scale"))return Scale.valueOf(value)!=Scale.NOT_CHECKED;
            if(key.endsWith("_ox")||key.endsWith("_oy"))return Overflow.valueOf(value)!=Overflow.NOT_CHECKED;
            if(key.endsWith("_x")||key.endsWith("_y"))return Offset.valueOf(value)!=Offset.NOT_CHECKED;
            if(key.startsWith("target_"))return Relation.valueOf(value)!=Relation.NOT_CHECKED;
            if(key.equals("hit"))return Hit.valueOf(value)!=Hit.NOT_CHECKED;
            if(key.equals("page_footprint"))return Footprint.valueOf(value)!=Footprint.NOT_CHECKED;
            if(key.equals("clip_ancestors"))return Ancestor.valueOf(value)!=Ancestor.NOT_CHECKED&&Ancestor.valueOf(value)!=Ancestor.LIMIT;
            return Size.valueOf(value)!=Size.NOT_CHECKED;}catch(IllegalArgumentException e){return false;}
    }
    private static Result decode(String raw,Size w,Size h,Size vw,Size vh,ZoomBand tz,ZoomBand fs){
        if(raw==null||raw.length()>2048)return Result.fail(Status.DOM_UNAVAILABLE);
        try{JSONTokener tok=new JSONTokener(raw);Object val=tok.nextValue();if(!(val instanceof String)||tok.nextClean()!=0)return Result.fail(Status.DOM_UNAVAILABLE);
            String[] fields=((String)val).split(" ",-1);Status st=Status.valueOf(fields[0]);
            if(st!=Status.COMPLETE)return fields.length==1&&(st==Status.DOM_UNAVAILABLE||st==Status.TARGET_UNAVAILABLE||st==Status.LIMIT||st==Status.ERROR)?Result.fail(st):Result.fail(Status.DOM_UNAVAILABLE);
            if(fields.length!=KEYS.length+1)return Result.fail(Status.DOM_UNAVAILABLE);
            boolean groupUnavailable=false;
            for(int i=0;i<KEYS.length;i++){
                if(KEYS[i].equals("chrome_status")||KEYS[i].equals("root_status"))groupUnavailable=fields[i+1].equals("UNAVAILABLE");
                else if(groupUnavailable){if(!fields[i+1].equals("NOT_CHECKED"))return Result.fail(Status.DOM_UNAVAILABLE);continue;}
                if(!enumField(KEYS[i],fields[i+1]))return Result.fail(Status.DOM_UNAVAILABLE);
            }
            return new Result(st,w,h,vw,vh,java.util.Arrays.copyOfRange(fields,1,fields.length),tz,fs);
        }catch(Exception e){return Result.fail(Status.DOM_UNAVAILABLE);}
    }
    private static final class NativeTarget {Activity activity;WebView web;Status status;int width,height,textZoom;float fontScale;Rect visible;}
    private static boolean walk(View v,int depth,int[] count,ArrayList<WebView> webs){
        if(v==null||depth>MAX_DEPTH||++count[0]>MAX_VIEWS)return false;
        if(v instanceof WebView)webs.add((WebView)v);
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)if(!walk(g.getChildAt(i),depth+1,count,webs))return false;}
        return true;
    }
    private static NativeTarget target(){
        NativeTarget out=new NativeTarget();Collection<Activity> resumed=ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED);
        if(resumed==null||resumed.size()!=1){out.status=Status.NO_ACTIVITY;return out;}
        Activity a=resumed.iterator().next();out.activity=a;
        if(a==null||!APP.equals(a.getPackageName())||!ACTIVITY.equals(a.getClass().getName())||a.isFinishing()||a.isDestroyed()){out.status=Status.WRONG_ACTIVITY;return out;}
        View decor=a.getWindow().getDecorView();if(decor==null||!decor.hasWindowFocus()||!decor.isShown()){out.status=Status.NOT_VISIBLE;return out;}
        ArrayList<WebView> webs=new ArrayList<>();if(!walk(decor,0,new int[]{0},webs)){out.status=Status.LIMIT;return out;}
        if(webs.size()!=1){out.status=webs.isEmpty()?Status.NO_WEBVIEW:Status.MULTIPLE_WEBVIEWS;return out;}
        WebView web=webs.get(0);out.web=web;Rect visible=new Rect();
        if(!web.isAttachedToWindow()||!web.isShown()||!web.hasWindowFocus()||!web.getGlobalVisibleRect(visible)||visible.width()<=0||visible.height()<=0){out.status=Status.NOT_VISIBLE;return out;}
        if(!URL.equals(web.getUrl())){out.status=Status.WRONG_URL;return out;}
        android.util.DisplayMetrics metrics=web.getResources().getDisplayMetrics();android.util.DisplayMetrics physical=new android.util.DisplayMetrics();
        if(web.getDisplay()==null||web.getDisplay().getDisplayId()!=android.view.Display.DEFAULT_DISPLAY){out.status=Status.PROFILE_MISMATCH;return out;}web.getDisplay().getRealMetrics(physical);
        if(!QaMarkerProfile.metrics(metrics.densityDpi,metrics.density)||!QaMarkerProfile.screenshot(physical.widthPixels,physical.heightPixels)){out.status=Status.PROFILE_MISMATCH;return out;}
        out.visible=new Rect(visible);out.width=web.getWidth();out.height=web.getHeight();if(out.width<=0||out.height<=0){out.status=Status.NOT_VISIBLE;return out;}
        out.textZoom=web.getSettings().getTextZoom();out.fontScale=web.getResources().getConfiguration().fontScale;
        out.status=Status.COMPLETE;return out;
    }
    // Shared with the wire parser: first missing target/no-color scan,
    // then a natural second identical rejection or explicit target-offscreen rejection.
    static boolean noRevealRow(QaCharacterMarkerLocator.Result ax,QaColorMarkerLocator.Result color,QaTargetRevealPolicy.Result navigation,boolean terminal){
        if(ax==null||navigation==null||ax.code!=QaCharacterMarkerLocator.ResultCode.NO_TEXT||
            ax.pixel!=QaCharacterMarkerLocator.Pixel.NOT_CHECKED||navigation.code!=QaTargetRevealPolicy.Code.NOT_CHECKED||
            navigation.target!=QaTargetRevealPolicy.Target.NOT_CHECKED)return false;
        if(terminal&&ax.path==QaVirtualAncestorPolicy.Path.TARGET_OFFSCREEN)return color==null;
        return ax.path==QaVirtualAncestorPolicy.Path.NONE&&!ax.contradictoryTarget()&&color!=null&&
            color.code==QaColorMarkerLocator.Code.SHAPE_REJECTED&&color.shape==QaColorMarkerLocator.Shape.NO_COLOR&&
            color.scale!=null&&color.scale!=QaColorMarkerLocator.Scale.NOT_CHECKED&&
            color.viewport!=null&&color.viewport!=QaColorMarkerLocator.Viewport.NOT_CHECKED;
    }
    static RequestDelay requestDelay(long delay){return delay<=250?RequestDelay.LE_250:delay<=1000?RequestDelay.LE_1000:delay<=3000?RequestDelay.LE_3000:RequestDelay.GT_3000;}
    static boolean observe(String syntheticSourceSha,Trigger trigger,long finalObservation){
        long now=SystemClock.elapsedRealtime();
        if(!QaColorMarkerLocator.ORIGINAL_SHA256.equals(syntheticSourceSha)||trigger==null||finalObservation<=0||
            finalObservation>now||Looper.myLooper()==Looper.getMainLooper())return false;
        // Request entry is sequential after final strict observation, not simultaneous DOM/AX evidence.
        RequestDelay delay=requestDelay(now-finalObservation);
        long deadline=SystemClock.elapsedRealtime()+WAIT_MS;AtomicBoolean live=new AtomicBoolean(true);AtomicReference<Result> result=new AtomicReference<>();CountDownLatch completed=new CountDownLatch(1);
        Handler main=new Handler(Looper.getMainLooper());
        Runnable task=()->{if(!live.get()||SystemClock.elapsedRealtime()>=deadline)return;
            try{NativeTarget before=target();if(!live.get()||SystemClock.elapsedRealtime()>=deadline)return;if(before.status!=Status.COMPLETE){if(live.compareAndSet(true,false)){result.set(Result.fail(before.status));completed.countDown();}return;}
                if(!live.get()||SystemClock.elapsedRealtime()>=deadline)return;
                before.web.evaluateJavascript(SCRIPT,raw->{if(!live.get()||SystemClock.elapsedRealtime()>=deadline)return;
                    Result checked;try{NativeTarget after=target();checked=after.status==Status.COMPLETE&&after.activity==before.activity&&after.web==before.web&&after.width==before.width&&after.height==before.height&&before.visible.equals(after.visible)&&before.textZoom==after.textZoom&&Float.compare(before.fontScale,after.fontScale)==0?
                        decode(raw,size(before.width/QaMarkerProfile.DENSITY),size(before.height/QaMarkerProfile.DENSITY),size(before.visible.width()/QaMarkerProfile.DENSITY),size(before.visible.height()/QaMarkerProfile.DENSITY),zoomBand(before.textZoom/100f),zoomBand(before.fontScale)):Result.fail(Status.STALE);}catch(RuntimeException e){checked=Result.fail(Status.ERROR);}
                    if(SystemClock.elapsedRealtime()<deadline&&live.compareAndSet(true,false)){result.set(SystemClock.elapsedRealtime()<deadline?checked:Result.fail(Status.TIMEOUT));completed.countDown();}});
            }catch(RuntimeException e){if(live.compareAndSet(true,false)){result.set(Result.fail(Status.ERROR));completed.countDown();}}};
        Result observed;
        try{if(!main.post(task)||!completed.await(WAIT_MS,TimeUnit.MILLISECONDS)){live.set(false);main.removeCallbacks(task);observed=Result.fail(Status.TIMEOUT);}else observed=result.get();}
        catch(InterruptedException e){Thread.currentThread().interrupt();live.set(false);main.removeCallbacks(task);observed=Result.fail(Status.ERROR);}
        if(observed==null)observed=Result.fail(Status.ERROR);
        StringBuilder line=new StringBuilder("QA_DOM5 trigger=").append(trigger.name()).append(" request_delay=").append(delay.name()).append(" status=").append(observed.status.name()).append(" native_w=").append(observed.nativeW.name()).append(" native_h=").append(observed.nativeH.name()).append(" visible_w=").append(observed.visibleW.name()).append(" visible_h=").append(observed.visibleH.name()).append(" native_text_zoom=").append(observed.textZoom.name()).append(" native_font_scale=").append(observed.fontScale.name());
        for(int i=0;i<KEYS.length;i++)line.append(' ').append(KEYS[i]).append('=').append(observed.fields==null?"NOT_CHECKED":observed.fields[i]);
        Log.i("OfflineOfficeMarker",line.toString());return observed.safe();
    }
}
