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
    fun verify(source:File,output:File,kind:OfficeKind){
        require(kind==OfficeKind.DOCX||kind==OfficeKind.XLSX)
        DocxPolicy.validate(source,kind);DocxPolicy.validate(output,kind)
        ZipFile(source).use{a->ZipFile(output).use{b->
            val before=a.entries().toList().filterNot{it.isDirectory}.map{it.name}.toSet();val after=b.entries().toList().filterNot{it.isDirectory}.map{it.name}.toSet()
            require(after.containsAll(before)){"Save blocked: an original package part would be removed. Original remains unchanged."}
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
