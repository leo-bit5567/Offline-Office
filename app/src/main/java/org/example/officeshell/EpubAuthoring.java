package org.example.officeshell;

import java.util.*;
import org.w3c.dom.*;
import static org.example.officeshell.EpubEditor.*;

/** Direct, selection-bound authoring. Never flatten an XHTML chapter or discard inline markup. */
public final class EpubAuthoring {
 private final EpubEditor editor;
 private static final Set<String> BLOCK=Set.of("p","h1","h2","h3","h4","h5","h6","li","blockquote","pre","td","th");
 private static final Set<String> RENAME=Set.of("p","h1","h2","h3","h4","h5","h6");
 private static final Set<String> SKIP=Set.of("img","br","hr","ruby","rt","rp");
 EpubAuthoring(EpubEditor editor){this.editor=editor;}
 public static final class Run {
  public final String chapter,digest,path,text,block,direction;
  public final boolean headingEligible;
  Run(String chapter,String digest,String path,String text,String block,String direction,boolean headingEligible){this.chapter=chapter;this.digest=digest;this.path=path;this.text=text;this.block=block;this.direction=direction;this.headingEligible=headingEligible;}
 }
 private Document chapter(String chapter)throws Exception{req(editor.chapters().contains(chapter),"Select a chapter");return editor.get(chapter);}
 private static Element nearestBlock(Node node){for(Node n=node.getParentNode();n instanceof Element;n=n.getParentNode())if(BLOCK.contains(n.getLocalName()))return (Element)n;return null;}
 private static String direction(Node node){for(Node n=node.getParentNode();n instanceof Element;n=n.getParentNode()){String d=((Element)n).getAttribute("dir");if(d.equals("rtl")||d.equals("ltr"))return d;}return "auto";}
 private static boolean simpleBlock(Node text,Element block){return block!=null&&RENAME.contains(block.getLocalName())&&block.getFirstChild()==text&&block.getLastChild()==text;}
 private static void walk(Node node,String path,String chapter,String digest,List<Run> out,int depth,int[] budget)throws Exception{
  req(depth<=64&&++budget[0]<=8192,"Direct editor chapter exceeds node budget");
  if(node instanceof Element&&SKIP.contains(node.getLocalName()))return;
  if(node.getNodeType()==Node.TEXT_NODE&&!node.getNodeValue().trim().isEmpty()){
   String value=node.getNodeValue();Element block=nearestBlock(node);
   if(value.length()<=10000&&block!=null){
    req(out.size()<1024&&budget[1]<=262144-value.length(),"Direct editor chapter exceeds text budget");budget[1]+=value.length();
    out.add(new Run(chapter,digest,path,value,block.getLocalName(),direction(node),simpleBlock(node,block)));
   }
  }
  int i=0;for(Node child=node.getFirstChild();child!=null;child=child.getNextSibling())walk(child,path+"/"+(i++),chapter,digest,out,depth+1,budget);
 }
 public List<Run> runs(String chapter)throws Exception{
  Document d=chapter(chapter);List<Run> out=new ArrayList<>();walk(one(d,X,"body"),"",chapter,EpubPng.sha(editor.files.get(chapter)),out,0,new int[2]);return List.copyOf(out);
 }
 private Node selected(Document d,Run run)throws Exception{
  req(run!=null&&EpubPng.sha(editor.files.get(run.chapter)).equals(run.digest),"Chapter changed; select the updated text");
  Node n=one(d,X,"body");req(run.path.matches("(?:/[0-9]{1,5}){1,64}"),"Invalid text selection");
  for(String index:run.path.substring(1).split("/")){int i=Integer.parseInt(index);n=n.getChildNodes().item(i);req(n!=null,"Text selection expired");}
  req(n.getNodeType()==Node.TEXT_NODE&&Objects.equals(n.getNodeValue(),run.text)&&nearestBlock(n)!=null,"Text selection expired");return n;
 }
 private static void text(String text){req(text!=null&&text.length()<=10000,"Text exceeds 10,000 characters");for(int i=0;i<text.length();){int c=text.codePointAt(i);req(c==9||c==10||c==13||c>=0x20&&c<=0xD7FF||c>=0xE000&&c<=0xFFFD||c>=0x10000&&c<=0x10FFFF,"Invalid XML text");i+=Character.charCount(c);}}
 private static void style(String tag){req(RENAME.contains(tag),"Unknown paragraph style");}
 private static void validateDir(String direction){req(Set.of("auto","ltr","rtl").contains(direction),"Invalid writing direction");}
 private static void setDirection(Element e,String direction){if(!"auto".equals(direction))e.setAttribute("dir",direction);else e.removeAttribute("dir");}
 static String uniquePath(EpubEditor editor,String folder,String stem,String extension){
  for(int n=1;n<=512;n++){String path=folder+stem+n+extension;if(editor.files.keySet().stream().noneMatch(p->p.equalsIgnoreCase(path)))return path;}throw new IllegalArgumentException("Resource name budget");
 }
 static String uniqueId(Document op,String stem){Set<String> used=new HashSet<>();var nodes=op.getElementsByTagName("*");for(int i=0;i<nodes.getLength();i++){Element e=(Element)nodes.item(i);if(e.hasAttribute("id"))used.add(e.getAttribute("id"));}for(int i=1;i<=1024;i++){String id=stem+i;if(!used.contains(id))return id;}throw new IllegalArgumentException("Resource ID budget");}
 public void edit(Run run,String value,String tag,String direction,String emphasis)throws Exception{
  text(value);req(BLOCK.contains(tag),"Unknown text block");validateDir(direction);req(Set.of("none","strong","em","both","remove").contains(emphasis),"Unknown emphasis");
  editor.transaction(()->{
   Document d=chapter(run.chapter);Node n=selected(d,run);Element block=nearestBlock(n);
   if(!tag.equals(block.getLocalName())||!direction.equals("auto")){
    req(simpleBlock(n,block),"Changing heading or direction requires a plain paragraph");
    if(!tag.equals(block.getLocalName())){
     style(tag);Element renamed=d.createElementNS(X,tag);var attrs=block.getAttributes();for(int i=0;i<attrs.getLength();i++){Attr a=(Attr)attrs.item(i);renamed.setAttributeNS(a.getNamespaceURI(),a.getName(),a.getValue());}
     block.replaceChild(d.createTextNode(value),n);n=block.getFirstChild();block.removeChild(n);renamed.appendChild(n);block.getParentNode().replaceChild(renamed,block);block=renamed;
    }
    if(!"auto".equals(direction))setDirection(block,direction);
   }
   n.setNodeValue(value);
   if("remove".equals(emphasis)){
    boolean removed=false;while(n.getParentNode() instanceof Element){Element parent=(Element)n.getParentNode();
     if(!Set.of("strong","em","b","i").contains(parent.getLocalName()))break;
     req(parent.getAttributes().getLength()==0&&parent.getFirstChild()==n&&parent.getLastChild()==n,"Shared or attributed emphasis cannot be removed without affecting other text");
     parent.removeChild(n);parent.getParentNode().replaceChild(n,parent);removed=true;
    }req(removed,"No simple emphasis on this text run");
   }else if(!"none".equals(emphasis)&&!value.isEmpty()){
    Node parent=n.getParentNode();Element outer=d.createElementNS(X,"em".equals(emphasis)?"em":"strong");parent.replaceChild(outer,n);
    if("both".equals(emphasis)){Element inner=d.createElementNS(X,"em");outer.appendChild(inner);inner.appendChild(n);}else outer.appendChild(n);
   }
   editor.put(run.chapter,d);checkBudget();
  });
 }
 public void appendParagraph(String chapter,String value,String tag,String direction,String emphasis)throws Exception{
  text(value);style(tag);validateDir(direction);req(!value.trim().isEmpty()&&Set.of("none","strong","em","both").contains(emphasis),"Enter paragraph text");
  editor.transaction(()->{Document d=chapter(chapter);Element p=d.createElementNS(X,tag);setDirection(p,direction);Element target=p;
   if("strong".equals(emphasis)||"both".equals(emphasis)){Element e=d.createElementNS(X,"strong");target.appendChild(e);target=e;}
   if("em".equals(emphasis)||"both".equals(emphasis)){Element e=d.createElementNS(X,"em");target.appendChild(e);target=e;}
   String[] lines=value.split("\\R",-1);for(int i=0;i<lines.length;i++){if(i>0)target.appendChild(d.createElementNS(X,"br"));target.appendChild(d.createTextNode(lines[i]));}one(d,X,"body").appendChild(p);editor.put(chapter,d);checkBudget();});
 }
 public String addChapter(String title,String content,boolean rtl)throws Exception{
  text(title);text(content);req(!title.trim().isEmpty(),"Enter a chapter title");String path=uniquePath(editor,dir(editor.opf),"chapter-",".xhtml");
  editor.transaction(()->{
   Document chapter=parse(b("<html xmlns='"+X+"' xml:lang='"+(rtl?"ar":"en")+"' dir='"+(rtl?"rtl":"ltr")+"'><head><title/></head><body><h1/></body></html>"));one(chapter,X,"title").setTextContent(title);one(chapter,X,"h1").setTextContent(title);Element body=one(chapter,X,"body");
   for(String line:content.split("\\R",-1)){Element p=chapter.createElementNS(X,"p");if(line.isEmpty())p.appendChild(chapter.createElementNS(X,"br"));else p.appendChild(chapter.createTextNode(line));body.appendChild(p);}editor.put(path,chapter);
   Document op=editor.get(editor.opf);String id=uniqueId(op,"chapter-");Element item=op.createElementNS(O,"item");item.setAttribute("id",id);item.setAttribute("href",relative(editor.opf,path));item.setAttribute("media-type","application/xhtml+xml");one(op,O,"manifest").appendChild(item);Element ref=op.createElementNS(O,"itemref");ref.setAttribute("idref",id);one(op,O,"spine").appendChild(ref);editor.put(editor.opf,op);
   Document nav=editor.get(editor.nav);Element list=tocList(nav),li=nav.createElementNS(X,"li"),a=nav.createElementNS(X,"a");a.setAttribute("href",relative(editor.nav,path));a.setTextContent(title);li.appendChild(a);list.appendChild(li);editor.put(editor.nav,nav);checkBudget();
  });return path;
 }
 public void setMetadata(String field,String value)throws Exception{
  req(Set.of("creator","language","description","publisher","subject").contains(field),"Unsupported metadata field");text(value);req(!value.trim().isEmpty(),"Enter metadata");
  if("language".equals(field))req(value.matches("[A-Za-z]{2,8}(?:-[A-Za-z0-9]{1,8}){0,5}"),"Enter a language tag such as en or ar");
  editor.transaction(()->{Document op=editor.get(editor.opf);Element metadata=one(op,O,"metadata");List<Element> matching=all(op,D,field);req(matching.size()<=1,"Multiple metadata entries; not replaced automatically");
   Element e;if(matching.isEmpty()){e=op.createElementNS(D,"dc:"+field);metadata.appendChild(e);}else{e=matching.get(0);req(e.getParentNode()==metadata&&e.getElementsByTagName("*").getLength()==0,"Complex metadata entry");}
   e.setTextContent(value);editor.put(editor.opf,op);checkBudget();});
 }
 public void renameChapter(String chapter,String title)throws Exception{
  text(title);req(!title.trim().isEmpty(),"Enter a chapter title");editor.transaction(()->{Document d=chapter(chapter),nav=editor.get(editor.nav);Element head=one(d,X,"title");req(head.getElementsByTagName("*").getLength()==0,"Complex title");
   List<Element> matches=new ArrayList<>();for(Element e:all(nav,X,"a")){String href=e.getAttribute("href");if(!href.contains("#")&&resolve(editor.nav,href).equals(chapter)){
    for(Node n=e;n instanceof Element;n=n.getParentNode())if("nav".equals(n.getLocalName())&&Arrays.asList(((Element)n).getAttributeNS("http://www.idpf.org/2007/ops","type").split("\\s+")).contains("toc")){matches.add(e);break;}
   }}req(matches.size()==1&&matches.get(0).getElementsByTagName("*").getLength()==0,"Single simple table of contents title required");
   head.setTextContent(title);matches.get(0).setTextContent(title);editor.put(chapter,d);editor.put(editor.nav,nav);checkBudget();});
 }
 private static Element toc(Document nav){List<Element> matches=all(nav,X,"nav").stream().filter(e->Arrays.asList(e.getAttributeNS("http://www.idpf.org/2007/ops","type").split("\\s+")).contains("toc")).collect(java.util.stream.Collectors.toList());req(matches.size()==1,"Single table of contents required");return matches.get(0);}
 private static Element tocList(Document nav){Element result=null;for(Node n=toc(nav).getFirstChild();n!=null;n=n.getNextSibling())if(n instanceof Element&&"ol".equals(n.getLocalName())){req(result==null,"Complex table of contents");result=(Element)n;}req(result!=null,"Missing table of contents list");return result;}
 private List<Element> tocLinks(Document nav,List<String> chapters){Element toc=tocList(nav);List<Element> links=new ArrayList<>();var values=toc.getElementsByTagNameNS(X,"a");for(int i=0;i<values.getLength();i++)links.add((Element)values.item(i));req(links.size()==chapters.size(),"Complex table of contents entries");
  for(int i=0;i<links.size();i++){String href=links.get(i).getAttribute("href");req(!href.contains("#")&&resolve(editor.nav,href).equals(chapters.get(i)),"Table of contents order differs from spine");}return links;
 }
 private static Element simpleNavLeaf(Element link){Node parent=link.getParentNode();req(parent instanceof Element&&"li".equals(parent.getLocalName())&&parent.getParentNode() instanceof Element&&"ol".equals(parent.getParentNode().getLocalName()),"Table of contents entry is not an ordinary leaf");
  for(Node n=parent.getFirstChild();n!=null;n=n.getNextSibling())if(n instanceof Element)req(n==link,"Nested or compound navigation entry");else if(n.getNodeType()==Node.TEXT_NODE)req(n.getNodeValue().trim().isEmpty(),"Compound navigation label");return (Element)parent;
 }
 /** Move only adjacent sibling leaf entries, preserving all other nested navigation and the original spine attributes. */
 public void moveChapter(String chapter,int direction)throws Exception{
  req(direction==1||direction==-1,"Invalid chapter direction");editor.transaction(()->{
   List<String> chapters=editor.chapters();int from=chapters.indexOf(chapter),to=from+direction;req(from>=0&&to>=0&&to<chapters.size(),"No chapter in that direction");
   Document op=editor.get(editor.opf);Element spine=one(op,O,"spine");List<Element> refs=all(op,O,"itemref");req(refs.size()==chapters.size()&&refs.get(from).getParentNode()==spine&&refs.get(to).getParentNode()==spine,"Complex spine");
   Document nav=editor.get(editor.nav);List<Element> links=tocLinks(nav,chapters);Element first=simpleNavLeaf(links.get(from)),second=simpleNavLeaf(links.get(to));req(first.getParentNode()==second.getParentNode(),"Move within sibling chapters only; this boundary contains a section");Node list=first.getParentNode();
   if(direction<0){spine.insertBefore(refs.get(from),refs.get(to));list.insertBefore(first,second);}else{spine.insertBefore(refs.get(to),refs.get(from));list.insertBefore(second,first);}
   editor.put(editor.opf,op);editor.put(editor.nav,nav);checkBudget();
  });
 }
 /** A chapter can be removed only with its own leaf navigation and without dangling package or content references. */
 public void removeChapter(String chapter)throws Exception{editor.transaction(()->{
  List<String> chapters=editor.chapters();int index=chapters.indexOf(chapter);req(index>=0&&chapters.size()>1,"Keep at least one chapter");Document op=editor.get(editor.opf),nav=editor.get(editor.nav);Element leaf=simpleNavLeaf(tocLinks(nav,chapters).get(index));
  // Removing the last leaf of a nested TOC section would leave an invalid empty list.
  int siblings=0;for(Node n=leaf.getParentNode().getFirstChild();n!=null;n=n.getNextSibling())if(n instanceof Element)siblings++;req(siblings>1,"Cannot remove the only chapter in this section");
  Element item=null;for(Element e:all(op,O,"item"))if(resolve(editor.opf,e.getAttribute("href")).equals(chapter)){req(item==null,"Ambiguous manifest chapter");item=e;}req(item!=null&&"application/xhtml+xml".equals(item.getAttribute("media-type")),"Not an ordinary chapter");String id=item.getAttribute("id");
  req(!item.hasAttribute("fallback")&&!item.hasAttribute("media-overlay")&&item.getAttribute("properties").isBlank(),"Special chapter resource cannot be removed");List<Element> refs=all(op,O,"itemref");req(refs.size()==chapters.size()&&id.equals(refs.get(index).getAttribute("idref")),"Spine changed");
  Element selected=refs.get(index);req(!selected.hasAttribute("id"),"Referenced spine item cannot be removed");var nodes=op.getElementsByTagName("*");for(int i=0;i<nodes.getLength();i++){Element e=(Element)nodes.item(i);if(e==item||e==selected)continue;for(String a:List.of("fallback","media-overlay","idref"))req(!id.equals(e.getAttribute(a)),"Chapter has package references");String ref=e.getAttribute("refines");req(!ref.equals("#"+id)&&!ref.startsWith(relative(editor.opf,chapter)),"Chapter has metadata references");}
  leaf.getParentNode().removeChild(leaf);selected.getParentNode().removeChild(selected);item.getParentNode().removeChild(item);editor.files.remove(chapter);editor.put(editor.opf,op);editor.put(editor.nav,nav);checkBudget();
 });}
 public void appendImage(String chapter,String alt,byte[] candidate)throws Exception{
  text(alt);req(alt.length()<=512,"Image description too long");EpubPng.decode(candidate);byte[] png=candidate.clone();
  editor.transaction(()->{Document d=chapter(chapter),op=editor.get(editor.opf);String image=uniquePath(editor,dir(chapter),"image-",".png"),id=uniqueId(op,"image-");
   editor.files.put(image,png);Element item=op.createElementNS(O,"item");item.setAttribute("id",id);item.setAttribute("media-type","image/png");item.setAttribute("href",relative(editor.opf,image));one(op,O,"manifest").appendChild(item);
   Element p=d.createElementNS(X,"p"),img=d.createElementNS(X,"img");img.setAttribute("src",relative(chapter,image));img.setAttribute("alt",alt);p.appendChild(img);one(d,X,"body").appendChild(p);editor.put(chapter,d);editor.put(editor.opf,op);checkBudget();
  });
 }
 /** Check actual compressed output budget before committing. No temporary output or provider write. */
 void checkBudget()throws Exception{
  long expanded=0;req(editor.files.size()<=512,"Resource count budget");for(byte[] value:editor.files.values()){expanded+=value.length;req(value.length<=ENTRY&&expanded<=EXP,"Expanded book budget");}
  final long[] count={0};try(var zip=new java.util.zip.ZipOutputStream(new java.io.OutputStream(){public void write(int b){count[0]++;req(count[0]<MAX-4096,"Book exceeds compressed save limit");}public void write(byte[] b,int off,int len){count[0]+=len;req(count[0]<MAX-4096,"Book exceeds compressed save limit");}})){
   for(var part:editor.files.entrySet()){zip.putNextEntry(new java.util.zip.ZipEntry(part.getKey()));zip.write(part.getValue());zip.closeEntry();}
  }
 }
}
