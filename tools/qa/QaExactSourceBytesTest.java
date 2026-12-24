package qa.officeshell.labqa;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
/** Host negatives for independently pinned original and previously validated reopened bytes. */
public final class QaExactSourceBytesTest {
 public static void main(String[] args)throws Exception{
  byte[] a="synthetic original".getBytes(StandardCharsets.UTF_8),b="changed bytes".getBytes(StandardCharsets.UTF_8);
  String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(a));
  check(DocxIndependent.exactSourceBytes(a,a.clone(),hash));
  check(!DocxIndependent.exactSourceBytes(b,b.clone(),hash));
  check(!DocxIndependent.exactSourceBytes(b,a,hash));
  check(!DocxIndependent.exactSourceBytes(a,b,hash));
  check(!DocxIndependent.exactSourceBytes(new byte[0],new byte[0],hash));
  check(!DocxIndependent.exactSourceBytes(a,a,"0"));
  check(!DocxIndependent.exactSourceBytes(null,a,hash));
  System.out.println("Exact pinned source/readback: 7 outcomes PASS");
 }
 private static void check(boolean yes){if(!yes)throw new AssertionError("Expected pinned source decision");}
}
