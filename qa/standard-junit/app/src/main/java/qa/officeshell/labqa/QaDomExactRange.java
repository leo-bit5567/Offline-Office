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
import java.util.Collections;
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
        let paragraphSpill=false;
        // A non-clipping paragraph border box is not a text Range extent.
        // Only a separately measured, single-line full text Range and exact
        // independently measured per-node full Ranges can establish this route.
        const inlineWitness=()=>{
          // Paint containment can clip despite overflow:visible. Reject
          // unmeasured clipping surfaces/rounded overflow clips; do not
          // assume older engines lacking computed properties are safe.
          const paintSafe=c=>c.contain==="none"&&c.contentVisibility==="visible"&&
            (!c.maskBorderSource||c.maskBorderSource==="none")&&(!c.webkitMaskBoxImageSource||c.webkitMaskBoxImageSource==="none")&&
            (!c.perspective||c.perspective==="none")&&(!c.backdropFilter||c.backdropFilter==="none")&&
            (!c.webkitBackdropFilter||c.webkitBackdropFilter==="none");
          for(let e=p;e;e=e.parentElement){
            const c=getComputedStyle(e);
            if(!paintSafe(c))return null;
            const clips=["hidden","clip","auto","scroll"].includes(c.overflowX)||["hidden","clip","auto","scroll"].includes(c.overflowY);
            if(clips&&(c.borderTopLeftRadius!=="0px"||c.borderTopRightRadius!=="0px"||
                c.borderBottomLeftRadius!=="0px"||c.borderBottomRightRadius!=="0px"))return null;
          }
          const pc=getComputedStyle(p);
          if(pc.overflowX!=="visible"||pc.overflowY!=="visible"||pc.transform!=="none"||
             pc.direction!=="ltr"||pc.writingMode!=="horizontal-tb"||!inside(pb,clip))return null;
          const eq=(a,b)=>a.left===b.left&&a.top===b.top&&a.right===b.right&&a.bottom===b.bottom;
          const union=(a,b)=>({left:Math.min(a.left,b.left),top:Math.min(a.top,b.top),right:Math.max(a.right,b.right),bottom:Math.max(a.bottom,b.bottom)});
          if(!nodes.length||nodes.some(x=>x[0].length===0))return null;
          const whole=document.createRange();whole.setStart(nodes[0][0],0);whole.setEnd(nodes[nodes.length-1][0],nodes[nodes.length-1][0].length);
          const line=whole.getBoundingClientRect(),wholeRects=Array.from(whole.getClientRects());
          if(!valid(line)||!inside(line,clip)||line.left<pb.left||line.right>pb.right||wholeRects.length<1||wholeRects.length>128)return null;
          if(wholeRects.some(r=>!valid(r)||r.top!==line.top||r.bottom!==line.bottom)||!eq(wholeRects.reduce(union),line))return null;
          let allRects=[],nodeRects=[],lengths=[],nodeUnion=null,prev=null,lastGlyph=null;
          for(let [tn,_] of nodes){
            if(getComputedStyle(tn.parentElement).color!=="rgb(208, 0, 160)")return null;
            for(let e=tn.parentElement;e;e=e.parentElement){
              const c=getComputedStyle(e);
              if(!paintSafe(c)||c.visibility!=="visible"||c.display==="none"||c.opacity!=="1"||c.pointerEvents==="none"||
                 c.clipPath!=="none"||c.clip!=="auto"||c.filter!=="none"||c.transform!=="none"||
                 c.overflowX!=="visible"||c.overflowY!=="visible"||(c.maskImage&&c.maskImage!=="none")||
                 (c.webkitMaskImage&&c.webkitMaskImage!=="none")||c.mixBlendMode!=="normal"||
                 c.textShadow!=="none"||c.webkitTextStrokeWidth!=="0px"||c.textDecorationLine!=="none")return null;
              if(e===p)break;
            }
            const nr=document.createRange();nr.setStart(tn,0);nr.setEnd(tn,tn.length);
            const rs=nr.getClientRects();
            if(rs.length!==1||!valid(rs[0])||!inside(rs[0],line)||rs[0].top!==line.top||rs[0].bottom!==line.bottom||
               (prev&&rs[0].left<prev.right))return null;
            nodeRects.push(rect(rs[0]));lengths.push(tn.length);nodeUnion=nodeUnion?union(nodeUnion,rs[0]):rs[0];prev=rs[0];
            for(let j=0;j<tn.length;j++){
              const rr=document.createRange();rr.setStart(tn,j);rr.setEnd(tn,j+1);const gs=rr.getClientRects();
              if(gs.length!==1||!valid(gs[0])||!inside(gs[0],clip)||!inside(gs[0],line)||!inside(gs[0],rs[0]))return null;
              const g=gs[0];
              if(lastGlyph&&(eq(g,lastGlyph)||g.left<lastGlyph.left||
                 (g.left+g.right)<=(lastGlyph.left+lastGlyph.right)||
                 g.left-lastGlyph.right<-.5*Math.min(g.right-g.left,lastGlyph.right-lastGlyph.left)))return null;
              lastGlyph=g;allRects.push(rect(g));
            }
          }
          if(!nodeUnion||!eq(nodeUnion,line)||allRects.length!==total)return null;
          for(let j=0;j<chars.length;j++)if(chars[j].some((v,k)=>v!==allRects[at+j][k]))return null;
          return [rect(line),allRects,nodeRects,lengths,at];
        };

        for(let i=at;i<at+token.length;i++){
          let part=nodes.find(x=>i>=x[1]&&i<x[1]+x[0].length);if(!part)return "DOM_TEXT_NODES";
          for(let e=part[0].parentElement;e&&e!==p;e=e.parentElement){
            let c=getComputedStyle(e);if(c.visibility!=='visible'||c.display==='none'||c.opacity!=='1'||c.pointerEvents==='none'||c.clipPath!=='none'||c.clip!=='auto'||c.filter!=='none'||c.transform!=='none'||c.overflowX!=='visible'||c.overflowY!=='visible'||(c.maskImage&&c.maskImage!=='none')||(c.webkitMaskImage&&c.webkitMaskImage!=='none'))return "DOM_INLINE_STYLE";
          }
          let range=document.createRange();range.setStart(part[0],i-part[1]);range.setEnd(part[0],i-part[1]+1);
          let rs=range.getClientRects();if(rs.length!==1)return "DOM_RANGE_COUNT";let r=rs[0];
          // Preserve the entire original fail-closed predicate. The following
          // branches only label the source of a refusal; all remain refusals.
          if(!valid(r)||!inside(r,clip)||!inside(r,pb)){
            if(!valid(r))return "DOM_GLYPH_INVALID";
            if(!inside(r,clip)){
              if(!inside(r,vp)){
                const x=r.left<vp.left||r.right>vp.right,y=r.top<vp.top||r.bottom>vp.bottom;
                return x?(y?"DOM_GLYPH_VIEWPORT_BOTH":"DOM_GLYPH_VIEWPORT_X"):"DOM_GLYPH_VIEWPORT_Y";
              }
              const x=r.left<clip.left||r.right>clip.right,y=r.top<clip.top||r.bottom>clip.bottom;
              return x?(y?"DOM_GLYPH_ANCESTOR_BOTH":"DOM_GLYPH_ANCESTOR_X"):"DOM_GLYPH_ANCESTOR_Y";
            }
            const x=r.left<pb.left||r.right>pb.right,top=r.top<pb.top,bottom=r.bottom>pb.bottom;
            if(x)return top||bottom?"DOM_GLYPH_PARAGRAPH_BOTH":"DOM_GLYPH_PARAGRAPH_X";
            if(!top&&!bottom)return "DOM_GLYPH_CLIPPED";
            if((r.left+r.right)/2<=pb.left||(r.left+r.right)/2>=pb.right||
               (r.top+r.bottom)/2<=pb.top||(r.top+r.bottom)/2>=pb.bottom)return "DOM_INLINE_WITNESS";
            paragraphSpill=true;
          }
          let h=document.elementFromPoint((r.left+r.right)/2,(r.top+r.bottom)/2);
          if(!h||!p.contains(h))return "DOM_HIT";
          chars.push(rect(r));
        }
        const result=[innerWidth,innerHeight,vv.width,vv.height,dpr,rect(pb),rect(clip),chars];
        if(!paragraphSpill)return result;
        const witness=inlineWitness();if(!witness)return "DOM_INLINE_WITNESS";
        return result.concat(witness);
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
    static final class InlineEvidence {
        final QaExactMarkerGeometry.Box paragraph,extent,leaf,clip;
        final List<QaExactMarkerGeometry.Box> all,nodes;
        final List<Integer> lengths;final int at;
        InlineEvidence(QaExactMarkerGeometry.Box p,QaExactMarkerGeometry.Box e,QaExactMarkerGeometry.Box l,QaExactMarkerGeometry.Box c,
                       List<QaExactMarkerGeometry.Box> all,List<QaExactMarkerGeometry.Box> nodes,List<Integer> lengths,int at){
            paragraph=p;extent=e;leaf=l;clip=c;this.all=Collections.unmodifiableList(new ArrayList<>(all));
            this.nodes=Collections.unmodifiableList(new ArrayList<>(nodes));this.lengths=Collections.unmodifiableList(new ArrayList<>(lengths));this.at=at;
        }
        boolean same(InlineEvidence e){
            return e!=null&&paragraph.exact(e.paragraph)&&extent.exact(e.extent)&&leaf.exact(e.leaf)&&clip.exact(e.clip)&&
                at==e.at&&lengths.equals(e.lengths)&&exactBoxes(all,e.all)&&exactBoxes(nodes,e.nodes);
        }
    }
    static final class Decoded {
        final QaExactMarkerGeometry.Hit hit;final InlineEvidence inline;
        Decoded(QaExactMarkerGeometry.Hit h,InlineEvidence i){hit=h;inline=i;}
    }
    static final class Sample {
        final NativeTarget target;final QaExactMarkerGeometry.Hit hit;final InlineEvidence inline;
        Sample(NativeTarget t,Decoded d){target=t;hit=d.hit;inline=d.inline;}
        boolean sameTarget(Sample s){return s!=null&&target.same(s.target);}
        boolean sameGeometry(Sample s){return s!=null&&exactGeometry(hit,s.hit)&&(inline==null?s.inline==null:inline.same(s.inline));}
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
        return mapProof(screen,leaf,axClip,iw,ih,vw,vh,dpr,cssNode,cssClip,cssChars,count,reason,null);
    }
    private static QaExactMarkerGeometry.Hit mapProof(QaExactMarkerGeometry.Box screen,QaExactMarkerGeometry.Box leaf,QaExactMarkerGeometry.Box axClip,
         double iw,double ih,double vw,double vh,double dpr,QaExactMarkerGeometry.Box cssNode,QaExactMarkerGeometry.Box cssClip,List<QaExactMarkerGeometry.Box> cssChars,int count,AtomicReference<DomRefusal> reason,QaExactMarkerGeometry.Box inlineParagraph){
        reason.set(DomRefusal.DOM_VIEWPORT_MAPPING);
        if(screen==null||leaf==null||axClip==null||!screen.valid()||!leaf.valid()||!axClip.valid()||cssChars==null||cssChars.size()!=count||
            count<2||count>32||!Double.isFinite(iw)||!Double.isFinite(ih)||!Double.isFinite(vw)||!Double.isFinite(vh)||!Double.isFinite(dpr)||
            iw<=0||ih<=0||vw<=0||vh<=0||Math.abs(dpr-QaMarkerProfile.DENSITY)>.001||
            Math.abs(iw-vw)>1||Math.abs(ih-vh)>1||
            Math.abs(vw*dpr-screen.width())>1.5||Math.abs(iw*dpr-screen.width())>1.5||
            ((Math.abs(vh*dpr-screen.height())>1.5||Math.abs(ih*dpr-screen.height())>1.5)&&
                (inlineParagraph==null||!exactAndroidHeight(screen.height(),ih,vh,dpr)))){
            if(inlineParagraph!=null){
                if(screen==null||leaf==null||axClip==null||!screen.valid()||!leaf.valid()||!axClip.valid()||cssChars==null||cssChars.size()!=count||
                    count<2||count>32||!Double.isFinite(iw)||!Double.isFinite(ih)||!Double.isFinite(vw)||!Double.isFinite(vh)||!Double.isFinite(dpr)||
                    iw<=0||ih<=0||vw<=0||vh<=0)reason.set(DomRefusal.DOM_INLINE_MAP_VIEWPORT_INPUT);
                else if(Math.abs(dpr-QaMarkerProfile.DENSITY)>.001)reason.set(DomRefusal.DOM_INLINE_MAP_DPR);
                else if(Math.abs(iw-vw)>1||Math.abs(ih-vh)>1)reason.set(DomRefusal.DOM_INLINE_MAP_CSS_VIEWPORT);
                else if(Math.abs(vw*dpr-screen.width())>1.5||Math.abs(iw*dpr-screen.width())>1.5)reason.set(DomRefusal.DOM_INLINE_MAP_PHYSICAL_WIDTH);
                else reason.set(heightRefusal(screen.height(),ih,vh,dpr));
            }
            return null;
        }
        try{
            reason.set(inlineParagraph==null?DomRefusal.DOM_CLIP_MAPPING:DomRefusal.DOM_INLINE_MAP_NODE_INTERSECTION);
            QaExactMarkerGeometry.Box node=mapped(cssNode,screen,dpr).intersection(leaf);
            QaExactMarkerGeometry.Box clip=mapped(cssClip,screen,dpr).intersection(axClip).intersection(screen);
            if(!node.valid()||!clip.valid()){
                if(inlineParagraph!=null&&node.valid())reason.set(DomRefusal.DOM_INLINE_MAP_REAL_CLIP);
                return null;
            }
            reason.set(inlineParagraph==null?DomRefusal.DOM_GLYPH_MAPPING:DomRefusal.DOM_INLINE_MAP_RANGE_INVALID);
            ArrayList<QaExactMarkerGeometry.Box> glyphs=new ArrayList<>(count);
            for(QaExactMarkerGeometry.Box g:cssChars)glyphs.add(mapped(g,screen,dpr));
            QaExactMarkerGeometry.Hit hit=QaExactMarkerGeometry.range(screen,clip,node,glyphs,count);
            if(hit.code!=QaExactMarkerGeometry.Code.FOUND&&inlineParagraph!=null){
                if(hit.code==QaExactMarkerGeometry.Code.OUTSIDE_VISIBLE_BOUNDS){
                    for(QaExactMarkerGeometry.Box g:glyphs){
                        if(!screen.contains(g,1f)){reason.set(DomRefusal.DOM_INLINE_MAP_RANGE_VIEWPORT);break;}
                        if(!clip.contains(g,0f)){reason.set(DomRefusal.DOM_INLINE_MAP_RANGE_CLIP);break;}
                        if(!node.contains(g,0f)){
                            reason.set(!leaf.contains(g,0f)?axEdge(false,leaf,g,screen,inlineParagraph,cssNode,dpr):DomRefusal.DOM_INLINE_MAP_RANGE_NODE);break;
                        }
                    }
                }else reason.set(switch(hit.code){
                    case AGGREGATE_FALLBACK -> DomRefusal.DOM_INLINE_MAP_RANGE_AGGREGATE;
                    case NON_LINEAR, AMBIGUOUS -> DomRefusal.DOM_INLINE_MAP_RANGE_ORDER;
                    case INVALID_RECT, NO_CHARACTER_DATA -> DomRefusal.DOM_INLINE_MAP_RANGE_INVALID;
                    default -> DomRefusal.DOM_INLINE_MAP_RANGE_OTHER;
                });
            }
            return hit.code==QaExactMarkerGeometry.Code.FOUND?hit:null;
        }catch(RuntimeException e){return null;}
    }
    // Chromium 124.0.6367.82, fixed synthetic calibrated WebView only.
    // AwContents::OnSizeChanged sends physical View pixels to ViewAndroid;
    // ViewAndroid::OnSizeChanged takes ceil(px/density) as integer DIPs.
    // WebFrameWidgetImpl/WidgetBase DIPsToCeiledBlinkSpace takes
    // ceil(DIP*density) as renderer pixels. VisualViewport::Height divides
    // its float visible size by PageZoomFactor; LocalDOMWindow::innerHeight
    // uses AdjustForAbsoluteZoom::AdjustInt (adjust +0.5, float division,
    // RoundForImpreciseConversion +0.01 then positive integer truncation).
    // Match BOTH exact source values, not a larger tolerance. Any browser
    // controls/IME/inset, zoom, stale size or different conversion that
    // changes either readback refuses this alternative. Physical clip still
    // uses the original native WebView rectangle, never the rounded size.
    private static int rendererHeight(float physical,double dpr){
        if(!Float.isFinite(physical)||physical<1||physical>QaMarkerProfile.HEIGHT||
           physical!=(int)physical||dpr!=(double)QaMarkerProfile.DENSITY)return -1;
        float density=QaMarkerProfile.DENSITY;
        int dips=(int)Math.ceil(physical/density);
        return (int)Math.ceil(dips*density);
    }
    private static int sourceInnerHeight(int renderer){
        return (int)((double)((renderer+.5f)/QaMarkerProfile.DENSITY)+.01);
    }
    private static double sourceVisualHeight(int renderer){
        return (double)(renderer/QaMarkerProfile.DENSITY);
    }
    static boolean exactAndroidHeight(float physical,double inner,double visual,double dpr){
        int renderer=rendererHeight(physical,dpr);
        return renderer>0&&inner==sourceInnerHeight(renderer)&&visual==sourceVisualHeight(renderer);
    }
    // Fixed classifications for a remaining discrepancy: no raw geometry
    // and no source-model result can authorize a point by itself.
    static DomRefusal heightRefusal(float physical,double inner,double visual,double dpr){
        int renderer=rendererHeight(physical,dpr);
        if(renderer>0){
            boolean innerModel=inner==sourceInnerHeight(renderer),visualModel=visual==sourceVisualHeight(renderer);
            if(innerModel&&!visualModel)return DomRefusal.DOM_INLINE_MAP_HEIGHT_SOURCE_INNER_ONLY;
            if(visualModel&&!innerModel)return DomRefusal.DOM_INLINE_MAP_HEIGHT_SOURCE_VISUAL_ONLY;
        }
        double id=inner*dpr-physical,vd=visual*dpr-physical;
        boolean im=Math.abs(id)>1.5,vm=Math.abs(vd)>1.5;
        if(im&&vm)return id>0&&vd>0?DomRefusal.DOM_INLINE_MAP_HEIGHT_BOTH_ABOVE:
            id<0&&vd<0?DomRefusal.DOM_INLINE_MAP_HEIGHT_BOTH_BELOW:DomRefusal.DOM_INLINE_MAP_HEIGHT_BOTH_OPPOSITE;
        if(im)return id>0?DomRefusal.DOM_INLINE_MAP_HEIGHT_INNER_ABOVE:DomRefusal.DOM_INLINE_MAP_HEIGHT_INNER_BELOW;
        if(vm)return vd>0?DomRefusal.DOM_INLINE_MAP_HEIGHT_VISUAL_ABOVE:DomRefusal.DOM_INLINE_MAP_HEIGHT_VISUAL_BELOW;
        return DomRefusal.DOM_INLINE_MAP_PHYSICAL_HEIGHT;
    }
    // Fixed Chromium 124 object-bound coordinate reference, DIAGNOSTIC ONLY:
    // Blink/root frame enclosing rect, native inverse-density enclosure, then
    // Java CSS-to-view truncation and native screen offset. This is merely a
    // modeled relation, not provider/version/role evidence or a tolerance.
    static QaExactMarkerGeometry.Box modeledAxObject(QaExactMarkerGeometry.Box css,QaExactMarkerGeometry.Box screen,double dpr){
        if(css==null||screen==null||!css.valid()||!screen.valid()||css.l<0||css.t<0||
            !Double.isFinite(dpr)||Math.abs(dpr-QaMarkerProfile.DENSITY)>.001)return null;
        float scale=(float)dpr, inverse=1f/scale;
        float x=css.l*scale,y=css.t*scale,w=css.width()*scale,h=css.height()*scale;
        int pl=(int)Math.floor(x),pt=(int)Math.floor(y),pr=(int)Math.ceil(x+w),pb=(int)Math.ceil(y+h);
        int dl=(int)Math.floor(pl*inverse),dt=(int)Math.floor(pt*inverse),dr=(int)Math.ceil(pr*inverse),db=(int)Math.ceil(pb*inverse);
        return new QaExactMarkerGeometry.Box(screen.l+(int)(dl*scale),screen.t+(int)(dt*scale),screen.l+(int)(dr*scale),screen.t+(int)(db*scale));
    }
    // First violated extent edge in the exact Box.contains order; near means
    // <=1 physical pixel, not an accepted margin. No geometry is returned.
    static DomRefusal axEdge(boolean extent,QaExactMarkerGeometry.Box leaf,QaExactMarkerGeometry.Box g,QaExactMarkerGeometry.Box screen,
                             QaExactMarkerGeometry.Box paragraph,QaExactMarkerGeometry.Box line,double dpr){
        if(leaf==null||g==null||!leaf.valid()||!g.valid())return DomRefusal.DOM_INLINE_MAP_RANGE_INVALID;
        String edge;float delta;
        if(g.l<leaf.l){edge="LEFT";delta=leaf.l-g.l;}
        else if(g.t<leaf.t){edge="TOP";delta=leaf.t-g.t;}
        else if(g.r>leaf.r){edge="RIGHT";delta=g.r-leaf.r;}
        else if(g.b>leaf.b){edge="BOTTOM";delta=g.b-leaf.b;}
        else return DomRefusal.DOM_INLINE_MAP_RANGE_NODE;
        QaExactMarkerGeometry.Box p=modeledAxObject(paragraph,screen,dpr),text=modeledAxObject(line,screen,dpr);
        String model=leaf.exact(p)?"P_MODEL":leaf.exact(text)?"TEXT_MODEL":"OTHER";
        return DomRefusal.valueOf("DOM_INLINE_AX_"+(extent?"EXTENT":"TOKEN")+"_"+edge+"_"+(delta<=1f?"NEAR":"FAR")+"_"+model);
    }
    private static boolean exactBoxes(List<QaExactMarkerGeometry.Box> a,List<QaExactMarkerGeometry.Box> b){
        if(a==null||b==null||a.size()!=b.size())return false;
        for(int i=0;i<a.size();i++)if(!a.get(i).exact(b.get(i)))return false;return true;
    }
    private static List<QaExactMarkerGeometry.Box> mappedBoxes(List<QaExactMarkerGeometry.Box> boxes,QaExactMarkerGeometry.Box screen,double dpr){
        ArrayList<QaExactMarkerGeometry.Box> out=new ArrayList<>(boxes.size());
        for(QaExactMarkerGeometry.Box b:boxes)out.add(mapped(b,screen,dpr));return out;
    }
    static Decoded mapInlineProof(QaExactMarkerGeometry.Box screen,QaExactMarkerGeometry.Box leaf,QaExactMarkerGeometry.Box axClip,
        double iw,double ih,double vw,double vh,double dpr,QaExactMarkerGeometry.Box paragraph,QaExactMarkerGeometry.Box cssClip,
        List<QaExactMarkerGeometry.Box> chars,QaExactMarkerGeometry.Box line,List<QaExactMarkerGeometry.Box> all,
        List<QaExactMarkerGeometry.Box> nodes,List<Integer> lengths,int at,int count){
        return mapInlineProof(screen,leaf,axClip,iw,ih,vw,vh,dpr,paragraph,cssClip,chars,line,all,nodes,lengths,at,count,new AtomicReference<>(DomRefusal.DOM_INLINE_MAPPING));
    }
    static Decoded mapInlineProof(QaExactMarkerGeometry.Box screen,QaExactMarkerGeometry.Box leaf,QaExactMarkerGeometry.Box axClip,
        double iw,double ih,double vw,double vh,double dpr,QaExactMarkerGeometry.Box paragraph,QaExactMarkerGeometry.Box cssClip,
        List<QaExactMarkerGeometry.Box> chars,QaExactMarkerGeometry.Box line,List<QaExactMarkerGeometry.Box> all,
        List<QaExactMarkerGeometry.Box> nodes,List<Integer> lengths,int at,int count,AtomicReference<DomRefusal> reason){
        reason.set(DomRefusal.DOM_INLINE_MAP_INPUT);
        int original="EDIT-ME-001: replace this sentence.".length();int expected=count==QaCharacterMarkerLocator.Marker.ORIGINAL.token.length()?original:
            count==QaCharacterMarkerLocator.Marker.INSERTED.token.length()?original+count:-1;
        if(expected<0||paragraph==null||line==null||cssClip==null||!paragraph.valid()||!line.valid()||!cssClip.valid()||
           !cssClip.contains(paragraph,0)||!cssClip.contains(line,0)||line.l<paragraph.l||line.r>paragraph.r||
           chars==null||chars.size()!=count||all==null||all.size()!=expected||nodes==null||lengths==null||nodes.isEmpty()||
           nodes.size()!=lengths.size()||nodes.size()>128||at<0||at+count>expected||(count==QaCharacterMarkerLocator.Marker.ORIGINAL.token.length()&&at!=0)){
            if(expected>=0&&paragraph!=null&&line!=null&&cssClip!=null&&paragraph.valid()&&line.valid()&&cssClip.valid()){
                if(!cssClip.contains(paragraph,0)||!cssClip.contains(line,0))reason.set(DomRefusal.DOM_INLINE_MAP_SOURCE_CLIP);
                else if(line.l<paragraph.l||line.r>paragraph.r)reason.set(DomRefusal.DOM_INLINE_MAP_SOURCE_WIDTH);
            }
            return null;
        }
        try{
            QaExactMarkerGeometry.Box union=null,prev=null,lastGlyph=null;int j=0;boolean spill=false;
            for(int i=0;i<nodes.size();i++){
                reason.set(DomRefusal.DOM_INLINE_MAP_NODE);QaExactMarkerGeometry.Box n=nodes.get(i);Integer len=lengths.get(i);
                if(n==null||!n.valid()||!line.contains(n,0)||n.t!=line.t||n.b!=line.b||(prev!=null&&n.l<prev.r)||
                   len==null||len<1||len>expected-j)return null;
                for(int k=0;k<len;k++){
                    reason.set(DomRefusal.DOM_INLINE_MAP_ALL_GLYPH);QaExactMarkerGeometry.Box g=all.get(j++);
                    if(g==null||!g.valid()||!n.contains(g,0)||!line.contains(g,0)||!cssClip.contains(g,0))return null;
                    reason.set(DomRefusal.DOM_INLINE_MAP_ALL_ORDER);if(lastGlyph!=null&&(g.exact(lastGlyph)||g.l<lastGlyph.l||g.cx()<=lastGlyph.cx()||
                       g.l-lastGlyph.r<-.5f*Math.min(g.width(),lastGlyph.width())))return null;
                    lastGlyph=g;
                }
                union=union==null?n:union.union(n);prev=n;
            }
            reason.set(DomRefusal.DOM_INLINE_MAP_UNION);if(j!=expected||union==null||!union.exact(line))return null;
            for(int i=0;i<count;i++){
                reason.set(DomRefusal.DOM_INLINE_MAP_TOKEN);QaExactMarkerGeometry.Box g=chars.get(i);
                if(g==null||!g.exact(all.get(at+i))||g.cx()<=paragraph.l||g.cx()>=paragraph.r||g.cy()<=paragraph.t||g.cy()>=paragraph.b||
                   g.l<paragraph.l||g.r>paragraph.r){
                    if(g!=null&&g.exact(all.get(at+i))){
                        if(g.cx()<=paragraph.l||g.cx()>=paragraph.r||g.cy()<=paragraph.t||g.cy()>=paragraph.b)reason.set(DomRefusal.DOM_INLINE_MAP_TOKEN_CENTER);
                        else reason.set(DomRefusal.DOM_INLINE_MAP_TOKEN_WIDTH);
                    }
                    return null;
                }
                if(!paragraph.contains(g,0))spill=true;
            }
            reason.set(DomRefusal.DOM_INLINE_MAP_SPILL);if(!spill)return null;
            QaExactMarkerGeometry.Hit hit=mapProof(screen,leaf,axClip,iw,ih,vw,vh,dpr,line,cssClip,chars,count,reason,paragraph);
            if(hit==null)return null;
            reason.set(DomRefusal.DOM_INLINE_MAP_POST_GEOMETRY);
            QaExactMarkerGeometry.Box p=mapped(paragraph,screen,dpr),extent=mapped(line,screen,dpr),p0=p.intersection(leaf);
            if(!p0.valid()||!leaf.contains(extent,0)||!hit.viewport.contains(extent,1f)||!hit.clip.contains(extent,0)||!hit.clip.contains(p,0)||
                hit.x<=p0.l||hit.x>=p0.r||hit.y<=p0.t||hit.y>=p0.b){
                if(!p0.valid())reason.set(DomRefusal.DOM_INLINE_MAP_PARAGRAPH_LEAF);
                else if(!leaf.contains(extent,0))reason.set(axEdge(true,leaf,extent,screen,paragraph,line,dpr));
                else if(!hit.viewport.contains(extent,1f))reason.set(DomRefusal.DOM_INLINE_MAP_EXTENT_VIEWPORT);
                else if(!hit.clip.contains(extent,0))reason.set(DomRefusal.DOM_INLINE_MAP_EXTENT_CLIP);
                else if(!hit.clip.contains(p,0))reason.set(DomRefusal.DOM_INLINE_MAP_PARAGRAPH_CLIP);
                else reason.set(DomRefusal.DOM_INLINE_MAP_TAP);
                return null;
            }
            for(QaExactMarkerGeometry.Box g:hit.characters)
                if(!leaf.contains(g,0)||g.exact(p0)||g.width()>=.8f*p0.width()||g.area()>=.7f*p0.area()||g.width()>3f*g.height()){
                    reason.set(!leaf.contains(g,0)?axEdge(false,leaf,g,screen,paragraph,line,dpr):DomRefusal.DOM_INLINE_MAP_PARAGRAPH_AGGREGATE);
                    return null;
                }
            List<QaExactMarkerGeometry.Box> allPhysical=mappedBoxes(all,screen,dpr),nodePhysical=mappedBoxes(nodes,screen,dpr);
            for(QaExactMarkerGeometry.Box g:allPhysical)if(!leaf.contains(g,0)||!hit.clip.contains(g,0)||!extent.contains(g,0)){
                reason.set(!leaf.contains(g,0)?DomRefusal.DOM_INLINE_MAP_ALL_AX:!hit.clip.contains(g,0)?DomRefusal.DOM_INLINE_MAP_ALL_CLIP:DomRefusal.DOM_INLINE_MAP_ALL_EXTENT);
                return null;
            }
            // Every full range and the independent full line must be inside the unchanged native AX leaf/real clip.
            return new Decoded(hit,new InlineEvidence(p,extent,leaf,hit.clip,allPhysical,nodePhysical,lengths,at));
        }catch(RuntimeException e){return null;}
    }
    static QaExactMarkerGeometry.Box windowRange(QaExactMarkerGeometry.Hit hit,InlineEvidence inline){
        if(hit==null||hit.code!=QaExactMarkerGeometry.Code.FOUND||hit.range==null||!hit.range.valid())return null;
        if(inline==null)return hit.range;
        // Inline mode independently witnesses the entire line; ensure that
        // no higher-layer window obscures any of that extent, not just token.
        return inline.extent.valid()&&inline.extent.contains(hit.range,0)?inline.extent:null;
    }
    static boolean markerLike(int c){
        int r=(c>>>16)&255,g=(c>>>8)&255,b=c&255;return (c>>>24)==255&&r>g&&b>g&&r>=b;
    }
    static boolean matchingMarker(int c){
        if(!markerLike(c))return false;
        int r=(c>>>16)&255,g=(c>>>8)&255,b=c&255;
        double a=(255-g)/255.0;return g<=200&&Math.abs(r-(255-47*a))<=2&&Math.abs(b-(255-95*a))<=2;
    }
    static boolean pixelSquare(QaExactMarkerGeometry.Box b,int x,int y){return x>=b.l&&x+1<=b.r&&y>=b.t&&y+1<=b.b;}
    static boolean pixelCenter(QaExactMarkerGeometry.Box b,int x,int y){return x+.5f>=b.l&&x+.5f<=b.r&&y+.5f>=b.t&&y+.5f<=b.b;}
    // Failure-only description of the first marker-like pixel rejected by
    // the existing AX-square or independent line-center gate. The true clip
    // was already checked. "near" (<=1 physical pixel) is a diagnostic bin,
    // never an allowance. For an integer AX leaf containing the whole line,
    // a pixel center inside that line necessarily has its whole square inside
    // the leaf. An AX-square refusal thus cannot be explained just by the
    // choice of square versus center for the same measured line.
    private static String colorTint(int color){
        if(matchingMarker(color))return "MATCH";
        // The pale composite model is descriptive only: matchingMarker's
        // original g<=200 minimum evidence remains unchanged.
        int r=(color>>>16)&255,g=(color>>>8)&255,b=color&255;
        double a=(255-g)/255.0;
        if(markerLike(color)&&g>200&&Math.abs(r-(255-47*a))<=2&&Math.abs(b-(255-95*a))<=2)return "PALE_MODEL";
        return "OTHER";
    }
    static DomRefusal colorRefusal(boolean ax,QaExactMarkerGeometry.Box leaf,QaExactMarkerGeometry.Box line,int x,int y,int color){
        DomRefusal fallback=ax?DomRefusal.DOM_INLINE_COLOR_AX:DomRefusal.DOM_INLINE_COLOR_OUTSIDE;
        if(leaf==null||line==null||!leaf.valid()||!line.valid()||!leaf.contains(line,0)||!markerLike(color)||
           leaf.l!=(int)leaf.l||leaf.t!=(int)leaf.t||leaf.r!=(int)leaf.r||leaf.b!=(int)leaf.b)return fallback;
        float cx=x+.5f,cy=y+.5f;
        float left=line.l-cx,top=line.t-cy,right=cx-line.r,bottom=cy-line.b;
        float lineDelta=Math.max(Math.max(left,top),Math.max(right,bottom));
        if(!(lineDelta>0))return fallback;
        String edge;float delta;
        if(ax){
            // Match first failed edge order of the existing square predicate.
            if(x<leaf.l){edge="LEFT";delta=leaf.l-x;}
            else if(x+1>leaf.r){edge="RIGHT";delta=x+1-leaf.r;}
            else if(y<leaf.t){edge="TOP";delta=leaf.t-y;}
            else if(y+1>leaf.b){edge="BOTTOM";delta=y+1-leaf.b;}
            else return fallback;
            if(delta>1f&&lineDelta<=1f)return fallback; // impossible for a contained line and integer leaf.
            return DomRefusal.valueOf("DOM_INLINE_COLOR_AX_"+edge+"_"+(delta<=1f?"NEAR":"FAR")+"_LINE_"+
                (lineDelta<=1f?"NEAR":"FAR")+"_"+colorTint(color));
        }
        if(!pixelSquare(leaf,x,y))return fallback;
        if(left>0)edge="LEFT";
        else if(right>0)edge="RIGHT";
        else if(top>0)edge="TOP";
        else if(bottom>0)edge="BOTTOM";
        else return fallback;
        return DomRefusal.valueOf("DOM_INLINE_COLOR_OUTSIDE_"+edge+"_"+(lineDelta<=1f?"NEAR":"FAR")+"_"+colorTint(color));
    }
    static DomRefusal inlinePixels(QaColorMarkerGeometry.Pixels pixels,QaExactMarkerGeometry.Hit hit,InlineEvidence e){
        if(pixels==null||hit==null||e==null||hit.code!=QaExactMarkerGeometry.Code.FOUND||hit.characters==null||
           hit.characters.size()<2||hit.characters.size()>32||!e.clip.exact(hit.clip)||!e.leaf.contains(e.extent,0)||
           !e.clip.contains(e.extent,0))return DomRefusal.DOM_INLINE_COLOR_ERROR;
        int sw=pixels.width(),sh=pixels.height(),l=(int)Math.ceil(hit.viewport.l),t=(int)Math.ceil(hit.viewport.t),
            r=(int)Math.floor(hit.viewport.r),b=(int)Math.floor(hit.viewport.b),w=r-l,h=b-t;
        if(sw<=0||sh<=0||sw>4096||sh>4096||(long)sw*sh>12_000_000L||l<0||t<0||r>sw||b>sh||w<40||h<40||
            (long)w*h>6_000_000L)return DomRefusal.DOM_INLINE_COLOR_LIMIT;
        int[] row=new int[w],counts=new int[hit.characters.size()];int ink=0;
        try{
            for(int y=t;y<b;y++){
                if(Thread.currentThread().isInterrupted())return DomRefusal.DOM_INLINE_COLOR_ERROR;
                pixels.row(y,l,w,row);
                for(int i=0;i<w;i++){
                    int color=row[i],x=l+i;if(!markerLike(color))continue;
                    if(++ink>8192)return DomRefusal.DOM_INLINE_COLOR_LIMIT;
                    // Actual clipping surfaces and AX leaf require the ENTIRE device pixel square.
                    if(!pixelSquare(hit.viewport,x,y)||!pixelSquare(e.clip,x,y))return DomRefusal.DOM_INLINE_COLOR_CLIP;
                    if(!pixelSquare(e.leaf,x,y))return colorRefusal(true,e.leaf,e.extent,x,y,color);
                    // Independent inline extent is a non-clipping identity witness,
                    // evaluated at the exact device pixel sample center (no expansion).
                    if(!pixelCenter(e.extent,x,y))return colorRefusal(false,e.leaf,e.extent,x,y,color);
                    if(matchingMarker(color))for(int j=0;j<counts.length;j++)
                        if(pixelSquare(hit.characters.get(j),x,y))counts[j]++;
                }
            }
        }catch(RuntimeException error){return DomRefusal.DOM_INLINE_COLOR_ERROR;}
        for(int n:counts)if(n<2)return DomRefusal.DOM_INLINE_COLOR_MISSING;
        return DomRefusal.NONE;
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
            case "\"DOM_GLYPH_ANCESTOR_BOTH\"" -> DomRefusal.DOM_GLYPH_ANCESTOR_BOTH;
            case "\"DOM_GLYPH_ANCESTOR_X\"" -> DomRefusal.DOM_GLYPH_ANCESTOR_X;
            case "\"DOM_GLYPH_ANCESTOR_Y\"" -> DomRefusal.DOM_GLYPH_ANCESTOR_Y;
            case "\"DOM_GLYPH_INVALID\"" -> DomRefusal.DOM_GLYPH_INVALID;
            case "\"DOM_GLYPH_PARAGRAPH_BOTH\"" -> DomRefusal.DOM_GLYPH_PARAGRAPH_BOTH;
            case "\"DOM_GLYPH_PARAGRAPH_BOTTOM_FAR\"" -> DomRefusal.DOM_GLYPH_PARAGRAPH_BOTTOM_FAR;
            case "\"DOM_GLYPH_PARAGRAPH_BOTTOM_NEAR\"" -> DomRefusal.DOM_GLYPH_PARAGRAPH_BOTTOM_NEAR;
            case "\"DOM_GLYPH_PARAGRAPH_TOP_FAR\"" -> DomRefusal.DOM_GLYPH_PARAGRAPH_TOP_FAR;
            case "\"DOM_GLYPH_PARAGRAPH_TOP_NEAR\"" -> DomRefusal.DOM_GLYPH_PARAGRAPH_TOP_NEAR;
            case "\"DOM_GLYPH_PARAGRAPH_X\"" -> DomRefusal.DOM_GLYPH_PARAGRAPH_X;
            case "\"DOM_GLYPH_PARAGRAPH_Y_FAR\"" -> DomRefusal.DOM_GLYPH_PARAGRAPH_Y_FAR;
            case "\"DOM_GLYPH_PARAGRAPH_Y_NEAR\"" -> DomRefusal.DOM_GLYPH_PARAGRAPH_Y_NEAR;
            case "\"DOM_GLYPH_VIEWPORT_BOTH\"" -> DomRefusal.DOM_GLYPH_VIEWPORT_BOTH;
            case "\"DOM_GLYPH_VIEWPORT_X\"" -> DomRefusal.DOM_GLYPH_VIEWPORT_X;
            case "\"DOM_GLYPH_VIEWPORT_Y\"" -> DomRefusal.DOM_GLYPH_VIEWPORT_Y;
            case "\"DOM_HIT\"" -> DomRefusal.DOM_HIT;
            case "\"DOM_INLINE_STYLE\"" -> DomRefusal.DOM_INLINE_STYLE;
            case "\"DOM_INLINE_WITNESS\"" -> DomRefusal.DOM_INLINE_WITNESS;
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
        Decoded d=decodeProof(raw,screen,leaf,axClip,count,new AtomicReference<>(DomRefusal.DOM_DECODE));
        return d==null||d.inline!=null?null:d.hit;
    }
    private static List<QaExactMarkerGeometry.Box> cssBoxes(JSONArray a,int max)throws Exception{
        if(a.length()<1||a.length()>max)throw new IllegalArgumentException();
        ArrayList<QaExactMarkerGeometry.Box> out=new ArrayList<>(a.length());
        for(int i=0;i<a.length();i++)out.add(cssBox(a.getJSONArray(i)));return out;
    }
    private static int exactInt(JSONArray a,int index)throws Exception{
        double n=number(a,index);int k=(int)n;if(n!=k)throw new IllegalArgumentException();return k;
    }
    static Decoded decodeProof(String raw,Rect screen,Rect leaf,QaExactMarkerGeometry.Box axClip,int count,AtomicReference<DomRefusal> reason){
        if(raw==null||raw.length()>8192||screen==null||leaf==null||axClip==null||count<2||count>32)return null;
        try{
            if("null".equals(raw)){reason.set(DomRefusal.DOM_SCRIPT);return null;}
            DomRefusal script=scriptRefusal(raw);if(script!=null){reason.set(script);return null;}
            JSONTokener tok=new JSONTokener(raw);Object value=tok.nextValue();if(!(value instanceof JSONArray)||tok.nextClean()!=0)return null;
            JSONArray a=(JSONArray)value;if(a.length()!=8&&a.length()!=13)return null;
            if(a.length()==13)reason.set(DomRefusal.DOM_INLINE_MAP_DECODE);
            List<QaExactMarkerGeometry.Box> glyphs=cssBoxes(a.getJSONArray(7),32);if(glyphs.size()!=count)return null;
            double iw=number(a,0),ih=number(a,1),vw=number(a,2),vh=number(a,3),dpr=number(a,4);
            QaExactMarkerGeometry.Box node=cssBox(a.getJSONArray(5)),clip=cssBox(a.getJSONArray(6));
            if(a.length()==8){
                reason.set(DomRefusal.DOM_MAPPING);
                QaExactMarkerGeometry.Hit h=mapProof(box(screen),box(leaf),axClip,iw,ih,vw,vh,dpr,node,clip,glyphs,count,reason);
                return h==null?null:new Decoded(h,null);
            }
            reason.set(DomRefusal.DOM_INLINE_MAP_DECODE);
            QaExactMarkerGeometry.Box line=cssBox(a.getJSONArray(8));List<QaExactMarkerGeometry.Box> all=cssBoxes(a.getJSONArray(9),256),nodes=cssBoxes(a.getJSONArray(10),128);
            JSONArray rawLengths=a.getJSONArray(11);if(rawLengths.length()!=nodes.size())return null;
            ArrayList<Integer> lengths=new ArrayList<>(nodes.size());for(int i=0;i<nodes.size();i++)lengths.add(exactInt(rawLengths,i));
            return mapInlineProof(box(screen),box(leaf),axClip,iw,ih,vw,vh,dpr,node,clip,glyphs,line,all,nodes,lengths,exactInt(a,12),count,reason);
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
                            reason.set(DomRefusal.DOM_DECODE);Decoded decoded=decodeProof(raw,before.screen,leaf,axClip,marker.token.length(),reason);
                            if(decoded!=null)candidate=new Sample(before,decoded);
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
