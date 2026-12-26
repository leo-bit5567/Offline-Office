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
import android.view.KeyEvent;
import android.util.Log;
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
    private QaColorMarkerGeometry.Region colorOriginal,colorEdited;
    private boolean colorEligible,initialProbe;
    private String originalFixtureSha;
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
            trace.stage(LAUNCH_ORIGINAL);launcher("original",false,QaColorMarkerLocator.ORIGINAL_SHA256);
            originalFixtureSha=sha(original());colorEligible=QaColorMarkerLocator.ORIGINAL_SHA256.equals(originalFixtureSha);
            QaTrace.require(colorEligible,CONTENT_REJECTED);
            trace.stage(EDITOR_READY);editorReady("office-rich.docx");
            trace.stage(DOCUMENT_VISIBLE);MarkerPoint marker=visibleMarker(QaColorMarkerLocator.Phase.ORIGINAL);
            trace.stage(EDIT_INPUT);
            QaTrace.require(APP.equals(device.getCurrentPackageName()),INPUT_FAILED);
            QaTrace.require(device.click(marker.x,marker.y),INPUT_FAILED);
            device.waitForIdle(500);
            QaTrace.require(device.pressKeyCode(KeyEvent.KEYCODE_MOVE_END),INPUT_FAILED);
            String input=device.executeShellCommand("input text "+TOKEN);QaTrace.require(!input.contains("Error")&&!input.contains("Exception"),INPUT_FAILED);
            trace.stage(EDIT_VISIBLE);hideImeIfVisible();visibleMarker(QaColorMarkerLocator.Phase.EDITED);
            trace.stage(IME_CHECK);hideImeIfVisible();
            trace.stage(SOURCE_READ);byte[] before=original();String originalHash=sha(before);
            QaTrace.require(QaColorMarkerLocator.ORIGINAL_SHA256.equals(originalHash),CONTENT_REJECTED);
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
            String exportedSha=sha(exported);
            trace.stage(REOPEN_LAUNCH);launcher(id,false,exportedSha);
            trace.stage(REOPEN_READY);editorReady(outputName);
            trace.stage(REOPEN_VISIBLE);visibleMarker(QaColorMarkerLocator.Phase.REOPENED);
            Uri reopened=OutputProvider.uri(id);QaTrace.require(ctx.checkUriPermission(reopened,android.os.Process.myPid(),android.os.Process.myUid(),Intent.FLAG_GRANT_READ_URI_PERMISSION)==PackageManager.PERMISSION_GRANTED,LAUNCH_SOURCE_GRANT_MISSING);
            proveSourceRead(id,reopened,exportedSha);QaTrace.require(QaColorMarkerLocator.ORIGINAL_SHA256.equals(sha(original())),ORIGINAL_CHANGED);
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
    void launcher(String id,boolean generic,String expectedSha)throws Exception{
        QaTrace.require(QaLaunchProtocol.validId(id),LAUNCH_FAILED);
        String nonce=UUID.randomUUID().toString().replace("-","");
        // No -W: the helper forwards immediately and may never draw the activity that -W waits for.
        QaShellLaunch.run(instr.getUiAutomation(),id,generic,nonce);
        awaitDispatch(nonce);
        Uri source="original".equals(id)?FixtureProvider.SOURCE:OutputProvider.uri(id);
        long end=SystemClock.elapsedRealtime()+10000;
        while(SystemClock.elapsedRealtime()<end){
            if(ctx.checkUriPermission(source,android.os.Process.myPid(),android.os.Process.myUid(),Intent.FLAG_GRANT_READ_URI_PERMISSION)==PackageManager.PERMISSION_GRANTED){proveSourceRead(id,source,expectedSha);return;}
            SystemClock.sleep(100);
        }
        QaTrace.require(false,LAUNCH_SOURCE_GRANT_MISSING);
    }
    private void proveSourceRead(String id,Uri source,String expectedSha)throws Exception{
        // Independent, byte- and time-bounded read of the actual URI the app was granted.
        ExecutorService worker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"qa-source-read");t.setDaemon(true);return t;});
        Future<Boolean> read=worker.submit(()->{
            byte[] direct;
            try(InputStream in=ctx.getContentResolver().openInputStream(source)){
                if(in==null)throw new IOException("Synthetic source unavailable");direct=DocxIndependent.read(in,4*1024*1024);
            }
            byte[] expected="original".equals(id)?original():bytes(Uri.withAppendedPath(Uri.withAppendedPath(ControlProvider.BASE,"output"),id));
            return DocxIndependent.exactSourceBytes(direct,expected,expectedSha);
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
                case CONTROL_ONLY_READY:QaTrace.require(false,HELPER_RECEIPT_FAILED);return;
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
    private static final class MarkerPoint{
        final int x,y; MarkerPoint(int x,int y){this.x=x;this.y=y;}
    }
    private boolean diagnostic(QaAxProbe.Phase phase){
        try{return QaAxProbe.reportFailure(instr.getUiAutomation(),phase);}
        catch(RuntimeException ignored){return false; /* no raw diagnostic content */}
    }
    private static boolean fallbackAllowed(QaCharacterMarkerLocator.Result result){
        if(result.contradictoryTarget())return false;
        QaCharacterMarkerLocator.ResultCode reason=result.code;
        // A missing/unusable range is different from positive ambiguity, wrong window,
        // failed mode restoration, or a stale scan. Those never authorize fallback.
        return reason==QaCharacterMarkerLocator.ResultCode.NO_TEXT||
            reason==QaCharacterMarkerLocator.ResultCode.NO_CHARACTER_DATA||
            reason==QaCharacterMarkerLocator.ResultCode.INVALID_GEOMETRY||
            reason==QaCharacterMarkerLocator.ResultCode.PIXEL_NOT_CORROBORATED;
    }
    private static boolean unsafeAx(QaCharacterMarkerLocator.ResultCode reason){
        return reason==QaCharacterMarkerLocator.ResultCode.RESTORE_FAILED||reason==QaCharacterMarkerLocator.ResultCode.TIMEOUT||
            reason==QaCharacterMarkerLocator.ResultCode.ERROR||reason==QaCharacterMarkerLocator.ResultCode.MODE_UNAVAILABLE||reason==QaCharacterMarkerLocator.ResultCode.PROFILE_MISMATCH;
    }
    private static boolean unsafeColor(QaColorMarkerLocator.Result color){
        if(color==null)return false;
        return color.code==QaColorMarkerLocator.Code.RESTORE_FAILED||color.code==QaColorMarkerLocator.Code.TIMEOUT||
            color.code==QaColorMarkerLocator.Code.ERROR||color.code==QaColorMarkerLocator.Code.MODE_UNAVAILABLE||color.code==QaColorMarkerLocator.Code.PROFILE_MISMATCH;
    }
    private QaCharacterMarkerLocator.Result exactMarker(QaCharacterMarkerLocator.Marker token){
        android.util.DisplayMetrics metrics=ctx.getResources().getDisplayMetrics();
        return QaMarkerProfile.metrics(metrics.densityDpi,metrics.density)?QaCharacterMarkerLocator.locateStable(instr.getUiAutomation(),token):QaCharacterMarkerLocator.Result.fail(QaCharacterMarkerLocator.ResultCode.PROFILE_MISMATCH);
    }
    private QaColorMarkerLocator.Result colorMarker(QaColorMarkerLocator.Phase phase,QaColorMarkerGeometry.Region original,QaColorMarkerGeometry.Region edited){
        android.util.DisplayMetrics metrics=ctx.getResources().getDisplayMetrics();
        return QaMarkerProfile.metrics(metrics.densityDpi,metrics.density)?
            QaColorMarkerLocator.locateStable(instr.getUiAutomation(),metrics.density,phase,original,edited):
            QaColorMarkerLocator.Result.fail(QaColorMarkerLocator.Code.PROFILE_MISMATCH);
    }
    private MarkerPoint visibleMarker(QaColorMarkerLocator.Phase phase){
        boolean initial=phase==QaColorMarkerLocator.Phase.ORIGINAL;
        boolean reopen=phase==QaColorMarkerLocator.Phase.REOPENED;
        long deadline=SystemClock.elapsedRealtime()+WAIT;boolean safeDiagnostic=true,revealRequested=false;
        QaCharacterMarkerLocator.Result beforeReveal=null,firstDomCandidate=null;
        boolean firstNoReveal=false,terminalNoReveal=false;long finalObservation=0;
        QaCharacterMarkerLocator.Marker token=initial?QaCharacterMarkerLocator.Marker.ORIGINAL:QaCharacterMarkerLocator.Marker.INSERTED;
        for(int attempt=0;attempt<2&&SystemClock.elapsedRealtime()<deadline;attempt++){
            QaCharacterMarkerLocator.Result ax=exactMarker(token);
            boolean exact=ax.code==QaCharacterMarkerLocator.ResultCode.FOUND;
            // Color may establish a baseline for a later fallback even when exact AX succeeds.
            boolean canColor=colorEligible&&(initial||colorOriginal!=null)&&(!reopen||colorEdited!=null);
            if(!exact&&!revealRequested&&fallbackAllowed(ax)&&initial&&canColor&&!initialProbe){initialProbe=true;QaTrace.require(diagnostic(QaAxProbe.Phase.INITIAL),NODE_TIMEOUT);}
            QaColorMarkerLocator.Result color=null;
            // The color baseline is optional when exact AX and per-character pixels
            // succeed. Reacquire exact geometry after any optional screenshot scan.
            if(canColor&&(exact?!reopen:!revealRequested&&fallbackAllowed(ax))){
                color=colorMarker(phase,colorOriginal,colorEdited);
                if(color.code==QaColorMarkerLocator.Code.FOUND){if(initial)colorOriginal=color.region;else if(!reopen)colorEdited=color.region;}
            }
            if(exact&&initial&&color!=null&&!unsafeColor(color)){
                // Optional baseline scan may invalidate geometry; never use its stale
                // coordinates after a failed fresh AX acquisition, even at deadline.
                color=null;
                if(SystemClock.elapsedRealtime()<deadline){
                    ax=exactMarker(token);
                    exact=ax.code==QaCharacterMarkerLocator.ResultCode.FOUND;
                    if(!exact&&!revealRequested&&canColor&&fallbackAllowed(ax)&&!initialProbe){initialProbe=true;QaTrace.require(diagnostic(QaAxProbe.Phase.INITIAL),NODE_TIMEOUT);}
                    if(!exact&&!revealRequested&&canColor&&fallbackAllowed(ax)&&SystemClock.elapsedRealtime()<deadline)
                        color=colorMarker(phase,null,null);
                    if(color!=null&&color.code==QaColorMarkerLocator.Code.FOUND)colorOriginal=color.region;
                }else{ax=QaCharacterMarkerLocator.Result.fail(QaCharacterMarkerLocator.ResultCode.TIMEOUT);exact=false;}
            }
            QaTargetRevealPolicy.Result navigation=QaTargetRevealPolicy.Result.none();
            // Positive target offscreen is a contradiction, never a color fallback.
            // Only the exact source-owned ORIGINAL can request one target-specific
            // accessibility scroll. A fresh exact character/pixel proof is mandatory.
            if(initial&&attempt==0&&colorEligible&&!exact&&color==null&&
                ax.code==QaCharacterMarkerLocator.ResultCode.NO_TEXT&&ax.path==QaVirtualAncestorPolicy.Path.TARGET_OFFSCREEN&&
                SystemClock.elapsedRealtime()<deadline){
                android.util.DisplayMetrics metrics=ctx.getResources().getDisplayMetrics();
                navigation=QaMarkerProfile.metrics(metrics.densityDpi,metrics.density)?
                    QaCharacterMarkerLocator.revealOriginal(instr.getUiAutomation(),ax):
                    QaTargetRevealPolicy.Result.fail(QaTargetRevealPolicy.Code.PROFILE_MISMATCH);
            }
            QaExactMarkerGeometry.Hit domHit=null;String domProof="NOT_CHECKED";QaCharacterMarkerLocator.DomDiagnostic domDiagnostic=new QaCharacterMarkerLocator.DomDiagnostic();
            if(safeDiagnostic&&colorEligible&&!revealRequested&&!unsafeAx(ax.code)&&!unsafeColor(color)&&!navigation.unsafe()&&
                QaCharacterMarkerLocator.domRow(ax,color,navigation,initial)){
                if(attempt==0)firstDomCandidate=ax;
                else if(firstDomCandidate!=null&&SystemClock.elapsedRealtime()<deadline){
                    domHit=QaCharacterMarkerLocator.proveDomStable(instr.getUiAutomation(),token,originalFixtureSha,firstDomCandidate,ax,deadline,domDiagnostic);
                    domProof=domHit!=null&&SystemClock.elapsedRealtime()<deadline?(domDiagnostic.inlineCorroborated?"INLINE_CORROBORATED":"CORROBORATED"):"REFUSED";
                    if(domHit!=null&&domProof.equals("REFUSED"))domDiagnostic.reason=QaCharacterMarkerLocator.DomRefusal.DEADLINE;
                }
            }
            Log.i("OfflineOfficeMarker","QA_MARKER6 phase="+phase.name()+" ax="+ax.code.name()+
                " color="+(color==null?"NOT_CHECKED":color.code.name())+
                " ax_path="+ax.path.name()+" ax_pixels="+ax.pixel.name()+
                " color_shape="+(color==null?"NOT_CHECKED":color.shape.name())+
                " color_scale="+(color==null?"NOT_CHECKED":color.scale.name())+
                " color_viewport="+(color==null?"NOT_CHECKED":color.viewport.name())+
                " reveal_target="+navigation.target.name()+" reveal="+navigation.code.name()+" dom_proof="+domProof+" dom_refusal="+domDiagnostic.reason.name());
            // Never resume an interaction after the accessibility state is unrestored or a
            // bounded worker may still be in flight, even if an earlier optional scan succeeded.
            if(unsafeAx(ax.code)||unsafeColor(color)||navigation.unsafe()){safeDiagnostic=false;break;}
            if(domProof.equals("CORROBORATED")||domProof.equals("INLINE_CORROBORATED")){if(SystemClock.elapsedRealtime()<deadline)return new MarkerPoint(domHit.x,domHit.y);safeDiagnostic=false;break;}
            if(domProof.equals("REFUSED")){safeDiagnostic=false;break;}
            finalObservation=SystemClock.elapsedRealtime();
            if(initial&&colorEligible&&!revealRequested){
                if(attempt==0)firstNoReveal=QaDomFailureDiagnostic.noRevealRow(ax,color,navigation,false);
                else terminalNoReveal=firstNoReveal&&QaDomFailureDiagnostic.noRevealRow(ax,color,navigation,true);
            }
            if(navigation.code==QaTargetRevealPolicy.Code.REQUESTED){
                revealRequested=true;beforeReveal=ax;colorOriginal=null;device.waitForIdle(500);continue;
            }
            if(exact&&(!revealRequested||QaTargetRevealPolicy.freshExactProof(exact,ax.pixel==QaCharacterMarkerLocator.Pixel.CORROBORATED,ax.hit!=null)))
                return new MarkerPoint(ax.hit.x,ax.hit.y);
            if(!revealRequested&&color!=null&&color.code==QaColorMarkerLocator.Code.FOUND)return new MarkerPoint(color.region.tapX(),color.region.tapY());
            if(revealRequested){
                // Diagnostic only after the actual strict second attempt already
                // failed. Its results cannot resume input, use color fallback, or pass.
                if(initial&&colorEligible&&beforeReveal!=null&&ax.code==QaCharacterMarkerLocator.ResultCode.NO_TEXT&&
                    ax.path==QaVirtualAncestorPolicy.Path.TARGET_OFFSCREEN){
                    android.util.DisplayMetrics metrics=ctx.getResources().getDisplayMetrics();
                    if(QaMarkerProfile.metrics(metrics.densityDpi,metrics.density))try{
                        safeDiagnostic=QaCharacterMarkerLocator.reportViewportFailure(instr.getUiAutomation(),beforeReveal,ax);
                        if(safeDiagnostic)safeDiagnostic=QaDomFailureDiagnostic.observe(originalFixtureSha,QaDomFailureDiagnostic.Trigger.POST_REVEAL,finalObservation);
                    }catch(RuntimeException diagnosticUnavailable){safeDiagnostic=false;}
                }
                break;
            }
            if(!fallbackAllowed(ax))break;
            // A second bounded same-viewport scan is allowed for missing range data;
            // never guess a swipe direction or scroll a broad container.
            if(attempt==0&&SystemClock.elapsedRealtime()<deadline)device.waitForIdle(500);
        }
        if(safeDiagnostic&&initial&&!initialProbe){initialProbe=true;safeDiagnostic=diagnostic(QaAxProbe.Phase.INITIAL);}
        // Exact two safe ORIGINAL failures only. Terminal observation cannot
        // change navigation, fallback, return a marker point, or avoid NODE_TIMEOUT.
        if(safeDiagnostic&&initial&&colorEligible&&!revealRequested&&terminalNoReveal)
            try{safeDiagnostic=QaDomFailureDiagnostic.observe(originalFixtureSha,QaDomFailureDiagnostic.Trigger.NO_REVEAL_TERMINAL,finalObservation);}
            catch(RuntimeException diagnosticUnavailable){safeDiagnostic=false;}
        if(safeDiagnostic&&reopen)diagnostic(QaAxProbe.Phase.REOPEN);
        QaTrace.require(false,NODE_TIMEOUT);return null;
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
