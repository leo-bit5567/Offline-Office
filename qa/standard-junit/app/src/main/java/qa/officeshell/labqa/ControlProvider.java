package qa.officeshell.labqa;
import android.content.*;import android.content.pm.PackageManager;import android.database.Cursor;import android.net.Uri;import android.os.*;import java.io.*;import java.util.*;
/** Cross-process control of only synthetic fixtures/outputs; exact QA package and signer UID check. */
public final class ControlProvider extends ContentProvider {
 static final String AUTH="qa.officeshell.labqa.junit.control";static final Uri BASE=Uri.parse("content://"+AUTH);static final String CANDIDATE="org.example.officeshell.office.qa";
 public boolean onCreate(){return true;}
 private void authorized(){int uid=Binder.getCallingUid();Context c=getContext();if(uid==android.os.Process.myUid())return;try{int qa=c.getPackageManager().getPackageUid(CANDIDATE,0);if(uid==qa&&c.getPackageManager().checkSignatures(uid,android.os.Process.myUid())==PackageManager.SIGNATURE_MATCH)return;}catch(PackageManager.NameNotFoundException ignored){}throw new SecurityException("Not authorized QA signer/package");}
 @Override public Bundle call(String method,String arg,Bundle extras){authorized();long own=Binder.clearCallingIdentity();try{Bundle result=new Bundle();switch(method){case "list-notebook-outputs":result.putStringArrayList("ids",NotebookOutputProvider.ids(getContext()));return result;case "notebook-output-name":result.putString("name",NotebookOutputProvider.label(getContext(),arg));return result;case "list-format-outputs":result.putStringArrayList("ids",FormatQaProvider.ids(getContext()));return result;case "format-output-name":result.putString("name",FormatQaProvider.label(getContext(),arg));return result;case "prepare-saf":return prepareSaf(getContext(),arg);case "launch-status":if(!QaLaunchProtocol.validNonce(arg))throw new IllegalArgumentException("Invalid synthetic nonce");result.putString("state",LaunchReceipt.read(getContext(),arg).name());return result;case "set-mode":if(!Arrays.asList("ok","write-fail","readback-mismatch").contains(arg))throw new IllegalArgumentException("Invalid synthetic mode");OutputProvider.mode(getContext(),arg);return result;case "grant-fixture":getContext().grantUriPermission(CANDIDATE,FixtureProvider.SOURCE,Intent.FLAG_GRANT_READ_URI_PERMISSION);return result;
 case "revoke-fixture":getContext().revokeUriPermission(CANDIDATE,FixtureProvider.SOURCE,Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);return result;
 case "create-output":try{String id=OutputProvider.createOutput(getContext(),"synthetic-qa.docx");getContext().grantUriPermission(CANDIDATE,OutputProvider.uri(id),Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);result.putString("id",id);return result;}catch(FileNotFoundException e){throw new IllegalStateException("Synthetic create failed",e);}
 case "revoke-output":OutputProvider.data(getContext(),arg);getContext().revokeUriPermission(CANDIDATE,OutputProvider.uri(arg),Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);return result;
 case "output-delete-callbacks":return OutputProvider.deleteSnapshot(getContext(),arg);
 case "output-size":File output=OutputProvider.data(getContext(),arg);if(!output.isFile())throw new IllegalArgumentException("Synthetic output missing");result.putLong("bytes",output.length());return result;
 case "list-outputs":ArrayList<String> ids=new ArrayList<>();File[] fs=OutputProvider.dir(getContext()).listFiles();if(fs!=null)for(File f:fs)if(f.getName().matches("out-[0-9a-f]{32}\\.docx"))ids.add(f.getName());result.putStringArrayList("ids",ids);return result;default:throw new IllegalArgumentException("Unknown QA control method");}}finally{Binder.restoreCallingIdentity(own);}}
 /** Validate existing synthetic original before touching any grant or mode. Never recreate or delete it. */
 private static Bundle prepareSaf(Context c,String expected){
  if(expected==null||!expected.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Expected synthetic fixture digest required");
  try{
   File original=FixtureProvider.existingOriginal(c);
   if(!original.isFile()||original.length()<=0||original.length()>4*1024*1024)throw new IOException("Existing synthetic original required");
   byte[] bundled,stored;
   try(InputStream asset=c.getAssets().open("office-rich.docx");InputStream current=new FileInputStream(original)){
    bundled=DocxIndependent.read(asset,4*1024*1024);stored=DocxIndependent.read(current,4*1024*1024);
   }
   if(bundled.length==0||!Arrays.equals(bundled,stored)||!expected.equals(DocxSmokeTest.sha(stored)))throw new IOException("Synthetic fixture mismatch");
   File[] outputs=OutputProvider.dir(c).listFiles();if(outputs==null||outputs.length>16)throw new IOException("Synthetic output inventory refused");
   ArrayList<String> ids=new ArrayList<>();
   for(File f:outputs){String id=f.getName();if(!f.isFile()||!id.matches("out-[0-9a-f]{32}\\.docx"))throw new IOException("Unexpected synthetic output");ids.add(id);}
   // Only existing synthetic provider state and candidate-specific URI grants are reset.
   OutputProvider.mode(c,"ok");if(!"ok".equals(OutputProvider.mode(c)))throw new IOException("Synthetic mode reset refused");
   int flags=Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
   c.revokeUriPermission(CANDIDATE,FixtureProvider.SOURCE,flags);
   for(String id:ids)c.revokeUriPermission(CANDIDATE,OutputProvider.uri(id),flags);
   Bundle result=new Bundle();result.putString("sha256",expected);result.putInt("bytes",stored.length);result.putString("mode","ok");result.putStringArrayList("outputs",ids);return result;
  }catch(Exception failure){throw new IllegalStateException("Synthetic SAF preparation refused");}
 }
 @Override public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{authorized();if(!"r".equals(mode))throw new FileNotFoundException("Control read only");List<String> path=uri.getPathSegments();try{if(path.size()==1&&"original.docx".equals(path.get(0)))return ParcelFileDescriptor.open(FixtureProvider.existingOriginal(getContext()),ParcelFileDescriptor.MODE_READ_ONLY);if(path.size()==2&&"notebook-output".equals(path.get(0)))return ParcelFileDescriptor.open(NotebookOutputProvider.data(getContext(),path.get(1)),ParcelFileDescriptor.MODE_READ_ONLY);if(path.size()==2&&"format-source".equals(path.get(0)))return ParcelFileDescriptor.open(FormatQaProvider.original(getContext(),path.get(1)),ParcelFileDescriptor.MODE_READ_ONLY);if(path.size()==2&&"format-output".equals(path.get(0)))return ParcelFileDescriptor.open(FormatQaProvider.existingOutput(getContext(),path.get(1)),ParcelFileDescriptor.MODE_READ_ONLY);if(path.size()==2&&"output".equals(path.get(0)))return ParcelFileDescriptor.open(OutputProvider.data(getContext(),path.get(1)),ParcelFileDescriptor.MODE_READ_ONLY);}catch(IOException e){throw new FileNotFoundException("Synthetic fixture unavailable");}throw new FileNotFoundException("Unknown control URI");}
 public String getType(Uri u){authorized();return FixtureProvider.MIME;}public Cursor query(Uri u,String[] p,String s,String[] a,String sort){authorized();throw new UnsupportedOperationException();}public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
}
