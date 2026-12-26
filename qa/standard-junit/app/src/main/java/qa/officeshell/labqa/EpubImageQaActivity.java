package qa.officeshell.labqa;
import android.app.Activity;import android.content.*;import android.net.Uri;import android.os.Bundle;import java.io.*;
/** Shell-only synthetic launch with actual VIEW receipt; never simulates picker result. */
public final class EpubImageQaActivity extends Activity {
 protected void onCreate(Bundle b){super.onCreate(b);if(b!=null){finish();return;}String nonce=getIntent().getStringExtra("nonce"),id=getIntent().getStringExtra("fixture");if(!QaLaunchProtocol.validNonce(nonce)||!EpubImageQaProvider.launchable(id)){finish();return;}
  SharedPreferences p=EpubImageQaProvider.prefs(this);if(nonce.equals(p.getString("launch.nonce",null))||!p.edit().putString("launch.nonce",nonce).putString("launch.state","STARTED").commit()){finish();return;}
  try{EpubImageQaProvider.prepare(this);EpubImageQaProvider.stored(this,id);grantUriPermission(EpubImageQaProvider.APP,EpubImageQaControl.BASE,Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
   if(EpubImageQaProvider.source(id))for(String png:new String[]{EpubImageQaProvider.VALID,EpubImageQaProvider.INVALID})revokeUriPermission(EpubImageQaProvider.APP,EpubImageQaProvider.uri(png),Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
   Uri uri=EpubImageQaProvider.uri(id);Intent view=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,EpubImageQaProvider.EPUB).setPackage(EpubImageQaProvider.APP);view.setClipData(ClipData.newRawUri("Synthetic EPUB",uri));view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK);
   startActivity(view);if(!p.edit().putString("launch.state","DISPATCHED").commit())throw new IOException("RECEIPT");
  }catch(Exception refused){p.edit().putString("launch.state","REFUSED").commit();finish();}
 }
}
