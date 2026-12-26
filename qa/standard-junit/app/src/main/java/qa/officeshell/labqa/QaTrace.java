package qa.officeshell.labqa;

import android.os.Bundle;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.AssumptionViolatedException;
import org.junit.rules.TestWatcher;
import org.junit.runner.Description;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.util.Set;

/** Fixed, small diagnostic vocabulary carried in standard instrumentation status bundles.
 * No exception messages, user data, file paths, URLs, hashes, screenshots or hierarchy text. */
final class QaTrace extends TestWatcher {
    enum Group { DOCX, SAF, DOCX_SEMANTIC }
    enum Stage {
        CASE_START, SETUP_CONTEXT, SETUP_EVIDENCE, IDENTITY_PACKAGE, IDENTITY_PERMISSIONS,
        IDENTITY_APK, IDENTITY_SIGNER, IDENTITY_WEBVIEW, RESOLVE_EXACT, RESOLVE_GENERIC,
        RESOLVE_UNRELATED, RESOLVE_SEND, LAUNCH_ORIGINAL, EDITOR_READY, DOCUMENT_VISIBLE,
        EDIT_INPUT, EDIT_VISIBLE, IME_CHECK, SOURCE_READ, CONTROL_PREPARE, SAVE_ENABLED,
        PICKER_ROOT, PICKER_SAVE, SAVE_VERIFIED, OUTPUT_DISCOVERY, OUTPUT_READ, OUTPUT_VERIFY,
        ORIGINAL_UNCHANGED, EVIDENCE_WRITE, REOPEN_LAUNCH, REOPEN_READY, REOPEN_VISIBLE,
        SAF_CONTEXT, SAF_CONTROL_INIT, SAF_PREPARE, SAF_GATE, SAF_SOURCE, SAF_MODE, SAF_GRANT_ABSENT, SAF_NEGATIVE_READ,
        SAF_GRANT_PRESENT, SAF_POSITIVE_READ, SAF_CREATE_OUTPUT, SAF_SET_FAULT, SAF_COPY,
        SAF_GRANT_STILL_PRESENT, SAF_OUTPUT_CHECK, SAF_REVOKE, SAF_RETRY_MODE, SAF_RETRY_CREATE,
        SAF_RETRY_COPY, SAF_RETRY_VERIFY, SAF_REFUSE_ORIGINAL, SAF_REFUSE_FILE, BODY_COMPLETE,
        SEMANTIC_CLEAN_SOURCE, SEMANTIC_PANEL_OPEN, SEMANTIC_ABSENT_TOKEN, SEMANTIC_MATCH, SEMANTIC_REPLACEMENT, SEMANTIC_REPLACE_ONCE,
        SEMANTIC_DIRTY, SEMANTIC_INSERTED_MATCH, SEMANTIC_PANEL_CLOSE, SEMANTIC_RECOVERY, SEMANTIC_PICKER_FOREGROUND,
        SEMANTIC_PICKER_FILENAME, SEMANTIC_PICKER_FILENAME_VALUE, SEMANTIC_OUTPUT_GRANTS, SEMANTIC_REVOKE_OUTPUT,
        SEMANTIC_REOPEN_READONLY, SEMANTIC_REOPEN_PANEL, SEMANTIC_REOPEN_MATCH, SEMANTIC_REOPEN_VISIBLE,
        CLEANUP, COMPLETE
    }
    enum Reason {
        NONE, ASSERTION_REJECTED, SECURITY_DENIED, IO_FAILURE, REFLECTION_FAILURE,
        INTERRUPTED, UNEXPECTED_FAILURE, ASSUMPTION_SKIPPED, CONTEXT_MISSING, EVIDENCE_UNAVAILABLE,
        PACKAGE_MISMATCH, NETWORK_PERMISSION_PRESENT, APK_HASH_MISMATCH, SIGNER_MISMATCH,
        WEBVIEW_UNAVAILABLE, RESOLVER_MISSING, UNRELATED_RESOLVED, LAUNCH_FAILED, LAUNCH_SHELL_API_UNSUPPORTED, LAUNCH_SHELL_IO, LAUNCH_SHELL_PERMISSION,
        LAUNCH_SHELL_COMPONENT, LAUNCH_SHELL_REJECTED, LAUNCH_SHELL_RESULT, LAUNCH_SHELL_TIMEOUT,
        LAUNCH_SHELL_OUTPUT_LIMIT, HELPER_RECEIPT_DENIED, HELPER_RECEIPT_UNAVAILABLE, HELPER_RECEIPT_FAILED, HELPER_ACK_TIMEOUT,
        HELPER_INVALID_REQUEST, HELPER_SOURCE_PREPARE_FAILED, HELPER_CONTROL_GRANT_DENIED, HELPER_CONTROL_GRANT_FAILED,
        HELPER_TARGET_START_DENIED, HELPER_TARGET_START_FAILED, LAUNCH_SOURCE_GRANT_MISSING, LAUNCH_SOURCE_READ_FAILED, LAUNCH_SOURCE_READ_TIMEOUT, LAUNCH_SOURCE_BYTES_MISMATCH,
        EDITOR_FAILED, EDITOR_READY_TIMEOUT, DOCUMENT_NAME_MISSING, NODE_TIMEOUT, NODE_GEOMETRY, CONTROL_MISSING, CONTROL_DISABLED, CONTROL_LABEL,
        WEB_SURFACE_MISSING, INPUT_FAILED, PICKER_ROOT_MISSING, SAVE_STATUS_ABSENT,
        OUTPUT_COUNT, OUTPUT_NAME_INVALID, CONTENT_REJECTED, ORIGINAL_CHANGED, SOURCE_GRANT_MISMATCH,
        DESTINATION_GRANT_MISMATCH, GATE_RESULT_MISMATCH, SAF_CONTROL_RECEIPT_FAILED, SAF_CONTROL_ACK_TIMEOUT,
        SAF_CONTROL_GRANT_MISSING, SAF_PREPARE_FAILED, SAF_SOURCE_MISMATCH, SAF_STALE_GRANT,
        SEMANTIC_AX_UNAVAILABLE, SEMANTIC_CONTROL_ABSENT, SEMANTIC_CONTROL_AMBIGUOUS, SEMANTIC_CONTROL_GEOMETRY,
        SEMANTIC_CONTROL_DISABLED, SEMANTIC_ACTION_UNAVAILABLE, SEMANTIC_VALUE_MISMATCH, SEMANTIC_ACTION_REJECTED, SEMANTIC_NATIVE_TARGET, SEMANTIC_IDENTITY_CHANGED,
        SEMANTIC_MODE_UNAVAILABLE, SEMANTIC_MODE_RESTORE
    }
    private static final Set<String> DOCX=Set.of("a_standardRunnerDiscoveryAndExactIdentity","b_exactGenericResolver","c_actualGrantedDocxVisibleEditSaveReopen");
    private static final Set<String> DOCX_SEMANTIC=Set.of("actualSingleFindReplaceSaveCopyReopen");
    private static final Set<String> SAF=Set.of("exactFixtureGrantNegativeThenPositive","grantedWriteRefusalDoesNotVerifyOrModifyOriginal","readbackMismatchAndNondeletableOutputNeverVerify","revokedDestinationRefusedBeforeWrite","sameStagedBytesRetryInNewGrantedOutput","originalAndFileUriRefusedBeforeAnyWrite");
    private final Group group;
    private String method;
    private Stage current=Stage.CASE_START;
    private boolean active;
    QaTrace(Group group){this.group=group;}
    boolean active(){return active;}
    boolean bodyComplete(){return current==Stage.BODY_COMPLETE;}
    private void send(String event,Reason reason){
        Bundle b=new Bundle();b.putString("office_protocol","OFFICE_QA1");b.putString("office_group",group.name());
        b.putString("office_case",method);b.putString("office_event",event);b.putString("office_stage",current.name());b.putString("office_reason",reason.name());
        InstrumentationRegistry.getInstrumentation().sendStatus(2,b);
    }
    @Override protected void starting(Description description){
        method=description.getMethodName();
        if(!(group==Group.DOCX?DOCX:group==Group.SAF?SAF:DOCX_SEMANTIC).contains(method))throw new AssertionError("Unexpected QA test method");
        active=true;current=Stage.CASE_START;send("BEGIN",Reason.NONE);
    }
    void stage(Stage stage){
        // Identity helper is also invoked directly by SAF; its outer active trace is passed explicitly.
        if(!active)return;
        if(stage==current||stage==Stage.CASE_START)throw new AssertionError("Repeated QA stage");
        current=stage;send("STAGE",Reason.NONE);
    }
    static void require(boolean condition,Reason reason){if(!condition)throw new FixedFailure(reason);}
    private static final class FixedFailure extends AssertionError {
        final Reason reason;FixedFailure(Reason reason){super(reason.name());this.reason=reason;}
    }
    private static Reason classify(Throwable failure){
        if(failure instanceof FixedFailure)return ((FixedFailure)failure).reason;
        if(failure instanceof SecurityException)return Reason.SECURITY_DENIED;
        if(failure instanceof IOException)return Reason.IO_FAILURE;
        if(failure instanceof InterruptedException)return Reason.INTERRUPTED;
        if(failure instanceof InvocationTargetException||failure instanceof ReflectiveOperationException)return Reason.REFLECTION_FAILURE;
        if(failure instanceof AssertionError)return Reason.ASSERTION_REJECTED;
        return Reason.UNEXPECTED_FAILURE;
    }
    @Override protected void failed(Throwable failure,Description description){if(active){send("FAIL",classify(failure));active=false;}}
    @Override protected void skipped(AssumptionViolatedException failure,Description description){if(active){send("FAIL",Reason.ASSUMPTION_SKIPPED);active=false;}}
    @Override protected void succeeded(Description description){
        if(current!=Stage.COMPLETE){send("FAIL",Reason.ASSERTION_REJECTED);active=false;throw new AssertionError("Incomplete QA stage sequence");}
        send("PASS",Reason.NONE);active=false;
    }
}
