package org.example.officeshell.pdf;
import java.security.MessageDigest;
import org.example.officeshell.ModernPdfPreflight;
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
 private static native String[] nativeModernEnumerate(byte[] source);
 private static native byte[] nativeModernStage(byte[] source,int[] identities,float[] geometry,String[] expected,String[] replacements,byte[][] pixels,int[] pixelDimensions);
 /** A separate, fully bounded structural gate; never use this as a fallback for a failed native mutation. */
 public static synchronized String[] enumerateModern(byte[] source) {
   if(source==null||source.length==0||source.length>LIMIT)throw new IllegalArgumentException("Invalid PDF size");
   source=source.clone();int pages=ModernPdfPreflight.requireSafe(source);String[] rows=nativeModernEnumerate(source);
   if(rows==null||rows.length==0||rows.length%10!=0||rows.length>10240)throw new IllegalArgumentException("No verified editable objects");
   String[] result=new String[rows.length+1];result[0]=Integer.toString(pages);System.arraycopy(rows,0,result,1,rows.length);return result;
 }
 public static synchronized byte[] stageModern(byte[] source,String sourceHash,int[] ids,float[] geometry,String[] expected,String[] replacement,byte[][] pixels,int[] dimensions)throws Exception{
   if(source==null||source.length==0||source.length>LIMIT||ids==null||geometry==null||expected==null||replacement==null||pixels==null||dimensions==null)throw new IllegalArgumentException("Invalid native PDF edit");
   source=source.clone();ids=ids.clone();geometry=geometry.clone();expected=expected.clone();replacement=replacement.clone();pixels=pixels.clone();dimensions=dimensions.clone();
   int n=expected.length;if(n<1||n>8||ids.length!=3*n||geometry.length!=4*n||replacement.length!=n||pixels.length!=n||dimensions.length!=2*n||!sha256(source).equals(sourceHash))throw new IllegalArgumentException("Stale or invalid native PDF edit");
   long total=0;for(int i=0;i<n;i++){
     if(expected[i]==null||expected[i].length()>160||(replacement[i]!=null&&(replacement[i].isEmpty()||replacement[i].length()>160)))throw new IllegalArgumentException("Invalid native PDF text");
     if(pixels[i]!=null){int w=dimensions[2*i],h=dimensions[2*i+1];long bytes=(long)w*h*3;if(w<1||h<1||w>1024||h>1024||pixels[i].length!=bytes||(total+=bytes)>8*1024*1024)throw new IllegalArgumentException("Invalid native PDF image");pixels[i]=pixels[i].clone();}
   }
   for(float f:geometry)if(!Float.isFinite(f)||f<0||f>1600)throw new IllegalArgumentException("Invalid native PDF position");
   int pages=ModernPdfPreflight.requireSafe(source);byte[] out=nativeModernStage(source,ids,geometry,expected,replacement,pixels,dimensions);
   if(out==null||out.length==0||out.length>LIMIT||ModernPdfPreflight.requireSafe(out)!=pages)throw new IllegalArgumentException("Output structure failed verification");
   return out;
 }
}
