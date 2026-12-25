package qa.officeshell.labqa;

/** Test-only finite viewport observations. Rectangles remain memory-only and never authorize input. */
final class QaViewportEvidence {
    enum Size { NOT_CHECKED, INVALID, ONE_PIXEL, LT_EIGHTH, EIGHTH_TO_QUARTER, QUARTER_TO_THIRD,
        THIRD_TO_HALF, HALF_TO_THREE_QUARTERS, THREE_QUARTERS_TO_FULL, FULL, OVERSIZE }
    enum Relation { NOT_CHECKED, INVALID, INSIDE, ABOVE, BELOW, LEFT, RIGHT, OUTSIDE_DIAGONAL,
        PARTIAL_X, PARTIAL_Y, PARTIAL_BOTH, INSIDE_Y }
    enum Edge { NOT_CHECKED, ABOVE, INSIDE, BELOW }
    enum Unclip { NOT_CHECKED, ABSENT, VERTICAL_TOP, VERTICAL_BOTTOM, VERTICAL_BOTH, FULL, MALFORMED }
    enum ScrollClip { NOT_CHECKED, WEBVIEW_ONLY, NARROWER, BLOCKED, INVALID }
    enum Change { NOT_CHECKED, SAME, CHANGED }
    enum Identity { NOT_CHECKED, SAME, CHANGED }
    enum Status { COMPLETE, NO_ROOT, WRONG_WINDOW, NO_WEBVIEW, MULTIPLE_WEBVIEWS, LIMIT,
        TARGET_UNAVAILABLE, TIMEOUT, MODE_UNAVAILABLE, RESTORE_FAILED, ERROR }
    enum Raster { NOT_CHECKED, NO_COLOR, STRICT_SHAPE_FOUND, EDGE, MULTIPLE_ROWS, SHAPE, PIXEL_LIMIT,
        BAD_VIEWPORT, PROFILE_MISMATCH, WINDOW_OCCLUDED, SCREENSHOT_UNAVAILABLE, STALE, ERROR }
    enum Presence { NOT_CHECKED, NONE, COLOR_CANDIDATE, AMBIGUOUS_COLOR, LIMIT }
    static final class Box {
        final int l,t,r,b;
        Box(int l,int t,int r,int b){this.l=l;this.t=t;this.r=r;this.b=b;}
        long w(){return (long)r-l;}long h(){return (long)b-t;}
        boolean valid(){return bounded(l)&&bounded(t)&&bounded(r)&&bounded(b)&&w()>0&&h()>0;}
        boolean same(Box other){return other!=null&&l==other.l&&t==other.t&&r==other.r&&b==other.b;}
    }
    private static boolean bounded(int v){return v>=-65536&&v<=65536;}
    static Size size(long value,int profile){
        if(value<=0||profile<=0)return Size.INVALID;
        if(value==1)return Size.ONE_PIXEL;
        if(value>profile)return Size.OVERSIZE;
        if(value==profile)return Size.FULL;
        if(value*8<profile)return Size.LT_EIGHTH;
        if(value*4<profile)return Size.EIGHTH_TO_QUARTER;
        if(value*3<profile)return Size.QUARTER_TO_THIRD;
        if(value*2<profile)return Size.THIRD_TO_HALF;
        if(value*4<3L*profile)return Size.HALF_TO_THREE_QUARTERS;
        return Size.THREE_QUARTERS_TO_FULL;
    }
    static Relation relation(Box leaf,Box web){
        if(leaf==null||web==null)return Relation.NOT_CHECKED;
        if(!leaf.valid()||!web.valid())return Relation.INVALID;
        boolean above=leaf.b<=web.t,below=leaf.t>=web.b,left=leaf.r<=web.l,right=leaf.l>=web.r;
        if((above||below)&&(left||right))return Relation.OUTSIDE_DIAGONAL;
        if(above)return Relation.ABOVE;if(below)return Relation.BELOW;if(left)return Relation.LEFT;if(right)return Relation.RIGHT;
        boolean x=leaf.l<web.l||leaf.r>web.r,y=leaf.t<web.t||leaf.b>web.b;
        return x&&y?Relation.PARTIAL_BOTH:x?Relation.PARTIAL_X:y?Relation.PARTIAL_Y:Relation.INSIDE;
    }
    static Edge edge(Integer value,Box web){
        if(value==null||web==null||!web.valid())return Edge.NOT_CHECKED;
        return value<web.t?Edge.ABOVE:value>web.b?Edge.BELOW:Edge.INSIDE;
    }
    static final class Unclipped {
        final Unclip kind;final Integer top,bottom;final Box box;
        Unclipped(Unclip kind,Integer top,Integer bottom,Box box){this.kind=kind;this.top=top;this.bottom=bottom;this.box=box;}
        static Unclipped empty(Unclip kind){return new Unclipped(kind,null,null,null);}
        boolean comparable(){return kind==Unclip.FULL||kind==Unclip.VERTICAL_TOP||kind==Unclip.VERTICAL_BOTTOM||kind==Unclip.VERTICAL_BOTH;}
        boolean same(Unclipped other){return other!=null&&kind==other.kind&&java.util.Objects.equals(top,other.top)&&java.util.Objects.equals(bottom,other.bottom)&&
            (box==null?other.box==null:box.same(other.box));}
    }
    /** Exact upstream formats only: full six-int screen-space rect or legacy explicit vertical edge(s).
     * Missing legacy counterpart is NOT reconstructed from clipped coordinates. */
    static Unclipped unclipped(boolean[] present,Object[] values){
        if(present==null||values==null||present.length!=6||values.length!=6)return Unclipped.empty(Unclip.MALFORMED);
        int count=0;Integer[] v=new Integer[6];
        for(int i=0;i<6;i++)if(present[i]){count++;if(!(values[i] instanceof Integer)||!bounded((Integer)values[i]))return Unclipped.empty(Unclip.MALFORMED);v[i]=(Integer)values[i];}
        if(count==0)return Unclipped.empty(Unclip.ABSENT);
        // order top,bottom,left,right,width,height
        if(count==6){Box box=new Box(v[2],v[0],v[3],v[1]);
            if(!box.valid()||box.w()!=v[4]||box.h()!=v[5])return Unclipped.empty(Unclip.MALFORMED);
            return new Unclipped(Unclip.FULL,v[0],v[1],box);}
        if(present[2]||present[3]||present[4]||present[5]||(!present[0]&&!present[1]))return Unclipped.empty(Unclip.MALFORMED);
        if(present[0]&&present[1]){if(v[0]>=v[1])return Unclipped.empty(Unclip.MALFORMED);return new Unclipped(Unclip.VERTICAL_BOTH,v[0],v[1],null);}
        return new Unclipped(present[0]?Unclip.VERTICAL_TOP:Unclip.VERTICAL_BOTTOM,v[0],v[1],null);
    }
    static Relation unclipRelation(Unclipped u,Box web){
        if(u==null||web==null||!web.valid())return Relation.NOT_CHECKED;
        if(u.kind==Unclip.FULL)return relation(u.box,web);
        if(u.kind!=Unclip.VERTICAL_BOTH)return Relation.NOT_CHECKED;
        if(u.bottom<=web.t)return Relation.ABOVE;if(u.top>=web.b)return Relation.BELOW;
        return u.top<web.t||u.bottom>web.b?Relation.PARTIAL_Y:Relation.INSIDE_Y;
    }
    /** Only the strict locator's observed AX scrollable-ancestor clip, not a DOM clip claim. */
    static ScrollClip scrollClip(Box viewport,Box scroll,boolean blocked){
        if(blocked)return ScrollClip.BLOCKED;
        if(viewport==null||scroll==null||!viewport.valid()||!scroll.valid())return ScrollClip.INVALID;
        if(scroll.same(viewport))return ScrollClip.WEBVIEW_ONLY;
        if(scroll.l<viewport.l||scroll.t<viewport.t||scroll.r>viewport.r||scroll.b>viewport.b)return ScrollClip.INVALID;
        return ScrollClip.NARROWER;
    }
    static final class Frame {
        final QaTargetRevealPolicy.Target target,offscreen;final Box root,web,clip,scroll;final Unclipped unclip;final ScrollClip scrollKind;
        Frame(QaTargetRevealPolicy.Target target,Box root,Box web,Box clip,Unclipped unclip){this(target,root,web,clip,unclip,null,ScrollClip.NOT_CHECKED,target==QaTargetRevealPolicy.Target.LEAF_OFFSCREEN_TRUE?target:QaTargetRevealPolicy.Target.NOT_CHECKED);}
        Frame(QaTargetRevealPolicy.Target target,Box root,Box web,Box clip,Unclipped unclip,Box scroll,ScrollClip scrollKind,QaTargetRevealPolicy.Target offscreen){this.target=target;this.offscreen=offscreen;this.root=root;this.web=web;this.clip=clip;this.unclip=unclip;this.scroll=scroll;this.scrollKind=scrollKind;}
        static Frame unavailable(QaTargetRevealPolicy.Target target){return new Frame(target,null,null,null,Unclipped.empty(Unclip.NOT_CHECKED),null,ScrollClip.NOT_CHECKED,QaTargetRevealPolicy.Target.NOT_CHECKED);}
        boolean available(){return root!=null&&web!=null&&clip!=null&&root.valid()&&web.valid();}
        private Size w(Box b){return b==null?Size.NOT_CHECKED:size(b.w(),QaMarkerProfile.WIDTH);}
        private Size h(Box b){return b==null?Size.NOT_CHECKED:size(b.h(),QaMarkerProfile.HEIGHT);}
        String fields(String prefix){
            Size uw=unclip.kind==Unclip.FULL?w(unclip.box):Size.NOT_CHECKED;
            Size uh=unclip.kind==Unclip.FULL?h(unclip.box):unclip.kind==Unclip.VERTICAL_BOTH?size((long)unclip.bottom-unclip.top,QaMarkerProfile.HEIGHT):Size.NOT_CHECKED;
            return " "+prefix+"_target="+target.name()+" "+prefix+"_offscreen="+offscreen.name()+" "+prefix+"_root_w="+w(root).name()+" "+prefix+"_root_h="+h(root).name()+
                " "+prefix+"_web_w="+w(web).name()+" "+prefix+"_web_h="+h(web).name()+" "+prefix+"_clip_relation="+relation(clip,web).name()+
                " "+prefix+"_clip_w="+w(clip).name()+" "+prefix+"_clip_h="+h(clip).name()+" "+prefix+"_unclip="+unclip.kind.name()+
                " "+prefix+"_unclip_relation="+unclipRelation(unclip,web).name()+" "+prefix+"_unclip_w="+uw.name()+" "+prefix+"_unclip_h="+uh.name()+
                " "+prefix+"_top_edge="+edge(unclip.top,web).name()+" "+prefix+"_bottom_edge="+edge(unclip.bottom,web).name()+
                " "+prefix+"_scroll_clip="+scrollKind.name()+" "+prefix+"_scroll_w="+w(scroll).name()+" "+prefix+"_scroll_h="+h(scroll).name()+
                " "+prefix+"_scroll_relation="+relation(clip,scroll).name();
        }
    }
    static Change change(Box a,Box b){return a==null||b==null?Change.NOT_CHECKED:a.same(b)?Change.SAME:Change.CHANGED;}
    static String changes(String prefix,Frame a,Frame b,Identity identity){
        Change root=Change.NOT_CHECKED,web=Change.NOT_CHECKED,clip=Change.NOT_CHECKED,unclip=Change.NOT_CHECKED,scroll=Change.NOT_CHECKED;
        if(identity==Identity.SAME&&a.available()&&b.available()){
            root=change(a.root,b.root);web=change(a.web,b.web);clip=change(a.clip,b.clip);scroll=change(a.scroll,b.scroll);
            if(a.unclip.comparable()&&b.unclip.comparable()&&a.unclip.kind==b.unclip.kind)unclip=a.unclip.same(b.unclip)?Change.SAME:Change.CHANGED;
        }
        return " "+prefix+"_identity="+identity.name()+" "+prefix+"_root="+root.name()+" "+prefix+"_web="+web.name()+
            " "+prefix+"_clip="+clip.name()+" "+prefix+"_unclip="+unclip.name()+" "+prefix+"_scroll_clip="+scroll.name();
    }
    static Raster raster(QaColorMarkerGeometry.Code code){
        return switch(code){case FOUND->Raster.STRICT_SHAPE_FOUND;case NO_COLOR->Raster.NO_COLOR;case EDGE->Raster.EDGE;
            case MULTIPLE_ROWS->Raster.MULTIPLE_ROWS;case SHAPE->Raster.SHAPE;case PIXEL_LIMIT->Raster.PIXEL_LIMIT;case BAD_VIEWPORT->Raster.BAD_VIEWPORT;default->Raster.ERROR;};
    }
    static Presence presence(Raster r){return switch(r){case NO_COLOR->Presence.NONE;case STRICT_SHAPE_FOUND->Presence.COLOR_CANDIDATE;
        case EDGE,MULTIPLE_ROWS,SHAPE->Presence.AMBIGUOUS_COLOR;case PIXEL_LIMIT->Presence.LIMIT;default->Presence.NOT_CHECKED;};}
}
