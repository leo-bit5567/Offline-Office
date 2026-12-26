package qa.officeshell.labqa;

import android.content.*;import android.database.*;import android.net.Uri;import android.os.*;import android.provider.DocumentsContract;import android.provider.DocumentsProvider;import android.os.storage.StorageManager;import android.system.ErrnoException;import android.system.OsConstants;
import java.io.*;import java.nio.file.Files;import java.security.MessageDigest;import java.util.*;
import static android.provider.DocumentsContract.Document.*;

/** Dedicated synthetic-only, local DocumentsUI root. PNG grants are never supplied by the helper. */
public final class EpubImageQaProvider extends DocumentsProvider {
 static final String AUTH="qa.officeshell.labqa.junit.epubimages",ROOT="epub-image-qa",TITLE="QA EPUB image fixtures";
 static final String BOOK="book.epub",REFUSAL_BOOK="refusal-book.epub",VALID="replacement.png",INVALID="wrong-dimensions.png",EPUB="application/epub+zip",PNG="image/png";
 static final String APP=ControlProvider.CANDIDATE;
 static final Map<String,String> SHA=Map.of(BOOK,"97ec7ffff15c83367acadcf4f371549d82958830108a8d7319c1a6b04070cf12",REFUSAL_BOOK,"97ec7ffff15c83367acadcf4f371549d82958830108a8d7319c1a6b04070cf12",VALID,"74d686c04b75f2fd44c2ff3f29edc5dde69c81d7d35516d4e1d3f78db4ffaa96",INVALID,"2e9b06dc65a4dec84a3eb3124553ec93ca27c78221e64ab2177d0f1412cfcb20");
 static final int CAP=4*1024*1024; private static final Object LOCK=new Object();
 private static final String[] RC={"root_id","flags","title","document_id","mime_types","available_bytes"};
 private static final String[] DC={COLUMN_DOCUMENT_ID,COLUMN_DISPLAY_NAME,COLUMN_MIME_TYPE,COLUMN_FLAGS,COLUMN_SIZE,COLUMN_LAST_MODIFIED};
 private HandlerThread deliveryThread;
 public boolean onCreate(){return true;}
 private synchronized Handler deliveryHandler(){if(deliveryThread==null){deliveryThread=new HandlerThread("qa-epub-image-delivery");deliveryThread.start();}return new Handler(deliveryThread.getLooper());}
 static boolean source(String id){return id!=null&&SHA.containsKey(id);}
 static boolean output(String id){return id!=null&&id.matches("epub-image-[0-9a-f]{32}\\.epub");}
 static boolean launchable(String id){return BOOK.equals(id)||REFUSAL_BOOK.equals(id)||output(id);}
 static Uri uri(String id){if(!source(id)&&!output(id))throw new IllegalArgumentException("FIXTURE_ID");return DocumentsContract.buildDocumentUri(AUTH,id);}
 static String mime(String id){return BOOK.equals(id)||REFUSAL_BOOK.equals(id)||output(id)?EPUB:VALID.equals(id)||INVALID.equals(id)?PNG:null;}
 static SharedPreferences prefs(Context c){return c.getSharedPreferences("qa-epub-image",0);}
 static File dir(Context c,String name)throws IOException{File f=new File(c.getFilesDir(),name);if(Files.isSymbolicLink(f.toPath())||(!f.isDirectory()&&!f.mkdirs()))throw new IOException("FIXTURE_DIR");return f;}
 static File file(Context c,String id)throws IOException{if(!source(id)&&!output(id))throw new IOException("FIXTURE_ID");File f=new File(dir(c,source(id)?"qa-epub-image-originals":"qa-epub-image-outputs"),id);if(Files.isSymbolicLink(f.toPath()))throw new IOException("FIXTURE_LINK");return f;}
 static byte[] read(InputStream in)throws IOException{if(in==null)throw new IOException("FIXTURE_READ");try(InputStream s=in){ByteArrayOutputStream b=new ByteArrayOutputStream();byte[] buf=new byte[8192];for(int n;(n=s.read(buf))!=-1;){if(n<=0||n>CAP-b.size())throw new IOException("FIXTURE_BOUND");b.write(buf,0,n);}if(b.size()==0)throw new IOException("FIXTURE_EMPTY");return b.toByteArray();}}
 static String sha(byte[] b)throws IOException{try{return DocxSmokeTest.sha(b);}catch(Exception e){throw new IOException("FIXTURE_HASH");}}
 static byte[] stored(Context c,String id)throws IOException{File f=file(c,id);if(!f.isFile()||f.length()<=0||f.length()>CAP)throw new IOException("FIXTURE_FILE");byte[] b=read(new FileInputStream(f));if(source(id)&&(!prefs(c).getBoolean("attempt."+id,false)||!SHA.get(id).equals(sha(b))))throw new IOException("FIXTURE_DIGEST");return b;}
 private static String[] assetNames(Context c)throws IOException{return c.getAssets().list("epub-image-fixtures");}
 private static byte[] asset(Context c,String id)throws IOException{return read(c.getAssets().open("epub-image-fixtures/"+id));}
 private static File originalDir(Context c){return new File(c.getFilesDir(),"qa-epub-image-originals");}
 private static String[] originalNames(Context c){File d=originalDir(c);return d.isDirectory()&&!Files.isSymbolicLink(d.toPath())?d.list():null;}
 private static byte[] preparedOriginal(Context c,String id)throws IOException{File d=originalDir(c),f=new File(d,id);if(!source(id)||!prefs(c).getBoolean("attempt."+id,false)||!d.isDirectory()||Files.isSymbolicLink(d.toPath())||!f.isFile()||Files.isSymbolicLink(f.toPath())||f.length()<=0||f.length()>CAP)throw new IOException("FIXTURE_UNPREPARED");return read(new FileInputStream(f));}
 static void requireReady(Context c)throws IOException{EpubImageRootPolicy.requireReady(SHA,assetNames(c),id->asset(c,id),originalNames(c),id->preparedOriginal(c,id));}
 private static boolean ready(Context c){try{requireReady(c);return true;}catch(IOException|RuntimeException refused){return false;}}
 static void prepare(Context c)throws IOException{synchronized(LOCK){if(!EpubImageRootPolicy.valid(SHA,assetNames(c),id->asset(c,id)))throw new IOException("FIXTURE_ASSET_INVENTORY");for(String id:SHA.keySet()){File f=file(c,id);if(prefs(c).getBoolean("attempt."+id,false)){stored(c,id);continue;}byte[] b=read(c.getAssets().open("epub-image-fixtures/"+id));if(!SHA.get(id).equals(sha(b))||f.exists()||!prefs(c).edit().putBoolean("attempt."+id,true).commit()||!f.createNewFile())throw new IOException("FIXTURE_PREPARE");try(FileOutputStream out=new FileOutputStream(f)){out.write(b);out.getFD().sync();}stored(c,id);}requireReady(c);c.getContentResolver().notifyChange(DocumentsContract.buildRootsUri(AUTH),null);}}
 static ArrayList<String> outputs(Context c)throws IOException{requireReady(c);File[] fs=dir(c,"qa-epub-image-outputs").listFiles();if(fs==null||fs.length>16)throw new IOException("OUTPUT_INVENTORY");ArrayList<String> ids=new ArrayList<>();for(File f:fs){if(!output(f.getName())||!f.isFile()||Files.isSymbolicLink(f.toPath()))throw new IOException("OUTPUT_INVENTORY");ids.add(f.getName());}Collections.sort(ids);return ids;}
 static String label(Context c,String id)throws IOException{if(source(id))return id;if(!output(id)||!file(c,id).isFile())throw new IOException("OUTPUT_ID");String s=prefs(c).getString("name."+id,null);if(s==null)throw new IOException("OUTPUT_NAME");return s;}
 static long reads(Context c,String id){if(!VALID.equals(id)&&!INVALID.equals(id))throw new IllegalArgumentException("READ_ID");synchronized(LOCK){return prefs(c).getLong("delivered."+id,0L);}}
 private static void countRead(Context c,String id)throws IOException{synchronized(LOCK){long n=reads(c,id);if(n<0||n==Long.MAX_VALUE||!prefs(c).edit().putLong("delivered."+id,n+1).commit())throw new IOException("READ_COUNT");}}
 private MatrixCursor row(String[] proj,String[] def,Map<String,Object> vals){MatrixCursor c=new MatrixCursor(proj==null?def:proj);append(c,vals);return c;}
 private void append(MatrixCursor c,Map<String,Object> vals){Object[] data=new Object[c.getColumnCount()];String[] names=c.getColumnNames();for(int i=0;i<names.length;i++)data[i]=vals.get(names[i]);c.addRow(data);}
 public Cursor queryRoots(String[] p){if(!ready(getContext()))return new MatrixCursor(p==null?RC:p);Map<String,Object> v=new HashMap<>();v.put("root_id",ROOT);v.put("flags",DocumentsContract.Root.FLAG_SUPPORTS_CREATE|DocumentsContract.Root.FLAG_LOCAL_ONLY|DocumentsContract.Root.FLAG_SUPPORTS_IS_CHILD);v.put("title",TITLE);v.put("document_id",ROOT);v.put("mime_types",PNG+"\n"+EPUB);v.put("available_bytes",32L*1024*1024);return row(p,RC,v);}
 private void doc(MatrixCursor c,String id)throws FileNotFoundException{try{requireReady(getContext());boolean root=ROOT.equals(id);File f=root?dir(getContext(),"qa-epub-image-outputs"):file(getContext(),id);if(!root){if(source(id))stored(getContext(),id);else if(!f.isFile())throw new IOException("OUTPUT_ABSENT");}Map<String,Object> v=new HashMap<>();v.put(COLUMN_DOCUMENT_ID,id);v.put(COLUMN_DISPLAY_NAME,root?TITLE:label(getContext(),id));v.put(COLUMN_MIME_TYPE,root?MIME_TYPE_DIR:mime(id));v.put(COLUMN_FLAGS,root?FLAG_DIR_SUPPORTS_CREATE:source(id)?0:FLAG_SUPPORTS_WRITE|FLAG_SUPPORTS_DELETE);v.put(COLUMN_SIZE,root?null:f.length());v.put(COLUMN_LAST_MODIFIED,f.lastModified());append(c,v);}catch(IOException e){throw new FileNotFoundException("FIXTURE_UNAVAILABLE");}}
 public Cursor queryDocument(String id,String[] p)throws FileNotFoundException{MatrixCursor c=new MatrixCursor(p==null?DC:p);doc(c,id);return c;}
 public Cursor queryChildDocuments(String parent,String[] p,String sort)throws FileNotFoundException{if(!ROOT.equals(parent))throw new FileNotFoundException("ROOT_ID");MatrixCursor c=new MatrixCursor(p==null?DC:p);for(String id:new TreeSet<>(SHA.keySet()))doc(c,id);try{for(String id:outputs(getContext()))doc(c,id);}catch(IOException e){throw new FileNotFoundException("OUTPUT_INVENTORY");}return c;}
 public boolean isChildDocument(String parent,String child){if(!ROOT.equals(parent)||!ready(getContext()))return false;try{return source(child)||output(child)&&file(getContext(),child).isFile();}catch(IOException e){return false;}}
 public String createDocument(String parent,String type,String name)throws FileNotFoundException{if(!ready(getContext())||!ROOT.equals(parent)||!EPUB.equals(type)||!("qa-epub-image-roundtrip.epub".equals(name)||"qa-epub-image-refused.epub".equals(name)))throw new FileNotFoundException("OUTPUT_NAME");String id="epub-image-"+UUID.randomUUID().toString().replace("-","")+".epub";try{if(outputs(getContext()).size()>=16||!file(getContext(),id).createNewFile()||!prefs(getContext()).edit().putString("name."+id,name).commit())throw new IOException("OUTPUT_CREATE");getContext().getContentResolver().notifyChange(DocumentsContract.buildChildDocumentsUri(AUTH,ROOT),null);return id;}catch(IOException e){throw new FileNotFoundException("OUTPUT_CREATE");}}
 public ParcelFileDescriptor openDocument(String id,String mode,CancellationSignal signal)throws FileNotFoundException{try{requireReady(getContext());File f=file(getContext(),id);if(source(id)){if(!"r".equals(mode))throw new IOException("SOURCE_READ_ONLY");byte[] pinned=stored(getContext(),id);if((VALID.equals(id)||INVALID.equals(id))&&Binder.getCallingUid()==getContext().getPackageManager().getPackageUid(APP,0))return deliveryDescriptor(id,pinned);return ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_ONLY);}if(!f.isFile())throw new IOException("OUTPUT_ABSENT");return ParcelFileDescriptor.open(f,ParcelFileDescriptor.parseMode(mode));}catch(Exception e){throw new FileNotFoundException("DOCUMENT_OPEN");}}
 /** Only the exact app caller's read-only PNG descriptor is counted. No
  * success for open alone, partial read, invalid callback, or other caller.
  * No regular-descriptor fallback if proxy evidence is unavailable. */
 private ParcelFileDescriptor deliveryDescriptor(String id,byte[] bytes)throws IOException {
  EpubImageDelivery delivery=new EpubImageDelivery(bytes);StorageManager manager=getContext().getSystemService(StorageManager.class);if(manager==null)throw new IOException("DELIVERY_UNAVAILABLE");
  long identity=Binder.clearCallingIdentity();try{ParcelFileDescriptor fd=manager.openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY,new ProxyFileDescriptorCallback(){
   public long onGetSize(){return delivery.size();}
   public int onRead(long offset,int size,byte[] data)throws ErrnoException{try{return delivery.read(offset,size,data);}catch(RuntimeException refused){delivery.fail();throw new ErrnoException("QA_DELIVERY_READ",OsConstants.EIO);}}
   public void onRelease(){if(delivery.release())try{countRead(getContext(),id);}catch(IOException refused){/* absence of count is never accepted */}}
  },deliveryHandler());if(fd==null)throw new IOException("DELIVERY_UNAVAILABLE");return fd;}finally{Binder.restoreCallingIdentity(identity);}
 }
 public void deleteDocument(String id)throws FileNotFoundException{try{requireReady(getContext());if(!output(id)||!file(getContext(),id).delete())throw new IOException("OUTPUT_DELETE");getContext().getContentResolver().notifyChange(DocumentsContract.buildChildDocumentsUri(AUTH,ROOT),null);}catch(IOException e){throw new FileNotFoundException("OUTPUT_DELETE");}}
}
