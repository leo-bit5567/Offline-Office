package qa.officeshell.labqa;

import android.content.Context;
import android.content.Intent;
import android.provider.DocumentsContract;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.*;
import java.io.*;
import java.util.*;
import java.util.function.Predicate;
import org.junit.*;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import static qa.officeshell.labqa.QaTrace.Stage.*;
import static qa.officeshell.labqa.QaTrace.Reason.*;

/** Actual native notebook UI and system SAF, synthetic-only fresh emulator. */
@RunWith(AndroidJUnit4.class)
public final class NotebookUiTest {
    private static final String APP=ControlProvider.CANDIDATE,TEST="qa.officeshell.labqa.junit";
    private static final String CANVAS="Editable handwriting canvas",SAVED="Saved on this device";
    private static final long WAIT=30000;
    private static final String NOTE="QA page note العربية",EDITED="QA imported note جديد";
    private Context app;private UiDevice device;private File root;private QaNativeLaunch nativeLaunch;
    @Rule public final QaTrace trace;
    public NotebookUiTest(){this(new QaTrace(QaTrace.Group.NOTEBOOK));}
    NotebookUiTest(QaTrace dedicatedTrace){this.trace=Objects.requireNonNull(dedicatedTrace);}

    static final class Saved {
        final long generation;final byte[] bytes;final NotebookIndependent.Book book;
        Saved(long g,byte[] b)throws IOException{generation=g;bytes=b;book=NotebookIndependent.decode(b);}
    }
    static final class Export {
        final String id,name;final byte[] bytes;
        Export(String i,String n,byte[] b){id=i;name=n;bytes=b;}
    }

    @Before public void setup() throws Exception {
        DocxSmokeTest identity=new DocxSmokeTest();identity.setup(trace);identity.identity(trace);nativeLaunch=new QaNativeLaunch(identity);
        app=InstrumentationRegistry.getInstrumentation().getTargetContext();
        device=UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
        root=new File(app.getNoBackupFilesDir(),"notebook-library-v2");
        // Test controller only; no document URI. Normal launcher opens actual app home.
        device.pressHome();
        trace.stage(NATIVE_CONTROL);nativeLaunch.controlOnly();
        trace.stage(NATIVE_HOME);nativeLaunch.home();
        awaitNotebookHome();
    }
    private static final String HOME_TAG="office_home",NAV_NOTEBOOKS_TAG="nav_notebooks",COMPACT_NAV_TAG="compact_navigation_bar";
    private static final class HomeNode {
        final QaNotebookHomePolicy.State state;final UiObject2 object;final Rect bounds;
        final String witness;
        HomeNode(QaNotebookHomePolicy.State s,UiObject2 o,Rect b,String w){state=s;object=o;bounds=b;witness=w;}
    }
    private static final class HomeObservation {
        final QaNotebookHomePolicy.Observation policy;final HomeNode nav,library;
        HomeObservation(QaNotebookHomePolicy.Observation p,HomeNode n,HomeNode l){policy=p;nav=n;library=l;}
        HomeNode action(QaNotebookHomePolicy.Route route){return route==QaNotebookHomePolicy.Route.ENTER_NOTEBOOKS?nav:library;}
    }
    private static HomeNode state(QaNotebookHomePolicy.State s){return new HomeNode(s,null,null,"");}
    private static HomeNode absentHomeNode(){return state(QaNotebookHomePolicy.State.ABSENT);}
    private static boolean inside(Rect b,Rect within){
        return b!=null&&within!=null&&QaNotebookHomePolicy.inside(b.left,b.top,b.right,b.bottom,within.left,within.top,within.right,within.bottom);
    }
    private HomeNode exactNode(List<UiObject2> nodes,Rect boundary,String exactTag) {
        if(nodes.isEmpty())return absentHomeNode();
        if(nodes.size()!=1)return state(QaNotebookHomePolicy.State.AMBIGUOUS);
        UiObject2 o=nodes.get(0);Rect b=o.getVisibleBounds();
        if(!APP.equals(o.getApplicationPackage())||(exactTag!=null&&!exactTag.equals(o.getResourceName())))
            return state(QaNotebookHomePolicy.State.BAD_LABEL);
        if(!inside(b,boundary))return state(QaNotebookHomePolicy.State.BAD_GEOMETRY);
        return new HomeNode(QaNotebookHomePolicy.State.READY,o,new Rect(b),exactTag==null?"TEXT":exactTag);
    }
    private HomeNode ownedChild(HomeNode parent,String tag){
        if(parent.state!=QaNotebookHomePolicy.State.READY)return state(QaNotebookHomePolicy.State.BAD_CHILD);
        HomeNode global=exactNode(device.findObjects(By.pkg(APP).res(tag)),parent.bounds,tag);
        if(global.state!=QaNotebookHomePolicy.State.READY)return global;
        HomeNode child=exactNode(parent.object.findObjects(By.pkg(APP).res(tag)),parent.bounds,tag);
        if(child.state!=QaNotebookHomePolicy.State.READY||!global.bounds.equals(child.bounds))
            return state(QaNotebookHomePolicy.State.BAD_CHILD);
        return global;
    }
    // Material Button / selectable NavigationBarItem can expose their text
    // either merged on the actionable node or as a separate child. Project
    // an exact unique visible label to its nearest enabled clickable ancestor
    // only within the known native surface, at most three parents.
    private HomeNode labelAction(HomeNode label,Rect boundary,String exactText,String stopTag,String witness){
        if(label.state!=QaNotebookHomePolicy.State.READY)return label;
        if(!exactText.equals(label.object.getText()))return state(QaNotebookHomePolicy.State.BAD_LABEL);
        UiObject2 n=label.object;
        for(int depth=0;n!=null&&depth<=3;depth++){
            Rect b=n.getVisibleBounds();String tag=n.getResourceName();
            if(!APP.equals(n.getApplicationPackage()))return state(QaNotebookHomePolicy.State.BAD_LABEL);
            if(!inside(b,boundary)||!inside(label.bounds,b))return state(QaNotebookHomePolicy.State.BAD_GEOMETRY);
            boolean atBoundary=stopTag!=null&&stopTag.equals(tag);
            if(atBoundary)return state(QaNotebookHomePolicy.State.BAD_CHILD);
            if(n.isClickable()){
                if(!n.isEnabled())return state(QaNotebookHomePolicy.State.DISABLED);
                if(!QaNotebookHomePolicy.exactLabelAncestor(depth,true,true,true,true,true,false))
                    return state(QaNotebookHomePolicy.State.BAD_CHILD);
                return new HomeNode(QaNotebookHomePolicy.State.READY,n,new Rect(b),witness);
            }
            n=n.getParent();
        }
        return state(QaNotebookHomePolicy.State.NOT_CLICKABLE);
    }
    private HomeNode homeText(String label,Rect screen,boolean action){
        HomeNode n=exactNode(device.findObjects(By.pkg(APP).text(label)),screen,null);
        if(n.state!=QaNotebookHomePolicy.State.READY)return n;
        if(!label.equals(n.object.getText()))return state(QaNotebookHomePolicy.State.BAD_LABEL);
        if(!action)return n;
        return labelAction(n,screen,label,null,"TEXT");
    }
    private boolean exactTagInBar(HomeNode bar,HomeNode tagged){
        if(bar.state!=QaNotebookHomePolicy.State.READY||tagged.state!=QaNotebookHomePolicy.State.READY)return false;
        HomeNode member=exactNode(bar.object.findObjects(By.pkg(APP).res(NAV_NOTEBOOKS_TAG)),bar.bounds,NAV_NOTEBOOKS_TAG);
        return member.state==QaNotebookHomePolicy.State.READY&&tagged.bounds.equals(member.bounds);
    }
    private HomeNode navigation(HomeNode home){
        if(home.state!=QaNotebookHomePolicy.State.READY)return absentHomeNode();
        HomeNode tagged=ownedChild(home,NAV_NOTEBOOKS_TAG);
        if(tagged.state==QaNotebookHomePolicy.State.READY){
            // Exact tagged clickable node may merge label semantics or expose
            // one visible exact child. Require the actual tag membership.
            if("Notebooks".equals(tagged.object.getText())){
                if(tagged.object.isClickable()){
                    if(!tagged.object.isEnabled())return state(QaNotebookHomePolicy.State.DISABLED);
                    return tagged;
                }
                // A label/tag-only child can map to a nearest selectable
                // ancestor only inside the exact compact navigation bar.
                HomeNode bar=ownedChild(home,COMPACT_NAV_TAG);
                if(!exactTagInBar(bar,tagged))return state(QaNotebookHomePolicy.State.BAD_CHILD);
                return labelAction(tagged,bar.bounds,"Notebooks",COMPACT_NAV_TAG,"TAG_PARENT");
            }
            HomeNode lab=exactNode(tagged.object.findObjects(By.pkg(APP).text("Notebooks")),tagged.bounds,null);
            if(lab.state!=QaNotebookHomePolicy.State.READY)return state(lab.state==QaNotebookHomePolicy.State.ABSENT?QaNotebookHomePolicy.State.BAD_LABEL:lab.state);
            if(tagged.object.isClickable()){
                if(!tagged.object.isEnabled())return state(QaNotebookHomePolicy.State.DISABLED);
                return tagged;
            }
            // Do not jump to another text target when the exact tag is present.
            HomeNode bar=ownedChild(home,COMPACT_NAV_TAG);
            if(!exactTagInBar(bar,tagged))return state(QaNotebookHomePolicy.State.BAD_CHILD);
            HomeNode projected=labelAction(lab,bar.bounds,"Notebooks",COMPACT_NAV_TAG,"TAG_PARENT");
            // If tag is merely the inner label, the actionable ancestor must
            // physically contain that exact tag too.
            if(projected.state==QaNotebookHomePolicy.State.READY&&!inside(tagged.bounds,projected.bounds))
                return state(QaNotebookHomePolicy.State.BAD_CHILD);
            return projected;
        }
        if(tagged.state!=QaNotebookHomePolicy.State.ABSENT)return tagged;
        // Only when the raw nav item tag is genuinely absent, use the unique
        // exact Notebooks text under the one source-owned compact nav bar.
        // Never use a package-wide label or the Browse by format card.
        HomeNode bar=ownedChild(home,COMPACT_NAV_TAG);
        if(bar.state!=QaNotebookHomePolicy.State.READY)return state(bar.state==QaNotebookHomePolicy.State.ABSENT?QaNotebookHomePolicy.State.BAD_CHILD:bar.state);
        HomeNode label=exactNode(bar.object.findObjects(By.pkg(APP).text("Notebooks")),bar.bounds,null);
        return labelAction(label,bar.bounds,"Notebooks",COMPACT_NAV_TAG,"BAR_LABEL");
    }
    private HomeObservation observeNotebookHome() {
        HomeNode absent=absentHomeNode();
        if(!APP.equals(device.getCurrentPackageName()))return new HomeObservation(
                new QaNotebookHomePolicy.Observation(false,false,absent.state,absent.state,absent.state,
                        absent.state,absent.state,absent.state,absent.state),absent,absent);
        try{
            Rect screen=new Rect(0,0,device.getDisplayWidth(),device.getDisplayHeight());
            HomeNode home=exactNode(device.findObjects(By.pkg(APP).res(HOME_TAG)),screen,HOME_TAG);
            HomeNode nav=navigation(home);
            HomeNode create=homeText("New notebook",screen,true),importBook=homeText("Import",screen,true);
            HomeNode library=homeText("Library",screen,true),save=homeText("Save copy",screen,true);
            // The two labels must project to distinct actual controls, not
            // the same clickable aggregate or overlapping sibling target.
            if(create.bounds!=null&&importBook.bounds!=null&&Rect.intersects(create.bounds,importBook.bounds))
                create=state(QaNotebookHomePolicy.State.AMBIGUOUS);
            if(library.bounds!=null&&save.bounds!=null&&Rect.intersects(library.bounds,save.bounds))
                library=state(QaNotebookHomePolicy.State.AMBIGUOUS);
            List<UiObject2> cleanNodes=new ArrayList<>(device.findObjects(By.pkg(APP).text(SAVED)));
            cleanNodes.addAll(device.findObjects(By.pkg(APP).text("Export verified")));
            HomeNode clean=exactNode(cleanNodes,screen,null);
            if(device.hasObject(By.pkg(APP).text("Retry save"))||device.hasObject(By.pkg(APP).text("Keep as new notebook")))
                clean=state(QaNotebookHomePolicy.State.DISABLED);
            boolean foreground=APP.equals(device.getCurrentPackageName());
            return new HomeObservation(new QaNotebookHomePolicy.Observation(foreground,false,home.state,nav.state,
                    create.state,importBook.state,library.state,save.state,clean.state),nav,library);
        }catch(StaleObjectException stale){
            return new HomeObservation(new QaNotebookHomePolicy.Observation(true,true,absent.state,absent.state,
                    absent.state,absent.state,absent.state,absent.state,absent.state),absent,absent);
        }
    }
    void awaitNotebookHome(){
        final long end=SystemClock.uptimeMillis()+WAIT;
        boolean attempted=false,freshChanged=false;
        QaNotebookHomePolicy.Observation last=observeNotebookHome().policy;
        while(SystemClock.uptimeMillis()<end){
            HomeObservation first=observeNotebookHome();
            QaNotebookHomePolicy.Route route=QaNotebookHomePolicy.route(first.policy,attempted);
            if(route==QaNotebookHomePolicy.Route.READY_LIBRARY)return;
            last=first.policy;freshChanged=false;
            if(route==QaNotebookHomePolicy.Route.ENTER_NOTEBOOKS||route==QaNotebookHomePolicy.Route.LEAVE_NOTEBOOK){
                // Fresh observation and exact same visible geometry AND
                // witness kind before the sole possible action.
                HomeObservation fresh=observeNotebookHome();
                QaNotebookHomePolicy.Route now=QaNotebookHomePolicy.route(fresh.policy,attempted);
                HomeNode before=first.action(route),after=fresh.action(route);
                if(QaNotebookHomePolicy.sameAction(route,now,before.bounds!=null&&before.bounds.equals(after.bounds)&&
                        before.witness.equals(after.witness),attempted)
                        &&APP.equals(device.getCurrentPackageName())&&SystemClock.uptimeMillis()<end){
                    attempted=true;
                    try{
                        QaTrace.require(after.object!=null&&after.object.isEnabled()&&after.object.isClickable()&&
                                after.bounds.equals(after.object.getVisibleBounds())&&APP.equals(after.object.getApplicationPackage())&&
                                ("nav_notebooks".equals(after.witness)?NAV_NOTEBOOKS_TAG.equals(after.object.getResourceName()):true)&&
                                APP.equals(device.getCurrentPackageName()),NB_HOME_TAP_IDENTITY);
                        after.object.click();
                    }catch(StaleObjectException stale){QaTrace.require(false,NB_HOME_TAP_STALE);}
                }else{last=fresh.policy;freshChanged=now==route;}
            }
            SystemClock.sleep(150);
        }
        // Fixed enum-only failure; prefix reports whether the sole action
        // was attempted and identifies the last exact predicate that blocked.
        if(!attempted&&!last.foreground)QaTrace.require(false,nativeLaunch.homeForegroundReason());
        QaTrace.require(false,QaTrace.Reason.valueOf(QaNotebookHomePolicy.terminal(last,attempted,freshChanged)));
    }
    private UiObject2 visible(BySelector selector,long timeout){
        UiObject2 object=device.wait(Until.findObject(selector),timeout);
        assertNotNull("Expected visible UI control",object);
        Rect b=object.getVisibleBounds();assertTrue(b.width()>0&&b.height()>0);return object;
    }
    private UiObject2 text(String label){return visible(By.pkg(APP).text(label),WAIT);}
    private UiObject2 enabled(String label){
        long end=SystemClock.uptimeMillis()+WAIT;
        do{UiObject2 o=device.findObject(By.pkg(APP).text(label));if(o!=null&&o.isEnabled()&&o.getVisibleBounds().width()>0)return o;SystemClock.sleep(150);}while(SystemClock.uptimeMillis()<end);
        throw new AssertionError("Expected enabled control: "+label);
    }
    UiObject2 inRow(String label,String anchor){
        UiObject2 o=device.findObject(By.pkg(APP).text(label));
        if(o!=null&&o.getVisibleBounds().width()>0)return o;
        UiObject2 parent=device.findObject(By.pkg(APP).text(anchor));
        if(parent==null){
            String[] alternatives=Arrays.asList("Undo","Redo","Eraser","Text","Pen","Ink").contains(anchor)?
                    new String[]{"Undo","Redo","Pen","Eraser","Text","Ink"}:
                    new String[]{"Previous","Next","Add","Remove"};
            for(String alt:alternatives){parent=device.findObject(By.pkg(APP).text(alt));if(parent!=null)break;}
        }
        for(int i=0;i<5&&parent!=null&&!parent.isScrollable();i++)parent=parent.getParent();
        assertNotNull("Expected scrollable notebook toolbar",parent);assertTrue(parent.isScrollable());
        Direction first=Arrays.asList("Undo","Redo","Previous","Next").contains(label)?Direction.LEFT:Direction.RIGHT;
        for(Direction direction:new Direction[]{first,first==Direction.LEFT?Direction.RIGHT:Direction.LEFT})
            for(int i=0;i<3;i++){parent.scroll(direction,.85f);o=device.findObject(By.pkg(APP).text(label));if(o!=null&&o.getVisibleBounds().width()>0)return o;}
        throw new AssertionError("Notebook toolbar control not visible: "+label);
    }
    private void fieldText(int index,int expectedCount,String value){
        List<UiObject2> fields=device.findObjects(By.pkg(APP).clazz("android.widget.EditText"));
        assertEquals("Unexpected editor field count",expectedCount,fields.size());
        UiObject2 field=fields.get(index);assertTrue(field.isEnabled());
        field.setText(value);visible(By.pkg(APP).textContains(value),WAIT);
    }
    private Set<String> bookIds(){
        Set<String> ids=new HashSet<>();
        if(!root.exists())return ids;
        File[] entries=root.listFiles();assertNotNull(entries);assertTrue(entries.length<=1000);
        for(File d:entries)if(d.isDirectory()&&!java.nio.file.Files.isSymbolicLink(d.toPath())&&d.getName().matches("book-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))ids.add(d.getName());
        return ids;
    }
    private String newBookId(Set<String> before)throws Exception{
        long end=SystemClock.uptimeMillis()+WAIT;
        do{Set<String> after=bookIds();after.removeAll(before);if(after.size()==1)return after.iterator().next();assertTrue("Unexpected multiple created notebooks",after.size()<2);SystemClock.sleep(100);}while(SystemClock.uptimeMillis()<end);
        throw new AssertionError("No new local notebook generation directory");
    }
    String create(String title)throws Exception{
        Set<String> before=bookIds();
        long end=SystemClock.uptimeMillis()+WAIT;boolean clicked=false;
        while(SystemClock.uptimeMillis()<end){
            HomeNode first=null,fresh=null;
            try{
                if(APP.equals(device.getCurrentPackageName())){
                    Rect screen=new Rect(0,0,device.getDisplayWidth(),device.getDisplayHeight());
                    first=homeText("New notebook",screen,true);fresh=homeText("New notebook",screen,true);
                }
            }catch(StaleObjectException stale){first=null;fresh=null;}
            if(first!=null&&fresh!=null&&first.state==QaNotebookHomePolicy.State.READY&&fresh.state==QaNotebookHomePolicy.State.READY&&
                    first.bounds.equals(fresh.bounds)&&APP.equals(device.getCurrentPackageName())){
                QaTrace.require(fresh.object.isEnabled()&&fresh.object.isClickable()&&fresh.bounds.equals(fresh.object.getVisibleBounds()),CONTROL_LABEL);
                fresh.object.click();clicked=true;break;
            }
            SystemClock.sleep(150);
        }
        QaTrace.require(clicked,CONTROL_MISSING);text("Create");
        fieldText(0,1,title);enabled("Create").click();
        text("Page 1 / 1");text(SAVED);
        String id=newBookId(before);
        awaitSaved(id,0,b->b.title.equals(title)&&b.pages.size()==1&&b.pages.get(0).strokes.isEmpty());
        return id;
    }
    Saved latest(String id)throws IOException{
        if(!id.matches("book-[0-9a-f-]{36}"))throw new IOException("Unknown test-owned notebook");
        File storage=new File(root,id);File[] files=storage.listFiles();
        if(java.nio.file.Files.isSymbolicLink(storage.toPath())||files==null||files.length>100)throw new IOException("Bad test-owned directory");
        File latest=null;long max=0;
        for(File f:files)if(f.isFile()&&!java.nio.file.Files.isSymbolicLink(f.toPath())&&f.getName().matches("g-[1-9][0-9]{0,18}\\.onb")){
            long g=Long.parseLong(f.getName().substring(2,f.getName().length()-4));
            if(g>max){max=g;latest=f;}
        }
        if(latest==null)throw new IOException("No committed generation");
        try(InputStream in=new FileInputStream(latest)){return new Saved(max,NotebookIndependent.read(in));}
    }
    Saved awaitSaved(String id,long beyond,Predicate<NotebookIndependent.Book> predicate)throws Exception{
        long end=SystemClock.uptimeMillis()+WAIT;
        do{
            Saved s=null;
            try{s=latest(id);}catch(IOException race){/* atomic generation can change during poll */}
            if(s!=null&&s.generation>beyond&&predicate.test(s.book)
                    &&device.hasObject(By.pkg(APP).text(SAVED)))return s;
            SystemClock.sleep(200);
        }while(SystemClock.uptimeMillis()<end);
        throw new AssertionError("Expected committed notebook generation/state not reached");
    }
    private Rect canvas(){
        UiObject2 o=visible(By.pkg(APP).desc(CANVAS),WAIT);Rect b=o.getVisibleBounds();
        assertTrue("Canvas has insufficient visible geometry",b.width()>=100&&b.height()>=100);return b;
    }
    private int x(Rect b,float n){return b.left+Math.round(b.width()*n);}
    private int y(Rect b,float n){return b.top+Math.round(b.height()*n);}
    private Saved stroke(String id,Saved old)throws Exception{
        Rect b=canvas();
        assertTrue("Touch injection swipe failed",device.swipe(x(b,.20f),y(b,.40f),x(b,.78f),y(b,.40f),30));
        Saved s=awaitSaved(id,old.generation,book->book.pages.get(0).strokes.size()==1);
        NotebookIndependent.Stroke ink=s.book.pages.get(0).strokes.get(0);
        assertTrue("Real swipe must produce vector points",ink.points.size()>=2);
        NotebookIndependent.Point first=ink.points.get(0),last=ink.points.get(ink.points.size()-1);
        assertTrue("Vector points must follow injected canvas path",Math.abs(first.x-.20f)<.12f&&Math.abs(last.x-.78f)<.12f&&Math.abs(first.y-.40f)<.12f&&Math.abs(last.y-.40f)<.12f&&last.x-first.x>.35f);
        return s;
    }
    private void note(String value){
        inRow("Text","Undo").click();
        text("Page notes");
        fieldText(1,2,value);
    }
    void library(){
        text("Library").click();enabled("New notebook");
    }
    void openFromLibrary(String title){
        UiObject2 parent=text(title);
        UiObject2 open=null;
        for(int i=0;i<6&&parent!=null;i++,parent=parent.getParent()){
            List<UiObject2> buttons=parent.findObjects(By.pkg(APP).text("Open"));
            if(buttons.size()==1){open=buttons.get(0);break;}
            if(buttons.size()>1)break;
        }
        assertNotNull("Notebook title card did not expose a unique Open control",open);
        assertTrue(open.isEnabled());open.click();text("Page 1 / 2");
    }
    private Bundle control(String method,String arg){
        Bundle b=app.getContentResolver().call(ControlProvider.BASE,method,arg,null);assertNotNull(b);return b;
    }
    private Set<String> outputs(){
        ArrayList<String> ids=control("list-notebook-outputs",null).getStringArrayList("ids");assertNotNull(ids);return new HashSet<>(ids);
    }
    byte[] output(String id)throws IOException{
        Uri u=Uri.withAppendedPath(Uri.withAppendedPath(ControlProvider.BASE,"notebook-output"),id);
        try(InputStream in=app.getContentResolver().openInputStream(u)){assertNotNull(in);return NotebookIndependent.read(in);}
    }
    // Export actions use a freshly observed unique visible node. During lookup
    // only, stale observations can be discarded within the original time bound.
    // Once an action is attempted, never catch/retry it: its effect is uncertain.
    private UiObject2 freshExportControl(String pkg,BySelector selector,long timeout,QaTrace.Reason missing){
        long end=SystemClock.uptimeMillis()+timeout;
        do {
            if(pkg.equals(device.getCurrentPackageName()))try{
                List<UiObject2> candidates=device.findObjects(selector);
                if(candidates.size()==1){
                    UiObject2 unique=candidates.get(0);Rect bounds=unique.getVisibleBounds();
                    if(bounds.width()>0&&bounds.height()>0&&unique.isEnabled()
                            &&pkg.equals(device.getCurrentPackageName()))return unique;
                }
            }catch(StaleObjectException stale){/* observation only: discard this witness */}
            SystemClock.sleep(150);
        }while(SystemClock.uptimeMillis()<end);
        QaTrace.require(false,missing);return null;
    }
    // Android 15 DocumentsUI item_root.xml binds the root label to
    // android:id/title inside fragment_roots.xml's roots_list. A matching
    // document or toolbar title must NEVER authorize a root selection.
    private static final Set<String> PICKER_PACKAGES=Set.of("com.android.documentsui","com.google.android.documentsui");
    private static final java.util.regex.Pattern ROOT_LIST_ID=java.util.regex.Pattern.compile("(?:com\\.android\\.documentsui|com\\.google\\.android\\.documentsui):id/roots_list");

    private static final class PickerWitness {
        final QaNotebookHomePolicy.PickerChoice action;final UiObject2 node;final Rect bounds,scope,labelBounds;
        final QaTrace.Reason reason;
        PickerWitness(QaNotebookHomePolicy.PickerChoice a,UiObject2 n,Rect b,Rect sc,Rect lb,QaTrace.Reason r){action=a;node=n;bounds=b;scope=sc;labelBounds=lb;reason=r;}
        static PickerWitness fail(QaTrace.Reason r){return new PickerWitness(null,null,null,null,null,r);}
        boolean same(PickerWitness other){return node!=null&&other.node!=null&&QaNotebookHomePolicy.samePickerAction(action,other.action,bounds.equals(other.bounds)&&labelBounds.equals(other.labelBounds),scope.equals(other.scope));}
    }
    private static QaNotebookHomePolicy.State pickerState(List<UiObject2> matches,Rect scope){
        if(matches.isEmpty())return QaNotebookHomePolicy.State.ABSENT;
        if(matches.size()!=1)return QaNotebookHomePolicy.State.AMBIGUOUS;
        UiObject2 n=matches.get(0);
        if(!inside(n.getVisibleBounds(),scope))return QaNotebookHomePolicy.State.BAD_GEOMETRY;
        return n.isEnabled()?QaNotebookHomePolicy.State.READY:QaNotebookHomePolicy.State.DISABLED;
    }
    private static final class PickerControl {
        final QaNotebookHomePolicy.State state;final UiObject2 action;final Rect labelBounds;
        PickerControl(QaNotebookHomePolicy.State s,UiObject2 a,Rect b){state=s;action=a;labelBounds=b;}
        static PickerControl no(QaNotebookHomePolicy.State s){return new PickerControl(s,null,null);}
    }
    // Android's AbsListView exposes ACTION_CLICK on enabled actionable list
    // items; RootsFragment registers an item click listener. Therefore resolve
    // an exact passive root title to its nearest real row action. Do not tap the
    // entire list, an ancestor escaping the row scope, or a different root.
    private PickerControl pickerControl(String pkg,List<UiObject2> matches,Rect scope,boolean root){
        QaNotebookHomePolicy.State state=pickerState(matches,scope);
        if(state!=QaNotebookHomePolicy.State.READY&&state!=QaNotebookHomePolicy.State.DISABLED)return PickerControl.no(state);
        UiObject2 label=matches.get(0);Rect labelBounds=label.getVisibleBounds();
        UiObject2 node=label;
        for(int depth=0;node!=null&&depth<=3;depth++,node=node.getParent()){
            Rect bounds=node.getVisibleBounds();
            if(!pkg.equals(node.getApplicationPackage())||!inside(bounds,scope)||!inside(labelBounds,bounds)||bounds.equals(scope))return PickerControl.no(QaNotebookHomePolicy.State.BAD_CHILD);
            if(node.isClickable()){
                if(!node.isEnabled())return PickerControl.no(QaNotebookHomePolicy.State.DISABLED);
                if(depth>0){
                    List<UiObject2> owned=root?node.findObjects(By.pkg(pkg).res("android:id/title")):node.findObjects(By.pkg(pkg).desc(label.getContentDescription()));
                    if(!root){
                        // Refuse a common ancestor containing both accepted
                        // drawer descriptions, even if only one label matched.
                        List<UiObject2> all=new ArrayList<>(node.findObjects(By.pkg(pkg).desc("Open navigation drawer")));
                        all.addAll(node.findObjects(By.pkg(pkg).desc("Show roots")));
                        if(all.size()!=1)return PickerControl.no(QaNotebookHomePolicy.State.BAD_CHILD);
                    }
                    if(owned.size()!=1||!labelBounds.equals(owned.get(0).getVisibleBounds())||
                        (root&&!NotebookOutputProvider.TITLE.equals(owned.get(0).getText())))return PickerControl.no(QaNotebookHomePolicy.State.BAD_CHILD);
                }
                return new PickerControl(QaNotebookHomePolicy.State.READY,node,new Rect(labelBounds));
            }
            if(depth==3)break;
        }
        return PickerControl.no(QaNotebookHomePolicy.State.NOT_CLICKABLE);
    }
    private PickerWitness observePicker(String pkg,boolean drawerUsed){
        if(!pkg.equals(device.getCurrentPackageName()))return PickerWitness.fail(NB_PICKER_FOREGROUND_CHANGED);
        try{
            Rect screen=new Rect(0,0,device.getDisplayWidth(),device.getDisplayHeight());
            List<UiObject2> lists=device.findObjects(By.pkg(pkg).res(ROOT_LIST_ID));
            QaNotebookHomePolicy.State listState=pickerState(lists,screen);
            List<UiObject2> roots=new ArrayList<>(),drawers=new ArrayList<>();
            Rect scope=screen;
            if(listState==QaNotebookHomePolicy.State.READY){
                UiObject2 list=lists.get(0);scope=list.getVisibleBounds();
                roots=list.findObjects(By.pkg(pkg).res("android:id/title").text(NotebookOutputProvider.TITLE));
            }else if(listState==QaNotebookHomePolicy.State.ABSENT&&!drawerUsed){
                drawers.addAll(device.findObjects(By.pkg(pkg).desc("Open navigation drawer")));
                drawers.addAll(device.findObjects(By.pkg(pkg).desc("Show roots")));
            }
            PickerControl rootAction=pickerControl(pkg,roots,scope,true),drawerAction=pickerControl(pkg,drawers,screen,false);
            QaNotebookHomePolicy.PickerChoice choice=QaNotebookHomePolicy.pickerChoice(pkg.equals(device.getCurrentPackageName()),drawerUsed,listState,rootAction.state,drawerAction.state);
            if(choice!=QaNotebookHomePolicy.PickerChoice.ROOT&&choice!=QaNotebookHomePolicy.PickerChoice.DRAWER)return PickerWitness.fail(QaTrace.Reason.valueOf(choice.name()));
            PickerControl selected=choice==QaNotebookHomePolicy.PickerChoice.ROOT?rootAction:drawerAction;
            UiObject2 node=selected.action;
            if(!pkg.equals(node.getApplicationPackage())||!pkg.equals(device.getCurrentPackageName()))return PickerWitness.fail(NB_PICKER_FOREGROUND_CHANGED);
            return new PickerWitness(choice,node,new Rect(node.getVisibleBounds()),new Rect(scope),selected.labelBounds,NONE);
        }catch(StaleObjectException stale){return PickerWitness.fail(NB_PICKER_STALE);}
    }
    private PickerWitness awaitPickerWitness(String pkg,boolean drawerUsed){
        long end=SystemClock.uptimeMillis()+WAIT;
        QaTrace.Reason last=NB_PICKER_STALE;
        do{
            PickerWitness before=observePicker(pkg,drawerUsed);last=before.reason;
            if(before.node!=null){
                PickerWitness fresh=observePicker(pkg,drawerUsed);
                if(before.same(fresh)&&pkg.equals(device.getCurrentPackageName())&&SystemClock.uptimeMillis()<end)return fresh;
                last=fresh.reason==NONE?NB_PICKER_FRESH_CHANGED:fresh.reason;
            }
            SystemClock.sleep(150);
        }while(SystemClock.uptimeMillis()<end);
        QaTrace.require(false,last);return null;
    }
    private void pickerTap(String pkg,PickerWitness selected,boolean drawerUsed){
        // Revalidate the fresh witness and perform exactly one action. Never
        // retry a tap: its effect may already have happened.
        try{
            PickerWitness fresh=observePicker(pkg,drawerUsed);
            QaTrace.require(selected.same(fresh)&&pkg.equals(device.getCurrentPackageName())&&pkg.equals(fresh.node.getApplicationPackage())&&fresh.node.isEnabled()&&fresh.node.isClickable()&&fresh.bounds.equals(fresh.node.getVisibleBounds()),NB_PICKER_FRESH_CHANGED);
            fresh.node.click();
        }catch(StaleObjectException stale){QaTrace.require(false,NB_PICKER_ACTION_STALE);}
    }
    private String pickerRoot(){
        long end=SystemClock.uptimeMillis()+WAIT;
        String pkg=null;
        QaTrace.Reason last=NB_PICKER_FOREGROUND_OTHER;
        do{
            String actual=device.getCurrentPackageName();
            if(actual!=null&&PICKER_PACKAGES.contains(actual)){pkg=actual;break;}
            last=APP.equals(actual)?NB_PICKER_FOREGROUND_APP:NB_PICKER_FOREGROUND_OTHER;
            SystemClock.sleep(150);
        }while(SystemClock.uptimeMillis()<end);
        QaTrace.require(pkg!=null,last);
        PickerWitness selected=awaitPickerWitness(pkg,false);
        boolean drawerUsed=selected.action==QaNotebookHomePolicy.PickerChoice.DRAWER;
        if(drawerUsed){
            pickerTap(pkg,selected,false);
            selected=awaitPickerWitness(pkg,true);
        }
        QaTrace.require(selected.action==QaNotebookHomePolicy.PickerChoice.ROOT,NB_PICKER_LIST_ABSENT_AFTER_DRAWER);
        pickerTap(pkg,selected,drawerUsed);
        return pkg;
    }
    Export export(Saved expected,String name)throws Exception{
        trace.stage(NB_EXPORT_CONTROL);Set<String> before=outputs();
        trace.stage(NB_EXPORT_OPEN);freshExportControl(APP,By.pkg(APP).text("Save copy"),WAIT,CONTROL_MISSING).click();
        trace.stage(NB_EXPORT_PICKER_ROOT);String pkg=pickerRoot();
        // Exact fresh file name; provider only creates new UUIDs for ONB copies.
        trace.stage(NB_EXPORT_FILENAME);
        UiObject2 filename=freshExportControl(pkg,By.pkg(pkg).clazz("android.widget.EditText"),WAIT,CONTROL_MISSING);
        QaTrace.require(filename!=null&&pkg.equals(device.getCurrentPackageName()),CONTROL_MISSING);
        filename.setText(name);
        // Reobserve the exact current filename before any Save action. Refuse a
        // stale/ambiguous/mismatching field rather than guessing or retrying input.
        UiObject2 verifiedName=freshExportControl(pkg,By.pkg(pkg).clazz("android.widget.EditText"),WAIT,CONTROL_MISSING);
        QaTrace.require(name.equals(verifiedName.getText()),OUTPUT_NAME_INVALID);
        trace.stage(NB_EXPORT_PICKER_SAVE);
        UiObject2 currentName=freshExportControl(pkg,By.pkg(pkg).clazz("android.widget.EditText"),WAIT,CONTROL_MISSING);
        QaTrace.require(pkg.equals(device.getCurrentPackageName())&&name.equals(currentName.getText()),OUTPUT_NAME_INVALID);
        // Acquire the button after that field check; no cached button from
        // before the filename change is trusted.
        UiObject2 save=freshExportControl(pkg,By.pkg(pkg).text(java.util.regex.Pattern.compile("Save|SAVE")),WAIT,CONTROL_MISSING);
        QaTrace.require(pkg.equals(device.getCurrentPackageName()),PICKER_ROOT_MISSING);
        save.click();
        trace.stage(NB_EXPORT_STATUS);text("Export verified");
        trace.stage(NB_EXPORT_OUTPUT);
        Set<String> after=outputs();assertTrue(after.containsAll(before));after.removeAll(before);assertEquals("One new SAF output",1,after.size());
        String id=after.iterator().next(),actual=control("notebook-output-name",id).getString("name");
        assertEquals(name,actual);Uri direct=DocumentsContract.buildDocumentUri(NotebookOutputProvider.AUTH,id);
        trace.stage(NB_EXPORT_GRANTS);
        assertTrue(nativeLaunch.grant(direct,Intent.FLAG_GRANT_READ_URI_PERMISSION)&&nativeLaunch.grant(direct,Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
        trace.stage(NB_EXPORT_READ);
        byte[] bytes=output(id);byte[] directBytes=nativeLaunch.read(direct);
        trace.stage(NB_EXPORT_VERIFY);assertArrayEquals(bytes,directBytes);assertArrayEquals("SAF exported editable bytes must match committed snapshot",expected.bytes,bytes);
        NotebookIndependent.decode(bytes);return new Export(id,actual,bytes);
    }

    @Test public void actualHandwritingUndoRedoErasePagesReopenAndExport()throws Exception{
        trace.stage(NB_CREATE);String title="QA-ink-"+UUID.randomUUID().toString().substring(0,8),id=create(title);
        trace.stage(NB_STROKE);Saved base=latest(id),drawn=stroke(id,base);
        trace.stage(NB_UNDO_REDO_ERASE);enabled("Undo").click();Saved undone=awaitSaved(id,drawn.generation,b->b.pages.get(0).strokes.isEmpty());
        assertTrue("Undo did not reproduce initial editable model",Arrays.equals(base.bytes,undone.bytes));
        enabled("Redo").click();Saved redone=awaitSaved(id,undone.generation,b->b.pages.get(0).strokes.size()==1);
        assertArrayEquals("Redo did not reproduce exact vector stroke",drawn.bytes,redone.bytes);
        inRow("Eraser","Undo").click();Rect b=canvas();
        // Tap actual recorded point, not guessed pixel; same normalized transform as observed view.
        NotebookIndependent.Stroke original=redone.book.pages.get(0).strokes.get(0);
        NotebookIndependent.Point p=original.points.get(original.points.size()/2);
        assertTrue(device.click(x(b,p.x),y(b,p.y)));
        Saved erased=awaitSaved(id,redone.generation,book->book.pages.get(0).strokes.isEmpty());
        assertArrayEquals("Eraser did not remove the selected stroke",base.bytes,erased.bytes);
        inRow("Undo","Eraser").click();Saved restored=awaitSaved(id,erased.generation,book->book.pages.get(0).strokes.size()==1);
        assertArrayEquals(drawn.bytes,restored.bytes);
        trace.stage(NB_PAGES_NOTE);inRow("Add","Previous").click();text("Page 2 / 2");
        Saved two=awaitSaved(id,restored.generation,book->book.pages.size()==2);
        note(NOTE);
        Saved typed=awaitSaved(id,two.generation,book->book.pages.size()==2&&NOTE.equals(book.pages.get(1).note)&&book.pages.get(0).strokes.size()==1);
        trace.stage(NB_REOPEN);library();openFromLibrary(title);text("Page 1 / 2");
        assertArrayEquals("Library reopening must not modify durable notebook",typed.bytes,latest(id).bytes);
        inRow("Next","Previous").click();text("Page 2 / 2");inRow("Text","Undo").click();
        visible(By.pkg(APP).textContains(NOTE),WAIT);
        trace.stage(NB_EXPORT);Export out=export(typed,title+"-copy.onb");
        trace.stage(NB_SOURCE_UNCHANGED);assertArrayEquals(typed.bytes,latest(id).bytes);
        assertArrayEquals(typed.bytes,out.bytes);
        trace.stage(CLEANUP);library();trace.stage(COMPLETE);
    }

    @Test public void actualImportedEditableCopyKeepsOriginalAndExportsNew()throws Exception{
        trace.stage(NB_CREATE);String title="QA-safe-"+UUID.randomUUID().toString().substring(0,8),id=create(title);
        trace.stage(NB_STROKE);Saved base=latest(id),drawn=stroke(id,base);
        trace.stage(NB_PAGES_NOTE);inRow("Add","Previous").click();text("Page 2 / 2");
        Saved two=awaitSaved(id,drawn.generation,b->b.pages.size()==2);
        note(NOTE);Saved source=awaitSaved(id,two.generation,b->NOTE.equals(b.pages.get(1).note));
        trace.stage(NB_EXPORT);Export first=export(source,title+"-original.onb");
        trace.stage(NB_IMPORT);library();Set<String> old=bookIds();
        enabled("Import").click();String pkg=pickerRoot();
        // Tap the freshly made actual source output, not arbitrary preexisting file.
        visible(By.pkg(pkg).text(first.name),WAIT).click();
        text("Import notebook?");enabled("Import").click();text("Page 1 / 2");
        String importedId=newBookId(old);assertNotEquals(id,importedId);
        Saved imported=awaitSaved(importedId,0,b->b.title.equals(title)&&b.pages.size()==2&&NOTE.equals(b.pages.get(1).note));
        assertArrayEquals("Imported editable local copy differs from original export",first.bytes,imported.bytes);
        trace.stage(NB_EDIT_COPY);inRow("Next","Previous").click();text("Page 2 / 2");note(EDITED);
        Saved changed=awaitSaved(importedId,imported.generation,b->EDITED.equals(b.pages.get(1).note)&&b.pages.get(0).strokes.size()==1);
        trace.stage(NB_EXPORT_COPY);Export second=export(changed,title+"-safe-copy.onb");
        trace.stage(NB_SOURCE_UNCHANGED);assertNotEquals(first.id,second.id);
        assertArrayEquals("Original SAF source must remain unchanged after imported edit/export",first.bytes,output(first.id));
        assertArrayEquals("Original local notebook must remain unchanged",source.bytes,latest(id).bytes);
        assertFalse("New safe-copy bytes should differ",Arrays.equals(first.bytes,second.bytes));
        NotebookIndependent.Book newer=NotebookIndependent.decode(second.bytes);
        assertEquals(EDITED,newer.pages.get(1).note);
        assertEquals(source.book.pages.get(0).strokes.get(0).color,newer.pages.get(0).strokes.get(0).color);
        assertEquals(source.book.pages.get(0).strokes.get(0).width,newer.pages.get(0).strokes.get(0).width,0f);
        assertEquals(source.book.pages.get(0).strokes.get(0).points.size(),newer.pages.get(0).strokes.get(0).points.size());
        for(int i=0;i<newer.pages.get(0).strokes.get(0).points.size();i++){
            NotebookIndependent.Point a=source.book.pages.get(0).strokes.get(0).points.get(i),z=newer.pages.get(0).strokes.get(0).points.get(i);
            assertEquals(a.x,z.x,0f);assertEquals(a.y,z.y,0f);assertEquals(a.pressure,z.pressure,0f);
        }
        trace.stage(CLEANUP);library();trace.stage(COMPLETE);
    }
}
