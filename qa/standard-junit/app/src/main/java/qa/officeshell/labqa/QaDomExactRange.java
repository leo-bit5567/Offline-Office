package qa.officeshell.labqa;

import android.app.Activity;
import qa.officeshell.labqa.QaCharacterMarkerLocator.DomDiagnostic;
import qa.officeshell.labqa.QaCharacterMarkerLocator.DomRefusal;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.webkit.WebView;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;
import org.json.JSONArray;
import org.json.JSONTokener;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Fixed synthetic paragraph; read-only DOM Range data stays in memory. */
final class QaDomExactRange {
    private static final String SCRIPT_PREFIX="""
      (()=>{try{
        const paragraph='EDIT-ME-001: replace this sentence.';
      """;
    private static final String SCRIPT_BODY="""
        const valid=r=>r&&[r.left,r.top,r.right,r.bottom].every(Number.isFinite)&&r.right>r.left&&r.bottom>r.top;
        const rect=r=>[r.left,r.top,r.right,r.bottom];
        const inside=(a,b)=>a.left>=b.left&&a.top>=b.top&&a.right<=b.right&&a.bottom<=b.bottom;
        const intersect=(a,b)=>({left:Math.max(a.left,b.left),top:Math.max(a.top,b.top),right:Math.min(a.right,b.right),bottom:Math.min(a.bottom,b.bottom)});
        const one=s=>{let a=document.querySelectorAll(s);return a.length===1?a[0]:null;};
        const doc=one('.docxedit-doc'),desk=one('.docxedit-scroll'),box=one('.docxedit-pagebox'),page=one('.docxedit-page'),main=one('main#editor');
        if(!doc||!desk||!box||!page||!main||!desk.contains(box)||!box.contains(page)||!page.contains(doc)||!main.contains(desk))return "DOM_TREE";
        const vv=window.visualViewport,dpr=devicePixelRatio;
        if(!vv||vv.scale!==1||vv.offsetLeft!==0||vv.offsetTop!==0||!Number.isFinite(dpr)||Math.abs(dpr-2.625)>.001||
           !Number.isFinite(innerWidth)||!Number.isFinite(innerHeight)||innerWidth<=0||innerHeight<=0||
           !Number.isFinite(vv.width)||!Number.isFinite(vv.height)||Math.abs(vv.width-innerWidth)>1||Math.abs(vv.height-innerHeight)>1)return "DOM_VISUAL_PROFILE";
        let vp={left:0,top:0,right:Math.min(innerWidth,vv.width),bottom:Math.min(innerHeight,vv.height)};
        let all=doc.textContent;if(all.length>65536)return "DOM_TOKEN_IDENTITY";let atAll=all.indexOf(token);
        if(atAll<0||all.indexOf(token,atAll+1)>=0)return "DOM_TOKEN_IDENTITY";
        let outer=document.body&&document.body.textContent;if(!outer||outer.length>131072)return "DOM_TOKEN_IDENTITY";
        let outerAt=outer.indexOf(token);if(outerAt<0||outer.indexOf(token,outerAt+1)>=0)return "DOM_TOKEN_IDENTITY";
        let p=null,at=-1,ps=doc.querySelectorAll('p');if(ps.length>4096)return "DOM_PARAGRAPH";
        for(let x of ps){let t=x.textContent;if(t.length>65536)return "DOM_PARAGRAPH";let i=t.indexOf(token);if(i<0)continue;
          if(p||t.indexOf(token,i+1)>=0||(!inserted?t!==paragraph:(t.slice(0,i)+t.slice(i+token.length))!==paragraph))return "DOM_PARAGRAPH";
          p=x;at=i;
        }
        if(!p)return "DOM_PARAGRAPH";
        let nodes=[],walk=document.createTreeWalker(p,NodeFilter.SHOW_TEXT),n=null,total=0;
        while((n=walk.nextNode())!==null){if(nodes.length>=128||total+n.length>256)return "DOM_TEXT_NODES";nodes.push([n,total]);total+=n.length;}
        if(total!==p.textContent.length)return "DOM_TEXT_NODES";
        let clip=vp,depth=0;
        for(let e=p;e;e=e.parentElement){
          if(++depth>24)return "DOM_ANCESTOR_STYLE";let c=getComputedStyle(e);
          if(c.visibility!=='visible'||c.display==='none'||c.opacity!=='1'||c.pointerEvents==='none'||c.clipPath!=='none'||c.clip!=='auto'||
             c.filter!=='none'||(c.maskImage&&c.maskImage!=='none')||(c.webkitMaskImage&&c.webkitMaskImage!=='none'))return "DOM_ANCESTOR_STYLE";
          let clipped=['hidden','clip','auto','scroll'].includes(c.overflowX)||['hidden','clip','auto','scroll'].includes(c.overflowY);
          if(clipped){
            // Clipping ancestors use client content rectangles. Refuse transformed clip surfaces.
            if(c.transform!=='none'||c.zoom&&c.zoom!=='1'&&c.zoom!=='normal')return "DOM_CLIP_TRANSFORM";
            let r=e.getBoundingClientRect();if(Math.abs(r.width-e.offsetWidth)>1.1||Math.abs(r.height-e.offsetHeight)>1.1)return "DOM_CLIP_RECT";
            let l=r.left+e.clientLeft,t=r.top+e.clientTop;
            let client={left:l,top:t,right:l+e.clientWidth,bottom:t+e.clientHeight};
            if(!valid(client))return "DOM_CLIP_RECT";clip=intersect(clip,client);
          }else if(c.overflowX!=='visible'||c.overflowY!=='visible')return "DOM_CLIP_RECT";
          if(c.transform!=='none'){
            let m=new DOMMatrixReadOnly(c.transform);if(!m.is2D||m.b!==0||m.c!==0||m.a<=0||m.d<=0||Math.abs(m.a-m.d)>.001)return "DOM_TRANSFORM";
          }
        }
        let pb=p.getBoundingClientRect(),chars=[];
        if(!valid(pb)||!valid(clip))return "DOM_CLIP_RECT";
        for(let i=at;i<at+token.length;i++){
          let part=nodes.find(x=>i>=x[1]&&i<x[1]+x[0].length);if(!part)return "DOM_TEXT_NODES";
          for(let e=part[0].parentElement;e&&e!==p;e=e.parentElement){
            let c=getComputedStyle(e);if(c.visibility!=='visible'||c.display==='none'||c.opacity!=='1'||c.pointerEvents==='none'||c.clipPath!=='none'||c.clip!=='auto'||c.filter!=='none'||c.transform!=='none'||c.overflowX!=='visible'||c.overflowY!=='visible'||(c.maskImage&&c.maskImage!=='none')||(c.webkitMaskImage&&c.webkitMaskImage!=='none'))return "DOM_INLINE_STYLE";
          }
          let range=document.createRange();range.setStart(part[0],i-part[1]);range.setEnd(part[0],i-part[1]+1);
          let rs=range.getClientRects();if(rs.length!==1)return "DOM_RANGE_COUNT";let r=rs[0];
          if(!valid(r)||!inside(r,clip)||!inside(r,pb))return "DOM_GLYPH_CLIPPED";
          let h=document.elementFromPoint((r.left+r.right)/2,(r.top+r.bottom)/2);
          if(!h||!p.contains(h))return "DOM_HIT";
          chars.push(rect(r));
        }
        return [innerWidth,innerHeight,vv.width,vv.height,dpr,rect(pb),rect(clip),chars];
      }catch(e){return "DOM_SCRIPT_ERROR";}})()
      """;
    static final String ORIGINAL_SCRIPT=SCRIPT_PREFIX+"const token='EDIT-ME-001',inserted=false;"+SCRIPT_BODY;
    static final String INSERTED_SCRIPT=SCRIPT_PREFIX+"const token='QAJUNITINSERT2026',inserted=true;"+SCRIPT_BODY;
    private static final String APP="org.example.officeshell.office.qa",ACTIVITY="org.example.officeshell.MainActivity";
    private static final String URL="https://appassets.androidplatform.net/assets/docx/index.html";
    private static final long WAIT=6000;
    private static final class NativeTarget {
        final Activity activity;final WebView web;final Rect screen;
        NativeTarget(Activity a,WebView w,Rect r){activity=a;web=w;screen=new Rect(r);}
        boolean same(NativeTarget n){return n!=null&&activity==n.activity&&web==n.web&&screen.equals(n.screen);}
    }
    static final class Sample {
        final NativeTarget target;final QaExactMarkerGeometry.Hit hit;
        Sample(NativeTarget t,QaExactMarkerGeometry.Hit h){target=t;hit=h;}
        boolean sameTarget(Sample s){return s!=null&&target.same(s.target);}
    }
    private static boolean walk(View v,int depth,int[] count,ArrayList<WebView> webs){
        if(v==null||depth>24||++count[0]>768)return false;
        if(v instanceof WebView)webs.add((WebView)v);
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)if(!walk(g.getChildAt(i),depth+1,count,webs))return false;}
        return true;
    }
    private static NativeTarget target(Rect axViewport,AtomicReference<DomRefusal> reason){
        reason.set(DomRefusal.NATIVE_RESUMED);
        Collection<Activity> resumed=ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED);
        if(resumed==null||resumed.size()!=1)return null;Activity a=resumed.iterator().next();
        reason.set(DomRefusal.NATIVE_ACTIVITY);
        if(a==null||!APP.equals(a.getPackageName())||!ACTIVITY.equals(a.getClass().getName())||a.isFinishing()||a.isDestroyed())return null;
        reason.set(DomRefusal.NATIVE_DECOR);View decor=a.getWindow().getDecorView();if(decor==null||!decor.hasWindowFocus()||!decor.isShown())return null;
        reason.set(DomRefusal.NATIVE_WEB_COUNT);ArrayList<WebView> webs=new ArrayList<>();if(!walk(decor,0,new int[]{0},webs)||webs.size()!=1)return null;
        WebView web=webs.get(0);reason.set(DomRefusal.NATIVE_WEB_STATE);
        if(!web.isAttachedToWindow()||!web.isShown()||!web.hasWindowFocus()||!URL.equals(web.getUrl())||
           web.getWidth()<=0||web.getHeight()<=0||web.getScrollX()!=0||web.getScrollY()!=0||
           web.getSettings().getTextZoom()!=100||Float.compare(web.getResources().getConfiguration().fontScale,1f)!=0)return null;
        reason.set(DomRefusal.NATIVE_MATRIX);int depth=0;
        for(View v=web;;){if(++depth>24||!v.getMatrix().isIdentity()||v.getAlpha()!=1f)return null;if(v==decor)break;
            ViewParent parent=v.getParent();if(!(parent instanceof View))return null;v=(View)parent;}
        android.util.DisplayMetrics metrics=web.getResources().getDisplayMetrics(),physical=new android.util.DisplayMetrics();
        reason.set(DomRefusal.NATIVE_DISPLAY);if(web.getDisplay()==null||web.getDisplay().getDisplayId()!=android.view.Display.DEFAULT_DISPLAY)return null;web.getDisplay().getRealMetrics(physical);
        reason.set(DomRefusal.NATIVE_PROFILE);if(!QaMarkerProfile.metrics(metrics.densityDpi,metrics.density)||!QaMarkerProfile.screenshot(physical.widthPixels,physical.heightPixels))return null;
        int[] location=new int[2];web.getLocationOnScreen(location);
        Rect full=new Rect(location[0],location[1],location[0]+web.getWidth(),location[1]+web.getHeight()),visible=new Rect();
        reason.set(DomRefusal.NATIVE_GLOBAL_FRAME);
        if(!web.getGlobalVisibleRect(visible)||!full.equals(visible))return null;
        reason.set(DomRefusal.NATIVE_AX_FRAME);if(!full.equals(axViewport))return null;
        reason.set(DomRefusal.NATIVE_SCREEN_BOUNDS);
        if(full.left<0||full.top<0||full.right>physical.widthPixels||full.bottom>physical.heightPixels)return null;
        return new NativeTarget(a,web,full);
    }
    private static QaExactMarkerGeometry.Box box(Rect b){return new QaExactMarkerGeometry.Box(b.left,b.top,b.right,b.bottom);}
    private static double number(JSONArray a,int i)throws Exception{
        Object o=a.get(i);if(!(o instanceof Number))throw new IllegalArgumentException();double n=((Number)o).doubleValue();
        if(!Double.isFinite(n)||Math.abs(n)>8192)throw new IllegalArgumentException();return n;
    }
    private static QaExactMarkerGeometry.Box cssBox(JSONArray a)throws Exception{
        if(a.length()!=4)throw new IllegalArgumentException();
        QaExactMarkerGeometry.Box b=new QaExactMarkerGeometry.Box((float)number(a,0),(float)number(a,1),(float)number(a,2),(float)number(a,3));
        if(!b.valid())throw new IllegalArgumentException();return b;
    }
    private static QaExactMarkerGeometry.Box mapped(QaExactMarkerGeometry.Box css,QaExactMarkerGeometry.Box screen,double dpr){
        if(css==null||!css.valid())throw new IllegalArgumentException();
        return new QaExactMarkerGeometry.Box((float)(screen.l+css.l*dpr),(float)(screen.t+css.t*dpr),
            (float)(screen.l+css.r*dpr),(float)(screen.t+css.b*dpr));
    }
    static QaExactMarkerGeometry.Hit mapProof(QaExactMarkerGeometry.Box screen,QaExactMarkerGeometry.Box leaf,QaExactMarkerGeometry.Box axClip,
         double iw,double ih,double vw,double vh,double dpr,QaExactMarkerGeometry.Box cssNode,QaExactMarkerGeometry.Box cssClip,List<QaExactMarkerGeometry.Box> cssChars,int count){
        return mapProof(screen,leaf,axClip,iw,ih,vw,vh,dpr,cssNode,cssClip,cssChars,count,new AtomicReference<>(DomRefusal.DOM_MAPPING));
    }
    static QaExactMarkerGeometry.Hit mapProof(QaExactMarkerGeometry.Box screen,QaExactMarkerGeometry.Box leaf,QaExactMarkerGeometry.Box axClip,
         double iw,double ih,double vw,double vh,double dpr,QaExactMarkerGeometry.Box cssNode,QaExactMarkerGeometry.Box cssClip,List<QaExactMarkerGeometry.Box> cssChars,int count,AtomicReference<DomRefusal> reason){
        reason.set(DomRefusal.DOM_VIEWPORT_MAPPING);
        if(screen==null||leaf==null||axClip==null||!screen.valid()||!leaf.valid()||!axClip.valid()||cssChars==null||cssChars.size()!=count||
            count<2||count>32||!Double.isFinite(iw)||!Double.isFinite(ih)||!Double.isFinite(vw)||!Double.isFinite(vh)||!Double.isFinite(dpr)||
            iw<=0||ih<=0||vw<=0||vh<=0||Math.abs(dpr-QaMarkerProfile.DENSITY)>.001||
            Math.abs(iw-vw)>1||Math.abs(ih-vh)>1||
            Math.abs(vw*dpr-screen.width())>1.5||Math.abs(vh*dpr-screen.height())>1.5||
            Math.abs(iw*dpr-screen.width())>1.5||Math.abs(ih*dpr-screen.height())>1.5)return null;
        try{
            reason.set(DomRefusal.DOM_CLIP_MAPPING);QaExactMarkerGeometry.Box node=mapped(cssNode,screen,dpr).intersection(leaf);
            QaExactMarkerGeometry.Box clip=mapped(cssClip,screen,dpr).intersection(axClip).intersection(screen);
            if(!node.valid()||!clip.valid())return null;
            reason.set(DomRefusal.DOM_GLYPH_MAPPING);ArrayList<QaExactMarkerGeometry.Box> glyphs=new ArrayList<>(count);
            for(QaExactMarkerGeometry.Box g:cssChars)glyphs.add(mapped(g,screen,dpr));
            QaExactMarkerGeometry.Hit hit=QaExactMarkerGeometry.range(screen,clip,node,glyphs,count);
            return hit.code==QaExactMarkerGeometry.Code.FOUND?hit:null;
        }catch(RuntimeException e){return null;}
    }
    // Raw geometry never leaves this worker or enters a message/log. Only a
    // validated exact per-character Hit is returned for existing raster checks.
    static DomRefusal scriptRefusal(String raw){
        if(raw==null)return null;
        return switch(raw){
            case "\"DOM_ANCESTOR_STYLE\"" -> DomRefusal.DOM_ANCESTOR_STYLE;
            case "\"DOM_CLIP_RECT\"" -> DomRefusal.DOM_CLIP_RECT;
            case "\"DOM_CLIP_TRANSFORM\"" -> DomRefusal.DOM_CLIP_TRANSFORM;
            case "\"DOM_GLYPH_CLIPPED\"" -> DomRefusal.DOM_GLYPH_CLIPPED;
            case "\"DOM_HIT\"" -> DomRefusal.DOM_HIT;
            case "\"DOM_INLINE_STYLE\"" -> DomRefusal.DOM_INLINE_STYLE;
            case "\"DOM_PARAGRAPH\"" -> DomRefusal.DOM_PARAGRAPH;
            case "\"DOM_RANGE_COUNT\"" -> DomRefusal.DOM_RANGE_COUNT;
            case "\"DOM_SCRIPT_ERROR\"" -> DomRefusal.DOM_SCRIPT_ERROR;
            case "\"DOM_TEXT_NODES\"" -> DomRefusal.DOM_TEXT_NODES;
            case "\"DOM_TOKEN_IDENTITY\"" -> DomRefusal.DOM_TOKEN_IDENTITY;
            case "\"DOM_TRANSFORM\"" -> DomRefusal.DOM_TRANSFORM;
            case "\"DOM_TREE\"" -> DomRefusal.DOM_TREE;
            case "\"DOM_VISUAL_PROFILE\"" -> DomRefusal.DOM_VISUAL_PROFILE;
            default -> null;
        };
    }
    static QaExactMarkerGeometry.Hit decode(String raw,Rect screen,Rect leaf,QaExactMarkerGeometry.Box axClip,int count){
        return decode(raw,screen,leaf,axClip,count,new AtomicReference<>(DomRefusal.DOM_DECODE));
    }
    static QaExactMarkerGeometry.Hit decode(String raw,Rect screen,Rect leaf,QaExactMarkerGeometry.Box axClip,int count,AtomicReference<DomRefusal> reason){
        if(raw==null||raw.length()>8192||screen==null||leaf==null||axClip==null||count<2||count>32)return null;
        try{
            if("null".equals(raw)){reason.set(DomRefusal.DOM_SCRIPT);return null;}
            DomRefusal script=scriptRefusal(raw);if(script!=null){reason.set(script);return null;}
            JSONTokener tok=new JSONTokener(raw);Object value=tok.nextValue();if(!(value instanceof JSONArray)||tok.nextClean()!=0)return null;
            JSONArray a=(JSONArray)value;if(a.length()!=8)return null;
            JSONArray chars=a.getJSONArray(7);if(chars.length()!=count)return null;
            ArrayList<QaExactMarkerGeometry.Box> glyphs=new ArrayList<>(count);
            for(int i=0;i<count;i++)glyphs.add(cssBox(chars.getJSONArray(i)));
            double iw=number(a,0),ih=number(a,1),vw=number(a,2),vh=number(a,3),dpr=number(a,4);
            QaExactMarkerGeometry.Box node=cssBox(a.getJSONArray(5)),clip=cssBox(a.getJSONArray(6));
            reason.set(DomRefusal.DOM_MAPPING);
            return mapProof(box(screen),box(leaf),axClip,iw,ih,vw,vh,dpr,node,clip,glyphs,count,reason);
        }catch(Exception e){return null;}
    }
    static Sample sample(QaCharacterMarkerLocator.Marker marker,Rect viewport,Rect leaf,QaExactMarkerGeometry.Box axClip,long outerDeadline,DomDiagnostic diagnostic){
        if(marker==null||viewport==null||leaf==null||axClip==null||Looper.myLooper()==Looper.getMainLooper())return diagnostic.refuse(DomRefusal.SAMPLE_ERROR);
        long now=SystemClock.elapsedRealtime(),deadline=Math.min(now+WAIT,outerDeadline),allowed=deadline-now;if(allowed<=0)return diagnostic.refuse(DomRefusal.DEADLINE);Handler main=new Handler(Looper.getMainLooper());
        AtomicBoolean live=new AtomicBoolean(true);AtomicReference<Sample> result=new AtomicReference<>();AtomicReference<DomRefusal> reason=new AtomicReference<>(DomRefusal.NATIVE_BEFORE);CountDownLatch completed=new CountDownLatch(1);
        Runnable task=()->{if(!live.get()||SystemClock.elapsedRealtime()>=deadline)return;
            try{
                NativeTarget before=target(viewport,reason);
                if(before==null){if(live.compareAndSet(true,false))completed.countDown();return;}
                if(!live.get()||SystemClock.elapsedRealtime()>=deadline)return;
                before.web.evaluateJavascript(marker==QaCharacterMarkerLocator.Marker.ORIGINAL?ORIGINAL_SCRIPT:INSERTED_SCRIPT,raw->{
                    if(!live.get()||SystemClock.elapsedRealtime()>=deadline)return;
                    Sample candidate=null;try{
                        NativeTarget after=target(viewport,reason);
                        if(after!=null)reason.set(DomRefusal.NATIVE_AFTER);
                        if(before.same(after)){
                            reason.set(DomRefusal.DOM_DECODE);QaExactMarkerGeometry.Hit hit=decode(raw,before.screen,leaf,axClip,marker.token.length(),reason);
                            if(hit!=null)candidate=new Sample(before,hit);
                        }
                    }catch(RuntimeException ignored){}
                    if(SystemClock.elapsedRealtime()<deadline&&live.compareAndSet(true,false)){
                        if(SystemClock.elapsedRealtime()<deadline)result.set(candidate);completed.countDown();
                    }
                });
            }catch(RuntimeException ignored){reason.set(DomRefusal.SAMPLE_ERROR);if(live.compareAndSet(true,false))completed.countDown();}
        };
        try{
            if(!main.post(task)||!completed.await(allowed,TimeUnit.MILLISECONDS)){live.set(false);main.removeCallbacks(task);return diagnostic.refuse(DomRefusal.SAMPLE_TIMEOUT);}
            if(SystemClock.elapsedRealtime()>=deadline)return diagnostic.refuse(DomRefusal.SAMPLE_TIMEOUT);
            Sample sample=result.get();return sample==null?diagnostic.refuse(reason.get()):sample;
        }catch(InterruptedException e){Thread.currentThread().interrupt();live.set(false);main.removeCallbacks(task);return diagnostic.refuse(DomRefusal.SAMPLE_ERROR);}
    }
    static boolean exactGeometry(QaExactMarkerGeometry.Hit a,QaExactMarkerGeometry.Hit b){
        if(a==null||b==null||a.code!=QaExactMarkerGeometry.Code.FOUND||b.code!=QaExactMarkerGeometry.Code.FOUND||
            !a.viewport.exact(b.viewport)||!a.clip.exact(b.clip)||!a.range.exact(b.range)||a.x!=b.x||a.y!=b.y||
            a.characters==null||b.characters==null||a.characters.size()!=b.characters.size())return false;
        for(int i=0;i<a.characters.size();i++)if(!a.characters.get(i).exact(b.characters.get(i)))return false;
        return QaExactMarkerGeometry.stable(a,b).code==QaExactMarkerGeometry.Code.FOUND;
    }
    private QaDomExactRange(){}
}
