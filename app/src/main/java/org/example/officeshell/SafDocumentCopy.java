package org.example.officeshell;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Process;
import android.provider.DocumentsContract;
import java.io.*;
import java.util.Objects;

/** Android permissions and resolver adapter; exact URI grants, no network or destructive cleanup. */
public final class SafDocumentCopy {
    private SafDocumentCopy(){}
    public static SafCopyGate.Result write(Context context,Uri source,Uri destination,byte[] staged){
        String original=source==null?"":source.toString();
        String target=destination==null?null:destination.toString();
        boolean same=sameDocument(source,destination);
        return SafCopyGate.copy(original,target,same,staged,new SafCopyGate.Access(){
            private boolean granted(int flag){
                return destination!=null&&context.checkUriPermission(destination,Process.myPid(),Process.myUid(),flag)==PackageManager.PERMISSION_GRANTED;
            }
            public boolean canRead(){return granted(Intent.FLAG_GRANT_READ_URI_PERMISSION);}
            public boolean canWrite(){return granted(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);}
            public OutputStream openWrite()throws IOException{return context.getContentResolver().openOutputStream(destination,"wt");}
            public InputStream openRead()throws IOException{return context.getContentResolver().openInputStream(destination);}
        });
    }
    static boolean sameDocument(Uri source,Uri destination){
        if(source==null||destination==null||source.equals(Uri.EMPTY))return false;
        if(source.equals(destination))return true;
        if(!"content".equals(source.getScheme())||!"content".equals(destination.getScheme())
                ||!Objects.equals(source.getAuthority(),destination.getAuthority()))return false;
        // Refuse equivalent provider paths even if the spelling or query differs.
        if(Objects.equals(source.getPath(),destination.getPath()))return true;
        // DocumentsContract extracts stable IDs from both direct and tree document paths;
        // unrelated providers can alias data under different IDs, which cannot be proven safe.
        try{return DocumentsContract.getDocumentId(source).equals(DocumentsContract.getDocumentId(destination));}
        catch(IllegalArgumentException notDocument){return false;}
    }
}
