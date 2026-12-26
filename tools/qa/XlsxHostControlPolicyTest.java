package qa.officeshell.labqa;
import java.util.*;
/** Pure host controls for bounded same-provider receipt and fixed shell transport. */
public final class XlsxHostControlPolicyTest {
 private static int count;
 private static boolean locked(boolean[] v){return XlsxHostControlIdentity.lockedFacts(v[0],v[1],v[2],v[3],v[4],v[5],v[6],v[7],v[8],v[9],v[10]);}
 private static void check(boolean b){count++;if(!b)throw new AssertionError("CONTROL_"+count);}
 public static void main(String[] args){
    String pkg="com.google.android.webview",version="131.0.6778.200",nonce="0123456789abcdef0123456789abcdef";
    String tag=XlsxHostControlIdentity.tag(pkg,version,123);
    check(tag!=null&&tag.matches("131:[a-f0-9]{64}"));
    check(tag.equals(XlsxHostControlIdentity.tag(pkg,version,123)));
    check(!tag.equals(XlsxHostControlIdentity.tag("com.android.webview",version,123)));
    check(!tag.equals(XlsxHostControlIdentity.tag(pkg,"131.0.6778.201",123)));
    check(!tag.equals(XlsxHostControlIdentity.tag(pkg,version,124)));
    for(String p:new String[]{null,"bad","a.\nb","a."+ "b".repeat(129)})check(XlsxHostControlIdentity.tag(p,version,123)==null);
    for(String v:new String[]{null,"131","0000.1","10000.0","131.0 x","131.0\n1","131.12345678901"})check(XlsxHostControlIdentity.tag(pkg,v,123)==null);
    check(XlsxHostControlIdentity.tag(pkg,version,0)==null);check(XlsxHostControlIdentity.tag(pkg,version,-1)==null);
    String receipt=XlsxHostControlIdentity.receipt(nonce,tag,"ZERO");
    check(receipt.equals("SYNTHETIC_XLSX_HOST:"+nonce+":"+tag+":ZERO"));
    check(!receipt.equals(XlsxHostControlIdentity.receipt(nonce,tag,"READY")));
    check(XlsxHostControlIdentity.receipt(nonce,tag,"VERIFIED")!=null);
    check(XlsxHostControlIdentity.receipt(nonce,tag,null)==null);check(XlsxHostControlIdentity.receipt(nonce,tag,"PASS")==null);
    check(XlsxHostControlIdentity.receipt(nonce,"131:bad","ZERO")==null);check(XlsxHostControlIdentity.receipt(nonce+"x",tag,"ZERO")==null);
    check(XlsxHostControlIdentity.readGrant(true,0));check(!XlsxHostControlIdentity.readGrant(false,0));check(!XlsxHostControlIdentity.readGrant(true,-1));
    boolean[] lock={true,true,true,true,true,true,true,true,true,true,false};
    check(locked(lock));
    for(int i=0;i<lock.length;i++){boolean[] wrong=lock.clone();wrong[i]=!wrong[i];check(!locked(wrong));}
    var absent=XlsxHostControlIdentity.offscreen(false,null);var explicitFalse=XlsxHostControlIdentity.offscreen(true,Boolean.FALSE);
    check(absent==XlsxHostControlIdentity.Offscreen.ABSENT);check(explicitFalse==XlsxHostControlIdentity.Offscreen.FALSE);
    check(XlsxHostControlIdentity.visibleProjection(true,absent));check(XlsxHostControlIdentity.visibleProjection(true,explicitFalse));
    check(!XlsxHostControlIdentity.visibleProjection(false,absent));check(!XlsxHostControlIdentity.visibleProjection(false,explicitFalse));
    check(XlsxHostControlIdentity.offscreen(true,Boolean.TRUE)==XlsxHostControlIdentity.Offscreen.TRUE);
    check(!XlsxHostControlIdentity.visibleProjection(true,XlsxHostControlIdentity.Offscreen.TRUE));
    for(Object malformed:new Object[]{null,"false","true",0,1,0L,new Object()}){
        check(XlsxHostControlIdentity.offscreen(true,malformed)==XlsxHostControlIdentity.Offscreen.MALFORMED);
        check(!XlsxHostControlIdentity.visibleProjection(true,XlsxHostControlIdentity.offscreen(true,malformed)));
    }
    check(!XlsxHostControlIdentity.visibleProjection(true,null));
    String script=XlsxHostControlLaunch.script(nonce);check(script.contains("--es nonce "+nonce)&&script.contains(XlsxHostControlLaunch.COMPONENT)&&!script.contains("content://"));
    try{XlsxHostControlLaunch.script("x; input text injected");check(false);}catch(IllegalArgumentException expected){check(true);}
    String start="Starting: Intent { act="+XlsxHostControlActivity.ACTION+" cmp="+XlsxHostControlLaunch.COMPONENT+" (has extras) }\n",ok=start+"\nOFFICE_QA_XLSX_HOST_EXIT=0\n";
    check(XlsxHostControlLaunch.accepted(ok,""));
    for(String bad:new String[]{"",start+"\nOFFICE_QA_XLSX_HOST_EXIT=1\n",ok+ok,ok.replace(XlsxHostControlLaunch.COMPONENT,XlsxHostControlLaunch.COMPONENT+"Fake"),ok.replace(XlsxHostControlActivity.ACTION,XlsxHostControlActivity.ACTION+"Fake"),ok.replace(" (has extras)"," cmp=other/x"),ok.replace("Starting: Intent","Error"),"x".repeat(16385)+ok})check(!XlsxHostControlLaunch.accepted(bad,""));
    check(!XlsxHostControlLaunch.accepted(ok,"denied"));
    System.out.println("XLSX_HOST_CONTROL_POLICY_PASS="+count);
 }
}
