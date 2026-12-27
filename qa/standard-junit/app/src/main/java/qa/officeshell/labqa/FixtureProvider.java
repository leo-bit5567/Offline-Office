package qa.officeshell.labqa;
import android.content.*;import android.database.*;import android.net.Uri;import android.os.ParcelFileDescriptor;import android.provider.OpenableColumns;import java.io.*;
public final class FixtureProvider extends ContentProvider {
 static final String MIME="application/vnd.openxmlformats-officedocument.wordprocessingml.document";
 static final Uri SOURCE=Uri.parse("content://qa.officeshell.labqa.junit.fixture/office-rich.docx");
 static final Uri FAILURE=Uri.parse("content://qa.officeshell.labqa.junit.fixture/missing.docx");
 public boolean onCreate(){return true;} public String getType(Uri u){return MIME;}
 static File original(Context c)throws IOException{File f=new File(c.getFilesDir(),"immutable-original.docx");if(!f.exists())try(InputStream in=c.getAssets().open("office-rich.docx");FileOutputStream o=new FileOutputStream(f)){byte[] buffer=new byte[8192];for(int n;(n=in.read(buffer))!=-1;)o.write(buffer,0,n);o.getFD().sync();}return f;}
 private File file()throws IOException{return original(getContext());}
 public Cursor query(Uri u,String[] p,String s,String[] a,String sort){String[] cols=p==null?new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE}:p;MatrixCursor c=new MatrixCursor(cols);Object[] row=new Object[cols.length];for(int i=0;i<cols.length;i++){if(cols[i].equals(OpenableColumns.DISPLAY_NAME))row[i]=u.getLastPathSegment();if(cols[i].equals(OpenableColumns.SIZE))try{row[i]=file().length();}catch(IOException e){row[i]=null;}}c.addRow(row);return c;}
 public ParcelFileDescriptor openFile(Uri u,String mode)throws FileNotFoundException{if(!"r".equals(mode)||!SOURCE.equals(u))throw new FileNotFoundException("Synthetic read-only or missing fixture");try{return ParcelFileDescriptor.open(file(),ParcelFileDescriptor.MODE_READ_ONLY);}catch(IOException e){throw new FileNotFoundException(e.toString());}}
 public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
}
