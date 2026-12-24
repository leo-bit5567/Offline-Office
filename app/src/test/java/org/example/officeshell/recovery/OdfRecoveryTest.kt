package org.example.officeshell.recovery

import org.example.officeshell.*
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.io.File

class OdfRecoveryTest {
    private fun fixture(path:String)=checkNotNull(javaClass.getResourceAsStream("/odf/$path")).use{it.readBytes()}
    @Test fun actualOpenDocumentEditsRecoverThroughIndex(){
        val root=Files.createTempDirectory("odf-tab").toFile()
        try{
            val index=NativeRecoveryIndex(root,20)
            for((ext,kind,officeKind) in listOf(Triple("odt",NativeRecoveryIndex.Kind.ODT,OfficeKind.ODT),Triple("ods",NativeRecoveryIndex.Kind.ODS,OfficeKind.ODS))){
                val original=fixture("fixtures/fixture.$ext");val edited=fixture("edited.$ext")
                OdfSession.load(original.inputStream(),File(root,"working"),officeKind).use{assertEquals(officeKind,it.kind)}
                val start=index.start("fixture.$ext",kind,"content://fixture/document.$ext",original)
                start.session.use { session ->
                    assertEquals(RecoveryStore.Commit.UNCHANGED,session.checkpoint(session.markDirty(),original))
                    assertEquals(RecoveryStore.Commit.VERIFIED,session.checkpoint(session.markDirty(),edited))
                }
                index.restore(start.entry.id).session.use { restored ->assertArrayEquals(edited,restored.restore().bytes)}
                assertEquals(kind,index.list().first{it.id==start.entry.id}.kind)
            }
        }finally{root.deleteRecursively()}
    }
}
