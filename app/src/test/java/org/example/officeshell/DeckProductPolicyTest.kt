package org.example.officeshell

import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class DeckProductPolicyTest {
    private inline fun check(block:(File,File)->Unit){
        val dir=kotlin.io.path.createTempDirectory().toFile()
        try{
            val old=File(dir,"original.pptx")
            old.writeBytes(javaClass.getResourceAsStream("/adversarial.pptx")!!.readBytes())
            block(old,File(dir,"edited.pptx"))
        }finally{dir.deleteRecursively()}
    }
    private fun mutate(a:File,b:File,part:String,change:(String)->String){
        ZipFile(a).use{z->ZipOutputStream(b.outputStream()).use{o->
            for(e in z.entries().toList()){
                o.putNextEntry(ZipEntry(e.name));val bytes=z.getInputStream(e).use{it.readBytes()}
                o.write(if(e.name==part){val s=bytes.toString(Charsets.UTF_8);val out=change(s);require(s!=out);out.toByteArray()}else bytes);o.closeEntry()
            }
        }}
    }
    @Test fun allowsOrdinaryTextShapePositionAndSize(){
        check{a,b->
            mutate(a,b,"ppt/slides/slide4.xml"){it.replaceFirst("<a:off x=\"457200\"","<a:off x=\"830000\"")}
            DeckExportPolicy.verify(a,b)
        }
    }
    @Test fun permitsBoldItalicFontSizeOnOrdinaryRun(){
        check{a,b->
            mutate(a,b,"ppt/slides/slide4.xml"){it.replaceFirst("<a:r><a:t>PRESERVE-SLIDE-04","<a:r><a:rPr b=\"1\" i=\"1\" sz=\"2200\"/><a:t>PRESERVE-SLIDE-04")}
            DeckExportPolicy.verify(a,b)
        }
    }
    @Test fun allowsChangingOnlySlideDisplayOrder(){
        check{a,b->
            mutate(a,b,"ppt/presentation.xml"){
                val runs=Regex("<p:sldId [^>]+/>").findAll(it).toList()
                require(runs.size==8)
                it.substring(0,runs.first().range.first)+runs.reversed().joinToString(""){m->m.value}+it.substring(runs.last().range.last+1)
            }
            DeckExportPolicy.verify(a,b)
        }
    }
    @Test fun refusesUnsupportedStyleAndForeignShapeMutation(){
        check{a,b->
            mutate(a,b,"ppt/slides/slide4.xml"){it.replaceFirst("<a:r><a:t>PRESERVE-SLIDE-04","<a:r><a:rPr lang=\"xx\"/><a:t>PRESERVE-SLIDE-04")}
            assertThrows(IllegalArgumentException::class.java){DeckExportPolicy.verify(a,b)}
            mutate(a,b,"ppt/slides/slide4.xml"){it.replaceFirst("<a:r><a:t>PRESERVE-SLIDE-04","<a:r><a:rPr sz=\"99999\"/><a:t>PRESERVE-SLIDE-04")}
            assertThrows(IllegalArgumentException::class.java){DeckExportPolicy.verify(a,b)}
        }
    }
    @Test fun refusesXmlHeaderMutationEvenWithAllowedEdit(){
        check{a,b->
            mutate(a,b,"ppt/slides/slide4.xml"){
                it.replaceFirst("<a:off x=\"457200\"","<a:off x=\"830000\"").replaceFirst("<p:sld ","<?unknown injected?><p:sld ")
            }
            assertThrows(IllegalArgumentException::class.java){DeckExportPolicy.verify(a,b)}
        }
    }
    @Test fun allowsPictureMoveWithoutChangingImagePart(){
        check{a,b->
            mutate(a,b,"ppt/slides/slide4.xml"){it.replaceFirst("<a:off x=\"4572000\"","<a:off x=\"4800000\"")}
            DeckExportPolicy.verify(a,b)
        }
    }
    @Test fun allowsFormattingAnOrdinarySingleRunTableCell(){
        check{a,b->
            mutate(a,b,"ppt/slides/slide2.xml"){it.replaceFirst("<a:r><a:t>Arabic العربية","<a:r><a:rPr b=\"1\"/><a:t>Arabic العربية")}
            DeckExportPolicy.verify(a,b)
        }
    }
}
