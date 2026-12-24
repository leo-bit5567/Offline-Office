package qa.officeshell.labqa;
import java.io.*;import java.nio.*;import java.nio.charset.*;import java.util.*;import java.util.zip.*;import javax.xml.parsers.DocumentBuilderFactory;import org.w3c.dom.*;import org.xml.sax.InputSource;
/** Independent bounded standard ZIP/XML verifier (not application engine), usable on JVM and Android. */
public final class DocxIndependent {
 static byte[] read(InputStream in,int max)throws IOException{ByteArrayOutputStream o=new ByteArrayOutputStream();byte[] b=new byte[8192];for(int n;(n=in.read(b))!=-1;){if(o.size()+n>max)throw new IOException("QA bound exceeded");o.write(b,0,n);}return o.toByteArray();}
 static Map<String,byte[]> unzip(byte[] bytes)throws IOException{Map<String,byte[]> m=new LinkedHashMap<>();int total=0;try(ZipInputStream z=new ZipInputStream(new ByteArrayInputStream(bytes))){for(ZipEntry e;(e=z.getNextEntry())!=null;){String n=e.getName();if(n.startsWith("/")||n.contains("..")||m.containsKey(n)||m.size()>2000)throw new IOException("Unsafe output ZIP");byte[] b=read(z,8*1024*1024);total+=b.length;if(total>32*1024*1024)throw new IOException("Inflation over bound");m.put(n,b);}}return m;}
 static void require(boolean c,String m){if(!c)throw new AssertionError(m);}
 /** Verify the actual granted read and private control read against the previously pinned bytes. */
 static boolean exactSourceBytes(byte[] direct,byte[] control,String expectedSha)throws Exception{
  if(direct==null||control==null||direct.length==0||direct.length>4*1024*1024||expectedSha==null||!expectedSha.matches("[0-9a-f]{64}")||!Arrays.equals(direct,control))return false;
  StringBuilder hash=new StringBuilder();for(byte b:java.security.MessageDigest.getInstance("SHA-256").digest(direct))hash.append(String.format(Locale.ROOT,"%02x",b&255));
  return expectedSha.equals(hash.toString());
 }
 private static final String W="http://schemas.openxmlformats.org/wordprocessingml/2006/main";
 private static final String TARGET="EDIT-ME-001: replace this sentence.";
 static Document parseDocument(byte[] bytes)throws Exception{
  require(bytes!=null,"Missing synthetic document XML");
  String xml=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
  require(!xml.contains("\u0000")&&!xml.contains("<!DOCTYPE")&&!xml.contains("<!ENTITY"),"Unsupported or unsafe XML");
  DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);return f.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
 }
 private static String text(Element e){NodeList ts=e.getElementsByTagNameNS(W,"t");StringBuilder out=new StringBuilder();for(int i=0;i<ts.getLength();i++)out.append(ts.item(i).getTextContent());return out.toString();}
 /** Main-body paragraphs only; inherited synthetic table/media checks remain separate. */
 private static List<String> paragraphs(Document doc){
  NodeList bodies=doc.getElementsByTagNameNS(W,"body");require(bodies.getLength()==1,"Expected one synthetic document body");List<String> out=new ArrayList<>();
  for(Node n=bodies.item(0).getFirstChild();n!=null;n=n.getNextSibling())if(n instanceof Element && W.equals(n.getNamespaceURI())&&"p".equals(n.getLocalName()))out.add(text((Element)n));
  return out;
 }
 /** Synthetic colour key is confined to the exact marker paragraph; no other colored decoy can pass. */
 private static String keyedText(Document doc,String expected){
  NodeList colors=doc.getElementsByTagNameNS(W,"color");StringBuilder out=new StringBuilder();Set<Node> runs=new HashSet<>();
  for(int i=0;i<colors.getLength();i++){
   Element color=(Element)colors.item(i);if(!"D000A0".equalsIgnoreCase(color.getAttributeNS(W,"val")))continue;
   Node props=color.getParentNode(),run=props.getParentNode(),para=run.getParentNode(),body=para.getParentNode();
   require(W.equals(props.getNamespaceURI())&&"rPr".equals(props.getLocalName())&&W.equals(run.getNamespaceURI())&&"r".equals(run.getLocalName())&&W.equals(para.getNamespaceURI())&&"p".equals(para.getLocalName())&&W.equals(body.getNamespaceURI())&&"body".equals(body.getLocalName())&&expected.equals(text((Element)para))&&runs.add(run),"Synthetic color key outside unique target text");
   String part=text((Element)run);require(!part.isEmpty(),"Empty synthetic color-key run");out.append(part);
  }
  return out.toString();
 }
 /** Exact insertion into the unique intended original marker paragraph, not a click anywhere in the document. */
 private static void intendedParagraph(Document before,Document after,String token){
  require(token!=null&&!token.isEmpty(),"Expected insertion token");String allBefore=text(before.getDocumentElement()),allAfter=text(after.getDocumentElement());
  require(!allBefore.contains(token),"Synthetic original already contains inserted token");
  int global=allAfter.indexOf(token);require(global>=0&&allAfter.indexOf(token,global+token.length())<0,"Expected exactly one inserted token in document");
  List<String> p0=paragraphs(before),p1=paragraphs(after);require(p0.size()==p1.size(),"Synthetic paragraph count changed");
  int target=p0.indexOf(TARGET);require(target>=0&&p0.lastIndexOf(TARGET)==target,"Synthetic original marker paragraph not unique");
  for(int i=0;i<p0.size();i++){
   if(i!=target){require(p0.get(i).equals(p1.get(i)),"Unrelated synthetic paragraph changed");continue;}
   String actual=p1.get(i);int at=actual.indexOf(token);require(at>=0&&actual.indexOf(token,at+token.length())<0,"Intended marker paragraph missing unique insertion");
   require((actual.substring(0,at)+actual.substring(at+token.length())).equals(p0.get(i)),"Intended marker paragraph changed beyond token insertion");
  }
  String c0=keyedText(before,TARGET),c1=keyedText(after,p1.get(target));
  if(c0.isEmpty())require(c1.isEmpty(),"Unexpected synthetic color key added");
  else require(c0.equals(TARGET)&&c1.equals(p1.get(target)),"Synthetic marker and insertion must retain exact unique color key");
 }
 public static void verify(byte[] original,byte[] output,String marker)throws Exception{
  Map<String,byte[]> input=unzip(original),out=unzip(output);require(out.containsKey("[Content_Types].xml")&&out.containsKey("word/document.xml"),"Not a DOCX package");
  // Fixed synthetic fixture only: a text insertion may change only document.xml.
  require(input.keySet().equals(out.keySet()),"Synthetic package inventory changed");
  for(String name:input.keySet())if(!"word/document.xml".equals(name))require(Arrays.equals(input.get(name),out.get(name)),"Unrelated synthetic package part changed");
  Document before=parseDocument(input.get("word/document.xml")),doc=parseDocument(out.get("word/document.xml"));
  intendedParagraph(before,doc,marker);String documentText=text(doc.getDocumentElement());require(documentText.contains("Fidelity fixture"),"Unrelated text lost");
  for(String n:input.keySet())if(n.startsWith("word/media/")&&!n.endsWith("/"))require(Arrays.equals(input.get(n),out.get(n)),"Unrelated media changed: "+n);
 }
}
