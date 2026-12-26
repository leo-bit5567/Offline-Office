package qa.officeshell.labqa;
import java.io.IOException;import java.security.MessageDigest;import java.util.*;
/** Exact asset and immutable-input inventory gate; no root for other cohorts. */
final class EpubImageRootPolicy {
 interface Reader {byte[] read(String name)throws IOException;}
 private static String digest(byte[] b)throws Exception{StringBuilder h=new StringBuilder(64);for(byte x:MessageDigest.getInstance("SHA-256").digest(b))h.append(String.format(Locale.ROOT,"%02x",x&255));return h.toString();}
 static boolean valid(Map<String,String> expected,String[] names,Reader reader){if(expected==null||expected.size()!=4||names==null||names.length!=expected.size()||!new HashSet<>(Arrays.asList(names)).equals(expected.keySet()))return false;try{for(String n:names){byte[] b=reader.read(n);if(b==null||b.length<=0||b.length>4*1024*1024||!expected.get(n).equals(digest(b)))return false;}return true;}catch(Exception refused){return false;}}
 static boolean ready(Map<String,String> expected,String[] assets,Reader bundled,String[] originals,Reader stored){return valid(expected,assets,bundled)&&valid(expected,originals,stored);}
 /** Exact projected title in one actionable row, not another label or list ancestor. */
 static boolean projectedTitle(String resource,String actual,String expected,int ownedTitles,boolean sameTitle,boolean geometry,boolean clickable,boolean enabled){return "android:id/title".equals(resource)&&expected!=null&&expected.equals(actual)&&ownedTitles==1&&sameTitle&&geometry&&clickable&&enabled;}
 static void requireReady(Map<String,String> expected,String[] assets,Reader bundled,String[] originals,Reader stored)throws IOException{if(!ready(expected,assets,bundled,originals,stored))throw new IOException("FIXTURES_NOT_READY");}
}
