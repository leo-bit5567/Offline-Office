package qa.officeshell.labqa;

import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Pure geometry policy for only the exact synthetic EPUB's ordered, owned markers.
 * No scroll, pixel, click or save acceptance is conferred by this policy. */
final class EpubImageRevealPolicy {
    enum Marker { CHAPTER, HEADING, EDIT, ARABIC, IMAGE, CAPTION, INSTRUCTION, ACTION }
    enum Move { DOWN, UP }
    record Box(int left,int top,int right,int bottom) {
        boolean valid(){return left>=0&&top>=0&&right>left&&bottom>top&&right<=100000&&bottom<=100000;}
        int width(){return right-left;} int height(){return bottom-top;}
        boolean within(Box o){return valid()&&o!=null&&o.valid()&&left>=o.left&&top>=o.top&&right<=o.right&&bottom<=o.bottom;}
        boolean interior(Box o){return within(o)&&left>o.left&&right<o.right&&top>o.top&&bottom<o.bottom;}
    }
    static boolean valid(Box viewport,Map<Marker,Box> markers){
        if(viewport==null||!viewport.valid()||markers==null||markers.isEmpty()||markers.size()>Marker.values().length)return false;
        Box previous=null;
        for(Marker key:Marker.values()){
            if(!markers.containsKey(key))continue;
            Box b=markers.get(key);
            if(b==null||!b.within(viewport)||previous!=null&&previous.bottom>b.top)return false;
            previous=b;
        }
        for(Marker key:markers.keySet())if(key==null)return false;
        return true;
    }
    private static Move edge(Box b,Box viewport){
        if(b==null||!b.within(viewport)||b.left<=viewport.left||b.right>=viewport.right)return null;
        boolean top=b.top==viewport.top,bottom=b.bottom==viewport.bottom;
        return top==bottom?null:top?Move.UP:Move.DOWN;
    }
    /** An absent image can be sought only from its observed order. A
     * vertically shortened, exact edge-touching image gives directional
     * evidence only, never full-image evidence. A wrong interior ratio
     * (or width/height evidence inconsistent with vertical clipping) refuses. */
    static Move direction(Box viewport,Map<Marker,Box> markers,boolean paired){
        if(!valid(viewport,markers))return null;
        Box image=markers.get(Marker.IMAGE),action=markers.get(Marker.ACTION);
        if(image==null){
            boolean above=false,below=false;
            for(Marker key:markers.keySet()){above|=key.ordinal()<Marker.IMAGE.ordinal();below|=key.ordinal()>Marker.IMAGE.ordinal();}
            return above==below?null:above?Move.DOWN:Move.UP;
        }
        boolean full=EpubImagePixelPolicy.full(image.width(),image.height());
        if(!full){
            Move direction=edge(image,viewport);
            if(direction==null||image.width()<180||image.width()*480L-image.height()*800L<=800L*4)return null;
            // For the paired case opposite edge demands cannot be resolved
            // by guessing which one to reveal first or by reversing.
            if(paired&&action!=null&&edge(action,viewport)!=null&&edge(action,viewport)!=direction)return null;
            return direction;
        }
        if(!paired)return null; // Existing image gate, not a new scroll, must certify a full image.
        if(action==null){
            // Exact image is before the action in this fixed chapter. Only
            // scroll toward the missing action when room exists above image.
            return image.top>viewport.top&&image.bottom<viewport.bottom?Move.DOWN:null;
        }
        // Both present but not accepted by the strict existing pairing gate.
        // Only a bottom-edge action gives a directed reveal; never repair
        // an interior wrong label, ordering, action state or geometry by scroll.
        return edge(action,viewport)==Move.DOWN&&image.top>viewport.top&&image.bottom<viewport.bottom?Move.DOWN:null;
    }
    private static boolean horizontalInterior(Box b,Box viewport){
        return b.within(viewport)&&b.left>viewport.left&&b.right<viewport.right;
    }
    private static boolean bothVerticalEdges(Box b,Box viewport){return b.top==viewport.top&&b.bottom==viewport.bottom;}
    /** Edge projections may only REFUTE, never establish, displacement.
     * Their unclipped edge(s) must be consistent with movement already
     * proved by other fully interior common markers. */
    private static final long UNBOUNDED=Long.MAX_VALUE/4;
    private static boolean compatibleClip(Box a,Box b,Box viewport,int delta){
        // Let T,B be the underlying pre-scroll physical top and bottom.
        // Interior observed edge gives an exact value; an edge on a
        // viewport boundary only gives a one-sided inequality. Translate
        // post constraints back by the independently proved delta.
        long tLo=-UNBOUNDED,tHi=UNBOUNDED,bLo=-UNBOUNDED,bHi=UNBOUNDED;
        long postTop=(long)b.top-delta,postBottom=(long)b.bottom-delta;
        if(a.top>viewport.top){tLo=a.top;tHi=a.top;}else tHi=viewport.top;
        if(b.top>viewport.top){tLo=Math.max(tLo,postTop);tHi=Math.min(tHi,postTop);}
        else tHi=Math.min(tHi,(long)viewport.top-delta);
        if(a.bottom<viewport.bottom){bLo=a.bottom;bHi=a.bottom;}else bLo=viewport.bottom;
        if(b.bottom<viewport.bottom){bLo=Math.max(bLo,postBottom);bHi=Math.min(bHi,postBottom);}
        else bLo=Math.max(bLo,(long)viewport.bottom-delta);
        // Both interval intersections must contain a physically ordered
        // positive-height underlying rectangle. No clipped edge supplies delta.
        return tLo<=tHi&&bLo<=bHi&&tLo<bHi;
    }
    /** Ignore the UiAutomator event boolean. Every common exact marker,
     * even one clipped at the viewport edge, must retain source
     * identity/attributes. Derive signed displacement ONLY from one or
     * more persistent fully interior markers and require all such markers
     * to agree. Clipped projections cannot authorize a further move. */
    static boolean progressed(Box viewport,Map<Marker,Box> before,Map<Marker,Box> after,
                              Set<Marker> sameSources,Move move,boolean ignoredEventResult){
        if(move==null||sameSources==null||!valid(viewport,before)||!valid(viewport,after))return false;
        Integer delta=null;int common=0;
        for(Marker key:Marker.values()){
            Box a=before.get(key),b=after.get(key);
            if(a==null||b==null)continue;
            common++;
            if(!sameSources.contains(key)||!horizontalInterior(a,viewport)||!horizontalInterior(b,viewport)||
                    a.left!=b.left||a.right!=b.right||bothVerticalEdges(a,viewport)||bothVerticalEdges(b,viewport))return false;
            if(!a.interior(viewport)||!b.interior(viewport))continue;
            if(a.height()!=b.height())return false;
            int dy=b.top-a.top;
            if(b.bottom-a.bottom!=dy||move==Move.DOWN&&dy>-2||move==Move.UP&&dy<2||delta!=null&&dy!=delta)return false;
            delta=dy;
        }
        if(delta==null||sameSources.size()!=common)return false;
        for(Marker key:Marker.values()){
            Box a=before.get(key),b=after.get(key);
            if(a!=null&&b!=null&&(!a.interior(viewport)||!b.interior(viewport))&&!compatibleClip(a,b,viewport,delta))return false;
        }
        return true;
    }
    private static <T> T requiredBinding(Supplier<T> bind){
        T current=bind.get();if(current==null)throw new AssertionError("EPUB_IMAGE_GATE");return current;
    }
    // Actual caller supplies the strict fresh identity/scope binding. A
    // failed prebinding cannot invoke the screenshot/click, and a changed
    // post-screenshot binding cannot certify that screenshot.
    static <T> void boundScreenshot(Supplier<T> bind,Consumer<T> screenshot){
        screenshot.accept(requiredBinding(bind));requiredBinding(bind);
    }
    static <T> void boundClick(Supplier<T> bind,Consumer<T> click){
        click.accept(requiredBinding(bind)); // one deliberate action, no replay
    }
}
