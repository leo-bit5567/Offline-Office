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
        // Existing notebook editor from a prior method should have been closed.
        // If a non-notebook editor is still open, fail rather than discard another document.
        if(device.hasObject(By.pkg(APP).text("New notebook")))return;
        if(device.hasObject(By.pkg(APP).text("Library"))&&device.hasObject(By.pkg(APP).text("Save copy")))
            text("Library").click();
        if(!device.hasObject(By.pkg(APP).text("New notebook")))text("Notebooks").click();
        text("New notebook");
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
    private Export export(Saved expected,String name)throws Exception{
        Set<String> before=outputs();
        enabled("Save copy").click();
        String pkg=pickerRoot();
        // Exact fresh file name; provider only creates new UUIDs for ONB copies.
        List<UiObject2> fields=device.findObjects(By.pkg(pkg).clazz("android.widget.EditText"));
        assertEquals("Expected one system save filename field",1,fields.size());fields.get(0).setText(name);
        UiObject2 save=device.wait(Until.findObject(By.pkg(pkg).text("Save")),5000);
        if(save==null)save=visible(By.pkg(pkg).text("SAVE"),WAIT);
        assertTrue(save.isEnabled());save.click();
        text("Export verified");
        Set<String> after=outputs();assertTrue(after.containsAll(before));after.removeAll(before);assertEquals("One new SAF output",1,after.size());
        String id=after.iterator().next(),actual=control("notebook-output-name",id).getString("name");
        assertEquals(name,actual);Uri direct=DocumentsContract.buildDocumentUri(NotebookOutputProvider.AUTH,id);
        assertTrue(nativeLaunch.grant(direct,Intent.FLAG_GRANT_READ_URI_PERMISSION)&&nativeLaunch.grant(direct,Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
        byte[] bytes=output(id);assertArrayEquals(bytes,nativeLaunch.read(direct));assertArrayEquals("SAF exported editable bytes must match committed snapshot",expected.bytes,bytes);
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
