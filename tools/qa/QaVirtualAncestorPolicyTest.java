package qa.officeshell.labqa;

import java.util.ArrayList;
import java.util.List;
import static qa.officeshell.labqa.QaVirtualAncestorPolicy.*;

public final class QaVirtualAncestorPolicyTest {
    private static int checked;
    private static void require(boolean actual,String label){if(!actual)throw new AssertionError(label);checked++;}
    private static QaExactMarkerGeometry.Box box(float l,float t,float r,float b){return new QaExactMarkerGeometry.Box(l,t,r,b);}
    public static void main(String[] args){
        var viewport=box(0,0,944,1800);var target=box(200,460,440,487);
        State root=root(viewport);
        require(eligible(root,target,true,false),"ordinary target");
        require(candidatePath(root,viewport,target,true,false)==Path.ALL_VISIBLE,"ordinary old path");
        State zero=descend(root,box(0,0,0,0),true,false,false);
        require(eligible(zero,target,true,false),"empty semantic parent discovery");
        require(candidatePath(zero,viewport,target,true,false)==Path.VIRTUAL_GEOMETRY,"empty old prune");
        State disjoint=descend(root,box(1,1,100,100),true,false,false);
        require(eligible(disjoint,target,true,false),"disjoint semantic parent");
        require(candidatePath(disjoint,viewport,target,true,false)==Path.VIRTUAL_GEOMETRY,"disjoint old prune");
        State hidden=descend(root,viewport,false,false,false);
        require(eligible(hidden,target,true,false),"hidden semantic parent");
        require(candidatePath(hidden,viewport,target,true,false)==Path.VIRTUAL_VISIBILITY,"hidden old prune");
        State off=descend(root,viewport,true,true,false);
        require(eligible(off,target,true,false),"offscreen semantic parent");
        require(candidatePath(off,viewport,target,true,false)==Path.VIRTUAL_VISIBILITY,"offscreen old prune");
        State both=descend(hidden,box(0,0,0,0),true,false,false);
        require(candidatePath(both,viewport,target,true,false)==Path.VIRTUAL_BOTH,"combined old prune");
        require(!eligible(both,target,false,false),"target hidden permanently refuses");
        require(candidatePath(both,viewport,target,false,false)==Path.TARGET_HIDDEN,"target hidden diagnostic");
        require(!eligible(both,target,true,true),"target offscreen permanently refuses");
        require(candidatePath(both,viewport,target,true,true)==Path.TARGET_OFFSCREEN,"target offscreen diagnostic");
        require(!eligible(root,box(0,0,0,0),true,false),"target empty refuses");
        require(candidatePath(root,viewport,box(0,0,0,0),true,false)==Path.TARGET_GEOMETRY,"target empty diagnostic");
        require(!eligible(root,box(-100,0,-10,20),true,false),"target outside real viewport refuses");
        State clipped=descend(root,box(0,0,200,200),true,false,true);
        require(!eligible(clipped,target,true,false),"valid scroll clip excludes target");
        require(candidatePath(clipped,viewport,target,true,false)==Path.TARGET_SCROLL_CLIPPED,"scroll clip diagnostic");
        State invalidScroll=descend(root,box(0,0,0,0),false,true,true);
        require(eligible(invalidScroll,target,true,false),"invalid virtual scroll rectangle isn't actual clip");
        require(candidatePath(invalidScroll,viewport,target,true,false)==Path.VIRTUAL_BOTH,"invalid virtual scroll diagnostic");
        State real=descend(root,box(100,300,700,600),true,false,true);
        require(eligible(real,target,true,false),"valid scroll clip contains target");
        require(real.clip.exact(box(100,300,700,600)),"physical clip retained");
        State partial=descend(root,box(210,455,410,490),true,false,true);
        // Discovery may reach a partially clipped node; exact range cannot pass.
        require(eligible(partial,target,true,false),"partly visible discovery");
        List<QaExactMarkerGeometry.Box> glyphs=new ArrayList<>();
        for(int i=0;i<11;i++)glyphs.add(box(200+i*19,460,218+i*19,482));
        require(QaExactMarkerGeometry.range(viewport,partial.clip,target,glyphs,11).code==QaExactMarkerGeometry.Code.OUTSIDE_VISIBLE_BOUNDS,"partial clip still fails exact geometry");
        require(QaExactMarkerGeometry.range(viewport,both.clip,target,glyphs,11).code==QaExactMarkerGeometry.Code.FOUND,"exact range remains possible after semantic prune correction");
        require(QaExactMarkerGeometry.range(viewport,both.clip,target,List.of(target,target),2).code==QaExactMarkerGeometry.Code.AGGREGATE_FALLBACK,"whole node fallback still refuses");
        require(merge(Path.NONE,Path.VIRTUAL_GEOMETRY)==Path.VIRTUAL_GEOMETRY,"one diagnostic");
        require(merge(Path.ALL_VISIBLE,Path.VIRTUAL_GEOMETRY)==Path.MIXED,"multiple paths bounded label");
        Evidence mixed=new Evidence();mixed.observe(Path.ALL_VISIBLE,false);mixed.observe(Path.TARGET_OFFSCREEN,false);
        require(mixed.path==Path.MIXED&&mixed.targetRejected(),"visible aggregate and rejected nonterminal target cannot lose contradiction");
        Evidence reverse=new Evidence();reverse.observe(Path.TARGET_SCROLL_CLIPPED,false);reverse.observe(Path.VIRTUAL_GEOMETRY,true);
        require(reverse.path==Path.MIXED&&reverse.targetRejected(),"explicit scroll clip preserved despite terminal");
        reverse.observe(Path.ALL_VISIBLE,true);require(reverse.targetRejected(),"later valid path cannot erase actual scroll clipping");
        Evidence generic=new Evidence();generic.observe(Path.VIRTUAL_GEOMETRY,false);generic.observe(Path.VIRTUAL_VISIBILITY,true);
        require(generic.path==Path.MIXED&&!generic.targetRejected(),"mixed semantic ancestor categories alone are not target contradiction");
        Evidence semantic=new Evidence();semantic.observe(Path.TARGET_HIDDEN,false);semantic.observe(Path.VIRTUAL_GEOMETRY,true);
        require(semantic.path==Path.MIXED&&!semantic.targetRejected(),"hidden generic aggregate cannot contradict unique visible terminal");
        semantic.observe(Path.TARGET_OFFSCREEN,true);
        require(semantic.targetRejected(),"rejected terminal still contradicts visible terminal");
        require(positiveGlyphClip(viewport,partial.clip,target,glyphs),"real ordered glyphs outside physical clip are positive evidence");
        require(!positiveGlyphClip(viewport,partial.clip,target,List.of(target,target)),"whole node substitution is not positive glyph evidence");
        require(!positiveGlyphClip(viewport,both.clip,target,glyphs),"fully visible genuine glyphs are not contradictory");
        Evidence glyphEvidence=new Evidence();glyphEvidence.observe(Path.ALL_VISIBLE,true);glyphEvidence.recordGlyphClip(Path.TARGET_SCROLL_CLIPPED);
        require(glyphEvidence.targetRejected(),"actual glyph clip blocks fallback even with eligible terminal");
        require(glyphEvidence.reportedPath()==Path.TARGET_SCROLL_CLIPPED,"positive glyph clip retains fixed diagnostic category");
        require(QaMarkerProfile.screenshot(944,1890),"reviewed physical size");
        require(!QaMarkerProfile.screenshot(945,1890),"one-pixel width mismatch");
        require(!QaMarkerProfile.screenshot(1890,944),"landscape mismatch");
        require(!QaMarkerProfile.screenshot(320,480),"generic density profile mismatch");
        require(QaMarkerProfile.metrics(420,2.625f),"reviewed density");
        require(!QaMarkerProfile.metrics(160,1f),"generic emulator density mismatch");
        require(!QaMarkerProfile.metrics(420,2.5f),"actual density mismatch");
        require(!QaMarkerProfile.metrics(420,Float.NaN),"invalid density");
        System.out.println("Virtual ancestor and strict synthetic profile: "+checked+" assertions PASS");
    }
}
