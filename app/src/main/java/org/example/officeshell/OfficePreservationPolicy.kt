package org.example.officeshell

import java.io.File
import java.io.StringReader
import java.nio.ByteBuffer
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.xml.sax.InputSource

/** Conservative export floor, not a proof of full Office fidelity. No reliable explicit deletion journal exists yet. */
object OfficePreservationPolicy {
    private const val W="http://schemas.openxmlformats.org/wordprocessingml/2006/main"
    private const val X="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private const val R="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private fun root(b:ByteArray):Element {
        try {
            val s=Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b)).toString()
            require(!s.contains("<!DOCTYPE",true)&&!s.contains("<!ENTITY",true)&&'\u0000' !in s)
            val f=DocumentBuilderFactory.newInstance();f.isNamespaceAware=true;f.isExpandEntityReferences=false
            val p=f.newDocumentBuilder();p.setEntityResolver{_,_->throw org.xml.sax.SAXException("External entity forbidden")}
            return p.parse(InputSource(StringReader(s))).documentElement
        }catch(e:Exception){throw IllegalArgumentException("Cannot safely verify Office export XML",e)}
    }
    private fun nodes(e:Element,ns:String,name:String):List<Element>{val n=e.getElementsByTagNameNS(ns,name);return (0 until n.length).map{n.item(it) as Element}}
    private fun multiset(values:List<String>)=values.groupingBy{it}.eachCount()
    private fun retained(old:List<String>,new:List<String>,feature:String){val after=multiset(new);require(multiset(old).all{(key,count)->(after[key]?:0)>=count}){"Save blocked: existing $feature could be lost. Original remains unchanged."}}
    private fun attrs(e:Element,ns:String,name:String,attrNs:String,attr:String)=nodes(e,ns,name).map{it.getAttributeNS(attrNs,attr)}
    private fun wAttrs(e:Element,name:String,attr:String)=attrs(e,W,name,W,attr)
    private fun xAttrs(e:Element,name:String,attr:String)=nodes(e,X,name).map{it.getAttribute(attr)}
    private fun part(z:ZipFile,name:String):ByteArray=z.getInputStream(z.getEntry(name)?:throw IllegalArgumentException("Missing protected Office part")).use{it.readBytes()}
    // Existing visual objects must not silently disappear merely because their orphaned parts survive.
    private const val A="http://schemas.openxmlformats.org/drawingml/2006/main"
    private const val C="http://schemas.openxmlformats.org/drawingml/2006/chart"
    private const val V="urn:schemas-microsoft-com:vml"
    private const val D="http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing"
    private const val REL="http://schemas.openxmlformats.org/package/2006/relationships"
    private data class VisualRel(val target:String,val type:String,val mode:String)
    private fun relationships(z:ZipFile,name:String):Map<String,VisualRel>{
        val relPath=name.substringBeforeLast('/')+"/_rels/"+name.substringAfterLast('/')+".rels"
        if(z.getEntry(relPath)==null)return emptyMap()
        val r=root(part(z,relPath));require(r.namespaceURI==REL&&r.localName=="Relationships"){"Invalid visual relationship root"}
        val result=mutableMapOf<String,VisualRel>()
        for(e in nodes(r,REL,"Relationship")){val id=e.getAttribute("Id");require(id.isNotBlank()&&!result.containsKey(id)){"Ambiguous visual relationship"};result[id]=VisualRel(e.getAttribute("Target"),e.getAttribute("Type"),e.getAttribute("TargetMode"))}
        return result
    }
    private fun internalTarget(name:String,target:String):String{
        require(target.isNotBlank()&&target.none{it in "\\:%?#"}){"Unsafe visual relationship target"}
        val out=if(target.startsWith('/'))mutableListOf() else name.substringBeforeLast('/').split('/').toMutableList()
        for(p in target.removePrefix("/").split('/'))when(p){"","."->{};".."->{require(out.isNotEmpty());out.removeAt(out.lastIndex)};else->out.add(p)}
        return out.joinToString("/")
    }
    private fun visualRefs(z:ZipFile,name:String,e:Element,kind:OfficeKind):List<String>{
        val rels=relationships(z,name);val result=mutableListOf<String>()
        fun add(ns:String,tag:String,attr:String,expected:String){for(n in nodes(e,ns,tag)){
            if(!n.hasAttributeNS(R,attr))continue
            val id=n.getAttributeNS(R,attr);val rel=rels[id]?:throw IllegalArgumentException("Unresolved $tag relationship")
            // Recognized relationship types only; external image links are inert/preserved, never loaded here.
            require(rel.type=="$R/$expected"){"Unexpected visual relationship type"}
            val target=if(rel.mode.equals("External",true)){require(expected=="image");"external:"+rel.target}else{require(rel.mode.isEmpty()||rel.mode.equals("Internal",true));val t=internalTarget(name,rel.target);require(z.getEntry(t)!=null){"Missing visual target part"};t}
            result.add("$tag|$attr|$expected|$target")
        }}
        add(A,"blip","embed","image");add(A,"blip","link","image");add(C,"chart","id","chart")
        if(kind==OfficeKind.DOCX){add(V,"imagedata","id","image");add(V,"fill","id","image")}
        else{add(X,"drawing","id","drawing");add(X,"legacyDrawing","id","vmlDrawing");add(X,"legacyDrawingHF","id","vmlDrawing")}
        return result
    }
    private fun verifyVisualParts(a:ZipFile,b:ZipFile,kind:OfficeKind,before:Set<String>){
        // Replacement/deletion of existing media is not an explicitly verified mutation yet.
        for(n in before.filter{val path=it.lowercase(java.util.Locale.ROOT);path.startsWith("word/media/")||path.startsWith("xl/media/")})require(part(a,n).contentEquals(part(b,n))){"Save blocked: existing media bytes changed. Original remains unchanged."}
        val documents=before.filter{it=="word/document.xml"||Regex("word/(header|footer)[0-9]+\\.xml").matches(it)||it in setOf("word/footnotes.xml","word/endnotes.xml","word/comments.xml")}
        val sheets=before.filter{Regex("xl/worksheets/sheet[0-9]+\\.xml").matches(it)}
        val drawings=before.filter{Regex("xl/drawings/drawing[0-9]+\\.xml").matches(it)}
        for(n in if(kind==OfficeKind.DOCX)documents else sheets+drawings){val x=root(part(a,n));val y=root(part(b,n));
            retained(visualRefs(a,n,x,kind),visualRefs(b,n,y,kind),"visual relationship target")
            val counts=if(kind==OfficeKind.DOCX)listOf(W to "tbl",W to "drawing",W to "pict") else if(n in drawings)listOf(D to "pic",D to "graphicFrame",D to "sp",D to "cxnSp",D to "grpSp") else listOf(X to "drawing",X to "legacyDrawing",X to "legacyDrawingHF")
            for((ns,tag) in counts)require(nodes(y,ns,tag).size>=nodes(x,ns,tag).size){"Save blocked: existing $tag could be lost. Original remains unchanged."}
            if(kind==OfficeKind.XLSX&&n in sheets)retained(xAttrs(x,"mergeCell","ref"),xAttrs(y,"mergeCell","ref"),"merged cell range")
        }
        if(kind==OfficeKind.XLSX)for(n in before.filter{Regex("xl/comments(?:/comment[0-9]+|[0-9]+)\\.xml").matches(it)})retained(xAttrs(root(part(a,n)),"comment","ref"),xAttrs(root(part(b,n)),"comment","ref"),"spreadsheet comment location")
    }
    fun verify(source:File,output:File,kind:OfficeKind){
        require(kind==OfficeKind.DOCX||kind==OfficeKind.XLSX)
        DocxPolicy.validate(source,kind);DocxPolicy.validate(output,kind)
        ZipFile(source).use{a->ZipFile(output).use{b->
            val before=a.entries().toList().filterNot{it.isDirectory}.map{it.name}.toSet();val after=b.entries().toList().filterNot{it.isDirectory}.map{it.name}.toSet()
            require(after.containsAll(before)){"Save blocked: an original package part would be removed. Original remains unchanged."}
            verifyVisualParts(a,b,kind,before)
            // Preserve unknown custom XML / opaque pivot, VML and extension payloads verbatim. Ordinary editing cannot intentionally change them yet.
            for(n in before){val lower=n.lowercase();if(lower.startsWith("customxml/")||lower.startsWith("xl/pivot")||lower.endsWith(".vml")||lower.contains("/webextensions/"))require(part(a,n).contentEquals(part(b,n))){"Save blocked: an unsupported Office part changed. Original remains unchanged."}}
            if(kind==OfficeKind.DOCX){
                for(n in before.filter{it=="word/document.xml"||Regex("word/(header|footer)[0-9]+\\.xml").matches(it)||it in setOf("word/footnotes.xml","word/endnotes.xml","word/comments.xml")}){
                    val x=root(part(a,n));val y=root(part(b,n));
                    for(tag in listOf("moveFrom","moveTo","commentRangeStart","commentRangeEnd","commentReference","footnoteReference","endnoteReference","bookmarkStart","bookmarkEnd","footnote","endnote","comment"))retained(wAttrs(x,tag,"id"),wAttrs(y,tag,"id"),tag)
                    // Richdoc renumbers w:ins/w:del IDs on output; preserve semantic content + author/date instead.
                    for(tag in listOf("ins","del")){val revision:(Element)->List<String> = {e->nodes(e,W,tag).map{n->n.getAttributeNS(W,"author")+"\u0000"+n.getAttributeNS(W,"date")+"\u0000"+n.textContent}};retained(revision(x),revision(y),tag)}
                    for(tag in listOf("headerReference","footerReference"))retained(attrs(x,W,tag,R,"id"),attrs(y,W,tag,R,"id"),tag)
                }
                for((n,tag,attr) in listOf(Triple("word/styles.xml","style","styleId"),Triple("word/numbering.xml","num","numId"),Triple("word/numbering.xml","abstractNum","abstractNumId")))if(n in before)retained(wAttrs(root(part(a,n)),tag,attr),wAttrs(root(part(b,n)),tag,attr),tag)
            }else{
                val x=root(part(a,"xl/workbook.xml"));val y=root(part(b,"xl/workbook.xml"));retained(xAttrs(x,"sheet","sheetId"),xAttrs(y,"sheet","sheetId"),"worksheet identity");retained(xAttrs(x,"definedName","name"),xAttrs(y,"definedName","name"),"defined name")
                for(n in before.filter{Regex("xl/worksheets/sheet[0-9]+\\.xml").matches(it)}){val old=root(part(a,n));val new=root(part(b,n));retained(xAttrs(old,"dataValidation","sqref"),xAttrs(new,"dataValidation","sqref"),"data-validation ranges");retained(xAttrs(old,"conditionalFormatting","sqref"),xAttrs(new,"conditionalFormatting","sqref"),"conditional-format ranges")}
            }
        }}
    }
}
