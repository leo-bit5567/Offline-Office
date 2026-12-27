package org.example.officeshell;
import java.io.*;import java.nio.file.*;import java.nio.ByteBuffer;import java.nio.channels.FileChannel;import java.nio.file.attribute.BasicFileAttributes;import java.nio.charset.*;import java.util.*;import java.util.regex.*;import java.util.zip.*;import java.time.*;import javax.xml.XMLConstants;import javax.xml.parsers.*;import javax.xml.transform.*;import javax.xml.transform.dom.DOMSource;import javax.xml.transform.stream.StreamResult;import org.w3c.dom.*;import org.xml.sax.InputSource;
public final class EpubEditor {
 static final String X="http://www.w3.org/1999/xhtml",O="http://www.idpf.org/2007/opf",D="http://purl.org/dc/elements/1.1/",C="urn:oasis:names:tc:opendocument:xmlns:container";static final int MAX=4<<20,EXP=24<<20,ENTRY=8<<20;static final Pattern U=Pattern.compile("url\\(\\s*(['\"]?)([^'\"\\s)]+)\\1\\s*\\)",Pattern.CASE_INSENSITIVE);
 final LinkedHashMap<String,byte[]> files=new LinkedHashMap<>();final Path source;String opf,nav;
 static void req(boolean b,String m){if(!b)throw new IllegalArgumentException(m);}static byte[] b(String s){return s.getBytes(StandardCharsets.UTF_8);}static String s(byte[] v)throws Exception{return StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(v)).toString();}static String dir(String p){return p.substring(0,p.lastIndexOf('/')+1);}static boolean safe(String p){return p.matches("[A-Za-z0-9._/-]+")&&!p.startsWith("/")&&!p.endsWith("/")&&Arrays.stream(p.split("/",-1)).noneMatch(x->x.isEmpty()||x.equals(".")||x.equals(".."));}
 static String resolve(String from,String href){req(!href.trim().isEmpty()&&!href.contains("\\")&&!href.contains(":")&&!href.contains("%")&&!href.contains("?")&&!href.startsWith("/"),"Nonlocal/encoded ref");String p=href.split("#",2)[0];if(p.isEmpty())return from;Deque<String> stack=new ArrayDeque<>();for(String x:(dir(from)+p).split("/")){if(x.equals("..")){req(!stack.isEmpty(),"Escape");stack.removeLast();}else if(!x.equals(".")&&!x.isEmpty())stack.add(x);}String r=String.join("/",stack);req(safe(r),"Unsafe ref");return r;}
 static Document parse(byte[] value)throws Exception{String t=s(value);req(!t.contains("\u0000")&&!Pattern.compile("<!\\s*(DOCTYPE|ENTITY)|<\\?(?!xml\\s)",2).matcher(t).find(),"Unsafe XML");DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);try{f.setXIncludeAware(false);}catch(UnsupportedOperationException ignored){}f.setExpandEntityReferences(false);try{f.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);}catch(ParserConfigurationException ignored){}try{f.setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD","");}catch(IllegalArgumentException ignored){}try{f.setAttribute("http://javax.xml.XMLConstants/property/accessExternalSchema","");}catch(IllegalArgumentException ignored){}var p=f.newDocumentBuilder();p.setEntityResolver((x,y)->{throw new org.xml.sax.SAXException("External denied");});return p.parse(new InputSource(new StringReader(t)));}
 static byte[] xml(Document d)throws Exception{TransformerFactory f=TransformerFactory.newInstance();try{f.setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD","");}catch(IllegalArgumentException ignored){}try{f.setAttribute("http://javax.xml.XMLConstants/property/accessExternalStylesheet","");}catch(IllegalArgumentException ignored){}f.setURIResolver((href,base)->{throw new TransformerException("External transform resolution denied");});var t=f.newTransformer();t.setURIResolver((href,base)->{throw new TransformerException("External transform resolution denied");});t.setOutputProperty(OutputKeys.ENCODING,"UTF-8");var o=new ByteArrayOutputStream();t.transform(new DOMSource(d),new StreamResult(o));return o.toByteArray();}static List<Element> all(Document d,String ns,String n){var a=d.getElementsByTagNameNS(ns,n);List<Element> out=new ArrayList<>();for(int i=0;i<a.getLength();i++)out.add((Element)a.item(i));return out;}static Element one(Document d,String ns,String n){var a=all(d,ns,n);req(a.size()==1,"Expected one "+n);return a.get(0);}Document get(String p)throws Exception{req(files.containsKey(p),"Missing "+p);return parse(files.get(p));}void put(String p,Document d)throws Exception{files.put(p,xml(d));}
 public EpubEditor(Path in)throws Exception{source=in.toAbsolutePath().normalize();req(Files.size(in)<=MAX,"Compressed cap");long total=0;Set<String> seen=new HashSet<>();try(ZipFile z=new ZipFile(in.toFile())){var es=z.entries();while(es.hasMoreElements()){var e=es.nextElement();String n=e.getName();req(files.size()<512&&safe(n)&&seen.add(n.toLowerCase(Locale.ROOT))&&!e.isDirectory(),"Unsafe ZIP");req(e.getSize()>=0&&e.getSize()<=ENTRY,"Expanded entry cap");if(files.isEmpty())req(n.equals("mimetype")&&e.getMethod()==0,"mimetype first/stored");req(!n.toLowerCase().matches(".*(encryption\\.xml|rights\\.xml|signatures\\.xml|\\.js|\\.svg|\\.smil|\\.ncx|\\.woff2?|\\.ttf|\\.otf)$"),"DRM/scripts/unsupported");var out=new ByteArrayOutputStream();try(var stream=z.getInputStream(e)){byte[] p=new byte[8192];for(int c;(c=stream.read(p))!=-1;){total+=c;req(total<=EXP&&out.size()+c<=ENTRY,"ZIP expansion cap");out.write(p,0,c);}}files.put(n,out.toByteArray());}}validate();}
 void checkX(String p,Document d){req(X.equals(d.getDocumentElement().getNamespaceURI()),"Not XHTML");var ns=d.getElementsByTagName("*");for(int i=0;i<ns.getLength();i++){Element e=(Element)ns.item(i);req(X.equals(e.getNamespaceURI())&&!Set.of("script","iframe","object","embed","video","audio","form","input","base","style","meta").contains(e.getLocalName()),"Active content");var a=e.getAttributes();for(int j=0;j<a.getLength();j++){Node q=a.item(j);String n=q.getLocalName(),v=q.getNodeValue();req(!n.toLowerCase().startsWith("on")&&!Set.of("srcset","formaction","ping","style","base","background","cite","longdesc","data","action","manifest","srcdoc","profile","codebase","archive").contains(n),"Active attr");if(Set.of("href","src","poster").contains(n))req(files.containsKey(resolve(p,v)),"Broken local link");}}}
 void checkCss(String p,String text){req(!text.contains("\\")&&!text.contains("@")&&!text.contains("/*")&&!Pattern.compile("(?:https?:|data:|file:|javascript:|//|-moz-binding|behavior\\s*:|expression\\s*\\()",2).matcher(text).find(),"Unsafe CSS");var m=U.matcher(text);int count=0;while(m.find()){req(files.containsKey(resolve(p,m.group(2))),"Broken CSS URL");count++;}var u=Pattern.compile("url\\s*\\(",2).matcher(text);int seen=0;while(u.find())seen++;req(seen==count,"Unsafe CSS URL");}
 void validate()throws Exception{req(Arrays.equals(files.get("mimetype"),b("application/epub+zip")),"Wrong mimetype");opf=one(get("META-INF/container.xml"),C,"rootfile").getAttribute("full-path");req(safe(opf),"Unsafe OPF");Document d=get(opf);req(O.equals(d.getDocumentElement().getNamespaceURI())&&d.getDocumentElement().getAttribute("version").startsWith("3"),"EPUB3 only");one(d,O,"metadata");one(d,O,"manifest");one(d,O,"spine");req(all(d,O,"link").isEmpty(),"Metadata links unsupported");Set<String> listed=new HashSet<>(),ids=new HashSet<>();nav=null;for(Element e:all(d,O,"item")){String p=resolve(opf,e.getAttribute("href")),id=e.getAttribute("id"),type=e.getAttribute("media-type"),pr=e.getAttribute("properties");req(!id.trim().isEmpty()&&ids.add(id)&&listed.add(p)&&files.containsKey(p)&&Set.of("application/xhtml+xml","text/css","image/png","image/jpeg","image/gif").contains(type)&&!pr.matches(".*(scripted|remote-resources|mathml|svg).*"),"Manifest unsupported");if(Arrays.asList(pr.split("\\s+")).contains("nav")){req(nav==null,"Multiple nav");nav=p;}if(type.equals("application/xhtml+xml"))checkX(p,get(p));if(type.equals("text/css"))checkCss(p,s(files.get(p)));}req(nav!=null&&!all(d,O,"itemref").isEmpty(),"Missing navigation/spine");for(Element e:all(d,O,"itemref"))req(ids.contains(e.getAttribute("idref")),"Broken spine");for(String p:files.keySet())req(p.equals("mimetype")||p.equals("META-INF/container.xml")||p.equals(opf)||listed.contains(p),"Unmanifested resource");for(Element e:all(d,O,"meta"))req(!e.getAttribute("property").equals("rendition:layout")||!e.getTextContent().equals("pre-paginated"),"Fixed layout unsupported");}
 @FunctionalInterface interface Job{void run()throws Exception;}void transaction(Job j)throws Exception{var old=new LinkedHashMap<>(files);String op=opf,na=nav;try{j.run();validate();}catch(Exception e){files.clear();files.putAll(old);opf=op;nav=na;throw e;}}
 static void collect(Node n,String v,List<Text> a){if(n.getNodeType()==Node.TEXT_NODE&&n.getNodeValue().contains(v))a.add((Text)n);for(Node c=n.getFirstChild();c!=null;c=c.getNextSibling())collect(c,v,a);}public void replaceText(String p,String old,String val)throws Exception{transaction(()->{req(!old.isEmpty()&&val.length()<=10000&&!p.equals(nav),"Text limit");Document d=get(p);List<Text> a=new ArrayList<>();collect(d.getDocumentElement(),old,a);req(a.size()==1,"Ambiguous text");Text t=a.get(0);req(t.getData().indexOf(old)==t.getData().lastIndexOf(old),"Ambiguous text");t.setData(t.getData().replace(old,val));put(p,d);});}
 public void title(String value)throws Exception{transaction(()->{Document d=get(opf);one(d,D,"title").setTextContent(value);put(opf,d);});}public void css(String p,String text)throws Exception{transaction(()->{req(p.endsWith(".css")&&files.containsKey(p),"Missing CSS");checkCss(p,text);files.put(p,b(text));});}static String relative(String from,String to){return Paths.get(dir(from).isEmpty()?".":dir(from)).relativize(Paths.get(to)).toString();}
 public void rename(String from,String to)throws Exception{transaction(()->{req(files.containsKey(from)&&!files.containsKey(to)&&safe(to)&&dir(from).equals(dir(to))&&from.substring(from.lastIndexOf('.')).equals(to.substring(to.lastIndexOf('.')))&&!from.equals(nav)&&!from.equals(opf),"Same-directory resource rename only");files.put(to,files.remove(from));Document op=get(opf);for(Element e:all(op,O,"item"))if(resolve(opf,e.getAttribute("href")).equals(from))e.setAttribute("href",relative(opf,to));put(opf,op);for(String p:new ArrayList<>(files.keySet())){if(p.endsWith(".xhtml")){Document d=get(p);boolean changed=false;var ns=d.getElementsByTagName("*");for(int i=0;i<ns.getLength();i++){Element e=(Element)ns.item(i);for(String a:List.of("href","src","poster"))if(e.hasAttribute(a)){String v=e.getAttribute(a);if(resolve(p,v).equals(from)){int h=v.indexOf('#');e.setAttribute(a,relative(p,to)+(h<0?"":v.substring(h)));changed=true;}}}if(changed)put(p,d);}else if(p.endsWith(".css")){String v=s(files.get(p));var m=U.matcher(v);StringBuffer out=new StringBuffer();boolean changed=false;while(m.find())if(resolve(p,m.group(2)).equals(from)){m.appendReplacement(out,Matcher.quoteReplacement("url('"+relative(p,to)+"')"));changed=true;}m.appendTail(out);if(changed)files.put(p,b(out.toString()));}}});}
 public void addChapter(String p,String id,String title,String content,boolean rtl)throws Exception{transaction(()->{req(safe(p)&&!files.containsKey(p)&&p.endsWith(".xhtml")&&id.matches("[A-Za-z][A-Za-z0-9_-]*"),"Invalid chapter");Document d=parse(b("<html xmlns='"+X+"' xml:lang='"+(rtl?"ar":"en")+"' dir='"+(rtl?"rtl":"ltr")+"'><head><title/></head><body><h1/><p/></body></html>"));one(d,X,"title").setTextContent(title);one(d,X,"h1").setTextContent(title);one(d,X,"p").setTextContent(content);put(p,d);Document op=get(opf);for(Element e:all(op,O,"item"))req(!e.getAttribute("id").equals(id),"Duplicate ID");Element e=op.createElementNS(O,"item");e.setAttribute("id",id);e.setAttribute("href",relative(opf,p));e.setAttribute("media-type","application/xhtml+xml");one(op,O,"manifest").appendChild(e);Element ref=op.createElementNS(O,"itemref");ref.setAttribute("idref",id);one(op,O,"spine").appendChild(ref);put(opf,op);Document n=get(nav);Element li=n.createElementNS(X,"li"),a=n.createElementNS(X,"a");a.setAttribute("href",relative(nav,p));a.setTextContent(title);li.appendChild(a);one(n,X,"ol").appendChild(li);put(nav,n);});}
 public void removeChapter(String p)throws Exception{transaction(()->{req(!p.equals(nav)&&files.containsKey(p),"Cannot remove nav");Document op=get(opf);String id=null;for(Element e:all(op,O,"item"))if(resolve(opf,e.getAttribute("href")).equals(p)){req(e.getAttribute("media-type").equals("application/xhtml+xml"),"Not chapter");id=e.getAttribute("id");e.getParentNode().removeChild(e);}req(id!=null,"Missing manifest item");for(Element e:all(op,O,"itemref"))if(e.getAttribute("idref").equals(id))e.getParentNode().removeChild(e);put(opf,op);Document n=get(nav);for(Element a:all(n,X,"a"))if(resolve(nav,a.getAttribute("href")).equals(p)){Node li=a.getParentNode();req("li".equals(li.getLocalName()),"Complex navigation");li.getParentNode().removeChild(li);}put(nav,n);files.remove(p);});}
 public void save(Path path)throws Exception{saveVerifiedPrivateCopy(path);}
 PrivateCopyProof saveVerifiedPrivateCopy(Path path)throws Exception{Path out=path.toAbsolutePath().normalize();req(!out.equals(source)&&!Files.exists(out,LinkOption.NOFOLLOW_LINKS),"New copy required");validate();Document op=get(opf);for(Element e:all(op,O,"meta"))if(e.getAttribute("property").equals("dcterms:modified"))e.setTextContent(Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString());put(opf,op);validate();Path tmp=Files.createTempFile(out.getParent(),".epub-stage-",".tmp");try{try(var z=new ZipOutputStream(Files.newOutputStream(tmp))){for(var en:files.entrySet()){ZipEntry e=new ZipEntry(en.getKey());if(en.getKey().equals("mimetype")){CRC32 crc=new CRC32();crc.update(en.getValue());e.setMethod(0);e.setSize(en.getValue().length);e.setCompressedSize(en.getValue().length);e.setCrc(crc.getValue());}z.putNextEntry(e);z.write(en.getValue());z.closeEntry();}}return publishVerifiedPrivateCopy(tmp,out);}finally{Files.deleteIfExists(tmp);}}
 /** No hardlinks: Android untrusted apps cannot link even app-private files.
  * The exclusively created destination is only an unpublished private stage;
  * callers must not consume it until complete, synced, byte-verified and
  * structurally verified. RecoveryStore/SAF commit gates remain separate.
  */
 static PrivateCopyProof publishVerifiedPrivateCopy(Path candidate,Path destination)throws Exception {
  Path in=candidate.toAbsolutePath().normalize(),out=destination.toAbsolutePath().normalize();
  req(!in.equals(out),"New copy required");
  BasicFileAttributes input=Files.readAttributes(in,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
  req(input.isRegularFile()&&input.size()>0&&input.size()<=MAX,"Private EPUB stage size or identity");
  new EpubEditor(in);
  byte[] expected=new byte[(int)input.size()];
  try(DataInputStream stream=new DataInputStream(Files.newInputStream(in,LinkOption.NOFOLLOW_LINKS))){
   stream.readFully(expected);if(stream.read()!=-1)throw new IOException("Private EPUB stage length changed");
  }
  // CREATE_NEW, never truncate, replace, follow a destination symlink, or
  // fall back to a permissive move. Combined existence check + exclusive
  // creation is atomic with respect to competing creators.
  try(FileChannel channel=FileChannel.open(out,StandardOpenOption.CREATE_NEW,StandardOpenOption.READ,StandardOpenOption.WRITE)){
   BasicFileAttributes created=Files.readAttributes(out,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
   Object owner=created.fileKey();
   if(!created.isRegularFile()||owner==null||created.size()!=0||channel.size()!=0)throw new IOException("Private EPUB output identity unavailable");
   // The pathname is not descriptor-bound. A failed copy is never published
   // or unlinked here; the caller owns a private staging directory.
   ByteBuffer data=ByteBuffer.wrap(expected);
    while(data.hasRemaining())if(channel.write(data)<=0)throw new IOException("Private EPUB write stalled");
    channel.force(true);
    verifyCopyBytes(channel,expected);
    requireOwnedRegular(out,owner,expected.length);
    // Independent actual path readback must not follow a replacement symlink.
    try(FileChannel reopened=FileChannel.open(out,StandardOpenOption.READ,LinkOption.NOFOLLOW_LINKS)){verifyCopyBytes(reopened,expected);}
    requireOwnedRegular(out,owner,expected.length);
    new EpubEditor(out);
    requireOwnedRegular(out,owner,expected.length);
    try(FileChannel reopened=FileChannel.open(out,StandardOpenOption.READ,LinkOption.NOFOLLOW_LINKS)){verifyCopyBytes(reopened,expected);}
    requireOwnedRegular(out,owner,expected.length);
    return new PrivateCopyProof(owner,java.security.MessageDigest.getInstance("SHA-256").digest(expected));

  }
 }
 static final class PrivateCopyProof {
  final Object key;private final byte[] digest;
  PrivateCopyProof(Object key,byte[] digest){this.key=key;this.digest=digest.clone();}
  boolean matches(byte[] bytes)throws java.security.NoSuchAlgorithmException{return java.security.MessageDigest.isEqual(digest,java.security.MessageDigest.getInstance("SHA-256").digest(bytes));}
 }
 /** Disposal of a previously verified copy in the synchronized app-private
  * session directory. Check recorded identity; no recursive cleanup. */
 static boolean deleteOwnedPrivateCopy(Path path,Object key)throws IOException {
  if(key==null)return false;
  try{
   BasicFileAttributes current=Files.readAttributes(path,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
   if(!current.isRegularFile()||!key.equals(current.fileKey()))return false;
   Files.delete(path);return true;
  }catch(NoSuchFileException absent){return false;}
 }
 static byte[] readOwnedPrivateCopy(Path path,Object key)throws IOException {
  BasicFileAttributes current=Files.readAttributes(path,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
  long length=current.size();
  if(key==null||!current.isRegularFile()||!key.equals(current.fileKey())||length<=0||length>MAX)throw new IOException("Private EPUB retained identity or size changed");
  byte[] bytes=new byte[(int)length];
  try(DataInputStream stream=new DataInputStream(Files.newInputStream(path,LinkOption.NOFOLLOW_LINKS))){
   stream.readFully(bytes);if(stream.read()!=-1)throw new IOException("Private EPUB retained length changed");
  }
  requireOwnedRegular(path,key,length);return bytes;
 }
 private static void requireOwnedRegular(Path path,Object key,long length)throws IOException {
  BasicFileAttributes current=Files.readAttributes(path,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
  if(!current.isRegularFile()||!key.equals(current.fileKey())||current.size()!=length)throw new IOException("Private EPUB output identity or length changed");
 }
 private static void verifyCopyBytes(FileChannel channel,byte[] expected)throws IOException {
  channel.position(0);ByteBuffer chunk=ByteBuffer.allocate(8192);int offset=0;
  while(offset<expected.length){chunk.clear();chunk.limit(Math.min(chunk.capacity(),expected.length-offset));int n=channel.read(chunk);
   if(n<=0)throw new IOException("Private EPUB readback short or stalled");
   for(int i=0;i<n;i++)if(chunk.get(i)!=expected[offset+i])throw new IOException("Private EPUB readback differs");
   offset+=n;
  }
  chunk.clear();chunk.limit(1);if(channel.read(chunk)!=-1)throw new IOException("Private EPUB readback has extra bytes");
 }
 public List<String> chapters()throws Exception {Document d=get(opf);Map<String,String> m=new HashMap<>();for(Element e:all(d,O,"item"))if(e.getAttribute("media-type").equals("application/xhtml+xml"))m.put(e.getAttribute("id"),resolve(opf,e.getAttribute("href")));List<String> out=new ArrayList<>();for(Element e:all(d,O,"itemref")){String p=m.get(e.getAttribute("idref"));req(p!=null&&!p.equals(nav),"Only XHTML chapters supported");out.add(p);}return out;}
 public List<String> resources()throws Exception {Document d=get(opf);List<String> out=new ArrayList<>();for(Element e:all(d,O,"item")){String p=resolve(opf,e.getAttribute("href"));if(!p.equals(nav))out.add(p);}return out;}
 public String bookTitle()throws Exception{return one(get(opf),D,"title").getTextContent();}
 public String stylesheet(String p)throws Exception{req(p.endsWith(".css")&&files.containsKey(p),"Not a stylesheet");return s(files.get(p));}
 public List<String[]> preview(String chapter)throws Exception{req(chapters().contains(chapter),"Not a chapter");Document d=get(chapter);List<String[]> out=new ArrayList<>();walkPreview(one(d,X,"body"),out);return out;}
 private static void walkPreview(Element e,List<String[]> out){String tag=e.getLocalName();if(tag.equals("img")){out.add(new String[]{"[Image: "+e.getAttribute("alt")+"]","auto"});return;}if(Set.of("h1","h2","h3","h4","h5","h6","p","li","blockquote","pre","td","th").contains(tag)){String dir="auto";for(Node n=e;n instanceof Element;n=n.getParentNode()){String d=((Element)n).getAttribute("dir");if(d.equals("rtl")||d.equals("ltr")){dir=d;break;}}String text=e.getTextContent();if(!text.trim().isEmpty())out.add(new String[]{text,dir});return;}for(Node n=e.getFirstChild();n!=null;n=n.getNextSibling()){if(n instanceof Element)walkPreview((Element)n,out);else if(n.getNodeType()==Node.TEXT_NODE&&!n.getNodeValue().trim().isEmpty())out.add(new String[]{n.getNodeValue(),"auto"});}}
 /** Host-proven typed chapter preview API, separate from the existing text UI.
  * Only strictly validated PNG bytes are exposed; unsupported images stay labels.
  * Every accessor returns its own copy, so preview cannot mutate package contents. */
 public static final class PreviewBlock {
  public final String text,direction,resourcePath,sha256;public final int width,height,channels,group;public final String role,fontFamily,alignment;public final float fontSize;public final boolean strong,italic,underline,strike;
  private final byte[] png;
  private PreviewBlock(String text,String direction,String resourcePath,String digest,int width,int height,int channels,byte[] png){this(text,direction,resourcePath,digest,width,height,channels,png,-1,"p",false,false,new EpubRichAuthoring.Visual(null,0f,null,false,false));}
  private PreviewBlock(String text,String direction,String resourcePath,String digest,int width,int height,int channels,byte[] png,int group,String role,boolean strong,boolean italic,EpubRichAuthoring.Visual visual){
   this.group=group;this.role=role;this.strong=strong;this.italic=italic;this.fontFamily=visual.family;this.fontSize=visual.size;this.alignment=visual.alignment;this.underline=visual.underline;this.strike=visual.strike;this.text=text;this.direction=direction;this.resourcePath=resourcePath;this.sha256=digest;this.width=width;this.height=height;this.channels=channels;this.png=png==null?null:png.clone();
  }
  public byte[] png(){return png==null?null:png.clone();}
 }
 private static String inheritedDirection(Element e){for(Node n=e;n instanceof Element;n=n.getParentNode()){String d=((Element)n).getAttribute("dir");if(d.equals("rtl")||d.equals("ltr"))return d;}return "auto";}
 private Map<String,String> resourceTypes()throws Exception{
  Map<String,String> result=new HashMap<>();for(Element e:all(get(opf),O,"item"))result.put(resolve(opf,e.getAttribute("href")),e.getAttribute("media-type"));return result;
 }
 private static final Set<String> SEMANTIC_BLOCKS=Set.of("p","h1","h2","h3","h4","h5","h6","li","blockquote","pre","td","th");
 private static final class RichBudget {int nodes,characters,encoded,pixels,attempts;final IdentityHashMap<Element,Integer> groups=new IdentityHashMap<>();final Map<String,EpubRichAuthoring.Style> styles;RichBudget(Map<String,EpubRichAuthoring.Style> styles){this.styles=styles;}}
 private static Element containingSemanticBlock(Node n){for(Node p=n.getParentNode();p instanceof Element;p=p.getParentNode())if(SEMANTIC_BLOCKS.contains(p.getLocalName()))return (Element)p;return null;}
 private static void styledText(Node node,String value,List<PreviewBlock> out,RichBudget budget,boolean explicitBreak){
  Element block=containingSemanticBlock(node);if(!explicitBreak&&value.trim().isEmpty()&&block==null)return;
  String role=block==null?"p":block.getLocalName();if(!explicitBreak&&!role.equals("pre"))value=value.replaceAll("[ \t\r\n]+"," ");
  Element grouping=block==null?(Element)node.getParentNode():block;boolean bold=false,italic=false;for(Node n=node.getParentNode();n instanceof Element;n=n.getParentNode()){
   String tag=n.getLocalName();bold|=Set.of("strong","b").contains(tag);italic|=Set.of("em","i").contains(tag);if(n==grouping)break;
  }
  req(value.length()<=8192&&budget.characters<=131072-value.length(),"Rich preview text budget");budget.characters+=value.length();int group=budget.groups.computeIfAbsent(grouping,key->budget.groups.size());
  out.add(new PreviewBlock(value,inheritedDirection((Element)node.getParentNode()),null,null,0,0,0,null,group,role,bold,italic,EpubRichAuthoring.visual(node,budget.styles)));
 }
 public List<PreviewBlock> richPreview(String chapter)throws Exception{
  req(chapters().contains(chapter),"Not a chapter");List<PreviewBlock> result=new ArrayList<>();
  Document d=get(chapter);walkRich(one(d,X,"body"),chapter,resourceTypes(),result,new RichBudget(EpubRichAuthoring.readStyles(this,chapter,d)),0);return List.copyOf(result);
 }
 private void walkRich(Node node,String chapter,Map<String,String> types,List<PreviewBlock> out,RichBudget budget,int depth)throws Exception{
  req(depth<=64&&++budget.nodes<=4096&&out.size()<512,"Rich preview budget");
  if(node instanceof Element){
   Element e=(Element)node;
   if("br".equals(e.getLocalName())){styledText(node,"\n",out,budget,true);return;}
   if("img".equals(e.getLocalName())){
    String alt=e.getAttribute("alt");req(alt.length()<=8192&&budget.characters<=131072-alt.length(),"Rich preview text budget");budget.characters+=alt.length();
    String src=e.getAttribute("src"),path=src.isEmpty()||src.contains("#")?null:resolve(chapter,src);
    byte[] png=path==null||!"image/png".equals(types.get(path))||!path.endsWith(".png")?null:files.get(path);
    EpubPng decoded=null;
    // Charge failed attempts too. At most four bounded decodes (each
    // <=1M pixels) and 2MiB encoded input per chapter preview.
    if(png!=null&&png.length<=EpubPng.ENCODED_CAP&&budget.attempts<4&&budget.encoded<=2*1024*1024-png.length&&budget.pixels<2*1024*1024){
     budget.attempts++;budget.encoded+=png.length;
     try{decoded=EpubPng.decode(png);}catch(IllegalArgumentException unsupported){/* label only */}
    }
    if(decoded!=null&&budget.pixels<=2*1024*1024-decoded.width*decoded.height){
     budget.pixels+=decoded.width*decoded.height;
     out.add(new PreviewBlock(alt,inheritedDirection(e),path,EpubPng.sha(png),decoded.width,decoded.height,decoded.channels,png));
    }else out.add(new PreviewBlock("[Image: "+alt+"]",inheritedDirection(e),null,null,0,0,0,null));
    return;
   }
  }else if(node.getNodeType()==Node.TEXT_NODE){
   styledText(node,node.getNodeValue(),out,budget,false);return;
  }
  for(Node child=node.getFirstChild();child!=null;child=child.getNextSibling())walkRich(child,chapter,types,out,budget,depth+1);
 }
 // EPUB 3.3 package roles: manifest fallback and media-overlay are
 // IDREFs; metadata refines is a resource/element URL; legacy OPF cover
 // metadata and guide can assign cover roles without cover-image.
 // This is an ordinary-image *authoring* profile only, not a general
 // package validator. Unknown/special roles stay editable by old methods
 // where already supported, but cannot authorize replacing this PNG.
 private static List<Element> roleChildren(Element parent){
  List<Element> result=new ArrayList<>();for(Node n=parent.getFirstChild();n!=null;n=n.getNextSibling())if(n instanceof Element)result.add((Element)n);else if(n.getNodeType()==Node.TEXT_NODE||n.getNodeType()==Node.CDATA_SECTION_NODE)req(n.getNodeValue().trim().isEmpty(),"Unknown OPF role content");return result;
 }
 private static void roleAttrs(Element e,Set<String> allowed,boolean text){
  NamedNodeMap attrs=e.getAttributes();for(int i=0;i<attrs.getLength();i++){
   Node a=attrs.item(i);String ns=a.getNamespaceURI();
   if(XMLConstants.XMLNS_ATTRIBUTE_NS_URI.equals(ns))continue;
   if(text&&XMLConstants.XML_NS_URI.equals(ns)&&"lang".equals(a.getLocalName()))continue;
   req(ns==null&&allowed.contains(a.getNodeName()),"Unknown OPF role attribute");
  }
 }
 private static boolean ordinaryId(String id){return id.matches("[A-Za-z_][A-Za-z0-9_.-]{0,127}");}
 private static boolean roleValueReferences(String value,String id,String path){
  String v=value.trim();
  // Check conservative standalone ID and both package-relative/basename
  // forms in ordinary metadata values. Unknown metadata roles are refused
  // separately, so arbitrary URI/escaped reference interpretation is not used.
  return Pattern.compile("(?<![A-Za-z0-9_.-])"+Pattern.quote(id)+"(?![A-Za-z0-9_.-])").matcher(v).find()||
      v.contains(path)||v.contains(path.substring(path.lastIndexOf('/')+1));
 }
 private void requireOrdinaryOpfImageRole(String path)throws Exception{
  Document doc=get(opf);Element pkg=doc.getDocumentElement(),metadata=one(doc,O,"metadata"),manifest=one(doc,O,"manifest"),spine=one(doc,O,"spine");
  req("package".equals(pkg.getLocalName())&&roleChildren(pkg).equals(List.of(metadata,manifest,spine)),"Legacy guide or special OPF structure unsupported");
  roleAttrs(pkg,Set.of("version","unique-identifier","id","dir"),true);
  roleAttrs(metadata,Set.of("id"),false);roleAttrs(manifest,Set.of("id"),false);roleAttrs(spine,Set.of("id","page-progression-direction"),false);
  Map<String,Element> items=new LinkedHashMap<>(),ids=new HashMap<>();String target=null;
  for(Element e:roleChildren(manifest)){
   req(O.equals(e.getNamespaceURI())&&"item".equals(e.getLocalName())&&roleChildren(e).isEmpty(),"Unknown manifest role");
   roleAttrs(e,Set.of("id","href","media-type","properties","fallback","media-overlay"),false);
   String id=e.getAttribute("id");req(ordinaryId(id)&&items.put(id,e)==null,"Invalid manifest role ID");
   if(resolve(opf,e.getAttribute("href")).equals(path)){
    req(!e.getAttribute("href").contains("#")&&target==null&&e.getAttribute("properties").trim().isEmpty()&&!e.hasAttribute("fallback")&&!e.hasAttribute("media-overlay"),"Special image resource unsupported");target=id;
   }
   String props=e.getAttribute("properties").trim();
   req(props.isEmpty()||Arrays.stream(props.split("\\s+")).allMatch(x->Set.of("nav","cover-image").contains(x)),"Unknown manifest property role");
  }
  req(target!=null,"Not a manifest PNG");
  var nodes=doc.getElementsByTagName("*");for(int i=0;i<nodes.getLength();i++){
   Element e=(Element)nodes.item(i);if(e.hasAttribute("id")){
    String id=e.getAttribute("id");req(ordinaryId(id)&&ids.put(id,e)==null,"Ambiguous OPF role ID");
   }
  }
  String unique=pkg.getAttribute("unique-identifier");Element uniqueElement=ids.get(unique);
  req(uniqueElement!=null&&uniqueElement.getParentNode()==metadata&&D.equals(uniqueElement.getNamespaceURI())&&"identifier".equals(uniqueElement.getLocalName()),"Unknown package identifier role");
  for(var entry:items.entrySet()){
   Element e=entry.getValue();
   if(e.hasAttribute("fallback")){
    String ref=e.getAttribute("fallback");req(items.containsKey(ref)&&!ref.equals(target),"Image fallback role unsupported");
    Set<String> seen=new HashSet<>();String cursor=entry.getKey();
    while(items.get(cursor).hasAttribute("fallback")){
     req(seen.add(cursor),"Cyclic fallback role");cursor=items.get(cursor).getAttribute("fallback");req(items.containsKey(cursor),"Malformed fallback role");
    }
   }
   // SMIL/media overlays are outside the original supported format policy.
   req(!e.hasAttribute("media-overlay"),"Media-overlay role unsupported");
  }
  Set<String> spineRefs=new HashSet<>();for(Element e:roleChildren(spine)){
   req(O.equals(e.getNamespaceURI())&&"itemref".equals(e.getLocalName())&&roleChildren(e).isEmpty(),"Unknown spine role");
   roleAttrs(e,Set.of("id","idref","linear","properties"),false);
   String ref=e.getAttribute("idref");req(items.containsKey(ref)&&!ref.equals(target)&&spineRefs.add(ref)&&e.getAttribute("properties").trim().isEmpty(),"Special or repeated spine role unsupported");
   req(!e.hasAttribute("linear")||Set.of("yes","no").contains(e.getAttribute("linear")),"Malformed spine role");
  }
  for(Element e:roleChildren(metadata)){
   req(e.getElementsByTagName("*").getLength()==0,"Unknown nested metadata role");
   req(!roleValueReferences(e.getTextContent(),target,path),"Image metadata value role unsupported");
   if(D.equals(e.getNamespaceURI())){
    req(Set.of("identifier","title","language","creator","contributor","subject","description","publisher","date","type","format","coverage","rights").contains(e.getLocalName()),"Unknown resource metadata role");
    roleAttrs(e,Set.of("id","dir"),true);
   }else{
    req(O.equals(e.getNamespaceURI())&&"meta".equals(e.getLocalName()),"Unknown metadata role");
    // Explicit legacy name/content (including name=cover) is unsupported;
    // modern refines only permits a known ordinary DC metadata element.
    req(!e.hasAttribute("name")&&!e.hasAttribute("content"),"Legacy metadata role unsupported");
    roleAttrs(e,Set.of("id","property","refines","scheme","dir"),true);
    String prop=e.getAttribute("property");
    if(e.hasAttribute("scheme"))req(Set.of("marc:relators","onix:codelist5","onix:codelist15").contains(e.getAttribute("scheme"))&&!roleValueReferences(e.getAttribute("scheme"),target,path),"Unknown metadata scheme role");
    if(e.hasAttribute("refines")){
     String ref=e.getAttribute("refines");req(ref.startsWith("#")&&ordinaryId(ref.substring(1))&&!ref.substring(1).equals(target),"Image or malformed metadata refinement unsupported");
     Element refined=ids.get(ref.substring(1));req(refined!=null&&refined.getParentNode()==metadata&&D.equals(refined.getNamespaceURI())&&
       Set.of("role","file-as","display-seq","title-type","alternate-script","identifier-type").contains(prop),"Unknown metadata refinement role");
    }else req("dcterms:modified".equals(prop)&&!e.hasAttribute("scheme"),"Unknown metadata property role");
   }
  }
 }
 private static boolean coverSemantics(Element e){
  for(Node n=e;n instanceof Element;n=n.getParentNode()){
   String value=((Element)n).getAttributeNS("http://www.idpf.org/2007/ops","type").trim();
   if(Arrays.asList(value.split("\\s+")).contains("cover"))return true;
  }
  return false;
 }
 // CSS Images 4 permits strings as URLs inside image-set(), image()
 // and other image-valued functions; url() scanning alone does not prove
 // single use. This ordinary PNG authoring profile recognizes ONLY the
 // existing literal local url() grammar, with token boundaries, and no
 // other function syntax. Existing CSS validation/editing is unchanged.
 private static void noOtherCssFunction(String text,int start,int end){
  for(int i=start;i<end;i++){char c=text.charAt(i);req(c!='('&&c!=')',"Unsupported CSS function in ordinary image authoring");}
 }
 private void requireOrdinaryCssImageRole(String css,String selected,String text){
  checkCss(css,text); // existing escape/comment/remote/malformed-url refusal
  String basename=selected.substring(selected.lastIndexOf('/')+1);
  req(!text.toLowerCase(Locale.ROOT).contains(basename.toLowerCase(Locale.ROOT)),"Shared or ambiguous CSS image unsupported");
  for(int i=0;i<text.length();i++){
   char c=text.charAt(i);req(!Character.isISOControl(c)||c=='\t'||c=='\r'||c=='\n'||c=='\f',"Malformed CSS reference syntax");
  }
  int previous=0;var m=U.matcher(text);
  while(m.find()){
   noOtherCssFunction(text,previous,m.start());
   // Reject matching the url suffix of an unreviewed identifier such as
   // myurl(), or a nested/quoted/malformed URL token.
   req(m.start()>0&&":, \t\r\n\f".indexOf(text.charAt(m.start()-1))>=0&&
       (m.end()==text.length()||";,}! \t\r\n\f".indexOf(text.charAt(m.end()))>=0),"Unsupported CSS URL token");
   req(!resolve(css,m.group(2)).equals(selected),"Shared CSS image unsupported");previous=m.end();
  }
  noOtherCssFunction(text,previous,text.length());
 }
 private void requireOrdinaryImageReference(String chapter,String path)throws Exception{
  req(chapters().contains(chapter)&&safe(path)&&path.endsWith(".png"),"Not a chapter PNG");
  Map<String,String> types=resourceTypes();req("image/png".equals(types.get(path)),"Not a manifest PNG");
  requireOrdinaryOpfImageRole(path);
  // A cover navigation landmark may assign the role to the entire chapter
  // without any explicit cover-image manifest property.
  for(Element link:all(get(nav),X,"a"))if(link.hasAttribute("href")&&coverSemantics(link)){
   String target=resolve(nav,link.getAttribute("href"));
   req(!target.equals(chapter)&&!target.equals(path),"Cover navigation role unsupported");
  }
  int matches=0;
  for(var item:types.entrySet()){
   String p=item.getKey(),type=item.getValue();
   if("application/xhtml+xml".equals(type)){
    var nodes=get(p).getElementsByTagName("*");
    for(int i=0;i<nodes.getLength();i++){
     Element el=(Element)nodes.item(i);var attrs=el.getAttributes();
     for(int j=0;j<attrs.getLength();j++){
      Node attr=attrs.item(j);String n=attr.getLocalName(),v=attr.getNodeValue();
      if(Set.of("src","href","poster").contains(n)&&resolve(p,v).equals(path)){
       req(p.equals(chapter)&&"img".equals(el.getLocalName())&&"src".equals(attr.getNodeName())&&!v.contains("#")&&!coverSemantics(el),"Shared, indirect or cover image resource unsupported");matches++;
      }
     }
    }
   }else if("text/css".equals(type)){
    requireOrdinaryCssImageRole(p,path,s(files.get(p)));
   }
  }
  req(matches==1,"Unique direct chapter image required");
 }
 /** Capability for the current verified preview; the edit itself always
  * repeats all exact selection, role, pixel and package checks. */
 boolean ordinaryPngEligible(String chapter,String path,String digest){
  try{
   requireOrdinaryImageReference(chapter,path);byte[] original=files.get(path);
   req(EpubPng.sha(original).equals(digest),"Stale image selection"); // preview already decoded under the session lock
   long expanded=0,names=0;for(var en:files.entrySet()){expanded+=en.getValue().length;names+=en.getKey().length();}
   return expanded+2*names+512L*files.size()<=3*1024*1024;
  }catch(Exception refused){return false;}
 }
 /** Replace the one explicitly selected local PNG, retaining XHTML and path.
  * First slice preserves its dimensions and color type; a shared resource,
  * stale preview digest, same pixels or unsupported PNG is refused atomically. */
 public List<PreviewBlock> replacePng(String chapter,String path,String expectedSha,byte[] supplied)throws Exception{
  req(supplied!=null&&supplied.length<=EpubPng.ENCODED_CAP&&expectedSha!=null&&expectedSha.matches("[0-9a-f]{64}"),"Invalid PNG selection");
  byte[] candidate=supplied.clone();List<PreviewBlock> result=new ArrayList<>();
  transaction(()->{
   requireOrdinaryImageReference(chapter,path);byte[] original=files.get(path);req(EpubPng.sha(original).equals(expectedSha),"Stale image selection");
   EpubPng old=EpubPng.decode(original),next=EpubPng.decode(candidate);
   req(old.sameGeometry(next)&&!old.samePixels(next),"Image must have same dimensions/type and different pixels");
   // Restrict this first slice to small packages: preserve headroom for ZIP
   // metadata and OPF timestamp rewrite. No changes to the existing save path.
   long expanded=candidate.length;for(var en:files.entrySet())if(!en.getKey().equals(path))expanded+=en.getValue().length;
   long names=0;for(String name:files.keySet())names+=name.length();
   req(expanded+2*names+512L*files.size()<=3*1024*1024,"Image authoring package budget");
   files.put(path,candidate);result.addAll(richPreview(chapter));
   req(result.stream().filter(x->path.equals(x.resourcePath)&&Arrays.equals(candidate,x.png())).count()==1,"Replacement preview unavailable");
  });
  return List.copyOf(result);
 }
 /** UI owner guard around the already verified transaction. Roll back
  * if its picker/session expires or the commit notification fails. */
 void replacePngForUi(String chapter,String path,String digest,byte[] supplied,java.util.function.BooleanSupplier stillCurrent,java.util.function.BooleanSupplier commitOwner,Runnable changed)throws Exception{
  var old=new LinkedHashMap<>(files);String oldOpf=opf,oldNav=nav;
  try{req(stillCurrent.getAsBoolean(),"Image selection expired");replacePng(chapter,path,digest,supplied);req(stillCurrent.getAsBoolean()&&commitOwner.getAsBoolean(),"Image selection expired");changed.run();}
  catch(Exception|Error refused){files.clear();files.putAll(old);opf=oldOpf;nav=oldNav;throw refused;}
 }
 public static void main(String[] args)throws Exception{EpubEditor e=new EpubEditor(Paths.get(args[1]));switch(args[0]){case "validate"->System.out.println("PASS package policy: "+e.files.size()+" entries");case "demo"->{e.replaceText("OEBPS/one.xhtml","EPUB-EDIT-ME-001","Edited English — verified");e.replaceText("OEBPS/one.xhtml","اللغة العربية — اختبار","العربية — تعديل محفوظ");e.title("Fixture Book — edited");e.css("OEBPS/style.css","body { margin: 1em; } h1 { color: #172f54; } img { max-width: 100%; }");e.rename("OEBPS/one.xhtml","OEBPS/chapter-one.xhtml");e.rename("OEBPS/style.css","OEBPS/book.css");e.addChapter("OEBPS/three.xhtml","c3","الفصل الثالث","نص عربي جديد — English 123",true);e.removeChapter("OEBPS/two.xhtml");e.save(Paths.get(args[2]));}case "edit"->{e.replaceText(args[3],args[4],args[5]);e.save(Paths.get(args[2]));}case "resources"->{e.css("OEBPS/style.css","body { background-image: url('chart.png'); } img { max-width: 100%; }");e.rename("OEBPS/chart.png","OEBPS/figure.png");e.rename("OEBPS/one.xhtml","OEBPS/chapter-one.xhtml");e.save(Paths.get(args[2]));}case "rollback-test"->{var old=new LinkedHashMap<>(e.files);boolean failed=false;try{e.addChapter("OEBPS/bad.xhtml","c1","Bad","Bad",false);}catch(IllegalArgumentException ex){failed=true;}req(failed&&old.equals(e.files),"Rollback failed");System.out.println("PASS failed chapter insertion rolled back every part");}default->throw new IllegalArgumentException("Unknown operation");}}
}
