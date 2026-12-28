package org.example.officeshell

import java.io.File
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class DeckChartExportPolicyTest {
    private val chart=DeckChartExportPolicy.CHART
    private val book=DeckChartExportPolicy.BOOK
    private val sheet=DeckChartExportPolicy.SHEET
    private fun read(src:File):LinkedHashMap<String,ByteArray> = ZipFile(src).use{z->
        LinkedHashMap<String,ByteArray>().also{m->z.entries().toList().forEach{m[it.name]=z.getInputStream(it).use{stream->stream.readBytes()}}}
    }
    private fun nested(raw:ByteArray):LinkedHashMap<String,ByteArray> =
        ZipInputStream(ByteArrayInputStream(raw)).use{z->LinkedHashMap<String,ByteArray>().also{m->while(true){val e=z.nextEntry?:break;m[e.name]=z.readBytes()}}}
    private fun pack(parts:Map<String,ByteArray>):ByteArray=ByteArrayOutputStream().also{out->
        ZipOutputStream(out).use{z->for((n,b) in parts){z.putNextEntry(ZipEntry(n));z.write(b);z.closeEntry()}}}.toByteArray()
    private fun replace(parts:MutableMap<String,ByteArray>,part:String,old:String,new:String){
        val raw=parts.getValue(part).toString(Charsets.UTF_8);assertTrue(raw.contains(old));parts[part]=raw.replaceFirst(old,new).toByteArray()
    }
    private fun change(parts:MutableMap<String,ByteArray>,index:Int,old:Int,new:Int,chartOnly:Boolean=false,bookOnly:Boolean=false){
        if(!bookOnly){
            val raw=parts.getValue(chart).toString(Charsets.UTF_8)
            val cache=Regex("<c:numCache>.*?</c:numCache>",RegexOption.DOT_MATCHES_ALL).find(raw)!!
            val oldSpan="<c:pt idx=\"$index\"><c:v>$old</c:v></c:pt>"
            val newSpan="<c:pt idx=\"$index\"><c:v>$new</c:v></c:pt>"
            assertTrue(cache.value.contains(oldSpan))
            parts[chart]=(raw.substring(0,cache.range.first)+cache.value.replace(oldSpan,newSpan)+raw.substring(cache.range.last+1)).toByteArray()
        }
        if(!chartOnly){val b=nested(parts.getValue(book));val addr="B"+(index+2);replace(b,sheet,"<c r=\"$addr\" s=\"1\"><v>$old</v></c>","<c r=\"$addr\" s=\"1\"><v>$new</v></c>");parts[book]=pack(b)}
    }
    private inline fun fixture(block:(File,File)->Unit){
        val dir=kotlin.io.path.createTempDirectory().toFile()
        try{val a=File(dir,"source.pptx");a.writeBytes(javaClass.getResourceAsStream("/deck-rich-original.pptx")!!.readBytes());block(a,File(dir,"output.pptx"))}finally{dir.deleteRecursively()}
    }
    @Test fun pairedSingleIndexEditsAndNoOpPass(){fixture{a,b->
        val original=a.readBytes()
        for((i,new) in listOf(0 to -999999,1 to 42,2 to 999999)){
            val p=read(a);change(p,i,i+1,new);b.writeBytes(pack(p));DeckExportPolicy.verify(a,b)
        }
        b.writeBytes(original);DeckExportPolicy.verify(a,b);assertArrayEquals(original,a.readBytes())
    }}
    @Test fun partialAndInconsistentUpdatesAreRefused(){fixture{a,b->
        for(fn in listOf<(MutableMap<String,ByteArray>)->Unit>({change(it,0,1,7,chartOnly=true)},{change(it,0,1,7,bookOnly=true)},{change(it,0,1,7,chartOnly=true);change(it,0,1,8,bookOnly=true)})){
            val p=read(a);fn(p);b.writeBytes(pack(p));assertThrows(IllegalArgumentException::class.java){DeckExportPolicy.verify(a,b)}
        }
    }}
    @Test fun multipleIndexesAndMixedSlideEditsAreRefused(){fixture{a,b->
        val p=read(a);change(p,0,1,9);change(p,1,2,8);b.writeBytes(pack(p));assertThrows(IllegalArgumentException::class.java){DeckExportPolicy.verify(a,b)}
        val mixed=read(a);change(mixed,1,2,42);replace(mixed,"ppt/slides/slide4.xml","PRESERVE-SLIDE-04","MIXED");b.writeBytes(pack(mixed))
        assertThrows(IllegalArgumentException::class.java){DeckExportPolicy.verify(a,b)}
    }}
    @Test fun lexicalAndUnrelatedWorkbookEditsAreRefused(){fixture{a,b->
        val p=read(a);change(p,1,2,42);replace(p,chart,"<c:barDir val=\"col\"/>","<c:barDir val=\"col\" />");b.writeBytes(pack(p));assertThrows(IllegalArgumentException::class.java){DeckExportPolicy.verify(a,b)}
        val q=read(a);change(q,1,2,42);val inner=nested(q.getValue(book));replace(inner,"xl/styles.xml","<cellXfs count=\"2\">","<cellXfs count=\"2\" >");q[book]=pack(inner);b.writeBytes(pack(q))
        assertThrows(IllegalArgumentException::class.java){DeckExportPolicy.verify(a,b)}
    }}
    @Test fun unsupportedSourceProfileRefusesEvenCoherentPair(){fixture{a,b->
        val original=a.readBytes()
        val mutations=listOf<(MutableMap<String,ByteArray>)->Unit>(
            {replace(it,chart,"Sheet1!\$B\$2:\$B\$4","Sheet2!\$B\$2:\$B\$4")},
            {replace(it,chart,"clustered","stacked")},
            {val inner=nested(it.getValue(book));replace(inner,sheet,"<sheetData>","<sheetProtection/><sheetData>");it[book]=pack(inner)},
            {val inner=nested(it.getValue(book));replace(inner,sheet,"<c r=\"B3\" s=\"1\"><v>2</v></c>","<c r=\"B3\" s=\"1\"><f>1+1</f><v>2</v></c>");it[book]=pack(inner)},
            {replace(it,"ppt/slides/_rels/slide2.xml.rels","../charts/chart1.xml","../charts/chart2.xml")},
            {it["ppt/charts/chart2.xml"]=it.getValue(chart)}
        )
        for((idx,fn) in mutations.withIndex()){
            a.writeBytes(original);val p=read(a);fn(p);a.writeBytes(pack(p));val q=read(a);change(q,0,1,7);b.writeBytes(pack(q))
            try{DeckExportPolicy.verify(a,b);fail("unsupported profile $idx passed")}catch(_:IllegalArgumentException){}
        }
    }}
    /** Expand the existing deterministic synthetic one-chart package in memory; no new fixture bytes tracked. */
    private fun resized(src:File,count:Int):ByteArray{
        val p=read(src);val last=count+1
        fun points(n:Int,f:(Int)->String)= (0 until n).joinToString(""){i->"<c:pt idx=\"$i\"><c:v>${f(i)}</c:v></c:pt>"}
        val xml=p.getValue(chart).toString(Charsets.UTF_8)
        val cat=Regex("<c:strCache><c:ptCount val=\"3\"/>.*?</c:strCache>").find(xml)!!.value
        val numeric=Regex("<c:numCache>.*?</c:numCache>").find(xml)!!.value
        val newCats="<c:strCache><c:ptCount val=\"$count\"/>"+points(count){"Category ${it+1}"}+"</c:strCache>"
        val newNums="<c:numCache><c:formatCode>General</c:formatCode><c:ptCount val=\"$count\"/>"+points(count){(it+1).toString()}+"</c:numCache>"
        p[chart]=xml.replace(cat,newCats).replace(numeric,newNums)
            .replace("Sheet1!\$A\$2:\$A\$4","Sheet1!\$A\$2:\$A\$$last")
            .replace("Sheet1!\$B\$2:\$B\$4","Sheet1!\$B\$2:\$B\$$last").toByteArray()
        val x=nested(p.getValue(book))
        val raw=x.getValue(sheet).toString(Charsets.UTF_8)
        val rows="<row r=\"1\" spans=\"1:2\"><c r=\"B1\" t=\"s\"><v>$count</v></c></row>"+
            (0 until count).joinToString(""){i-> val r=i+2; "<row r=\"$r\" spans=\"1:2\"><c r=\"A$r\" s=\"1\" t=\"s\"><v>$i</v></c><c r=\"B$r\" s=\"1\"><v>${i+1}</v></c></row>"}
        x[sheet]=raw.replace("A1:B4","A1:B$last").replace(Regex("<sheetData>.*?</sheetData>"),"<sheetData>$rows</sheetData>").toByteArray()
        val ss=x.getValue("xl/sharedStrings.xml").toString(Charsets.UTF_8)
        x["xl/sharedStrings.xml"]=ss.replace("count=\"4\" uniqueCount=\"4\"","count=\"$last\" uniqueCount=\"$last\"")
            .replace(Regex("<si>.*</si>"),(0 until count).joinToString(""){i->"<si><t>Category ${i+1}</t></si>"}+"<si><t>Series</t></si>").toByteArray()
        p[book]=pack(x)
        return pack(p)
    }
    @Test fun variableSeriesRangesAndBounds(){fixture{a,b->
        val original=a.readBytes()
        for(count in listOf(2,5,10,50)){
            a.writeBytes(original);a.writeBytes(resized(a,count))
            val p=read(a);change(p,count-1,count,-42);b.writeBytes(pack(p));DeckExportPolicy.verify(a,b)
        }
        for(count in listOf(1,51)){
            a.writeBytes(original);a.writeBytes(resized(a,count))
            val p=read(a);change(p,0,1,7);b.writeBytes(pack(p));assertThrows(IllegalArgumentException::class.java){DeckExportPolicy.verify(a,b)}
        }
    }}
    @Test fun variableFormulaCountDimensionAndSharedIndexRefusals(){fixture{a,b->
        val original=a.readBytes();a.writeBytes(resized(a,10));val ten=a.readBytes()
        val mutations=listOf<(MutableMap<String,ByteArray>)->Unit>(
            {replace(it,chart,"Sheet1!\$B\$2:\$B\$11","Sheet1!\$B\$2:\$B\$10")},
            {replace(it,chart,"<c:ptCount val=\"10\"/>","<c:ptCount val=\"9\"/>")},
            {val inner=nested(it.getValue(book));replace(inner,sheet,"A1:B11","A1:B12");it[book]=pack(inner)},
            {val inner=nested(it.getValue(book));replace(inner,"xl/sharedStrings.xml","uniqueCount=\"11\"","uniqueCount=\"10\"");it[book]=pack(inner)},
            {val inner=nested(it.getValue(book));replace(inner,sheet,"<c r=\"A11\" s=\"1\" t=\"s\"><v>9</v></c>","<c r=\"A11\" s=\"1\" t=\"s\"><v>8</v></c>");it[book]=pack(inner)}
        )
        for(fn in mutations){
            a.writeBytes(ten);val p=read(a);fn(p);a.writeBytes(pack(p));val q=read(a);change(q,9,10,-9);b.writeBytes(pack(q))
            assertThrows(IllegalArgumentException::class.java){DeckExportPolicy.verify(a,b)}
        }
        a.writeBytes(original)
    }}

}
