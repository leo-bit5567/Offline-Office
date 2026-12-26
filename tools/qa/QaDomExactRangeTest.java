package qa.officeshell.labqa;

import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import java.util.concurrent.atomic.AtomicReference;
import qa.officeshell.labqa.QaCharacterMarkerLocator.DomRefusal;
import qa.officeshell.labqa.QaCharacterMarkerLocator.ResultCode;
import qa.officeshell.labqa.QaCharacterMarkerLocator.Pixel;
import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.awt.image.BufferedImage;
import java.util.Base64;

/** Pure mapping/raster test. Optional host input is synthetic local screenshot
 * bytes via stdin, never written/logged/persisted by test. */
final class QaDomExactRangeTest {
    private static int assertions;
    private static void check(boolean b){assertions++;if(!b)throw new AssertionError("case "+assertions);}
    private static QaExactMarkerGeometry.Box b(float l,float t,float r,float bot){return new QaExactMarkerGeometry.Box(l,t,r,bot);}
    static QaExactMarkerGeometry.Hit map(QaExactMarkerGeometry.Box w,QaExactMarkerGeometry.Box leaf,QaExactMarkerGeometry.Box axClip,double iw,double ih,double vw,double vh,double scale,QaExactMarkerGeometry.Box node,QaExactMarkerGeometry.Box clip,List<QaExactMarkerGeometry.Box> glyphs){
        return QaDomExactRange.mapProof(w,leaf,axClip,iw,ih,vw,vh,scale,node,clip,glyphs,glyphs.size());
    }
    private static QaExactMarkerGeometry.Box read(Scanner s){return b(s.nextFloat(),s.nextFloat(),s.nextFloat(),s.nextFloat());}
    private static QaDomExactRange.Decoded inline(QaExactMarkerGeometry.Box leaf,QaExactMarkerGeometry.Box clip,
            QaExactMarkerGeometry.Box line,List<QaExactMarkerGeometry.Box> all,List<QaExactMarkerGeometry.Box> nodes,List<Integer> lengths,int at){
        var w=b(0,0,525,525);var p=b(10,20.2f,180,27.8f);
        return QaDomExactRange.mapInlineProof(w,leaf,w,200,200,200,200,2.625,p,clip,
            all.subList(0,11),line,all,nodes,lengths,at,11);
    }
    private static QaDomExactRange.Decoded inlineReason(QaExactMarkerGeometry.Box w,QaExactMarkerGeometry.Box leaf,
            QaExactMarkerGeometry.Box axClip,double iw,double ih,double vw,double vh,double scale,QaExactMarkerGeometry.Box p,
            QaExactMarkerGeometry.Box clip,QaExactMarkerGeometry.Box line,List<QaExactMarkerGeometry.Box> all,
            List<QaExactMarkerGeometry.Box> nodes,List<Integer> lengths,int at,AtomicReference<DomRefusal> why){
        return QaDomExactRange.mapInlineProof(w,leaf,axClip,iw,ih,vw,vh,scale,p,clip,
            all.subList(0,11),line,all,nodes,lengths,at,11,why);
    }
    private static void inlineMappingReasonControls(){
        int len="EDIT-ME-001: replace this sentence.".length();
        var all=new ArrayList<QaExactMarkerGeometry.Box>();for(int i=0;i<len;i++)all.add(b(12+4*i,20,16+4*i,28));
        var w=b(0,0,525,525);var p=b(10,20.2f,180,27.8f);var line=b(12,20,12+4*len,28);
        var clip=b(5,20,190,100);var leaf=b(20,40,500,100);var ns=List.of(line);var lengths=List.of(len);
        AtomicReference<DomRefusal> why=new AtomicReference<>(DomRefusal.NOT_CHECKED);
        check(inlineReason(w,leaf,w,200,200,200,200,2.625,p,clip,line,all,ns,lengths,0,why)!=null);
        check(inlineReason(w,leaf,w,200,200,200,200,2.6,p,clip,line,all,ns,lengths,0,why)==null&&why.get()==DomRefusal.DOM_INLINE_MAP_DPR);
        check(inlineReason(w,leaf,w,200,200,198,200,2.625,p,clip,line,all,ns,lengths,0,why)==null&&why.get()==DomRefusal.DOM_INLINE_MAP_CSS_VIEWPORT);
        check(inlineReason(w,leaf,w,200,200,201,200,2.625,p,clip,line,all,ns,lengths,0,why)==null&&why.get()==DomRefusal.DOM_INLINE_MAP_PHYSICAL_WIDTH);
        check(inlineReason(w,leaf,w,200,201,200,200,2.625,p,clip,line,all,ns,lengths,0,why)==null&&why.get()==DomRefusal.DOM_INLINE_MAP_HEIGHT_SOURCE_VISUAL_ONLY);
        check(inlineReason(w,leaf,w,200,200,200,200,2.625,p,b(5,20.3f,190,100),line,all,ns,lengths,0,why)==null&&why.get()==DomRefusal.DOM_INLINE_MAP_SOURCE_CLIP);
        check(inlineReason(w,leaf,w,200,200,200,200,2.625,b(14,20.2f,180,27.8f),clip,line,all,ns,lengths,0,why)==null&&why.get()==DomRefusal.DOM_INLINE_MAP_SOURCE_WIDTH);
        check(inlineReason(w,leaf,w,200,200,200,200,2.625,p,clip,line,all,ns,lengths,1,why)==null&&why.get()==DomRefusal.DOM_INLINE_MAP_INPUT);
        check(inlineReason(w,leaf,w,200,200,200,200,2.625,p,clip,line,all,ns,List.of(len-1),0,why)==null&&why.get()==DomRefusal.DOM_INLINE_MAP_UNION);
        var repeat=new ArrayList<QaExactMarkerGeometry.Box>(all);repeat.set(len-1,repeat.get(len-2));
        check(inlineReason(w,leaf,w,200,200,200,200,2.625,p,clip,line,repeat,ns,lengths,0,why)==null&&why.get()==DomRefusal.DOM_INLINE_MAP_ALL_ORDER);
        check(inlineReason(w,b(20,53,500,100),w,200,200,200,200,2.625,p,clip,line,all,ns,lengths,0,why)==null&&why.get()==DomRefusal.DOM_INLINE_AX_TOKEN_TOP_NEAR_OTHER);
        check(inlineReason(w,b(20,55,500,100),w,200,200,200,200,2.625,p,clip,line,all,ns,lengths,0,why)==null&&why.get()==DomRefusal.DOM_INLINE_AX_TOKEN_TOP_FAR_OTHER);
        check(inlineReason(w,b(20,40,150,100),w,200,200,200,200,2.625,p,clip,line,all,ns,lengths,0,why)==null&&why.get()==DomRefusal.DOM_INLINE_AX_EXTENT_RIGHT_FAR_OTHER);
        check(inlineReason(w,leaf,b(0,53,525,525),200,200,200,200,2.625,p,clip,line,all,ns,lengths,0,why)==null&&why.get()==DomRefusal.DOM_INLINE_MAP_RANGE_CLIP);
        check(inlineReason(w,leaf,b(0,0,150,525),200,200,200,200,2.625,p,clip,line,all,ns,lengths,0,why)==null&&why.get()==DomRefusal.DOM_INLINE_MAP_EXTENT_CLIP);
        check(inlineReason(w,leaf,b(0,0,0,0),200,200,200,200,2.625,p,clip,line,all,ns,lengths,0,why)==null&&why.get()==DomRefusal.DOM_INLINE_MAP_VIEWPORT_INPUT);
        check(inlineReason(w,leaf,w,200,200,200,200,2.625,b(10,24.1f,180,28.8f),clip,line,all,ns,lengths,0,why)==null&&why.get()==DomRefusal.DOM_INLINE_MAP_TOKEN_CENTER);
        // Deterministic model labels are annotations only and do not authorize an AX mismatch.
        var semantic=QaDomExactRange.modeledAxObject(p,w,2.625);
        check(semantic!=null&&semantic.valid());
        var spillBox=b(semantic.l,semantic.t-.5f,semantic.r,semantic.b);
        check(QaDomExactRange.axEdge(false,semantic,spillBox,w,p,line,2.625)==DomRefusal.DOM_INLINE_AX_TOKEN_TOP_NEAR_P_MODEL);
        var text=QaDomExactRange.modeledAxObject(line,w,2.625);
        check(QaDomExactRange.axEdge(true,text,b(text.l-2,text.t,text.r,text.b),w,p,line,2.625)==DomRefusal.DOM_INLINE_AX_EXTENT_LEFT_FAR_TEXT_MODEL);
        check(semantic.exact(b(23,52,475,73)));
        var other=b(30,40,500,100);
        for(var model:List.of(semantic,text,other)){
            String modelName=model.exact(semantic)?"P_MODEL":model.exact(text)?"TEXT_MODEL":"OTHER";
            for(boolean extent:List.of(false,true))for(String edge:List.of("LEFT","TOP","RIGHT","BOTTOM"))for(float spill:List.of(.5f,2f)){
                var range=b(model.l-(edge.equals("LEFT")?spill:0),model.t-(edge.equals("TOP")?spill:0),
                    model.r+(edge.equals("RIGHT")?spill:0),model.b+(edge.equals("BOTTOM")?spill:0));
                String expected="DOM_INLINE_AX_"+(extent?"EXTENT":"TOKEN")+"_"+edge+"_"+(spill<=1f?"NEAR":"FAR")+"_"+modelName;
                check(QaDomExactRange.axEdge(extent,model,range,w,p,line,2.625).name().equals(expected));
            }
        }
    }
    private static void heightQuantizationControls(){
        int oldRefusals=0;
        // Independent integer-rational form of the exact 21/8 density
        // double-ceiling source model over every possible physical row.
        for(int physical=1;physical<=QaMarkerProfile.HEIGHT;physical++){
            int dip=(physical*8+20)/21;
            int renderer=(dip*21+7)/8;
            double visual=(double)(renderer/2.625f);
            check(QaDomExactRange.exactAndroidHeight(physical,dip,visual,2.625));
            check(!QaDomExactRange.exactAndroidHeight(physical,dip-1,visual,2.625));
            check(!QaDomExactRange.exactAndroidHeight(physical,dip+1,visual,2.625));
            check(!QaDomExactRange.exactAndroidHeight(physical,dip,Math.nextUp(visual),2.625));
            check(!QaDomExactRange.exactAndroidHeight(physical,dip,Math.nextDown(visual),2.625));
            check(!QaDomExactRange.exactAndroidHeight(physical,dip,visual,2.6249));
            check(!QaDomExactRange.exactAndroidHeight(physical+.25f,dip,visual,2.625));
            if(Math.abs(visual*2.625-physical)>1.5||Math.abs(dip*2.625-physical)>1.5)oldRefusals++;
        }
        check(oldRefusals==1080);
        check(!QaDomExactRange.exactAndroidHeight(0,0,0,2.625));
        check(!QaDomExactRange.exactAndroidHeight(1891,721,721.14,2.625));
        check(QaDomExactRange.heightRefusal(523,200,199,2.625)==DomRefusal.DOM_INLINE_MAP_HEIGHT_SOURCE_INNER_ONLY);
        check(QaDomExactRange.heightRefusal(523,199,200,2.625)==DomRefusal.DOM_INLINE_MAP_HEIGHT_SOURCE_VISUAL_ONLY);
        check(QaDomExactRange.heightRefusal(523,201,201,2.625)==DomRefusal.DOM_INLINE_MAP_HEIGHT_BOTH_ABOVE);
        check(QaDomExactRange.heightRefusal(523,198,198,2.625)==DomRefusal.DOM_INLINE_MAP_HEIGHT_BOTH_BELOW);
        check(QaDomExactRange.heightRefusal(523,201,198,2.625)==DomRefusal.DOM_INLINE_MAP_HEIGHT_BOTH_OPPOSITE);
        int len="EDIT-ME-001: replace this sentence.".length();var all=new ArrayList<QaExactMarkerGeometry.Box>();
        for(int i=0;i<len;i++)all.add(b(12+4*i,20,16+4*i,28));
        var p=b(10,20.2f,180,27.8f);var line=b(12,20,12+4*len,28);var fullClip=b(0,0,200,200);var leaf=b(0,0,525,523);var w=leaf;
        AtomicReference<DomRefusal> why=new AtomicReference<>(DomRefusal.NOT_CHECKED);
        var proof=inlineReason(w,leaf,w,200,200,200,200,2.625,p,fullClip,line,all,List.of(line),List.of(len),0,why);
        check(proof!=null&&proof.inline!=null&&proof.hit.clip.exact(w));
        check(proof.hit.viewport.exact(w)); // Native physical rectangle not inflated to renderer height 525.
        // Old standard non-inline acceptance remains unchanged.
        check(map(w,leaf,w,200,200,200,200,2.625,line,fullClip,all.subList(0,11))==null);
        // Incorrect inner/visual values, width, inset/shrink, DPR all refuse.
        check(inlineReason(w,leaf,w,200,199,200,200,2.625,p,fullClip,line,all,List.of(line),List.of(len),0,why)==null);
        check(inlineReason(w,leaf,w,200,200,200,199,2.625,p,fullClip,line,all,List.of(line),List.of(len),0,why)==null);
        check(inlineReason(w,leaf,w,200,200,200,Math.nextDown(200d),2.625,p,fullClip,line,all,List.of(line),List.of(len),0,why)==null);
        check(inlineReason(w,leaf,w,199,200,199,200,2.625,p,fullClip,line,all,List.of(line),List.of(len),0,why)==null&&why.get()==DomRefusal.DOM_INLINE_MAP_PHYSICAL_WIDTH);
        check(inlineReason(w,leaf,w,200,200,200,200,2.6249,p,fullClip,line,all,List.of(line),List.of(len),0,why)==null);
        // New height congruence must not authorize actual glyph/clip/AX loss.
        check(inlineReason(w,b(0,53,525,523),w,200,200,200,200,2.625,p,fullClip,line,all,List.of(line),List.of(len),0,why)==null);
        check(inlineReason(w,leaf,b(0,53,525,523),200,200,200,200,2.625,p,fullClip,line,all,List.of(line),List.of(len),0,why)==null);
        var bottom=new ArrayList<QaExactMarkerGeometry.Box>();for(int i=0;i<len;i++)bottom.add(b(12+4*i,191.3f,16+4*i,199.5f));
        var bp=b(10,191.5f,180,199.25f);var bl=b(12,191.3f,12+4*len,199.5f);
        check(inlineReason(w,leaf,w,200,200,200,200,2.625,bp,fullClip,bl,bottom,List.of(bl),List.of(len),0,why)==null&&why.get()==DomRefusal.DOM_INLINE_MAP_RANGE_VIEWPORT);
        // Fractional source-model case: physical 521 -> DIP199 -> renderer523.
        var wf=b(0,0,525,521);double vf=(double)(523/2.625f);
        check(inlineReason(wf,wf,wf,200,199,200,vf,2.625,p,b(0,0,200,199),line,all,List.of(line),List.of(len),0,why)!=null);
        // Full range mapping, not just the numeric helper, across every
        // physical height with room for this exact synthetic line. Standard
        // mode must still reflect the old gate. Source alternative accepts
        // exact pair only, and every accepted Hit keeps the native physical
        // clip (renderer overshoot never expands it).
        for(int physical=80;physical<=QaMarkerProfile.HEIGHT;physical++){
            int dip=(physical*8+20)/21,renderer=(dip*21+7)/8;
            double visual=(double)(renderer/2.625f);
            var nativeFrame=b(0,0,525,physical);
            var realCssClip=b(0,0,200,(float)Math.min(dip,visual));
            var result=inlineReason(nativeFrame,nativeFrame,nativeFrame,200,dip,200,visual,2.625,p,realCssClip,line,all,List.of(line),List.of(len),0,why);
            check(result!=null&&result.hit.viewport.exact(nativeFrame)&&nativeFrame.contains(result.hit.clip,0)&&nativeFrame.contains(result.inline.extent,0));
            boolean oldWouldPass=Math.abs(visual*2.625-physical)<=1.5&&Math.abs(dip*2.625-physical)<=1.5;
            var standard=map(nativeFrame,nativeFrame,nativeFrame,200,dip,200,visual,2.625,line,realCssClip,all.subList(0,11));
            check((standard!=null)==oldWouldPass);
            if(oldWouldPass)check(QaDomExactRange.exactGeometry(standard,result.hit));
            else{
                check(inlineReason(nativeFrame,nativeFrame,nativeFrame,200,dip,200,Math.nextUp(visual),2.625,p,realCssClip,line,all,List.of(line),List.of(len),0,why)==null);
                check(inlineReason(nativeFrame,nativeFrame,nativeFrame,200,dip,200,Math.nextDown(visual),2.625,p,realCssClip,line,all,List.of(line),List.of(len),0,why)==null);
            }
        }
    }
    private static QaColorMarkerGeometry.Pixels painted(int[][] points,int color){
        return new QaColorMarkerGeometry.Pixels(){
            public int width(){return 525;}public int height(){return 525;}
            public void row(int y,int x,int n,int[] out){
                java.util.Arrays.fill(out,0,n,0xffffffff);
                for(int[] p:points)if(p[1]==y&&p[0]>=x&&p[0]<x+n)out[p[0]-x]=color;
            }
        };
    }
    private static void inlineControls(){
        int length="EDIT-ME-001: replace this sentence.".length();var all=new ArrayList<QaExactMarkerGeometry.Box>();
        for(int i=0;i<length;i++)all.add(b(12+4*i,20,16+4*i,28));
        var line=b(12,20,12+4*length,28);
        var leaf=b(20,40,500,100);var clip=b(5,20,190,100);
        var proof=inline(leaf,clip,line,all,List.of(line),List.of(length),0);check(proof!=null&&proof.inline!=null);
        check(proof.inline.same(proof.inline));
        check(QaDomExactRange.windowRange(proof.hit,proof.inline).exact(proof.inline.extent));
        check(QaDomExactRange.windowRange(proof.hit,null).exact(proof.hit.range));
        check(inline(b(20,53,500,100),clip,line,all,List.of(line),List.of(length),0)==null);
        check(inline(leaf,b(5,20.3f,190,100),line,all,List.of(line),List.of(length),0)==null);
        check(inline(leaf,clip,b(12,20,12+4*length,29),all,List.of(line),List.of(length),0)==null);
        check(inline(leaf,clip,line,all,List.of(line),List.of(length-1),0)==null);
        check(inline(leaf,clip,line,all,List.of(line),List.of(length),1)==null);
        var repeated=new ArrayList<QaExactMarkerGeometry.Box>(all);repeated.set(1,repeated.get(0));
        check(inline(leaf,clip,line,repeated,List.of(line),List.of(length),0)==null);
        var misplaced=new ArrayList<QaExactMarkerGeometry.Box>(all);misplaced.set(length-1,b(150,19,154,27));
        check(inline(leaf,clip,line,misplaced,List.of(line),List.of(length),0)==null);
        var suffixDuplicate=new ArrayList<QaExactMarkerGeometry.Box>(all);suffixDuplicate.set(length-1,suffixDuplicate.get(length-2));
        check(inline(leaf,clip,line,suffixDuplicate,List.of(line),List.of(length),0)==null);
        check(!QaDomExactRange.matchingMarker(0xfffffeff)); // faint near-white chroma alone cannot corroborate.
        var altered=new ArrayList<QaExactMarkerGeometry.Box>(all);altered.set(length-1,b(12+4*(length-1),20,12+4*length-.1f,28));
        var stale=inline(leaf,clip,line,altered,List.of(line),List.of(length),0);check(stale!=null&&!stale.inline.same(proof.inline));
        int[][] points=new int[22][2];int i=0;
        for(var g:proof.hit.characters){int x=(int)Math.ceil(g.l)+2,y=(int)Math.ceil(g.t)+3;points[i++]=new int[]{x,y};points[i++]=new int[]{x+1,y};}
        check(QaDomExactRange.inlinePixels(painted(points,0xffd000a0),proof.hit,proof.inline)==DomRefusal.NONE);
        check(QaDomExactRange.inlinePixels(painted(new int[0][0],0xffd000a0),proof.hit,proof.inline)==DomRefusal.DOM_INLINE_COLOR_MISSING);
        check(QaDomExactRange.inlinePixels(painted(points,0xff9020f0),proof.hit,proof.inline)==DomRefusal.DOM_INLINE_COLOR_MISSING);
        int[][] outside=java.util.Arrays.copyOf(points,23);
        outside[22]=new int[]{(int)Math.floor(proof.inline.extent.l)-2,60};
        check(QaDomExactRange.inlinePixels(painted(outside,0xffd000a0),proof.hit,proof.inline)==DomRefusal.DOM_INLINE_COLOR_OUTSIDE_LEFT_FAR_MATCH);
        int[][] crossing=java.util.Arrays.copyOf(points,23);
        crossing[22]=new int[]{40,52}; // center within line but full square crosses true clip at 52.5.
        check(QaDomExactRange.pixelCenter(proof.inline.extent,40,52)&&!QaDomExactRange.pixelSquare(proof.inline.clip,40,52));
        check(QaDomExactRange.inlinePixels(painted(crossing,0xffd000a0),proof.hit,proof.inline)==DomRefusal.DOM_INLINE_COLOR_CLIP);
        int[][] beyondLeaf=java.util.Arrays.copyOf(points,23);beyondLeaf[22]=new int[]{19,60};
        check(QaDomExactRange.inlinePixels(painted(beyondLeaf,0xffd000a0),proof.hit,proof.inline)==DomRefusal.DOM_INLINE_COLOR_AX_LEFT_NEAR_LINE_FAR_MATCH);
        // Non-clipping identity extent: center membership is exact, never expansion.
        check(QaDomExactRange.pixelCenter(b(1.5f,1.5f,2.5f,2.5f),1,1));
        check(!QaDomExactRange.pixelCenter(b(1.51f,1.5f,2.5f,2.5f),1,1));
        check(!QaDomExactRange.pixelSquare(b(1.5f,1.5f,2.5f,2.5f),1,1));
    }
    private static void colorRefusalControls(){
        // Synthetic integer leaf; exact pixel centers, no Android geometry.
        var leaf=b(10,10,30,30);
        var line=b(10,10,30,30);
        var inner=b(12,12,28,28);
        var fringe=b(10.75f,10.75f,29.25f,29.25f);
        String[] edges={"LEFT","RIGHT","TOP","BOTTOM"};
        int[] colors={0xffd000a0,0xfffefafd,0xffe030c0};
        // Known pale white composite: alpha=0.02, g=250, r=254,b=253.
        String[] tints={"MATCH","PALE_MODEL","OTHER"};
        int[][] near={{9,20},{30,20},{20,9},{20,30}};
        int[][] far={{8,20},{31,20},{20,8},{20,31}};
        int[][] justOutside={{10,20},{29,20},{20,10},{20,29}};
        int[][] farOutside={{10,20},{29,20},{20,10},{20,29}};
        java.util.Set<DomRefusal> covered=new java.util.HashSet<>();
        for(int i=0;i<4;i++)for(int j=0;j<3;j++){
            var nearNear=QaDomExactRange.colorRefusal(true,leaf,line,near[i][0],near[i][1],colors[j]);
            var nearFar=QaDomExactRange.colorRefusal(true,leaf,inner,near[i][0],near[i][1],colors[j]);
            var farFar=QaDomExactRange.colorRefusal(true,leaf,line,far[i][0],far[i][1],colors[j]);
            var lineNear=QaDomExactRange.colorRefusal(false,leaf,fringe,justOutside[i][0],justOutside[i][1],colors[j]);
            var lineFar=QaDomExactRange.colorRefusal(false,leaf,inner,farOutside[i][0],farOutside[i][1],colors[j]);
            check(nearNear.name().equals("DOM_INLINE_COLOR_AX_"+edges[i]+"_NEAR_LINE_NEAR_"+tints[j]));
            check(nearFar.name().equals("DOM_INLINE_COLOR_AX_"+edges[i]+"_NEAR_LINE_FAR_"+tints[j]));
            check(farFar.name().equals("DOM_INLINE_COLOR_AX_"+edges[i]+"_FAR_LINE_FAR_"+tints[j]));
            check(lineNear.name().equals("DOM_INLINE_COLOR_OUTSIDE_"+edges[i]+"_NEAR_"+tints[j]));
            check(lineFar.name().equals("DOM_INLINE_COLOR_OUTSIDE_"+edges[i]+"_FAR_"+tints[j]));
            covered.addAll(List.of(nearNear,nearFar,farFar,lineNear,lineFar));
        }
        check(covered.size()==60);
        check(QaDomExactRange.colorRefusal(true,leaf,line,9,8,colors[0])==DomRefusal.DOM_INLINE_COLOR_AX_LEFT_NEAR_LINE_FAR_MATCH);
        check(QaDomExactRange.colorRefusal(false,leaf,inner,10,10,colors[0])==DomRefusal.DOM_INLINE_COLOR_OUTSIDE_LEFT_FAR_MATCH);
        check(QaDomExactRange.colorRefusal(true,b(10.25f,10,30,30),inner,9,20,colors[0])==DomRefusal.DOM_INLINE_COLOR_AX);
        check(QaDomExactRange.colorRefusal(false,leaf,inner,20,20,colors[0])==DomRefusal.DOM_INLINE_COLOR_OUTSIDE);
        check(QaDomExactRange.colorRefusal(true,leaf,line,9,20,0xffffffff)==DomRefusal.DOM_INLINE_COLOR_AX);
        // Integer AX containment theorem over exact fractional line variants:
        // every center inside a contained line has the full pixel square in
        // the integer leaf. Boundary center inclusion remains unchanged.
        for(float inset:new float[]{0,.25f,.5f,.75f,1,1.5f,3}){
            var e=b(10+inset,10+inset,30-inset,30-inset);
            for(int y=8;y<=31;y++)for(int x=8;x<=31;x++){
                if(QaDomExactRange.pixelCenter(e,x,y))check(QaDomExactRange.pixelSquare(leaf,x,y));
                if(!QaDomExactRange.pixelSquare(leaf,x,y)){
                    check(!QaDomExactRange.pixelCenter(e,x,y));
                    check(QaDomExactRange.colorRefusal(true,leaf,e,x,y,colors[0])!=DomRefusal.NONE);
                }
            }
        }
    }
    public static void main(String[] args)throws Exception{
        if(args.length==1&&args[0].equals("host")){
            try(Scanner s=new Scanner(System.in)){
                double iw=s.nextDouble(),ih=s.nextDouble(),vw=s.nextDouble(),vh=s.nextDouble(),density=s.nextDouble();
                QaExactMarkerGeometry.Box node=read(s),clip=read(s);
                String token=s.next();ArrayList<QaExactMarkerGeometry.Box> glyphs=new ArrayList<>();
                for(int i=0;i<token.length();i++)glyphs.add(read(s));
                BufferedImage image=ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(s.next())));
                check(image!=null);QaExactMarkerGeometry.Box viewport=b(0,0,image.getWidth(),image.getHeight());
                QaExactMarkerGeometry.Box leaf=b((float)Math.floor(node.l*density),(float)Math.floor(node.t*density),(float)Math.ceil(node.r*density),(float)Math.ceil(node.b*density));
                QaExactMarkerGeometry.Hit hit=map(viewport,leaf,viewport,iw,ih,vw,vh,density,node,clip,glyphs);
                check(hit!=null);
                QaMarkerPixelEvidence.Pixels pixels=new QaMarkerPixelEvidence.Pixels(){public int width(){return image.getWidth();}public int height(){return image.getHeight();}public int argb(int x,int y){return image.getRGB(x,y);}};
                check(QaMarkerPixelEvidence.check(pixels,hit,token)==QaMarkerPixelEvidence.Code.CORROBORATED);
                QaMarkerPixelEvidence.Pixels blank=new QaMarkerPixelEvidence.Pixels(){public int width(){return image.getWidth();}public int height(){return image.getHeight();}public int argb(int x,int y){return 0xffffffff;}};
                check(QaMarkerPixelEvidence.check(blank,hit,token)!=QaMarkerPixelEvidence.Code.CORROBORATED);
            }
        }else{
            inlineControls();
            colorRefusalControls();
            inlineMappingReasonControls();
            heightQuantizationControls();
            // 100x100 CSS maps to 263x263 physical pixels at calibrated density.
            QaExactMarkerGeometry.Box w=b(5,9,268,272),leaf=b(20,25,200,90),node=b(5,6,75,31),clip=b(0,0,100,100);
            List<QaExactMarkerGeometry.Box> chars=List.of(b(10,10,14,18),b(15,10,19,18),b(20,10,24,18));
            var h=map(w,leaf,w,100,100,100,100,2.625,node,clip,chars);check(h!=null);
            check(h.x==50&&h.y==46);
            check(QaDomExactRange.scriptRefusal("\"DOM_GLYPH_CLIPPED\"")==DomRefusal.DOM_GLYPH_CLIPPED);
            check(QaDomExactRange.scriptRefusal("\"DOM_GLYPH_ANCESTOR_BOTH\"")==DomRefusal.DOM_GLYPH_ANCESTOR_BOTH);
            check(QaDomExactRange.scriptRefusal("\"DOM_GLYPH_ANCESTOR_X\"")==DomRefusal.DOM_GLYPH_ANCESTOR_X);
            check(QaDomExactRange.scriptRefusal("\"DOM_GLYPH_ANCESTOR_Y\"")==DomRefusal.DOM_GLYPH_ANCESTOR_Y);
            check(QaDomExactRange.scriptRefusal("\"DOM_GLYPH_INVALID\"")==DomRefusal.DOM_GLYPH_INVALID);
            check(QaDomExactRange.scriptRefusal("\"DOM_GLYPH_PARAGRAPH_BOTH\"")==DomRefusal.DOM_GLYPH_PARAGRAPH_BOTH);
            check(QaDomExactRange.scriptRefusal("\"DOM_GLYPH_PARAGRAPH_BOTTOM_FAR\"")==DomRefusal.DOM_GLYPH_PARAGRAPH_BOTTOM_FAR);
            check(QaDomExactRange.scriptRefusal("\"DOM_GLYPH_PARAGRAPH_BOTTOM_NEAR\"")==DomRefusal.DOM_GLYPH_PARAGRAPH_BOTTOM_NEAR);
            check(QaDomExactRange.scriptRefusal("\"DOM_GLYPH_PARAGRAPH_TOP_FAR\"")==DomRefusal.DOM_GLYPH_PARAGRAPH_TOP_FAR);
            check(QaDomExactRange.scriptRefusal("\"DOM_GLYPH_PARAGRAPH_TOP_NEAR\"")==DomRefusal.DOM_GLYPH_PARAGRAPH_TOP_NEAR);
            check(QaDomExactRange.scriptRefusal("\"DOM_GLYPH_PARAGRAPH_X\"")==DomRefusal.DOM_GLYPH_PARAGRAPH_X);
            check(QaDomExactRange.scriptRefusal("\"DOM_GLYPH_PARAGRAPH_Y_FAR\"")==DomRefusal.DOM_GLYPH_PARAGRAPH_Y_FAR);
            check(QaDomExactRange.scriptRefusal("\"DOM_GLYPH_PARAGRAPH_Y_NEAR\"")==DomRefusal.DOM_GLYPH_PARAGRAPH_Y_NEAR);
            check(QaDomExactRange.scriptRefusal("\"DOM_GLYPH_VIEWPORT_BOTH\"")==DomRefusal.DOM_GLYPH_VIEWPORT_BOTH);
            check(QaDomExactRange.scriptRefusal("\"DOM_GLYPH_VIEWPORT_X\"")==DomRefusal.DOM_GLYPH_VIEWPORT_X);
            check(QaDomExactRange.scriptRefusal("\"DOM_GLYPH_VIEWPORT_Y\"")==DomRefusal.DOM_GLYPH_VIEWPORT_Y);
            check(QaDomExactRange.scriptRefusal("\"DOM_HIT\"")==DomRefusal.DOM_HIT);
            check(QaDomExactRange.scriptRefusal("\"NATIVE_GLOBAL_FRAME\"")==null);
            check(QaDomExactRange.scriptRefusal("\"DOM_HIT private\"")==null);
            check(QaDomExactRange.scriptRefusal("\"NONE\"")==null);
            check(QaDomExactRange.scriptRefusal("null")==null);
            check(QaCharacterMarkerLocator.domPixelReason(ResultCode.WINDOW_OCCLUDED,Pixel.NOT_CHECKED,DomRefusal.PIXELS_FIRST)==DomRefusal.PIXEL_WINDOW_OCCLUDED);
            check(QaCharacterMarkerLocator.domPixelReason(ResultCode.PIXEL_NOT_CORROBORATED,Pixel.NO_GLYPH_LIKE_INK,DomRefusal.PIXELS_SECOND)==DomRefusal.PIXEL_NO_GLYPH_LIKE_INK);
            check(QaCharacterMarkerLocator.domPixelReason(ResultCode.FOUND,Pixel.CORROBORATED,DomRefusal.PIXELS_FIRST)==DomRefusal.PIXELS_FIRST);
            check(QaCharacterMarkerLocator.domPixelReason(ResultCode.PIXEL_NOT_CORROBORATED,Pixel.NOT_CHECKED,DomRefusal.PIXELS_SECOND)==DomRefusal.PIXELS_SECOND);
            AtomicReference<DomRefusal> why=new AtomicReference<>(DomRefusal.NOT_CHECKED);
            check(QaDomExactRange.mapProof(w,leaf,w,101,100,100,100,2.625,node,clip,chars,3,why)==null&&why.get()==DomRefusal.DOM_VIEWPORT_MAPPING);
            check(QaDomExactRange.mapProof(w,leaf,w,100,100,100,100,2.625,node,b(120,0,140,100),chars,3,why)==null&&why.get()==DomRefusal.DOM_CLIP_MAPPING);
            check(QaDomExactRange.mapProof(w,leaf,w,100,100,100,100,2.625,node,clip,List.of(chars.get(0),chars.get(0),chars.get(2)),3,why)==null&&why.get()==DomRefusal.DOM_GLYPH_MAPPING);
            check(map(w,leaf,w,100,100,100,100,1,node,clip,chars)==null);
            check(map(w,leaf,w,100,100,100,100,Double.NaN,node,clip,chars)==null);
            check(map(w,leaf,w,101,100,100,100,2.625,node,clip,chars)==null);
            check(map(w,leaf,w,100,100,98,100,2.625,node,clip,chars)==null);
            check(map(w,leaf,w,100,100,100,100,2.625,node,b(12,0,100,100),chars)==null);
            check(map(w,leaf,b(40,0,268,272),100,100,100,100,2.625,node,clip,chars)==null);
            check(map(w,b(50,25,200,90),w,100,100,100,100,2.625,node,clip,chars)==null);
            check(map(w,leaf,w,100,100,100,100,2.625,node,clip,List.of(chars.get(0),chars.get(0),chars.get(2)))==null);
            check(map(w,leaf,w,100,100,100,100,2.625,node,clip,List.of(chars.get(0),b(15,20,19,28),chars.get(2)))==null);
            check(map(w,leaf,w,100,100,100,100,2.625,node,clip,List.of(chars.get(0),b(Float.NaN,10,19,18),chars.get(2)))==null);
            var shifted=map(w,leaf,w,100,100,100,100,2.625,node,clip,List.of(b(12,10,16,18),b(17,10,21,18),b(22,10,26,18)));
            check(shifted!=null&&QaExactMarkerGeometry.stable(h,shifted).code!=QaExactMarkerGeometry.Code.FOUND);
            check(QaExactMarkerGeometry.stable(h,h).code==QaExactMarkerGeometry.Code.FOUND);
            check(QaDomExactRange.exactGeometry(h,h));
            check(!QaDomExactRange.exactGeometry(h,shifted));
            var tiny=map(w,leaf,w,100,100,100,100,2.625,node,clip,List.of(b(10.1f,10,14.1f,18),b(15.1f,10,19.1f,18),b(20.1f,10,24.1f,18)));
            check(tiny!=null&&QaExactMarkerGeometry.stable(h,tiny).code==QaExactMarkerGeometry.Code.FOUND&&!QaDomExactRange.exactGeometry(h,tiny));
        }
        System.out.println("QA strict DOM mapping/raster assertions: "+assertions);
    }
}
