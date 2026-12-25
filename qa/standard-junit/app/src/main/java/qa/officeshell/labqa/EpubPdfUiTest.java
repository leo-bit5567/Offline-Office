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

    @Test public void actualEpub3RtlReadEditSaveCopyReopen()throws Exception{
        trace.stage(FORMAT_LAUNCH);launch("book.epub");byte[] source=bytes("format-source","book.epub");
        trace.stage(FORMAT_VISIBLE);text("book.epub");text("Fixture Book");panel(FormatIndependent.OLD_EPUB);panel(FormatIndependent.ARABIC);
        // Actual chapter picker and second chapter content, not a title-only opening.
        clickEnabled(panel("OEBPS/one.xhtml"));clickEnabled(visible(By.pkg(APP).text("OEBPS/two.xhtml"),WAIT));
        panel(FormatIndependent.KEEP_CHAPTER);clickEnabled(panel("OEBPS/two.xhtml"));
        clickEnabled(visible(By.pkg(APP).text("OEBPS/one.xhtml"),WAIT));panel(FormatIndependent.OLD_EPUB);
        trace.stage(FORMAT_EDIT);clickEnabled(panel("Edit book"));panel("Replace text");panel("Exact existing text");
        field(0,2,FormatIndependent.OLD_EPUB);field(1,2,FormatIndependent.NEW_EPUB);
        clickEnabled(panel("Apply edit"));contains("Edit applied in private session");
        trace.stage(FORMAT_SAVE);Export out=save(".epub");
        trace.stage(FORMAT_SOURCE_UNCHANGED);assertArrayEquals("Original EPUB source changed",source,bytes("format-source","book.epub"));
        trace.stage(FORMAT_VERIFY);FormatIndependent.verifyEpub(source,out.bytes);
        trace.stage(FORMAT_REOPEN);reopen(out);text(out.name);text("Fixture Book");panel(FormatIndependent.NEW_EPUB);panel(FormatIndependent.ARABIC);
        trace.stage(FORMAT_EVIDENCE);retain("epub-output.epub",out.bytes);trace.stage(COMPLETE);
    }

    @Test public void actualEpub2AndDrmRefused()throws Exception{
        trace.stage(FORMAT_LAUNCH);launch("epub2.epub");byte[] a=bytes("format-source","epub2.epub"),b=bytes("format-source","drm.epub");
        Set<String> before=outputs();trace.stage(FORMAT_REFUSAL_ONE);contains("Could not open file:");contains("EPUB3 only");noSave();
        trace.stage(FORMAT_REFUSAL_TWO);launch("drm.epub");contains("Could not open file:");contains("DRM/scripts/unsupported");noSave();
        trace.stage(FORMAT_SOURCE_UNCHANGED);assertArrayEquals(a,bytes("format-source","epub2.epub"));assertArrayEquals(b,bytes("format-source","drm.epub"));assertEquals(before,outputs());trace.stage(COMPLETE);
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
        trace.stage(FORMAT_REOPEN);reopen(out);text(out.name);text("PDF preview");text("Page 1 / 3");panelDesc("Original page 1");
        // Generated mapped PDF is expected to reopen read-only AFTER a real verified save.
        contains(PDF_UNSUPPORTED);noSave();
        // Page traversal on reopened independently validated output.
        clickEnabled(findPanel(By.pkg(APP).text("Next")));text("Page 2 / 3");panelDesc("Original page 2");
        trace.stage(FORMAT_EVIDENCE);retain("pdf-output.pdf",out.bytes);trace.stage(COMPLETE);
    }

    @Test public void actualUnsupportedRotatedPdfReadOnlyPreview()throws Exception{
        trace.stage(FORMAT_LAUNCH);launch("read-only-rotated.pdf");byte[] source=bytes("format-source","read-only-rotated.pdf");
        Set<String> before=outputs();trace.stage(FORMAT_VISIBLE);text("read-only-rotated.pdf");text("PDF preview");text("Page 1 / 3");
        panelDesc("Original page 1");trace.stage(FORMAT_REFUSAL_ONE);contains(PDF_UNSUPPORTED);noSave();
        trace.stage(FORMAT_SOURCE_UNCHANGED);assertEquals(before,outputs());assertArrayEquals(source,bytes("format-source","read-only-rotated.pdf"));trace.stage(COMPLETE);
    }

    @Test public void actualFakePdfRefused()throws Exception{
        trace.stage(FORMAT_LAUNCH);launch("fake.pdf");byte[] source=bytes("format-source","fake.pdf");Set<String> before=outputs();
        trace.stage(FORMAT_REFUSAL_ONE);contains("Could not open file:");contains("Not a supported PDF.");noSave();
        trace.stage(FORMAT_SOURCE_UNCHANGED);assertEquals(before,outputs());assertArrayEquals(source,bytes("format-source","fake.pdf"));trace.stage(COMPLETE);
    }
}
