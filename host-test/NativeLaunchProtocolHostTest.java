package qa.officeshell.labqa;
public final class NativeLaunchProtocolHostTest {
 public static void main(String[] args){String nonce="1234567890abcdef1234567890abcdef";int checked=0;
  for(String id:new String[]{"book.epub","epub2.epub","drm.epub","edit-supported.pdf","read-only-rotated.pdf","fake.pdf","format-1234567890abcdef1234567890abcdef.pdf","format-1234567890abcdef1234567890abcdef.epub"}){String s=QaLaunchProtocol.formatScript(id,nonce);need(s.contains("--es formatFixture "+id+" --es launchNonce "+nonce)&&!s.contains("-W")&&!s.contains("--grant-read-uri-permission")&&!s.contains("--es fixture "));checked++;}
  for(String id:new String[]{null,"original","foo.pdf","../fake.pdf","fake.pdf;echo x","fake.pdf\n","format-1234567890abcdef1234567890abcdef.docx","format-bad.pdf","format-1234567890ABCDEF1234567890abcdef.pdf"}){boolean bad=false;try{QaLaunchProtocol.formatScript(id,nonce);}catch(IllegalArgumentException ex){bad=true;}need(bad);checked++;}
  for(String n:new String[]{null,"x","1234567890abcdef1234567890abcdef;echo"}){boolean bad=false;try{QaLaunchProtocol.formatScript("book.epub",n);}catch(IllegalArgumentException ex){bad=true;}need(bad);checked++;}System.out.println(checked+" exact native launch command/ID/nonce checks passed");
 }
 private static void need(boolean b){if(!b)throw new AssertionError("Native launch predicate refused");}
}
