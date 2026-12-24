package qa.officeshell.labqa;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Process;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.*;
import org.junit.runner.RunWith;
import java.io.*;
import java.lang.reflect.Method;
import java.util.Arrays;
import static org.junit.Assert.*;
import static qa.officeshell.labqa.QaTrace.Stage.*;
import static qa.officeshell.labqa.QaTrace.Reason.*;

/**
 * Standard AndroidJUnitRunner synthetic provider probes of the actual installed app gate.
 * No test-only production endpoint or duplicate Save Copy implementation. Candidate and
 * test must have reviewed exact identities and share disposable QA signer.
 */
@RunWith(AndroidJUnit4.class)
public final class SafFaultTest {
    private Context app;
    private Method write;
    private byte[] original;
    private final Uri source=FixtureProvider.SOURCE;
    @Rule public final QaTrace trace=new QaTrace(QaTrace.Group.SAF);

    @Before public void setup() throws Exception {
        DocxSmokeTest identity=new DocxSmokeTest();identity.setup(trace);identity.identity(trace);
        trace.stage(SAF_CONTEXT);app=InstrumentationRegistry.getInstrumentation().getTargetContext();
        assertEquals(ControlProvider.CANDIDATE,app.getPackageName());
        assertEquals(app.getPackageManager().getPackageUid(ControlProvider.CANDIDATE,0),Process.myUid());
        // The class is intentionally kept by audited R8 rules. No fallback to a test implementation.
        trace.stage(SAF_GATE);Class<?> gate=Class.forName("org.example.officeshell.SafDocumentCopy",true,app.getClassLoader());
        write=gate.getMethod("write",Context.class,Uri.class,Uri.class,byte[].class);
        trace.stage(SAF_SOURCE);original=originalBytes();
        trace.stage(SAF_MODE);call("set-mode","ok");
    }
    @After public void cleanup(){
        boolean complete=trace.bodyComplete();
        if(complete)trace.stage(CLEANUP);
        if(app!=null){call("set-mode","ok");call("revoke-fixture",null);}
        if(complete)trace.stage(COMPLETE);
    }
    private Bundle call(String method,String arg){
        Bundle b=app.getContentResolver().call(ControlProvider.BASE,method,arg,null);
        assertNotNull("Synthetic control "+method,b);return b;
    }
    private String destination(){
        String id=call("create-output",null).getString("id");
        assertNotNull(id);assertTrue(id.matches("out-[0-9a-f]{32}\\.docx"));return id;
    }
    private byte[] read(Uri uri)throws IOException{
        try(InputStream in=app.getContentResolver().openInputStream(uri)){
            assertNotNull(in);return DocxIndependent.read(in,4*1024*1024);
        }
    }
    private byte[] originalBytes()throws IOException{return read(Uri.withAppendedPath(ControlProvider.BASE,"original.docx"));}
    private byte[] outputBytes(String id)throws IOException{return read(Uri.withAppendedPath(Uri.withAppendedPath(ControlProvider.BASE,"output"),id));}
    private long size(String id){Bundle b=call("output-size",id);assertTrue(b.containsKey("bytes"));return b.getLong("bytes");}
    private boolean grant(Uri u,int flag){return app.checkUriPermission(u,Process.myPid(),Process.myUid(),flag)==PackageManager.PERMISSION_GRANTED;}
    private Object copy(Uri from,Uri to,byte[] staged)throws Exception{return write.invoke(null,app,from,to,staged);}
    private Object field(Object result,String field)throws Exception{return result.getClass().getField(field).get(result);}
    private void assertResult(Object result,String status,String phase,boolean mayBePartial)throws Exception{
        QaTrace.require(status.equals(((Enum<?>)field(result,"status")).name())&&phase.equals(((Enum<?>)field(result,"phase")).name())&&Boolean.valueOf(mayBePartial).equals(field(result,"destinationMayBePartial")),GATE_RESULT_MISMATCH);
    }
    private void unchanged()throws IOException{trace.stage(ORIGINAL_UNCHANGED);QaTrace.require(Arrays.equals(original,originalBytes()),ORIGINAL_CHANGED);trace.stage(BODY_COMPLETE);}

    @Test public void exactFixtureGrantNegativeThenPositive()throws Exception{
        trace.stage(SAF_GRANT_ABSENT);call("revoke-fixture",null);
        QaTrace.require(!grant(source,Intent.FLAG_GRANT_READ_URI_PERMISSION),SOURCE_GRANT_MISMATCH);
        trace.stage(SAF_NEGATIVE_READ);
        boolean denied=false;
        try(InputStream in=app.getContentResolver().openInputStream(source)){
            // Null without a definite permission-denied exception is not accepted.
            fail("Fixture was not refused by explicit permission error: "+(in!=null));
        }catch(SecurityException expected){denied=true;}
        catch(FileNotFoundException providerDenial){
            // A provider can mask permission denial as FNF; only accept with independently absent grant.
            denied=!grant(source,Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }
        assertTrue("No source grant must be refused",denied);
        trace.stage(SAF_GRANT_PRESENT);call("grant-fixture",null);
        QaTrace.require(grant(source,Intent.FLAG_GRANT_READ_URI_PERMISSION),SOURCE_GRANT_MISMATCH);
        trace.stage(SAF_POSITIVE_READ);assertArrayEquals(original,read(source));unchanged();
    }
    @Test public void grantedWriteRefusalDoesNotVerifyOrModifyOriginal()throws Exception{
        trace.stage(SAF_CREATE_OUTPUT);String id=destination();Uri target=OutputProvider.uri(id);
        assertTrue(grant(target,Intent.FLAG_GRANT_WRITE_URI_PERMISSION));assertEquals(0,size(id));
        trace.stage(SAF_SET_FAULT);call("set-mode","write-fail");
        trace.stage(SAF_COPY);assertResult(copy(source,target,original),"WRITE_FAILED","WRITE",true);
        trace.stage(SAF_GRANT_STILL_PRESENT);QaTrace.require(grant(target,Intent.FLAG_GRANT_WRITE_URI_PERMISSION),DESTINATION_GRANT_MISMATCH);
        trace.stage(SAF_OUTPUT_CHECK);assertEquals("Fixture refused before writing",0,size(id));unchanged();
    }
    @Test public void readbackMismatchAndNondeletableOutputNeverVerify()throws Exception{
        trace.stage(SAF_CREATE_OUTPUT);String id=destination();Uri target=OutputProvider.uri(id);
        trace.stage(SAF_SET_FAULT);call("set-mode","readback-mismatch");
        trace.stage(SAF_COPY);assertResult(copy(source,target,original),"NOT_VERIFIED","READBACK",true);
        trace.stage(SAF_OUTPUT_CHECK);assertArrayEquals("Actual output exists even though provider returns mismatch",original,outputBytes(id));
        assertEquals((long)original.length,size(id));unchanged();
    }
    @Test public void revokedDestinationRefusedBeforeWrite()throws Exception{
        trace.stage(SAF_CREATE_OUTPUT);String id=destination();Uri target=OutputProvider.uri(id);
        assertTrue(grant(target,Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
        trace.stage(SAF_REVOKE);call("revoke-output",id);
        assertFalse(grant(target,Intent.FLAG_GRANT_WRITE_URI_PERMISSION));assertFalse(grant(target,Intent.FLAG_GRANT_READ_URI_PERMISSION));
        trace.stage(SAF_COPY);assertResult(copy(source,target,original),"PERMISSION_LOST","PRECHECK",false);
        trace.stage(SAF_OUTPUT_CHECK);assertEquals(0,size(id));unchanged();
    }
    @Test public void sameStagedBytesRetryInNewGrantedOutput()throws Exception{
        trace.stage(SAF_CREATE_OUTPUT);byte[] stage=original.clone();String id=destination();
        trace.stage(SAF_SET_FAULT);call("set-mode","readback-mismatch");
        trace.stage(SAF_COPY);assertResult(copy(source,OutputProvider.uri(id),stage),"NOT_VERIFIED","READBACK",true);
        trace.stage(SAF_OUTPUT_CHECK);assertArrayEquals(original,stage);
        trace.stage(SAF_RETRY_MODE);call("set-mode","ok");trace.stage(SAF_RETRY_CREATE);String retry=destination();
        trace.stage(SAF_RETRY_COPY);assertResult(copy(source,OutputProvider.uri(retry),stage),"VERIFIED","COMPLETE",false);
        trace.stage(SAF_RETRY_VERIFY);assertArrayEquals(stage,outputBytes(retry));assertArrayEquals(original,stage);unchanged();
    }
    @Test public void originalAndFileUriRefusedBeforeAnyWrite()throws Exception{
        trace.stage(SAF_GRANT_PRESENT);call("grant-fixture",null);
        trace.stage(SAF_REFUSE_ORIGINAL);assertResult(copy(source,source,original),"REFUSED","PRECHECK",false);
        trace.stage(SAF_REFUSE_FILE);assertResult(copy(source,Uri.parse("file:///nonexistent-synthetic-output.docx"),original),"REFUSED","PRECHECK",false);
        unchanged();
    }
}
