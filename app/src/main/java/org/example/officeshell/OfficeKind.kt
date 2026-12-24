package org.example.officeshell

import java.io.File
import java.io.InputStream

enum class OfficeKind(val extension:String,val assetFolder:String,val mime:String,val mainPart:String) {
    DOCX("docx","docx","application/vnd.openxmlformats-officedocument.wordprocessingml.document","word/document.xml"),
    XLSX("xlsx","sheet","application/vnd.openxmlformats-officedocument.spreadsheetml.sheet","xl/workbook.xml"),
    PPTX("pptx","deck","application/vnd.openxmlformats-officedocument.presentationml.presentation","ppt/presentation.xml"),
    ODT("odt","odt","application/vnd.oasis.opendocument.text","content.xml"),
    ODS("ods","ods","application/vnd.oasis.opendocument.spreadsheet","content.xml");
    val label get()=extension.uppercase()
    val indexUrl get()="${DocxPolicy.ORIGIN}/assets/$assetFolder/index.html"
    val documentUrl get()="${DocxPolicy.ORIGIN}/document/current.$extension"
    fun supports(name:String, providerMime:String?)=name.endsWith(".$extension",true) && (providerMime==null || providerMime==mime || providerMime=="application/octet-stream" || providerMime=="application/zip")
    companion object { fun forFile(name:String,mime:String?)=entries.firstOrNull{it.supports(name,mime)} }
}
sealed interface WebDocumentSession : DocumentSession {
    val staged:File
    val kind:OfficeKind
    override val family get()=Family.OFFICE
    override fun close(){staged.delete()}
}
data class SheetSession(override val staged:File):WebDocumentSession {
    override val kind=OfficeKind.XLSX
    companion object {
        fun load(input:InputStream,cache:File):SheetSession {
            cache.mkdirs(); require(cache.isDirectory){"Private staging storage unavailable."}
            val file=File.createTempFile("xlsx-",".xlsx",cache)
            input.use { DocxPolicy.copyBounded(it,file,OfficeKind.XLSX) }
            return SheetSession(file)
        }
    }
}

data class DeckSession(override val staged:File):WebDocumentSession {
    override val kind=OfficeKind.PPTX
    companion object { fun load(input:InputStream,cache:File):DeckSession {
        cache.mkdirs(); require(cache.isDirectory){"Private staging storage unavailable."}
        val file=File.createTempFile("pptx-",".pptx",cache)
        input.use { DocxPolicy.copyBounded(it,file,OfficeKind.PPTX) }
        return DeckSession(file)
    } }
}

/** Validated OpenDocument package, same origin-bounded editor bridge as OOXML. */
data class OdfSession(override val staged:File,override val kind:OfficeKind):WebDocumentSession {
    init{require(kind==OfficeKind.ODT||kind==OfficeKind.ODS)}
    companion object{
        fun load(input:InputStream,dir:File,kind:OfficeKind):OdfSession{
            require(kind==OfficeKind.ODT||kind==OfficeKind.ODS)
            require(dir.mkdirs()||dir.isDirectory)
            val file=File.createTempFile(kind.extension+"-","."+kind.extension,dir)
            input.use{DocxPolicy.copyBounded(it,file,kind)}
            return OdfSession(file,kind)
        }
    }
}
