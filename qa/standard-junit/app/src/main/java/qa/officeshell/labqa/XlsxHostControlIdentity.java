package qa.officeshell.labqa;

import android.content.pm.PackageInfo;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Exact provider identity compared locally; no package/version/raw hash enters the public trace. */
final class XlsxHostControlIdentity {
    static String tag(PackageInfo info){
        return info==null?null:tag(info.packageName,info.versionName,info.getLongVersionCode());
    }
    static String tag(String packageName,String version,long code){
        if(packageName==null||packageName.length()>128||!packageName.matches("[a-zA-Z0-9_]+(?:\\.[a-zA-Z0-9_]+){1,12}")||
                version==null||version.length()>80||!version.matches("[1-9][0-9]{0,3}(?:\\.[0-9]{1,10}){1,5}")||code<=0)return null;
        try{
            String raw=packageName+"\n"+version+"\n"+code;
            byte[] digest=MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));StringBuilder hex=new StringBuilder(64);for(byte b:digest)hex.append(Character.forDigit((b&255)>>>4,16)).append(Character.forDigit(b&15,16));
            return version.substring(0,version.indexOf('.'))+":"+hex;
        }catch(Exception invalid){return null;}
    }
    // Pure decisions fed only by current QA-owned native View/insets observations.
    static boolean lockedFacts(boolean gateLocked,boolean descendantsBlocked,boolean webNoFocus,boolean hostNoFocus,
                               boolean webNotFocusable,boolean webNotTouchFocusable,boolean hostNotFocusable,
                               boolean webAxHidden,boolean hostAxHidden,boolean insetsPresent,boolean imeVisible){
        return gateLocked&&descendantsBlocked&&webNoFocus&&hostNoFocus&&webNotFocusable&&webNotTouchFocusable&&
                hostNotFocusable&&webAxHidden&&hostAxHidden&&insetsPresent&&!imeVisible;
    }
    static boolean readGrant(boolean intentRead,int actualGrant){return intentRead&&actualGrant==android.content.pm.PackageManager.PERMISSION_GRANTED;}
    // Same strict Chromium projection vocabulary as the semantic locator; wrong types never default to false.
    enum Offscreen { ABSENT, FALSE, TRUE, MALFORMED }
    static Offscreen offscreen(boolean present,Object value){
        if(!present)return Offscreen.ABSENT;
        if(Boolean.FALSE.equals(value))return Offscreen.FALSE;
        if(Boolean.TRUE.equals(value))return Offscreen.TRUE;
        return Offscreen.MALFORMED;
    }
    static boolean visibleProjection(boolean visible,Offscreen offscreen){
        return visible&&(offscreen==Offscreen.ABSENT||offscreen==Offscreen.FALSE);
    }
    static String receipt(String nonce,String provider,String phase){
        if(!QaLaunchProtocol.validNonce(nonce)||provider==null||!provider.matches("[1-9][0-9]{0,3}:[a-f0-9]{64}")||
                (phase==null||!java.util.Set.of("ZERO","READY","VERIFIED").contains(phase)))return null;
        return "SYNTHETIC_XLSX_HOST:"+nonce+":"+provider+":"+phase;
    }
}
