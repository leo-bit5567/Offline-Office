package org.example.officeshell
import org.junit.Test
import org.junit.Assert.*
import java.io.File
import java.util.zip.*
class NotesExportPolicyTest {
    private val dir=File(requireNotNull(javaClass.getResource("/notes/edited.pptx")).toURI()).parentFile
    private val src=File(dir,"fixtures/notes-reordered.pptx")
    private val edited=File(dir,"edited.pptx")
    private val notes="ppt/notesSlides/notesSlide4.xml"
    private fun rewrite(source:File,output:File,part:String,fn:(String)->String){ZipFile(source).use{a->ZipOutputStream(output.outputStream()).use{z->for(e in a.entries().toList()){z.putNextEntry(ZipEntry(e.name));val b=a.getInputStream(e).use{it.readBytes()};z.write(if(e.name==part){val old=b.toString(Charsets.UTF_8);val n=fn(old);require(n!=old){"Mutation missing"};n.toByteArray()}else b);z.closeEntry()}}}}
    private inline fun tmp(block:(File,File)->Unit){val d=kotlin.io.path.createTempDirectory().toFile();try{block(File(d,"a.pptx"),File(d,"b.pptx"))}finally{d.deleteRecursively()}}
    @Test fun genuineExactEditAndNoOp(){DeckExportPolicy.verify(src,edited);DeckExportPolicy.verify(src,src)}
    @Test fun foreignFieldHyperlinkRejected(){tmp{a,_->for(pair in listOf("FOREIGN-T" to "HACKED","LINK-NEIGHBOR" to "HACKED","<a:t>4</a:t>" to "<a:t>5</a:t>")){rewrite(src,a,notes){it.replace(pair.first,pair.second)};assertThrows(IllegalArgumentException::class.java){DeckExportPolicy.verify(src,a)}}}}
    @Test fun geometryAttributesAndWhitespaceRejected(){tmp{a,_->for(pair in listOf("b=\"1\"" to "b=\"0\"","<d:t>" to "<d:t xml:space=\"preserve\">","<d:t>Mixed" to "<d:t> Mixed","<d:t>Mixed" to "<d:t>&#10;Mixed","</d:t></a:r>" to "</d:t></a:r><a:r><a:t>Extra</a:t></a:r>")){rewrite(src,a,notes){it.replaceFirst(pair.first,pair.second)};assertThrows(IllegalArgumentException::class.java){DeckExportPolicy.verify(src,a)}}}}
    @Test fun secondDuplicateOrdinaryRunAllowed(){tmp{a,_->rewrite(src,a,notes){it.replace("<a:t>Mixed note العربية &amp; English</a:t>","<a:t>Second changed العربية</a:t>")};DeckExportPolicy.verify(src,a)}}
    @Test fun duplicateSlideRelationshipRejected(){tmp{a,b->val rel="ppt/slides/_rels/slide4.xml.rels";rewrite(src,a,rel){val tag=Regex("<Relationship [^>]*/>").find(it)!!.value;it.replace("</Relationships>",tag+"</Relationships>")};rewrite(a,b,notes){it.replaceFirst("<d:t>Mixed","<d:t>Edited")};assertThrows(IllegalArgumentException::class.java){DeckExportPolicy.verify(a,b)}}}
    @Test fun sharedNotesRejected(){tmp{a,b->val rel="ppt/slides/_rels/slide1.xml.rels";rewrite(src,a,rel){it.replace("../notesSlides/notesSlide1.xml","../notesSlides/notesSlide4.xml")};rewrite(a,b,notes){it.replaceFirst("<d:t>Mixed","<d:t>Edited")};assertThrows(IllegalArgumentException::class.java){DeckExportPolicy.verify(a,b)}}}
    @Test fun duplicateRunPropertiesRejected(){tmp{a,b->rewrite(src,a,notes){it.replaceFirst("<a:r><d:t>","<a:r><a:rPr/><a:rPr/><d:t>")};rewrite(a,b,notes){it.replaceFirst("<d:t>Mixed","<d:t>Edited")};assertThrows(IllegalArgumentException::class.java){DeckExportPolicy.verify(a,b)}}}
    @Test fun nonNotesPackagePartRejected(){tmp{a,_->rewrite(src,a,"ppt/notesSlides/_rels/notesSlide4.xml.rels"){it.replace("https://example.invalid/never","https://example.invalid/other")};assertThrows(IllegalArgumentException::class.java){DeckExportPolicy.verify(src,a)}}}
    @Test fun multipleBodyPlaceholdersRejected(){tmp{a,b->rewrite(src,a,notes){it.replace("type=\"sldNum\"","type=\"body\"")};rewrite(a,b,notes){it.replaceFirst("<d:t>Mixed","<d:t>Edited")};assertThrows(IllegalArgumentException::class.java){DeckExportPolicy.verify(a,b)}}}
}
