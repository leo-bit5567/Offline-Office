package org.example.officeshell;

import java.util.*;
import java.util.regex.*;
import org.w3c.dom.*;
import static org.example.officeshell.EpubEditor.*;

/** Selection-bound EPUB range authoring: preserve original text nodes and inline markup outside the edit. */
public final class EpubRichAuthoring {
 private final EpubEditor editor;
 private static final Set<String> BLOCKS=Set.of("p","h1","h2","h3","h4","h5","h6","li","blockquote","pre","td","th");
 private static final Set<String> INLINE=Set.of("a","span","strong","em","b","i","u","s","small","sub","sup","code","abbr","dfn","kbd","samp","var","mark","q","del","ins","br");
 private static final Set<String> FAMILIES=Set.of("keep","serif","sans-serif","monospace"),SIZES=Set.of("keep","0.85","1","1.25","1.5","2"),ALIGN=Set.of("keep","left","right","center","justify"),FORMAT=Set.of("keep","bold","italic","bold and italic","underline","strike","underline and strike");
 private static final String LINK_MARKER="data-oo-authoring";
 private static final Pattern CSS_LINE=Pattern.compile("^\\.(oo-author-[0-9]{1,6}) \\{(?: font-family: (serif|sans-serif|monospace);)?(?: font-size: (0\\.85|1|1\\.25|1\\.5|2)rem;)?(?: text-align: (left|right|center|justify);)?(?: text-decoration: (underline|line-through|underline line-through);)? \\}$");
 public static final class Paragraph {
  public final String chapter,digest,path,text,role,direction;public final boolean deletable;
  private Paragraph(String chapter,String digest,String path,String text,String role,String direction,boolean deletable){this.chapter=chapter;this.digest=digest;this.path=path;this.text=text;this.role=role;this.direction=direction;this.deletable=deletable;}
 }
 private record Span(Node node,int start,int end,boolean lineBreak){}
 private record Content(String text,List<Span> spans){}
 static final class Style {
  final String family,size,alignment,decoration;
  Style(String family,String size,String alignment,String decoration){this.family=family;this.size=size;this.alignment=alignment;this.decoration=decoration;}
  boolean empty(){return family==null&&size==null&&alignment==null&&decoration==null;}
  String rule(String name){return "."+name+" {"+(family==null?"":" font-family: "+family+";")+(size==null?"":" font-size: "+size+"rem;")+(alignment==null?"":" text-align: "+alignment+";")+(decoration==null?"":" text-decoration: "+decoration+";")+" }\n";}
 }
 static final class Visual {
  final String family,alignment;final float size;final boolean underline,strike;
  Visual(String family,float size,String alignment,boolean underline,boolean strike){this.family=family;this.size=size;this.alignment=alignment;this.underline=underline;this.strike=strike;}
 }
 EpubRichAuthoring(EpubEditor editor){this.editor=editor;}
 private Document chapter(String name)throws Exception{req(editor.chapters().contains(name),"Select a chapter");return editor.get(name);}
 private static boolean collect(Node n,StringBuilder text,List<Span> out,int depth,int[] nodes){
  req(depth<=64&&++nodes[0]<=4096,"Paragraph structure budget");
  if(n.getNodeType()==Node.TEXT_NODE){String value=n.getNodeValue();int start=text.length();req(value.length()<=10000-start,"Paragraph text budget");text.append(value);if(!value.isEmpty())out.add(new Span(n,start,text.length(),false));return true;}
  if(n instanceof Element){Element el=(Element)n;if(!INLINE.contains(el.getLocalName())||!X.equals(el.getNamespaceURI()))return false;
   if("br".equals(el.getLocalName())){req(text.length()<10000,"Paragraph text budget");int start=text.length();text.append('\n');out.add(new Span(n,start,start+1,true));return true;}
  }else if(n.getNodeType()!=Node.COMMENT_NODE)return false;
  for(Node c=n.getFirstChild();c!=null;c=c.getNextSibling())if(!collect(c,text,out,depth+1,nodes))return false;return true;
 }
 private static Content contents(Element block){StringBuilder text=new StringBuilder();List<Span> out=new ArrayList<>();int[] nodes={0};for(Node n=block.getFirstChild();n!=null;n=n.getNextSibling())if(!collect(n,text,out,0,nodes))return null;return new Content(text.toString(),List.copyOf(out));}
 private static boolean deletable(Element el){var all=el.getElementsByTagName("*");List<Element> nodes=new ArrayList<>();nodes.add(el);for(int i=0;i<all.getLength();i++)nodes.add((Element)all.item(i));
  for(Element e:nodes){if(Set.of("a","img","ruby").contains(e.getLocalName()))return false;var at=e.getAttributes();for(int i=0;i<at.getLength();i++){Node a=at.item(i);String k=a.getLocalName();if(!Set.of("class","dir","lang").contains(k)&&!javax.xml.XMLConstants.XMLNS_ATTRIBUTE_NS_URI.equals(a.getNamespaceURI()))return false;}}
  return Set.of("p","h1","h2","h3","h4","h5","h6","blockquote").contains(el.getLocalName());
 }
 private static String direction(Element e){for(Node n=e;n instanceof Element;n=n.getParentNode()){String dir=((Element)n).getAttribute("dir");if(Set.of("ltr","rtl").contains(dir))return dir;}return "auto";}
 private static void walk(Node n,String path,String chapter,String digest,List<Paragraph> out,int[] limits,int depth){
  req(depth<=64&&++limits[0]<=8192,"Chapter editor structure budget");if(n instanceof Element&&BLOCKS.contains(n.getLocalName())){
   Content c=null;try{c=contents((Element)n);}catch(IllegalArgumentException overBudget){/* allow smaller descendant blocks */}
   if(c!=null&&!c.text().isBlank()){req(out.size()<512&&limits[1]<=262144-c.text().length(),"Chapter editor text budget");limits[1]+=c.text().length();out.add(new Paragraph(chapter,digest,path,c.text(),n.getLocalName(),direction((Element)n),deletable((Element)n)));return;}
  }
  int i=0;for(Node c=n.getFirstChild();c!=null;c=c.getNextSibling())walk(c,path+"/"+(i++),chapter,digest,out,limits,depth+1);
 }
 public List<Paragraph> paragraphs(String chapter)throws Exception{Document d=chapter(chapter);List<Paragraph> out=new ArrayList<>();walk(one(d,X,"body"),"",chapter,EpubPng.sha(editor.files.get(chapter)),out,new int[2],0);return List.copyOf(out);}
 private Element selected(Document d,Paragraph selection)throws Exception{
  req(selection!=null&&selection.digest.equals(EpubPng.sha(editor.files.get(selection.chapter))),"Chapter changed; select the current paragraph");Node n=one(d,X,"body");req(selection.path.matches("(?:/[0-9]{1,5}){1,64}"),"Invalid paragraph selection");
  for(String part:selection.path.substring(1).split("/")){n=n.getChildNodes().item(Integer.parseInt(part));req(n!=null,"Paragraph selection expired");}
  req(n instanceof Element&&BLOCKS.contains(n.getLocalName()),"Paragraph selection expired");Content c=contents((Element)n);req(c!=null&&c.text().equals(selection.text),"Paragraph selection expired");return (Element)n;
 }
 private static boolean boundary(String text,int index){return index>=0&&index<=text.length()&&!(index>0&&index<text.length()&&Character.isHighSurrogate(text.charAt(index-1))&&Character.isLowSurrogate(text.charAt(index)));}
 private static void validateText(String value){req(value!=null&&value.length()<=10000,"Replacement text limit");for(int i=0;i<value.length();){int c=value.codePointAt(i);req(c==9||c==10||c==13||c>=0x20&&c<=0xd7ff||c>=0xe000&&c<=0xfffd||c>=0x10000&&c<=0x10ffff,"Invalid XML text");i+=Character.charCount(c);}}
 private static String nullable(String key){return "keep".equals(key)?null:key;}
 private static String decoration(String formatting){return switch(formatting){case "underline"->"underline";case "strike"->"line-through";case "underline and strike"->"underline line-through";default->null;};}
 public void editRange(Paragraph selection,int start,int end,boolean replace,String replacement,String formatting,String family,String size,String alignment)throws Exception{
  req(selection!=null&&FORMAT.contains(formatting)&&FAMILIES.contains(family)&&SIZES.contains(size)&&ALIGN.contains(alignment),"Unknown formatting choice");req(boundary(selection.text,start)&&boundary(selection.text,end)&&end>=start,"Select a complete Unicode text range");if(replace){validateText(replacement);req(!replacement.contains("\n")&&!replacement.contains("\r"),"Use a separate paragraph for new lines");}
  Style inline=new Style(nullable(family),nullable(size),null,decoration(formatting)),para=new Style(null,null,nullable(alignment),null);boolean strong=formatting.equals("bold")||formatting.equals("bold and italic"),italic=formatting.equals("italic")||formatting.equals("bold and italic");
  boolean rangeAction=replace||strong||italic||!inline.empty();req(rangeAction||!para.empty(),"Choose an edit or paragraph alignment");req(!rangeAction||start<end,"Select some text to change");
  editor.transaction(()->{
   Document d=chapter(selection.chapter);Element block=selected(d,selection);Content content=contents(block);List<Span> affected=content.spans().stream().filter(s->s.start()<end&&s.end()>start).collect(java.util.stream.Collectors.toList());
   req(!rangeAction||affected.stream().anyMatch(s->!s.lineBreak()),"Select text, not only a line break");if(replace){req(affected.stream().noneMatch(Span::lineBreak),"A replacement cannot cross an existing explicit line break");req(content.text().length()-(end-start)+replacement.length()<=10000,"Resulting paragraph text limit");}
   List<Element> liveLinks=new ArrayList<>();if(replace){var links=block.getElementsByTagNameNS(X,"a");for(int i=0;i<links.getLength();i++){Element link=(Element)links.item(i);if(link.hasAttribute("href")&&!link.getTextContent().isBlank())liveLinks.add(link);}}
   String inlineClass=inline.empty()?null:appendStyle(d,selection.chapter,inline);String paraClass=para.empty()?null:appendStyle(d,selection.chapter,para);if(paraClass!=null)addClass(block,paraClass);
   boolean first=true;for(Span span:affected){if(!rangeAction||span.lineBreak())continue;Text text=(Text)span.node();int a=Math.max(0,start-span.start()),b=Math.min(text.getLength(),end-span.start());if(a>=b)continue;
    if(b<text.getLength())text.splitText(b);Text selected=a==0?text:text.splitText(a);
    if(replace){selected.setData(first?replacement:"");}first=false;
    if(selected.getLength()>0){Node current=selected;if(inlineClass!=null){Element wrapper=d.createElementNS(X,"span");wrapper.setAttribute("class",inlineClass);current=wrap(current,wrapper);}if(italic)current=wrap(current,d.createElementNS(X,"em"));if(strong)wrap(current,d.createElementNS(X,"strong"));}
   }
   for(Element link:liveLinks)req(!link.getTextContent().isBlank(),"Replacement would empty an existing hyperlink; edit its linked text directly");
   editor.put(selection.chapter,d);new EpubAuthoring(editor).checkBudget();
  });
 }
 private static Node wrap(Node selected,Element wrapper){Node parent=selected.getParentNode();parent.replaceChild(wrapper,selected);wrapper.appendChild(selected);return wrapper;}
 private static void addClass(Element el,String name){String old=el.getAttribute("class").trim();el.setAttribute("class",old.isEmpty()?name:old+" "+name);}
 public void deleteParagraph(Paragraph selection)throws Exception{editor.transaction(()->{Document d=chapter(selection.chapter);Element block=selected(d,selection);req(deletable(block),"Paragraph has links, anchors or semantic content; edit its text instead");block.getParentNode().removeChild(block);editor.put(selection.chapter,d);new EpubAuthoring(editor).checkBudget();});}
 private static LinkedHashMap<String,Style> parseStyles(String css){LinkedHashMap<String,Style> result=new LinkedHashMap<>();if(css.length()>131072)return null;for(String line:css.split("\\n",-1)){if(line.isEmpty())continue;Matcher m=CSS_LINE.matcher(line);if(!m.matches())return null;Style style=new Style(m.group(2),m.group(3),m.group(4),m.group(5));if(style.empty()||result.put(m.group(1),style)!=null||result.size()>1024)return null;}return result;}
 private static boolean styleLink(Element link){return "stylesheet".equals(link.getAttribute("rel"))&&"1".equals(link.getAttribute(LINK_MARKER))&&link.hasAttribute("href");}
 private String appendStyle(Document d,String chapter,Style style)throws Exception{
  String path=null;for(Element link:all(d,X,"link"))if(styleLink(link)&&link.getParentNode()==one(d,X,"head")){
   String candidate=resolve(chapter,link.getAttribute("href"));if(candidate.matches("(?:[A-Za-z0-9._/-]+/)?office-style-[0-9]+\\.css")&&editor.files.containsKey(candidate)&&parseStyles(s(editor.files.get(candidate)))!=null)path=candidate;
  }
  if(path==null){path=EpubAuthoring.uniquePath(editor,dir(chapter),"office-style-",".css");Document op=editor.get(editor.opf);Element item=op.createElementNS(O,"item");item.setAttribute("id",EpubAuthoring.uniqueId(op,"office-style-"));item.setAttribute("href",relative(editor.opf,path));item.setAttribute("media-type","text/css");one(op,O,"manifest").appendChild(item);editor.put(editor.opf,op);
   Element link=d.createElementNS(X,"link");link.setAttribute("rel","stylesheet");link.setAttribute("type","text/css");link.setAttribute("href",relative(chapter,path));link.setAttribute(LINK_MARKER,"1");one(d,X,"head").appendChild(link);editor.files.put(path,b(""));
  }
  String css=s(editor.files.get(path));Map<String,Style> parsed=parseStyles(css);req(parsed!=null&&parsed.size()<1024,"Authoring stylesheet budget");
  // Existing exact rule can be reused, avoiding redundant classes/ZIP growth.
  for(var e:parsed.entrySet())if(e.getValue().rule(e.getKey()).equals(style.rule(e.getKey())))return e.getKey();
  Set<String> occupied=new HashSet<>();Pattern classToken=Pattern.compile("oo-author-[0-9]{1,6}");
  byte[] pending=xml(d);req(pending.length<=ENTRY,"Chapter entry budget");scanClasses(s(pending),classToken,occupied);
  for(var e:editor.files.entrySet())if(e.getKey().endsWith(".xhtml")||e.getKey().endsWith(".css"))scanClasses(s(e.getValue()),classToken,occupied);
  String name=null;for(int i=1;i<=16384;i++){String candidate="oo-author-"+i;if(!occupied.contains(candidate)){name=candidate;break;}}
  req(name!=null,"Authoring style class budget");String updated=css+style.rule(name);req(parseStyles(updated)!=null,"Authoring stylesheet budget");editor.files.put(path,b(updated));return name;
 }
 private static void scanClasses(String value,Pattern pattern,Set<String> occupied){Matcher m=pattern.matcher(value);while(m.find()){occupied.add(m.group());req(occupied.size()<=16384,"Authoring class scan budget");}}
 static LinkedHashMap<String,Style> readStyles(EpubEditor editor,String chapter,Document d)throws Exception{
  LinkedHashMap<String,Style> all=new LinkedHashMap<>();for(Element link:all(d,X,"link"))if(styleLink(link)&&link.getParentNode()==one(d,X,"head")){
   String path=resolve(chapter,link.getAttribute("href"));if(!path.matches("(?:[A-Za-z0-9._/-]+/)?office-style-[0-9]+\\.css")||!editor.files.containsKey(path))continue;Map<String,Style> parsed=parseStyles(s(editor.files.get(path)));if(parsed!=null)for(var e:parsed.entrySet()){all.remove(e.getKey());all.put(e.getKey(),e.getValue());}
  }return all;
 }
 static Visual visual(Node node,Map<String,Style> styles){List<Element> parents=new ArrayList<>();for(Node n=node.getParentNode();n instanceof Element;n=n.getParentNode())parents.add((Element)n);Collections.reverse(parents);
  String family=null,align=null;float size=0f;boolean underline=false,strike=false;
  for(Element e:parents){underline|="u".equals(e.getLocalName());strike|="s".equals(e.getLocalName())||"del".equals(e.getLocalName());Set<String> classes=new HashSet<>(Arrays.asList(e.getAttribute("class").split("\\s+")));
   if(e.hasAttribute("class"))for(var entry:styles.entrySet())if(classes.contains(entry.getKey())){Style rule=entry.getValue();if(rule.family!=null)family=rule.family;if(rule.size!=null)size=Float.parseFloat(rule.size);if(rule.alignment!=null)align=rule.alignment;if(rule.decoration!=null){underline|=rule.decoration.contains("underline");strike|=rule.decoration.contains("line-through");}}
  }return new Visual(family,size,align,underline,strike);
 }
}
