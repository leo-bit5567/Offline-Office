package qa.officeshell.labqa;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.*;
import java.io.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import static qa.officeshell.labqa.QaTrace.Stage.*;

/** Five exact private supported-subset Android runtime cases. No read-only fallback for editable PDF. */
@RunWith(AndroidJUnit4.class)
public final class EpubPdfUiTest {
    private static final String APP=ControlProvider.CANDIDATE,TEST="qa.officeshell.labqa.junit";
    private static final long WAIT=45000;
    private static final String PDF_UNSUPPORTED="Read-only: this PDF has unsupported or unverified content.";
    private Context app;private UiDevice device;private File evidence;private QaNativeLaunch nativeLaunch;
    @Rule public final QaTrace trace=new QaTrace(QaTrace.Group.FORMAT);
    static final class Export {final String id,name;final byte[] bytes;Export(String i,String n,byte[] b){id=i;name=n;bytes=b;}}
    // Actual independently verified generated PDF identity retained across
    // JUnit instances only after an exact granted reopen. Never infer a
    // predecessor from a random filename prefix or the later Activity Intent.
    private static final class RefusalSurface {
        final String id,name,digest;final Set<String> outputsBefore;
        RefusalSurface(String i,String n,String d,Set<String> before){id=i;name=n;digest=d;outputsBefore=before;}
        boolean retained(){return id!=null;}
    }
    private static volatile RefusalSurface verifiedPdfOutput;

    @Before public void setup()throws Exception{
        DocxSmokeTest identity=new DocxSmokeTest();identity.setup(trace);identity.identity(trace);nativeLaunch=new QaNativeLaunch(identity);
        app=InstrumentationRegistry.getInstrumentation().getTargetContext();device=UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
        evidence=app.getExternalFilesDir("qa-junit-results");assertNotNull(evidence);assertTrue(evidence.isDirectory()||evidence.mkdirs());
    }
    private void launch(String id)throws Exception{nativeLaunch.format(id,null);}
    private void reopen(Export out)throws Exception{nativeLaunch.format(out.id,out.bytes);}
    private UiObject2 visible(BySelector selector,long timeout){
        UiObject2 object=device.wait(Until.findObject(selector),timeout);assertNotNull("Required visible UI element absent",object);
        assertTrue(object.getVisibleBounds().width()>0&&object.getVisibleBounds().height()>0);return object;
    }
    private UiObject2 text(String label){return visible(By.pkg(APP).text(label),WAIT);}
    private UiObject2 contains(String label){return visible(By.pkg(APP).textContains(label),WAIT);}
    private UiObject2 scrollable(){
        List<UiObject2> options=device.findObjects(By.pkg(APP).scrollable(true));UiObject2 best=null;int height=0;
        for(UiObject2 o:options){int h=o.getVisibleBounds().height();if(h>height&&o.getVisibleBounds().width()>device.getDisplayWidth()/2){best=o;height=h;}}
        assertNotNull("Expected actual scrollable document panel",best);assertTrue(height>=100);return best;
    }
    private UiObject2 findPanel(BySelector selector){
        UiObject2 node=device.findObject(selector);if(node!=null&&node.getVisibleBounds().width()>0&&node.getVisibleBounds().height()>0)return node;
        for(Direction dir:new Direction[]{Direction.DOWN,Direction.UP})for(int i=0;i<8;i++){
            boolean more=scrollable().scroll(dir,.75f);SystemClock.sleep(150);
            node=device.findObject(selector);if(node!=null&&node.getVisibleBounds().width()>0&&node.getVisibleBounds().height()>0)return node;
            if(!more)break;
        }
        throw new AssertionError("Expected visible document panel element");
    }
    private UiObject2 panel(String label){return findPanel(By.pkg(APP).text(label));}
    private UiObject2 panelDesc(String label){return findPanel(By.pkg(APP).desc(label));}
    private void clickEnabled(UiObject2 o){assertTrue("Expected enabled UI action",o.isEnabled());o.click();}
    private void waitAction(String label){
        long end=SystemClock.uptimeMillis()+WAIT;
        do{UiObject2 o=device.findObject(By.pkg(APP).text(label));if(o!=null&&o.isEnabled()&&o.getVisibleBounds().width()>0){o.click();return;}SystemClock.sleep(200);}while(SystemClock.uptimeMillis()<end);
        throw new AssertionError("Required enabled action unavailable");
    }
    private void field(int index,int expected,String value){
        List<UiObject2> fields=device.findObjects(By.pkg(APP).clazz("android.widget.EditText"));
        assertEquals("Unexpected visible editable field count",expected,fields.size());
        UiObject2 f=fields.get(index);assertTrue(f.isEnabled());f.setText(value);
        visible(By.pkg(APP).textContains(value),WAIT);
    }
    private Bundle control(String method,String arg){
        Bundle b=app.getContentResolver().call(ControlProvider.BASE,method,arg,null);assertNotNull(b);return b;
    }
    private Set<String> outputs(){
        ArrayList<String> ids=control("list-format-outputs",null).getStringArrayList("ids");assertNotNull(ids);return new HashSet<>(ids);
    }
    private byte[] bytes(String kind,String id)throws Exception{
        Uri uri=Uri.withAppendedPath(Uri.withAppendedPath(ControlProvider.BASE,kind),id);
        try(InputStream in=app.getContentResolver().openInputStream(uri)){assertNotNull(in);return FormatIndependent.read(in,16*1024*1024);}
    }
    private String picker(){
        Set<String> allowed=new HashSet<>(Arrays.asList("com.android.documentsui","com.google.android.documentsui"));
        long end=SystemClock.uptimeMillis()+WAIT;
        do {
            String pkg=device.getCurrentPackageName();
            if(allowed.contains(pkg)){
                UiObject2 root=device.wait(Until.findObject(By.pkg(pkg).text(FormatQaProvider.TITLE)),3000);
                if(root==null){
                    UiObject2 drawer=device.wait(Until.findObject(By.pkg(pkg).desc("Open navigation drawer")),3000);
                    if(drawer==null)drawer=visible(By.pkg(pkg).desc("Show roots"),5000);
                    drawer.click();root=visible(By.pkg(pkg).text(FormatQaProvider.TITLE),WAIT);
                }root.click();return pkg;
            }SystemClock.sleep(200);
        }while(SystemClock.uptimeMillis()<end);
        throw new AssertionError("Actual system DocumentsUI not foreground");
    }
    private Export save(String suffix)throws Exception{
        Set<String> before=outputs();waitAction("Save copy");String pkg=picker();
        List<UiObject2> fields=device.findObjects(By.pkg(pkg).clazz("android.widget.EditText"));
        assertEquals("Expected system filename field",1,fields.size());
        String requested="qa-format-"+UUID.randomUUID().toString().substring(0,8)+suffix;fields.get(0).setText(requested);
        UiObject2 save=device.wait(Until.findObject(By.pkg(pkg).text("Save")),5000);
        if(save==null)save=visible(By.pkg(pkg).text("SAVE"),WAIT);
        clickEnabled(save);contains("Saved copy verified byte-for-byte");
        Set<String> added=outputs();assertTrue(added.containsAll(before));added.removeAll(before);assertEquals("Exactly one newly created SAF output",1,added.size());
        String id=added.iterator().next();String actual=control("format-output-name",id).getString("name");
        assertEquals(requested,actual);Uri u=FormatQaProvider.uri(id);assertTrue(nativeLaunch.grant(u,Intent.FLAG_GRANT_READ_URI_PERMISSION)&&nativeLaunch.grant(u,Intent.FLAG_GRANT_WRITE_URI_PERMISSION));byte[] exported=bytes("format-output",id);assertArrayEquals(exported,nativeLaunch.read(u));return new Export(id,actual,exported);
    }
    private void retain(String fixed,byte[] content)throws IOException{
        // Only fixed project synthetic output names; private host verification required separately.
        assertTrue(fixed.equals("epub-output.epub")||fixed.equals("pdf-output.pdf"));
        File f=new File(evidence,fixed);assertTrue(f.createNewFile());
        try(FileOutputStream s=new FileOutputStream(f)){s.write(content);s.getFD().sync();}
    }
    private void noSave(){
        for(UiObject2 save:device.findObjects(By.pkg(APP).text("Save copy")))assertFalse("Unsupported document must not expose enabled Save copy",save.isEnabled());
    }

    // EPUB-specific observations never infer a field from its index or use
    // the first/largest node globally. Reacquire on read-only stale lookup;
    // never catch and retry an attempted scroll, tap, or text input.
    private static final String EPUB_EDITOR="office_editor",EPUB_HOME="office_home";
    private static final String EPUB_FIELD="android.widget.EditText";
    private static final class EpubNode {
        final UiObject2 object;final android.graphics.Rect bounds;final boolean ambiguous,disabled;
        EpubNode(UiObject2 o,android.graphics.Rect b,boolean a,boolean d){object=o;bounds=b;ambiguous=a;disabled=d;}
        static EpubNode missing(){return new EpubNode(null,null,false,false);}
    }
    private android.graphics.Rect epubScreen(){return new android.graphics.Rect(0,0,device.getDisplayWidth(),device.getDisplayHeight());}
    private static boolean epubInside(android.graphics.Rect b,android.graphics.Rect viewport){
        return b!=null&&viewport!=null&&b.width()>0&&b.height()>0&&viewport.contains(b);
    }
    private EpubNode epubNode(List<UiObject2> matches,boolean action,android.graphics.Rect viewport){
        if(matches.size()>1)return new EpubNode(null,null,true,false);
        if(matches.isEmpty())return EpubNode.missing();
        UiObject2 o=matches.get(0);android.graphics.Rect b=o.getVisibleBounds();
        if(!APP.equals(o.getApplicationPackage())||!epubInside(b,viewport))return EpubNode.missing();
        if(action&&(!o.isEnabled()||!o.isClickable()))return new EpubNode(null,null,false,true);
        return new EpubNode(o,new android.graphics.Rect(b),false,false);
    }
    private EpubNode epubRoot(String tag){
        return epubNode(device.findObjects(By.pkg(APP).res(tag)),false,epubScreen());
    }
    private EpubNode epubLabel(String label,boolean action,boolean inEditor){
        if(!APP.equals(device.getCurrentPackageName()))return EpubNode.missing();
        EpubNode root=inEditor?epubRoot(EPUB_EDITOR):null;
        if(inEditor&&root.object==null)return root;
        List<UiObject2> matches=(inEditor?root.object.findObjects(By.pkg(APP).text(label)):device.findObjects(By.pkg(APP).text(label)));
        EpubNode n=epubNode(matches,action,inEditor?root.bounds:epubScreen());
        if(n.object!=null&&(!label.equals(n.object.getText())||!APP.equals(device.getCurrentPackageName())))return EpubNode.missing();
        return n;
    }
    private EpubNode epubScrollPane(String rootTag){
        EpubNode root=epubRoot(rootTag);
        if(root.object==null)return root;
        List<UiObject2> top=new ArrayList<>();
        for(UiObject2 node:root.object.findObjects(By.pkg(APP).scrollable(true))){
            android.graphics.Rect b=node.getVisibleBounds();
            if(!epubInside(b,root.bounds)||b.width()<=root.bounds.width()/2||b.height()<100)continue;
            // A nested scrollable field is not the document viewport. Only
            // an actual nonnested scrollable descendant of this exact root.
            boolean nested=false;UiObject2 parent=node.getParent();boolean reachesRoot=false;
            for(int depth=0;parent!=null&&depth<32;depth++,parent=parent.getParent()){
                if(rootTag.equals(parent.getResourceName())){reachesRoot=true;break;}
                if(parent.isScrollable())nested=true;
            }
            if(reachesRoot&&!nested)top.add(node);
        }
        EpubNode n=epubNode(top,false,root.bounds);
        if(n.object!=null&&(!n.object.isEnabled()||!n.object.isScrollable()))return new EpubNode(null,null,false,true);
        return n;
    }
    private EpubNode epubFieldNode(String label){
        if(!APP.equals(device.getCurrentPackageName()))return EpubNode.missing();
        EpubNode root=epubRoot(EPUB_EDITOR);if(root.object==null)return root;
        EpubNode labelled=epubNode(root.object.findObjects(By.pkg(APP).text(label)),false,root.bounds);
        if(labelled.object==null)return labelled;
        UiObject2 target=null;
        if(EPUB_FIELD.equals(labelled.object.getClassName()))target=labelled.object;
        else{
            // The label belongs to its actual outlined editable field; only
            // a unique editable ancestor or one editable descendant of a
            // nearby shared wrapper that visibly contains the label.
            UiObject2 parent=labelled.object.getParent();
            for(int depth=0;parent!=null&&depth<3;depth++,parent=parent.getParent()){
                if(EPUB_EDITOR.equals(parent.getResourceName()))break;
                if(!APP.equals(parent.getApplicationPackage()))break;
                if(EPUB_FIELD.equals(parent.getClassName())){target=parent;break;}
                List<UiObject2> fields=parent.findObjects(By.pkg(APP).clazz(EPUB_FIELD));
                if(fields.size()>1)return new EpubNode(null,null,true,false);
                if(fields.size()==1&&epubInside(labelled.bounds,parent.getVisibleBounds())){target=fields.get(0);break;}
            }
        }
        if(target==null)return EpubNode.missing();
        if(!EPUB_FIELD.equals(target.getClassName()))return EpubNode.missing();
        return epubNode(List.of(target),true,root.bounds);
    }
    private EpubNode awaitEpubNode(java.util.function.Supplier<EpubNode> lookup,String scrollRoot,boolean action){
        long end=SystemClock.uptimeMillis()+WAIT;int down=0,up=0;boolean reverse=false;
        QaTrace.Reason last=QaTrace.Reason.CONTROL_MISSING;
        while(SystemClock.uptimeMillis()<end){
            EpubNode first;
            EpubNode scroll=null;
            try{
                first=lookup.get();
                if(first.object!=null){
                    EpubNode fresh=lookup.get();
                    if(fresh.object!=null&&first.bounds.equals(fresh.bounds)&&APP.equals(device.getCurrentPackageName()))return fresh;
                }else if(first.ambiguous)last=QaTrace.Reason.CONTROL_LABEL;
                else if(first.disabled)last=QaTrace.Reason.CONTROL_DISABLED;
                else if(scrollRoot!=null&&((!reverse&&down<8)||(reverse&&up<8))){
                    EpubNode candidate=epubScrollPane(scrollRoot),fresh=epubScrollPane(scrollRoot);
                    if(candidate.object!=null&&fresh.object!=null&&candidate.bounds.equals(fresh.bounds))scroll=fresh;
                }
            }catch(StaleObjectException stale){last=QaTrace.Reason.UI_NODE_STALE;scroll=null;}
            if(scroll!=null){
                // Fresh, bounded direction search of the exact document
                // viewport only. A stale/failed attempted gesture is fatal.
                QaTrace.require(APP.equals(device.getCurrentPackageName())&&
                        scroll.object.isScrollable()&&scroll.bounds.equals(scroll.object.getVisibleBounds()),QaTrace.Reason.CONTROL_LABEL);
                boolean more=scroll.object.scroll(reverse?Direction.UP:Direction.DOWN,.75f);
                if(reverse)up++;else down++;
                if(!reverse&&(!more||down>=8))reverse=true;
                else if(reverse&&!more)up=8;
            }
            SystemClock.sleep(150);
        }
        QaTrace.require(false,last);return EpubNode.missing();
    }
    private void epubRead(String label,boolean inEditor,boolean scroll){
        awaitEpubNode(()->epubLabel(label,false,inEditor),scroll?EPUB_EDITOR:null,false);
    }
    private void epubDocumentName(String name){
        awaitEpubNode(()->{
            EpubNode root=epubRoot(EPUB_EDITOR);if(root.object==null)return root;
            EpubNode n=epubNode(root.object.findObjects(By.pkg(APP).res("document_name")),false,root.bounds);
            if(n.object!=null&&(!"document_name".equals(n.object.getResourceName())||!name.equals(n.object.getText())))return EpubNode.missing();
            return n;
        },null,false);
    }
    private void epubTap(String label,boolean inEditor,boolean scroll){
        EpubNode n=awaitEpubNode(()->epubLabel(label,true,inEditor),scroll?EPUB_EDITOR:null,true);
        QaTrace.require(APP.equals(device.getCurrentPackageName())&&APP.equals(n.object.getApplicationPackage())&&
                label.equals(n.object.getText())&&n.object.isEnabled()&&n.object.isClickable()&&n.bounds.equals(n.object.getVisibleBounds()),
                QaTrace.Reason.CONTROL_LABEL);
        n.object.click();
    }
    private void epubField(String label,String value){
        EpubNode n=awaitEpubNode(()->epubFieldNode(label),EPUB_EDITOR,true);
        QaTrace.require(APP.equals(device.getCurrentPackageName())&&APP.equals(n.object.getApplicationPackage())&&
                EPUB_FIELD.equals(n.object.getClassName())&&n.object.isEnabled()&&n.bounds.equals(n.object.getVisibleBounds()),QaTrace.Reason.CONTROL_LABEL);
        n.object.setText(value);
        // Verify the exact value in a real editable field, not a document
        // paragraph or aggregate containing the string.
        awaitEpubNode(()->{
            EpubNode root=epubRoot(EPUB_EDITOR);if(root.object==null)return root;
            EpubNode field=epubNode(root.object.findObjects(By.pkg(APP).clazz(EPUB_FIELD).text(value)),false,root.bounds);
            if(field.object!=null&&!field.object.isEnabled())return new EpubNode(null,null,false,true);
            return field;
        },null,false);
    }
    private EpubNode epubTagged(EpubNode root,String tag,String label){
        if(root.object==null)return root;
        EpubNode node=epubNode(root.object.findObjects(By.pkg(APP).res(tag)),false,root.bounds);
        if(node.object==null)return node;
        if(!tag.equals(node.object.getResourceName()))return EpubNode.missing();
        if(label!=null&&!label.equals(node.object.getText())){
            EpubNode child=epubNode(node.object.findObjects(By.pkg(APP).text(label)),false,node.bounds);
            if(child.object==null)return child;
        }
        return node;
    }
    private boolean epubRetainedState(EpubNode editor,String name){
        if(!APP.equals(device.getCurrentPackageName())||editor.object==null||
                !device.findObjects(By.pkg(APP).res(EPUB_HOME)).isEmpty())return false;
        EpubNode title=epubTagged(editor,"document_name",name);
        EpubNode state=epubTagged(editor,"editor_save_state","Original unchanged");
        EpubNode save=epubTagged(editor,"editor_save_copy","Save copy");
        return title.object!=null&&state.object!=null&&save.object!=null&&!save.object.isEnabled()&&
                editor.object.findObjects(By.pkg(APP).res("editor_progress")).isEmpty()&&APP.equals(device.getCurrentPackageName());
    }
    private RefusalSurface epubKnownPrior(String name)throws Exception{
        if("read-only-rotated.pdf".equals(name))
            return new RefusalSurface(name,name,FormatQaProvider.SHA.get(name),null);
        RefusalSurface recorded=verifiedPdfOutput;
        return recorded!=null&&recorded.name.equals(name)&&FormatQaProvider.output(recorded.id)&&recorded.id.endsWith(".pdf")?recorded:null;
    }
    private void epubPriorIdentity(RefusalSurface surface,boolean before)throws Exception{
        if(!surface.retained())return;
        final boolean source=FormatQaProvider.source(surface.id);
        QaTrace.require(source?"read-only-rotated.pdf".equals(surface.id):FormatQaProvider.output(surface.id)&&surface.id.endsWith(".pdf"),
                QaTrace.Reason.CONTENT_REJECTED);
        if(!source){
            Set<String> inventory=outputs();
            QaTrace.require(inventory.size()<=100&&inventory.contains(surface.id),QaTrace.Reason.OUTPUT_COUNT);
            int matches=0;
            for(String id:inventory)if(surface.name.equals(control("format-output-name",id).getString("name"))){
                QaTrace.require(id.equals(surface.id),QaTrace.Reason.OUTPUT_NAME_INVALID);matches++;
            }
            QaTrace.require(matches==1,QaTrace.Reason.OUTPUT_NAME_INVALID);
        }
        byte[] controlled=bytes(source?"format-source":"format-output",surface.id);
        QaTrace.require(surface.digest.equals(DocxSmokeTest.sha(controlled)),QaTrace.Reason.ORIGINAL_CHANGED);
        if(before){
            Uri uri=FormatQaProvider.uri(surface.id);
            QaTrace.require(nativeLaunch.grant(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION),QaTrace.Reason.LAUNCH_SOURCE_GRANT_MISSING);
            QaTrace.require(Arrays.equals(controlled,nativeLaunch.read(uri)),QaTrace.Reason.LAUNCH_SOURCE_BYTES_MISMATCH);
        }
    }
    private RefusalSurface captureEpubRefusalSurface()throws Exception{
        long end=SystemClock.uptimeMillis()+WAIT;
        // A first case may start outside the app. It can only pass the
        // actual Home refusal route after its real granted launch.
        if(!APP.equals(device.getCurrentPackageName()))return new RefusalSurface(null,null,null,null);
        while(SystemClock.uptimeMillis()<end){
            RefusalSurface candidate=null;
            try{
                if(APP.equals(device.getCurrentPackageName())){
                    EpubNode home=epubRoot(EPUB_HOME);
                    if(home.object!=null&&device.findObjects(By.pkg(APP).res(EPUB_EDITOR)).isEmpty())
                        return new RefusalSurface(null,null,null,null);
                    EpubNode editor=epubRoot(EPUB_EDITOR);
                    EpubNode title=epubTagged(editor,"document_name",null);
                    if(title.object!=null){
                        candidate=epubKnownPrior(title.object.getText());
                        if(candidate!=null&&!epubRetainedState(editor,candidate.name))candidate=null;
                    }
                }
            }catch(StaleObjectException stale){candidate=null;/* read-only observation */}
            if(candidate!=null){
                // Positive provider identity and same pre-existing clean,
                // read-only native workspace before any invalid launch.
                epubPriorIdentity(candidate,true);
                try{
                    EpubNode fresh=epubRoot(EPUB_EDITOR);
                    if(epubRetainedState(fresh,candidate.name))
                        return new RefusalSurface(candidate.id,candidate.name,candidate.digest,outputs());
                }catch(StaleObjectException stale){/* read-only; verify another witness before any launch */}
            }
            SystemClock.sleep(150);
        }
        QaTrace.require(false,QaTrace.Reason.CONTENT_REJECTED);return null;
    }
    private EpubNode epubRefusalBanner(RefusalSurface surface,String exact){
        if(!APP.equals(device.getCurrentPackageName()))return EpubNode.missing();
        if("Could not open file: DRM/scripts/unsupported".equals(exact)&&
                !device.findObjects(By.pkg(APP).text("Could not open file: EPUB3 only")).isEmpty())
            return EpubNode.missing();
        if(surface.retained()){
            EpubNode editor=epubRoot(EPUB_EDITOR);
            if(!epubRetainedState(editor,surface.name))return EpubNode.missing();
            // The bad incoming intent can leave the prior nonmanaged PDF
            // active. Only the exact tagged current error on that same
            // prior workspace, never an old banner or forbidden title.
            return epubTagged(editor,"editor_message",exact);
        }
        EpubNode home=epubRoot(EPUB_HOME);
        if(home.object==null||!device.findObjects(By.pkg(APP).res(EPUB_EDITOR)).isEmpty())return EpubNode.missing();
        return epubNode(home.object.findObjects(By.pkg(APP).text(exact)),false,home.bounds);
    }
    private void epubRefusal(RefusalSurface surface,String reason){
        final String exact="Could not open file: "+reason;
        // No scrolling or closing the pre-existing read-only editor. The
        // editor_message is in its fixed visible header, not the document.
        awaitEpubNode(()->epubRefusalBanner(surface,exact),surface.retained()?null:EPUB_HOME,false);
    }
    private void epubNoSave(RefusalSurface surface,String reason)throws Exception{
        final String exact="Could not open file: "+reason;
        long end=SystemClock.uptimeMillis()+WAIT;
        while(SystemClock.uptimeMillis()<end){
            boolean ready=false;
            try{
                EpubNode banner=epubRefusalBanner(surface,exact);
                if(banner.object!=null){
                    boolean enabled=false;
                    for(UiObject2 save:device.findObjects(By.pkg(APP).text("Save copy")))if(save.isEnabled()){enabled=true;break;}
                    ready=!enabled&&APP.equals(device.getCurrentPackageName());
                }
            }catch(StaleObjectException stale){/* read-only observation; retry within bound */}
            if(ready){epubPriorIdentity(surface,false);return;}
            SystemClock.sleep(150);
        }
        QaTrace.require(false,QaTrace.Reason.CONTENT_REJECTED);
    }

    @Test public void actualEpub3RtlReadEditSaveCopyReopen()throws Exception{
        trace.stage(FORMAT_LAUNCH);launch("book.epub");byte[] source=bytes("format-source","book.epub");
        trace.stage(FORMAT_VISIBLE);epubDocumentName("book.epub");epubRead("Fixture Book",true,true);epubRead(FormatIndependent.OLD_EPUB,true,true);epubRead(FormatIndependent.ARABIC,true,true);
        // Actual chapter picker and second chapter content, not a title-only opening.
        epubTap("OEBPS/one.xhtml",true,true);epubTap("OEBPS/two.xhtml",false,false);
        epubRead(FormatIndependent.KEEP_CHAPTER,true,true);epubTap("OEBPS/two.xhtml",true,true);
        epubTap("OEBPS/one.xhtml",false,false);epubRead(FormatIndependent.OLD_EPUB,true,true);
        trace.stage(FORMAT_EDIT);
        trace.stage(EPUB_EDIT_MODE);epubTap("Edit book",true,true);epubRead("Replace text",true,true);epubRead("Exact existing text",true,true);
        trace.stage(EPUB_EDIT_OLD);epubField("Exact existing text",FormatIndependent.OLD_EPUB);
        trace.stage(EPUB_EDIT_REPLACEMENT);epubField("Replacement",FormatIndependent.NEW_EPUB);
        trace.stage(EPUB_EDIT_APPLY);epubTap("Apply edit",true,true);
        trace.stage(EPUB_EDIT_VERIFIED);epubRead("Edit applied in private session. Save copy to keep it.",true,false);
        trace.stage(FORMAT_SAVE);Export out=save(".epub");
        trace.stage(FORMAT_SOURCE_UNCHANGED);assertArrayEquals("Original EPUB source changed",source,bytes("format-source","book.epub"));
        trace.stage(FORMAT_VERIFY);FormatIndependent.verifyEpub(source,out.bytes);
        trace.stage(FORMAT_REOPEN);reopen(out);
        trace.stage(EPUB_REOPEN_VISIBLE);epubDocumentName(out.name);epubRead("Fixture Book",true,true);epubRead(FormatIndependent.NEW_EPUB,true,true);epubRead(FormatIndependent.ARABIC,true,true);
        trace.stage(FORMAT_EVIDENCE);retain("epub-output.epub",out.bytes);trace.stage(COMPLETE);
    }

    @Test public void actualEpub2AndDrmRefused()throws Exception{
        trace.stage(EPUB_REFUSAL_PREPARE_SURFACE);RefusalSurface prior=captureEpubRefusalSurface();
        trace.stage(FORMAT_LAUNCH);launch("epub2.epub");byte[] a=bytes("format-source","epub2.epub"),b=bytes("format-source","drm.epub");
        Set<String> before=outputs();if(prior.retained())assertEquals(prior.outputsBefore,before);
        trace.stage(FORMAT_REFUSAL_ONE);
        trace.stage(EPUB_REFUSAL_ONE_VISIBLE);epubRefusal(prior,"EPUB3 only");
        trace.stage(EPUB_REFUSAL_ONE_NOSAVE);epubNoSave(prior,"EPUB3 only");
        trace.stage(FORMAT_REFUSAL_TWO);launch("drm.epub");
        trace.stage(EPUB_REFUSAL_TWO_VISIBLE);epubRefusal(prior,"DRM/scripts/unsupported");
        trace.stage(EPUB_REFUSAL_TWO_NOSAVE);epubNoSave(prior,"DRM/scripts/unsupported");
        trace.stage(FORMAT_SOURCE_UNCHANGED);assertArrayEquals(a,bytes("format-source","epub2.epub"));assertArrayEquals(b,bytes("format-source","drm.epub"));assertEquals(before,outputs());trace.stage(COMPLETE);
    }

    // PDF-only read-side locator: the exact OfficeWorkspace root contains
    // the tagged header and the actual PDF LazyColumn, not the outer tabs.
    private static boolean pdfInside(android.graphics.Rect b,android.graphics.Rect within){
        return b!=null&&within!=null&&b.width()>0&&b.height()>0
                &&b.left>=within.left&&b.top>=within.top&&b.right<=within.right&&b.bottom<=within.bottom;
    }
    private UiObject2 pdfEditor(){
        if(!APP.equals(device.getCurrentPackageName()))return null;
        List<UiObject2> roots=device.findObjects(By.pkg(APP).res("office_editor"));
        if(roots.size()!=1)return null;
        UiObject2 root=roots.get(0);android.graphics.Rect b=root.getVisibleBounds();
        return APP.equals(root.getApplicationPackage())&&pdfInside(b,new android.graphics.Rect(0,0,device.getDisplayWidth(),device.getDisplayHeight()))?root:null;
    }
    private UiObject2 pdfObserve(BySelector selector,boolean duplicateLabelsAllowed){
        // Call only from bounded observation loops. Never retry an action.
        try{
            UiObject2 editor=pdfEditor();if(editor==null)return null;
            android.graphics.Rect bounds=editor.getVisibleBounds();
            List<UiObject2> visible=new ArrayList<>();
            for(UiObject2 node:editor.findObjects(selector))
                if(APP.equals(node.getApplicationPackage())&&pdfInside(node.getVisibleBounds(),bounds))visible.add(node);
            if(!APP.equals(device.getCurrentPackageName())||visible.isEmpty()
                    ||(!duplicateLabelsAllowed&&visible.size()!=1))return null;
            return visible.get(0);
        }catch(StaleObjectException stale){return null;}
    }
    private UiObject2 pdfWaitVisible(BySelector selector,long timeout){
        long end=SystemClock.uptimeMillis()+timeout;
        do{UiObject2 node=pdfObserve(selector,false);if(node!=null)return node;SystemClock.sleep(150);}while(SystemClock.uptimeMillis()<end);
        throw new AssertionError("Required visible PDF element absent");
    }
    private UiObject2 pdfScrollPanel(long end){
        do{
            try{
                UiObject2 editor=pdfEditor();if(editor!=null){
                    android.graphics.Rect bounds=editor.getVisibleBounds();List<UiObject2> panels=new ArrayList<>();
                    for(UiObject2 node:editor.findObjects(By.pkg(APP).scrollable(true))){
                        android.graphics.Rect b=node.getVisibleBounds();
                        if(APP.equals(node.getApplicationPackage())&&pdfInside(b,bounds)
                                &&b.height()>=100&&b.width()>device.getDisplayWidth()/2)panels.add(node);
                    }
                    if(panels.size()==1&&APP.equals(device.getCurrentPackageName()))return panels.get(0);
                }
            }catch(StaleObjectException stale){/* read only */}
            SystemClock.sleep(150);
        }while(SystemClock.uptimeMillis()<end);
        throw new AssertionError("Unique actual PDF scroll panel absent");
    }
    private UiObject2 pdfFindDirectional(BySelector selector,Direction direction,boolean duplicateLabelsAllowed){
        return pdfFindDirectionalUntil(selector,direction,duplicateLabelsAllowed,SystemClock.uptimeMillis()+WAIT,1000);
    }
    private UiObject2 pdfFindDirectionalUntil(BySelector selector,Direction direction,boolean duplicateLabelsAllowed,long end,long initialPause){
        // In the source PDF LazyColumn, page controls precede the page image,
        // which precedes the explicit native-gate status. Only a known
        // direction in this one actual panel is used, not other app surfaces.
        for(int i=0;i<=8&&SystemClock.uptimeMillis()<end;i++){
            UiObject2 node=null;
            long observeEnd=Math.min(end,SystemClock.uptimeMillis()+(i==0?initialPause:1000));
            do{node=pdfObserve(selector,duplicateLabelsAllowed);if(node!=null)return node;SystemClock.sleep(150);}while(SystemClock.uptimeMillis()<observeEnd);
            if(i==8||SystemClock.uptimeMillis()>=end)break;
            UiObject2 panel=pdfScrollPanel(end);
            assertTrue(APP.equals(device.getCurrentPackageName())&&SystemClock.uptimeMillis()<end);
            boolean more=panel.scroll(direction,.75f);SystemClock.sleep(150);
            long afterEnd=Math.min(end,SystemClock.uptimeMillis()+1000);
            do{node=pdfObserve(selector,duplicateLabelsAllowed);if(node!=null)return node;SystemClock.sleep(150);}while(SystemClock.uptimeMillis()<afterEnd);
            if(!more)break;
        }
        // Async render/semantics may settle after the last scroll. Observation
        // only until the original deadline, not another speculative gesture.
        while(SystemClock.uptimeMillis()<end){
            UiObject2 node=pdfObserve(selector,duplicateLabelsAllowed);if(node!=null)return node;SystemClock.sleep(150);
        }
        throw new AssertionError("Expected visible PDF panel element");
    }
    private UiObject2 pdfAwaitPagePreview(String description){
        long end=SystemClock.uptimeMillis()+WAIT;
        // PdfRenderer work is asynchronous. Attempt bounded observation first,
        // before navigating the actual panel. This verifies visible semantics,
        // not freshness of the bitmap; independent raster checks remain mandatory.
        return pdfFindDirectionalUntil(By.pkg(APP).desc(description),Direction.DOWN,false,end,5000);
    }
    private void pdfExplicitRefusal(){
        // Exact native refusal is emitted both in the workspace status and
        // inside the PDF panel. Both contain the same source-owned message.
        // A visible duplicate may establish text, never an action target.
        pdfFindDirectional(By.pkg(APP).text(PDF_UNSUPPORTED),Direction.DOWN,true);
    }
    private boolean exactPdfLabel(UiObject2 node,String label){
        if(label.equals(node.getText()))return true;
        List<UiObject2> child=node.findObjects(By.pkg(APP).text(label));
        return child.size()==1&&pdfInside(child.get(0).getVisibleBounds(),node.getVisibleBounds());
    }
    private void pdfRefusedSaveDisabled(){
        // PDF OfficeWorkspace always offers the exact tagged save button.
        // Do not mistake pending busy/hidden/missing Save for settled refusal.
        long end=SystemClock.uptimeMillis()+WAIT;
        do{
            try{
                UiObject2 save=pdfObserve(By.pkg(APP).res("editor_save_copy"),false);
                UiObject2 state=pdfObserve(By.pkg(APP).res("editor_save_state"),false);
                if(save!=null&&state!=null&&exactPdfLabel(save,"Save copy")&&exactPdfLabel(state,"Original unchanged")
                        &&APP.equals(device.getCurrentPackageName())){
                    assertFalse("Refused PDF exposed enabled Save copy",save.isEnabled());
                    return;
                }
            }catch(StaleObjectException stale){/* read only */}
            SystemClock.sleep(150);
        }while(SystemClock.uptimeMillis()<end);
        throw new AssertionError("Refused PDF save/state not verified");
    }

    @Test public void actualSupportedPdfPreviewEditVerifySaveCopyReopen()throws Exception{
        trace.stage(FORMAT_LAUNCH);launch("edit-supported.pdf");byte[] source=bytes("format-source","edit-supported.pdf");
        assertEquals("efb5ff55623c612545e2f2d9d12fda497d8bc4ed2ab3de69656e03a03528cb16",DocxSmokeTest.sha(source));
        trace.stage(FORMAT_VISIBLE);text("edit-supported.pdf");text("PDF preview");text("Page 1 / 3");panelDesc("Original page 1");
        // Known editable-supported fixture: must show native text object, not tolerate a read-only alternative.
        trace.stage(FORMAT_EDIT);clickEnabled(panel(FormatIndependent.OLD_PDF));panel("Replacement text");field(0,1,FormatIndependent.NEW_PDF);
        clickEnabled(panel("Queue replacement"));panel("Pending edits (1/8)");
        trace.stage(FORMAT_NATIVE_VERIFY);clickEnabled(panel("Verify 1 changes"));
        contains("All edits passed native verification. Save a separate copy to keep them.");
        panelDesc("Verified edited page 1");
        trace.stage(FORMAT_SAVE);Export out=save(".pdf");trace.stage(FORMAT_SOURCE_UNCHANGED);assertArrayEquals("Original PDF source changed",source,bytes("format-source","edit-supported.pdf"));
        trace.stage(FORMAT_VERIFY);FormatIndependent.verifyPdfRaster(app.getCacheDir(),source,out.bytes);
        trace.stage(FORMAT_REOPEN);reopen(out);verifiedPdfOutput=new RefusalSurface(out.id,out.name,DocxSmokeTest.sha(out.bytes),null);
        trace.stage(PDF_REOPEN_NAME);pdfWaitVisible(By.pkg(APP).text(out.name),WAIT);
        trace.stage(PDF_REOPEN_TITLE);pdfWaitVisible(By.pkg(APP).text("PDF preview"),WAIT);
        trace.stage(PDF_REOPEN_PAGE_ONE);pdfWaitVisible(By.pkg(APP).text("Page 1 / 3"),WAIT);
        trace.stage(PDF_REOPEN_PREVIEW_ONE);pdfAwaitPagePreview("Original page 1");
        // Generated mapped PDF is expected to reopen read-only AFTER a real verified save.
        trace.stage(PDF_REOPEN_REFUSAL);pdfExplicitRefusal();
        trace.stage(PDF_REOPEN_NOSAVE);pdfRefusedSaveDisabled();
        // Page traversal on reopened independently validated output.
        trace.stage(PDF_REOPEN_NEXT);UiObject2 next=pdfFindDirectional(By.pkg(APP).text("Next"),Direction.UP,false);
        assertTrue(APP.equals(device.getCurrentPackageName())&&next.isEnabled());next.click();
        trace.stage(PDF_REOPEN_PAGE_TWO);pdfWaitVisible(By.pkg(APP).text("Page 2 / 3"),WAIT);
        trace.stage(PDF_REOPEN_PREVIEW_TWO);pdfAwaitPagePreview("Original page 2");
        trace.stage(FORMAT_EVIDENCE);retain("pdf-output.pdf",out.bytes);trace.stage(COMPLETE);
    }

    @Test public void actualUnsupportedRotatedPdfReadOnlyPreview()throws Exception{
        trace.stage(FORMAT_LAUNCH);launch("read-only-rotated.pdf");byte[] source=bytes("format-source","read-only-rotated.pdf");
        Set<String> before=outputs();trace.stage(FORMAT_VISIBLE);text("read-only-rotated.pdf");text("PDF preview");text("Page 1 / 3");
        panelDesc("Original page 1");trace.stage(FORMAT_REFUSAL_ONE);
        trace.stage(PDF_ROTATED_REFUSAL);pdfExplicitRefusal();
        trace.stage(PDF_ROTATED_NOSAVE);pdfRefusedSaveDisabled();
        trace.stage(FORMAT_SOURCE_UNCHANGED);assertEquals(before,outputs());assertArrayEquals(source,bytes("format-source","read-only-rotated.pdf"));trace.stage(COMPLETE);
    }

    @Test public void actualFakePdfRefused()throws Exception{
        trace.stage(FORMAT_LAUNCH);launch("fake.pdf");byte[] source=bytes("format-source","fake.pdf");Set<String> before=outputs();
        trace.stage(FORMAT_REFUSAL_ONE);contains("Could not open file:");contains("Not a supported PDF.");noSave();
        trace.stage(FORMAT_SOURCE_UNCHANGED);assertEquals(before,outputs());assertArrayEquals(source,bytes("format-source","fake.pdf"));trace.stage(COMPLETE);
    }
}
