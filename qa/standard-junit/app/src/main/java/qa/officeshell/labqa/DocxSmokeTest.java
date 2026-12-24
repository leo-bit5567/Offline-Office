package qa.officeshell.labqa;

import android.app.Instrumentation;
import android.content.*;
import android.content.pm.*;
import android.database.Cursor;
import android.provider.OpenableColumns;
import android.graphics.Rect;
import android.os.*;
import android.net.Uri;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.webkit.WebView;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.*;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import org.junit.*;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import static qa.officeshell.labqa.QaTrace.Stage.*;
import static qa.officeshell.labqa.QaTrace.Reason.*;

@RunWith(AndroidJUnit4.class)
public final class DocxSmokeTest {
    static final String APP="org.example.officeshell.office.qa", TEST="qa.officeshell.labqa.junit",TOKEN="QAJUNITINSERT2026",MARKER="EDIT-ME-001";
    static final long WAIT=90000;
    private static final String READY="DOCX ready. Save a separate copy when finished.";
    Instrumentation instr;Context ctx;UiDevice device;File evidence;
    @Rule public final QaTrace trace=new QaTrace(QaTrace.Group.DOCX);
    @Before public void setup()throws Exception{setup(trace);}
    void setup(QaTrace t)throws Exception{
        t.stage(SETUP_CONTEXT);instr=InstrumentationRegistry.getInstrumentation();ctx=instr.getTargetContext();device=UiDevice.getInstance(instr);
        QaTrace.require(ctx!=null&&device!=null,CONTEXT_MISSING);
        t.stage(SETUP_EVIDENCE);evidence=ctx.getExternalFilesDir("qa-junit-results");
        QaTrace.require(evidence!=null&&(evidence.isDirectory()||evidence.mkdirs()),EVIDENCE_UNAVAILABLE);
    }
    @Test public void a_standardRunnerDiscoveryAndExactIdentity()throws Exception{identity();trace.stage(COMPLETE);}
    @Test public void b_exactGenericResolver()throws Exception{
        identity();PackageManager pm=ctx.getPackageManager();
        trace.stage(RESOLVE_EXACT);QaTrace.require(resolves(pm,new Intent(Intent.ACTION_VIEW).setDataAndType(FixtureProvider.SOURCE,FixtureProvider.MIME)),RESOLVER_MISSING);
        trace.stage(RESOLVE_GENERIC);QaTrace.require(resolves(pm,new Intent(Intent.ACTION_VIEW).setDataAndType(FixtureProvider.SOURCE,"application/octet-stream")),RESOLVER_MISSING);
        trace.stage(RESOLVE_UNRELATED);QaTrace.require(!resolves(pm,new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://qa.officeshell.labqa.junit.fixture/unrelated.bin"),"application/octet-stream")),UNRELATED_RESOLVED);
        trace.stage(RESOLVE_SEND);QaTrace.require(resolves(pm,new Intent(Intent.ACTION_SEND).setType(FixtureProvider.MIME)),RESOLVER_MISSING);
        trace.stage(COMPLETE);
    }
    @Test public void c_actualGrantedDocxVisibleEditSaveReopen()throws Exception{
        identity();
        try{
            trace.stage(LAUNCH_ORIGINAL);launcher("original",false);
            trace.stage(EDITOR_READY);editorReady("office-rich.docx");
            trace.stage(DOCUMENT_VISIBLE);UiObject2 marker=documentText(MARKER);
            trace.stage(EDIT_INPUT);marker.click();device.waitForIdle(500);String input=device.executeShellCommand("input text "+TOKEN);QaTrace.require(!input.contains("Error")&&!input.contains("Exception"),INPUT_FAILED);
            trace.stage(EDIT_VISIBLE);await(By.pkg(APP).textContains(TOKEN));
            trace.stage(IME_CHECK);hideImeIfVisible();
            trace.stage(SOURCE_READ);byte[] before=original();String originalHash=sha(before);
            trace.stage(CONTROL_PREPARE);setMode("ok");Set<String> ids=outputs();
            // A visible disabled control must not be clicked while private recovery serializes.
            trace.stage(SAVE_ENABLED);saveEnabled().click();
            trace.stage(PICKER_ROOT);selectControlledRoot();
            trace.stage(PICKER_SAVE);UiObject2 save=device.wait(Until.findObject(By.text("Save").enabled(true)),10000);if(save==null)save=await(By.text("SAVE").enabled(true));save.click();
            trace.stage(SAVE_VERIFIED);UiObject2 ok=device.wait(Until.findObject(By.pkg(APP).textContains("Saved copy verified byte-for-byte")),WAIT);QaTrace.require(ok!=null,SAVE_STATUS_ABSENT);visible(ok);
            trace.stage(OUTPUT_DISCOVERY);Set<String> out=outputs();out.removeAll(ids);QaTrace.require(out.size()==1,OUTPUT_COUNT);String id=out.iterator().next();String outputName=outputName(id);
            trace.stage(OUTPUT_READ);byte[] exported=bytes(Uri.withAppendedPath(Uri.withAppendedPath(ControlProvider.BASE,"output"),id));
            trace.stage(OUTPUT_VERIFY);try{DocxIndependent.verify(before,exported,TOKEN);}catch(Exception|AssertionError rejected){QaTrace.require(false,CONTENT_REJECTED);}
            trace.stage(ORIGINAL_UNCHANGED);QaTrace.require(originalHash.equals(sha(original())),ORIGINAL_CHANGED);
            trace.stage(EVIDENCE_WRITE);try(FileOutputStream s=new FileOutputStream(new File(evidence,"edited-output.docx"))){s.write(exported);s.getFD().sync();}
            trace.stage(REOPEN_LAUNCH);launcher(id,false);
            trace.stage(REOPEN_READY);editorReady(outputName);
            trace.stage(REOPEN_VISIBLE);documentText(TOKEN);
            trace.stage(CLEANUP);setMode("ok");
            trace.stage(COMPLETE);
        }finally{
            // Best-effort restore on failure, without changing its recorded stage or hiding the failure.
            try{setMode("ok");}catch(Exception ignored){}
        }
    }
    void identity()throws Exception{identity(trace);}
    void identity(QaTrace t)throws Exception{
        t.stage(IDENTITY_PACKAGE);PackageInfo p=ctx.getPackageManager().getPackageInfo(APP,PackageManager.GET_PERMISSIONS|PackageManager.GET_SIGNING_CERTIFICATES);
        QaTrace.require(p.getLongVersionCode()==9L&&APP.equals(p.packageName)&&APP.equals(ctx.getPackageName()),PACKAGE_MISMATCH);
        t.stage(IDENTITY_PERMISSIONS);List<String> permissions=Arrays.asList(p.requestedPermissions==null?new String[0]:p.requestedPermissions);
        QaTrace.require(!permissions.contains("android.permission.INTERNET")&&!permissions.contains("android.permission.ACCESS_NETWORK_STATE"),NETWORK_PERMISSION_PRESENT);
        t.stage(IDENTITY_APK);String supplied=InstrumentationRegistry.getArguments().getString("expectedSha");String actual;
        try(InputStream in=new FileInputStream(p.applicationInfo.sourceDir)){actual=sha(DocxIndependent.read(in,64*1024*1024));}
        QaTrace.require(supplied!=null&&supplied.matches("[0-9a-f]{64}")&&supplied.equals(actual),APK_HASH_MISMATCH);
        t.stage(IDENTITY_SIGNER);String expectedSigner=InstrumentationRegistry.getArguments().getString("expectedSignerSha");
        QaTrace.require(expectedSigner!=null&&expectedSigner.matches("[0-9a-f]{64}")&&p.signingInfo!=null&&p.signingInfo.getApkContentsSigners().length==1,SIGNER_MISMATCH);
        String sig=sha(p.signingInfo.getApkContentsSigners()[0].toByteArray());QaTrace.require(expectedSigner.equals(sig),SIGNER_MISMATCH);
        t.stage(IDENTITY_WEBVIEW);PackageInfo w=WebView.getCurrentWebViewPackage();QaTrace.require(w!=null&&w.versionName!=null,WEBVIEW_UNAVAILABLE);
    }
    boolean resolves(PackageManager pm,Intent i){return pm.queryIntentActivities(i,PackageManager.MATCH_DEFAULT_ONLY).stream().anyMatch(x->APP.equals(x.activityInfo.packageName));}
    void launcher(String id,boolean generic)throws Exception{
        QaTrace.require(QaLaunchProtocol.validId(id),LAUNCH_FAILED);
        String nonce=UUID.randomUUID().toString().replace("-","");
        // No -W: the helper forwards immediately and may never draw the activity that -W waits for.
        QaShellLaunch.run(instr.getUiAutomation(),id,generic,nonce);
        awaitDispatch(nonce);
        Uri source="original".equals(id)?FixtureProvider.SOURCE:OutputProvider.uri(id);
        long end=SystemClock.elapsedRealtime()+10000;
        while(SystemClock.elapsedRealtime()<end){
            if(ctx.checkUriPermission(source,android.os.Process.myPid(),android.os.Process.myUid(),Intent.FLAG_GRANT_READ_URI_PERMISSION)==PackageManager.PERMISSION_GRANTED){proveSourceRead(id,source);return;}
            SystemClock.sleep(100);
        }
        QaTrace.require(false,LAUNCH_SOURCE_GRANT_MISSING);
    }
    private void proveSourceRead(String id,Uri source)throws Exception{
        // Independent, byte- and time-bounded read of the actual URI the app was granted.
        ExecutorService worker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"qa-source-read");t.setDaemon(true);return t;});
        Future<Boolean> read=worker.submit(()->{
            byte[] direct;
            try(InputStream in=ctx.getContentResolver().openInputStream(source)){
                if(in==null)throw new IOException("Synthetic source unavailable");direct=DocxIndependent.read(in,4*1024*1024);
            }
            byte[] expected="original".equals(id)?original():bytes(Uri.withAppendedPath(Uri.withAppendedPath(ControlProvider.BASE,"output"),id));
            return direct.length>0&&Arrays.equals(direct,expected);
        });
        try{QaTrace.require(read.get(10,TimeUnit.SECONDS),LAUNCH_SOURCE_BYTES_MISMATCH);}
        catch(TimeoutException timeout){QaTrace.require(false,LAUNCH_SOURCE_READ_TIMEOUT);}
        catch(ExecutionException readFailure){QaTrace.require(false,LAUNCH_SOURCE_READ_FAILED);}
        finally{read.cancel(true);worker.shutdownNow();}
    }
    private void awaitDispatch(String nonce){
        long end=SystemClock.elapsedRealtime()+20000;boolean anyResponse=false,denied=false;
        while(SystemClock.elapsedRealtime()<end){
            Bundle b;
            try{b=ctx.getContentResolver().call(ControlProvider.BASE,"launch-status",nonce,null);}
            catch(SecurityException notYetVisible){denied=true;SystemClock.sleep(150);continue;}
            catch(IllegalArgumentException notYetRegistered){SystemClock.sleep(150);continue;}
            catch(RuntimeException failure){QaTrace.require(false,HELPER_RECEIPT_FAILED);return;}
            if(b==null){SystemClock.sleep(150);continue;}
            anyResponse=true;String raw=b.getString("state");QaLaunchProtocol.Receipt state;
            try{state=QaLaunchProtocol.Receipt.valueOf(raw);}catch(IllegalArgumentException|NullPointerException malformed){QaTrace.require(false,HELPER_RECEIPT_FAILED);return;}
            switch(state){
                case DISPATCHED:return;
                case NONE:case STARTED:case CONTROL_GRANT_READY:break;
                case INVALID_REQUEST:QaTrace.require(false,HELPER_INVALID_REQUEST);return;
                case SOURCE_PREPARE_FAILED:QaTrace.require(false,HELPER_SOURCE_PREPARE_FAILED);return;
                case CONTROL_GRANT_DENIED:QaTrace.require(false,HELPER_CONTROL_GRANT_DENIED);return;
                case CONTROL_GRANT_FAILED:QaTrace.require(false,HELPER_CONTROL_GRANT_FAILED);return;
                case TARGET_START_DENIED:QaTrace.require(false,HELPER_TARGET_START_DENIED);return;
                case TARGET_START_FAILED:QaTrace.require(false,HELPER_TARGET_START_FAILED);return;
            }
            SystemClock.sleep(150);
        }
        if(!anyResponse)QaTrace.require(false,denied?HELPER_RECEIPT_DENIED:HELPER_RECEIPT_UNAVAILABLE);
        QaTrace.require(false,HELPER_ACK_TIMEOUT);
    }
    private UiObject2 visible(UiObject2 n){Rect b=n.getVisibleBounds();QaTrace.require(b.width()>0&&b.height()>0,NODE_GEOMETRY);return n;}
    UiObject2 await(BySelector selector){UiObject2 n=device.wait(Until.findObject(selector),WAIT);QaTrace.require(n!=null,NODE_TIMEOUT);return visible(n);}
    private UiObject2 saveEnabled(){
        UiObject2 n=device.wait(Until.findObject(By.pkg(APP).res("editor_save_copy").enabled(true)),WAIT);
        if(n==null){QaTrace.require(device.hasObject(By.pkg(APP).res("editor_save_copy")),CONTROL_MISSING);QaTrace.require(false,CONTROL_DISABLED);}
        visible(n);
        QaTrace.require("Save copy".equals(n.getText())||n.hasObject(By.text("Save copy")),CONTROL_LABEL);
        return n;
    }
    private void editorReady(String expectedName){
        long end=SystemClock.elapsedRealtime()+WAIT;
        while(SystemClock.elapsedRealtime()<end){
            if(device.hasObject(By.pkg(APP).text("Unable to open document")))QaTrace.require(false,EDITOR_FAILED);
            UiObject2 name=device.findObject(By.pkg(APP).res("document_name").text(expectedName));
            UiObject2 ready=device.findObject(By.pkg(APP).textContains(READY));
            if(name!=null&&ready!=null){visible(name);visible(ready);saveEnabled();return;}
            SystemClock.sleep(200);
        }
        QaTrace.require(device.hasObject(By.pkg(APP).res("document_name").text(expectedName)),DOCUMENT_NAME_MISSING);
        QaTrace.require(false,EDITOR_READY_TIMEOUT);
    }
    private UiObject2 documentText(String token)throws Exception{
        // First wait for an actual accessible, nonzero text node. If offscreen after native ready,
        // perform only bounded real user swipes inside the visible WebView, not DOM injection.
        long deadline=SystemClock.elapsedRealtime()+WAIT;
        BySelector text=By.pkg(APP).textContains(token);
        for(int i=0;i<4;i++){
            UiObject2 node=device.wait(Until.findObject(text),Math.min(6000,Math.max(1,deadline-SystemClock.elapsedRealtime())));
            if(node!=null){Rect b=node.getVisibleBounds();if(b.width()>0&&b.height()>0)return node;}
            if(i==3)break;
            UiObject2 surface=device.wait(Until.findObject(By.pkg(APP).clazz("android.webkit.WebView")),5000);
            QaTrace.require(surface!=null,WEB_SURFACE_MISSING);Rect b=surface.getVisibleBounds();
            QaTrace.require(b.width()>20&&b.height()>40,WEB_SURFACE_MISSING);
            device.swipe(b.centerX(),b.top+b.height()*4/5,b.centerX(),b.top+b.height()/5,18);
        }
        long remaining=Math.max(1,deadline-SystemClock.elapsedRealtime());UiObject2 node=device.wait(Until.findObject(text),remaining);
        QaTrace.require(node!=null,NODE_TIMEOUT);return visible(node);
    }
    private void hideImeIfVisible(){
        // Only press Back when a genuine visible input-method accessibility window is observed.
        List<AccessibilityWindowInfo> windows;
        try{windows=instr.getUiAutomation().getWindows();}catch(RuntimeException unavailable){return;}
        if(windows==null)return;
        for(AccessibilityWindowInfo window:windows){
            if(window.getType()!=AccessibilityWindowInfo.TYPE_INPUT_METHOD)continue;
            AccessibilityNodeInfo root=window.getRoot();Rect bounds=new Rect();window.getBoundsInScreen(bounds);
            if(root!=null&&root.isVisibleToUser()&&bounds.width()>0&&bounds.height()>0){device.pressBack();device.waitForIdle(500);return;}
        }
    }
    private void selectControlledRoot(){
        UiObject2 root=device.wait(Until.findObject(By.text(OutputProvider.TITLE)),5000);
        if(root==null){UiObject2 drawer=device.wait(Until.findObject(By.desc("Open navigation drawer")),5000);if(drawer==null)drawer=device.wait(Until.findObject(By.desc("Show roots")),10000);QaTrace.require(drawer!=null,PICKER_ROOT_MISSING);visible(drawer).click();root=device.wait(Until.findObject(By.text(OutputProvider.TITLE)),10000);}
        QaTrace.require(root!=null,PICKER_ROOT_MISSING);visible(root).click();
    }
    private String outputName(String id){
        Uri u=OutputProvider.uri(id);
        try(Cursor c=ctx.getContentResolver().query(u,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            QaTrace.require(c!=null&&c.moveToFirst(),OUTPUT_NAME_INVALID);String name=c.getString(0);
            QaTrace.require(name!=null&&name.length()<=255&&!name.equals("office-rich.docx")&&name.toLowerCase(Locale.ROOT).endsWith(".docx"),OUTPUT_NAME_INVALID);
            return name;
        }
    }
    byte[] original()throws IOException{return bytes(Uri.withAppendedPath(ControlProvider.BASE,"original.docx"));}
    byte[] bytes(Uri u)throws IOException{try(InputStream in=ctx.getContentResolver().openInputStream(u)){assertNotNull(in);return DocxIndependent.read(in,4*1024*1024);}}
    void setMode(String mode){Bundle b=ctx.getContentResolver().call(ControlProvider.BASE,"set-mode",mode,null);assertNotNull(b);}
    Set<String> outputs(){Bundle b=ctx.getContentResolver().call(ControlProvider.BASE,"list-outputs",null,null);assertNotNull(b);return new HashSet<>(b.getStringArrayList("ids"));}
    static String sha(byte[] b)throws Exception{StringBuilder s=new StringBuilder();for(byte x:MessageDigest.getInstance("SHA-256").digest(b))s.append(String.format(Locale.ROOT,"%02x",x&255));return s.toString();}
}
