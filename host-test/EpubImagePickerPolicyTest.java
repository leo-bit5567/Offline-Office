package qa.officeshell.labqa;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import static qa.officeshell.labqa.EpubImagePickerPolicy.*;
/** Pinned source-shape and one-click host controls; no device simulation. */
public final class EpubImagePickerPolicyTest {
    private static final String PKG="com.google.android.documentsui",NS="com.android.documentsui";
    private static final String FILE="wrong-dimensions.png";
    private static final EpubImageRevealPolicy.Box LIST_BOX=new EpubImageRevealPolicy.Box(0,400,944,1750),
      ROW_BOX=new EpubImageRevealPolicy.Box(0,600,944,792),TITLE_BOX=new EpubImageRevealPolicy.Box(210,650,650,705),
      MENU_BOX=new EpubImageRevealPolicy.Box(750,250,920,350),ACTION_BOX=new EpubImageRevealPolicy.Box(800,260,915,340);
    private static Shape n(String pkg,String cls,String res,String desc,String text,EpubImageRevealPolicy.Box b,int display,boolean enabled,boolean click,boolean scroll,boolean selected){
        return new Shape(pkg,cls,res,desc,text,b,display,enabled,click,scroll,selected);
    }
    private static Shape list(){return n(PKG,"androidx.recyclerview.widget.RecyclerView",NS+":id/dir_list",null,null,LIST_BOX,0,true,false,false,false);}
    private static Shape row(){return n(PKG,LINEAR,NS+":id/item_root",null,null,ROW_BOX,0,true,true,false,false);}
    private static Shape title(){return n(PKG,"android.widget.TextView",TITLE,null,FILE,TITLE_BOX,0,true,false,false,false);}
    private static Shape wrapper(EpubImageRevealPolicy.Box b){return n(PKG,LINEAR,null,null,null,b,0,true,false,false,false);}
    private static Shape menu(){return n(PKG,"androidx.appcompat.widget.LinearLayoutCompat",NS+":id/sub_menu",null,null,MENU_BOX,0,true,false,false,false);}
    private static Shape button(boolean list){return n(PKG,"android.widget.TextView",NS+":id/"+(list?LIST:GRID),list?"List view":"Grid view",null,ACTION_BOX,0,true,true,false,false);}
    private static int pos,neg;
    private static void check(boolean expected,Shape list,Shape row,Shape title,List<Shape> wrappers,boolean... gates){
        if(EpubImagePickerPolicy.row(PKG,FILE,list,row,title,wrappers,gates[0],gates[1],gates[2],gates[3],gates[4],gates[5],gates[6])!=expected)
            throw new AssertionError("PICKER_ROW_POLICY");
        if(expected)pos++;else neg++;
    }
    private static boolean[] good(){return new boolean[]{true,true,true,true,true,true,true};}
    private static void no(Shape l,Shape r,Shape t,List<Shape> w){check(false,l,r,t,w,good());}
    public static void main(String[] args){
        Shape l=list(),r=row(),t=title(),menu=menu(),listButton=button(true),gridButton=button(false);
        Shape w1=wrapper(new EpubImageRevealPolicy.Box(200,645,680,710)),
              w2=wrapper(new EpubImageRevealPolicy.Box(190,620,720,740)),w3=wrapper(ROW_BOX);
        check(true,l,r,t,List.of(w1,w2,w3),good()); // exact depth 4
        check(true,l,r,t,List.of(w2,w3),good()); // flattened source wrappers only
        check(true,l,r,t,List.of(),good());
        for(int i=0;i<7;i++){boolean[] g=good();g[i]=false;check(false,l,r,t,List.of(w1,w2,w3),g);}
        no(l,r,t,List.of(w1,w2,w3,w3)); // arbitrary deeper ancestor
        no(l,r,t,List.of(w2,w1,w3)); // impossible containment ordering
        no(l,r,t,List.of(n(PKG,LINEAR,NS+":id/preview_icon",null,null,w1.box(),0,true,false,false,false),w2,w3));
        no(l,r,t,List.of(n(PKG,"android.widget.FrameLayout",null,null,null,w1.box(),0,true,false,false,false),w2,w3));
        no(l,r,t,List.of(n(PKG,LINEAR,null,null,null,w1.box(),0,true,true,false,false),w2,w3));
        no(l,r,t,List.of(n(PKG,LINEAR,null,null,null,w1.box(),0,true,false,true,false),w2,w3));
        no(l,r,t,List.of(n("foreign",LINEAR,null,null,null,w1.box(),0,true,false,false,false),w2,w3));
        no(l,r,n(PKG,"android.widget.TextView",NS+":id/preview_icon",null,FILE,TITLE_BOX,0,true,false,false,false),List.of());
        no(l,r,n(PKG,"android.widget.TextView",TITLE,null,"replacement.png",TITLE_BOX,0,true,false,false,false),List.of());
        no(l,r,n("foreign","android.widget.TextView",TITLE,null,FILE,TITLE_BOX,0,true,false,false,false),List.of());
        no(l,r,n(PKG,"android.widget.TextView",TITLE,null,FILE,TITLE_BOX,1,true,false,false,false),List.of());
        no(l,r,n(PKG,"android.widget.TextView",TITLE,null,FILE,TITLE_BOX,0,false,false,false,false),List.of());
        no(l,r,n(PKG,"android.widget.ImageView",TITLE,null,FILE,TITLE_BOX,0,true,false,false,false),List.of());
        no(l,r,n(PKG,"android.widget.TextView",TITLE,null,FILE,new EpubImageRevealPolicy.Box(210,600,650,705),0,true,false,false,false),List.of()); // clip to row edge
        no(l,n(PKG,LINEAR,null,null,null,ROW_BOX,0,true,true,false,false),t,List.of()); // sw720 no tagged item_root
        no(l,n(PKG,"com.google.android.material.card.MaterialCardView",NS+":id/item_root",null,null,ROW_BOX,0,true,true,false,false),t,List.of()); // ordinary grid
        no(l,n(PKG,LINEAR,NS+":id/item_root",FILE+" size date",null,ROW_BOX,0,true,true,false,false),n(PKG,"android.widget.TextView",TITLE,null,null,TITLE_BOX,0,true,false,false,false),List.of()); // photo display desc never substitutes
        no(l,n(PKG,LINEAR,NS+":id/item_root",null,null,ROW_BOX,0,false,true,false,false),t,List.of());
        no(l,n(PKG,LINEAR,NS+":id/item_root",null,null,ROW_BOX,0,true,false,false,false),t,List.of());
        no(l,n(PKG,LINEAR,NS+":id/item_root",null,null,ROW_BOX,0,true,true,true,false),t,List.of());
        no(l,n(PKG,LINEAR,NS+":id/item_root",null,null,ROW_BOX,0,true,true,false,true),t,List.of());
        no(l,n(PKG,LINEAR,NS+":id/item_root",null,null,new EpubImageRevealPolicy.Box(0,600,944,740),0,true,true,false,false),t,List.of()); // 72dp+divider min
        no(l,n(PKG,LINEAR,NS+":id/item_root",null,null,new EpubImageRevealPolicy.Box(0,600,944,1750),0,true,true,false,false),t,List.of()); // clipped lower edge
        no(n(PKG,"androidx.recyclerview.widget.RecyclerView",NS+":id/roots_list",null,null,LIST_BOX,0,true,false,false,false),r,t,List.of());
        Shape first=n(PKG,LINEAR,NS+":id/item_root",null,null,new EpubImageRevealPolicy.Box(0,400,944,592),0,true,true,false,false),
              firstTitle=n(PKG,"android.widget.TextView",TITLE,null,FILE,new EpubImageRevealPolicy.Box(210,450,650,505),0,true,false,false,false);
        check(true,l,first,firstTitle,List.of(),good()); // full first row, non-scrolling list
        no(n(PKG,"androidx.recyclerview.widget.RecyclerView",NS+":id/dir_list",null,null,LIST_BOX,0,true,false,true,false),first,firstTitle,List.of());
        if(mode(PKG,menu,listButton,1,0,true,true)!=Mode.GRID||mode(PKG,menu,gridButton,0,1,true,true)!=Mode.LIST)throw new AssertionError("MODE_INVERSE");pos+=2;
        for(int[] counts:new int[][]{{0,0},{1,1},{2,0},{0,2},{0,1}}){if(mode(PKG,menu,listButton,counts[0],counts[1],true,true)!=null)throw new AssertionError("MODE_AMBIGUOUS");neg++;}
        for(Shape bad:List.of(n(PKG,"android.widget.TextView",NS+":id/sub_menu_list","Grid view",null,ACTION_BOX,0,true,true,false,false),
                n(PKG,"android.widget.TextView",NS+":id/sub_menu_list","List view","Other",ACTION_BOX,0,true,true,false,false),
                n("foreign","android.widget.TextView",NS+":id/sub_menu_list","List view",null,ACTION_BOX,0,true,true,false,false),
                n(PKG,"android.widget.TextView",NS+":id/sub_menu_list","List view",null,ACTION_BOX,1,true,true,false,false),
                n(PKG,"android.widget.TextView",NS+":id/sub_menu_list","List view",null,ACTION_BOX,0,false,true,false,false),
                n(PKG,"android.widget.TextView",NS+":id/sub_menu_list","List view",null,ACTION_BOX,0,true,false,false,false)))
            {if(mode(PKG,menu,bad,1,0,true,true)!=null)throw new AssertionError("MODE_BAD_ACTION");neg++;}
        if(mode(PKG,menu,listButton,1,0,false,true)!=null||mode(PKG,menu,listButton,1,0,true,false)!=null)throw new AssertionError("MODE_BAD_SCOPE");neg+=2;
        Shape collapse=n(PKG,"android.widget.FrameLayout",NS+":id/collapsing_toolbar",null,null,new EpubImageRevealPolicy.Box(0,0,944,400),0,true,false,false,false),
              nest=n(PKG,"android.widget.ScrollView",null,null,null,new EpubImageRevealPolicy.Box(0,100,944,400),0,true,false,true,false);
        if(!appBarPath(List.of(nest,collapse),true)||!appBarPath(List.of(collapse),false)||!appBarPath(List.of(),true))throw new AssertionError("HEADER_PATH");pos+=3;
        if(appBarPath(List.of(collapse,nest),true)||appBarPath(List.of(nest),false)||appBarPath(List.of(w1),true))throw new AssertionError("HEADER_BAD_PATH");neg+=3;
        if(sameShape(r,n(PKG,LINEAR,NS+":id/item_root",null,null,new EpubImageRevealPolicy.Box(0,590,944,802),0,true,true,false,false),true))throw new AssertionError("SAME_CENTER_CHANGED_RECT");neg++;
        String rootTitle="QA EPUB image fixtures";
        Shape toolbar=n(PKG,"androidx.appcompat.widget.Toolbar",NS+":id/toolbar",null,null,new EpubImageRevealPolicy.Box(10,10,934,120),0,true,false,false,false);
        Shape toolbarTitle=n(PKG,"android.widget.TextView",NS+":id/searchbar_title",null,rootTitle,new EpubImageRevealPolicy.Box(55,28,700,100),0,true,false,false,false);
        Shape breadcrumb=n(PKG,"android.widget.TextView",NS+":id/breadcrumb_text",null,rootTitle,new EpubImageRevealPolicy.Box(40,130,700,160),0,true,false,false,false);
        List<Shape> outsideAndToolbar=List.of(toolbarTitle,breadcrumb);
        // The exact same root text exists twice globally by pinned source;
        // only its one positively owned Toolbar child is a candidate.
        int toolbarOwnedCount=(int)outsideAndToolbar.stream().filter(x->x.box().within(toolbar.box())).count();
        if(outsideAndToolbar.size()!=2||toolbarOwnedCount!=1||!toolbarTitle(PKG,toolbar,toolbarTitle,rootTitle,toolbarOwnedCount,true,true))throw new AssertionError("ROOT_BREADCRUMB_DUPLICATE");pos++;
        if(toolbarTitle(PKG,toolbar,breadcrumb,rootTitle,1,true,true))throw new AssertionError("BREADCRUMB_SUBSTITUTION");neg++;
        if(toolbarTitle(PKG,toolbar,toolbarTitle,rootTitle,2,true,true)||toolbarTitle(PKG,toolbar,toolbarTitle,rootTitle,0,true,true))throw new AssertionError("TOOLBAR_DUPLICATE_OR_MISSING");neg+=2;
        if(toolbarTitle(PKG,toolbar,toolbarTitle,rootTitle,1,false,true)||toolbarTitle(PKG,toolbar,toolbarTitle,rootTitle,1,true,false))throw new AssertionError("STALE_OR_FOREIGN_ROOT_SOURCE");neg+=2;
        if(toolbarTitle(PKG,toolbar,n("foreign","android.widget.TextView",NS+":id/searchbar_title",null,rootTitle,toolbarTitle.box(),0,true,false,false,false),rootTitle,1,true,true))throw new AssertionError("FOREIGN_TITLE");neg++;
        if(toolbarTitle(PKG,toolbar,toolbarTitle,"another root",1,true,true))throw new AssertionError("SWAPPED_ROOT");neg++;
        if(!fileTitleCounts(1,1,1))throw new AssertionError("FILE_COUNTS");pos++;
        for(int[] counts:new int[][]{{2,1,2},{1,2,1},{1,1,2},{0,1,1},{1,0,1},{1,1,0}})
            {if(fileTitleCounts(counts[0],counts[1],counts[2]))throw new AssertionError("FILE_GLOBAL_DUPLICATE_OR_MISSING");neg++;}
        Point hit=center(TITLE_BOX);AtomicInteger count=new AtomicInteger();
        clickExactly(LIST_BOX,ROW_BOX,TITLE_BOX,()->hit,()->TITLE_BOX,()->ROW_BOX,p->{count.incrementAndGet();return p;});
        if(count.get()!=1)throw new AssertionError("SINGLE_CLICK");pos++;
        for(int k=0;k<3;k++){
            final int x=k;
            try{clickExactly(LIST_BOX,ROW_BOX,TITLE_BOX,()->x==0?new Point(hit.x()+1,hit.y()):hit,
                    ()->x==1?new EpubImageRevealPolicy.Box(200,649,660,706):TITLE_BOX,
                    ()->x==2?new EpubImageRevealPolicy.Box(0,590,944,802):ROW_BOX,p->{count.incrementAndGet();return p;});throw new AssertionError("STALE_CLICK");}
            catch(AssertionError reject){if(!"EPUB_IMAGE_GATE".equals(reject.getMessage())||count.get()!=1)throw reject;}neg++;
        }
        try{clickExactly(LIST_BOX,ROW_BOX,TITLE_BOX,()->hit,()->TITLE_BOX,()->ROW_BOX,p->{count.incrementAndGet();return new Point(p.x()+1,p.y());});throw new AssertionError("CLIP_ACCEPTED");}
        catch(AssertionError reject){if(!"EPUB_IMAGE_GATE".equals(reject.getMessage())||count.get()!=2)throw reject;}neg++;
        try{clickExactly(LIST_BOX,ROW_BOX,TITLE_BOX,()->hit,()->TITLE_BOX,()->ROW_BOX,p->{count.incrementAndGet();throw new AssertionError("UNCERTAIN");});throw new AssertionError("REPLAY");}
        catch(AssertionError reject){if(!"UNCERTAIN".equals(reject.getMessage())||count.get()!=3)throw reject;}neg++;
        System.out.println("EPUB_IMAGE_PICKER_POLICY_PASS="+(pos+neg)+" POSITIVE="+pos+" NEGATIVE="+neg);
    }
}
