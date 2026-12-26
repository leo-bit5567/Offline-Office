package qa.officeshell.labqa;
import android.os.Bundle;import androidx.test.platform.app.InstrumentationRegistry;import org.junit.rules.TestWatcher;import org.junit.runner.Description;
/** Separate positive synthetic control protocol, never a workbook PASS or an existing QA trace. */
final class XlsxHostControlTrace extends TestWatcher {
 enum Stage { BEGIN, TARGET_PROVIDER, CONTROL_LAUNCH, ZERO_SLOT, EXPAND, CONTROL_READY, VISIBLE_TEXT, INPUT_ACTION, INPUT_VERIFIED, COMPLETE }
 static final String CASE="actualSameProviderNativeZeroPositiveControl";
 private Stage stage=Stage.BEGIN;private boolean active;
 private void send(String event){Bundle b=new Bundle();b.putString("xlsx_host_protocol","XLSX_HOST_QA1");b.putString("xlsx_host_case",CASE);b.putString("xlsx_host_event",event);b.putString("xlsx_host_stage",stage.name());InstrumentationRegistry.getInstrumentation().sendStatus(2,b);}
 @Override protected void starting(Description d){if(!CASE.equals(d.getMethodName()))throw new AssertionError("CASE");active=true;send("BEGIN");}
 void stage(Stage next){if(!active||next.ordinal()!=stage.ordinal()+1)throw new AssertionError("STAGE_ORDER");stage=next;send("STAGE");}
 @Override protected void failed(Throwable t,Description d){if(active){send("FAIL");active=false;}}
 @Override protected void skipped(org.junit.AssumptionViolatedException t,Description d){if(active){send("FAIL");active=false;}}
 @Override protected void succeeded(Description d){if(stage!=Stage.COMPLETE){send("FAIL");active=false;throw new AssertionError("INCOMPLETE");}send("PASS");active=false;}
}
