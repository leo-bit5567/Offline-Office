package org.example.officeshell

import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.StringReader
import java.nio.ByteBuffer
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

/** Independent Save Copy verification for visual layout, ordinary run formatting, text boxes,
 * and presentation structure. All unrelated OPC parts must remain byte-identical. */
internal object DeckProductPolicy {
    private const val TABLE = "http://schemas.openxmlformats.org/drawingml/2006/table"
    private const val P = "http://schemas.openxmlformats.org/presentationml/2006/main"
    private const val A = "http://schemas.openxmlformats.org/drawingml/2006/main"
    private const val R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val REL = "http://schemas.openxmlformats.org/package/2006/relationships"
    private const val CT = "http://schemas.openxmlformats.org/package/2006/content-types"
    private const val XML = "http://www.w3.org/XML/1998/namespace"
    private const val XMLNS = "http://www.w3.org/2000/xmlns/"
    private const val SLIDE_TYPE = "application/vnd.openxmlformats-officedocument.presentationml.slide+xml"
    private const val PRES = "ppt/presentation.xml"
    private const val PRES_RELS = "ppt/_rels/presentation.xml.rels"
    private const val TYPES = "[Content_Types].xml"
    private val slidePath = Regex("ppt/slides/slide[1-9][0-9]*\\.xml")
    private val mediaPath = Regex("ppt/media/officeImage[1-9][0-9]*\\.png")
    private val layoutPath = Regex("ppt/slideLayouts/slideLayout[1-9][0-9]*\\.xml")
    private val formats = setOf("b", "i", "u", "sz")
    private fun utf(b: ByteArray) = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b)).toString()
    private fun parse(s: String): Element {
        require(!s.contains("<!DOCTYPE",true) && !s.contains("<!ENTITY",true) && '\u0000' !in s)
        return try {
            val f = DocumentBuilderFactory.newInstance().apply { isNamespaceAware=true; isExpandEntityReferences=false }
            val b=f.newDocumentBuilder(); b.setEntityResolver { _,_->throw org.xml.sax.SAXException("External entity forbidden") }
            b.parse(InputSource(StringReader(s))).documentElement
        } catch(e:Exception) { throw IllegalArgumentException("Malformed presentation XML",e) }
    }
    private fun kids(e: Element?): List<Element> = if(e==null) emptyList() else
        (0 until e.childNodes.length).mapNotNull { e.childNodes.item(it) as? Element }
    private fun children(e:Element?,ns:String,n:String)=kids(e).filter{it.namespaceURI==ns&&it.localName==n}
    private fun one(e:Element?,ns:String,n:String)=children(e,ns,n).singleOrNull()
    private fun all(e:Element,ns:String,n:String):List<Element> = e.getElementsByTagNameNS(ns,n).let { l->(0 until l.length).map { l.item(it) as Element } }
    private fun attrs(e: Element): Map<Pair<String?,String>,String> = (0 until e.attributes.length).map { e.attributes.item(it) }.filter{!(it.namespaceURI==XMLNS&&mapOf("xmlns:p" to P,"xmlns:a" to A,"xmlns:r" to R)[it.nodeName]==it.nodeValue)}.associate { (it.namespaceURI to it.nodeName) to it.nodeValue }
    private fun plainAttrs(e:Element, keys:Set<String>)=attrs(e).keys==keys.map { null to it }.toSet()
    // Canonical tree equality ignores redundant namespace declarations only; every actual
    // qualified name, attribute, text, comment and child order is retained.
    private fun equal(a:Node,b:Node):Boolean {
        val stack=java.util.ArrayDeque<Pair<Node,Node>>();stack.add(a to b);var seen=0
        while(stack.isNotEmpty()){
            val (x,y)=stack.removeLast();if(++seen>250000||x.nodeType!=y.nodeType||x.nodeName!=y.nodeName||x.namespaceURI!=y.namespaceURI||x.nodeValue!=y.nodeValue)return false
            if(x is Element&&y is Element&&attrs(x)!=attrs(y))return false
            val cx=x.childNodes;val cy=y.childNodes;if(cx.length!=cy.length)return false
            for(i in 0 until cx.length)stack.add(cx.item(i) to cy.item(i))
        };return true
    }
    private fun sameDocumentHeader(a:Element,b:Element):Boolean {
        fun outsideRoot(e:Element)=e.ownerDocument.childNodes.let{n->(0 until n.length).map{n.item(it)}.filter{it.nodeType!=Node.ELEMENT_NODE}}
        val x=outsideRoot(a);val y=outsideRoot(b)
        return x.size==y.size&&x.indices.all{equal(x[it],y[it])}
    }
    private fun linked(e:Element?)=e!=null&&(all(e,A,"hlinkClick").isNotEmpty()||all(e,A,"hlinkMouseOver").isNotEmpty())
    private fun tree(root:Element):Element {
        require(root.namespaceURI==P&&root.localName=="sld")
        val ids=all(root,P,"cNvPr").map{it.getAttribute("id")}
        require(ids.none{it.isBlank()}&&ids.size==ids.toSet().size){"Duplicate shape IDs"}
        return one(one(root,P,"cSld"),P,"spTree")?:throw IllegalArgumentException("Missing shape tree")
    }
    private fun prop(sp:Element):Element? {
        val name=when(sp.localName){"sp"->"nvSpPr";"pic"->"nvPicPr";"graphicFrame"->"nvGraphicFramePr";else->return null}
        return one(one(sp,P,name),P,"cNvPr")
    }
    private fun eligible(root:Element):Set<Int> {
        val all=all(root,A,"t");val out=mutableSetOf<Int>();val t=tree(root)
        fun add(body:Element?,property:Element?,single:Boolean=false) {
            if(property==null||linked(property))return
            val ps=children(body,A,"p")
            if(single&&(ps.size!=1||children(ps[0],A,"r").size!=1||children(ps[0],A,"fld").isNotEmpty()||children(ps[0],A,"br").isNotEmpty()))return
            for(p in ps)for(run in children(p,A,"r")){
                val text=one(run,A,"t")?:continue
                if(text.prefix!="a"||children(run,A,"rPr").size>1||kids(run).any{it.namespaceURI!=A||it.localName !in setOf("rPr","t")}||linked(one(run,A,"rPr"))||(0 until text.childNodes.length).any{text.childNodes.item(it).nodeType!=Node.TEXT_NODE})continue
                val i=all.indexOf(text);if(i>=0)out.add(i)
            }
        }
        for(sp in children(t,P,"sp"))add(one(sp,P,"txBody"),prop(sp))
        for(frame in children(t,P,"graphicFrame")){
            val data=one(one(frame,A,"graphic"),A,"graphicData")?:continue
            if(data.getAttribute("uri")!=TABLE)continue
            val table=one(data,A,"tbl")?:continue;val rows=children(table,A,"tr");val cols=children(one(table,A,"tblGrid"),A,"gridCol").size
            if(cols==0||rows.isEmpty()||rows.any{r->val c=children(r,A,"tc");c.size!=cols||c.any{x->listOf("gridSpan","rowSpan","hMerge","vMerge").any{x.hasAttribute(it)}}})continue
            val pr=one(one(frame,P,"nvGraphicFramePr"),P,"cNvPr")
            for(row in rows)for(cell in children(row,A,"tc"))add(one(cell,A,"txBody"),pr,true)
        }
        return out
    }
    private fun textValid(value:String, preserve:Boolean=false) = value.length<=10000&&value.none{it.code<=31||it.code==127||it.code==0xfffe||it.code==0xffff}&&
        (preserve||value.isEmpty()||!(value.first().isWhitespace()||value.last().isWhitespace()))
    private fun formatValid(k:String,v:String)=when(k){
        "b","i"->v in setOf("0","1")
        "u"->v in setOf("none","sng")
        "sz"->v.matches(Regex("[1-9][0-9]{2,4}"))&&v.toInt() in 100..40000
        else->false
    }
    private fun numberValid(v:String, positive:Boolean)=v.matches(Regex("-?(0|[1-9][0-9]{0,8})"))&&
        (v.toLongOrNull()?.let{it in (if(positive)1L else -100000000L)..100000000L}==true)
    private fun geometry(sp:Element):Pair<Element,Element>? {
        val pr=prop(sp)?:return null
        if(sp.localName !in setOf("sp","pic")||linked(pr)||all(sp,A,"hlinkClick").isNotEmpty()||all(sp,A,"hlinkMouseOver").isNotEmpty())return null
        // Do not modify inherited placeholder positions, picture/group/connector transforms.
        if(all(sp,P,"ph").isNotEmpty())return null
        val xf=one(one(sp,P,"spPr"),A,"xfrm")?:return null
        val off=one(xf,A,"off")?:return null;val ext=one(xf,A,"ext")?:return null
        if(kids(xf)!=listOf(off,ext)||!plainAttrs(off,setOf("x","y"))||!plainAttrs(ext,setOf("cx","cy")))return null
        if(!listOf("x","y").all{numberValid(off.getAttribute(it),false)}||!listOf("cx","cy").all{numberValid(ext.getAttribute(it),true)})return null
        return off to ext
    }
    private fun copyFormat(oldText:Element,newText:Element):Boolean {
        val run=oldText.parentNode as? Element?:return false
        val nr=newText.parentNode as? Element?:return false
        require(run.localName=="r"&&nr.localName=="r")
        var old=one(run,A,"rPr");val new=one(nr,A,"rPr")
        if(new==null)return false
        if(old==null){
            if(attrs(new).isEmpty()||kids(new).isNotEmpty()||new.childNodes.length!=0||attrs(new).keys.any{it.first!=null||it.second !in formats})return false
            require(attrs(new).all{(key,v)->formatValid(key.second,v)}){"Unsupported run formatting"}
            old=run.ownerDocument.createElementNS(A,"a:rPr");run.insertBefore(old,oldText)
        }
        var changed=false
        for(k in formats){
            if(new.hasAttribute(k)&&new.getAttribute(k)!=old.getAttribute(k)){
                val v=new.getAttribute(k);require(formatValid(k,v)){"Invalid format"};old.setAttribute(k,v);changed=true
            }
        }
        return changed
    }
    private fun fill(sp:Element):Element? {
        if(sp.localName!="sp"||geometry(sp)==null)return null
        val pr=one(sp,P,"spPr")?:return null
        val fills=kids(pr).filter{it.namespaceURI==A&&it.localName in setOf("noFill","solidFill","gradFill","blipFill","pattFill","grpFill")}
        val f=fills.singleOrNull()?:return null
        if(f.localName=="noFill"&&attrs(f).isEmpty()&&f.childNodes.length==0)return f
        val rgb=one(f,A,"srgbClr")?:return null
        return if(f.localName=="solidFill"&&attrs(f).isEmpty()&&f.childNodes.length==1&&plainAttrs(rgb,setOf("val"))&&rgb.childNodes.length==0&&rgb.getAttribute("val").matches(Regex("[0-9A-Fa-f]{6}")))f else null
    }
    private fun canDelete(root:Element,sp:Element):Boolean {
        if(sp.localName!="sp"||geometry(sp)==null||all(root,P,"timing").isNotEmpty()||all(root,P,"cxnSp").isNotEmpty()||
            all(root,P,"extLst").isNotEmpty()||all(sp,A,"fld").isNotEmpty()||all(sp,P,"extLst").isNotEmpty())return false
        // A simple ungrouped source shape may not refer to other package objects.
        val list=sp.getElementsByTagName("*");val nodes=listOf(sp)+(0 until list.length).map{list.item(it) as Element}
        return nodes.all{e->(0 until e.attributes.length).none{e.attributes.item(it).namespaceURI==R}}
    }
    private fun numericId(pr:Element):String {
        val id=pr.getAttribute("id");require(id.matches(Regex("[1-9][0-9]{0,8}")));return id
    }
    private fun validateBox(sp:Element) {
        val pr=prop(sp)?:throw IllegalArgumentException("Unknown added shape")
        val id=numericId(pr);val name=pr.getAttribute("name")
        val type=when(name){"Text box $id"->"textbox";"Rectangle $id"->"rect";"Ellipse $id"->"ellipse";else->throw IllegalArgumentException("Unknown added shape")}
        val (off,ext)=geometry(sp)?:throw IllegalArgumentException("Unknown added shape geometry")
        val txt=all(sp,A,"t").singleOrNull()?:throw IllegalArgumentException("Added shape must contain one text run")
        val text=txt.textContent;require(textValid(text,false))
        val tx=if(type=="textbox")" txBox=\"1\"" else ""
        val preset=if(type=="textbox")"rect" else type
        val f=fill(sp)?:throw IllegalArgumentException("Unknown added shape fill")
        val fillXml=if(f.localName=="noFill")"<a:noFill/>" else "<a:solidFill><a:srgbClr val=\"${one(f,A,"srgbClr")!!.getAttribute("val")}\"/></a:solidFill>"
        val model=parse("<p:sp xmlns:p=\"$P\" xmlns:a=\"$A\"><p:nvSpPr><p:cNvPr id=\"$id\" name=\"$name\"/><p:cNvSpPr$tx/><p:nvPr/></p:nvSpPr><p:spPr><a:xfrm><a:off x=\"${off.getAttribute("x")}\" y=\"${off.getAttribute("y")}\"/><a:ext cx=\"${ext.getAttribute("cx")}\" cy=\"${ext.getAttribute("cy")}\"/></a:xfrm><a:prstGeom prst=\"$preset\"><a:avLst/></a:prstGeom>$fillXml<a:ln><a:noFill/></a:ln></p:spPr><p:txBody><a:bodyPr wrap=\"square\"/><a:lstStyle/><a:p><a:r><a:rPr sz=\"1800\"/><a:t/></a:r><a:endParaRPr/></a:p></p:txBody></p:sp>")
        val mt=all(model,A,"t").single();if(text.isNotEmpty())mt.textContent=text
        copyFormat(mt,txt)
        require(equal(model,sp)){"Unrecognized added shape"}
    }
    private fun validateTable(sp:Element) {
        val pr=prop(sp)?:throw IllegalArgumentException("Unknown added table");val id=numericId(pr)
        val xfrm=one(sp,P,"xfrm")?:throw IllegalArgumentException("Table geometry missing")
        val off=one(xfrm,A,"off")?:throw IllegalArgumentException("Table offset missing")
        val ext=one(xfrm,A,"ext")?:throw IllegalArgumentException("Table size missing")
        require(plainAttrs(off,setOf("x","y"))&&plainAttrs(ext,setOf("cx","cy"))&&listOf("x","y").all{numberValid(off.getAttribute(it),false)}&&listOf("cx","cy").all{numberValid(ext.getAttribute(it),true)})
        val data=one(one(sp,A,"graphic"),A,"graphicData")?:throw IllegalArgumentException("Missing table")
        val tbl=one(data,A,"tbl")?:throw IllegalArgumentException("Missing table")
        val cols=children(one(tbl,A,"tblGrid"),A,"gridCol")
        val rows=children(tbl,A,"tr")
        require(cols.size in 1..8&&rows.size in 1..8&&rows.all{children(it,A,"tc").size==cols.size})
        val widths=cols.map{it.getAttribute("w")};val heights=rows.map{it.getAttribute("h")}
        require(widths.all{numberValid(it,true)}&&heights.all{numberValid(it,true)}&&widths.sumOf{it.toLong()}==ext.getAttribute("cx").toLong()&&heights.sumOf{it.toLong()}==ext.getAttribute("cy").toLong())
        val cells=rows.flatMap{children(it,A,"tc")};val texts=cells.map{all(it,A,"t").singleOrNull()?:throw IllegalArgumentException("Invalid table cell")}
        require(texts.all{textValid(it.textContent,false)})
        val colXml=widths.joinToString(""){"<a:gridCol w=\"$it\"/>"}
        val cellXml="<a:tc><a:txBody><a:bodyPr/><a:lstStyle/><a:p><a:r><a:rPr sz=\"1400\"/><a:t/></a:r></a:p></a:txBody><a:tcPr/></a:tc>"
        val rowXml=heights.joinToString(""){"<a:tr h=\"$it\">${cellXml.repeat(cols.size)}</a:tr>"}
        val model=parse("<p:graphicFrame xmlns:p=\"$P\" xmlns:a=\"$A\"><p:nvGraphicFramePr><p:cNvPr id=\"$id\" name=\"Table $id\"/><p:cNvGraphicFramePr><a:graphicFrameLocks noGrp=\"1\"/></p:cNvGraphicFramePr><p:nvPr/></p:nvGraphicFramePr><p:xfrm><a:off x=\"${off.getAttribute("x")}\" y=\"${off.getAttribute("y")}\"/><a:ext cx=\"${ext.getAttribute("cx")}\" cy=\"${ext.getAttribute("cy")}\"/></p:xfrm><a:graphic><a:graphicData uri=\"$TABLE\"><a:tbl><a:tblPr firstRow=\"1\" bandRow=\"1\"/><a:tblGrid>$colXml</a:tblGrid>$rowXml</a:tbl></a:graphicData></a:graphic></p:graphicFrame>")
        all(model,A,"t").forEachIndexed{i,t->val n=texts[i];if(n.textContent.isNotEmpty())t.textContent=n.textContent;copyFormat(t,n)}
        require(equal(model,sp)){"Unrecognized added table"}
    }
    private fun validatePicture(sp:Element,images:Set<String>,used:MutableSet<String>){
        val pr=prop(sp)?:throw IllegalArgumentException("Unknown added picture")
        val id=numericId(pr);val (off,ext)=geometry(sp)?:throw IllegalArgumentException("Unknown picture geometry")
        val blip=one(one(sp,P,"blipFill"),A,"blip")?:throw IllegalArgumentException("Missing image link")
        val rid=blip.getAttributeNS(R,"embed");require(rid in images&&used.add(rid)){"Unknown or shared image reference"}
        val model=parse("<p:pic xmlns:p=\"$P\" xmlns:a=\"$A\" xmlns:r=\"$R\"><p:nvPicPr><p:cNvPr id=\"$id\" name=\"Picture $id\"/><p:cNvPicPr><a:picLocks noChangeAspect=\"1\"/></p:cNvPicPr><p:nvPr/></p:nvPicPr><p:blipFill><a:blip r:embed=\"$rid\"/><a:stretch><a:fillRect/></a:stretch></p:blipFill><p:spPr><a:xfrm><a:off x=\"${off.getAttribute("x")}\" y=\"${off.getAttribute("y")}\"/><a:ext cx=\"${ext.getAttribute("cx")}\" cy=\"${ext.getAttribute("cy")}\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></p:spPr></p:pic>")
        require(equal(model,sp)){"Unrecognized added picture"}
    }
    private fun validateAdded(sp:Element,images:Set<String>,used:MutableSet<String>){when(sp.localName){"sp"->validateBox(sp);"graphicFrame"->validateTable(sp);"pic"->validatePicture(sp,images,used);else->throw IllegalArgumentException("Unknown added object")}}
    /** Returns only for a materially changed in-profile slide. */
    fun verifySlide(before:ByteArray,after:ByteArray,allowRemoval:Boolean,images:Set<String>) {
        val old=parse(utf(before));val new=parse(utf(after));require(sameDocumentHeader(old,new)){"Slide XML header changed"};val ot=tree(old);val nt=tree(new);var changed=false
        val oldId=all(old,P,"cNvPr").map{it.getAttribute("id")}.toSet()
        val newId=all(new,P,"cNvPr").map{it.getAttribute("id")}.toSet()
        val added=kids(nt).filter{it.namespaceURI==P&&it.localName in setOf("sp","graphicFrame","pic")&&prop(it)?.getAttribute("id") !in oldId}
        require(kids(nt).takeLast(added.size)==added){"New object order changed"}
        val usedImages=mutableSetOf<String>();for(sp in added){validateAdded(sp,images,usedImages);nt.removeChild(sp);changed=true};require(usedImages==images){"Unreferenced inserted image"}
        val removed=children(ot,P,"sp").filter{prop(it)?.getAttribute("id") !in newId}
        for(sp in removed){require(allowRemoval&&canDelete(old,sp)){"Shape is linked or not safely removable"};ot.removeChild(sp);changed=true}
        val oldTexts=all(old,A,"t");val newTexts=all(new,A,"t");require(oldTexts.size==newTexts.size){"Text run structure changed"}
        val editable=eligible(old)
        for(i in oldTexts.indices){
            if(i !in editable)continue
            val o=oldTexts[i];val n=newTexts[i]
            if(o.textContent!=n.textContent){
                require(n.prefix=="a"&&(0 until n.childNodes.length).all{n.childNodes.item(it).nodeType==Node.TEXT_NODE}&&textValid(n.textContent,o.getAttributeNS(XML,"space")=="preserve")){"Invalid text replacement"}
                o.textContent=n.textContent;changed=true
            }
            if(copyFormat(o,n))changed=true
        }
        val newShapes=kids(nt).filter{it.namespaceURI==P&&it.localName in setOf("sp","pic")}.associateBy{prop(it)?.getAttribute("id")}
        for(sp in kids(ot).filter{it.namespaceURI==P&&it.localName in setOf("sp","pic")}){
            val next=newShapes[prop(sp)?.getAttribute("id")]?:continue
            val g=geometry(sp)?:continue;val ng=geometry(next)?:continue
            for((o,n,keys) in listOf(Triple(g.first,ng.first,setOf("x","y")),Triple(g.second,ng.second,setOf("cx","cy"))))
                for(k in keys)if(o.getAttribute(k)!=n.getAttribute(k)){o.setAttribute(k,n.getAttribute(k));changed=true}
            val oldFill=fill(sp);val newFill=fill(next)
            if(oldFill!=null&&newFill!=null&&!equal(oldFill,newFill)){
                oldFill.parentNode.replaceChild(old.ownerDocument.importNode(newFill,true),oldFill);changed=true
            }
        }
        require(changed&&equal(old,new)){"Unsupported slide object or XML structure changed"}
    }
    private fun names(z:ZipFile)=z.entries().toList().map{it.name}.toSet()
    private fun bytes(z:ZipFile,path:String)=z.getEntry(path)?.let{z.getInputStream(it).use{input->input.readBytes()}}?:throw IllegalArgumentException("Missing presentation part")
    private fun xml(z:ZipFile,path:String)=parse(utf(bytes(z,path)))
    private fun resolve(base:String,target:String):String {
        require(target.isNotBlank()&&target.none{it in "\\:%?#"})
        val out=if(target.startsWith('/'))mutableListOf() else base.substringBeforeLast('/',"").split('/').filter{it.isNotEmpty()}.toMutableList()
        for(part in target.removePrefix("/").split('/'))when(part){"","."->{};".."->{require(out.isNotEmpty());out.removeAt(out.lastIndex)};else->out.add(part)}
        return out.joinToString("/")
    }
    private fun relPath(slide:String)=slide.substringBeforeLast('/')+"/_rels/"+slide.substringAfterLast('/')+".rels"
    fun supportsShapeRemoval(z:ZipFile,path:String):Boolean {
        val rel=relPath(path);if(z.getEntry(rel)==null)return true
        val root=xml(z,rel)
        if(root.namespaceURI!=REL||root.localName!="Relationships")return false
        val safe=setOf("$R/slideLayout","$R/notesSlide","$R/image","$R/chart","$R/hyperlink")
        return kids(root).all{it.namespaceURI==REL&&it.localName=="Relationship"&&it.getAttribute("Type") in safe}
    }
    private data class Ref(val path:String,val id:String,val rid:String,val element:Element,val rel:Element)
    private data class Deck(val p:Element,val list:Element,val rel:Element,val types:Element,val refs:List<Ref>)
    private fun deck(z:ZipFile):Deck {
        val p=xml(z,PRES);val list=one(p,P,"sldIdLst")?:throw IllegalArgumentException("Missing slide list")
        val rel=xml(z,PRES_RELS);val types=xml(z,TYPES)
        require(p.namespaceURI==P&&p.localName=="presentation"&&rel.namespaceURI==REL&&rel.localName=="Relationships"&&types.namespaceURI==CT&&types.localName=="Types")
        val rr=children(rel,REL,"Relationship");val ids=rr.map{it.getAttribute("Id")};require(ids.none{it.isEmpty()}&&ids.toSet().size==ids.size)
        val map=rr.associateBy{it.getAttribute("Id")}
        val refs=children(list,P,"sldId").map{e->
            val id=e.getAttribute("id");val rid=e.getAttributeNS(R,"id");val r=map[rid]?:throw IllegalArgumentException("Missing slide relationship")
            require(r.getAttribute("Type")=="$R/slide"&&r.getAttribute("TargetMode") in setOf("","Internal"))
            val path=resolve(PRES,r.getAttribute("Target"));require(slidePath.matches(path)&&z.getEntry(path)!=null)
            Ref(path,id,rid,e,r)
        }
        require(refs.isNotEmpty()&&refs.map{it.path}.toSet().size==refs.size&&refs.map{it.id}.toSet().size==refs.size&&refs.map{it.rid}.toSet().size==refs.size)
        return Deck(p,list,rel,types,refs)
    }
    private fun simpleLayout(z:ZipFile,path:String,rel:Element=xml(z,relPath(path))):String {
        require(rel.namespaceURI==REL&&rel.localName=="Relationships")
        val r=kids(rel).singleOrNull()?:throw IllegalArgumentException("Slide has linked objects or notes")
        require(r.namespaceURI==REL&&r.localName=="Relationship"&&plainAttrs(r,setOf("Id","Type","Target"))&&r.getAttribute("Type")=="$R/slideLayout")
        val layout=resolve(path,r.getAttribute("Target"));require(layoutPath.matches(layout)&&z.getEntry(layout)!=null)
        return layout
    }
    private fun removeWhitespace(e:Element){val list=(0 until e.childNodes.length).map{e.childNodes.item(it)};for(n in list)if(n.nodeType==Node.TEXT_NODE&&n.nodeValue.isNullOrBlank())e.removeChild(n)}
    private fun override(e:Element,path:String)=children(e,CT,"Override").singleOrNull{it.getAttribute("PartName")=="/$path"}?:throw IllegalArgumentException("Missing content type")
    private fun layoutRefs(z:ZipFile):Set<String> = names(z).filter{layoutPath.matches(it)}.toSet()
    private fun incoming(z:ZipFile,removed:Set<String>){
        for(n in names(z).filter{it.endsWith(".rels")&&it!=PRES_RELS&&removed.none{r->relPath(r)==it}}){
            val src=if(n=="_rels/.rels")"" else n.substringBeforeLast("/_rels/","")+"/"+n.substringAfterLast('/').removeSuffix(".rels")
            for(r in children(xml(z,n),REL,"Relationship"))if(r.getAttribute("TargetMode")!="External"){
                require(resolve(src,r.getAttribute("Target")) !in removed){"Slide is linked elsewhere"}
            }
        }
    }
    private fun newSlide(z:ZipFile,path:String,images:Set<String>) {
        val root=xml(z,path);val t=tree(root);val boxes=kids(t).filter{it.namespaceURI==P&&it.localName in setOf("sp","graphicFrame","pic")};require(kids(t).takeLast(boxes.size)==boxes)
        val used=mutableSetOf<String>();for(sp in boxes){validateAdded(sp,images,used);t.removeChild(sp)};require(used==images){"Unreferenced inserted image"}
        val expected=parse("<p:sld xmlns:p=\"$P\" xmlns:a=\"$A\" showMasterSp=\"0\"><p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"0\" cy=\"0\"/><a:chOff x=\"0\" y=\"0\"/><a:chExt cx=\"0\" cy=\"0\"/></a:xfrm></p:grpSpPr></p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sld>")
        require(sameDocumentHeader(root,expected)&&equal(root,expected)){"Unknown new slide content"}
    }
    /**
     * Called only after DocxPolicy safety/budget validation on both files.
     * Returns common referenced slides and exact metadata/part names changed by structure.
     */
    data class Structure(val refs:Set<String>,val handled:Set<String>,val change:Boolean,val images:Map<String,Set<String>> = emptyMap())
    fun structure(a:ZipFile,b:ZipFile):Structure {
        val old=deck(a);val new=deck(b);val o=old.refs.associateBy{it.path};val n=new.refs.associateBy{it.path}
        val removed=o.keys-n.keys;val added=n.keys-o.keys;val common=o.keys intersect n.keys
        val sameOrder=old.refs.map{it.path}==new.refs.map{it.path}
        val meta=setOf(PRES,PRES_RELS,TYPES);val an=names(a);val bn=names(b)
        val sameMeta=meta.all{bytes(a,it).contentEquals(bytes(b,it))}
        if(sameOrder&&sameMeta){require(an==bn){"Package members changed"};return Structure(common,emptySet(),false)}
        val imageParts=(bn-an).filter{mediaPath.matches(it)}.toSet()
        require(!sameOrder||imageParts.isNotEmpty()){"Metadata-only edit unsupported"}
        if(!sameOrder)for(d in listOf(old,new))require(all(d.p,P,"custShowLst").isEmpty()&&all(d.p,P,"extLst").isEmpty()&&d.list.childNodes.let{nodes->(0 until nodes.length).all{i->val it=nodes.item(i);it.nodeType==Node.TEXT_NODE&&it.nodeValue.isNullOrBlank()||it is Element&&it.namespaceURI==P&&it.localName=="sldId"}}){"Custom shows, sections or extensions prevent structural editing"}
        val removedParts=removed.flatMap{listOf(it,relPath(it))}.toSet();val addedParts=added.flatMap{listOf(it,relPath(it))}.toSet()
        require(an-bn==removedParts&&bn-an==addedParts+imageParts){"Unrelated package members changed"}
        require(added.none{it in an}&&removed.none{it in bn})
        for(path in common){require(equal(o.getValue(path).element,n.getValue(path).element)&&equal(o.getValue(path).rel,n.getValue(path).rel)){"Retained slide identity changed"}}
        if(removed.isNotEmpty()){removed.forEach{simpleLayout(a,it)};incoming(a,removed)}
        val mediaUsed=mutableSetOf<String>();val images=mutableMapOf<String,Set<String>>();val handledRels=mutableSetOf<String>();val sanitized=mutableMapOf<String,Element>()
        if(imageParts.isNotEmpty())for(path in new.refs.map{it.path}){
            if(b.getEntry(relPath(path))==null)continue
            val rel=xml(b,relPath(path));require(rel.namespaceURI==REL&&rel.localName=="Relationships")
            val rr=children(rel,REL,"Relationship");val ids=rr.map{it.getAttribute("Id")};require(ids.none{it.isBlank()}&&ids.toSet().size==ids.size)
            val found=mutableSetOf<String>()
            for(r in rr){
                if(r.getAttribute("Type")!="$R/image"||r.getAttribute("TargetMode")=="External")continue
                val target=resolve(path,r.getAttribute("Target"));if(target !in imageParts)continue
                val rid=r.getAttribute("Id");require(plainAttrs(r,setOf("Id","Type","Target"))&&rid.matches(Regex("rId[1-9][0-9]*"))&&r.getAttribute("Target")=="../media/"+target.substringAfterLast('/')&&mediaUsed.add(target)&&found.add(rid)){"Invalid inserted image relationship"}
                rel.removeChild(r)
            }
            if(found.isNotEmpty()){
                removeWhitespace(rel);images[path]=found;sanitized[path]=rel
                if(path in common){
                    val prior=xml(a,relPath(path));removeWhitespace(prior)
                    require(sameDocumentHeader(prior,rel)&&equal(prior,rel)){"Other slide relationships changed"}
                    handledRels.add(relPath(path))
                }
            }
        }
        require(mediaUsed==imageParts){"Orphan inserted image"}
        for(path in imageParts){
            val png=bytes(b,path);require(png.size<=1024*1024);EpubPng.decode(png)
            val ovr=override(new.types,path);require(plainAttrs(ovr,setOf("PartName","ContentType"))&&ovr.getAttribute("ContentType")=="image/png")
            new.types.removeChild(ovr)
        }
        for(path in added){
            val r=n.getValue(path);require(attrs(r.element).keys==setOf(null to "id",R to "r:id")&&r.id.toLongOrNull()?.let{it in 256..2147483647}==true&&r.rid.matches(Regex("rId[1-9][0-9]*")))
            require(plainAttrs(r.rel,setOf("Id","Type","Target"))&&r.rel.getAttribute("Target")=="slides/"+path.substringAfterLast('/'))
            require(r.id !in old.refs.map{it.id}&&r.rid !in children(old.rel,REL,"Relationship").map{it.getAttribute("Id")})
            val rel=sanitized[path]?:xml(b,relPath(path))
            val layout=simpleLayout(b,path,rel);require(layout in layoutRefs(a))
            val relExpected=parse("<Relationships xmlns=\"$REL\"><Relationship Id=\"rId1\" Type=\"$R/slideLayout\" Target=\"../slideLayouts/${layout.substringAfterLast('/')}\"/></Relationships>")
            require(sameDocumentHeader(rel,relExpected)&&equal(rel,relExpected)){"Unknown added slide relationship"}
            newSlide(b,path,images[path].orEmpty())
        }
        for(d in listOf(old,new)){
            for(ref in d.refs){d.list.removeChild(ref.element);if(ref.path in removed||ref.path in added)d.rel.removeChild(ref.rel)}
            removeWhitespace(d.list);removeWhitespace(d.rel)
        }
        require(sameDocumentHeader(old.p,new.p)&&sameDocumentHeader(old.rel,new.rel)&&equal(old.p,new.p)&&equal(old.rel,new.rel)){"Unrelated presentation metadata changed"}
        for(path in removed){val x=override(old.types,path);require(x.getAttribute("ContentType")==SLIDE_TYPE);old.types.removeChild(x)}
        for(path in added){val x=override(new.types,path);require(plainAttrs(x,setOf("PartName","ContentType"))&&x.getAttribute("ContentType")==SLIDE_TYPE);new.types.removeChild(x)}
        removeWhitespace(old.types);removeWhitespace(new.types);require(sameDocumentHeader(old.types,new.types)&&equal(old.types,new.types)){"Unrelated content types changed"}
        return Structure(common,meta+addedParts+removedParts+imageParts+handledRels,true,images)
    }
}
