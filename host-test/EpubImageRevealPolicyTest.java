package qa.officeshell.labqa;

import java.util.*;
import static qa.officeshell.labqa.EpubImageRevealPolicy.*;
import static qa.officeshell.labqa.EpubImageRevealPolicy.Marker.*;
import static qa.officeshell.labqa.EpubImageRevealPolicy.Move.*;

public final class EpubImageRevealPolicyTest {
    private static int count,positives,negatives;
    private static void good(boolean v){count++;positives++;if(!v)throw new AssertionError("REVEAL_POSITIVE_"+count);}
    private static void bad(boolean v){count++;negatives++;if(!v)throw new AssertionError("REVEAL_NEGATIVE_"+count);}
    private static Box b(int l,int t,int r,int d){return new Box(l,t,r,d);}
    private static final Box VIEW=b(0,0,1000,1000), FULL=b(100,100,900,580);
    private static Map<Marker,Box> map(Marker k,Box v){return new EnumMap<>(Map.of(k,v));}
    private static Map<Marker,Box> map(Marker k,Box v,Marker j,Box w){return new EnumMap<>(Map.of(k,v,j,w));}
    private static boolean moved(Map<Marker,Box> a,Map<Marker,Box> z,Set<Marker> same,Move m,boolean event){return progressed(VIEW,a,z,same,m,event);}
    public static void main(String[] args){
        // Fixed chapter order, and only conservative, vertically shortened edge evidence.
        good(direction(VIEW,map(ARABIC,b(100,100,900,140)),false)==DOWN);
        good(direction(VIEW,map(CAPTION,b(100,100,180,140)),false)==UP);
        good(direction(VIEW,map(IMAGE,b(100,0,900,300)),false)==UP);
        good(direction(VIEW,map(IMAGE,b(100,800,900,1000)),false)==DOWN);
        good(direction(VIEW,map(IMAGE,FULL),true)==DOWN);
        good(direction(VIEW,map(IMAGE,FULL,ACTION,b(100,940,900,1000)),true)==DOWN);
        bad(direction(VIEW,map(ARABIC,b(100,100,900,140),CAPTION,b(100,500,180,540)),false)==null);
        bad(direction(VIEW,Map.of(),false)==null);
        bad(direction(VIEW,map(IMAGE,FULL),false)==null);
        bad(direction(VIEW,map(IMAGE,b(100,100,900,500)),false)==null); // interior wrong ratio
        bad(direction(VIEW,map(IMAGE,b(100,0,900,1000)),false)==null); // both edges / wrong ratio
        bad(direction(VIEW,map(IMAGE,b(100,0,270,50)),false)==null); // width too small
        bad(direction(VIEW,map(IMAGE,b(100,0,900,700)),false)==null); // excess height, not vertical clip
        bad(direction(VIEW,map(IMAGE,b(0,0,800,300)),false)==null); // horizontal edge ambiguity
        bad(direction(VIEW,map(IMAGE,b(100,0,900,300),ACTION,b(100,900,900,1000)),true)==null); // opposite edges
        bad(direction(VIEW,map(IMAGE,FULL,ACTION,b(100,600,900,660)),true)==null); // interior action not accepted must not move
        bad(direction(VIEW,map(IMAGE,b(100,0,900,480)),true)==null); // no room to retain full image
        bad(direction(VIEW,map(CAPTION,b(100,-1,180,60)),false)==null);
        bad(direction(VIEW,map(CAPTION,b(100,100,180,150),ARABIC,b(100,200,900,240)),false)==null); // order inversion
        bad(direction(VIEW,map(ARABIC,b(100,100,900,500),CAPTION,b(100,490,180,540)),false)==null); // overlap
        Map<Marker,Box> a=map(HEADING,b(150,200,350,240),EDIT,b(150,300,400,340));
        Map<Marker,Box> down=map(HEADING,b(150,100,350,140),EDIT,b(150,200,400,240));
        Map<Marker,Box> up=map(HEADING,b(150,300,350,340),EDIT,b(150,400,400,440));
        Set<Marker> both=Set.of(HEADING,EDIT);
        good(moved(a,down,both,DOWN,false)); // false event but actual coherent movement
        good(moved(a,down,both,DOWN,true)); // true contributes no additional proof
        good(moved(a,up,both,UP,false));
        good(moved(a,map(HEADING,b(150,198,350,238)),Set.of(HEADING),DOWN,false)); // exact 2px
        bad(moved(a,a,both,DOWN,true)==false); // true, no movement
        bad(moved(a,up,both,DOWN,false)==false);
        bad(moved(a,down,both,UP,true)==false);
        bad(moved(a,map(HEADING,b(150,199,350,239)),Set.of(HEADING),DOWN,false)==false); // jitter
        bad(moved(a,map(HEADING,b(150,100,350,140),EDIT,b(150,199,400,239)),both,DOWN,false)==false); // drift
        bad(moved(a,map(HEADING,b(150,100,350,141)),Set.of(HEADING),DOWN,false)==false); // changed height
        bad(moved(a,map(HEADING,b(151,100,351,140)),Set.of(HEADING),DOWN,false)==false); // horizontal translation
        bad(moved(a,map(HEADING,b(150,100,349,140)),Set.of(HEADING),DOWN,false)==false); // changed right edge
        bad(moved(a,map(HEADING,b(150,0,350,40)),Set.of(HEADING),DOWN,false)==false); // clip boundary
        bad(moved(map(HEADING,b(0,200,200,240)),map(HEADING,b(0,100,200,140)),Set.of(HEADING),DOWN,false)==false);
        bad(moved(a,map(CAPTION,b(150,100,350,140)),Set.of(),DOWN,false)==false); // no common marker
        bad(moved(a,down,Set.of(HEADING),DOWN,false)==false); // one source changed or stale
        bad(moved(a,down,Set.of(),DOWN,false)==false);
        bad(moved(a,down,Set.of(HEADING,EDIT,ARABIC),DOWN,false)==false);
        bad(moved(a,down,null,DOWN,false)==false);
        bad(moved(a,down,both,null,false)==false);
        bad(progressed(b(0,0,1000,150),a,down,both,DOWN,false)==false); // viewport too short
        bad(progressed(null,a,down,both,DOWN,false)==false);
        bad(moved(a,map(EDIT,b(150,100,400,140),HEADING,b(150,200,350,240)),both,DOWN,false)==false); // order inversion
        bad(moved(a,map(HEADING,b(150,100,350,140),EDIT,b(150,130,400,170)),both,DOWN,false)==false); // overlap
        bad(moved(a,map(HEADING,b(150,100,350,140),EDIT,b(150,260,400,300)),both,DOWN,false)==false); // unequal progress
        bad(moved(a,Map.of(),Set.of(),DOWN,true)==false);
        // The clipped image never supplies delta; the interior marker does.
        Map<Marker,Box> bottom=map(ARABIC,b(140,300,600,340),IMAGE,b(100,800,900,1000));
        Map<Marker,Box> bottomMoved=map(ARABIC,b(140,200,600,240),IMAGE,b(100,700,900,1000));
        Set<Marker> bottomKeys=Set.of(ARABIC,IMAGE);
        good(moved(bottom,bottomMoved,bottomKeys,DOWN,false)); // image remains bottom-clipped
        good(moved(bottom,map(ARABIC,b(140,200,600,240),IMAGE,b(100,700,900,950)),bottomKeys,DOWN,false)); // exits clip, compatible underlying B=1050
        Map<Marker,Box> top=map(IMAGE,b(100,0,900,300),CAPTION,b(140,600,350,640));
        Map<Marker,Box> topMoved=map(IMAGE,b(100,0,900,400),CAPTION,b(140,700,350,740));
        Set<Marker> topKeys=Set.of(IMAGE,CAPTION);
        good(moved(top,topMoved,topKeys,UP,false)); // remains top-clipped
        good(moved(map(IMAGE,b(100,50,900,450),CAPTION,b(140,600,350,640)),map(IMAGE,b(100,0,900,350),CAPTION,b(140,500,350,540)),topKeys,DOWN,false)); // enters top clip
        bad(!moved(map(IMAGE,b(100,800,900,1000)),map(IMAGE,b(100,700,900,1000)),Set.of(IMAGE),DOWN,false)); // no surviving interior witness
        bad(!moved(bottom,bottomMoved,Set.of(ARABIC),DOWN,false)); // stale or replaced clipped source
        bad(!moved(bottom,map(ARABIC,b(140,200,600,240),IMAGE,b(100,740,900,1000)),bottomKeys,DOWN,false)); // clipped top coordinate inconsistent with delta
        bad(!moved(bottom,map(ARABIC,b(140,200,600,240),IMAGE,b(100,830,900,1000)),bottomKeys,DOWN,false)); // wrong sign
        bad(!moved(bottom,map(ARABIC,b(140,200,600,240),IMAGE,b(100,700,900,850)),bottomKeys,DOWN,false)); // old clipped B>=1000, new exact B=950 impossible
        bad(!moved(top,map(IMAGE,b(100,0,900,340),CAPTION,b(140,700,350,740)),topKeys,UP,false)); // incompatible unclipped bottom
        good(moved(top,map(IMAGE,b(100,50,900,400),CAPTION,b(140,700,350,740)),topKeys,UP,false)); // exits top clip with compatible underlying T=-50
        bad(!moved(top,map(IMAGE,b(100,150,900,400),CAPTION,b(140,700,350,740)),topKeys,UP,false)); // before T<=0, new exact T=50 impossible
        bad(!moved(bottom,map(ARABIC,b(140,200,600,240),IMAGE,b(100,0,900,1000)),bottomKeys,DOWN,false)); // both sides clipped / overlap
        bad(!moved(bottom,map(ARABIC,b(140,200,600,240),IMAGE,b(0,700,800,1000)),bottomKeys,DOWN,false)); // horizontal clipping/shift
        bad(!moved(bottom,bottomMoved,Set.of(ARABIC,IMAGE,CAPTION),DOWN,false)); // extra source witness fails
        // Actual screenshot/click wrappers must not execute any operation
        // after a failed pre-action scope binding. Screenshot requires an
        // agreeing postbinding as well. A click has no replay.
        List<String> calls=new ArrayList<>();Object witness=new Object();
        boundScreenshot(()->{calls.add("bind");return witness;},w->{if(w!=witness)throw new AssertionError("WRONG_BINDING");calls.add("shot");});
        good(calls.equals(List.of("bind","shot","bind")));
        calls.clear();boolean refused=false;
        try{boundScreenshot(()->{calls.add("scopeChanged");return null;},w->calls.add("shot"));}catch(AssertionError expected){refused="EPUB_IMAGE_GATE".equals(expected.getMessage());}
        bad(refused&&calls.equals(List.of("scopeChanged")));
        calls.clear();refused=false;
        try{boundScreenshot(()->{calls.add("bind");return calls.size()==1?witness:null;},w->calls.add("shot"));}catch(AssertionError expected){refused="EPUB_IMAGE_GATE".equals(expected.getMessage());}
        bad(refused&&calls.equals(List.of("bind","shot","bind")));
        calls.clear();refused=false;
        try{boundClick(()->{calls.add("scopeChanged");return null;},w->calls.add("click"));}catch(AssertionError expected){refused="EPUB_IMAGE_GATE".equals(expected.getMessage());}
        bad(refused&&calls.equals(List.of("scopeChanged")));
        calls.clear();refused=false;
        try{boundClick(()->{calls.add("stale");throw new AssertionError("stale");},w->calls.add("click"));}catch(AssertionError expected){refused="stale".equals(expected.getMessage());}
        bad(refused&&calls.equals(List.of("stale")));
        calls.clear();refused=false;
        try{boundScreenshot(()->{calls.add("bind");if(calls.size()>1)throw new AssertionError("changed scope");return witness;},w->calls.add("shot"));}catch(AssertionError expected){refused="changed scope".equals(expected.getMessage());}
        bad(refused&&calls.equals(List.of("bind","shot","bind")));
        calls.clear();boundClick(()->{calls.add("bind");return witness;},w->{if(w!=witness)throw new AssertionError("WRONG_BINDING");calls.add("click");});
        good(calls.equals(List.of("bind","click")));
        calls.clear();refused=false;
        try{boundClick(()->{calls.add("bind");return witness;},w->{calls.add("uncertainClick");throw new AssertionError("uncertain");});}catch(AssertionError expected){refused="uncertain".equals(expected.getMessage());}
        bad(refused&&calls.equals(List.of("bind","uncertainClick")));
        if(negatives<27)throw new AssertionError("NEGATIVE_INVENTORY");
        System.out.println("EPUB_IMAGE_REVEAL_POLICY_PASS="+count+" POSITIVE="+positives+" NEGATIVE="+negatives);
    }
}
