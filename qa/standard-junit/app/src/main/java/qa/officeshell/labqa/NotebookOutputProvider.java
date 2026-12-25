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

/** Separate synthetic notebook SAF root; not an app path or existing DOCX provider modification. */
public final class NotebookOutputProvider extends DocumentsProvider {
    static final String AUTH="qa.officeshell.labqa.junit.notebooks", ROOT="qa-notebooks";
    static final String TITLE="QA synthetic notebooks",MIME="application/vnd.offlineoffice.notebook";
    static final String[] ROOT_COLS={"root_id","flags","title","document_id","mime_types","available_bytes"};
    static final String[] DOC_COLS={COLUMN_DOCUMENT_ID,COLUMN_DISPLAY_NAME,COLUMN_MIME_TYPE,COLUMN_FLAGS,COLUMN_SIZE,COLUMN_LAST_MODIFIED};
    @Override public boolean onCreate(){return true;}
    static File dir(Context c){File d=new File(c.getFilesDir(),"qa-notebook-outputs");if(java.nio.file.Files.isSymbolicLink(d.toPath())||(!d.isDirectory()&&!d.mkdirs()))throw new IllegalStateException("Notebook fixture root unavailable");return d;}
    static File data(Context c,String id){if(id==null||!id.matches("nb-[0-9a-f]{32}\\.onb"))throw new IllegalArgumentException("Invalid notebook output");File f=new File(dir(c),id);if(java.nio.file.Files.isSymbolicLink(f.toPath()))throw new IllegalArgumentException("Synthetic output symlink refused");return f;}
    static String label(Context c,String id){data(c,id);return c.getSharedPreferences("qa-notebook-names",0).getString(id,id);}
    static ArrayList<String> ids(Context c){
        ArrayList<String> out=new ArrayList<>();File[] fs=dir(c).listFiles();
        if(fs!=null)for(File f:fs)if(f.isFile()&&f.getName().matches("nb-[0-9a-f]{32}\\.onb"))out.add(f.getName());
        Collections.sort(out);return out;
    }
    private static MatrixCursor cursor(String[] requested,String[] columns){return new MatrixCursor(requested==null?columns:requested);}
    private static void row(MatrixCursor c,Map<String,Object> fields){
        Object[] values=new Object[c.getColumnCount()];String[] columns=c.getColumnNames();
        for(int i=0;i<columns.length;i++)values[i]=fields.get(columns[i]);c.addRow(values);
    }
    @Override public Cursor queryRoots(String[] p){
        MatrixCursor c=cursor(p,ROOT_COLS);Map<String,Object> f=new HashMap<>();
        f.put("root_id",ROOT);f.put("flags",DocumentsContract.Root.FLAG_SUPPORTS_CREATE|DocumentsContract.Root.FLAG_LOCAL_ONLY|DocumentsContract.Root.FLAG_SUPPORTS_IS_CHILD);
        f.put("title",TITLE);f.put("document_id",ROOT);f.put("mime_types",MIME);f.put("available_bytes",16L*1024*1024);row(c,f);return c;
    }
    private void doc(MatrixCursor c,String id)throws FileNotFoundException{
        boolean root=ROOT.equals(id);File data=root?dir(getContext()):data(getContext(),id);
        if(!root&&!data.isFile())throw new FileNotFoundException("Missing notebook");
        Map<String,Object> f=new HashMap<>();f.put(COLUMN_DOCUMENT_ID,id);f.put(COLUMN_DISPLAY_NAME,root?TITLE:label(getContext(),id));
        f.put(COLUMN_MIME_TYPE,root?MIME_TYPE_DIR:MIME);f.put(COLUMN_FLAGS,root?FLAG_DIR_SUPPORTS_CREATE:FLAG_SUPPORTS_WRITE|FLAG_SUPPORTS_DELETE);
        f.put(COLUMN_SIZE,root?null:data.length());f.put(COLUMN_LAST_MODIFIED,data.lastModified());row(c,f);
    }
    @Override public Cursor queryDocument(String id,String[] p)throws FileNotFoundException{MatrixCursor c=cursor(p,DOC_COLS);doc(c,id);return c;}
    @Override public Cursor queryChildDocuments(String parent,String[] p,String sort)throws FileNotFoundException{
        if(!ROOT.equals(parent))throw new FileNotFoundException("Unknown notebook root");
        MatrixCursor c=cursor(p,DOC_COLS);for(String id:ids(getContext()))doc(c,id);return c;
    }
    @Override public boolean isChildDocument(String parent,String child){return ROOT.equals(parent)&&child!=null&&child.matches("nb-[0-9a-f]{32}\\.onb")&&data(getContext(),child).isFile();}
    @Override public String createDocument(String parent,String mime,String name)throws FileNotFoundException{
        if(!ROOT.equals(parent)||!MIME.equals(mime)||name==null||name.length()>200||!name.endsWith(".onb")||name.contains("/")||name.contains("\\"))throw new FileNotFoundException("Unsupported synthetic notebook name");
        String id="nb-"+UUID.randomUUID().toString().replace("-","")+".onb";
        try{if(!data(getContext(),id).createNewFile())throw new IOException();
            if(!getContext().getSharedPreferences("qa-notebook-names",0).edit().putString(id,name).commit())throw new IOException("Synthetic name metadata refused");
            getContext().getContentResolver().notifyChange(DocumentsContract.buildChildDocumentsUri(AUTH,ROOT),null);
            return id;
        }catch(IOException e){throw new FileNotFoundException("Notebook output create failed");}
    }
    @Override public ParcelFileDescriptor openDocument(String id,String mode,CancellationSignal signal)throws FileNotFoundException{
        File f=data(getContext(),id);if(!f.isFile())throw new FileNotFoundException("Missing notebook output");
        return ParcelFileDescriptor.open(f,ParcelFileDescriptor.parseMode(mode));
    }
    @Override public void deleteDocument(String id)throws FileNotFoundException{
        if(!data(getContext(),id).delete())throw new FileNotFoundException("Notebook output delete failed");
        getContext().getContentResolver().notifyChange(DocumentsContract.buildChildDocumentsUri(AUTH,ROOT),null);
    }
}
