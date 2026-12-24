package org.example.officeshell

import java.io.File
import java.io.InputStream
import java.util.Base64
import java.util.zip.ZipFile
import java.io.StringReader
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.InputSource
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

object DocxPolicy {
    const val MAX_BYTES = 2 * 1024 * 1024
    const val MAX_EXPANDED_BYTES = 24 * 1024 * 1024L
    const val MAX_ENTRIES = 512
    const val MIME = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    const val ORIGIN = "https://appassets.androidplatform.net"
    const val INDEX_URL = "$ORIGIN/assets/docx/index.html"
    const val DOCUMENT_URL = "$ORIGIN/document/current.docx"
    fun supported(name: String, mime: String?) = name.endsWith(".docx", true) && (mime == null || mime == MIME || mime == "application/octet-stream" || mime == "application/zip")
    fun copyBounded(input: InputStream, output: File, kind:OfficeKind=OfficeKind.DOCX) {
        try {
            output.outputStream().use { out ->
                val buffer = ByteArray(8192); var bytes = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (count == 0) error("Could not read complete document")
                    bytes += count
                    require(bytes <= MAX_BYTES) { "${kind.label} proof supports files up to 2 MiB." }
                    out.write(buffer,0,count)
                }
            }
            validate(output,kind)
        } catch (e: Exception) { output.delete(); throw e }
    }
    fun validate(file: File,kind:OfficeKind=OfficeKind.DOCX):Long = if(kind==OfficeKind.ODT||kind==OfficeKind.ODS){OdfPackagePolicy.validate(file,kind.extension);file.length()}else validateInternal(file,kind,intArrayOf(0))
    private fun validateInternal(file:File,kind:OfficeKind,budget:IntArray):Long {
        require(file.length() in 1..MAX_BYTES.toLong()) { "${kind.label} proof supports files up to 2 MiB." }
        return ZipFile(file).use { zip ->
            val names = mutableSetOf<String>(); val lowerNames=mutableSetOf<String>(); var total = 0L; val buffer = ByteArray(8192)
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement(); val name = entry.name
                require(names.size < MAX_ENTRIES && ++budget[0]<=MAX_ENTRIES && names.add(name)) { "Too many or duplicate ${kind.label} parts." }
                require(!name.startsWith('/') && !name.startsWith('\\') && '\\' !in name && name.split('/').none { it == ".." }) { "Unsafe ${kind.label} part name." }
                val lower=name.lowercase()
                if(kind!=OfficeKind.DOCX && (lower.endsWith(".xml")||lower.endsWith(".rels"))) {
                    require(entry.size in 0..MAX_EXPANDED_BYTES){"Oversize XML part"}
                    val xml=zip.getInputStream(entry).use{input->val buf=ByteArray(8192);val out=java.io.ByteArrayOutputStream();while(true){val n=input.read(buf);if(n<0)break;require(out.size()+n<=MAX_EXPANDED_BYTES){"Oversize XML part"};out.write(buf,0,n)};Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(out.toByteArray())).toString()}
                    require('\u0000' !in xml&&!xml.contains("<!DOCTYPE",true)&&!xml.contains("<!ENTITY",true)){"Unsafe XML part"}
                }
                if(kind!=OfficeKind.DOCX) require(lowerNames.add(lower) && '%' !in name && ':' !in name) { "Ambiguous or encoded ${kind.label} part name." }
                require(!lower.endsWith("vbaproject.bin") && !lower.endsWith("vbadata.xml") && (!lower.contains("/embeddings/") || kind==OfficeKind.PPTX && lower.startsWith("ppt/embeddings/") && lower.endsWith(".xlsx")) && !lower.contains("/activex/") && !lower.contains("/macrosheets/") && !lower.contains("/dialogsheets/")) { "Macros or embedded/ActiveX objects are outside this prototype." }
                if(kind==OfficeKind.XLSX) require(!lower.startsWith("xl/externallinks/") && !lower.startsWith("xl/querytables/") && lower!="xl/connections.xml" && !lower.startsWith("xl/model/") && !lower.startsWith("xl/queries/") && !lower.startsWith("customxml/") && !lower.startsWith("xl/webextensions/")) { "External links, Power Query, data models and web extensions are outside this offline XLSX proof." }
                if(kind==OfficeKind.PPTX) {
                    require(!lower.startsWith("customxml/") && !lower.startsWith("ppt/webextensions/") && !lower.startsWith("ppt/slidesyncdata/") && !lower.startsWith("ppt/externallinks/")) { "External data or extensions unsupported." }
                    require(!(lower.startsWith("ppt/media/") && lower.substringAfterLast('.') in setOf("mp4","m4v","mov","avi","wmv","wma","mp3","wav","aac","m4a","ogg","webm","mpg","mpeg"))) { "Embedded audio/video unsupported." }
                }
                require(entry.size in 0..MAX_EXPANDED_BYTES) { "${kind.label} expanded size exceeds prototype limit." }
                zip.getInputStream(entry).use { input ->
                    while(true) { val n = input.read(buffer); if(n < 0) break; total += n; require(total <= MAX_EXPANDED_BYTES) { "${kind.label} expanded size exceeds 24 MiB prototype limit." } }
                }
            }
            require(setOf("[Content_Types].xml", "_rels/.rels", kind.mainPart).all { it in names }) { "Invalid ${kind.label} package: required parts missing." }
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
            if(kind==OfficeKind.PPTX) {
                val embedded=names.filter{it.lowercase().startsWith("ppt/embeddings/") && it.lowercase().endsWith(".xlsx")}
                require(embedded.size<=4){"Too many embedded chart workbooks."}
                for(name in embedded) {
                    require(zip.getEntry(name).size<=MAX_BYTES){"Embedded workbook too large."}
                    val tmp=File.createTempFile("chart-",".xlsx",file.parentFile)
                    try { zip.getInputStream(zip.getEntry(name)).use{input->tmp.outputStream().use{output->input.copyTo(output)}}; total+=validateInternal(tmp,OfficeKind.XLSX,budget); require(total<=MAX_EXPANDED_BYTES){"Combined expansion exceeds limit."} } finally {tmp.delete()}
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
                    require(inertLink || ((mode==null || mode.equals("Internal",true)) && !target.startsWith("//") && !Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(target))) { "External data relationships are outside this offline editing proof." }
                }
            }
        }
        try { reader.parse(InputSource(StringReader(xml))) } catch(e:Exception) { throw IllegalArgumentException("Unsafe or malformed Office relationships.",e) }
    }
    fun decodeSave(data: String): ByteArray {
        require(data.length <= ((MAX_BYTES + 2) / 3) * 4) { "Saved document exceeds 2 MiB prototype limit." }
        val bytes = Base64.getDecoder().decode(data)
        require(bytes.size in 1..MAX_BYTES) { "Saved document exceeds 2 MiB prototype limit." }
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
