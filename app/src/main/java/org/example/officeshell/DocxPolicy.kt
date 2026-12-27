package org.example.officeshell

import java.io.File
import java.io.InputStream
import java.util.Base64
import java.util.zip.ZipFile
import java.util.zip.ZipException
import java.util.zip.CRC32
import java.io.StringReader
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.InputSource
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

object DocxPolicy {
    const val LARGE_MAX_BYTES = 8 * 1024 * 1024
    const val LEGACY_MAX_BYTES = 2 * 1024 * 1024
    const val MAX_BYTES = LARGE_MAX_BYTES
    // PPTX worker/history and historical ODF wrappers have separate limits.
    fun chunked(kind:OfficeKind)=kind==OfficeKind.DOCX||kind==OfficeKind.XLSX
    fun maxBytes(kind:OfficeKind, lowRam:Boolean=false):Int =
        if(!lowRam&&chunked(kind)) LARGE_MAX_BYTES else LEGACY_MAX_BYTES
    const val MAX_EXPANDED_BYTES = 24 * 1024 * 1024L
    const val MAX_ENTRIES = 512
    const val MIME = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    const val ORIGIN = "https://appassets.androidplatform.net"
    const val INDEX_URL = "$ORIGIN/assets/docx/index.html"
    const val DOCUMENT_URL = "$ORIGIN/document/current.docx"
    fun supported(name: String, mime: String?) = name.endsWith(".docx", true) && (mime == null || mime == MIME || mime == "application/octet-stream" || mime == "application/zip")
    fun copyBounded(input: InputStream, output: File, kind:OfficeKind=OfficeKind.DOCX) {
        try {
            output.outputStream().use { out -> LocalDocumentInput.copy(input,out,maxBytes(kind)) }
            validate(output,kind)
        } catch (e: Exception) { output.delete(); throw e }
    }
    fun validate(file: File,kind:OfficeKind=OfficeKind.DOCX):Long {
        LocalDocumentInput.requireZip(file,kind.label)
        return try {
            if(kind==OfficeKind.ODT||kind==OfficeKind.ODS){OdfPackagePolicy.validate(file,kind.extension);file.length()}
            else validateInternal(file,kind,intArrayOf(0))
        }catch(e:ZipException){throw LocalDocumentInput.brokenZip(kind.label,e)}catch(e:java.io.EOFException){throw LocalDocumentInput.brokenZip(kind.label,e)}
    }
    private fun validateInternal(file:File,kind:OfficeKind,budget:IntArray,nested:Boolean=false):Long {
        val cap=if(nested)LEGACY_MAX_BYTES else maxBytes(kind)
        require(file.length() in 1..cap.toLong()) { "${kind.label} supports files up to ${cap/(1024*1024)} MiB." }
        return ZipFile(file).use { zip ->
            val names = mutableSetOf<String>(); val lowerNames=mutableSetOf<String>(); var total = 0L; val buffer = ByteArray(8192)
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement(); val name = entry.name
                require(names.size < MAX_ENTRIES && ++budget[0]<=MAX_ENTRIES && names.add(name)) { "Too many or duplicate ${kind.label} parts." }
                require(!name.startsWith('/') && !name.startsWith('\\') && '\\' !in name && name.split('/').none { it == ".." }) { "Unsafe ${kind.label} part name." }
                require(entry.size in 0..(MAX_EXPANDED_BYTES-total)) { "${kind.label} expanded size exceeds the safe 24 MiB limit." }
                val lower=name.lowercase(java.util.Locale.ROOT)
                require(lowerNames.add(lower) && '%' !in name && ':' !in name && '\u0000' !in name && name.split('/').none{it=="."}) { "Ambiguous or encoded ${kind.label} part name." }
                require(!lower.endsWith("vbaproject.bin") && !lower.endsWith("vbadata.xml") && (!lower.contains("/embeddings/") || kind==OfficeKind.PPTX && lower.startsWith("ppt/embeddings/") && lower.endsWith(".xlsx")) && !lower.contains("/activex/") && !lower.contains("/macrosheets/") && !lower.contains("/dialogsheets/")) { "Macros, ActiveX and unsupported embedded objects cannot be opened." }
                if(kind==OfficeKind.XLSX) require(!lower.startsWith("xl/externallinks/") && !lower.startsWith("xl/querytables/") && lower!="xl/connections.xml" && !lower.startsWith("xl/model/") && !lower.startsWith("xl/queries/") && !lower.startsWith("customxml/") && !lower.startsWith("xl/webextensions/")) { "External links, Power Query, data models and web extensions are not supported by the offline XLSX editor." }
                if(kind==OfficeKind.PPTX) {
                    require(!lower.startsWith("customxml/") && !lower.startsWith("ppt/webextensions/") && !lower.startsWith("ppt/slidesyncdata/") && !lower.startsWith("ppt/externallinks/")) { "External data or extensions unsupported." }
                    require(!(lower.startsWith("ppt/media/") && lower.substringAfterLast('.') in setOf("mp4","m4v","mov","avi","wmv","wma","mp3","wav","aac","m4a","ogg","webm","mpg","mpeg"))) { "Embedded audio/video unsupported." }
                }
                require(entry.size in 0..MAX_EXPANDED_BYTES) { "${kind.label} expanded size exceeds the safe 24 MiB limit." }
                // Count actual decompressed bytes and verify the archive CRC;
                // ZipFile streams alone do not promise CRC verification.
                val crc=CRC32();var actual=0L
                val xmlBytes=if(lower.endsWith(".xml")||lower.endsWith(".rels"))java.io.ByteArrayOutputStream(minOf(entry.size.toInt(),32*1024)) else null
                zip.getInputStream(entry).use { input ->
                    while(true) {
                        val n=input.read(buffer);if(n<0)break
                        if(n==0)throw LocalDocumentInput.brokenZip(kind.label)
                        total+=n;actual+=n
                        require(total<=MAX_EXPANDED_BYTES){"${kind.label} expanded size exceeds the safe 24 MiB limit."}
                        if(actual>entry.size)throw LocalDocumentInput.brokenZip(kind.label)
                        crc.update(buffer,0,n);xmlBytes?.write(buffer,0,n)
                    }
                }
                if(actual!=entry.size||crc.value!=entry.crc)throw LocalDocumentInput.brokenZip(kind.label)
                if(xmlBytes!=null) {
                    val xml=try{Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(xmlBytes.toByteArray())).toString()}
                        catch(e:java.nio.charset.CharacterCodingException){throw IllegalArgumentException("Unsupported Office XML encoding; save an ordinary UTF-8 Office copy.",e)}
                    require('\u0000' !in xml&&!xml.contains("<!DOCTYPE",true)&&!xml.contains("<!ENTITY",true)){"Unsafe XML part"}
                }
            }
            if(!setOf("[Content_Types].xml", "_rels/.rels", kind.mainPart).all{it in names}) {
                val actual=OfficeKind.entries.firstOrNull{it!=kind&&it in setOf(OfficeKind.DOCX,OfficeKind.XLSX,OfficeKind.PPTX)&&it.mainPart in names}
                if(actual!=null)throw LocalDocumentInput.wrongOfficeKind(kind.label,actual.label)
                if("mimetype" in names&&zip.getEntry("mimetype").size in 1..128) {
                    val mt=zip.getInputStream(zip.getEntry("mimetype")).use{it.readBytes().toString(Charsets.US_ASCII)}
                    val other=when(mt){OfficeKind.ODT.mime->"ODT";OfficeKind.ODS.mime->"ODS";"application/epub+zip"->"EPUB";else->null}
                    if(other!=null)throw LocalDocumentInput.wrongOfficeKind(kind.label,other)
                }
                throw LocalDocumentInput.Refusal(LocalDocumentInput.Code.WRONG_FORMAT,"The package does not contain the required ${kind.label} document parts. Choose a valid Office document, not a renamed ZIP.")
            }
            if(kind!=OfficeKind.DOCX) {
                val content=zip.getInputStream(zip.getEntry("[Content_Types].xml")).use{it.readBytes().toString(Charsets.UTF_8)}
                val mainType=if(kind==OfficeKind.XLSX) "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml" else "application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"
                require(content.contains(mainType) && !content.contains("macroEnabled",true) && !content.contains("vbaProject",true)) { "Not a macro-free ${kind.label} package." }
                if(kind==OfficeKind.PPTX) require(names.any{Regex("ppt/slides/slide[0-9]+\\.xml").matches(it)}) { "No presentation slide found." }
                names.filter{it.endsWith(".rels",true)}.forEach { rel ->
                    val body=zip.getInputStream(zip.getEntry(rel)).use{it.readBytes().toString(Charsets.UTF_8)}
                    requireSafeRelationships(body,kind,rel)
                }
            }
            if(kind==OfficeKind.DOCX) {
                val types=zip.getInputStream(zip.getEntry("[Content_Types].xml")).use{it.readBytes().toString(Charsets.UTF_8)}
                require(types.contains("application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml")&&
                    !types.contains("macroEnabled",true)&&!types.contains("vbaProject",true)&&!types.contains("activeX",true)&&!types.contains("oleObject",true)) {
                    "Not a supported macro-free DOCX document. Save an ordinary .docx copy."
                }
            }
            if(kind==OfficeKind.PPTX) {
                val embedded=names.filter{it.lowercase().startsWith("ppt/embeddings/") && it.lowercase().endsWith(".xlsx")}
                require(embedded.size<=4){"Too many embedded chart workbooks."}
                for(name in embedded) {
                    require(zip.getEntry(name).size<=LEGACY_MAX_BYTES){"Embedded workbook too large."}
                    val tmp=File.createTempFile("chart-",".xlsx",file.parentFile)
                    try { zip.getInputStream(zip.getEntry(name)).use{input->tmp.outputStream().use{output->input.copyTo(output)}}; total+=validateInternal(tmp,OfficeKind.XLSX,budget,nested=true); require(total<=MAX_EXPANDED_BYTES){"Combined expansion exceeds limit."} } finally {tmp.delete()}
                }
            }
            total
        }
    }
    private fun requireSafeRelationships(xml:String,kind:OfficeKind,rel:String) {
        require('\u0000' !in xml && !xml.contains("<!DOCTYPE",true) && !xml.contains("<!ENTITY",true)) { "DTD, entity, or unsupported relationship encoding." }
        val factory=SAXParserFactory.newInstance(); factory.isNamespaceAware=true
        val reader=factory.newSAXParser().xmlReader
        reader.entityResolver=org.xml.sax.EntityResolver { _,_ -> throw org.xml.sax.SAXException("External XML entity forbidden") }
        reader.contentHandler=object:DefaultHandler(){
            override fun startElement(uri:String?,localName:String?,qName:String?,attrs:Attributes){
                if(localName=="Relationship" || qName=="Relationship") {
                    val mode=attrs.getValue("TargetMode")
                    val target=attrs.getValue("Target").orEmpty().trim()
                    if(kind==OfficeKind.PPTX) {
                        val type=attrs.getValue("Type").orEmpty()
                        require(!type.endsWith("/oleObject",true) && !type.endsWith("/control",true)){"OLE/active content unsupported."}
                        if(target.contains("embeddings/",true)) require(rel.startsWith("ppt/charts/_rels/") && target.endsWith(".xlsx",true) && type.endsWith("/package")){"Only inert chart workbook relationships supported."}
                    }
                    val inertLink=kind==OfficeKind.PPTX && (rel.startsWith("ppt/slides/_rels/") || Regex("ppt/notesSlides/_rels/notesSlide[0-9]+\\.xml\\.rels").matches(rel)) && mode.equals("External",true) && attrs.getValue("Type")=="http://schemas.openxmlformats.org/officeDocument/2006/relationships/hyperlink" && try { val u=java.net.URI(target); u.scheme in setOf("http","https") && u.host!=null && u.userInfo==null } catch(_:Exception){false}
                    require(inertLink || ((mode==null || mode.equals("Internal",true)) && !target.startsWith("//") && !Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(target))) { "External data relationships are not supported by the offline editor." }
                }
            }
        }
        try { reader.parse(InputSource(StringReader(xml))) } catch(e:Exception) { throw IllegalArgumentException("Unsafe or malformed Office relationships.",e) }
    }
    fun decodeSave(data: String): ByteArray {
        require(data.length <= ((LEGACY_MAX_BYTES + 2) / 3) * 4) { "Legacy editor save exceeds 2 MiB; reopen with the current editor." }
        val bytes = Base64.getDecoder().decode(data)
        require(bytes.size in 1..LEGACY_MAX_BYTES) { "Legacy editor save exceeds 2 MiB; reopen with the current editor." }
        return bytes
    }
    fun assetPath(path: String?,kind:OfficeKind=OfficeKind.DOCX): String? {
        if (path == null || !path.startsWith("/assets/${kind.assetFolder}/")) return null
        val parts = path.removePrefix("/").split('/')
        if (parts.any { it.isEmpty() || it == "." || it == ".." || '\\' in it || '%' in it || ':' in it }) return null
        return parts.drop(1).joinToString("/")
    }
}

data class DocxSession(override val staged: File) : WebDocumentSession {
    override val kind=OfficeKind.DOCX
    companion object {
        fun load(input: InputStream, cache: File): DocxSession {
            cache.mkdirs(); require(cache.isDirectory) { "Private staging storage unavailable." }
            val file = File.createTempFile("docx-", ".docx", cache)
            input.use { DocxPolicy.copyBounded(it, file) }
            return DocxSession(file)
        }
    }
}
