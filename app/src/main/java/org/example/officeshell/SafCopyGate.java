package org.example.officeshell;

import java.io.*;
import java.net.URI;
import java.net.URISyntaxException;

/** Bounded, synchronous Save Copy protocol. Caller supplies already policy-validated staged bytes. */
public final class SafCopyGate {
    public static final int MAX_BYTES=16*1024*1024;
    public enum Status { VERIFIED, REFUSED, WRITE_FAILED, NOT_VERIFIED, PERMISSION_LOST }
    public enum Phase { PRECHECK, WRITE, READBACK, COMPLETE }
    public enum Reason { NONE, INVALID_URI, ORIGINAL, LIMIT, GRANT, IO, NULL_STREAM, SHORT, EXTRA, DIFFERENT, STALLED }
    public static final class Result {
        public final Status status;
        public final Phase phase;
        public final Reason reason;
        /** Once provider write-open was attempted, a partial destination cannot be ruled out. */
        public final boolean destinationMayBePartial;
        private Result(Status status, Phase phase, Reason reason, boolean partial) {
            this.status=status;this.phase=phase;this.reason=reason;destinationMayBePartial=partial;
        }
    }
    public interface Access {
        boolean canRead();
        boolean canWrite();
        OutputStream openWrite() throws IOException;
        InputStream openRead() throws IOException;
    }
    private SafCopyGate() {}
    private static Result result(Status s, Phase p, Reason r, boolean partial){return new Result(s,p,r,partial);}
    public static boolean contentUri(String value) {
        if(value==null)return false;
        try{
            URI u=new URI(value);
            return "content".equals(u.getScheme())&&u.getRawAuthority()!=null&&!u.getRawAuthority().isEmpty()
                    &&u.getRawUserInfo()==null&&u.getRawFragment()==null;
        }catch(URISyntaxException e){return false;}
    }
    /** sameDocument adds conservative provider-document alias check; no provider content accessed here. */
    public static Result copy(String source,String destination,boolean sameDocument,byte[] staged,Access access){
        if(!contentUri(destination))return result(Status.REFUSED,Phase.PRECHECK,Reason.INVALID_URI,false);
        if(sameDocument||(source!=null&&!source.isEmpty()&&source.equals(destination)))return result(Status.REFUSED,Phase.PRECHECK,Reason.ORIGINAL,false);
        if(staged==null||staged.length>MAX_BYTES)return result(Status.REFUSED,Phase.PRECHECK,Reason.LIMIT,false);
        try{
            if(!access.canWrite()||!access.canRead())return result(Status.PERMISSION_LOST,Phase.PRECHECK,Reason.GRANT,false);
        }catch(SecurityException denied){return result(Status.PERMISSION_LOST,Phase.PRECHECK,Reason.GRANT,false);}
        catch(RuntimeException providerFailure){return result(Status.WRITE_FAILED,Phase.PRECHECK,Reason.IO,false);}
        try{
            OutputStream stream=access.openWrite();
            if(stream==null)return result(Status.WRITE_FAILED,Phase.WRITE,Reason.NULL_STREAM,true);
            try(OutputStream out=stream){out.write(staged);out.flush();}
        }catch(SecurityException denied){return result(Status.PERMISSION_LOST,Phase.WRITE,Reason.GRANT,true);}
        catch(IOException|RuntimeException failure){
            return denied(access,true)?result(Status.PERMISSION_LOST,Phase.WRITE,Reason.GRANT,true):
                    result(Status.WRITE_FAILED,Phase.WRITE,Reason.IO,true);
        }
        try{
            if(!access.canRead())return result(Status.PERMISSION_LOST,Phase.READBACK,Reason.GRANT,true);
            InputStream stream=access.openRead();
            if(stream==null)return result(Status.NOT_VERIFIED,Phase.READBACK,Reason.NULL_STREAM,true);
            try(InputStream in=stream){
                byte[] buffer=new byte[8192];int offset=0;
                while(offset<staged.length){
                    int n=in.read(buffer,0,Math.min(buffer.length,staged.length-offset));
                    if(n<0)return result(Status.NOT_VERIFIED,Phase.READBACK,Reason.SHORT,true);
                    if(n==0||n>Math.min(buffer.length,staged.length-offset))return result(Status.NOT_VERIFIED,Phase.READBACK,Reason.STALLED,true);
                    for(int i=0;i<n;i++)if(buffer[i]!=staged[offset+i])return result(Status.NOT_VERIFIED,Phase.READBACK,Reason.DIFFERENT,true);
                    offset+=n;
                }
                if(in.read()!=-1)return result(Status.NOT_VERIFIED,Phase.READBACK,Reason.EXTRA,true);
            }
            return result(Status.VERIFIED,Phase.COMPLETE,Reason.NONE,false);
        }catch(SecurityException denied){return result(Status.PERMISSION_LOST,Phase.READBACK,Reason.GRANT,true);}
        catch(IOException|RuntimeException failure){
            return denied(access,false)?result(Status.PERMISSION_LOST,Phase.READBACK,Reason.GRANT,true):
                    result(Status.NOT_VERIFIED,Phase.READBACK,Reason.IO,true);
        }
    }
    // A provider may represent a race/revocation as FileNotFoundException. Recheck exact
    // relevant grant; if still granted (or check itself fails), do not label it permission loss.
    private static boolean denied(Access access,boolean write){
        try{return write?!access.canWrite():!access.canRead();}
        catch(SecurityException e){return true;}catch(RuntimeException unavailable){return false;}
    }
    public static String failureMessage(Result r,boolean epub){
        if(r.status==Status.VERIFIED)throw new IllegalArgumentException("Expected unverified result");
        if(r.status==Status.REFUSED){
            if(r.reason==Reason.ORIGINAL)return "Choose a new file, not the original source.";
            if(r.reason==Reason.LIMIT)return "Save copy exceeds the supported size limit. Original unchanged; working copy retained.";
            return "Invalid save destination; choose a local document provider.";
        }
        String detail=r.status==Status.PERMISSION_LOST?"Document permission denied or lost; choose a new destination":
                r.status==Status.WRITE_FAILED?"Destination write failed":
                "Destination readback did not match or could not be completed";
        return "Save not verified: "+detail+". "+
                (r.destinationMayBePartial?"Destination may be partial; ":"No write attempted; ")+
                (epub?"private stage retained for retry until close.":"Original unchanged; working copy retained.");
    }
}
