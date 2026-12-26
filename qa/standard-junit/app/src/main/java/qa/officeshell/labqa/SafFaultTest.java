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

    @Before public void setup() throws Exception {
        DocxSmokeTest identity=new DocxSmokeTest();identity.setup();identity.identity();
        app=InstrumentationRegistry.getInstrumentation().getTargetContext();
        assertEquals(ControlProvider.CANDIDATE,app.getPackageName());
        assertEquals(app.getPackageManager().getPackageUid(ControlProvider.CANDIDATE,0),Process.myUid());
        // The class is intentionally kept by audited R8 rules. No fallback to a test implementation.
        Class<?> gate=Class.forName("org.example.officeshell.SafDocumentCopy",true,app.getClassLoader());
        write=gate.getMethod("write",Context.class,Uri.class,Uri.class,byte[].class);
        original=originalBytes();
        call("set-mode","ok");
    }
    @After public void cleanup(){
        if(app!=null){call("set-mode","ok");call("revoke-fixture",null);}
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
        assertEquals(status,((Enum<?>)field(result,"status")).name());
        assertEquals(phase,((Enum<?>)field(result,"phase")).name());
        assertEquals(mayBePartial,field(result,"destinationMayBePartial"));
    }
    private void unchanged()throws IOException{assertArrayEquals("Original bytes unchanged",original,originalBytes());}

    @Test public void exactFixtureGrantNegativeThenPositive()throws Exception{
        call("revoke-fixture",null);
        assertFalse("Explicit input URI grant absent",grant(source,Intent.FLAG_GRANT_READ_URI_PERMISSION));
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
        call("grant-fixture",null);
        assertTrue(grant(source,Intent.FLAG_GRANT_READ_URI_PERMISSION));
        assertArrayEquals(original,read(source));unchanged();
    }
    @Test public void grantedWriteRefusalDoesNotVerifyOrModifyOriginal()throws Exception{
        String id=destination();Uri target=OutputProvider.uri(id);
        assertTrue(grant(target,Intent.FLAG_GRANT_WRITE_URI_PERMISSION));assertEquals(0,size(id));
        call("set-mode","write-fail");
        assertResult(copy(source,target,original),"WRITE_FAILED","WRITE",true);
        assertTrue("Grant still present distinguishes provider FNF from revoked grant",grant(target,Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
        assertEquals("Fixture refused before writing",0,size(id));unchanged();
    }
    @Test public void readbackMismatchAndNondeletableOutputNeverVerify()throws Exception{
        String id=destination();Uri target=OutputProvider.uri(id);
        call("set-mode","readback-mismatch");
        assertResult(copy(source,target,original),"NOT_VERIFIED","READBACK",true);
        assertArrayEquals("Actual output exists even though provider returns mismatch",original,outputBytes(id));
        assertEquals((long)original.length,size(id));unchanged();
    }
    @Test public void revokedDestinationRefusedBeforeWrite()throws Exception{
        String id=destination();Uri target=OutputProvider.uri(id);
        assertTrue(grant(target,Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
        call("revoke-output",id);
        assertFalse(grant(target,Intent.FLAG_GRANT_WRITE_URI_PERMISSION));assertFalse(grant(target,Intent.FLAG_GRANT_READ_URI_PERMISSION));
        assertResult(copy(source,target,original),"PERMISSION_LOST","PRECHECK",false);
        assertEquals(0,size(id));unchanged();
    }
    @Test public void sameStagedBytesRetryInNewGrantedOutput()throws Exception{
        byte[] stage=original.clone();String id=destination();
        call("set-mode","readback-mismatch");
        assertResult(copy(source,OutputProvider.uri(id),stage),"NOT_VERIFIED","READBACK",true);
        assertArrayEquals(original,stage);
        call("set-mode","ok");String retry=destination();
        assertResult(copy(source,OutputProvider.uri(retry),stage),"VERIFIED","COMPLETE",false);
        assertArrayEquals(stage,outputBytes(retry));assertArrayEquals(original,stage);unchanged();
    }
    @Test public void originalAndFileUriRefusedBeforeAnyWrite()throws Exception{
        call("grant-fixture",null);
        assertResult(copy(source,source,original),"REFUSED","PRECHECK",false);
        assertResult(copy(source,Uri.parse("file:///nonexistent-synthetic-output.docx"),original),"REFUSED","PRECHECK",false);
        unchanged();
    }
}
