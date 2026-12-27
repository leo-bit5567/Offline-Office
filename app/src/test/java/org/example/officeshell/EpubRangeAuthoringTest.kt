package org.example.officeshell

import org.junit.Test
import org.junit.Assert.*
import java.io.File
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import java.util.zip.ZipEntry
import java.util.zip.CRC32
import org.w3c.dom.Element

class EpubRangeAuthoringTest {
 private fun fixture()=javaClass.getResourceAsStream("/book.epub")!!.use{it.readBytes()}
 private fun parts(bytes:ByteArray)=ZipInputStream(bytes.inputStream()).use{z->val out=linkedMapOf<String,ByteArray>();while(true){val e=z.nextEntry?:break;out[e.name]=z.readBytes()};out}
 private fun pack(parts:Map<String,ByteArray>):ByteArray{val out=ByteArrayOutputStream();ZipOutputStream(out).use{z->for((name,value) in parts){val e=ZipEntry(name);if(name=="mimetype"){e.method=ZipEntry.STORED;e.size=value.size.toLong();e.compressedSize=e.size;e.crc=CRC32().apply{update(value)}.value};z.putNextEntry(e);z.write(value);z.closeEntry()}};return out.toByteArray()}
 private fun withInline():ByteArray{val files=parts(fixture());val name="OEBPS/one.xhtml";val x=String(files.getValue(name),Charsets.UTF_8);files[name]=x.replace("<p>EPUB-EDIT-ME-001</p>","<p id=\"inline\">Start <em>bold word</em> and <a href=\"two.xhtml\">linked</a> end 😀 العربية</p><p>Remove me safely</p>").toByteArray();return pack(files)}
 @Test fun crossInlineRangeRealSavePreservesMarkupStylesAndUnicode(){
  val root=Files.createTempDirectory("epub-range").toFile();try{
   val original=withInline();val path="OEBPS/one.xhtml";var dirty=0
   EpubSession.load(original.inputStream(),root).use{book->
    fun apply(r:EpubSession.AuthorRequest)=book.authorForUi(r,{true},{dirty++})
    val p=book.paragraphs(path).single{it.text.startsWith("Start")};val target="word and link";val from=p.text.indexOf(target);val end=from+target.length
    val formatted=EpubSession.AuthorRequest("Format or replace range",path,paragraph=p,start=from,end=end,rangeFormat="underline",family="serif",size="1.5",alignment="center")
    apply(formatted);assertEquals(1,dirty)
    val rich=book.richPreview(path);val word=rich.single{it.text=="word"};assertEquals("serif",word.fontFamily);assertEquals(1.5f,word.fontSize,0f);assertEquals("center",word.alignment);assertTrue(word.italic&&word.underline)
    val linked=rich.single{it.text=="link"};assertTrue(linked.underline);assertEquals("serif",linked.fontFamily);val remainder=rich.single{it.text=="ed"};assertFalse(remainder.underline);assertNull(remainder.fontFamily)
    val formattedBytes=book.export();val formattedParts=parts(formattedBytes);val x=EpubEditor.parse(formattedParts.getValue(path));val paragraph=EpubEditor.all(x,EpubEditor.X,"p").single{it.getAttribute("id")=="inline"}
    assertEquals(p.text,paragraph.textContent);val anchor=EpubEditor.all(x,EpubEditor.X,"a").single();assertEquals("two.xhtml",anchor.getAttribute("href"));assertEquals("linked",anchor.textContent);assertEquals("bold word",EpubEditor.all(x,EpubEditor.X,"em").single().textContent)
    val css=formattedParts.keys.single{it.endsWith("office-style-1.css")};assertTrue(String(formattedParts.getValue(css)).contains("font-size: 1.5rem;"));assertArrayEquals(parts(original)["OEBPS/style.css"],formattedParts["OEBPS/style.css"]);assertArrayEquals(parts(original)["OEBPS/two.xhtml"],formattedParts["OEBPS/two.xhtml"])
    // Exact range identity must expire after the first mutation, including style-only chapter mutations.
    assertThrows(IllegalArgumentException::class.java){apply(formatted)};assertEquals(1,dirty);assertArrayEquals(formattedBytes,book.export())
    val updated=book.paragraphs(path).single{it.text.startsWith("Start")};val emoji=updated.text.indexOf("😀");assertThrows(IllegalArgumentException::class.java){apply(EpubSession.AuthorRequest("Format or replace range",path,paragraph=updated,start=emoji+1,end=emoji+2,rangeFormat="bold"))};assertArrayEquals(formattedBytes,book.export())
    val crossesLink=updated.text.indexOf("and linked");assertThrows(IllegalArgumentException::class.java){apply(EpubSession.AuthorRequest("Format or replace range",path,a="replacement",paragraph=updated,start=crossesLink,end=crossesLink+"and linked".length,replaceRange=true))};assertArrayEquals(formattedBytes,book.export())
    apply(EpubSession.AuthorRequest("Format or replace range",path,a="edited",paragraph=updated,start=from,end=end,replaceRange=true,rangeFormat="bold"));assertEquals(2,dirty)
    val after=book.paragraphs(path).single{it.text.startsWith("Start")};assertEquals(p.text.replace(target,"edited"),after.text);assertFalse(after.deletable)
    assertThrows(IllegalArgumentException::class.java){apply(EpubSession.AuthorRequest("Delete paragraph",path,paragraph=after))};assertEquals(2,dirty)
    val remove=book.paragraphs(path).single{it.text=="Remove me safely"};assertTrue(remove.deletable);apply(EpubSession.AuthorRequest("Delete paragraph",path,paragraph=remove));assertEquals(3,dirty)
    val output=book.export();assertArrayEquals(original,book.originalBytes());val saved=parts(output);val doc=EpubEditor.parse(saved.getValue(path));val old=EpubEditor.all(doc,EpubEditor.X,"p").single{it.getAttribute("id")=="inline"};assertEquals(after.text,old.textContent);assertEquals("two.xhtml",EpubEditor.all(doc,EpubEditor.X,"a").single().getAttribute("href"));assertArrayEquals(parts(original)["OEBPS/chart.png"],saved["OEBPS/chart.png"])
    EpubSession.load(output.inputStream(),File(root,"reopen")).use{cold->assertTrue(cold.paragraphs(path).any{it.text==after.text});assertFalse(cold.paragraphs(path).any{it.text=="Remove me safely"})}
    System.getProperty("epub.range.output")?.let{File(it).writeBytes(output)}
   }
  }finally{root.deleteRecursively()}
 }
 @Test fun chapterSiblingReorderNestedTocDeleteAndLandmarkPreservation(){
  val root=Files.createTempDirectory("epub-structured-toc").toFile();try{
   val src=File(root,"base.epub").apply{writeBytes(fixture())};val initial=EpubEditor(src.toPath());initial.addChapter("OEBPS/three.xhtml","c3","Three","Three",false)
   val n=initial.get("OEBPS/nav.xhtml");val ol=EpubEditor.one(n,EpubEditor.X,"ol");val links=EpubEditor.all(n,EpubEditor.X,"a");val inner=n.createElementNS(EpubEditor.X,"ol");links[0].parentNode.appendChild(inner);inner.appendChild(links[1].parentNode);inner.appendChild(links[2].parentNode)
   val landmarks=n.createElementNS(EpubEditor.X,"nav");landmarks.setAttributeNS("http://www.idpf.org/2007/ops","epub:type","landmarks");val h=n.createElementNS(EpubEditor.X,"h2");h.textContent="Landmarks";landmarks.appendChild(h);val list=n.createElementNS(EpubEditor.X,"ol");val li=n.createElementNS(EpubEditor.X,"li");val a=n.createElementNS(EpubEditor.X,"a");a.setAttribute("href","one.xhtml");a.setAttributeNS("http://www.idpf.org/2007/ops","epub:type","bodymatter");a.textContent="Start";li.appendChild(a);list.appendChild(li);landmarks.appendChild(list);EpubEditor.one(n,EpubEditor.X,"body").appendChild(landmarks);initial.put("OEBPS/nav.xhtml",n)
   val nested=File(root,"nested.epub");initial.save(nested.toPath());val original=nested.readBytes()
   EpubSession.load(original.inputStream(),File(root,"working")).use{book->
    fun apply(r:EpubSession.AuthorRequest)=book.authorForUi(r,{true},{})
    val added=apply(EpubSession.AuthorRequest("New chapter","OEBPS/one.xhtml","Fourth chapter","New chapter text")).selected!!
    val moved=apply(EpubSession.AuthorRequest("Move earlier","OEBPS/three.xhtml"));assertEquals(listOf("OEBPS/one.xhtml","OEBPS/three.xhtml","OEBPS/two.xhtml",added),moved.chapters)
    val before=book.export();assertThrows(IllegalArgumentException::class.java){apply(EpubSession.AuthorRequest("Move earlier","OEBPS/three.xhtml"))};assertArrayEquals(before,book.export())
    val removed=apply(EpubSession.AuthorRequest("Remove chapter","OEBPS/two.xhtml"));assertEquals(listOf("OEBPS/one.xhtml","OEBPS/three.xhtml",added),removed.chapters)
    val out=book.export();assertThrows(IllegalArgumentException::class.java){apply(EpubSession.AuthorRequest("Remove chapter","OEBPS/three.xhtml"))};assertArrayEquals(out,book.export());assertArrayEquals(original,nested.readBytes())
    val after=parts(out);assertFalse(after.containsKey("OEBPS/two.xhtml"));val nav=EpubEditor.parse(after.getValue("OEBPS/nav.xhtml"));val survivingLandmark=EpubEditor.all(nav,EpubEditor.X,"nav").single{it.getAttributeNS("http://www.idpf.org/2007/ops","type")=="landmarks"};assertEquals("Start",EpubEditor.all(nav,EpubEditor.X,"a").last().textContent);assertTrue(survivingLandmark.textContent.contains("Start"))
    System.getProperty("epub.structured.output")?.let{File(it).writeBytes(out)}
   }
  }finally{root.deleteRecursively()}
 }
}
