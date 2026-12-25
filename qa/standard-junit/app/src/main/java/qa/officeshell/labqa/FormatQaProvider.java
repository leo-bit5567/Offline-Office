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

/** Synthetic read-only named original assets and exclusively new writable EPUB/PDF SAF copies. */
public final class FormatQaProvider extends DocumentsProvider {
    static final String AUTH="qa.officeshell.labqa.junit.formats",ROOT="format-qa";
    static final String TITLE="QA synthetic EPUB and PDF";
    static final String EPUB="application/epub+zip",PDF="application/pdf";
    private static final Set<String> SOURCES=new HashSet<>(Arrays.asList(
            "book.epub","epub2.epub","drm.epub","edit-supported.pdf","read-only-rotated.pdf","fake.pdf"));
    static final Map<String,String> SHA=Map.of(
      "book.epub","97ec7ffff15c83367acadcf4f371549d82958830108a8d7319c1a6b04070cf12",
      "epub2.epub","5ae4d788db9178f2074b7ae29b7cea05a3f407cd38dfa6443e17d52571b2386b",
      "drm.epub","58d796ad5031a76b33e0284798438c56ca4a1b2d888f604227cefaa8ba23e490",
      "edit-supported.pdf","efb5ff55623c612545e2f2d9d12fda497d8bc4ed2ab3de69656e03a03528cb16",
      "read-only-rotated.pdf","a9b613c094b1ff29b2865902b177026427279b35571f0680dc68cfcd7aef9dac",
      "fake.pdf","ada39e198106d24a398bac257c87975025c95820427d7196494c5fb34fca501a");
    private static final Object LOCK=new Object();
    private static final String ATTEMPTED="qa-format-original-attempted";
    private static final String[] ROOT_COLS={"root_id","flags","title","document_id","mime_types","available_bytes"};
    private static final String[] DOC_COLS={COLUMN_DOCUMENT_ID,COLUMN_DISPLAY_NAME,COLUMN_MIME_TYPE,COLUMN_FLAGS,COLUMN_SIZE,COLUMN_LAST_MODIFIED};
    @Override public boolean onCreate(){return true;}
    static boolean source(String id){return SOURCES.contains(id);}
    static boolean output(String id){return id!=null&&id.matches("format-[0-9a-f]{32}\\.(epub|pdf)");}
    static String mime(String id){
        if(!source(id)&&!output(id))throw new IllegalArgumentException("Invalid synthetic file ID");
        return id.endsWith(".epub")?EPUB:PDF;
    }
    static Uri uri(String id){mime(id);return DocumentsContract.buildDocumentUri(AUTH,id);}
    static File dir(Context c){File d=new File(c.getFilesDir(),"qa-format-outputs");if(java.nio.file.Files.isSymbolicLink(d.toPath())||(!d.isDirectory()&&!d.mkdirs()))throw new IllegalStateException("Output root unavailable");return d;}
    static File data(Context c,String id){if(!output(id))throw new IllegalArgumentException("Unknown output");File f=new File(dir(c),id);if(java.nio.file.Files.isSymbolicLink(f.toPath()))throw new IllegalArgumentException("Synthetic output symlink refused");return f;}
    static String label(Context c,String id){if(source(id))return id;data(c,id);return c.getSharedPreferences("qa-format-names",0).getString(id,id);}
    static ArrayList<String> ids(Context c){
        ArrayList<String> ids=new ArrayList<>();File[] fs=dir(c).listFiles();if(fs!=null)for(File f:fs)if(f.isFile()&&output(f.getName()))ids.add(f.getName());Collections.sort(ids);return ids;
    }
    private static File originalPath(Context c,String id){if(!source(id))throw new IllegalArgumentException("Unknown synthetic source");return new File(new File(c.getFilesDir(),"qa-format-immutable"),id);}
    private static byte[] read(File f)throws IOException{if(!f.isFile()||java.nio.file.Files.isSymbolicLink(f.toPath())||f.length()<=0||f.length()>16*1024*1024)throw new IOException("Synthetic file unavailable");try(InputStream in=new FileInputStream(f)){return FormatIndependent.read(in,16*1024*1024);}}
    private static void verify(String id,byte[] content)throws IOException{try{if(!SHA.get(id).equals(DocxSmokeTest.sha(content)))throw new IOException("Synthetic fixture identity mismatch");}catch(IOException e){throw e;}catch(Exception e){throw new IOException("Synthetic digest unavailable");}}
    static File original(Context c,String id)throws IOException{
        File f=originalPath(c,id);if(!c.getSharedPreferences(ATTEMPTED,0).getBoolean(id,false)||java.nio.file.Files.isSymbolicLink(f.getParentFile().toPath()))throw new IOException("Synthetic source not prepared");verify(id,read(f));return f;
    }
    static void prepareAll(Context c)throws IOException{
        synchronized(LOCK){for(String id:SOURCES){File f=originalPath(c,id);android.content.SharedPreferences prefs=c.getSharedPreferences(ATTEMPTED,0);
            if(prefs.getBoolean(id,false)){original(c,id);continue;}
            File root=f.getParentFile();if((!root.isDirectory()&&!root.mkdirs())||java.nio.file.Files.isSymbolicLink(root.toPath())||f.exists())throw new IOException("Synthetic source creation refused");
            byte[] bundled;try(InputStream in=c.getAssets().open("format-fixtures/"+id)){bundled=FormatIndependent.read(in,16*1024*1024);}verify(id,bundled);
            if(!prefs.edit().putBoolean(id,true).commit()||!f.createNewFile())throw new IOException("Synthetic source stage failed");
            try(FileOutputStream o=new FileOutputStream(f)){o.write(bundled);o.getFD().sync();}original(c,id);
        }}
    }
    static File existingOutput(Context c,String id)throws IOException{File f=data(c,id);read(f);return f;}
    private static MatrixCursor cursor(String[] p,String[] d){return new MatrixCursor(p==null?d:p);}
    private static void row(MatrixCursor c,Map<String,Object> fields){
        Object[] values=new Object[c.getColumnCount()];String[] p=c.getColumnNames();for(int i=0;i<p.length;i++)values[i]=fields.get(p[i]);c.addRow(values);
    }
    @Override public Cursor queryRoots(String[] p){
        MatrixCursor c=cursor(p,ROOT_COLS);Map<String,Object> v=new HashMap<>();
        v.put("root_id",ROOT);v.put("flags",DocumentsContract.Root.FLAG_SUPPORTS_CREATE|DocumentsContract.Root.FLAG_LOCAL_ONLY|DocumentsContract.Root.FLAG_SUPPORTS_IS_CHILD);
        v.put("title",TITLE);v.put("document_id",ROOT);v.put("mime_types",EPUB+"\n"+PDF);v.put("available_bytes",32L*1024*1024);row(c,v);return c;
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
        ArrayList<String> inputs=new ArrayList<>(SOURCES);Collections.sort(inputs);for(String id:inputs)doc(c,id);for(String id:ids(getContext()))doc(c,id);return c;
    }
    @Override public boolean isChildDocument(String parent,String child){return ROOT.equals(parent)&&(source(child)||output(child)&&data(getContext(),child).isFile());}
    @Override public String createDocument(String parent,String type,String name)throws FileNotFoundException{
        String suffix=EPUB.equals(type)?".epub":PDF.equals(type)?".pdf":null;
        if(!ROOT.equals(parent)||suffix==null||name==null||!name.endsWith(suffix)||name.length()>200||name.contains("/")||name.contains("\\"))throw new FileNotFoundException("Unsupported synthetic name");
        String id="format-"+UUID.randomUUID().toString().replace("-","")+suffix;
        try{if(!data(getContext(),id).createNewFile())throw new IOException();
            if(!getContext().getSharedPreferences("qa-format-names",0).edit().putString(id,name).commit())throw new IOException("Synthetic name metadata refused");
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
