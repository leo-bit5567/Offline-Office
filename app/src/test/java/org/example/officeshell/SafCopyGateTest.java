package org.example.officeshell;
import java.io.*;

import org.junit.Test;
import static org.junit.Assert.*;
import static org.example.officeshell.SafCopyGate.*;

public final class SafCopyGateTest {
    static final String ORIGINAL="content://fixture.provider/document/original", DEST="content://fixture.provider/document/new";
    static final byte[] STAGE={1,2,3,4,5,6};
    static class Fake implements Access {
        boolean r=true,w=true,failOpen,failRead,partialWrite,revokeOnOpen,revokeOnRead,failClose,securityOpen,stall;
        int reads,writes;byte[] mismatch,output;
        public boolean canRead(){return r;}
        public boolean canWrite(){return w;}
        public OutputStream openWrite()throws IOException {
            writes++;
            if(securityOpen)throw new SecurityException();
            if(revokeOnOpen){w=false;throw new FileNotFoundException();}
            if(failOpen)throw new FileNotFoundException();
            ByteArrayOutputStream data=new ByteArrayOutputStream();
            return new FilterOutputStream(data){
                @Override public void write(byte[] b,int off,int len)throws IOException{
                    if(partialWrite){out.write(b,off,2);throw new IOException();}
                    out.write(b,off,len);
                }
                @Override public void close()throws IOException{output=data.toByteArray();if(failClose)throw new IOException();super.close();}
            };
        }
        public InputStream openRead()throws IOException{
            reads++;
            if(revokeOnRead){r=false;throw new FileNotFoundException();}
            if(failRead)throw new FileNotFoundException();
            if(stall)return new InputStream(){public int read(){return 0;}public int read(byte[] b,int o,int l){return 0;}};
            return new ByteArrayInputStream(mismatch!=null?mismatch:output);
        }
    }
    Result run(Fake f){return copy(ORIGINAL,DEST,false,STAGE,f);}
    @Test public void exactSuccessAndEmptyText(){Fake f=new Fake();Result r=run(f);assertEquals(Status.VERIFIED,r.status);assertFalse(r.destinationMayBePartial);assertArrayEquals(STAGE,f.output);assertEquals(1,f.reads);Fake g=new Fake();assertEquals(Status.VERIFIED,copy("",DEST,false,new byte[0],g).status);}
    @Test public void sameSourceAliasAndUnsafeUriBeforeAnyWrite(){
        for(String target:new String[]{ORIGINAL,"file:///tmp/no","https://example.invalid/x","content://","content://user@provider/doc","content://provider/doc#fragment"}){
            Fake f=new Fake();Result r=copy(ORIGINAL,target,false,STAGE,f);assertEquals(Status.REFUSED,r.status);assertEquals(0,f.writes);assertFalse(r.destinationMayBePartial);
        }
        Fake f=new Fake();assertEquals(Reason.ORIGINAL,copy(ORIGINAL,DEST,true,STAGE,f).reason);assertEquals(0,f.writes);
    }
    @Test public void deniedReadOrWriteBeforeProviderOpen(){for(boolean read:new boolean[]{false,true}){Fake f=new Fake();f.r=read;f.w=!read;Result r=run(f);assertEquals(Status.PERMISSION_LOST,r.status);assertEquals(Phase.PRECHECK,r.phase);assertEquals(0,f.writes);assertFalse(r.destinationMayBePartial);}}
    @Test public void partialWriteAndCloseFailureNeverVerify(){for(boolean partial:new boolean[]{true,false}){Fake f=new Fake();f.partialWrite=partial;f.failClose=!partial;Result r=run(f);assertEquals(Status.WRITE_FAILED,r.status);assertTrue(r.destinationMayBePartial);assertEquals(0,f.reads);assertEquals(partial?2:6,f.output.length);}}
    @Test public void grantRaceDistinguishedFromGrantedProviderFileNotFound(){
        Fake a=new Fake();a.revokeOnOpen=true;assertEquals(Status.PERMISSION_LOST,run(a).status);
        Fake b=new Fake();b.failOpen=true;assertEquals(Status.WRITE_FAILED,run(b).status);
        Fake c=new Fake();c.revokeOnRead=true;Result rr=run(c);assertEquals(Status.PERMISSION_LOST,rr.status);assertEquals(Phase.READBACK,rr.phase);
        Fake d=new Fake();d.failRead=true;assertEquals(Status.NOT_VERIFIED,run(d).status);
        Fake e=new Fake();e.securityOpen=true;assertEquals(Status.PERMISSION_LOST,run(e).status);
    }
    @Test public void differentShortExtraAndStalledReadback(){
        for(byte[] b:new byte[][]{{9,2,3,4,5,6},{1,2},{1,2,3,4,5,6,7}}){
            Fake f=new Fake();f.mismatch=b;Result r=run(f);assertEquals(Status.NOT_VERIFIED,r.status);assertTrue(r.destinationMayBePartial);
            assertFalse(failureMessage(r,false).contains("Saved copy verified"));
        }
        Fake f=new Fake();f.stall=true;assertEquals(Reason.STALLED,run(f).reason);
    }
    @Test public void sameExactStageRetriesAfterMismatchAndOriginalUnchanged(){
        byte[] before=STAGE.clone();Fake f=new Fake();f.mismatch=new byte[]{1,2,3,4};assertEquals(Status.NOT_VERIFIED,run(f).status);assertArrayEquals(before,STAGE);
        Fake retry=new Fake();assertEquals(Status.VERIFIED,run(retry).status);assertArrayEquals(before,retry.output);assertArrayEquals(before,STAGE);
    }
    @Test public void boundedStageAndFixedFailureMessages(){Fake f=new Fake();assertEquals(Reason.LIMIT,copy(ORIGINAL,DEST,false,new byte[MAX_BYTES+1],f).reason);assertEquals(0,f.writes);f.failOpen=true;String m=failureMessage(run(f),true);assertTrue(m.startsWith("Save not verified:"));assertTrue(m.contains("Destination may be partial; private stage retained for retry until close."));}
}
