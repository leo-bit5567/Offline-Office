package qa.officeshell.labqa;
import android.os.Bundle;import androidx.test.platform.app.InstrumentationRegistry;import org.junit.rules.TestWatcher;import org.junit.runner.Description;
/** This standalone proposal does not change existing OFFICE_QA1 trace or runner. */
final class EpubImageQaTrace extends TestWatcher {
 enum Stage { BEGIN, IDENTITY, LAUNCH_ORIGINAL, ORIGINAL_VISIBLE, ORIGINAL_PIXELS, PICKER_ACTION, PICKER_FOREGROUND, PICKER_ROOT, PICKER_INPUT, PICKER_READ_GRANT, APPLIED, REFUSED, EDITED_PIXELS, UNCHANGED_PIXELS, SAVE_ACTION, SAVE_PICKER, SAVE_FILENAME, SAVE_VERIFY, OUTPUT_VERIFY, REOPEN, REOPEN_PIXELS, SOURCE_UNCHANGED, EVIDENCE, COMPLETE }
 private Stage stage=Stage.BEGIN;private String name;private boolean active;
 private void send(String event){Bundle b=new Bundle();b.putString("epub_image_protocol","EPUB_IMAGE_QA1");b.putString("epub_image_case",name);b.putString("epub_image_event",event);b.putString("epub_image_stage",stage.name());InstrumentationRegistry.getInstrumentation().sendStatus(2,b);}
 protected void starting(Description d){name=d.getMethodName();if(!name.equals("actualPngReplaceSaveCopyReopen")&&!name.equals("actualWrongDimensionsRefused"))throw new AssertionError("CASE");active=true;send("BEGIN");}
 void stage(Stage next){if(!active||next.ordinal()<=stage.ordinal())throw new AssertionError("STAGE_ORDER");stage=next;send("STAGE");}
 protected void failed(Throwable t,Description d){if(active){send("FAIL");active=false;}}
 protected void skipped(org.junit.AssumptionViolatedException t,Description d){if(active){send("FAIL");active=false;}}
 protected void succeeded(Description d){if(stage!=Stage.COMPLETE){send("FAIL");active=false;throw new AssertionError("INCOMPLETE");}send("PASS");active=false;}
}
