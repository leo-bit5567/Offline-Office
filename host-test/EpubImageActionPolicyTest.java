package qa.officeshell.labqa;

import java.util.concurrent.atomic.AtomicInteger;
import static qa.officeshell.labqa.EpubImageActionPolicy.*;

/** Independent fixture projections; these do not simulate Android or certify a click. */
public final class EpubImageActionPolicyTest {
    private static final EpubImageRevealPolicy.Box PANE=new EpubImageRevealPolicy.Box(10,10,900,1500),
        OWNER=new EpubImageRevealPolicy.Box(100,900,430,1020),
        LABEL_BOX=new EpubImageRevealPolicy.Box(150,930,380,990);
    private static Shape shape(String pkg,String clazz,String res,String desc,String text,
        EpubImageRevealPolicy.Box b,int display,boolean enabled,boolean clickable,boolean scrollable,int kids){
        return new Shape(pkg,clazz,res,desc,text,b,display,enabled,clickable,scrollable,kids);
    }
    private static Shape proj(){return shape(APP,VIEW,null,DESCRIPTION,null,OWNER,0,true,false,false,0);}
    private static Shape owner(){return shape(APP,VIEW,null,null,null,OWNER,0,true,true,false,3);}
    private static Shape label(){return shape(APP,TEXT,null,null,LABEL,LABEL_BOX,0,true,false,false,0);}
    private static Relation rel(){return new Relation(false,false,true,false,true,1,1,true,true,true,true);}
    private static int pos,neg;
    private static void check(boolean expected,Shape p,Shape o,Shape l,Relation r){
        if(exact(PANE,p,o,l,r)!=expected)throw new AssertionError("ACTION_POLICY");
        if(expected)pos++;else neg++;
    }
    private static void no(Shape p,Shape o,Shape l,Relation r){check(false,p,o,l,r);}
    private static Relation changed(int at){
        Relation r=rel();
        return switch(at){
            case 0->new Relation(false,false,false,false,true,1,1,true,true,true,true);
            case 1->new Relation(false,true,true,false,true,1,1,true,true,true,true);
            case 2->new Relation(false,false,true,false,false,1,1,true,true,true,true);
            case 3->new Relation(false,false,true,false,true,0,1,true,true,true,true);
            case 4->new Relation(false,false,true,false,true,2,1,true,true,true,true);
            case 5->new Relation(false,false,true,false,true,1,0,true,true,true,true);
            case 6->new Relation(false,false,true,false,true,1,2,true,true,true,true);
            case 7->new Relation(false,false,true,false,true,1,1,false,true,true,true);
            case 8->new Relation(false,false,true,false,true,1,1,true,false,true,true);
            case 9->new Relation(false,false,true,false,true,1,1,true,true,false,true);
            case 10->new Relation(false,false,true,false,true,1,1,true,true,true,false);
            default->throw new AssertionError();
        };
    }
    public static void main(String[] args){
        Shape p=proj(),o=owner(),l=label();Relation r=rel();
        check(true,p,o,l,r);
        Shape direct=shape(APP,"android.widget.Button",null,DESCRIPTION,LABEL,OWNER,0,true,true,false,0);
        Relation directSelf=new Relation(true,true,false,true,false,1,1,true,true,true,true);
        check(true,direct,direct,direct,directSelf);
        Shape directChild=shape(APP,VIEW,null,DESCRIPTION,null,OWNER,0,true,true,false,1);
        Relation directChildRel=new Relation(true,true,false,false,true,1,1,true,true,true,true);
        check(true,directChild,directChild,l,directChildRel);
        for(int i=0;i<11;i++)no(p,o,l,changed(i));
        no(shape("foreign",VIEW,null,DESCRIPTION,null,OWNER,0,true,false,false,0),o,l,r);
        no(p,shape("foreign",VIEW,null,null,null,OWNER,0,true,true,false,3),l,r);
        no(p,o,shape("foreign",TEXT,null,null,LABEL,LABEL_BOX,0,true,false,false,0),r);
        no(shape(APP,VIEW,null,"Replace image: other",null,OWNER,0,true,false,false,0),o,l,r);
        no(shape(APP,VIEW,null,DESCRIPTION,null,OWNER,0,true,true,false,0),o,l,r);
        no(shape(APP,VIEW,null,DESCRIPTION,null,OWNER,0,true,false,false,1),o,l,r);
        no(shape(APP,VIEW,null,DESCRIPTION,LABEL,OWNER,0,true,false,false,0),o,l,r);
        no(shape(APP,VIEW,"wrong:id",DESCRIPTION,null,OWNER,0,true,false,false,0),o,l,r);
        no(shape(APP,TEXT,null,DESCRIPTION,null,OWNER,0,true,false,false,0),o,l,r);
        no(shape(APP,VIEW,null,DESCRIPTION,null,new EpubImageRevealPolicy.Box(100,900,110,910),0,true,false,false,0),o,l,r);
        no(p,shape(APP,VIEW,null,"conflict",null,OWNER,0,true,true,false,3),l,r);
        no(p,shape(APP,VIEW,null,null,null,OWNER,0,false,true,false,3),l,r);
        no(p,shape(APP,VIEW,null,null,null,OWNER,0,true,false,false,3),l,r);
        no(p,shape(APP,VIEW,null,null,null,OWNER,0,true,true,true,3),l,r);
        no(p,shape(APP,VIEW,null,null,null,OWNER,1,true,true,false,3),l,r);
        no(p,o,shape(APP,TEXT,null,null,"Wrong label",LABEL_BOX,0,true,false,false,0),r);
        no(p,o,shape(APP,TEXT,null,null,LABEL,new EpubImageRevealPolicy.Box(90,930,380,990),0,true,false,false,0),r);
        no(p,o,shape(APP,TEXT,null,null,LABEL,LABEL_BOX,0,true,true,false,0),r);
        no(p,o,shape(APP,TEXT,null,null,LABEL,LABEL_BOX,0,false,false,false,0),r);
        no(p,o,shape(APP,TEXT,null,null,LABEL,LABEL_BOX,0,true,false,false,1),r);
        no(p,o,shape(APP,TEXT,null,null,LABEL,LABEL_BOX,1,true,false,false,0),r);
        no(p,o,null,r);
        no(direct,direct,direct,new Relation(true,true,false,true,false,1,2,true,true,true,true));
        no(direct,direct,direct,new Relation(true,false,false,true,false,1,1,true,true,true,true));
        no(direct,direct,direct,new Relation(true,true,true,true,false,1,1,true,true,true,true));
        Shape moved=shape(APP,VIEW,null,DESCRIPTION,null,new EpubImageRevealPolicy.Box(100,880,430,1000),0,true,false,false,0);
        if(!sameShape(p,moved,false)||sameShape(p,moved,true))throw new AssertionError("MOTION_BINDING");pos++;neg++;
        if(sameShape(o,shape(APP,VIEW,null,null,null,OWNER,0,true,true,false,4),false))throw new AssertionError("CHILD_COUNT_DRIFT");neg++;
        if(sameShape(l,shape(APP,TEXT,null,null,LABEL,LABEL_BOX,1,true,false,false,0),true))throw new AssertionError("DISPLAY_DRIFT");neg++;
        if(sameShape(p,shape(APP,VIEW,null,DESCRIPTION+" X",null,OWNER,0,true,false,false,0),false))throw new AssertionError("DESCRIPTION_DRIFT");neg++;
        // Old bound-action helper must not perform a screenshot or click
        // when the fresh source/scope/parent/label relationship fails.
        for(int i=0;i<11;i++){
            Relation broken=changed(i);AtomicInteger calls=new AtomicInteger();
            try{EpubImageRevealPolicy.boundClick(()->exact(PANE,p,o,l,broken)?o:null,current->calls.incrementAndGet());throw new AssertionError("ACTION_NOT_REFUSED");}
            catch(AssertionError refusal){if(!"EPUB_IMAGE_GATE".equals(refusal.getMessage())||calls.get()!=0)throw refusal;}
            neg++;
        }
        for(int i=0;i<11;i++){
            Relation broken=changed(i);AtomicInteger binds=new AtomicInteger(),shots=new AtomicInteger();
            try{
                EpubImageRevealPolicy.boundScreenshot(()->binds.getAndIncrement()==0?o:exact(PANE,p,o,l,broken)?o:null,cur->shots.incrementAndGet());
                throw new AssertionError("POST_SCREEN_BINDING_NOT_REFUSED");
            }catch(AssertionError refusal){if(!"EPUB_IMAGE_GATE".equals(refusal.getMessage())||shots.get()!=1||binds.get()!=2)throw refusal;}
            neg++;
        }
        AtomicInteger clicks=new AtomicInteger();
        EpubImageRevealPolicy.boundClick(()->exact(PANE,p,o,l,r)?o:null,current->{if(current!=o)throw new AssertionError("PROJECTION_CLICK");clicks.incrementAndGet();});
        if(clicks.get()!=1)throw new AssertionError("CLICK_COUNT");pos++;
        EpubImageRevealPolicy.Box image=new EpubImageRevealPolicy.Box(100,400,700,760),
            sameCenterChanged=new EpubImageRevealPolicy.Box(110,910,420,1010);
        if(!pairedImage(PANE,image,image,OWNER,true,true))throw new AssertionError("PAIR_VALID");pos++;
        if(pairedImage(PANE,image,image,OWNER,false,true))throw new AssertionError("SWAPPED_OR_STALE_IMAGE_SOURCE");neg++;
        if(pairedImage(PANE,image,image,OWNER,true,false))throw new AssertionError("FOREIGN_IMAGE_SCOPE");neg++;
        if(pairedImage(PANE,null,image,OWNER,true,true)||pairedImage(PANE,image,null,OWNER,true,true))throw new AssertionError("ABSENT_IMAGE");neg+=2;
        if(pairedImage(PANE,image,new EpubImageRevealPolicy.Box(100,402,700,762),OWNER,true,true))throw new AssertionError("STALE_PAIR_GEOMETRY");neg++;
        if(pairedImage(PANE,image,image,new EpubImageRevealPolicy.Box(100,700,430,820),true,true))throw new AssertionError("PAIR_OVERLAP");neg++;
        Coordinate center=new Coordinate(265,960);
        AtomicInteger physical=new AtomicInteger(),order=new AtomicInteger();
        clickExactly(OWNER,PANE,()->{if(order.getAndIncrement()!=0)throw new AssertionError("CENTER_ORDER");return center;},
            ()->{if(order.getAndIncrement()!=1)throw new AssertionError("BOUNDS_ORDER");return OWNER;},
            point->{if(order.getAndIncrement()!=2||!point.equals(center))throw new AssertionError("CLICK_ORDER");physical.incrementAndGet();return point;});
        if(physical.get()!=1||order.get()!=3)throw new AssertionError("EXACT_CLICK");pos++;
        try{clickExactly(OWNER,PANE,()->center,()->sameCenterChanged,point->{physical.incrementAndGet();return point;});throw new AssertionError("SAME_CENTER_BOUNDS_NOT_REFUSED");}
        catch(AssertionError refusal){if(!"EPUB_IMAGE_GATE".equals(refusal.getMessage())||physical.get()!=1)throw refusal;}neg++;
        try{clickExactly(OWNER,PANE,()->new Coordinate(266,960),()->OWNER,point->{physical.incrementAndGet();return point;});throw new AssertionError("CENTER_NOT_REFUSED");}
        catch(AssertionError refusal){if(!"EPUB_IMAGE_GATE".equals(refusal.getMessage())||physical.get()!=1)throw refusal;}neg++;
        try{clickExactly(OWNER,PANE,()->center,()->OWNER,point->{physical.incrementAndGet();return new Coordinate(265,959);});throw new AssertionError("CLIPPED_NOT_REFUSED");}
        catch(AssertionError refusal){if(!"EPUB_IMAGE_GATE".equals(refusal.getMessage())||physical.get()!=2)throw refusal;}neg++;
        try{clickExactly(OWNER,PANE,()->center,()->OWNER,point->{physical.incrementAndGet();throw new AssertionError("UNCERTAIN_ACTION");});throw new AssertionError("UNCERTAIN_NOT_REFUSED");}
        catch(AssertionError refusal){if(!"UNCERTAIN_ACTION".equals(refusal.getMessage())||physical.get()!=3)throw refusal;}neg++;
        System.out.println("EPUB_IMAGE_ACTION_POLICY_PASS="+(pos+neg)+" POSITIVE="+pos+" NEGATIVE="+neg);
    }
}
