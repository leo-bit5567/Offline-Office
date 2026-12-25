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
    @Rule public final QaTrace trace=new QaTrace(QaTrace.Group.NOTEBOOK);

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
    private static final String HOME_TAG="office_home",NAV_NOTEBOOKS_TAG="nav_notebooks";
    private static final class HomeNode {
        final QaNotebookHomePolicy.State state;final UiObject2 object;final Rect bounds;
        HomeNode(QaNotebookHomePolicy.State s,UiObject2 o,Rect b){state=s;object=o;bounds=b;}
    }
    private static final class HomeObservation {
        final QaNotebookHomePolicy.Observation policy;final HomeNode nav,library;
        HomeObservation(QaNotebookHomePolicy.Observation p,HomeNode n,HomeNode l){policy=p;nav=n;library=l;}
        HomeNode action(QaNotebookHomePolicy.Route route){return route==QaNotebookHomePolicy.Route.ENTER_NOTEBOOKS?nav:library;}
    }
    private static HomeNode absentHomeNode(){return new HomeNode(QaNotebookHomePolicy.State.ABSENT,null,null);}
    private static boolean inside(Rect b,Rect within){
        return b!=null&&within!=null&&QaNotebookHomePolicy.inside(b.left,b.top,b.right,b.bottom,within.left,within.top,within.right,within.bottom);
    }
    private HomeNode homeNode(List<UiObject2> nodes,Rect boundary,boolean action,String exactText,String exactTag) {
        if(nodes.isEmpty())return absentHomeNode();
        if(nodes.size()!=1)return new HomeNode(QaNotebookHomePolicy.State.AMBIGUOUS,null,null);
        UiObject2 o=nodes.get(0);Rect b=o.getVisibleBounds();
        boolean label=exactText==null||exactText.equals(o.getText());
        // NavigationBarItem can merge its Text semantics into the tagged
        // clickable object. Accept the exact label on it or one actual child.
        if(!label&&NAV_NOTEBOOKS_TAG.equals(exactTag)){
            List<UiObject2> labels=o.findObjects(By.pkg(APP).text(exactText));
            label=labels.size()==1&&inside(labels.get(0).getVisibleBounds(),b);
        }
        if(!APP.equals(o.getApplicationPackage())||!label||(exactTag!=null&&!exactTag.equals(o.getResourceName())))
            return new HomeNode(QaNotebookHomePolicy.State.BAD_LABEL,null,null);
        if(!inside(b,boundary))return new HomeNode(QaNotebookHomePolicy.State.BAD_GEOMETRY,null,null);
        if(action&&(!o.isEnabled()||!o.isClickable()))return new HomeNode(QaNotebookHomePolicy.State.DISABLED,null,null);
        return new HomeNode(QaNotebookHomePolicy.State.READY,o,new Rect(b));
    }
    private HomeNode homeText(String label,Rect screen,boolean action){
        return homeNode(device.findObjects(By.pkg(APP).text(label)),screen,action,label,null);
    }
    private HomeObservation observeNotebookHome() {
        HomeNode absent=absentHomeNode();
        if(!APP.equals(device.getCurrentPackageName()))return new HomeObservation(
                new QaNotebookHomePolicy.Observation(false,false,absent.state,absent.state,absent.state,
                        absent.state,absent.state,absent.state,absent.state),absent,absent);
        try{
            Rect screen=new Rect(0,0,device.getDisplayWidth(),device.getDisplayHeight());
            HomeNode home=homeNode(device.findObjects(By.pkg(APP).res(HOME_TAG)),screen,false,null,HOME_TAG);
            // Global uniqueness too; require containment within the one exact
            // OfficeHome root, never the duplicate format-card text.
            List<UiObject2> navNodes=device.findObjects(By.pkg(APP).res(NAV_NOTEBOOKS_TAG));
            HomeNode nav=homeNode(navNodes,home.bounds,true,"Notebooks",NAV_NOTEBOOKS_TAG);
            if(nav.state==QaNotebookHomePolicy.State.READY){
                List<UiObject2> child=home.object.findObjects(By.pkg(APP).res(NAV_NOTEBOOKS_TAG));
                if(child.size()!=1||!nav.bounds.equals(child.get(0).getVisibleBounds()))
                    nav=new HomeNode(QaNotebookHomePolicy.State.AMBIGUOUS,null,null);
            }
            HomeNode create=homeText("New notebook",screen,true),importBook=homeText("Import",screen,true);
            HomeNode library=homeText("Library",screen,true),save=homeText("Save copy",screen,true);
            List<UiObject2> cleanNodes=new ArrayList<>(device.findObjects(By.pkg(APP).text(SAVED)));
            cleanNodes.addAll(device.findObjects(By.pkg(APP).text("Export verified")));
            HomeNode clean=homeNode(cleanNodes,screen,false,null,null);
            // These controls are only offered for dirty notebook state. Do
            // not close a notebook even if a stale clean label remains.
            if(device.hasObject(By.pkg(APP).text("Retry save"))||device.hasObject(By.pkg(APP).text("Keep as new notebook")))
                clean=new HomeNode(QaNotebookHomePolicy.State.DISABLED,null,null);
            boolean foreground=APP.equals(device.getCurrentPackageName());
            return new HomeObservation(new QaNotebookHomePolicy.Observation(foreground,false,home.state,nav.state,
                    create.state,importBook.state,library.state,save.state,clean.state),nav,library);
        }catch(StaleObjectException stale){
            return new HomeObservation(new QaNotebookHomePolicy.Observation(true,true,absent.state,absent.state,
                    absent.state,absent.state,absent.state,absent.state,absent.state),absent,absent);
        }
    }
    private static QaTrace.Reason homeFailure(QaNotebookHomePolicy.Block block){
        switch(block){
            case OTHER_PACKAGE:return LAUNCH_FAILED;
            case AMBIGUOUS:case LABEL:return CONTROL_LABEL;
            case GEOMETRY:return NODE_GEOMETRY;
            case DISABLED:return CONTROL_DISABLED;
            case STALE:return NODE_TIMEOUT;
            default:return CONTROL_MISSING;
        }
    }
    private void awaitNotebookHome(){
        final long end=SystemClock.uptimeMillis()+WAIT;
        boolean attempted=false;
        QaNotebookHomePolicy.Block last=QaNotebookHomePolicy.Block.MISSING;
        while(SystemClock.uptimeMillis()<end){
            HomeObservation first=observeNotebookHome();
            QaNotebookHomePolicy.Route route=QaNotebookHomePolicy.route(first.policy,attempted);
            if(route==QaNotebookHomePolicy.Route.READY_LIBRARY)return;
            last=QaNotebookHomePolicy.block(first.policy);
            if(route==QaNotebookHomePolicy.Route.ENTER_NOTEBOOKS||route==QaNotebookHomePolicy.Route.LEAVE_NOTEBOOK){
                // Fresh observation and exact same visible geometry before the
                // sole possible tap. After the tap only library observation
                // is allowed, even if the UI remains on the original screen.
                HomeObservation fresh=observeNotebookHome();
                QaNotebookHomePolicy.Route now=QaNotebookHomePolicy.route(fresh.policy,attempted);
                HomeNode before=first.action(route),after=fresh.action(route);
                if(QaNotebookHomePolicy.sameAction(route,now,before.bounds!=null&&before.bounds.equals(after.bounds),attempted)
                        &&APP.equals(device.getCurrentPackageName())&&SystemClock.uptimeMillis()<end){
                    attempted=true;
                    try{
                        QaTrace.require(after.object!=null&&after.object.isEnabled()&&after.object.isClickable()&&
                                after.bounds.equals(after.object.getVisibleBounds())&&APP.equals(after.object.getApplicationPackage())&&
                                (route==QaNotebookHomePolicy.Route.ENTER_NOTEBOOKS?
                                    NAV_NOTEBOOKS_TAG.equals(after.object.getResourceName()):"Library".equals(after.object.getText()))&&
                                APP.equals(device.getCurrentPackageName()),CONTROL_LABEL);
                        after.object.click();
                    }catch(StaleObjectException stale){QaTrace.require(false,NODE_TIMEOUT);}
                }else last=QaNotebookHomePolicy.block(fresh.policy);
            }
            SystemClock.sleep(150);
        }
        QaTrace.require(false,attempted?NODE_TIMEOUT:homeFailure(last));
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
    private UiObject2 inRow(String label,String anchor){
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
    private String create(String title)throws Exception{
        Set<String> before=bookIds();
        enabled("New notebook").click();text("Create");
        fieldText(0,1,title);enabled("Create").click();
        text("Page 1 / 1");text(SAVED);
        String id=newBookId(before);
        awaitSaved(id,0,b->b.title.equals(title)&&b.pages.size()==1&&b.pages.get(0).strokes.isEmpty());
        return id;
    }
    private Saved latest(String id)throws IOException{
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
    private Saved awaitSaved(String id,long beyond,Predicate<NotebookIndependent.Book> predicate)throws Exception{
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
    private void library(){
        text("Library").click();enabled("New notebook");
    }
    private void openFromLibrary(String title){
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
    private byte[] output(String id)throws IOException{
        Uri u=Uri.withAppendedPath(Uri.withAppendedPath(ControlProvider.BASE,"notebook-output"),id);
        try(InputStream in=app.getContentResolver().openInputStream(u)){assertNotNull(in);return NotebookIndependent.read(in);}
    }
    private String pickerRoot(){
        Set<String> possible=new HashSet<>(Arrays.asList("com.android.documentsui","com.google.android.documentsui"));
        long end=SystemClock.uptimeMillis()+WAIT;
        do{
            String pkg=device.getCurrentPackageName();
            if(possible.contains(pkg)){
                UiObject2 root=device.wait(Until.findObject(By.pkg(pkg).text(NotebookOutputProvider.TITLE)),3000);
                if(root==null){
                    UiObject2 drawer=device.wait(Until.findObject(By.pkg(pkg).desc("Open navigation drawer")),3000);
                    if(drawer==null)drawer=visible(By.pkg(pkg).desc("Show roots"),5000);
                    drawer.click();root=visible(By.pkg(pkg).text(NotebookOutputProvider.TITLE),WAIT);
                }root.click();return pkg;
            }
            SystemClock.sleep(200);
        }while(SystemClock.uptimeMillis()<end);
        throw new AssertionError("Actual system DocumentsUI not foreground");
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
    private static boolean shownEnabled(UiObject2 node){
        Rect bounds=node.getVisibleBounds();return bounds.width()>0&&bounds.height()>0&&node.isEnabled();
    }
    private String exportPickerRoot(){
        Set<String> allowed=Set.of("com.android.documentsui","com.google.android.documentsui");
        long end=SystemClock.uptimeMillis()+WAIT;
        String pkg=null;
        do{
            String actual=device.getCurrentPackageName();
            if(actual!=null&&allowed.contains(actual)){pkg=actual;break;}
            SystemClock.sleep(150);
        }while(SystemClock.uptimeMillis()<end);
        QaTrace.require(pkg!=null,PICKER_ROOT_MISSING);
        // Picker may take time to settle after foreground transition. Only
        // observations can be retried; one root or one drawer is chosen.
        UiObject2 root=null,drawer=null;
        long choiceEnd=SystemClock.uptimeMillis()+WAIT;
        do{
            if(pkg.equals(device.getCurrentPackageName()))try{
                List<UiObject2> roots=device.findObjects(By.pkg(pkg).text(NotebookOutputProvider.TITLE));
                if(roots.size()==1&&shownEnabled(roots.get(0)))root=roots.get(0);
                else if(roots.isEmpty()){
                    List<UiObject2> choices=new ArrayList<>(device.findObjects(By.pkg(pkg).desc("Open navigation drawer")));
                    choices.addAll(device.findObjects(By.pkg(pkg).desc("Show roots")));
                    if(choices.size()==1&&shownEnabled(choices.get(0)))drawer=choices.get(0);
                }
            }catch(StaleObjectException stale){root=null;drawer=null;}
            if(root!=null||drawer!=null)break;
            SystemClock.sleep(150);
        }while(SystemClock.uptimeMillis()<choiceEnd);
        if(root==null){
            QaTrace.require(drawer!=null&&pkg.equals(device.getCurrentPackageName()),PICKER_ROOT_MISSING);
            drawer.click();
            root=freshExportControl(pkg,By.pkg(pkg).text(NotebookOutputProvider.TITLE),WAIT,PICKER_ROOT_MISSING);
        }
        QaTrace.require(pkg.equals(device.getCurrentPackageName()),PICKER_ROOT_MISSING);
        root.click();
        return pkg;
    }
    private Export export(Saved expected,String name)throws Exception{
        trace.stage(NB_EXPORT_CONTROL);Set<String> before=outputs();
        trace.stage(NB_EXPORT_OPEN);freshExportControl(APP,By.pkg(APP).text("Save copy"),WAIT,CONTROL_MISSING).click();
        trace.stage(NB_EXPORT_PICKER_ROOT);String pkg=exportPickerRoot();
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
