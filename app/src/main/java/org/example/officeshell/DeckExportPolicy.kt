package org.example.officeshell
import java.io.File
import java.io.StringReader
import java.nio.ByteBuffer
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.xml.sax.InputSource
object DeckExportPolicy {
 private const val P="http://schemas.openxmlformats.org/presentationml/2006/main"
 private const val A="http://schemas.openxmlformats.org/drawingml/2006/main"
 private const val R="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
 private const val REL="http://schemas.openxmlformats.org/package/2006/relationships"
 private const val XML="http://www.w3.org/XML/1998/namespace"
 private val slide=Regex("ppt/slides/slide[0-9]+\\.xml")
 private val text=Regex("(<a:t(?:\\s[^<>]*)?>)([^<>]*)(</a:t\\s*>)")
 private fun utf(b:ByteArray)=Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b)).toString()
 private fun parse(s:String):Element {require(!s.contains("<!DOCTYPE",true)&&!s.contains("<!ENTITY",true)&&'\u0000' !in s){"Unsafe slide XML"};try{val f=DocumentBuilderFactory.newInstance();f.isNamespaceAware=true;f.isExpandEntityReferences=false;val b=f.newDocumentBuilder();b.setEntityResolver{_,_->throw org.xml.sax.SAXException("External entity forbidden")};return b.parse(InputSource(StringReader(s))).documentElement}catch(e:Exception){throw IllegalArgumentException("Malformed XML",e)}}
 private fun children(e:Element?,ns:String,name:String):List<Element> = if(e==null) emptyList() else (0 until e.childNodes.length).mapNotNull{e.childNodes.item(it) as? Element}.filter{it.namespaceURI==ns&&it.localName==name}
 private fun one(e:Element?,ns:String,name:String)=children(e,ns,name).singleOrNull()
 private fun nodes(e:Element,ns:String,name:String):List<Element>{val n=e.getElementsByTagNameNS(ns,name);return (0 until n.length).map{n.item(it) as Element}}
 private fun linked(e:Element?)=e!=null&&(nodes(e,A,"hlinkClick").isNotEmpty()||nodes(e,A,"hlinkMouseOver").isNotEmpty())
 private data class SlideInfo(val all:List<Element>,val eligible:Set<Int>)
 private fun inspect(xml:String):SlideInfo {
  val root=parse(xml);require(root.namespaceURI==P&&root.localName=="sld");val all=nodes(root,A,"t");val ids=nodes(root,P,"cNvPr").map{it.getAttribute("id")};require(ids.none{it.isBlank()}&&ids.size==ids.toSet().size){"Duplicate shape IDs"};val tree=one(one(root,P,"cSld"),P,"spTree")?:throw IllegalArgumentException("Missing shape tree");val allowed=mutableSetOf<Int>()
  fun add(body:Element?,prop:Element?,single:Boolean=false){if(prop==null||linked(prop))return;val ps=children(body,A,"p");if(single&&(ps.size!=1||children(ps[0],A,"r").size!=1||children(ps[0],A,"fld").isNotEmpty()||children(ps[0],A,"br").isNotEmpty()))return;for(p in ps)for(run in children(p,A,"r")){val t=one(run,A,"t")?:continue;if(linked(one(run,A,"rPr"))||t.textContent.isEmpty()||t.childNodes.let{n->(0 until n.length).any{n.item(it).nodeType!=org.w3c.dom.Node.TEXT_NODE}})continue;val idx=all.indexOf(t);if(idx>=0)allowed.add(idx)}}
  for(sp in children(tree,P,"sp"))add(one(sp,P,"txBody"),one(one(sp,P,"nvSpPr"),P,"cNvPr"))
  for(frame in children(tree,P,"graphicFrame")){val data=one(one(frame,A,"graphic"),A,"graphicData")?:continue;if(data.getAttribute("uri")!="http://schemas.openxmlformats.org/drawingml/2006/table")continue;val tbl=one(data,A,"tbl")?:continue;val rows=children(tbl,A,"tr");val cols=children(one(tbl,A,"tblGrid"),A,"gridCol").size;if(cols==0||rows.isEmpty()||rows.any{r->val cells=children(r,A,"tc");cells.size!=cols||cells.any{c->listOf("gridSpan","rowSpan","hMerge","vMerge").any{c.hasAttribute(it)}}})continue;val prop=one(one(frame,P,"nvGraphicFramePr"),P,"cNvPr");for(row in rows)for(cell in children(row,A,"tc"))add(one(cell,A,"txBody"),prop,true)}
  return SlideInfo(all,allowed)
 }
 private fun mask(s:String)=text.replace(s){m->m.groupValues[1]+"#TEXT#"+m.groupValues[3]}
 private fun compare(x:String,y:String){val old=inspect(x);val new=inspect(y);val mx=text.findAll(x).toList();val my=text.findAll(y).toList();require(mx.size==old.all.size&&my.size==new.all.size&&mx.size==my.size){"Slide text-run count or namespace changed"};require(mask(x)==mask(y)){"Only existing slide text-run content may change"};for(i in mx.indices){require(old.all[i].prefix=="a"&&new.all[i].prefix=="a"&&parse("<x>${mx[i].groupValues[2]}</x>").textContent==old.all[i].textContent&&parse("<x>${my[i].groupValues[2]}</x>").textContent==new.all[i].textContent){"Unverifiable XML text mapping"};if(mx[i].groupValues[2]==my[i].groupValues[2])continue;require(i in old.eligible){"Ineligible field, hyperlink, object or table run changed"};val value=new.all[i].textContent;require(value.length<=10000&&value.none{it.code<=31||it.code==127}){"Cross-run or invalid text"};require(value.isEmpty()||(!(value.first().isWhitespace()||value.last().isWhitespace()))||old.all[i].getAttributeNS(XML,"space")=="preserve"){"Unpreserved edge whitespace"}}}
 private fun resolve(t:String):String{require(t.isNotBlank()&&t.none{it in "\\:%?#"});val out=mutableListOf<String>();if(!t.startsWith('/'))out.add("ppt");for(p in t.removePrefix("/").split('/'))when(p){"","."->{};".."->{require(out.isNotEmpty());out.removeAt(out.lastIndex)};else->out.add(p)};return out.joinToString("/")}
 private fun referenced(a:ZipFile):Set<String>{fun part(n:String)=a.getEntry(n)?.let{utf(a.getInputStream(it).use{input->input.readBytes()})}?:throw IllegalArgumentException("Missing relationship part")
  val p=parse(part("ppt/presentation.xml"));val rel=parse(part("ppt/_rels/presentation.xml.rels"));val ids=mutableSetOf<String>();val m=mutableMapOf<String,String>();for(r in nodes(rel,REL,"Relationship")){val id=r.getAttribute("Id");require(id.isNotBlank()&&ids.add(id)){"Duplicate relationship ID"};if(r.getAttribute("Type")=="$R/slide"){require(r.getAttribute("TargetMode") in setOf("","Internal"));m[id]=resolve(r.getAttribute("Target"))}};val order=children(one(p,P,"sldIdLst"),P,"sldId").map{m[it.getAttributeNS(R,"id")]?:throw IllegalArgumentException("Missing slide relationship")};require(order.isNotEmpty()&&order.size==order.toSet().size&&order.all{slide.matches(it)&&a.getEntry(it)!=null});return order.toSet()}
 fun verify(source:File,output:File){
  DocxPolicy.validate(source,OfficeKind.PPTX);DocxPolicy.validate(output,OfficeKind.PPTX)
  ZipFile(source).use{a->ZipFile(output).use{b->
   val original=a.entries().toList().map{it.name}.toSet()
   val structure=DeckProductPolicy.structure(a,b)
   val refs=referenced(a)
   if(DeckChartExportPolicy.verifyIfChanged(a,b,refs,structure.change,source.absoluteFile.parentFile))return
   val noteRefs=NotesExportPolicy.referenced(a,refs)
   var changes=if(structure.change)1 else 0
   for(n in original){
    if(n in structure.handled)continue
    val before=a.getInputStream(a.getEntry(n)).use{it.readBytes()}
    val after=b.getInputStream(b.getEntry(n)).use{it.readBytes()}
    if(before.contentEquals(after)){require(structure.images[n].isNullOrEmpty()){"Inserted image missing from slide"};continue}
    when(n){
     in structure.refs->{try{require(structure.images[n].isNullOrEmpty());compare(utf(before),utf(after))}catch(_:IllegalArgumentException){DeckProductPolicy.verifySlide(before,after,DeckProductPolicy.supportsShapeRemoval(a,n),structure.images[n].orEmpty())}}
     in noteRefs->NotesExportPolicy.compare(before,after)
     else->throw IllegalArgumentException("Non-editable package part changed")
    };changes++
   }
   if(changes==0)require(source.readBytes().contentEquals(output.readBytes())){"No-op export must equal original file bytes"}
  }}
 }
}
