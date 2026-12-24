package qa.officeshell.labqa;

import java.util.ArrayList;
import java.util.List;
import static qa.officeshell.labqa.QaExactMarkerGeometry.*;

/** Host-only synthetic geometry cases. Not an Android accessibility-provider test. */
public final class QaExactMarkerGeometryTest {
    private static int checked;
    static void need(boolean b,String label){if(!b)throw new AssertionError(label);checked++;}
    static List<Box> glyphs(float x,float y,float width,float height,int count){
        List<Box> boxes=new ArrayList<>();for(int i=0;i<count;i++)boxes.add(new Box(x+i*width,y,x+(i+1)*width,y+height));return boxes;
    }
    static List<Box> replace(List<Box> src,int index,Box box){List<Box> copy=new ArrayList<>(src);copy.set(index,box);return copy;}
    public static void main(String[] args){
        // Synthetic rectangles model the separately observed host marker ratio (~87x16 device px at DPR2.625), not actual Android extra data.
        Box view=new Box(0,0,945,1260),parent=new Box(89,312,914,1260),leaf=new Box(210,469,431,489);
        List<Box> g=glyphs(211,472,8,14,11);Hit a=range(view,parent,g,11),b=range(view,leaf,g,11);
        need(a.code==Code.FOUND&&b.code==Code.FOUND,"valid exact range in parent and leaf");
        need(a.x>251&&a.x<259&&a.y==479,"tap inside character, not parent center");
        need(unique(List.of(a,b)).code==Code.FOUND,"deduplicate same visible glyph range");
        need(stable(a,b).code==Code.FOUND,"same stable geometry");
        need(range(view,parent,g,12).code==Code.NO_CHARACTER_DATA,"wrong array count");
        need(range(view,parent,replace(g,3,null),11).code==Code.INVALID_RECT,"null offscreen character");
        need(range(view,parent,replace(g,3,new Box(Float.NaN,472,251,486)),11).code==Code.INVALID_RECT,"nonfinite bbox");
        need(range(view,parent,replace(g,3,new Box(241,472,241,486)),11).code==Code.INVALID_RECT,"zero-width char");
        need(range(view,parent,replace(g,10,new Box(940,472,948,486)),11).code==Code.OUTSIDE_VISIBLE_BOUNDS,"offscreen char");
        need(range(new Box(0,0,945,472),parent,g,11).code==Code.OUTSIDE_VISIBLE_BOUNDS,"offscreen range despite aggregate node");
        need(range(view,new Box(0,223,945,297),parent,g,11).code==Code.OUTSIDE_VISIBLE_BOUNDS,"inside WebView but clipped by actual internal editor ancestor");
        need(range(view,new Box(0,223,945,1137),parent,g,11).code==Code.FOUND,"inside visible internal ancestor");
        need(range(view,parent,replace(g,3,parent),11).code==Code.OUTSIDE_VISIBLE_BOUNDS||range(view,parent,replace(g,3,parent),11).code==Code.AGGREGATE_FALLBACK,"whole parent fallback");
        need(range(view,leaf,replace(g,3,leaf),11).code==Code.AGGREGATE_FALLBACK,"whole leaf fallback");
        need(range(view,parent,replace(g,3,new Box(230,470,330,486)),11).code==Code.AGGREGATE_FALLBACK,"single broad fallback");
        need(range(view,parent,replace(g,3,g.get(2)),11).code==Code.NON_LINEAR,"duplicate adjacent bbox");
        need(range(view,parent,replace(g,3,new Box(235,510,243,524)),11).code==Code.NON_LINEAR,"wrapped line");
        need(range(view,parent,replace(g,3,new Box(190,472,198,486)),11).code==Code.NON_LINEAR,"reversed character position");
        need(range(view,parent,replace(g,3,new Box(290,472,298,486)),11).code==Code.NON_LINEAR,"implausible word gap");
        need(range(view,parent,replace(g,3,new Box(229,472,240,486)),11).code==Code.NON_LINEAR,"overlapping character range");
        need(range(new Box(0,0,945,486),parent,g,11).code==Code.OUTSIDE_VISIBLE_BOUNDS,"viewport edge clipping");
        Hit farther=range(view,parent,glyphs(320,472,8,14,11),11);
        need(unique(List.of(a,farther)).code==Code.AMBIGUOUS,"conflicting visible locations");
        need(stable(a,farther).code==Code.STALE,"movement across scans");
        Hit shifted=range(view,parent,glyphs(214,472,8,14,11),11);
        need(stable(a,shifted).code==Code.STALE,"3px stale shift");
        Hit sameButViewport=range(new Box(0,0,945,1250),parent,g,11);
        need(stable(a,sameButViewport).code==Code.STALE,"viewport changed");
        Hit sameButAncestor=range(view,new Box(0,223,945,1137),parent,g,11);
        need(stable(a,sameButAncestor).code==Code.STALE,"ancestor clip changed");
        need(unique(List.of(Hit.fail(Code.NO_CHARACTER_DATA))).code==Code.NO_CHARACTER_DATA,"no fallback coordinate");
        need(uniqueIndex("heading EDIT-ME-001 end","EDIT-ME-001")==8,"exact offset");
        need(uniqueIndex("EDIT-ME-001 then EDIT-ME-001","EDIT-ME-001")==-2,"ambiguous textual occurrence");
        need(uniqueIndex("unrelated description","EDIT-ME-001")==-1,"no text match");
        need(uniqueIndex("x".repeat(4097),"EDIT-ME-001")==-3,"bounded text");
        System.out.println("Pure exact character geometry: "+checked+" assertions PASS; no Android runtime or raster proof.");
    }
}
