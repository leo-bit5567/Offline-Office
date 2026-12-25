package qa.officeshell.labqa;

import static qa.officeshell.labqa.QaViewportEvidence.*;

/** Host geometry/raster classification only. No Android or document inputs. */
public final class QaViewportEvidenceTest {
    private static int checks;
    static void same(Object expected,Object actual){checks++;if(!expected.equals(actual))throw new AssertionError("Unexpected finite viewport class");}
    static Box b(int l,int t,int r,int x){return new Box(l,t,r,x);}
    static Unclipped u(Object... v){boolean[] p=new boolean[6];for(int i=0;i<6;i++)p[i]=v[i]!=null;return unclipped(p,v);}
    public static void main(String[] args){
        Box view=b(0,200,944,800);
        same(Size.INVALID,size(0,1890));same(Size.ONE_PIXEL,size(1,1890));same(Size.LT_EIGHTH,size(100,1890));
        same(Size.EIGHTH_TO_QUARTER,size(420,1890));same(Size.QUARTER_TO_THIRD,size(525,1890));same(Size.QUARTER_TO_THIRD,size(578,1890));
        same(Size.THIRD_TO_HALF,size(630,1890));same(Size.HALF_TO_THREE_QUARTERS,size(1200,1890));same(Size.THREE_QUARTERS_TO_FULL,size(1500,1890));
        same(Size.FULL,size(1890,1890));same(Size.OVERSIZE,size(1891,1890));
        same(Relation.INSIDE,relation(b(20,250,100,280),view));same(Relation.ABOVE,relation(b(20,100,100,200),view));
        same(Relation.BELOW,relation(b(20,800,100,900),view));same(Relation.LEFT,relation(b(-100,300,0,350),view));
        same(Relation.RIGHT,relation(b(944,300,1000,350),view));same(Relation.OUTSIDE_DIAGONAL,relation(b(-100,100,0,200),view));
        same(Relation.PARTIAL_X,relation(b(-10,300,100,350),view));same(Relation.PARTIAL_Y,relation(b(10,790,100,820),view));
        same(Relation.PARTIAL_BOTH,relation(b(-10,790,100,820),view));same(Relation.INVALID,relation(b(1,5,1,6),view));
        same(Relation.NOT_CHECKED,relation(null,view));same(Relation.INVALID,relation(b(-100000,1,1,10),view));
        same(Unclip.ABSENT,u(null,null,null,null,null,null).kind);
        Unclipped top=u(100,null,null,null,null,null),bottom=u(null,900,null,null,null,null),both=u(100,900,null,null,null,null);
        same(Unclip.VERTICAL_TOP,top.kind);same(Unclip.VERTICAL_BOTTOM,bottom.kind);same(Unclip.VERTICAL_BOTH,both.kind);
        same(Edge.ABOVE,edge(top.top,view));same(Edge.NOT_CHECKED,edge(top.bottom,view));same(Edge.BELOW,edge(bottom.bottom,view));
        same(Relation.NOT_CHECKED,unclipRelation(top,view));same(Relation.NOT_CHECKED,unclipRelation(bottom,view));same(Relation.PARTIAL_Y,unclipRelation(both,view));
        same(Relation.ABOVE,unclipRelation(u(100,150,null,null,null,null),view));same(Relation.BELOW,unclipRelation(u(800,900,null,null,null,null),view));
        same(Relation.INSIDE_Y,unclipRelation(u(250,280,null,null,null,null),view));
        Unclipped full=u(250,280,20,100,80,30);same(Unclip.FULL,full.kind);same(Relation.INSIDE,unclipRelation(full,view));
        same(Relation.RIGHT,unclipRelation(u(250,280,950,1000,50,30),view));
        for(Unclipped invalid:new Unclipped[]{u(1,0,null,null,null,null),u(1,2,3,null,null,null),u("100",null,null,null,null,null),
            u(100,200,20,100,79,100),u(100,200,20,100,80,99),u(100,200,20,10,-10,100),u(100000,null,null,null,null,null),u(Integer.MIN_VALUE,Integer.MAX_VALUE,0,1,1,1)})same(Unclip.MALFORMED,invalid.kind);
        same(Change.SAME,change(b(1,2,3,4),b(1,2,3,4)));same(Change.CHANGED,change(b(1,2,3,4),b(1,3,3,5)));same(Change.NOT_CHECKED,change(null,view));
        same(ScrollClip.WEBVIEW_ONLY,scrollClip(view,view,false));same(ScrollClip.NARROWER,scrollClip(view,b(0,200,944,600),false));
        same(ScrollClip.BLOCKED,scrollClip(view,null,true));same(ScrollClip.INVALID,scrollClip(view,b(0,100,944,600),false));
        Frame a=new Frame(QaTargetRevealPolicy.Target.LEAF_OFFSCREEN_TRUE,b(0,0,944,1890),view,b(20,799,100,800),top);
        Frame c=new Frame(QaTargetRevealPolicy.Target.LEAF_OFFSCREEN_TRUE,b(0,0,944,1890),view,b(20,798,100,799),u(101,null,null,null,null,null));
        same(true,a.available());same(true,a.fields("initial").contains("initial_clip_h=ONE_PIXEL"));same(true,a.fields("initial").contains("initial_unclip_w=NOT_CHECKED"));
        same(true,changes("immediate",a,c,Identity.SAME).contains("immediate_clip=CHANGED"));
        same(true,changes("immediate",a,c,Identity.SAME).contains("immediate_unclip=CHANGED"));
        same(true,changes("immediate",a,c,Identity.CHANGED).contains("immediate_clip=NOT_CHECKED"));
        same(Presence.NONE,presence(raster(QaColorMarkerGeometry.Code.NO_COLOR)));same(Presence.COLOR_CANDIDATE,presence(raster(QaColorMarkerGeometry.Code.FOUND)));
        same(Presence.AMBIGUOUS_COLOR,presence(raster(QaColorMarkerGeometry.Code.MULTIPLE_ROWS)));same(Presence.AMBIGUOUS_COLOR,presence(raster(QaColorMarkerGeometry.Code.EDGE)));
        same(Presence.AMBIGUOUS_COLOR,presence(raster(QaColorMarkerGeometry.Code.SHAPE)));same(Presence.LIMIT,presence(raster(QaColorMarkerGeometry.Code.PIXEL_LIMIT)));
        same(Presence.NOT_CHECKED,presence(Raster.WINDOW_OCCLUDED));same(Presence.NOT_CHECKED,presence(Raster.STALE));
        System.out.println("Finite viewport evidence host assertions: "+checks+" PASS");
    }
}
