package qa.officeshell.labqa;

import android.app.Activity;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.widget.TextView;
import java.io.*;
import java.util.Arrays;
import static qa.officeshell.labqa.QaLaunchProtocol.Receipt;

/** Only synthetic local input/output IDs accepted; new nonce launch is helper-owned and acknowledged. */
public final class HarnessActivity extends Activity {
    protected void onCreate(Bundle b){
        super.onCreate(b);TextView t=new TextView(this);t.setText("Synthetic test only");setContentView(t);
        if(b!=null)return;
        String nonce=getIntent().getStringExtra("launchNonce");
        if(nonce==null){legacy();return;}
        if(!QaLaunchProtocol.validNonce(nonce)||!LaunchReceipt.begin(this,nonce)){finish();return;}
        if(getIntent().hasExtra("xlsxFixture")){xlsxLaunch(nonce);return;}
        if(getIntent().hasExtra("formatFixture")){formatLaunch(nonce);return;}
        if(getIntent().getBooleanExtra("controlOnly",false)){
            // Nonce-bound SAF control-only path never forwards a URI or starts the candidate.
            if(getIntent().hasExtra("fixture")||getIntent().hasExtra("generic")||getIntent().getBooleanExtra("chooser",false)){
                LaunchReceipt.advance(this,nonce,Receipt.INVALID_REQUEST);finish();return;
            }
            try{grantControl();}
            catch(SecurityException denied){LaunchReceipt.advance(this,nonce,Receipt.CONTROL_GRANT_DENIED);finish();return;}
            catch(RuntimeException failure){LaunchReceipt.advance(this,nonce,Receipt.CONTROL_GRANT_FAILED);finish();return;}
            if(!LaunchReceipt.advance(this,nonce,Receipt.CONTROL_GRANT_READY)){finish();return;}
            LaunchReceipt.advance(this,nonce,Receipt.CONTROL_ONLY_READY);
            return;
        }
        String id=getIntent().getStringExtra("fixture");
        if(!QaLaunchProtocol.validId(id)||getIntent().getBooleanExtra("chooser",false)||getIntent().getBooleanExtra("controlOnly",false)){
            LaunchReceipt.advance(this,nonce,Receipt.INVALID_REQUEST);finish();return;
        }
        // Materialize the exact private synthetic fixture before the app and test read concurrently.
        // Explicit first materialization only; missing originals are never silently recreated.
        try{prepareSynthetic(id);}
        catch(IOException|RuntimeException failure){LaunchReceipt.advance(this,nonce,Receipt.SOURCE_PREPARE_FAILED);finish();return;}
        try{grantControl();}
        catch(SecurityException denied){LaunchReceipt.advance(this,nonce,Receipt.CONTROL_GRANT_DENIED);finish();return;}
        catch(RuntimeException failure){LaunchReceipt.advance(this,nonce,Receipt.CONTROL_GRANT_FAILED);finish();return;}
        if(!LaunchReceipt.advance(this,nonce,Receipt.CONTROL_GRANT_READY)){finish();return;}
        Uri uri="original".equals(id)?FixtureProvider.SOURCE:OutputProvider.uri(id);
        try{startActivity(view(uri,getIntent().getBooleanExtra("generic",false),false));}
        catch(SecurityException denied){LaunchReceipt.advance(this,nonce,Receipt.TARGET_START_DENIED);finish();return;}
        catch(RuntimeException failure){LaunchReceipt.advance(this,nonce,Receipt.TARGET_START_FAILED);finish();return;}
        // Synchronous return is only dispatch evidence. The target must still prove its read grant and actual visible editor.
        LaunchReceipt.advance(this,nonce,Receipt.DISPATCHED);
    }
    /** New fixed family IDs only; same DUMP guard, nonce receipt, control grant and exact read grant as DOCX. */
    private void formatLaunch(String nonce){
        String id=getIntent().getStringExtra("formatFixture");
        if(!QaLaunchProtocol.validFormatId(id)||getIntent().hasExtra("fixture")||getIntent().hasExtra("generic")||getIntent().hasExtra("chooser")||getIntent().hasExtra("controlOnly")){
            LaunchReceipt.advance(this,nonce,Receipt.INVALID_REQUEST);finish();return;
        }
        try{FormatQaProvider.prepareAll(this);if(FormatQaProvider.output(id))FormatQaProvider.existingOutput(this,id);}
        catch(IOException|RuntimeException refused){LaunchReceipt.advance(this,nonce,Receipt.SOURCE_PREPARE_FAILED);finish();return;}
        try{grantControl();}catch(SecurityException denied){LaunchReceipt.advance(this,nonce,Receipt.CONTROL_GRANT_DENIED);finish();return;}catch(RuntimeException refused){LaunchReceipt.advance(this,nonce,Receipt.CONTROL_GRANT_FAILED);finish();return;}
        if(!LaunchReceipt.advance(this,nonce,Receipt.CONTROL_GRANT_READY)){finish();return;}
        Uri u=FormatQaProvider.uri(id);Intent to=new Intent(Intent.ACTION_VIEW).setDataAndType(u,FormatQaProvider.mime(id)).setPackage(ControlProvider.CANDIDATE);
        to.setClipData(ClipData.newRawUri("Synthetic format",u));to.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK);
        try{startActivity(to);}catch(SecurityException denied){LaunchReceipt.advance(this,nonce,Receipt.TARGET_START_DENIED);finish();return;}catch(RuntimeException refused){LaunchReceipt.advance(this,nonce,Receipt.TARGET_START_FAILED);finish();return;}
        LaunchReceipt.advance(this,nonce,Receipt.DISPATCHED);
    }
    /** Separate, nonce-bound XLSX source/output only; existing format launch is unchanged. */
    private void xlsxLaunch(String nonce){
        String id=getIntent().getStringExtra("xlsxFixture");
        if(!QaLaunchProtocol.validXlsxId(id)||getIntent().hasExtra("formatFixture")||getIntent().hasExtra("fixture")||getIntent().hasExtra("generic")||getIntent().hasExtra("chooser")||getIntent().hasExtra("controlOnly")){
            LaunchReceipt.advance(this,nonce,Receipt.INVALID_REQUEST);finish();return;
        }
        try{XlsxQaProvider.prepareOriginal(this);if(XlsxQaProvider.output(id))XlsxQaProvider.existingOutput(this,id);}
        catch(IOException|RuntimeException refused){LaunchReceipt.advance(this,nonce,Receipt.SOURCE_PREPARE_FAILED);finish();return;}
        try{grantControl();}catch(SecurityException denied){LaunchReceipt.advance(this,nonce,Receipt.CONTROL_GRANT_DENIED);finish();return;}catch(RuntimeException refused){LaunchReceipt.advance(this,nonce,Receipt.CONTROL_GRANT_FAILED);finish();return;}
        if(!LaunchReceipt.advance(this,nonce,Receipt.CONTROL_GRANT_READY)){finish();return;}
        Uri u=XlsxQaProvider.uri(id);Intent to=new Intent(Intent.ACTION_VIEW).setDataAndType(u,XlsxQaProvider.MIME).setPackage(ControlProvider.CANDIDATE);
        to.setClipData(ClipData.newRawUri("Synthetic XLSX",u));to.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK);
        try{startActivity(to);}catch(SecurityException denied){LaunchReceipt.advance(this,nonce,Receipt.TARGET_START_DENIED);finish();return;}catch(RuntimeException refused){LaunchReceipt.advance(this,nonce,Receipt.TARGET_START_FAILED);finish();return;}
        LaunchReceipt.advance(this,nonce,Receipt.DISPATCHED);
    }
    private void prepareSynthetic(String id)throws IOException{
        if("original".equals(id)){
            File original=FixtureProvider.prepareOriginal(this);
            try(InputStream asset=getAssets().open("office-rich.docx");InputStream stored=new FileInputStream(original)){
                byte[] expected=DocxIndependent.read(asset,4*1024*1024),actual=DocxIndependent.read(stored,4*1024*1024);
                if(expected.length==0||!Arrays.equals(expected,actual))throw new IOException("Synthetic fixture mismatch");
            }
        }else{
            File output=OutputProvider.data(this,id);
            if(!output.isFile()||output.length()<=0||output.length()>4*1024*1024)throw new IOException("Synthetic output unavailable");
        }
    }
    private void grantControl(){grantUriPermission(ControlProvider.CANDIDATE,ControlProvider.BASE,Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);}
    private Intent view(Uri uri,boolean generic,boolean chooser){
        Intent view=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,generic?"application/octet-stream":FixtureProvider.MIME);
        view.setClipData(ClipData.newRawUri("Synthetic fixture",uri));view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if(!chooser){view.setPackage(ControlProvider.CANDIDATE);view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK);return view;}
        return Intent.createChooser(view,"Open synthetic DOCX");
    }
    /** Preserve existing synthetic chooser/missing/control-only harness behavior for other tests. */
    private void legacy(){
        grantControl();if(getIntent().getBooleanExtra("controlOnly",false))return;
        String id=getIntent().getStringExtra("fixture");if(id==null)id="original";Uri uri;
        if("original".equals(id)){try{prepareSynthetic(id);}catch(IOException|RuntimeException refused){finish();return;}uri=FixtureProvider.SOURCE;}else if("missing".equals(id))uri=FixtureProvider.FAILURE;
        else if(id.matches("out-[0-9a-f]{32}\\.docx"))uri=OutputProvider.uri(id);else {finish();return;}
        startActivity(view(uri,getIntent().getBooleanExtra("generic",false),getIntent().getBooleanExtra("chooser",false)));
    }
}
