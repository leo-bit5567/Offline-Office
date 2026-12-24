package org.example.officeshell

/** Pure bounded classification, no resolver, no network. Supported exact MIME and names only. */
object ImportPolicy {
 enum class Kind(val extension:String,val mime:String,val maxBytes:Long?) {
  DOCX("docx","application/vnd.openxmlformats-officedocument.wordprocessingml.document",2L*1024*1024),
  XLSX("xlsx","application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",2L*1024*1024),
  PPTX("pptx","application/vnd.openxmlformats-officedocument.presentationml.presentation",2L*1024*1024),
  EPUB("epub","application/epub+zip",4L*1024*1024),
  PDF("pdf","application/pdf",16L*1024*1024),
  ODT("odt","application/vnd.oasis.opendocument.text",2L*1024*1024),
  ODS("ods","application/vnd.oasis.opendocument.spreadsheet",2L*1024*1024),
  NOTEBOOK("onb","application/vnd.offlineoffice.notebook",16L*1024*1024),
  TEXT("txt","text/plain",null)
 }
 data class Selection(val name:String,val kind:Kind)
 val textExtensions=setOf("txt","md","markdown","csv","tsv","json","xml","yaml","yml","html","htm","css","js","ts","kt","java","py","c","cpp","h","rs","go","log","ini","conf","toml")
 private val textMimes=setOf("text/plain","text/markdown","text/csv","text/tab-separated-values","application/json","application/xml","text/xml","text/html","text/css","text/javascript","application/javascript","application/x-yaml","text/yaml")
 private val generic=setOf("application/octet-stream","application/zip","*/*")
 fun mimeKind(mime:String?):Kind?=mime?.substringBefore(';')?.trim()?.lowercase()?.let{v->if(v in textMimes)Kind.TEXT else Kind.entries.firstOrNull{it!=Kind.TEXT&&v==it.mime}}
 fun recognizedSuffix(name:String)=name.substringAfterLast('.',"").lowercase().let{it in textExtensions||Kind.entries.any{k->k.extension==it}}
 fun acceptableUri(scheme:String?,authority:String?)=scheme=="content"&&!authority.isNullOrBlank()
 fun select(displayName:String?,providerMime:String?,intentMime:String?,size:Long?):Selection {
  val name=displayName.orEmpty().substringAfterLast('/').substringAfterLast('\\').filter{it.code>=32&&it.code!=127}.trim().take(180).ifEmpty{"document"}
  val ext=name.substringAfterLast('.',"").lowercase();val named=if(ext in textExtensions)Kind.TEXT else Kind.entries.firstOrNull{it!=Kind.TEXT&&it.extension==ext}
  val p=providerMime?.substringBefore(';')?.trim()?.lowercase();val i=intentMime?.substringBefore(';')?.trim()?.lowercase();val pk=mimeKind(p);val ik=mimeKind(i)
  if(p!=null&&p !in generic&&pk==null) error("Unsupported provider MIME: $p")
  if(pk!=null&&ik!=null&&pk!=ik)error("Provider and supplied file types disagree")
  val hinted=pk?:ik
  if(named!=null&&hinted!=null&&named!=hinted)error("File name and MIME type disagree")
  if(named==null&&ext.isNotEmpty())error("Unsupported file extension: .$ext")
  val kind=named?:hinted?:error("Unknown file type; choose a supported document with a recognizable extension")
  if(size!=null&&size>=0&&kind.maxBytes!=null)require(size<=kind.maxBytes){"File exceeds ${kind.maxBytes/(1024*1024)} MiB limit"}
  val outputName=if(named==null)"$name.${kind.extension}" else name
  return Selection(outputName,kind)
 }
}
