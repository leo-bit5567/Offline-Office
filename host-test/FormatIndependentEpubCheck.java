package qa.officeshell.labqa;
import java.nio.file.*;
import java.util.Arrays;
public final class FormatIndependentEpubCheck {
 public static void main(String[] args)throws Exception{
  byte[] a=Files.readAllBytes(Path.of(args[0])),b=Files.readAllBytes(Path.of(args[1]));
  FormatIndependent.verifyEpub(a,b);
  try{FormatIndependent.verifyEpub(a,a);throw new AssertionError("Unedited accepted");}catch(java.io.IOException expected){}
  System.out.println("Independent Java EPUB package verifier accepted actual production host edit, rejected unchanged source");
 }
}
