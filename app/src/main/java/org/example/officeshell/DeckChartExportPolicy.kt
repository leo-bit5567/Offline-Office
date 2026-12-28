package org.example.officeshell

import java.io.File
import java.io.StringReader
import java.nio.ByteBuffer
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource

/** Independent, narrow chart-only Save Copy verification. No general worksheet/graph editing. */
internal object DeckChartExportPolicy {
    private const val C="http://schemas.openxmlformats.org/drawingml/2006/chart"
    private const val S="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private const val R="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val REL="http://schemas.openxmlformats.org/package/2006/relationships"
    private const val CT="http://schemas.openxmlformats.org/package/2006/content-types"
    private const val P="http://schemas.openxmlformats.org/presentationml/2006/main"
    private const val A="http://schemas.openxmlformats.org/drawingml/2006/main"
    internal const val CHART="ppt/charts/chart1.xml"
    private const val CHART_RELS="ppt/charts/_rels/chart1.xml.rels"
    internal const val BOOK="ppt/embeddings/Microsoft_Excel_Sheet1.xlsx"
    internal const val SHEET="xl/worksheets/sheet1.xml"
    private const val MAX_BYTES=2*1024*1024
    private const val MAX_EXPANDED=24L*1024*1024
    private val INNER=setOf("[Content_Types].xml","_rels/.rels","xl/_rels/workbook.xml.rels",SHEET,
        "xl/workbook.xml","xl/sharedStrings.xml","xl/styles.xml","xl/theme/theme1.xml",
        "docProps/core.xml","docProps/app.xml")
    private val intPattern=Regex("0|-?[1-9][0-9]{0,5}")
    private fun utf(b:ByteArray)=Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b)).toString()
    private fun names(z:ZipFile)=z.entries().toList().map{it.name}.toSet()
    private fun bytes(z:ZipFile,path:String):ByteArray{
        val e=z.getEntry(path)?:throw IllegalArgumentException("Missing chart package part")
        require(!e.isDirectory&&e.size in 0..MAX_EXPANDED)
        return z.getInputStream(e).use{input->val out=java.io.ByteArrayOutputStream(minOf(e.size.toInt(),8192));val buf=ByteArray(8192);var total=0L
            while(true){val n=input.read(buf);if(n<0)break;require(n>0);total+=n;require(total<=e.size&&total<=MAX_EXPANDED);out.write(buf,0,n)}
            require(total==e.size);out.toByteArray()}
    }
    private fun parse(raw:ByteArray):Element {
        val s=utf(raw);require(!s.contains("<!DOCTYPE",true)&&!s.contains("<!ENTITY",true)&&'\u0000' !in s)
        try {
            val f=DocumentBuilderFactory.newInstance();f.isNamespaceAware=true;f.isExpandEntityReferences=false
            val b=f.newDocumentBuilder();b.setEntityResolver{_,_->throw org.xml.sax.SAXException("External XML entity forbidden")}
            return b.parse(InputSource(StringReader(s))).documentElement
        }catch(e:Exception){throw IllegalArgumentException("Malformed chart XML",e)}
    }
    private fun kids(e:Element)= (0 until e.childNodes.length).mapNotNull{e.childNodes.item(it) as? Element}
    private fun children(e:Element,ns:String,n:String)=kids(e).filter{it.namespaceURI==ns&&it.localName==n}
    private fun one(e:Element,ns:String,n:String)=children(e,ns,n).singleOrNull()?:throw IllegalArgumentException("Missing or duplicate chart element: $n")
    private fun all(e:Element,ns:String,n:String)=e.getElementsByTagNameNS(ns,n).let{x->(0 until x.length).map{x.item(it) as Element}}
    private fun every(e:Element)=e.getElementsByTagName("*").let{x->(0 until x.length).map{x.item(it) as Element}}
    private fun attr(e:Element,n:String)=e.getAttribute(n)
    private fun plain(e:Element,ns:String,n:String)=e.namespaceURI==ns&&e.localName==n
    private fun ordinaryText(e:Element):String{
        require((0 until e.childNodes.length).all{e.childNodes.item(it).nodeType==Node.TEXT_NODE})
        return e.textContent
    }
    private fun value(e:Element,ns:String,n:String)=ordinaryText(one(e,ns,n))
    private fun integer(x:String):Int{require(intPattern.matches(x));return x.toInt()}
    private fun noTags(e:Element,names:Set<String>){require(every(e).none{it.localName in names})}
    private fun <T> List<T>.unique():T=singleOrNull()?:throw IllegalArgumentException("Expected one exact chart relationship or span")
    private fun attrs(e:Element)=(0 until e.attributes.length).map{e.attributes.item(it)}.filter{it.namespaceURI!="http://www.w3.org/2000/xmlns/"}.associate{it.nodeName to it.nodeValue}
    private fun root(z:ZipFile,path:String)=parse(bytes(z,path))
    private fun references(root:Element,id:String):List<Element> = (listOf(root)+every(root)).flatMap{e->
        (0 until e.attributes.length).map{e.attributes.item(it)}.filter{it.namespaceURI==R&&it.nodeValue==id}.map{e}
    }

    private data class Rel(val part:String,val source:String,val id:String,val type:String,val target:String,val path:String)
    private fun resolve(source:String,target:String):String{
        require(target.isNotBlank()&&target.none{it in "\\:%?#"||it.code<32})
        require(!target.startsWith("//"))
        val out=if(target.startsWith('/'))mutableListOf() else source.substringBeforeLast('/',"").split('/').filter{it.isNotEmpty()}.toMutableList()
        for(p in target.removePrefix("/").split('/'))when(p){"","."->{};".."->{require(out.isNotEmpty());out.removeAt(out.lastIndex)};else->out.add(p)}
        return out.joinToString("/")
    }
    private fun rels(z:ZipFile):List<Rel>{
        val paths=names(z);val out=mutableListOf<Rel>()
        require(paths.none{Regex("vbaProject|vbaData|activeX|macrosheets|queryTables|externalLinks|connections\\.xml|oleObject|customXml|_xmlsignatures",RegexOption.IGNORE_CASE).containsMatchIn(it)})
        for(path in paths.filter{it.endsWith(".rels",true)}){
            val source=if(path=="_rels/.rels")"" else{
                require(path.endsWith(".rels")&&"/_rels/" in path)
                path.replace("/_rels/","/").removeSuffix(".rels").also{require(it in paths)}
            }
            val rel=root(z,path);require(plain(rel,REL,"Relationships"));val ids=mutableSetOf<String>()
            for(e in kids(rel)){
                require(plain(e,REL,"Relationship")&&attrs(e).keys in setOf(setOf("Id","Type","Target"),setOf("Id","Type","Target","TargetMode")))
                require(attr(e,"TargetMode") in setOf("","Internal"))
                val id=attr(e,"Id");require(id.isNotBlank()&&ids.add(id))
                val target=attr(e,"Target");val resolved=resolve(source,target);require(resolved in paths)
                out.add(Rel(path,source,id,attr(e,"Type"),target,resolved))
            }
        }
        return out
    }
    private fun contentType(z:ZipFile,part:String,type:String){
        val ct=root(z,"[Content_Types].xml");require(plain(ct,CT,"Types"))
        val overrides=children(ct,CT,"Override");val defaults=children(ct,CT,"Default")
        require(overrides.map{attr(it,"PartName")}.toSet().size==overrides.size&&defaults.map{attr(it,"Extension")}.toSet().size==defaults.size)
        val override=overrides.singleOrNull{attr(it,"PartName")=="/$part"}
        val selected=override?:defaults.singleOrNull{attr(it,"Extension")==part.substringAfterLast('.')}
        require(selected!=null&&attr(selected,"ContentType")==type)
    }
    private fun chartCache(ref:Element,kind:String):List<String>{
        val cache=one(ref,C,kind+"Cache");val points=children(cache,C,"pt")
        require(attr(one(cache,C,"ptCount"),"val")==points.size.toString())
        require(points.map{attr(it,"idx")}==points.indices.map{it.toString()})
        return points.map{value(it,C,"v")}
    }
    private data class Parsed(val chart:ByteArray,val sheet:ByteArray,val values:List<String>)
    private fun inspect(outer:ZipFile,inner:ZipFile,slides:Set<String>):Parsed {
        val paths=names(outer)
        require(paths.filter{it.startsWith("ppt/charts/",true)}.toSet()==setOf(CHART,CHART_RELS))
        require(paths.filter{it.contains("/embeddings/",true)}.toSet()==setOf(BOOK))
        contentType(outer,CHART,"application/vnd.openxmlformats-officedocument.drawingml.chart+xml")
        contentType(outer,BOOK,"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
        val rel=rels(outer)
        val chartRel=rel.filter{it.type=="$R/chart"||it.path==CHART||it.path==CHART_RELS}.unique()
        require(chartRel.type=="$R/chart"&&chartRel.target=="../charts/chart1.xml"&&chartRel.source in slides)
        require(chartRel.part==chartRel.source.substringBeforeLast('/')+"/_rels/"+chartRel.source.substringAfterLast('/')+".rels")
        val chartRefs=paths.filter{it.startsWith("ppt/")&&it.endsWith(".xml")&&it!=CHART}.flatMap{path->all(root(outer,path),C,"chart").map{path to it}}
        val (chartSlide,ref)=chartRefs.unique()
        require(chartSlide==chartRel.source&&ref.getAttributeNS(R,"id")==chartRel.id)
        val data=ref.parentNode as? Element?:throw IllegalArgumentException("Invalid chart frame")
        val graphic=data.parentNode as? Element?:throw IllegalArgumentException("Invalid chart frame")
        val frame=graphic.parentNode as? Element?:throw IllegalArgumentException("Invalid chart frame")
        val tree=frame.parentNode as? Element?:throw IllegalArgumentException("Invalid chart frame")
        require(plain(data,A,"graphicData")&&attr(data,"uri")==C&&kids(data)==listOf(ref)&&
            plain(graphic,A,"graphic")&&plain(frame,P,"graphicFrame")&&plain(tree,P,"spTree"))
        val slideRoot=tree.ownerDocument.documentElement
        require(references(slideRoot,chartRel.id)==listOf(ref))
        val bookRel=rel.filter{it.type=="$R/package"||it.path==BOOK}.unique()
        require(bookRel.type=="$R/package"&&bookRel.part==CHART_RELS&&bookRel.source==CHART&&bookRel.target=="../embeddings/Microsoft_Excel_Sheet1.xlsx")
        require(rel.filter{it.part==CHART_RELS}.size==1)
        val chartRaw=bytes(outer,CHART);val chart=parse(chartRaw)
        require(plain(chart,C,"chartSpace")&&kids(chart).all{it.namespaceURI==C&&it.localName in setOf("date1904","chart","txPr","externalData")})
        noTags(chart,setOf("extLst","pivotSource","pivotFmt","protection","userShapes","dPt","trendline","errBars","multiLvlStrRef"))
        val external=one(chart,C,"externalData")
        require(external.getAttributeNS(R,"id")==bookRel.id&&attr(one(external,C,"autoUpdate"),"val")=="0")
        require(references(chart,bookRel.id)==listOf(external))
        val area=one(one(chart,C,"chart"),C,"plotArea")
        require(kids(area).all{it.namespaceURI==C&&it.localName in setOf("layout","barChart","catAx","valAx")})
        val bar=one(area,C,"barChart")
        require(attr(one(bar,C,"barDir"),"val")=="col"&&attr(one(bar,C,"grouping"),"val")=="clustered")
        require(kids(bar).all{it.namespaceURI==C&&it.localName in setOf("barDir","grouping","ser","axId")})
        require(children(bar,C,"axId").size==2)
        val series=one(bar,C,"ser");require(all(chart,C,"ser").size==1)
        require(kids(series).map{it.namespaceURI to it.localName}==listOf("idx","order","tx","cat","val").map{C to it})
        require(attr(one(series,C,"idx"),"val")=="0"&&attr(one(series,C,"order"),"val")=="0")
        val tx=one(one(series,C,"tx"),C,"strRef");val cat=one(one(series,C,"cat"),C,"strRef");val num=one(one(series,C,"val"),C,"numRef")
        require(value(one(num,C,"numCache"),C,"formatCode")=="General")
        val labels=chartCache(tx,"str");val cats=chartCache(cat,"str");val vals=chartCache(num,"num")
        val count=vals.size
        require(labels.size==1&&count in 2..50&&cats.size==count)
        val last=count+1
        val labelRef="Sheet1!\$B\$1";val catRef="Sheet1!\$A\$2:\$A\$$last";val valRef="Sheet1!\$B\$2:\$B\$$last"
        require(all(chart,C,"f").map(::ordinaryText)==listOf(labelRef,catRef,valRef))
        require(value(tx,C,"f")==labelRef&&value(cat,C,"f")==catRef&&value(num,C,"f")==valRef)
        vals.forEach(::integer)
        require(names(inner)==INNER)
        contentType(inner,"xl/workbook.xml","application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml")
        contentType(inner,SHEET,"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml")
        val workbookRels=rels(inner)
        require(workbookRels.filter{it.part.startsWith("xl/")}.map{Triple(it.part,it.type,it.target)}.toSet()==setOf(
            Triple("xl/_rels/workbook.xml.rels","$R/worksheet","worksheets/sheet1.xml"),
            Triple("xl/_rels/workbook.xml.rels","$R/theme","theme/theme1.xml"),
            Triple("xl/_rels/workbook.xml.rels","$R/styles","styles.xml"),
            Triple("xl/_rels/workbook.xml.rels","$R/sharedStrings","sharedStrings.xml")))
        require(workbookRels.filter{it.part.startsWith("xl/")}.size==4)
        require(workbookRels.filter{it.type=="$R/officeDocument"}.unique().path=="xl/workbook.xml")
        val workbook=root(inner,"xl/workbook.xml");require(plain(workbook,S,"workbook"))
        require(kids(workbook).all{it.namespaceURI==S&&it.localName in setOf("fileVersion","workbookPr","bookViews","sheets","calcPr")})
        noTags(workbook,setOf("definedNames","workbookProtection","externalReferences","extLst"))
        val definition=one(one(workbook,S,"sheets"),S,"sheet")
        require(attr(definition,"name")=="Sheet1"&&attr(definition,"state") in setOf("","visible"))
        require(workbookRels.any{it.part=="xl/_rels/workbook.xml.rels"&&it.id==definition.getAttributeNS(R,"id")&&it.target=="worksheets/sheet1.xml"})
        val styles=root(inner,"xl/styles.xml")
        val xfs=children(one(styles,S,"cellXfs"),S,"xf");require(xfs.size==2&&attr(xfs[1],"numFmtId")=="0")
        val sheetRaw=bytes(inner,SHEET);val sheet=parse(sheetRaw);require(plain(sheet,S,"worksheet"))
        require(kids(sheet).all{it.namespaceURI==S&&it.localName in setOf("dimension","sheetViews","sheetFormatPr","cols","sheetData","pageMargins")})
        noTags(sheet,setOf("f","sheetProtection","extLst"))
        val cells=all(sheet,S,"c");val by=cells.associateBy{attr(it,"r")}
        val expected=(setOf("B1")+(2..last).flatMap{listOf("A$it","B$it")}).toSet()
        require(attr(one(sheet,S,"dimension"),"ref")=="A1:B$last")
        require(cells.size==2*count+1&&by.keys==expected)
        val rows=children(one(sheet,S,"sheetData"),S,"row")
        require(rows.map{attr(it,"r")}==(1..last).map{it.toString()}&&rows.flatMap{kids(it)}==cells)
        require(rows.all{row->kids(row).all{plain(it,S,"c")&&attr(it,"r").substring(1)==attr(row,"r")}})
        val ss=root(inner,"xl/sharedStrings.xml");require(plain(ss,S,"sst"))
        val shared=children(ss,S,"si")
        require(shared.size in 1..last&&kids(ss).size==shared.size&&shared.all{kids(it).size==1}&&
            attr(ss,"count")==last.toString()&&attr(ss,"uniqueCount")==shared.size.toString())
        val strings=shared.map{value(it,S,"t")};require(strings.toSet().size==strings.size)
        val usedStrings=mutableSetOf<Int>()
        fun raw(addr:String):String{val cell=by.getValue(addr);require(kids(cell).size==1);return value(cell,S,"v")}
        fun string(addr:String):String{require(attr(by.getValue(addr),"t")=="s");val index=raw(addr);val i=index.toIntOrNull()?:throw IllegalArgumentException("Invalid chart shared string");require(i in strings.indices&&index==i.toString());usedStrings.add(i);return strings[i]}
        require(listOf(string("B1"))==labels&&(2..last).map{string("A$it")}==cats&&usedStrings==strings.indices.toSet())
        for(i in vals.indices){val addr="B"+(i+2);require(attrs(by.getValue(addr))==mapOf("r" to addr,"s" to "1")&&raw(addr)==vals[i])}
        return Parsed(chartRaw,sheetRaw,vals)
    }
    private fun replaceExact(value:String,old:String,new:String):String{
        val at=value.indexOf(old);require(at>=0&&value.indexOf(old,at+old.length)<0)
        return value.substring(0,at)+new+value.substring(at+old.length)
    }
    private fun expectedChart(raw:ByteArray,index:Int,old:String,new:String):ByteArray{
        val xml=utf(raw);val region=Regex("<c:numCache>.*?</c:numCache>",RegexOption.DOT_MATCHES_ALL).findAll(xml).toList().unique()
        val from="<c:pt idx=\"$index\"><c:v>$old</c:v></c:pt>"
        val to="<c:pt idx=\"$index\"><c:v>$new</c:v></c:pt>"
        return (xml.substring(0,region.range.first)+replaceExact(region.value,from,to)+xml.substring(region.range.last+1)).toByteArray(Charsets.UTF_8)
    }
    private fun expectedSheet(raw:ByteArray,index:Int,old:String,new:String):ByteArray{
        val addr="B"+(index+2)
        return replaceExact(utf(raw),"<c r=\"$addr\" s=\"1\"><v>$old</v></c>","<c r=\"$addr\" s=\"1\"><v>$new</v></c>").toByteArray(Charsets.UTF_8)
    }
    private fun <T> withBook(bytes:ByteArray,parent:File,fn:(ZipFile)->T):T{
        require(bytes.size in 1..MAX_BYTES)
        val f=File.createTempFile("chart-verify-",".xlsx",parent)
        try{f.writeBytes(bytes);return ZipFile(f).use(fn)}finally{f.delete()}
    }
    /** Caller MUST have run full DocxPolicy.validate on both files (nested name/CRC/expansion bounds included). */
    fun verifyIfChanged(a:ZipFile,b:ZipFile,slides:Set<String>,structureChanged:Boolean,parent:File):Boolean{
        val candidateChange=listOf(CHART,BOOK).any{n->
            val ae=a.getEntry(n);val be=b.getEntry(n)
            (ae==null)!=(be==null)||ae!=null&&be!=null&&!bytes(a,n).contentEquals(bytes(b,n))
        }
        if(!candidateChange)return false
        require(!structureChanged&&names(a)==names(b)){"Chart edit must be saved separately"}
        require(names(a).all{it in setOf(CHART,BOOK)||bytes(a,it).contentEquals(bytes(b,it))}){"Chart edit cannot be mixed with other changes"}
        require(!bytes(a,CHART).contentEquals(bytes(b,CHART))&&!bytes(a,BOOK).contentEquals(bytes(b,BOOK))){"Chart cache and embedded workbook must change together"}
        withBook(bytes(a,BOOK),parent){wa->withBook(bytes(b,BOOK),parent){wb->
            require(names(wa)==INNER&&names(wb)==INNER)
            require(INNER.all{it==SHEET||bytes(wa,it).contentEquals(bytes(wb,it))}){"Unrelated embedded workbook part changed"}
            val old=inspect(a,wa,slides);val next=inspect(b,wb,slides)
            require(old.values.size==next.values.size){"Chart data range may not change"}
            val changed=old.values.indices.filter{old.values[it]!=next.values[it]}
            require(changed.size==1){"Exactly one chart data value may change"}
            val i=changed.unique()
            require(expectedChart(old.chart,i,old.values[i],next.values[i]).contentEquals(next.chart)&&
                expectedSheet(old.sheet,i,old.values[i],next.values[i]).contentEquals(next.sheet)){"Only the paired chart cache/cell value spans may change"}
        }}
        return true
    }
}
