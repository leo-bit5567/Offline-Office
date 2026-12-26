package qa.officeshell.labqa;

import android.app.UiAutomation;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.*;
import org.junit.*;
import org.junit.runner.RunWith;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;
import static qa.officeshell.labqa.QaTrace.Stage.*;
import static qa.officeshell.labqa.QaTrace.Reason.*;

/** Standalone additive XLSX round trip; genuine UI, only exact synthetic source/output. */
@RunWith(AndroidJUnit4.class)
public final class XlsxUiTest {
    private static final String APP=ControlProvider.CANDIDATE, ORIGIN=XlsxQaProvider.ORIGINAL;
    private static final String READY="XLSX ready. Save a separate copy when finished.";
    private static final String SAVED="Saved copy verified byte-for-byte. The original source was not modified.";
    private static final String RECOVERY_READY="Private recovery ready",RECOVERY_PENDING="Private recovery pending",
            RECOVERY_WRITING="Saving private recovery…",RECOVERY_VERIFIED="Private recovery verified";
    private static final Set<String> RECOVERY_LABELS=Set.of(RECOVERY_READY,RECOVERY_PENDING,RECOVERY_WRITING,RECOVERY_VERIFIED,
            "Recovery failed; editing remains open. Save a copy or retry.","Private recovery retained","Recovered an earlier valid generation");
    private static final java.util.regex.Pattern RECOVERY_PATTERN=java.util.regex.Pattern.compile(
            RECOVERY_LABELS.stream().map(java.util.regex.Pattern::quote).sorted().collect(java.util.stream.Collectors.joining("|","(?:",")")));
    static boolean postEditRecoveryLabel(String label){return RECOVERY_PENDING.equals(label)||RECOVERY_WRITING.equals(label);}
    private static final String NAME_BOX="Name box: type a cell, a range or a name";
    private static final String WEB="android.webkit.WebView",EDIT="android.widget.EditText";
    private static final long WAIT=45000,COMMIT_PREFLIGHT_MS=8000;
    static boolean withinCommitWindow(long baseline,long now){return baseline>=0&&now>=baseline&&now-baseline<=COMMIT_PREFLIGHT_MS;}
    private final Set<String> PICKERS=Set.of("com.android.documentsui","com.google.android.documentsui");
    private DocxSmokeTest identity;private QaNativeLaunch launch;private Context app;private UiDevice device;private UiAutomation automation;private File evidence;
    @Rule public final QaTrace trace=new QaTrace(QaTrace.Group.XLSX);
    @Before public void setup()throws Exception{
        identity=new DocxSmokeTest();identity.setup(trace);identity.identity(trace);launch=new QaNativeLaunch(identity);
        app=identity.ctx;device=identity.device;automation=identity.instr.getUiAutomation();evidence=identity.evidence;
    }
    private Rect screen(){return new Rect(0,0,device.getDisplayWidth(),device.getDisplayHeight());}
    private static boolean inside(Rect b,Rect scope){return b!=null&&scope!=null&&!b.isEmpty()&&scope.contains(b);}
    private static Rect bounds(AccessibilityNodeInfo n){Rect b=new Rect();n.getBoundsInScreen(b);return b;}
    private static boolean eq(CharSequence s,String wanted){return s!=null&&s.length()<=256&&wanted.contentEquals(s);}
    // Pure exact identity predicate exercised by private host controls.
    // An editable value alone, a partial/aggregate label, or a text node
    // cannot identify an actual workbook input.
    static boolean inputIdentity(CharSequence clazz,boolean editable,CharSequence description,CharSequence hint,String name){
        return eq(clazz,EDIT)&&editable&&(eq(description,name)||eq(hint,name));
    }
    private static boolean pkg(AccessibilityNodeInfo n){return eq(n.getPackageName(),APP);}
    private static boolean action(AccessibilityNodeInfo n,int action){for(AccessibilityNodeInfo.AccessibilityAction a:n.getActionList())if(a.getId()==action)return true;return false;}
    private static final String TITLE_TAG="document_name",STATE_TAG="editor_save_state",MESSAGE_TAG="editor_message",SAVE_TAG="editor_save_copy";
    private static final class NativeView{
        final UiObject2 node;final Rect bounds,scope,companion;final String pkg,observedRecovery;
        NativeView(UiObject2 n,Rect b,Rect s,Rect c,String p){this(n,b,s,c,p,null);}
        NativeView(UiObject2 n,Rect b,Rect s,Rect c,String p,String recovery){node=n;bounds=new Rect(b);scope=new Rect(s);companion=c==null?null:new Rect(c);pkg=p;observedRecovery=recovery;}
        boolean same(NativeView v){return v!=null&&pkg.equals(v.pkg)&&bounds.equals(v.bounds)&&scope.equals(v.scope)&&Objects.equals(companion,v.companion)&&Objects.equals(observedRecovery,v.observedRecovery);}
    }
    private UiObject2 editor(){
        if(!APP.equals(device.getCurrentPackageName()))return null;
        List<UiObject2> found=device.findObjects(By.pkg(APP).res("office_editor"));
        return found.size()==1&&inside(found.get(0).getVisibleBounds(),screen())?found.get(0):null;
    }
    private UiObject2 tag(UiObject2 root,String tag,String label){
        if(root==null)return null;
        List<UiObject2> all=device.findObjects(By.pkg(APP).res(tag)),own=root.findObjects(By.pkg(APP).res(tag));
        if(all.size()!=1||own.size()!=1||!all.get(0).equals(own.get(0)))return null;
        UiObject2 n=own.get(0);Rect b=n.getVisibleBounds();
        if(!inside(b,root.getVisibleBounds())||!APP.equals(n.getApplicationPackage()))return null;
        if(label.equals(n.getText()))return n;
        List<UiObject2> children=n.findObjects(By.pkg(APP).text(label));
        return children.size()==1&&inside(children.get(0).getVisibleBounds(),b)?n:null;
    }
    private NativeView nativeState(String name,String state,String message,boolean recovery,boolean saveAction){
        return nativeRecoveryState(name,state,message,recovery?RECOVERY_VERIFIED:null,saveAction);
    }
    private NativeView nativeRecoveryState(String name,String state,String message,String recovery,boolean saveAction){
        UiObject2 root=editor();if(root==null||tag(root,TITLE_TAG,name)==null||!root.findObjects(By.pkg(APP).res("editor_progress")).isEmpty())return null;
        if(tag(root,STATE_TAG,state)==null)return null;
        UiObject2 msg=tag(root,MESSAGE_TAG,message);if(msg==null)return null;
        String observed=null;Rect recoveryBounds=null;
        if(recovery!=null){
            // MainActivity owns exactly one recovery status. Never equate
            // an old verified label with completion of a later edit.
            List<UiObject2> found=root.findObjects(By.pkg(APP).text(RECOVERY_PATTERN));
            if(found.size()!=1)return null;
            UiObject2 actual=found.get(0);observed=actual.getText();
            if(!inside(actual.getVisibleBounds(),root.getVisibleBounds())||observed==null)return null;
            if("NEW_TRANSITION".equals(recovery)?!postEditRecoveryLabel(observed):!recovery.equals(observed))return null;
            recoveryBounds=actual.getVisibleBounds();
        }
        UiObject2 chosen=saveAction?tag(root,SAVE_TAG,"Save copy"):msg;
        if(chosen==null||saveAction&&(!chosen.isEnabled()||!chosen.isClickable())||!APP.equals(device.getCurrentPackageName()))return null;
        return new NativeView(chosen,chosen.getVisibleBounds(),root.getVisibleBounds(),recoveryBounds,APP,observed);
    }
    private NativeView nativeAwait(Supplier<NativeView> lookup,QaTrace.Reason failure){
        long end=SystemClock.uptimeMillis()+WAIT;
        do{
            try{NativeView a=lookup.get(),b=lookup.get();if(a!=null&&a.same(b)&&b.pkg.equals(device.getCurrentPackageName())&&SystemClock.uptimeMillis()<end)return b;}
            catch(StaleObjectException stale){/* read-only; no attempted input here */}
            SystemClock.sleep(150);
        }while(SystemClock.uptimeMillis()<end);
        QaTrace.require(false,failure);return null;
    }
    // Terminal, diagnostic-only observation. The original strict nativeAwait
    // already refused; this bounded read can never promote or repeat a gate.
    enum ReadyBlocker { FOREGROUND, ROOT_ABSENT, ROOT_AMBIGUOUS, ROOT_GEOMETRY,
        TITLE_ABSENT,TITLE_AMBIGUOUS,TITLE_SCOPE,TITLE_GEOMETRY,TITLE_LABEL,
        PROGRESS, STATE_ABSENT,STATE_AMBIGUOUS,STATE_SCOPE,STATE_GEOMETRY,STATE_LABEL,
        MESSAGE_ABSENT,MESSAGE_AMBIGUOUS,MESSAGE_SCOPE,MESSAGE_GEOMETRY,MESSAGE_LABEL,
        GATE_NOW_MATCHES,STALE,UNAVAILABLE,LIMIT }
    enum ReadyMessage { READY,OPENING_LOCAL,MODULE_LOADING,DOCUMENT_OPENING,SURFACE_PREPARING,
        OPEN_FAILED,OPEN_EVAL,TIMEOUT,TIMEOUT_LOADING_MODULE,TIMEOUT_OPENING_DOCUMENT,TIMEOUT_WAITING_FOR_SURFACE,TIMEOUT_SURFACE_NO_REPLY,TIMEOUT_SURFACE_MISSING_PRIMARY,TIMEOUT_SURFACE_ZERO_WIDTH,TIMEOUT_SURFACE_ZERO_HEIGHT,TIMEOUT_SURFACE_ZERO_HEIGHT_NATIVE, TIMEOUT_SURFACE_ZERO_HEIGHT_VIEWPORT, TIMEOUT_SURFACE_ZERO_HEIGHT_SHORT, TIMEOUT_SURFACE_ZERO_HEIGHT_DOCUMENT, TIMEOUT_SURFACE_ZERO_HEIGHT_MOUNT, TIMEOUT_SURFACE_ZERO_HEIGHT_WRAPPER, TIMEOUT_SURFACE_ZERO_HEIGHT_AREA, TIMEOUT_SURFACE_ZERO_HEIGHT_COLUMN,TIMEOUT_SURFACE_ZERO_BOTH,TIMEOUT_SURFACE_INVALID_REPLY,MODULE_ERROR,RENDERER_GONE,STAGED_READ,ASSET_MISSING,
        LOCAL_LOAD,LOCAL_HTTP,STAGED_MISSING,WEBVIEW_SETUP,WEBVIEW_TOO_OLD,OTHER,AMBIGUOUS,UNAVAILABLE,
        HOME_OPEN_ERROR,HOME_RECOVERY_ERROR,HOME_TABS_ERROR,HOME_SOURCE_REFUSED,HOME_OTHER,HOME_AMBIGUOUS }
    enum ReadySaveState { ORIGINAL,WORKING,DIRTY,VERIFIED_COPY,OTHER,AMBIGUOUS,UNAVAILABLE }
    enum ReadyProgress { PRESENT,ABSENT,UNAVAILABLE }
    enum ReadyRecovery { READY,PENDING,WRITING,VERIFIED,FAILED,RETAINED,OLDER,ABSENT,AMBIGUOUS,OUTSIDE,UNAVAILABLE }
    enum ReadyProjection { PRESENT,ABSENT,AMBIGUOUS,OUTSIDE,DISABLED,NOT_CLICKABLE,NOT_SELECTED,UNAVAILABLE,LIMIT }
    static final class ReadyWitness {
        final ReadyBlocker blocker;final ReadyMessage message;final ReadySaveState state;final ReadyProgress progress;final ReadyRecovery recovery;
        final ReadyProjection web,anchor,data,save;
        ReadyWitness(ReadyBlocker b,ReadyMessage m,ReadySaveState st,ReadyProgress pr,ReadyRecovery r,ReadyProjection w,ReadyProjection a,ReadyProjection d,ReadyProjection s){
            blocker=b;message=m;state=st;progress=pr;recovery=r;web=w;anchor=a;data=d;save=s;
        }
        String encode(){return blocker.name()+":"+message.name()+":"+state.name()+":"+progress.name()+":"+recovery.name()+":"+web.name()+":"+anchor.name()+":"+data.name()+":"+save.name();}
        static ReadyWitness unavailable(ReadyBlocker b){return new ReadyWitness(b,ReadyMessage.UNAVAILABLE,ReadySaveState.UNAVAILABLE,ReadyProgress.UNAVAILABLE,ReadyRecovery.UNAVAILABLE,ReadyProjection.UNAVAILABLE,ReadyProjection.UNAVAILABLE,ReadyProjection.UNAVAILABLE,ReadyProjection.UNAVAILABLE);}
    }
    private enum TagBlock { MATCH,ABSENT,AMBIGUOUS,SCOPE,GEOMETRY,LABEL }
    private static final class ReadyTag {
        final TagBlock block;final UiObject2 node;
        ReadyTag(TagBlock b,UiObject2 n){block=b;node=n;}
    }
    // Diagnostic classification mirrors the exact existing tag predicate.
    // This result is never used by the acceptance/action code.
    private ReadyTag readyTag(UiObject2 root,String resource,String label){
        List<UiObject2> all=device.findObjects(By.pkg(APP).res(resource)),own=root.findObjects(By.pkg(APP).res(resource));
        if(all.size()>1||own.size()>1)return new ReadyTag(TagBlock.AMBIGUOUS,null);
        if(all.isEmpty()&&own.isEmpty())return new ReadyTag(TagBlock.ABSENT,null);
        if(all.size()!=1||own.size()!=1||!all.get(0).equals(own.get(0)))return new ReadyTag(TagBlock.SCOPE,null);
        UiObject2 n=own.get(0);Rect b=n.getVisibleBounds();
        if(!inside(b,root.getVisibleBounds())||!APP.equals(n.getApplicationPackage()))return new ReadyTag(TagBlock.GEOMETRY,null);
        if(label.equals(n.getText()))return new ReadyTag(TagBlock.MATCH,n);
        List<UiObject2> children=n.findObjects(By.pkg(APP).text(label));
        if(children.size()>1)return new ReadyTag(TagBlock.AMBIGUOUS,n);
        if(children.size()==1&&!inside(children.get(0).getVisibleBounds(),b))return new ReadyTag(TagBlock.GEOMETRY,n);
        return new ReadyTag(children.size()==1?TagBlock.MATCH:TagBlock.LABEL,n);
    }
    private static final Map<String,ReadyMessage> READY_MESSAGES=Map.ofEntries(
        Map.entry(READY,ReadyMessage.READY),Map.entry("Opening local Office editor.",ReadyMessage.OPENING_LOCAL),
        Map.entry("Loading the local XLSX editor…",ReadyMessage.MODULE_LOADING),Map.entry("Opening the XLSX document…",ReadyMessage.DOCUMENT_OPENING),
        Map.entry("Preparing the document view…",ReadyMessage.SURFACE_PREPARING),
        Map.entry("This XLSX could not be opened safely. Try another local file or retry.",ReadyMessage.OPEN_FAILED),
        Map.entry("Could not start the local document reader. Retry opening the file.",ReadyMessage.OPEN_EVAL),
        Map.entry("The XLSX editor did not finish loading. Retry or open another file.",ReadyMessage.TIMEOUT),
        Map.entry("The XLSX editor did not finish starting. Retry or open another file. Your original is unchanged.",ReadyMessage.TIMEOUT_LOADING_MODULE),
        Map.entry("The XLSX workbook did not finish opening. Retry or open another file. Your original is unchanged.",ReadyMessage.TIMEOUT_OPENING_DOCUMENT),
        Map.entry("The XLSX grid did not become ready in time. Retry or open another file. Your original is unchanged.",ReadyMessage.TIMEOUT_WAITING_FOR_SURFACE),
        Map.entry("The XLSX editor did not return a display check in time. Retry or open another file. Your original is unchanged.",ReadyMessage.TIMEOUT_SURFACE_NO_REPLY),
        Map.entry("The XLSX grid was not found during the last display check. Retry or open another file. Your original is unchanged.",ReadyMessage.TIMEOUT_SURFACE_MISSING_PRIMARY),
        Map.entry("The XLSX grid had no width during the last display check. Retry or open another file. Your original is unchanged.",ReadyMessage.TIMEOUT_SURFACE_ZERO_WIDTH),
        Map.entry("The XLSX grid had no height during the last display check. Retry or open another file. Your original is unchanged.",ReadyMessage.TIMEOUT_SURFACE_ZERO_HEIGHT),
        Map.entry("The XLSX Android editor reported a zero height during the last display check. Retry or open another file. Your original is unchanged.",ReadyMessage.TIMEOUT_SURFACE_ZERO_HEIGHT_NATIVE),
        Map.entry("The XLSX editor viewport had no height during the last display check. Retry or open another file. Your original is unchanged.",ReadyMessage.TIMEOUT_SURFACE_ZERO_HEIGHT_VIEWPORT),
        Map.entry("The XLSX editor had a very short display and no grid height during the last display check. Retry or open another file. Your original is unchanged.",ReadyMessage.TIMEOUT_SURFACE_ZERO_HEIGHT_SHORT),
        Map.entry("The XLSX document display had no height during the last display check. Retry or open another file. Your original is unchanged.",ReadyMessage.TIMEOUT_SURFACE_ZERO_HEIGHT_DOCUMENT),
        Map.entry("The XLSX editor workspace had no height during the last display check. Retry or open another file. Your original is unchanged.",ReadyMessage.TIMEOUT_SURFACE_ZERO_HEIGHT_MOUNT),
        Map.entry("The XLSX spreadsheet container had no height during the last display check. Retry or open another file. Your original is unchanged.",ReadyMessage.TIMEOUT_SURFACE_ZERO_HEIGHT_WRAPPER),
        Map.entry("The XLSX grid area had no height during the last display check. Retry or open another file. Your original is unchanged.",ReadyMessage.TIMEOUT_SURFACE_ZERO_HEIGHT_AREA),
        Map.entry("The XLSX spreadsheet column area had no height during the last display check. Retry or open another file. Your original is unchanged.",ReadyMessage.TIMEOUT_SURFACE_ZERO_HEIGHT_COLUMN),
        Map.entry("The XLSX grid had no display size during the last display check. Retry or open another file. Your original is unchanged.",ReadyMessage.TIMEOUT_SURFACE_ZERO_BOTH),
        Map.entry("The XLSX editor returned an unrecognized display check. Retry or open another file. Your original is unchanged.",ReadyMessage.TIMEOUT_SURFACE_INVALID_REPLY),
        Map.entry("Could not initialize the XLSX editor. Retry or open another file.",ReadyMessage.MODULE_ERROR),
        Map.entry("The editor stopped unexpectedly. Retry to reopen your unchanged original.",ReadyMessage.RENDERER_GONE),
        Map.entry("The local file could not be read. Retry opening it.",ReadyMessage.STAGED_READ),
        Map.entry("An editor resource is missing. Retry; if it persists, update the app.",ReadyMessage.ASSET_MISSING),
        Map.entry("Could not load the local editor or document. Retry opening it.",ReadyMessage.LOCAL_LOAD),
        Map.entry("Could not load a local editor resource. Retry opening it.",ReadyMessage.LOCAL_HTTP),
        Map.entry("The local document is missing. Reopen it from your files.",ReadyMessage.STAGED_MISSING),
        Map.entry("The local editor could not start. Retry or update Android System WebView.",ReadyMessage.WEBVIEW_SETUP),
        Map.entry("Android System WebView is too old for safe local editing.",ReadyMessage.WEBVIEW_TOO_OLD));
    private static final java.util.regex.Pattern READY_MESSAGE_PATTERN=java.util.regex.Pattern.compile(
        READY_MESSAGES.keySet().stream().map(java.util.regex.Pattern::quote).sorted().collect(java.util.stream.Collectors.joining("|","(?:",")")));
    static ReadyMessage exactReadyMessage(String text){return text==null?ReadyMessage.OTHER:READY_MESSAGES.getOrDefault(text,ReadyMessage.OTHER);}
    private ReadyMessage observedReadyMessage(ReadyTag tag){
        UiObject2 n=tag.node;if(n==null)return tag.block==TagBlock.AMBIGUOUS?ReadyMessage.AMBIGUOUS:ReadyMessage.UNAVAILABLE;
        ReadyMessage own=exactReadyMessage(n.getText());if(own!=ReadyMessage.OTHER)return own;
        List<UiObject2> children=n.findObjects(By.pkg(APP).text(READY_MESSAGE_PATTERN));
        if(children.size()>1)return ReadyMessage.AMBIGUOUS;
        if(children.size()==1&&inside(children.get(0).getVisibleBounds(),n.getVisibleBounds()))return exactReadyMessage(children.get(0).getText());
        return ReadyMessage.OTHER;
    }
    private static final Map<String,ReadySaveState> READY_STATES=Map.of("Original unchanged",ReadySaveState.ORIGINAL,"Working…",ReadySaveState.WORKING,"Unsaved changes",ReadySaveState.DIRTY,"Verified copy saved",ReadySaveState.VERIFIED_COPY);
    private static final java.util.regex.Pattern READY_STATE_PATTERN=java.util.regex.Pattern.compile(
        READY_STATES.keySet().stream().map(java.util.regex.Pattern::quote).sorted().collect(java.util.stream.Collectors.joining("|","(?:",")")));
    private ReadySaveState observedReadySaveState(ReadyTag tag){
        UiObject2 n=tag.node;if(n==null)return tag.block==TagBlock.AMBIGUOUS?ReadySaveState.AMBIGUOUS:ReadySaveState.UNAVAILABLE;
        String value=n.getText();ReadySaveState own=value==null?null:READY_STATES.get(value);if(own!=null)return own;
        List<UiObject2> children=n.findObjects(By.pkg(APP).text(READY_STATE_PATTERN));
        if(children.size()>1)return ReadySaveState.AMBIGUOUS;
        if(children.size()==1&&inside(children.get(0).getVisibleBounds(),n.getVisibleBounds())){String t=children.get(0).getText();return t==null?ReadySaveState.OTHER:READY_STATES.getOrDefault(t,ReadySaveState.OTHER);}
        return ReadySaveState.OTHER;
    }
    private static final java.util.regex.Pattern HOME_READY_ERROR=java.util.regex.Pattern.compile("(?:Could not open file: [\\s\\S]{0,220}|Recovery could not be opened: [\\s\\S]{0,140}|Private tabs unavailable: [\\s\\S]{0,120}|Only granted content documents are supported\\.)");
    static ReadyMessage exactHomeMessage(String s){
        if(s==null||!HOME_READY_ERROR.matcher(s).matches())return ReadyMessage.HOME_OTHER;
        if(s.startsWith("Could not open file: "))return ReadyMessage.HOME_OPEN_ERROR;
        if(s.startsWith("Recovery could not be opened: "))return ReadyMessage.HOME_RECOVERY_ERROR;
        if(s.startsWith("Private tabs unavailable: "))return ReadyMessage.HOME_TABS_ERROR;
        return ReadyMessage.HOME_SOURCE_REFUSED;
    }
    private ReadyWitness noEditorDiagnostic(){
        List<UiObject2> homes=device.findObjects(By.pkg(APP).res("office_home"));ReadyMessage msg=ReadyMessage.UNAVAILABLE;
        if(homes.size()>1)msg=ReadyMessage.HOME_AMBIGUOUS;
        else if(homes.size()==1&&inside(homes.get(0).getVisibleBounds(),screen())){
            UiObject2 home=homes.get(0);List<UiObject2> errors=home.findObjects(By.pkg(APP).text(HOME_READY_ERROR));
            msg=errors.size()>1?ReadyMessage.HOME_AMBIGUOUS:errors.size()==1&&inside(errors.get(0).getVisibleBounds(),home.getVisibleBounds())?exactHomeMessage(errors.get(0).getText()):ReadyMessage.HOME_OTHER;
        }
        if(!APP.equals(device.getCurrentPackageName()))return ReadyWitness.unavailable(ReadyBlocker.STALE);
        return new ReadyWitness(ReadyBlocker.ROOT_ABSENT,msg,ReadySaveState.UNAVAILABLE,ReadyProgress.UNAVAILABLE,ReadyRecovery.UNAVAILABLE,ReadyProjection.UNAVAILABLE,ReadyProjection.UNAVAILABLE,ReadyProjection.UNAVAILABLE,ReadyProjection.UNAVAILABLE);
    }
    private ReadyRecovery observedReadyRecovery(UiObject2 root){
        List<UiObject2> found=root.findObjects(By.pkg(APP).text(RECOVERY_PATTERN));
        if(found.size()!=1)return found.isEmpty()?ReadyRecovery.ABSENT:ReadyRecovery.AMBIGUOUS;
        UiObject2 n=found.get(0);if(!inside(n.getVisibleBounds(),root.getVisibleBounds()))return ReadyRecovery.OUTSIDE;
        String text=n.getText();if(RECOVERY_READY.equals(text))return ReadyRecovery.READY;if(RECOVERY_PENDING.equals(text))return ReadyRecovery.PENDING;
        if(RECOVERY_WRITING.equals(text))return ReadyRecovery.WRITING;if(RECOVERY_VERIFIED.equals(text))return ReadyRecovery.VERIFIED;
        if("Recovery failed; editing remains open. Save a copy or retry.".equals(text))return ReadyRecovery.FAILED;
        if("Private recovery retained".equals(text))return ReadyRecovery.RETAINED;
        if("Recovered an earlier valid generation".equals(text))return ReadyRecovery.OLDER;return ReadyRecovery.UNAVAILABLE;
    }
    private ReadyProjection readyControl(AxWalk w,AccessibilityNodeInfo web,Rect viewport,String name,AxKind kind){
        w.matches.clear();w.findControl(web,0,viewport,name,kind);
        if(w.limited)return ReadyProjection.LIMIT;
        if(w.matches.size()!=1)return w.matches.isEmpty()?ReadyProjection.ABSENT:ReadyProjection.AMBIGUOUS;
        AccessibilityNodeInfo n=w.matches.get(0);if(!n.isEnabled())return ReadyProjection.DISABLED;
        if(kind==AxKind.TAB_ACTIVE&&!n.isSelected())return ReadyProjection.NOT_SELECTED;return ReadyProjection.PRESENT;
    }
    private ReadyWitness terminalReadyProbe(){
        if(!APP.equals(device.getCurrentPackageName()))return ReadyWitness.unavailable(ReadyBlocker.FOREGROUND);
        List<UiObject2> roots=device.findObjects(By.pkg(APP).res("office_editor"));
        if(roots.isEmpty())return noEditorDiagnostic();if(roots.size()!=1)return ReadyWitness.unavailable(ReadyBlocker.ROOT_AMBIGUOUS);
        UiObject2 root=roots.get(0);Rect scope=root.getVisibleBounds();
        if(!inside(scope,screen()))return ReadyWitness.unavailable(ReadyBlocker.ROOT_GEOMETRY);
        ReadyTag title=readyTag(root,TITLE_TAG,ORIGIN);boolean progress=!root.findObjects(By.pkg(APP).res("editor_progress")).isEmpty();
        ReadyTag state=readyTag(root,STATE_TAG,"Original unchanged"),message=readyTag(root,MESSAGE_TAG,READY),save=readyTag(root,SAVE_TAG,"Save copy");
        ReadyBlocker blocker=title.block!=TagBlock.MATCH?ReadyBlocker.valueOf("TITLE_"+title.block.name()):progress?ReadyBlocker.PROGRESS:
                state.block!=TagBlock.MATCH?ReadyBlocker.valueOf("STATE_"+state.block.name()):message.block!=TagBlock.MATCH?ReadyBlocker.valueOf("MESSAGE_"+message.block.name()):ReadyBlocker.GATE_NOW_MATCHES;
        ReadyMessage msg=observedReadyMessage(message);ReadySaveState saveState=observedReadySaveState(state);ReadyRecovery recovery=observedReadyRecovery(root);
        ReadyProjection saveProjection=save.block!=TagBlock.MATCH?(save.block==TagBlock.AMBIGUOUS?ReadyProjection.AMBIGUOUS:save.block==TagBlock.ABSENT?ReadyProjection.ABSENT:ReadyProjection.OUTSIDE):
                !save.node.isEnabled()?ReadyProjection.DISABLED:!save.node.isClickable()?ReadyProjection.NOT_CLICKABLE:ReadyProjection.PRESENT;
        ReadyProjection wp=ReadyProjection.UNAVAILABLE,anchor=wp,data=wp;
        AccessibilityNodeInfo raw=automation.getRootInActiveWindow();
        if(raw!=null&&pkg(raw)){
            AxWalk w=new AxWalk();w.findWeb(raw,0);
            if(w.limited)wp=ReadyProjection.LIMIT;
            else if(w.webs.size()!=1)wp=w.webs.isEmpty()?ReadyProjection.ABSENT:ReadyProjection.AMBIGUOUS;
            else {AccessibilityNodeInfo web=w.webs.get(0);Rect viewport=bounds(web);
                if(!inside(viewport,scope))wp=ReadyProjection.OUTSIDE;
                else {wp=ReadyProjection.PRESENT;anchor=readyControl(w,web,viewport,NAME_BOX,AxKind.INPUT);data=readyControl(w,web,viewport,"Data",AxKind.TAB_ACTIVE);}
            }
        }
        if(!APP.equals(device.getCurrentPackageName()))return ReadyWitness.unavailable(ReadyBlocker.STALE);
        return new ReadyWitness(blocker,msg,saveState,progress?ReadyProgress.PRESENT:ReadyProgress.ABSENT,recovery,wp,anchor,data,saveProjection);
    }
    private ReadyWitness captureTerminalReadyFailure(){
        ExecutorService worker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"qa-xlsx-ready-diagnostic");t.setDaemon(true);return t;});
        Future<ReadyWitness> call=worker.submit(this::terminalReadyProbe);
        try{return call.get(5,TimeUnit.SECONDS);}
        catch(TimeoutException timeout){return ReadyWitness.unavailable(ReadyBlocker.LIMIT);}
        catch(InterruptedException interrupted){Thread.currentThread().interrupt();return ReadyWitness.unavailable(ReadyBlocker.UNAVAILABLE);}
        catch(ExecutionException invalid){return ReadyWitness.unavailable(invalid.getCause() instanceof StaleObjectException?ReadyBlocker.STALE:ReadyBlocker.UNAVAILABLE);}
        finally{call.cancel(true);worker.shutdownNow();}
    }
    private long recoveryBaseline(String editorState,String expected){
        nativeAwait(()->nativeRecoveryState(ORIGIN,editorState,READY,expected,true),XLSX_RECOVERY_BASELINE_UNAVAILABLE);
        return SystemClock.uptimeMillis();
    }
    private void recoveryAfterCommit(){
        // The earlier exact baseline was observed before the one Enter.
        // This stage starts immediately after Enter, before recalculation
        // navigation or further input. If the transient UI never exposes
        // a new pending/writing state, fail rather than certify stale VERIFIED.
        NativeView witness=nativeAwait(()->nativeRecoveryState(ORIGIN,"Unsaved changes",READY,"NEW_TRANSITION",true),
                XLSX_RECOVERY_TRANSITION_UNOBSERVED);
        QaTrace.require(postEditRecoveryLabel(witness.observedRecovery),XLSX_RECOVERY_TRANSITION_UNOBSERVED);
    }
    private void nativeAction(Supplier<NativeView> lookup,String text,QaTrace.Reason unavailable){
        long end=SystemClock.uptimeMillis()+WAIT;
        while(SystemClock.uptimeMillis()<end){
            NativeView fresh=null;
            try{
                NativeView a=lookup.get(),b=lookup.get();
                if(a!=null&&a.same(b)&&b.pkg.equals(device.getCurrentPackageName())&&b.pkg.equals(b.node.getApplicationPackage())&&
                        b.node.isEnabled()&&b.bounds.equals(b.node.getVisibleBounds())&&(text==null?b.node.isClickable():EDIT.equals(b.node.getClassName())))fresh=b;
            }catch(StaleObjectException stale){/* only pre-action observation */}
            if(fresh!=null&&SystemClock.uptimeMillis()<end){
                try{if(text==null)fresh.node.click();else fresh.node.setText(text);}
                catch(StaleObjectException stale){QaTrace.require(false,XLSX_ACTION_STALE);}
                return;
            }
            SystemClock.sleep(150);
        }
        QaTrace.require(false,unavailable);
    }

    // Raw accessibility snapshots are bounded, source-scoped and never
    // logged. A real named WebView input is required; no DOM evaluator,
    // coordinate guess, cell index, clipboard injection, or text aggregate.
    private enum AxKind{INPUT,TAB_ACTIVE,TAB_SWITCH}
    private static final class AxView{
        final AccessibilityNodeInfo node;final Rect bounds,web,companion;final String name,value;final boolean focus,selected;
        final QaTrace.Reason reason;
        AxView(AccessibilityNodeInfo n,Rect b,Rect w,Rect c,String nm,String v,boolean f,boolean sel,QaTrace.Reason r){
            node=n;bounds=b;web=w;companion=c;name=nm;value=v;focus=f;selected=sel;reason=r;
        }
        static AxView fail(QaTrace.Reason r){return new AxView(null,null,null,null,null,null,false,false,r);}
        boolean same(AxView v){return node!=null&&v.node!=null&&bounds.equals(v.bounds)&&web.equals(v.web)&&Objects.equals(companion,v.companion)&&
                name.equals(v.name)&&Objects.equals(value,v.value)&&focus==v.focus&&selected==v.selected;}
    }
    private final class AxWalk{
        final long end=SystemClock.elapsedRealtime()+3500;int nodes;
        boolean limited=false;
        final List<AccessibilityNodeInfo> webs=new ArrayList<>(),matches=new ArrayList<>(),data=new ArrayList<>();
        boolean tick(int depth){if(depth>32||++nodes>2500||SystemClock.elapsedRealtime()>=end||Thread.currentThread().isInterrupted()){limited=true;return false;}return true;}
        void findWeb(AccessibilityNodeInfo n,int depth){
            if(n==null||!tick(depth))return;
            if(pkg(n)&&eq(n.getClassName(),WEB)&&n.isVisibleToUser()&&inside(bounds(n),screen())){webs.add(n);return;}
            for(int i=0;i<n.getChildCount()&&!limited;i++)findWeb(n.getChild(i),depth+1);
        }
        boolean tabName(AccessibilityNodeInfo n,String name){return !n.isEditable()&&(eq(n.getText(),name)||eq(n.getContentDescription(),name));}
        boolean inputName(AccessibilityNodeInfo n,String name){
            return inputIdentity(n.getClassName(),n.isEditable(),n.getContentDescription(),n.getHintText(),name);
        }
        void findControl(AccessibilityNodeInfo n,int depth,Rect web,String name,AxKind kind){
            if(n==null||!tick(depth))return;
            boolean visible=pkg(n)&&n.isVisibleToUser()&&inside(bounds(n),web);
            if(visible){
                if(kind==AxKind.INPUT&&inputName(n,name))matches.add(n);
                if(kind!=AxKind.INPUT&&tabName(n,name)&&n.isClickable())matches.add(n);
                if(kind==AxKind.TAB_SWITCH&&tabName(n,"Data")&&n.isClickable())data.add(n);
            }
            for(int i=0;i<n.getChildCount()&&!limited;i++)findControl(n.getChild(i),depth+1,web,name,kind);
        }
    }
    private AxView axScan(String name,AxKind kind,String value,Boolean focused,Rect editorBounds){
        AccessibilityNodeInfo root=automation.getRootInActiveWindow();
        if(root==null||!pkg(root))return AxView.fail(XLSX_AX_FOREGROUND);
        AxWalk w=new AxWalk();w.findWeb(root,0);
        if(w.limited)return AxView.fail(XLSX_AX_LIMIT);
        if(w.webs.size()!=1)return AxView.fail(w.webs.isEmpty()?XLSX_AX_WEB_MISSING:XLSX_AX_WEB_AMBIGUOUS);
        AccessibilityNodeInfo web=w.webs.get(0);Rect viewport=bounds(web);if(!inside(viewport,editorBounds))return AxView.fail(XLSX_AX_EDITOR_IDENTITY);
        w.findControl(web,0,viewport,name,kind);
        if(w.limited)return AxView.fail(XLSX_AX_LIMIT);
        if(w.matches.size()!=1)return AxView.fail(w.matches.isEmpty()?XLSX_AX_CONTROL_MISSING:XLSX_AX_CONTROL_AMBIGUOUS);
        AccessibilityNodeInfo n=w.matches.get(0);Rect b=bounds(n);
        if(!n.isEnabled()||!inside(b,viewport))return AxView.fail(XLSX_AX_CONTROL_DISABLED);
        Rect other=null;CharSequence raw=n.getText();
        if(raw!=null&&raw.length()>256)return AxView.fail(XLSX_AX_LIMIT);String actual=raw==null?null:raw.toString();
        if(kind==AxKind.INPUT){
            if(value!=null&&!value.equals(actual))return AxView.fail(XLSX_AX_VALUE);
            if(focused!=null&&focused!=n.isFocused())return AxView.fail(XLSX_AX_FOCUS);
        }else if(kind==AxKind.TAB_ACTIVE){
            if(!n.isSelected())return AxView.fail(XLSX_AX_TAB_STATE);
        }else{
            // Source creates Data and Second as sibling role=tab buttons.
            // Require positive Data selection and distinct actual sibling
            // controls before switching; unknown role projection fails.
            if(w.data.size()!=1)return AxView.fail(XLSX_AX_TAB_STATE);
            AccessibilityNodeInfo d=w.data.get(0),a=n.getParent(),p=d.getParent();
            other=bounds(d);
            if(!d.isSelected()||n.isSelected()||!d.isEnabled()||a==null||p==null||!a.equals(p)||Rect.intersects(b,other))
                return AxView.fail(XLSX_AX_TAB_STATE);
        }
        return new AxView(n,b,viewport,other,name,actual,n.isFocused(),n.isSelected(),NONE);
    }
    private AxView axRead(String doc,String name,AxKind kind,String value,Boolean focus){
        if(!APP.equals(device.getCurrentPackageName()))return AxView.fail(XLSX_AX_FOREGROUND);
        final Rect editorBounds;
        try{UiObject2 ed=editor();if(ed==null||tag(ed,TITLE_TAG,doc)==null)return AxView.fail(XLSX_AX_EDITOR_IDENTITY);editorBounds=new Rect(ed.getVisibleBounds());}
        catch(StaleObjectException stale){return AxView.fail(XLSX_AX_STALE);}
        ExecutorService worker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"qa-xlsx-ax");t.setDaemon(true);return t;});
        Future<AxView> f=worker.submit(()->axScan(name,kind,value,focus,editorBounds));
        try{
            AxView v=f.get(5,TimeUnit.SECONDS);
            return APP.equals(device.getCurrentPackageName())?v:AxView.fail(XLSX_AX_FOREGROUND);
        }catch(TimeoutException timeout){return AxView.fail(XLSX_AX_LIMIT);}
        catch(InterruptedException interrupted){Thread.currentThread().interrupt();return AxView.fail(XLSX_AX_STALE);}
        catch(ExecutionException failure){return AxView.fail(XLSX_AX_STALE);}
        finally{f.cancel(true);worker.shutdownNow();}
    }
    private AxView axAcquire(String doc,String name,AxKind kind,String value,Boolean focus){
        long end=SystemClock.uptimeMillis()+WAIT;QaTrace.Reason last=XLSX_AX_CONTROL_MISSING;
        do{
            AxView a=axRead(doc,name,kind,value,focus);last=a.reason;
            QaTrace.require(last!=XLSX_AX_LIMIT,XLSX_AX_LIMIT);
            if(a.node!=null){
                SystemClock.sleep(150);AxView b=axRead(doc,name,kind,value,focus);
                QaTrace.require(b.reason!=XLSX_AX_LIMIT,XLSX_AX_LIMIT);
                if(a.same(b)&&APP.equals(device.getCurrentPackageName())&&SystemClock.uptimeMillis()<end)return b;
                last=b.reason==NONE?XLSX_AX_CHANGED:b.reason;
            }
            SystemClock.sleep(150);
        }while(SystemClock.uptimeMillis()<end);
        QaTrace.require(false,last);return null;
    }
    private void axClick(String doc,String name,AxKind kind,String value,Boolean focus){
        AxView v=axAcquire(doc,name,kind,value,focus);QaTrace.require(action(v.node,AccessibilityNodeInfo.ACTION_CLICK),XLSX_AX_ACTION_UNAVAILABLE);
        QaTrace.require(APP.equals(device.getCurrentPackageName()),XLSX_AX_FOREGROUND);
        try{QaTrace.require(v.node.performAction(AccessibilityNodeInfo.ACTION_CLICK),XLSX_ACTION_FAILED);}
        catch(RuntimeException failed){QaTrace.require(false,XLSX_ACTION_STALE);}
    }
    private void axText(String doc,String name,String old,String value){
        AxView v=axAcquire(doc,name,AxKind.INPUT,old,true);
        QaTrace.require(action(v.node,AccessibilityNodeInfo.ACTION_SET_TEXT),XLSX_AX_ACTION_UNAVAILABLE);
        Bundle arg=new Bundle();arg.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value);
        QaTrace.require(APP.equals(device.getCurrentPackageName()),XLSX_AX_FOREGROUND);
        try{QaTrace.require(v.node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,arg),XLSX_ACTION_FAILED);}
        catch(RuntimeException failed){QaTrace.require(false,XLSX_ACTION_STALE);}
        axAcquire(doc,name,AxKind.INPUT,value,true);
    }
    private void enter(String doc,String name,String value){
        axAcquire(doc,name,AxKind.INPUT,value,true);
        QaTrace.require(APP.equals(device.getCurrentPackageName()),XLSX_AX_FOREGROUND);
        try{QaTrace.require(device.pressKeyCode(KeyEvent.KEYCODE_ENTER),XLSX_ACTION_FAILED);}
        catch(StaleObjectException stale){QaTrace.require(false,XLSX_ACTION_STALE);}
    }
    private void enterAfterRecoveryBaseline(String doc,String name,String value,AxView before,long baseline){
        // The exact focused cell was acquired BEFORE the native baseline.
        // Only one fresh read is permitted afterward; do not use the normal
        // 45s axAcquire loop and never replay an uncertain Enter.
        QaTrace.require(withinCommitWindow(baseline,SystemClock.uptimeMillis()),XLSX_COMMIT_PREFLIGHT_EXPIRED);
        AxView fresh=axRead(doc,name,AxKind.INPUT,value,true);
        QaTrace.require(fresh.node!=null,fresh.reason);
        QaTrace.require(before.same(fresh),XLSX_AX_CHANGED);
        QaTrace.require(APP.equals(device.getCurrentPackageName()),XLSX_AX_FOREGROUND);
        QaTrace.require(withinCommitWindow(baseline,SystemClock.uptimeMillis()),XLSX_COMMIT_PREFLIGHT_EXPIRED);
        try{QaTrace.require(device.pressKeyCode(KeyEvent.KEYCODE_ENTER),XLSX_ACTION_FAILED);}
        catch(StaleObjectException stale){QaTrace.require(false,XLSX_ACTION_STALE);}
    }
    private void go(String doc,String ref,String raw){
        // Source Name Box accepts exact valid A1 reference on Enter and
        // navigates without workbook mutation. No new defined-name input.
        QaTrace.require(Set.of("B2","D2","G1","F1").contains(ref),XLSX_AX_VALUE);
        axClick(doc,NAME_BOX,AxKind.INPUT,null,null);
        axAcquire(doc,NAME_BOX,AxKind.INPUT,null,true);
        axText(doc,NAME_BOX,null,ref);enter(doc,NAME_BOX,ref);
        axAcquire(doc,ref,AxKind.INPUT,raw,true);
    }
    private void formula(String doc,String ref,String expression,String display){
        go(doc,ref,expression);enter(doc,ref,expression);
        axAcquire(doc,ref,AxKind.INPUT,display,false);
    }
    private void switchedSecond(String doc){
        axClick(doc,"Second",AxKind.TAB_SWITCH,null,null);
        axAcquire(doc,"Second",AxKind.TAB_ACTIVE,null,null);
        axAcquire(doc,"A1",AxKind.INPUT,"Keep this worksheet",null);
    }

    private String pickerForeground(){
        long end=SystemClock.uptimeMillis()+WAIT;
        do{String pkg=device.getCurrentPackageName();if(pkg!=null&&PICKERS.contains(pkg)&&SystemClock.uptimeMillis()<end)return pkg;SystemClock.sleep(150);}while(SystemClock.uptimeMillis()<end);
        QaTrace.require(false,XLSX_PICKER_FOREGROUND_UNAVAILABLE);return null;
    }
    private enum Pick{ROOT,DRAWER,FILENAME,CONFIRM}
    private static final java.util.regex.Pattern ROOT_LIST=java.util.regex.Pattern.compile("(?:com\\.android\\.documentsui|com\\.google\\.android\\.documentsui):id/roots_list");
    private NativeView pickerLabelAction(String pkg,UiObject2 label,Rect scope,boolean root){
        Rect lb=label.getVisibleBounds();
        for(int depth=0;label!=null&&depth<=3;depth++,label=label.getParent()){
            Rect b=label.getVisibleBounds();
            if(!pkg.equals(label.getApplicationPackage())||!inside(b,scope)||!inside(lb,b)||b.equals(scope))return null;
            if(!label.isClickable())continue;
            if(!label.isEnabled())return null;
            if(depth>0){
                List<UiObject2> owned=new ArrayList<>();
                if(root)owned.addAll(label.findObjects(By.pkg(pkg).res("android:id/title")));
                else{owned.addAll(label.findObjects(By.pkg(pkg).desc("Open navigation drawer")));owned.addAll(label.findObjects(By.pkg(pkg).desc("Show roots")));}
                if(owned.size()!=1||!lb.equals(owned.get(0).getVisibleBounds())||root&&!XlsxQaProvider.TITLE.equals(owned.get(0).getText()))return null;
            }
            return new NativeView(label,b,scope,lb,pkg);
        }
        return null;
    }
    private NativeView pickerControl(String pkg,Pick kind){
        if(!pkg.equals(device.getCurrentPackageName()))return null;
        Rect scope=screen();List<UiObject2> lists=device.findObjects(By.pkg(pkg).res(ROOT_LIST));
        if(kind==Pick.ROOT){
            if(lists.size()!=1)return null;UiObject2 list=lists.get(0);
            if(!list.isEnabled()||!inside(list.getVisibleBounds(),scope))return null;
            List<UiObject2> roots=list.findObjects(By.pkg(pkg).res("android:id/title").text(XlsxQaProvider.TITLE));
            return roots.size()==1?pickerLabelAction(pkg,roots.get(0),list.getVisibleBounds(),true):null;
        }
        if(kind==Pick.DRAWER){
            if(!lists.isEmpty())return null;
            List<UiObject2> drawers=new ArrayList<>(device.findObjects(By.pkg(pkg).desc("Open navigation drawer")));
            drawers.addAll(device.findObjects(By.pkg(pkg).desc("Show roots")));
            return drawers.size()==1?pickerLabelAction(pkg,drawers.get(0),scope,false):null;
        }
        return null;
    }
    private void pickerRoot(String pkg){
        long end=SystemClock.uptimeMillis()+WAIT;boolean usedDrawer=false;
        do{
            NativeView r=null,d=null;
            try{r=pickerControl(pkg,Pick.ROOT);if(r==null&&!usedDrawer)d=pickerControl(pkg,Pick.DRAWER);}
            catch(StaleObjectException stale){/* read-only */}
            if(r!=null){nativeAction(()->pickerControl(pkg,Pick.ROOT),null,XLSX_PICKER_ROOT_UNAVAILABLE);return;}
            if(d!=null){
                nativeAction(()->pickerControl(pkg,Pick.DRAWER),null,XLSX_PICKER_ROOT_UNAVAILABLE);usedDrawer=true;
            }
            SystemClock.sleep(150);
        }while(SystemClock.uptimeMillis()<end);
        QaTrace.require(false,XLSX_PICKER_ROOT_UNAVAILABLE);
    }
    private NativeView filename(String pkg,String expected){
        if(!pkg.equals(device.getCurrentPackageName()))return null;
        List<UiObject2> fields=device.findObjects(By.pkg(pkg).clazz(EDIT));
        if(fields.size()!=1)return null;UiObject2 n=fields.get(0);
        if(!"android:id/title".equals(n.getResourceName())||!n.isEnabled()||!inside(n.getVisibleBounds(),screen())||
                expected!=null&&!expected.equals(n.getText()))return null;
        return new NativeView(n,n.getVisibleBounds(),screen(),null,pkg);
    }
    private NativeView confirm(String pkg,String expected){
        NativeView name=filename(pkg,expected);if(name==null)return null;
        List<UiObject2> buttons=device.findObjects(By.pkg(pkg).res("android:id/button1"));
        if(buttons.size()!=1)return null;UiObject2 n=buttons.get(0);Rect b=n.getVisibleBounds();
        if(!("Save".equals(n.getText())||"SAVE".equals(n.getText()))||!n.isEnabled()||!n.isClickable()||!inside(b,screen())||
                Rect.intersects(b,name.bounds)||!name.same(filename(pkg,expected)))return null;
        return new NativeView(n,b,screen(),name.bounds,pkg);
    }
    private Bundle control(String method,String arg){Bundle b=app.getContentResolver().call(ControlProvider.BASE,method,arg,null);QaTrace.require(b!=null,HELPER_RECEIPT_FAILED);return b;}
    private Set<String> outputs(){
        ArrayList<String> ids=control("list-xlsx-outputs",null).getStringArrayList("ids");
        QaTrace.require(ids!=null&&ids.size()<=16,OUTPUT_COUNT);Set<String> out=new HashSet<>(ids);
        QaTrace.require(out.size()==ids.size()&&out.stream().allMatch(XlsxQaProvider::output),OUTPUT_COUNT);return out;
    }
    private byte[] controlBytes(String kind,String id)throws Exception{return launch.xlsxRead(Uri.withAppendedPath(Uri.withAppendedPath(ControlProvider.BASE,kind),id));}
    private void originalUnchanged(byte[] original)throws Exception{
        QaTrace.require(Arrays.equals(original,controlBytes("xlsx-source",ORIGIN))&&XlsxIndependent.SOURCE_SHA.equals(XlsxIndependent.sha(original)),ORIGINAL_CHANGED);
    }
    @Test public void actualXlsxNumericArabicRecalculateSaveCopyReopen()throws Exception{
        PackageManager pm=app.getPackageManager();Uri source=XlsxQaProvider.uri(ORIGIN);
        trace.stage(XLSX_RESOLVE_EXACT);QaTrace.require(identity.resolves(pm,new Intent(Intent.ACTION_VIEW).setDataAndType(source,XlsxQaProvider.MIME)),RESOLVER_MISSING);
        trace.stage(XLSX_RESOLVE_GENERIC);QaTrace.require(identity.resolves(pm,new Intent(Intent.ACTION_VIEW).setDataAndType(source,"application/octet-stream")),RESOLVER_MISSING);
        trace.stage(XLSX_RESOLVE_UNRELATED);QaTrace.require(!identity.resolves(pm,new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://"+XlsxQaProvider.AUTH+"/document/unrelated.bin"),"application/octet-stream")),UNRELATED_RESOLVED);
        trace.stage(XLSX_RESOLVE_SEND);QaTrace.require(identity.resolves(pm,new Intent(Intent.ACTION_SEND).setType(XlsxQaProvider.MIME)),RESOLVER_MISSING);
        trace.stage(XLSX_LAUNCH);launch.xlsx(ORIGIN,null);byte[] original=controlBytes("xlsx-source",ORIGIN);originalUnchanged(original);
        trace.stage(XLSX_READY);
        try{nativeAwait(()->nativeState(ORIGIN,"Original unchanged",READY,false,false),XLSX_EDITOR_NOT_READY);}
        catch(AssertionError refusal){try{trace.xlsxReadyWitness(captureTerminalReadyFailure());}catch(RuntimeException diagnosticUnavailable){/* Original refusal remains authoritative. */}throw refusal;}
        trace.stage(XLSX_DATA_TAB);axAcquire(ORIGIN,"Data",AxKind.TAB_ACTIVE,null,null);
        trace.stage(XLSX_ORIGINAL_QUANTITY);go(ORIGIN,"B2","1");enter(ORIGIN,"B2","1");axAcquire(ORIGIN,"B2",AxKind.INPUT,"1",false);
        trace.stage(XLSX_ORIGINAL_AMOUNT);formula(ORIGIN,"D2","=B2*C2","3");
        trace.stage(XLSX_ORIGINAL_TOTAL);formula(ORIGIN,"G1","=SUM(D2:D21)","630");nativeAwait(()->nativeState(ORIGIN,"Original unchanged",READY,false,false),XLSX_EDITOR_NOT_READY);
        trace.stage(XLSX_EDIT_QUANTITY);go(ORIGIN,"B2","1");axText(ORIGIN,"B2","1","10");
        AxView numericBefore=axAcquire(ORIGIN,"B2",AxKind.INPUT,"10",true);
        trace.stage(XLSX_NUMERIC_RECOVERY_BASELINE);long numericBaseline=recoveryBaseline("Original unchanged",RECOVERY_READY);
        trace.stage(XLSX_COMMIT_QUANTITY);enterAfterRecoveryBaseline(ORIGIN,"B2","10",numericBefore,numericBaseline);
        trace.stage(XLSX_NUMERIC_RECOVERY_TRANSITION);recoveryAfterCommit();
        trace.stage(XLSX_COMMIT_QUANTITY_VALUE);axAcquire(ORIGIN,"B2",AxKind.INPUT,"10",false);
        trace.stage(XLSX_NUMERIC_RECOVERY);nativeAwait(()->nativeState(ORIGIN,"Unsaved changes",READY,true,true),XLSX_RECOVERY_NOT_VERIFIED);
        trace.stage(XLSX_RECALC_AMOUNT);formula(ORIGIN,"D2","=B2*C2","30");
        trace.stage(XLSX_RECALC_TOTAL);formula(ORIGIN,"G1","=SUM(D2:D21)","657");
        trace.stage(XLSX_EDIT_ARABIC);go(ORIGIN,"F1",XlsxIndependent.OLD_TEXT);axText(ORIGIN,"F1",XlsxIndependent.OLD_TEXT,XlsxIndependent.NEW_TEXT);
        AxView arabicBefore=axAcquire(ORIGIN,"F1",AxKind.INPUT,XlsxIndependent.NEW_TEXT,true);
        trace.stage(XLSX_ARABIC_RECOVERY_BASELINE);long arabicBaseline=recoveryBaseline("Unsaved changes",RECOVERY_VERIFIED);
        trace.stage(XLSX_COMMIT_ARABIC);enterAfterRecoveryBaseline(ORIGIN,"F1",XlsxIndependent.NEW_TEXT,arabicBefore,arabicBaseline);
        trace.stage(XLSX_ARABIC_RECOVERY_TRANSITION);recoveryAfterCommit();
        trace.stage(XLSX_COMMIT_ARABIC_VALUE);axAcquire(ORIGIN,"F1",AxKind.INPUT,XlsxIndependent.NEW_TEXT,false);
        trace.stage(XLSX_ARABIC_RECOVERY);nativeAwait(()->nativeState(ORIGIN,"Unsaved changes",READY,true,true),XLSX_RECOVERY_NOT_VERIFIED);
        Set<String> before=outputs();originalUnchanged(original);
        trace.stage(XLSX_SAVE_READY);nativeAction(()->nativeState(ORIGIN,"Unsaved changes",READY,true,true),null,XLSX_SAVE_NOT_READY);
        trace.stage(XLSX_PICKER_FOREGROUND);String pkg=pickerForeground();
        trace.stage(XLSX_PICKER_ROOT);pickerRoot(pkg);
        String requested="qa-xlsx-"+UUID.randomUUID().toString().substring(0,8)+".xlsx";
        trace.stage(XLSX_PICKER_FILENAME);nativeAction(()->filename(pkg,null),requested,XLSX_PICKER_FILENAME_UNAVAILABLE);
        trace.stage(XLSX_PICKER_FILENAME_VALUE);nativeAwait(()->filename(pkg,requested),XLSX_PICKER_FILENAME_UNAVAILABLE);
        trace.stage(XLSX_PICKER_CONFIRM);nativeAction(()->confirm(pkg,requested),null,XLSX_PICKER_CONFIRM_UNAVAILABLE);
        trace.stage(XLSX_SAVE_STATUS);nativeAwait(()->nativeState(ORIGIN,"Verified copy saved",SAVED,false,false),SAVE_STATUS_ABSENT);
        trace.stage(XLSX_OUTPUT_COUNT);Set<String> added=outputs();QaTrace.require(added.containsAll(before),OUTPUT_COUNT);added.removeAll(before);QaTrace.require(added.size()==1,OUTPUT_COUNT);
        String id=added.iterator().next(),outName=control("xlsx-output-name",id).getString("name");QaTrace.require(requested.equals(outName),OUTPUT_NAME_INVALID);
        Uri out=XlsxQaProvider.uri(id);QaTrace.require(XlsxQaProvider.MIME.equals(app.getContentResolver().getType(out)),OUTPUT_NAME_INVALID);
        trace.stage(XLSX_OUTPUT_GRANTS);QaTrace.require(launch.grant(out,Intent.FLAG_GRANT_READ_URI_PERMISSION)&&launch.grant(out,Intent.FLAG_GRANT_WRITE_URI_PERMISSION),DESTINATION_GRANT_MISMATCH);
        trace.stage(XLSX_OUTPUT_READ);byte[] exported=controlBytes("xlsx-output",id);QaTrace.require(Arrays.equals(exported,launch.xlsxRead(out)),CONTENT_REJECTED);
        trace.stage(XLSX_VERIFY);try{XlsxIndependent.verify(original,exported,app.getCacheDir());}catch(Exception rejected){QaTrace.require(false,CONTENT_REJECTED);}
        trace.stage(XLSX_SOURCE_UNCHANGED);originalUnchanged(original);
        trace.stage(XLSX_REOPEN);launch.xlsx(id,exported);
        trace.stage(XLSX_REOPEN_READY);nativeAwait(()->nativeState(outName,"Original unchanged",READY,false,false),XLSX_EDITOR_NOT_READY);axAcquire(outName,"Data",AxKind.TAB_ACTIVE,null,null);
        trace.stage(XLSX_REOPEN_QUANTITY);go(outName,"B2","10");enter(outName,"B2","10");axAcquire(outName,"B2",AxKind.INPUT,"10",false);
        trace.stage(XLSX_REOPEN_AMOUNT);formula(outName,"D2","=B2*C2","30");
        trace.stage(XLSX_REOPEN_TOTAL);formula(outName,"G1","=SUM(D2:D21)","657");
        trace.stage(XLSX_REOPEN_ARABIC);go(outName,"F1",XlsxIndependent.NEW_TEXT);enter(outName,"F1",XlsxIndependent.NEW_TEXT);axAcquire(outName,"F1",AxKind.INPUT,XlsxIndependent.NEW_TEXT,false);
        trace.stage(XLSX_REOPEN_SECOND);switchedSecond(outName);
        originalUnchanged(original);QaTrace.require(Arrays.equals(exported,controlBytes("xlsx-output",id)),CONTENT_REJECTED);
        trace.stage(XLSX_EVIDENCE);File dst=new File(evidence,"xlsx-output.xlsx");QaTrace.require(dst.createNewFile(),EVIDENCE_UNAVAILABLE);
        try(FileOutputStream f=new FileOutputStream(dst)){f.write(exported);f.getFD().sync();}
        trace.stage(COMPLETE);
    }
}
