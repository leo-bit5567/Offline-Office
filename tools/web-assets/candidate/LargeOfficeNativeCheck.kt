package org.example.officeshell

import org.example.officeshell.recovery.V6Recovery
import org.example.officeshell.recovery.RecoveryStore
import java.io.File
import java.nio.file.Files

/** Run against the independently generated test-large-office.py outputs.
 * Exercises the actual native preservation and recovery (not Android IPC). */
fun main(args:Array<String>){
    require(args.size==1);val fixtures=File(args[0]);val dir=Files.createTempDirectory("large-office-recovery").toFile()
    try {
        for(kind in listOf(OfficeKind.DOCX,OfficeKind.XLSX)){
            val before=File(fixtures,"original.${kind.extension}");val after=File(fixtures,"edited.${kind.extension}")
            require(before.length()>7*1024*1024&&after.length()>7*1024*1024)
            DocxPolicy.validate(before,kind);DocxPolicy.validate(after,kind);OfficePreservationPolicy.verify(before,after,kind)
            val adapter=V6Recovery(dir)
            adapter.openOffice(kind.extension,kind,before.readBytes()).use{s->
                check(s.restore().bytes.contentEquals(before.readBytes()));val token=s.markDirty()
                check(s.checkpoint(token,after.readBytes())==RecoveryStore.Commit.VERIFIED)
                check(s.mayUnload())
            }
            adapter.openOffice(kind.extension,kind,null).use { s->val restored=s.restore();check(restored.bytes.contentEquals(after.readBytes())&&restored.differsFromOriginal&&restored.rejectedGenerations==0) }
            println("${kind.label}: actual native import, preservation verification, immutable recovery commit and reopen PASS")
        }
    }finally{dir.deleteRecursively()}
}
