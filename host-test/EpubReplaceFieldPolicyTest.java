package qa.officeshell.labqa;

import java.util.concurrent.atomic.AtomicInteger;
import static qa.officeshell.labqa.EpubReplaceFieldPolicy.*;
/** Pure exact source predicates. No Android UI or successful input is simulated. */
public final class EpubReplaceFieldPolicyTest{
    private static final Box PANE=new Box(10,10,900,1500),OLD_OWNER=new Box(10,300,900,500),
            OLD_CAPTION=new Box(10,310,900,340),OLD_INPUT=new Box(10,344,900,495),
            NEW_OWNER=new Box(10,520,900,720),NEW_CAPTION=new Box(10,530,900,560),NEW_INPUT=new Box(10,564,900,715);
    private static final String OLD=FormatIndependent.OLD_EPUB,NEW=FormatIndependent.NEW_EPUB;
    private static Shape n(String pkg,String cls,String tag,String desc,String value,Box b,int display,boolean enabled,boolean click,boolean scroll){
        return new Shape(pkg,cls,tag,desc,value,b,display,enabled,click,scroll);
    }
    private static Shape owner(boolean replacement){return n(APP,"android.view.View",replacement?REPLACEMENT_GROUP:EXISTING_GROUP,null,null,replacement?NEW_OWNER:OLD_OWNER,0,true,false,false);}
    private static Shape caption(boolean replacement){return n(APP,"android.widget.TextView",null,null,replacement?REPLACEMENT_LABEL:EXISTING_LABEL,replacement?NEW_CAPTION:OLD_CAPTION,0,true,false,false);}
    private static Shape field(boolean replacement,String value){return n(APP,FIELD,replacement?REPLACEMENT_FIELD:EXISTING_FIELD,replacement?REPLACEMENT_LABEL:EXISTING_LABEL,value,replacement?NEW_INPUT:OLD_INPUT,0,true,true,false);}
    private static Group g(boolean replacement,String value){return group(owner(replacement),caption(replacement),field(replacement,value));}
    private static Group group(Shape o,Shape l,Shape f){return new Group(o,l,f,f,true,true,true,true,true,true,true,true,true,false,false);}
    private static int pos,neg;
    private static void check(boolean exp,Group old,Group replacement,Phase phase,boolean count,boolean unique){
        if(pair(PANE,0,old,replacement,phase,OLD,NEW,count,unique)!=exp)throw new AssertionError("REPLACE_FIELD_POLICY");
        if(exp)pos++;else neg++;
    }
    private static void no(Group old,Group replacement){check(false,old,replacement,Phase.EMPTY,true,true);}
    public static void main(String[] args){
        Group old=g(false,""),replacement=g(true,"");
        check(true,old,replacement,Phase.EMPTY,true,true);
        check(true,g(false,OLD),replacement,Phase.OLD,true,true);
        check(true,g(false,OLD),g(true,NEW),Phase.BOTH,true,true);
        no(replacement,old);no(null,replacement);no(old,null);
        check(false,old,replacement,Phase.EMPTY,false,true);check(false,old,replacement,Phase.EMPTY,true,false);
        Shape o=owner(false),l=caption(false),f=field(false,"");
        no(new Group(o,l,f,f,false,true,true,true,true,true,true,true,true,false,false),replacement);
        no(new Group(o,l,f,f,true,false,true,true,true,true,true,true,true,false,false),replacement);
        no(new Group(o,l,f,f,true,true,false,true,true,true,true,true,true,false,false),replacement);
        no(new Group(o,l,f,f,true,true,true,false,true,true,true,true,true,false,false),replacement);
        no(new Group(o,l,f,f,true,true,true,true,false,true,true,true,true,false,false),replacement);
        no(new Group(o,l,f,f,true,true,true,true,true,false,true,true,true,false,false),replacement);
        no(new Group(o,l,f,f,true,true,true,true,true,true,false,true,true,false,false),replacement);
        no(group(n("foreign","android.view.View",EXISTING_GROUP,null,null,OLD_OWNER,0,true,false,false),l,f),replacement);
        no(group(n(APP,"android.view.View","wrong_tag",null,null,OLD_OWNER,0,true,false,false),l,f),replacement);
        no(group(n(APP,"android.view.View",REPLACEMENT_GROUP,null,null,OLD_OWNER,0,true,false,false),l,f),replacement);
        no(group(n(APP,"android.view.View",EXISTING_GROUP,null,null,OLD_OWNER,0,true,true,false),l,f),replacement);
        no(group(o,n(APP,"android.widget.TextView",null,null,REPLACEMENT_LABEL,OLD_CAPTION,0,true,false,false),f),replacement);
        no(group(o,n("foreign","android.widget.TextView",null,null,EXISTING_LABEL,OLD_CAPTION,0,true,false,false),f),replacement);
        no(group(o,n(APP,"android.widget.TextView",null,null,EXISTING_LABEL,new Box(10,285,900,320),0,true,false,false),f),replacement);
        no(group(o,n(APP,"android.widget.TextView",null,null,EXISTING_LABEL,new Box(10,350,900,380),0,true,false,false),f),replacement);
        no(group(o,n(APP,"android.widget.TextView",null,null,EXISTING_LABEL,OLD_CAPTION,0,true,true,false),f),replacement);
        no(group(o,l,n(APP,FIELD,REPLACEMENT_FIELD,EXISTING_LABEL,"",OLD_INPUT,0,true,true,false)),replacement);
        no(group(o,l,n(APP,FIELD,EXISTING_FIELD,REPLACEMENT_LABEL,"",OLD_INPUT,0,true,true,false)),replacement);
        no(group(o,l,n(APP,FIELD,EXISTING_FIELD,null,"",OLD_INPUT,0,true,true,false)),replacement);
        Shape real=n(APP,FIELD,EXISTING_FIELD,null,"",OLD_INPUT,0,true,true,false),
            projected=n(APP,"android.view.View",null,EXISTING_LABEL,null,OLD_INPUT,0,true,false,false);
        check(true,new Group(o,l,real,projected,true,true,true,true,true,true,true,true,false,true,true),replacement,Phase.EMPTY,true,true);
        no(new Group(o,l,real,projected,true,true,true,true,true,true,true,false,false,true,true),replacement);
        no(new Group(o,l,real,projected,true,true,true,true,true,true,true,true,false,false,true),replacement);
        no(new Group(o,l,real,projected,true,true,true,true,true,true,true,true,false,true,false),replacement);
        no(new Group(o,l,f,projected,true,true,true,true,true,true,true,true,false,true,true),replacement);
        for(Shape bad:new Shape[]{
            n(APP,"android.view.View",null,EXISTING_LABEL,null,new Box(10,344,20,354),0,true,false,false),
            n(APP,"android.view.View",null,REPLACEMENT_LABEL,null,OLD_INPUT,0,true,false,false),
            n("foreign","android.view.View",null,EXISTING_LABEL,null,OLD_INPUT,0,true,false,false),
            n(APP,"android.view.View",null,EXISTING_LABEL,null,OLD_INPUT,1,true,false,false),
            n(APP,"android.view.View",null,EXISTING_LABEL,null,OLD_INPUT,0,true,true,false),
            n(APP,"android.view.View",null,EXISTING_LABEL,"text",OLD_INPUT,0,true,false,false),
            n(APP,"android.view.View","tag",EXISTING_LABEL,null,OLD_INPUT,0,true,false,false)})
            no(new Group(o,l,real,bad,true,true,true,true,true,true,true,true,false,true,true),replacement);

        no(group(o,l,n(APP,FIELD,EXISTING_FIELD,EXISTING_LABEL,"",OLD_INPUT,0,false,true,false)),replacement);
        no(group(o,l,n(APP,FIELD,EXISTING_FIELD,EXISTING_LABEL,"",OLD_INPUT,0,true,false,false)),replacement);
        no(group(o,l,n(APP,FIELD,EXISTING_FIELD,EXISTING_LABEL,"",OLD_INPUT,1,true,true,false)),replacement);
        no(group(o,l,n("foreign",FIELD,EXISTING_FIELD,EXISTING_LABEL,"",OLD_INPUT,0,true,true,false)),replacement);
        no(group(o,l,n(APP,"android.view.View",EXISTING_FIELD,EXISTING_LABEL,"",OLD_INPUT,0,true,true,false)),replacement);
        no(group(o,l,n(APP,FIELD,EXISTING_FIELD,EXISTING_LABEL,"",new Box(10,344,900,510),0,true,true,false)),replacement);
        Group clipped=group(n(APP,"android.view.View",EXISTING_GROUP,null,null,new Box(10,10,900,500),0,true,false,false),l,f);
        no(clipped,replacement);
        if(!missingCaptionEdge(PANE,0,false,clipped.owner(),f,true,true,true,true,true))throw new AssertionError("EDGE_CAPTION_NAVIGATION");pos++;
        if(missingCaptionEdge(PANE,0,false,o,f,true,true,true,true,true))throw new AssertionError("INTERIOR_MISSING_CAPTION");neg++;
        for(int i=0;i<4;i++){
            boolean[] checks={true,true,true,true};checks[i]=false;
            if(missingCaptionEdge(PANE,0,false,clipped.owner(),f,checks[0],checks[1],checks[2],checks[3],true))throw new AssertionError("UNPROVED_EDGE_NAVIGATION");neg++;
        }
        if(missingCaptionEdge(PANE,0,false,clipped.owner(),field(true,""),true,true,true,true,true))throw new AssertionError("WRONG_EDGE_FIELD");neg++;
        if(missingCaptionEdge(PANE,1,false,clipped.owner(),f,true,true,true,true,true))throw new AssertionError("FOREIGN_EDGE_DISPLAY");neg++;
        if(!pairStructure(PANE,0,clipped,replacement,Phase.EMPTY,OLD,NEW,true,true))throw new AssertionError("CLIPPED_NAVIGATION_ONLY");pos++;
        no(old,g(true,null));no(g(false,null),replacement);
        no(g(false,OLD),replacement);no(old,g(true,NEW));
        check(false,g(false,""),g(true,OLD),Phase.OLD,true,true);
        check(false,g(false,OLD),g(true,OLD),Phase.OLD,true,true);
        check(false,g(false,OLD),g(true,"x"),Phase.OLD,true,true);
        check(false,g(false,NEW),g(true,OLD),Phase.BOTH,true,true);
        check(false,g(false,OLD),g(true,""),Phase.BOTH,true,true);
        check(false,g(false,OLD),g(true,"QA EPUB edit"),Phase.BOTH,true,true);
        if(!sameShape(f,field(false,OLD),true,false)||sameShape(f,field(false,OLD),true,true))throw new AssertionError("VALUE_CHANGE_ONLY");pos++;neg++;
        if(sameShape(f,field(true,""),false,false))throw new AssertionError("SWAPPED_TAG");neg++;
        if(sameShape(f,n(APP,FIELD,EXISTING_FIELD,EXISTING_LABEL,"",new Box(20,344,890,495),0,true,true,false),true,true))throw new AssertionError("BOUNDS_CHANGED");neg++;
        if(!flagsPreserved(66,66,2))throw new AssertionError("FLAGS_STABLE");pos++;
        for(int[] k:new int[][]{{64,64},{66,64},{66,2},{66,70},{0,0}})
            {if(flagsPreserved(k[0],k[1],2))throw new AssertionError("FLAGS_CHANGED");neg++;}
        if(missingCaptionEdge(PANE,0,false,clipped.owner(),f,true,true,true,true,false))throw new AssertionError("UNBOUND_SPOKEN_EDGE");neg++;
        AtomicInteger count=new AtomicInteger();
        once(old,()->old,(a,b)->a==b,b->count.incrementAndGet());if(count.get()!=1)throw new AssertionError("ONE_ACTION");pos++;
        for(Group changed:new Group[]{replacement,null,g(false,OLD)}){
            try{once(old,()->changed,(a,b)->a==b,b->count.incrementAndGet());throw new AssertionError("INPUT_NOT_REFUSED");}
            catch(AssertionError refusal){if(!"EPUB_FIELD_PAIR_UNSTABLE".equals(refusal.getMessage())||count.get()!=1)throw refusal;}neg++;
        }
        try{once(old,()->old,(a,b)->a==b,b->{count.incrementAndGet();throw new AssertionError("UNCERTAIN");});throw new AssertionError("ACTION_REPLAYED");}
        catch(AssertionError refusal){if(!"UNCERTAIN".equals(refusal.getMessage())||count.get()!=2)throw refusal;}neg++;
        System.out.println("EPUB_REPLACE_FIELD_POLICY_PASS="+(pos+neg)+" POSITIVE="+pos+" NEGATIVE="+neg);
    }
}
