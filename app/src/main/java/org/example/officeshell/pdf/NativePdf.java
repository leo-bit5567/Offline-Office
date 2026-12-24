package org.example.officeshell.pdf;
import java.security.MessageDigest;
public final class NativePdf {
 private static final int LIMIT=16*1024*1024;
 private static final String FONT_SHA="57f73e11f51999432bf7ab22ce55b6f945d5eca1bf824404cfa9ec2e3718c84e";
 private NativePdf(){}
 static{System.loadLibrary("pdfium");System.loadLibrary("offlinepdf");}
 private static native String[] nativeEnumerate(byte[] source);
 private static native byte[] nativeStage(byte[] source,byte[] font,int page,int object,String expected,String replacement);
 public static String sha256(byte[] b)throws Exception{if(b==null||b.length==0||b.length>LIMIT)throw new IllegalArgumentException("Invalid size");StringBuilder s=new StringBuilder();for(byte x:MessageDigest.getInstance("SHA-256").digest(b))s.append(String.format(java.util.Locale.ROOT,"%02x",x&255));return s.toString();}
 public static synchronized String[] enumerate(byte[] source){if(source==null||source.length==0||source.length>LIMIT)throw new IllegalArgumentException("Invalid size");return nativeEnumerate(source.clone());}
 public static synchronized byte[] stage(byte[] source,byte[] font,String sourceSha256,int page,int object,String expected,String replacement)throws Exception{
  if(source==null||source.length==0||source.length>LIMIT||font==null||font.length!=759720||expected==null||replacement==null||expected.length()>80||replacement.length()>80||expected.isEmpty()||replacement.isEmpty())throw new IllegalArgumentException("Invalid edit dimensions");
  source=source.clone();font=font.clone();
  if(!sha256(source).equals(sourceSha256)||!sha256(font).equals(FONT_SHA))throw new IllegalArgumentException("Stale source or unverified font");
  return nativeStage(source,font,page,object,expected,replacement);
 }
 private static native byte[] nativeStageBatch(byte[] source,byte[] font,int[] pages,int[] objects,String[] expected,String[] replacements);
 /** Atomic batch on the same immutable ORIGINAL source, at most eight distinct text objects. */
 public static synchronized byte[] stageBatch(byte[] source,byte[] font,String sourceSha256,int[] pages,int[] objects,String[] expected,String[] replacements)throws Exception{
  if(source==null||source.length==0||source.length>LIMIT||font==null||font.length!=759720||pages==null||objects==null||expected==null||replacements==null)throw new IllegalArgumentException("Invalid batch");
  source=source.clone();font=font.clone();pages=pages.clone();objects=objects.clone();expected=expected.clone();replacements=replacements.clone();
  int n=pages.length;if(n<1||n>8||objects.length!=n||expected.length!=n||replacements.length!=n)throw new IllegalArgumentException("Invalid batch dimensions");
  for(int i=0;i<n;i++)if(expected[i]==null||replacements[i]==null||expected[i].isEmpty()||replacements[i].isEmpty()||expected[i].length()>80||replacements[i].length()>80)throw new IllegalArgumentException("Invalid edit dimensions");
  if(!sha256(source).equals(sourceSha256)||!sha256(font).equals(FONT_SHA))throw new IllegalArgumentException("Stale source or unverified font");
  return nativeStageBatch(source,font,pages,objects,expected,replacements);
 }
}
