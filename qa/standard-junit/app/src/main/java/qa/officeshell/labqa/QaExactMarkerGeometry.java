package qa.officeshell.labqa;

import java.util.List;
import java.util.ArrayList;
import java.util.Collections;

/** Pure, conservative geometry for the two fixed ASCII LTR synthetic document tokens.
 * Character rectangles are evidence of an accessible range, not a raster/OCR proof. */
final class QaExactMarkerGeometry {
    enum Code { FOUND, NO_TEXT, DUPLICATE_TEXT, TEXT_LIMIT, NO_CHARACTER_DATA, INVALID_RECT, OUTSIDE_VISIBLE_BOUNDS, AGGREGATE_FALLBACK, NON_LINEAR, AMBIGUOUS, STALE }
    static final int MAX_TEXT=4096;
    static final class Box {
        final float l,t,r,b;
        Box(float l,float t,float r,float b){this.l=l;this.t=t;this.r=r;this.b=b;}
        boolean valid(){return Float.isFinite(l)&&Float.isFinite(t)&&Float.isFinite(r)&&Float.isFinite(b)&&r>l&&b>t;}
        float width(){return r-l;}float height(){return b-t;}float area(){return width()*height();}
        float cx(){return (l+r)*.5f;}float cy(){return (t+b)*.5f;}
        boolean contains(Box x,float pad){return x.l>=l+pad&&x.t>=t+pad&&x.r<=r-pad&&x.b<=b-pad;}
        Box union(Box x){return new Box(Math.min(l,x.l),Math.min(t,x.t),Math.max(r,x.r),Math.max(b,x.b));}
        Box intersection(Box x){return new Box(Math.max(l,x.l),Math.max(t,x.t),Math.min(r,x.r),Math.min(b,x.b));}
        boolean exact(Box x){return x!=null&&l==x.l&&t==x.t&&r==x.r&&b==x.b;}
    }
    static final class Hit {
        final Code code;final Box viewport,clip,range;final List<Box> characters;final int x,y;
        Hit(Code code,Box viewport,Box clip,Box range,List<Box> characters,int x,int y){this.code=code;this.viewport=viewport;this.clip=clip;this.range=range;this.characters=characters==null?null:Collections.unmodifiableList(new ArrayList<>(characters));this.x=x;this.y=y;}
        static Hit fail(Code code){return new Hit(code,null,null,null,null,-1,-1);}
    }
    /** UTF-16 indices, as required by Android getText()/refreshWithExtraData. Fixed markers only. */
    static int uniqueIndex(String text,String token){
        if(text==null||token==null||token.isEmpty())return -1;
        if(text.length()>MAX_TEXT)return -3;
        int i=text.indexOf(token);if(i<0)return -1;
        return text.indexOf(token,i+1)>=0?-2:i;
    }
    static Hit range(Box viewport,Box node,List<Box> chars,int count){return range(viewport,viewport,node,chars,count);}
    static Hit range(Box viewport,Box ancestorClip,Box node,List<Box> chars,int count){
        if(viewport==null||ancestorClip==null||node==null||!viewport.valid()||!ancestorClip.valid()||!node.valid())return Hit.fail(Code.INVALID_RECT);
        if(chars==null||chars.size()!=count||count<2||count>32)return Hit.fail(Code.NO_CHARACTER_DATA);
        Box total=null,prev=null;
        for(Box g:chars){
            // Android may report null for offscreen chars. Reject edge-clipped boxes as well.
            if(g==null||!g.valid()||g.width()<1f||g.height()<2f)return Hit.fail(Code.INVALID_RECT);
            if(!viewport.contains(g,1f)||!ancestorClip.contains(g,0f)||!node.contains(g,0f))return Hit.fail(Code.OUTSIDE_VISIBLE_BOUNDS);
            // Chromium124 substitutes object bounds for any unavailable char range. Never tap those.
            if(g.exact(node)||g.width()>=.8f*node.width()||g.area()>=.7f*node.area()||g.width()>3f*g.height())return Hit.fail(Code.AGGREGATE_FALLBACK);
            if(prev!=null){
                float minH=Math.min(prev.height(),g.height()),maxH=Math.max(prev.height(),g.height());
                float overlap=Math.min(prev.b,g.b)-Math.max(prev.t,g.t);
                float gap=g.l-prev.r;
                // Fixed marker text is Latin LTR, single line. Reject equal/reversed/overlapping broad boxes.
                if(g.exact(prev)||g.cx()<=prev.cx()||g.l<prev.l||overlap<.6f*minH||Math.abs(g.cy()-prev.cy())>.5f*maxH||gap<-.5f*Math.min(prev.width(),g.width())||gap>1.5f*maxH)return Hit.fail(Code.NON_LINEAR);
            }
            total=total==null?g:total.union(g);prev=g;
        }
        if(total==null||total.width()<count||!viewport.contains(total,1f))return Hit.fail(Code.INVALID_RECT);
        Box glyph=chars.get(count/2);int x=Math.round(glyph.cx()),y=Math.round(glyph.cy());
        if(x<=glyph.l||x>=glyph.r||y<=glyph.t||y>=glyph.b)return Hit.fail(Code.INVALID_RECT);
        return new Hit(Code.FOUND,viewport,ancestorClip,total,chars,x,y);
    }
    private static float overlap(Box a,Box b){Box i=a.intersection(b);return i.valid()?i.area()/(a.area()+b.area()-i.area()):0;}
    static boolean sameVisualRange(Hit a,Hit b){
        return a!=null&&b!=null&&a.code==Code.FOUND&&b.code==Code.FOUND&&a.viewport.exact(b.viewport)&&overlap(a.range,b.range)>=.65f&&Math.abs(a.x-b.x)<=Math.max(a.range.height(),b.range.height())&&Math.abs(a.y-b.y)<=Math.max(a.range.height(),b.range.height());
    }
    /** Parent and leaf may expose the same exact character geometry. Conflicting matches never select one. */
    static Hit unique(List<Hit> candidates){
        Hit first=null;
        for(Hit h:candidates){if(h.code!=Code.FOUND)continue;if(first==null)first=h;else if(!sameVisualRange(first,h))return Hit.fail(Code.AMBIGUOUS);}
        return first==null?Hit.fail(Code.NO_CHARACTER_DATA):first;
    }
    /** Two fresh scans of same viewport and essentially same exact character range, not stale coordinates. */
    static Hit stable(Hit a,Hit b){
        if(!sameVisualRange(a,b)||!a.clip.exact(b.clip)||overlap(a.range,b.range)<.8f||Math.abs(a.x-b.x)>2||Math.abs(a.y-b.y)>2||a.characters.size()!=b.characters.size())return Hit.fail(Code.STALE);
        for(int i=0;i<a.characters.size();i++){Box x=a.characters.get(i),y=b.characters.get(i);if(Math.abs(x.l-y.l)>2||Math.abs(x.t-y.t)>2||Math.abs(x.r-y.r)>2||Math.abs(x.b-y.b)>2)return Hit.fail(Code.STALE);}
        return b;
    }
}
