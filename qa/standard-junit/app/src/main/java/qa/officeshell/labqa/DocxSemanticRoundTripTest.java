package qa.officeshell.labqa;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.uiautomator.*;
import java.io.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import static qa.officeshell.labqa.QaTrace.Stage.*;
import static qa.officeshell.labqa.QaTrace.Reason.*;

/** Opt-in isolated Android QA only. Not part of the mandatory DocxSmokeTest class
 * or its evidence file/summary. Run on a fresh synthetic installation. */
@RunWith(AndroidJUnit4.class)
public final class DocxSemanticRoundTripTest {
    private static final String APP=DocxSmokeTest.APP, TARGET="EDIT-ME-001: replace this sentence.", TOKEN=DocxSmokeTest.TOKEN;
    private static final String SOURCE="office-rich.docx", SHA=QaColorMarkerLocator.ORIGINAL_SHA256;
    private static final String READY="DOCX ready. Save a separate copy when finished.";
    private static final String SAVED="Saved copy verified byte-for-byte. The original source was not modified.";
    private final DocxSmokeTest h=new DocxSmokeTest();
    @Rule public final QaTrace trace=new QaTrace(QaTrace.Group.DOCX_SEMANTIC);
    private UiDevice device;
    private QaSemanticWeb web;
    private QaSemanticNative nativeUi;
    private File semanticEvidence;
    @Before public void setup()throws Exception{
        h.setup(trace);device=h.device;QaSemanticAx ax=new QaSemanticAx(h.instr.getUiAutomation(),device);
        web=new QaSemanticWeb(ax);nativeUi=new QaSemanticNative(ax,device);
        semanticEvidence=new File(h.evidence,"semantic-edited-output.docx");
        QaTrace.require(!semanticEvidence.exists(),EVIDENCE_UNAVAILABLE);
    }

    private boolean grant(Uri u,int flag){
        return h.ctx.checkUriPermission(u,android.os.Process.myPid(),android.os.Process.myUid(),flag)==PackageManager.PERMISSION_GRANTED;
    }
    private String name(Uri u){
        try(Cursor c=h.ctx.getContentResolver().query(u,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            QaTrace.require(c!=null&&c.moveToFirst(),OUTPUT_NAME_INVALID);return c.getString(0);
        }
    }
    private void original(byte[] exact)throws Exception{QaTrace.require(Arrays.equals(exact,h.original()),ORIGINAL_CHANGED);}
    private void directOriginal(byte[] exact)throws Exception{
        original(exact);
        QaTrace.require(grant(FixtureProvider.SOURCE,Intent.FLAG_GRANT_READ_URI_PERMISSION)&&!grant(FixtureProvider.SOURCE,Intent.FLAG_GRANT_WRITE_URI_PERMISSION),SOURCE_GRANT_MISMATCH);
        QaTrace.require(Arrays.equals(exact,h.bytes(FixtureProvider.SOURCE)),ORIGINAL_CHANGED);
    }
    @Test public void actualSingleFindReplaceSaveCopyReopen()throws Exception{
        h.identity(trace);
        try{
            trace.stage(LAUNCH_ORIGINAL);h.launcher("original",false,SHA);
            byte[] original=h.original();QaTrace.require(SHA.equals(DocxSmokeTest.sha(original)),CONTENT_REJECTED);
            trace.stage(EDITOR_READY);nativeUi.message(SOURCE,READY,EDITOR_READY_TIMEOUT);
            trace.stage(SEMANTIC_CLEAN_SOURCE);
            QaTrace.require(grant(FixtureProvider.SOURCE,Intent.FLAG_GRANT_READ_URI_PERMISSION)&&!grant(FixtureProvider.SOURCE,Intent.FLAG_GRANT_WRITE_URI_PERMISSION),SOURCE_GRANT_MISMATCH);
            nativeUi.state(SOURCE,"Original unchanged");
            nativeUi.recovery(SOURCE,"Private recovery ready");
            trace.stage(SEMANTIC_PANEL_OPEN);web.click("Find and replace");web.field("Find","");web.field("Replace with","");
            trace.stage(SEMANTIC_ABSENT_TOKEN);web.enter("Find","",TOKEN);web.visibleText("No results");
            trace.stage(SEMANTIC_MATCH);web.enter("Find",TOKEN,TARGET);web.visibleText("1 / 1");
            trace.stage(SEMANTIC_REPLACEMENT);web.enter("Replace with","",TARGET+TOKEN);
            trace.stage(SEMANTIC_REPLACE_ONCE);nativeUi.state(SOURCE,"Original unchanged");
            web.replaceOnce(TARGET,TARGET+TOKEN);
            trace.stage(SEMANTIC_DIRTY);nativeUi.state(SOURCE,"Unsaved changes");
            trace.stage(SEMANTIC_INSERTED_MATCH);
            // Force an observed no-match barrier before searching the inserted
            // token; never mistake a stale previous count for a new match.
            web.enter("Find",TARGET,"QANORESULT2026");web.visibleText("No results");
            web.enter("Find","QANORESULT2026",TOKEN);web.visibleText("1 / 1");
            trace.stage(SEMANTIC_PANEL_CLOSE);web.click("Close");
            trace.stage(SEMANTIC_RECOVERY);nativeUi.recovery(SOURCE,"Private recovery verified");
            trace.stage(SOURCE_READ);directOriginal(original);
            trace.stage(CONTROL_PREPARE);h.setMode("ok");Set<String> before=h.outputs();
            trace.stage(SAVE_ENABLED);nativeUi.save(SOURCE);
            trace.stage(SEMANTIC_PICKER_FOREGROUND);String pkg=nativeUi.pickerForeground();
            trace.stage(PICKER_ROOT);nativeUi.selectRoot(pkg);
            String requested="semantic-"+UUID.randomUUID().toString().substring(0,8)+".docx";
            trace.stage(SEMANTIC_PICKER_FILENAME);nativeUi.setFilename(pkg,requested);
            trace.stage(SEMANTIC_PICKER_FILENAME_VALUE);nativeUi.checkFilename(pkg,requested);
            trace.stage(PICKER_SAVE);nativeUi.confirm(pkg,requested);
            trace.stage(SAVE_VERIFIED);nativeUi.message(SOURCE,SAVED,SAVE_STATUS_ABSENT);
            nativeUi.state(SOURCE,"Verified copy saved");
            trace.stage(OUTPUT_DISCOVERY);Set<String> added=h.outputs();QaTrace.require(added.containsAll(before),OUTPUT_COUNT);added.removeAll(before);
            QaTrace.require(added.size()==1,OUTPUT_COUNT);String id=added.iterator().next();Uri out=OutputProvider.uri(id);
            QaTrace.require(requested.equals(name(out))&&FixtureProvider.MIME.equals(h.ctx.getContentResolver().getType(out)),OUTPUT_NAME_INVALID);
            trace.stage(SEMANTIC_OUTPUT_GRANTS);QaTrace.require(grant(out,Intent.FLAG_GRANT_READ_URI_PERMISSION)&&grant(out,Intent.FLAG_GRANT_WRITE_URI_PERMISSION),DESTINATION_GRANT_MISMATCH);
            trace.stage(OUTPUT_READ);byte[] exported=h.bytes(Uri.withAppendedPath(Uri.withAppendedPath(ControlProvider.BASE,"output"),id));
            QaTrace.require(Arrays.equals(exported,h.bytes(out)),CONTENT_REJECTED);
            trace.stage(OUTPUT_VERIFY);try{DocxIndependent.verify(original,exported,TOKEN);}catch(Exception|AssertionError rejected){QaTrace.require(false,CONTENT_REJECTED);}
            trace.stage(ORIGINAL_UNCHANGED);directOriginal(original);
            trace.stage(EVIDENCE_WRITE);QaTrace.require(semanticEvidence.createNewFile(),EVIDENCE_UNAVAILABLE);
            try(FileOutputStream s=new FileOutputStream(semanticEvidence)){s.write(exported);s.getFD().sync();}
            trace.stage(SEMANTIC_REVOKE_OUTPUT);
            Bundle revoke=h.ctx.getContentResolver().call(ControlProvider.BASE,"revoke-output",id,null);
            QaTrace.require(revoke!=null&&!grant(out,Intent.FLAG_GRANT_READ_URI_PERMISSION)&&!grant(out,Intent.FLAG_GRANT_WRITE_URI_PERMISSION),DESTINATION_GRANT_MISMATCH);
            trace.stage(REOPEN_LAUNCH);h.launcher(id,false,DocxSmokeTest.sha(exported));
            trace.stage(SEMANTIC_REOPEN_READONLY);QaTrace.require(grant(out,Intent.FLAG_GRANT_READ_URI_PERMISSION)&&!grant(out,Intent.FLAG_GRANT_WRITE_URI_PERMISSION),SOURCE_GRANT_MISMATCH);
            trace.stage(REOPEN_READY);nativeUi.message(requested,READY,EDITOR_READY_TIMEOUT);
            nativeUi.state(requested,"Original unchanged");
            trace.stage(SEMANTIC_REOPEN_PANEL);web.click("Find and replace");web.field("Find","");
            trace.stage(SEMANTIC_REOPEN_MATCH);web.enter("Find","",TOKEN);web.visibleText("1 / 1");web.click("Next match");web.click("Close");
            trace.stage(SEMANTIC_REOPEN_VISIBLE);web.visibleText(TARGET+TOKEN);original(original);
            nativeUi.state(requested,"Original unchanged");
            QaTrace.require(grant(out,Intent.FLAG_GRANT_READ_URI_PERMISSION)&&!grant(out,Intent.FLAG_GRANT_WRITE_URI_PERMISSION),SOURCE_GRANT_MISMATCH);
            QaTrace.require(Arrays.equals(exported,h.bytes(out)),CONTENT_REJECTED);
            trace.stage(CLEANUP);h.setMode("ok");trace.stage(COMPLETE);
        }finally{try{h.setMode("ok");}catch(Exception ignored){}}
    }
}
