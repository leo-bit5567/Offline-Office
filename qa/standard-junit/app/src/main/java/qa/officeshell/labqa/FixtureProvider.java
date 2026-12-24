package qa.officeshell.labqa;
import android.content.*;import android.database.*;import android.net.Uri;import android.os.ParcelFileDescriptor;import android.provider.OpenableColumns;import java.io.*;
public final class FixtureProvider extends ContentProvider {
 static final String MIME="application/vnd.openxmlformats-officedocument.wordprocessingml.document";
 static final Uri SOURCE=Uri.parse("content://qa.officeshell.labqa.junit.fixture/office-rich.docx");
 static final Uri FAILURE=Uri.parse("content://qa.officeshell.labqa.junit.fixture/missing.docx");
 public boolean onCreate(){return true;} public String getType(Uri u){return MIME;}
 static File originalFile(Context c){return new File(c.getFilesDir(),"immutable-original.docx");}
 private static final Object ORIGINAL_LOCK=new Object();
 private static final String ATTEMPTED="synthetic-original-materialization-attempted";
 static File existingOriginal(Context c)throws IOException{
  File f=originalFile(c);
  if(!c.getSharedPreferences("qa",0).getBoolean(ATTEMPTED,false)||!f.isFile()||java.nio.file.Files.isSymbolicLink(f.toPath())||f.length()<=0||f.length()>4*1024*1024)throw new IOException("Existing synthetic original unavailable");
  return f;
 }
 /** Only the explicit original helper launch may materialize once. Reads never recreate. */
 static File prepareOriginal(Context c)throws IOException{
  synchronized(ORIGINAL_LOCK){
   File f=originalFile(c);SharedPreferences p=c.getSharedPreferences("qa",0);
   if(p.getBoolean(ATTEMPTED,false))return existingOriginal(c);
   if(f.exists()||!p.edit().putBoolean(ATTEMPTED,true).commit())throw new IOException("Synthetic original creation refused");
   // A missing file after this durable first attempt is an integrity failure, not a cue to recreate.
   byte[] bundled;try(InputStream in=c.getAssets().open("office-rich.docx")){bundled=DocxIndependent.read(in,4*1024*1024);}
   if(bundled.length==0||!f.createNewFile())throw new IOException("Synthetic original creation failed");
   try(FileOutputStream o=new FileOutputStream(f)){o.write(bundled);o.getFD().sync();}
   return existingOriginal(c);
  }
 }
 private File file()throws IOException{return existingOriginal(getContext());}
 public Cursor query(Uri u,String[] p,String s,String[] a,String sort){String[] cols=p==null?new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE}:p;MatrixCursor c=new MatrixCursor(cols);Object[] row=new Object[cols.length];for(int i=0;i<cols.length;i++){if(cols[i].equals(OpenableColumns.DISPLAY_NAME))row[i]=u.getLastPathSegment();if(cols[i].equals(OpenableColumns.SIZE)&&SOURCE.equals(u))try{row[i]=file().length();}catch(IOException e){row[i]=null;}}c.addRow(row);return c;}
 public ParcelFileDescriptor openFile(Uri u,String mode)throws FileNotFoundException{if(!"r".equals(mode)||!SOURCE.equals(u))throw new FileNotFoundException("Synthetic read-only or missing fixture");try{return ParcelFileDescriptor.open(file(),ParcelFileDescriptor.MODE_READ_ONLY);}catch(IOException e){throw new FileNotFoundException("Synthetic original unavailable");}}
 public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
}
