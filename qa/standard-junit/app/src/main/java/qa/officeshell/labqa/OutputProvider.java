package qa.officeshell.labqa;
import android.database.*;import android.content.*;import android.os.*;import android.provider.DocumentsContract;import android.provider.DocumentsProvider;import android.net.Uri;import java.io.*;import java.util.*;
import static android.provider.DocumentsContract.Document.*;import static android.provider.DocumentsContract.Root.*;
/** Synthetic writable root. Mode selected by runner; no user files or network. */
public final class OutputProvider extends DocumentsProvider {
 static final String AUTH="qa.officeshell.labqa.junit.outputs",ROOT="root",TITLE="QA synthetic output";static final String MODE="mode";
 static final String[] ROOT_COLS={COLUMN_ROOT_ID,android.provider.DocumentsContract.Root.COLUMN_FLAGS,COLUMN_TITLE,android.provider.DocumentsContract.Root.COLUMN_DOCUMENT_ID,COLUMN_MIME_TYPES,COLUMN_AVAILABLE_BYTES};
 static final String[] DOC_COLS={android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,COLUMN_DISPLAY_NAME,COLUMN_MIME_TYPE,android.provider.DocumentsContract.Document.COLUMN_FLAGS,COLUMN_SIZE,COLUMN_LAST_MODIFIED};
 public boolean onCreate(){return true;}
 static File dir(Context c){File f=new File(c.getFilesDir(),"qa-outputs");f.mkdirs();return f;}
 static File data(Context c,String id){if(!id.matches("out-[0-9a-f]{32}\\.docx"))throw new IllegalArgumentException("Unknown output id");return new File(dir(c),id);}
 static String mode(Context c){return c.getSharedPreferences("qa",0).getString(MODE,"ok");}
 static void mode(Context c,String m){if(!c.getSharedPreferences("qa",0).edit().putString(MODE,m).commit())throw new IllegalStateException("Synthetic mode persistence failed");}
 private static final Object CALLBACK_LOCK=new Object();
 private static final String PROCESS_GENERATION=UUID.randomUUID().toString().replace("-","");
 private static final Set<String> INVALID_COUNTS=new HashSet<>();
 private static String callbackKey(String id){return "delete-callbacks."+id;}
 // This is a provider callback count, not an assertion about Framework API attempts.
 static long deleteCallbacks(Context c,String id){
  data(c,id);synchronized(CALLBACK_LOCK){SharedPreferences p=c.getSharedPreferences("qa",0);String key=callbackKey(id);
   if(INVALID_COUNTS.contains(id)||!p.contains(key))throw new IllegalStateException("Synthetic delete callback count unavailable");
   long count=p.getLong(key,-1L);if(count<0)throw new IllegalStateException("Synthetic callback count invalid");return count;
  }
 }
 static Bundle deleteSnapshot(Context c,String id){
  synchronized(CALLBACK_LOCK){Bundle b=new Bundle();b.putLong("count",deleteCallbacks(c,id));b.putString("generation",PROCESS_GENERATION);return b;}
 }
 private static void recordDelete(Context c,String id)throws FileNotFoundException{
  synchronized(CALLBACK_LOCK){try{long n=deleteCallbacks(c,id);
   if(n==Long.MAX_VALUE||!c.getSharedPreferences("qa",0).edit().putLong(callbackKey(id),n+1).commit())throw new IllegalStateException();
  }catch(RuntimeException refused){INVALID_COUNTS.add(id);throw new FileNotFoundException("Synthetic callback count failed");}}
 }
 static String label(Context c,String id){return c.getSharedPreferences("qa",0).getString(id,id);}
 private static MatrixCursor cursor(String[] p,String[] def){return new MatrixCursor(p==null?def:p);}
 private static void row(MatrixCursor c,Map<String,Object> vals){Object[] data=new Object[c.getColumnCount()];String[] p=c.getColumnNames();for(int i=0;i<p.length;i++)data[i]=vals.get(p[i]);c.addRow(data);}
 public Cursor queryRoots(String[] p){MatrixCursor c=cursor(p,ROOT_COLS);Map<String,Object> v=new HashMap<>();v.put(COLUMN_ROOT_ID,ROOT);v.put(android.provider.DocumentsContract.Root.COLUMN_FLAGS,FLAG_SUPPORTS_CREATE|FLAG_LOCAL_ONLY|FLAG_SUPPORTS_IS_CHILD);v.put(COLUMN_TITLE,TITLE);v.put(android.provider.DocumentsContract.Root.COLUMN_DOCUMENT_ID,ROOT);v.put(COLUMN_MIME_TYPES,FixtureProvider.MIME);v.put(COLUMN_AVAILABLE_BYTES,10_000_000L);row(c,v);return c;}
 private void doc(MatrixCursor c,String id){Map<String,Object> v=new HashMap<>();v.put(android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,id);boolean root=ROOT.equals(id);File f=root?dir(getContext()):data(getContext(),id);v.put(COLUMN_DISPLAY_NAME,root?TITLE:label(getContext(),id));v.put(COLUMN_MIME_TYPE,root?MIME_TYPE_DIR:FixtureProvider.MIME);v.put(android.provider.DocumentsContract.Document.COLUMN_FLAGS,root?FLAG_DIR_SUPPORTS_CREATE:FLAG_SUPPORTS_WRITE|FLAG_SUPPORTS_DELETE);v.put(COLUMN_SIZE,root?null:f.length());v.put(COLUMN_LAST_MODIFIED,f.lastModified());row(c,v);}
 public Cursor queryDocument(String id,String[] p)throws FileNotFoundException{MatrixCursor c=cursor(p,DOC_COLS);if(!ROOT.equals(id)&&!data(getContext(),id).isFile())throw new FileNotFoundException(id);doc(c,id);return c;}
 public Cursor queryChildDocuments(String parent,String[] p,String sort)throws FileNotFoundException{if(!ROOT.equals(parent))throw new FileNotFoundException(parent);MatrixCursor c=cursor(p,DOC_COLS);File[] fs=dir(getContext()).listFiles();if(fs!=null)for(File f:fs)if(f.getName().matches("out-[0-9a-f]{32}\\.docx"))doc(c,f.getName());return c;}
 public boolean isChildDocument(String parent,String child){return ROOT.equals(parent)&&child.matches("out-[0-9a-f]{32}\\.docx");}
 static String createOutput(Context context,String name)throws FileNotFoundException{
  String id="out-"+UUID.randomUUID().toString().replace("-","")+".docx";File output=data(context,id);
  try{if(!output.createNewFile())throw new IOException();
   synchronized(CALLBACK_LOCK){
    if(!context.getSharedPreferences("qa",0).edit().putString(id,name).putLong(callbackKey(id),0L).commit()){
     INVALID_COUNTS.add(id);output.delete();throw new IOException("Synthetic output initialization failed");
    }
   }
   context.getContentResolver().notifyChange(DocumentsContract.buildChildDocumentsUri(AUTH,ROOT),null);return id;
  }catch(IOException e){throw new FileNotFoundException("Create failed");}
 }
 public String createDocument(String parent,String mime,String name)throws FileNotFoundException{if(!ROOT.equals(parent)||!FixtureProvider.MIME.equals(mime))throw new FileNotFoundException("Unsupported synthetic output");return createOutput(getContext(),name);}
 public ParcelFileDescriptor openDocument(String id,String requested,CancellationSignal signal)throws FileNotFoundException{File f=data(getContext(),id);String m=mode(getContext());if(requested.contains("w")&&"write-fail".equals(m))throw new FileNotFoundException("SYNTHETIC_WRITE_FAILURE");if("r".equals(requested)&&"readback-mismatch".equals(m)){File bad=new File(getContext().getCacheDir(),"qa-readback-mismatch.bin");try(FileOutputStream s=new FileOutputStream(bad)){s.write(new byte[]{1,2,3,4});}catch(IOException e){throw new FileNotFoundException("Synthetic mismatch setup failed");}return ParcelFileDescriptor.open(bad,ParcelFileDescriptor.MODE_READ_ONLY);}return ParcelFileDescriptor.open(f,ParcelFileDescriptor.parseMode(requested));}
 public void deleteDocument(String id)throws FileNotFoundException{
  File output=data(getContext(),id);recordDelete(getContext(),id);
  if("readback-mismatch".equals(mode(getContext())))throw new FileNotFoundException("SYNTHETIC_DELETE_REFUSED");
  if(!output.delete())throw new FileNotFoundException(id);
 }
 static Uri uri(String id){return DocumentsContract.buildDocumentUri(AUTH,id);}
}
