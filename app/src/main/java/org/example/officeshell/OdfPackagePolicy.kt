package org.example.officeshell

import java.io.File
import java.io.StringReader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.xml.sax.InputSource

/** Independent Android ODF import/export policy (not a format renderer). */
object OdfPackagePolicy {
    private const val MAX=2*1024*1024L
    private const val EXPANDED=24*1024*1024L
    private const val MAX_ENTRIES=512
    private const val OFFICE="urn:oasis:names:tc:opendocument:xmlns:office:1.0"
    private const val XLINK="http://www.w3.org/1999/xlink"
    private val forbiddenPart=Regex("(?:^|/)(?:Basic|Scripts|ObjectReplacements)(?:/|$)|(?:^|/)Object\\s*\\d+(?:/|$)|signatures\\.xml$|\\.ole$|\\.exe$|\\.js$|\\.svg$",RegexOption.IGNORE_CASE)
    private val forbiddenElements=setOf("encryption-data","event-listener","event-listeners","script","applet","plugin","object","object-ole","floating-frame","dde-connection","dde-links","database-source-sql","database-source-table","database-source-query","table-source")
    private val dangerousFormula=Regex("(?:WEBSERVICE|DDE|HYPERLINK|FILTERXML|RTD|COM.MICROSOFT.STOCKHISTORY)\\s*\\(|https?:|file:|ftp:|smb:|\\[[^\\]]*#",RegexOption.IGNORE_CASE)
    private val protected=setOf("table","style","frame","note","annotation","changed-region","named-range","named-expression","content-validation","bookmark","bookmark-start","bookmark-end")
    private fun utf(b:ByteArray)=Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b)).toString()
    private fun xml(bytes:ByteArray):Element{val s=utf(bytes);require(!s.contains("<!DOCTYPE",true)&&!s.contains("<!ENTITY",true)&&'\u0000' !in s){"Unsafe ODF XML"};try{val f=DocumentBuilderFactory.newInstance();f.isNamespaceAware=true;f.isExpandEntityReferences=false;val b=f.newDocumentBuilder();b.setEntityResolver{_,_->throw org.xml.sax.SAXException("External entity forbidden")};return b.parse(InputSource(StringReader(s))).documentElement}catch(e:Exception){throw IllegalArgumentException("Malformed ODF XML",e)}}
    private fun elements(root:Element):List<Element>{val ns=root.getElementsByTagName("*");return listOf(root)+(0 until ns.length).map{ns.item(it) as Element}}
    private data class Package(val entries:Map<String,ByteArray>,val inventory:Map<String,Int>)
    private fun read(file:File,extension:String):Package{require(extension in setOf("odt","ods")&&file.length() in 1..MAX){"ODF must be at most 2 MiB"};val mime="application/vnd.oasis.opendocument."+if(extension=="odt")"text" else "spreadsheet";val header=ByteArray(38);java.io.DataInputStream(file.inputStream()).use{it.readFully(header)};val h=ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);require(h.getInt(0)==0x04034b50&&h.getShort(8).toInt()==0&&h.getShort(26).toInt()==8&&h.getShort(28).toInt()==0&&String(header,30,8,Charsets.US_ASCII)=="mimetype"){"ODF mimetype must be first and stored"};val files=linkedMapOf<String,ByteArray>();val folded=mutableSetOf<String>();var total=0L
        ZipFile(file).use{z->for(e in z.entries().toList()){val n=e.name;require(files.size<MAX_ENTRIES&&folded.add(n.lowercase(Locale.ROOT))&&!n.startsWith('/')&&'\\' !in n&&n.split('/').none{it==".."||it=="."||':' in it||'\u0000' in it}&&!forbiddenPart.containsMatchIn(n)){"Unsafe ODF archive part"};require(e.size in 0..EXPANDED);val out=java.io.ByteArrayOutputStream();z.getInputStream(e).use{input->val buf=ByteArray(8192);while(true){val k=input.read(buf);if(k<0)break;if(k==0)throw LocalDocumentInput.brokenZip(extension.uppercase());total+=k;require(total<=EXPANDED){"ODF expansion limit"};require(out.size().toLong()+k<=e.size){"ODF part length mismatch"};out.write(buf,0,k)}};val bytes=out.toByteArray();if(bytes.size.toLong()!=e.size||java.util.zip.CRC32().apply{update(bytes)}.value!=e.crc)throw LocalDocumentInput.brokenZip(extension.uppercase());files[n]=bytes}}
        require(files["mimetype"]?.let{utf(it)}==mime&&files.containsKey("content.xml")&&files.containsKey("META-INF/manifest.xml")){"Invalid ODF file type"};val inventory=mutableMapOf<String,Int>()
        for((name,b) in files)if(name.endsWith(".xml",true)){val root=xml(b);if(name=="content.xml"){require(root.namespaceURI==OFFICE&&root.localName=="document-content");val body=elements(root).singleOrNull{it.namespaceURI==OFFICE&&it.localName=="body"}?:throw IllegalArgumentException("Missing ODF body");require(elements(body).any{it.namespaceURI==OFFICE&&it.localName==if(extension=="odt")"text" else "spreadsheet"}){"Wrong ODF body"}}
            for(e in elements(root)){val k=e.localName;require(k !in forbiddenElements){"Active or external ODF structure"};for(i in 0 until e.attributes.length){val a=e.attributes.item(i);if(a.localName=="href"&&a.namespaceURI==XLINK)require(a.nodeValue.startsWith('#')||files.containsKey(a.nodeValue.removePrefix("./"))){"External ODF reference"};if(a.localName=="formula")require(!dangerousFormula.containsMatchIn(a.nodeValue)){"External ODF formula"}}
                if(name in setOf("content.xml","styles.xml")&&(k=="image"||k in protected)){val v=if(k=="image")e.getAttributeNS(XLINK,"href") else (0 until e.attributes.length).map{e.attributes.item(it)}.filter{it.localName in setOf("name","id","change-id")}.map{it.nodeValue}.sorted().joinToString("|");val key="$name|$k|$v";inventory[key]=(inventory[key]?:0)+1}
            }};return Package(files,inventory)
    }
    fun validate(file:File,extension:String){read(file,extension)}
    fun verify(source:File,output:File,extension:String){val a=read(source,extension);val b=read(output,extension);for((n,v) in a.entries){val w=b.entries[n]?:throw IllegalArgumentException("ODF export lost package part");if(n !in setOf("content.xml","styles.xml","META-INF/manifest.xml"))require(v.contentEquals(w)){"ODF export changed opaque part"}};for((k,n) in a.inventory)require((b.inventory[k]?:0)>=n){"ODF export lost protected structure"}}
}
