package qa.officeshell.labqa;

/** Chromium virtual semantic nodes are not all clipping surfaces. Track actual scroll
 * clips separately from the former "every ancestor rectangle" policy. No acceptance
 * without a separately visible exact candidate and actual raster corroboration. */
final class QaVirtualAncestorPolicy {
    enum Path { NONE, ALL_VISIBLE, VIRTUAL_GEOMETRY, VIRTUAL_VISIBILITY, VIRTUAL_BOTH,
        TARGET_OFFSCREEN, TARGET_HIDDEN, TARGET_GEOMETRY, TARGET_SCROLL_CLIPPED, MIXED }
    private static final int GEOMETRY=1,VISIBILITY=2;
    static final class State {
        final QaExactMarkerGeometry.Box clip,oldClip;
        final boolean blocked;
        final int oldFlags;
        State(QaExactMarkerGeometry.Box clip,QaExactMarkerGeometry.Box oldClip,boolean blocked,int flags){
            this.clip=clip;this.oldClip=oldClip;this.blocked=blocked;this.oldFlags=flags;
        }
    }
    static State root(QaExactMarkerGeometry.Box viewport){return new State(viewport,viewport,false,0);}
    // Only independently identified scrollable virtual nodes act as bounds barriers.
    // Generic ancestors may be hidden, geometrically empty, or represented outside the
    // visual bounds of descendants. This does not make the descendant itself visible.
    static State descend(State parent,QaExactMarkerGeometry.Box node,boolean visible,boolean offscreen,boolean scrollable){
        int flags=parent.oldFlags;
        if(!visible||offscreen)flags|=VISIBILITY;
        QaExactMarkerGeometry.Box old=intersect(parent.oldClip,node);
        if(old==null)flags|=GEOMETRY;
        QaExactMarkerGeometry.Box actual=parent.clip;
        boolean blocked=parent.blocked;
        // A nonempty scrollable surface can establish a clip. An invalid virtual
        // scrollable rectangle cannot establish either clipping or hidden state.
        if(scrollable&&node!=null&&node.valid()){
            actual=intersect(actual,node);
            blocked|=actual==null;
        }
        return new State(actual,old,blocked,flags);
    }
    static boolean eligible(State parent,QaExactMarkerGeometry.Box node,boolean visible,boolean offscreen){
        return visible&&!offscreen&&!parent.blocked&&intersect(parent.clip,node)!=null;
    }
    static Path candidatePath(State parent,QaExactMarkerGeometry.Box viewport,QaExactMarkerGeometry.Box node,boolean visible,boolean offscreen){
        if(offscreen)return Path.TARGET_OFFSCREEN;
        if(!visible)return Path.TARGET_HIDDEN;
        if(intersect(viewport,node)==null)return Path.TARGET_GEOMETRY;
        if(parent.blocked||intersect(parent.clip,node)==null)return Path.TARGET_SCROLL_CLIPPED;
        int flags=parent.oldFlags;
        if(intersect(parent.oldClip,node)==null)flags|=GEOMETRY;
        return flags==0?Path.ALL_VISIBLE:flags==GEOMETRY?Path.VIRTUAL_GEOMETRY:flags==VISIBILITY?Path.VIRTUAL_VISIBILITY:Path.VIRTUAL_BOTH;
    }
    static Path merge(Path a,Path b){return a==Path.NONE?b:b==Path.NONE||a==b?a:Path.MIXED;}
    static boolean targetRejection(Path p){return p==Path.TARGET_OFFSCREEN||p==Path.TARGET_HIDDEN||p==Path.TARGET_GEOMETRY||p==Path.TARGET_SCROLL_CLIPPED;}
    /** A coarse merged diagnostic is not an authorization decision. Keep terminal
     * rejections, explicit scroll clips, and nonterminal semantic failures distinct.
     * A unique genuinely visible terminal can contradict a hidden generic aggregate. */
    static final class Evidence {
        Path path=Path.NONE,glyphClipPath=Path.NONE;boolean terminalRejected,terminalVisible,nonterminalRejected,explicitScrollClip,glyphClip;
        void observe(Path p,boolean terminal){
            path=merge(path,p);
            if(p==Path.TARGET_SCROLL_CLIPPED)explicitScrollClip=true;
            if(terminal){if(targetRejection(p))terminalRejected=true;else terminalVisible=true;}
            else if(targetRejection(p))nonterminalRejected=true;
        }
        void recordGlyphClip(Path p){
            if(p!=Path.TARGET_GEOMETRY&&p!=Path.TARGET_SCROLL_CLIPPED)throw new IllegalArgumentException("Invalid positive clipping category");
            glyphClip=true;glyphClipPath=p;
        }
        Path reportedPath(){return glyphClip?glyphClipPath:path;}
        boolean targetRejected(){return terminalRejected||explicitScrollClip||glyphClip||(!terminalVisible&&nonterminalRejected);}
    }
    /** OUTSIDE_VISIBLE_BOUNDS does not alone identify real glyph clipping: Chromium
     * may have substituted the whole node for a missing range. Require a plausible,
     * distinct, ordered per-character sequence before treating it as positive clip
     * evidence. This helper never accepts a pointer or a visible target. */
    static boolean positiveGlyphClip(QaExactMarkerGeometry.Box viewport,QaExactMarkerGeometry.Box clip,QaExactMarkerGeometry.Box node,java.util.List<QaExactMarkerGeometry.Box> glyphs){
        if(viewport==null||clip==null||node==null||!viewport.valid()||!clip.valid()||!node.valid()||glyphs==null||glyphs.size()<2||glyphs.size()>32)return false;
        QaExactMarkerGeometry.Box union=null;boolean outside=false;
        for(QaExactMarkerGeometry.Box g:glyphs){
            if(g==null||!g.valid()||g.exact(node)||g.width()>=.8f*node.width()||g.area()>=.7f*node.area()||g.width()>3f*g.height())return false;
            union=union==null?g:union.union(g);
            outside|=!viewport.contains(g,1f)||!clip.contains(g,0f)||!node.contains(g,0f);
        }
        if(!outside||union==null)return false;
        QaExactMarkerGeometry.Box expanded=new QaExactMarkerGeometry.Box(union.l-2,union.t-2,union.r+2,union.b+2);
        return QaExactMarkerGeometry.range(expanded,expanded,expanded,glyphs,glyphs.size()).code==QaExactMarkerGeometry.Code.FOUND;
    }
    private static QaExactMarkerGeometry.Box intersect(QaExactMarkerGeometry.Box a,QaExactMarkerGeometry.Box b){
        if(a==null||b==null||!a.valid()||!b.valid())return null;
        QaExactMarkerGeometry.Box i=a.intersection(b);return i.valid()?i:null;
    }
}
