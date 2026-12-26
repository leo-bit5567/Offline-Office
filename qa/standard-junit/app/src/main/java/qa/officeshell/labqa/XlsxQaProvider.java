package qa.officeshell.labqa;

import android.content.Context;
import android.database.*;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.provider.DocumentsProvider;
import java.io.*;
import java.util.*;
import static android.provider.DocumentsContract.Document.*;

/** Synthetic exact read-only XLSX original and exclusively new writable XLSX SAF copies. */
public final class XlsxQaProvider extends DocumentsProvider {
    static final String AUTH="qa.officeshell.labqa.junit.xlsx",ROOT="xlsx-qa";
    static final String TITLE="QA synthetic XLSX";
    static final String MIME="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    static final String ORIGINAL="complex.xlsx";
    private static final Object LOCK=new Object();
    private static final String ATTEMPTED="qa-xlsx-original-attempted";
    private static final String[] ROOT_COLS={"root_id","flags","title","document_id","mime_types","available_bytes"};
    private static final String[] DOC_COLS={COLUMN_DOCUMENT_ID,COLUMN_DISPLAY_NAME,COLUMN_MIME_TYPE,COLUMN_FLAGS,COLUMN_SIZE,COLUMN_LAST_MODIFIED};
    @Override public boolean onCreate(){return true;}
    static boolean source(String id){return ORIGINAL.equals(id);}
    static boolean output(String id){return id!=null&&id.matches("xlsx-[0-9a-f]{32}\\.xlsx");}
    static String mime(String id){
        if(!source(id)&&!output(id))throw new IllegalArgumentException("Invalid synthetic file ID");
        return MIME;
    }
    static Uri uri(String id){mime(id);return DocumentsContract.buildDocumentUri(AUTH,id);}
    static File dir(Context c){File d=new File(c.getFilesDir(),"qa-xlsx-outputs");if(java.nio.file.Files.isSymbolicLink(d.toPath())||(!d.isDirectory()&&!d.mkdirs()))throw new IllegalStateException("Output root unavailable");return d;}
    static File data(Context c,String id){if(!output(id))throw new IllegalArgumentException("Unknown output");File f=new File(dir(c),id);if(java.nio.file.Files.isSymbolicLink(f.toPath()))throw new IllegalArgumentException("Synthetic output symlink refused");return f;}
    static String label(Context c,String id){if(source(id))return id;data(c,id);return c.getSharedPreferences("qa-xlsx-names",0).getString(id,id);}
    static ArrayList<String> ids(Context c){
        ArrayList<String> ids=new ArrayList<>();File[] fs=dir(c).listFiles();if(fs==null||fs.length>16)throw new IllegalStateException("Synthetic inventory refused");for(File f:fs){if(!f.isFile()||java.nio.file.Files.isSymbolicLink(f.toPath())||!output(f.getName()))throw new IllegalStateException("Unexpected synthetic output");ids.add(f.getName());}Collections.sort(ids);return ids;
    }
    private static File originalPath(Context c,String id){if(!source(id))throw new IllegalArgumentException("Unknown synthetic source");return new File(new File(c.getFilesDir(),"qa-xlsx-immutable"),id);}
    private static byte[] read(File f)throws IOException{if(!f.isFile()||java.nio.file.Files.isSymbolicLink(f.toPath())||f.length()<=0||f.length()>XlsxIndependent.CAP)throw new IOException("Synthetic file unavailable");try(InputStream in=new FileInputStream(f)){return XlsxIndependent.read(in,XlsxIndependent.CAP);}}
    private static void verify(String id,byte[] content)throws IOException{try{if(!ORIGINAL.equals(id)||!XlsxIndependent.SOURCE_SHA.equals(XlsxIndependent.sha(content)))throw new IOException("Synthetic fixture identity mismatch");}catch(IOException e){throw e;}catch(Exception e){throw new IOException("Synthetic digest unavailable");}}
    static File original(Context c,String id)throws IOException{
        File f=originalPath(c,id);if(!c.getSharedPreferences(ATTEMPTED,0).getBoolean(id,false)||java.nio.file.Files.isSymbolicLink(f.getParentFile().toPath()))throw new IOException("Synthetic source not prepared");verify(id,read(f));return f;
    }
    static void prepareOriginal(Context c)throws IOException{
        synchronized(LOCK){String id=ORIGINAL;File f=originalPath(c,id);android.content.SharedPreferences prefs=c.getSharedPreferences(ATTEMPTED,0);
            if(prefs.getBoolean(id,false)){original(c,id);c.getContentResolver().notifyChange(DocumentsContract.buildRootsUri(AUTH),null);return;}
            File root=f.getParentFile();if((!root.isDirectory()&&!root.mkdirs())||java.nio.file.Files.isSymbolicLink(root.toPath())||f.exists())throw new IOException("Synthetic source creation refused");
            byte[] bundled;try(InputStream in=c.getAssets().open("xlsx-fixtures/"+id)){bundled=XlsxIndependent.read(in,XlsxIndependent.CAP);}verify(id,bundled);
            if(!prefs.edit().putBoolean(id,true).commit()||!f.createNewFile())throw new IOException("Synthetic source stage failed");
            try(FileOutputStream o=new FileOutputStream(f)){o.write(bundled);o.getFD().sync();}original(c,id);c.getContentResolver().notifyChange(DocumentsContract.buildRootsUri(AUTH),null);
        }
    }
    static File existingOutput(Context c,String id)throws IOException{File f=data(c,id);read(f);return f;}
    private static MatrixCursor cursor(String[] p,String[] d){return new MatrixCursor(p==null?d:p);}
    private static void row(MatrixCursor c,Map<String,Object> fields){
        Object[] values=new Object[c.getColumnCount()];String[] p=c.getColumnNames();for(int i=0;i<p.length;i++)values[i]=fields.get(p[i]);c.addRow(values);
    }
    @Override public Cursor queryRoots(String[] p){
        MatrixCursor c=cursor(p,ROOT_COLS);if(!getContext().getSharedPreferences(ATTEMPTED,0).getBoolean(ORIGINAL,false))return c;try{original(getContext(),ORIGINAL);}catch(IOException unavailable){return c;}Map<String,Object> v=new HashMap<>();
        v.put("root_id",ROOT);v.put("flags",DocumentsContract.Root.FLAG_SUPPORTS_CREATE|DocumentsContract.Root.FLAG_LOCAL_ONLY|DocumentsContract.Root.FLAG_SUPPORTS_IS_CHILD);
        v.put("title",TITLE);v.put("document_id",ROOT);v.put("mime_types",MIME);v.put("available_bytes",32L*1024*1024);row(c,v);return c;
    }
    private void doc(MatrixCursor c,String id)throws FileNotFoundException{
        boolean root=ROOT.equals(id);File f;
        try{f=root?dir(getContext()):source(id)?original(getContext(),id):data(getContext(),id);}
        catch(IOException e){throw new FileNotFoundException("Synthetic source unavailable");}
        if(!root&&!f.isFile())throw new FileNotFoundException("Missing synthetic document");
        Map<String,Object> v=new HashMap<>();v.put(COLUMN_DOCUMENT_ID,id);v.put(COLUMN_DISPLAY_NAME,root?TITLE:label(getContext(),id));
        v.put(COLUMN_MIME_TYPE,root?MIME_TYPE_DIR:mime(id));v.put(COLUMN_FLAGS,root?FLAG_DIR_SUPPORTS_CREATE:source(id)?0:FLAG_SUPPORTS_WRITE|FLAG_SUPPORTS_DELETE);
        v.put(COLUMN_SIZE,root?null:f.length());v.put(COLUMN_LAST_MODIFIED,f.lastModified());row(c,v);
    }
    @Override public Cursor queryDocument(String id,String[] p)throws FileNotFoundException{MatrixCursor c=cursor(p,DOC_COLS);doc(c,id);return c;}
    @Override public Cursor queryChildDocuments(String parent,String[] p,String sort)throws FileNotFoundException{
        if(!ROOT.equals(parent))throw new FileNotFoundException("Unknown root");MatrixCursor c=cursor(p,DOC_COLS);
        if(getContext().getSharedPreferences(ATTEMPTED,0).getBoolean(ORIGINAL,false))doc(c,ORIGINAL);for(String id:ids(getContext()))doc(c,id);return c;
    }
    @Override public boolean isChildDocument(String parent,String child){return ROOT.equals(parent)&&(source(child)||output(child)&&data(getContext(),child).isFile());}
    @Override public String createDocument(String parent,String type,String name)throws FileNotFoundException{
        String suffix=MIME.equals(type)?".xlsx":null;
        if(!ROOT.equals(parent)||suffix==null||name==null||!name.matches("qa-xlsx-[0-9a-f]{8}\\.xlsx"))throw new FileNotFoundException("Unsupported synthetic name");
        String id="xlsx-"+UUID.randomUUID().toString().replace("-","")+suffix;
        try{if(!data(getContext(),id).createNewFile())throw new IOException();
            if(!getContext().getSharedPreferences("qa-xlsx-names",0).edit().putString(id,name).commit())throw new IOException("Synthetic name metadata refused");
            getContext().getContentResolver().notifyChange(DocumentsContract.buildChildDocumentsUri(AUTH,ROOT),null);
            return id;
        }catch(IOException e){throw new FileNotFoundException("Synthetic output create failed");}
    }
    @Override public ParcelFileDescriptor openDocument(String id,String mode,CancellationSignal signal)throws FileNotFoundException{
        if(source(id)){
            if(!"r".equals(mode))throw new FileNotFoundException("Original fixture read-only");
            try{return ParcelFileDescriptor.open(original(getContext(),id),ParcelFileDescriptor.MODE_READ_ONLY);}
            catch(IOException e){throw new FileNotFoundException("Synthetic source unavailable");}
        }
        File f=data(getContext(),id);if(!f.isFile())throw new FileNotFoundException("Output missing");
        return ParcelFileDescriptor.open(f,ParcelFileDescriptor.parseMode(mode));
    }
    @Override public void deleteDocument(String id)throws FileNotFoundException{
        if(!output(id)||!data(getContext(),id).delete())throw new FileNotFoundException("Refuse to delete original/missing output");
        getContext().getContentResolver().notifyChange(DocumentsContract.buildChildDocumentsUri(AUTH,ROOT),null);
    }
}
