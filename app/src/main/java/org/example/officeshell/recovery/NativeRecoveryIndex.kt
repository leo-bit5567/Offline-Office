package org.example.officeshell.recovery

import org.example.officeshell.*
import java.io.*
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardOpenOption.READ
import java.util.UUID

/** Private session index for validated native and web formats. IO thread required. */
class NativeRecoveryIndex(private val root:File, private val maxSessions:Int=16) {
    enum class Kind { TEXT, EPUB, DOCX, XLSX, PPTX, ODT, ODS }
    data class Entry(val id:String,val name:String,val kind:Kind,val sourceUri:String)
    data class Opened(val entry:Entry,val session:RecoveryStore.Session,val restored:RecoveryStore.Restored)
    private val dir=File(root,"index")
    private val v6=V6Recovery(root)
    init {require(maxSessions in 1..20);check(dir.mkdirs() || dir.isDirectory)}
    private val uuid=Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
    private fun <T> locked(action:()->T):T {
        RandomAccessFile(File(dir,"index.lock"),"rw").use { file ->
            val lock=file.channel.tryLock() ?: throw IOException("Recovery index already in use")
            lock.use { recoverInterruptedDiscard(); return action() }
        }
    }
    private fun recoverInterruptedDiscard() {
        val docs=File(root,"documents")
        docs.listFiles()?.filter { it.isDirectory && it.name.startsWith("discard-") }?.forEach { trash ->
            val id=trash.name.removePrefix("discard-")
            if(!uuid.matches(id)) return@forEach
            if(File(dir,"$id.entry").isFile) {
                val dest=File(docs,id)
                require(!dest.exists()){"Ambiguous recovered discard; private copies retained"}
                Files.move(trash.toPath(),dest.toPath(),ATOMIC_MOVE)
                FileChannel.open(docs.toPath(),READ).use {it.force(true)}
            } else {
                FileChannel.open(dir.toPath(),READ).use {it.force(true)}
                if(!trash.deleteRecursively()) throw IOException("Previous discard cleanup incomplete")
            }
        }
    }
    @Synchronized fun list():List<Entry> = locked {
        dir.listFiles()?.filter { it.name.endsWith(".entry") }
            ?.sortedByDescending {it.lastModified()}?.map { read(it) }.orEmpty()
    }
    private fun read(f:File):Entry {
        require(f.length() in 1..8192)
        DataInputStream(f.inputStream().buffered()).use { r ->
            require(r.readInt()==0x4F524931)
            val id=r.readUTF();val kind=Kind.valueOf(r.readUTF());val name=r.readUTF();val source=r.readUTF()
            require(uuid.matches(id) && f.name=="$id.entry" && name.length in 1..255 && source.length <= 2048 && (source.isEmpty() || source.startsWith("content://")))
            require(r.read()==-1)
            return Entry(id,name,kind,source)
        }
    }
    private fun save(entry:Entry) {
        val temp=File.createTempFile("idx-",".tmp",dir)
        try {
            FileOutputStream(temp).use { f ->
                DataOutputStream(f.buffered()).apply {
                    writeInt(0x4F524931);writeUTF(entry.id);writeUTF(entry.kind.name);writeUTF(entry.name);writeUTF(entry.sourceUri);flush()
                }
                f.fd.sync()
            }
            Files.move(temp.toPath(),File(dir,"${entry.id}.entry").toPath(),ATOMIC_MOVE)
            FileChannel.open(dir.toPath(),READ).use {it.force(true)}
        } finally {temp.delete()}
    }
    private fun open(e:Entry, original:ByteArray?) = when(e.kind){
        Kind.TEXT -> v6.openText(e.id,original)
        Kind.EPUB -> v6.openEpub(e.id,original)
        Kind.DOCX -> v6.openOffice(e.id,OfficeKind.DOCX,original)
        Kind.XLSX -> v6.openOffice(e.id,OfficeKind.XLSX,original)
        Kind.PPTX -> v6.openOffice(e.id,OfficeKind.PPTX,original)
        Kind.ODT -> v6.openOffice(e.id,OfficeKind.ODT,original)
        Kind.ODS -> v6.openOffice(e.id,OfficeKind.ODS,original)
    }
    /** Source URI stored only as private identity; no persistable grant assumed. */
    @Synchronized fun start(name:String,kind:Kind,sourceUri:String,original:ByteArray):Opened = locked {
        require(name.length in 1..255 && sourceUri.length <= 2048 && (sourceUri.isEmpty() || sourceUri.startsWith("content://")) && sourceUri.toByteArray().size <= 4096)
        // Count even orphan directories from a failed index commit so disk usage stays bounded.
        require((File(root,"documents").listFiles()?.count{it.isDirectory} ?: 0)<maxSessions){"Recovery session limit ($maxSessions) reached; close/clean old private sessions after verified export"}
        // Invalid new EPUBs must not consume persistent recovery quota. The
        // preflight is bounded, under the existing index lock, and does not
        // inspect/delete any prior document directory or change orphan accounting.
        val prepared=if(kind==Kind.EPUB)v6.prepareNewEpub(original) else original
        val e=Entry(UUID.randomUUID().toString(),name,kind,sourceUri)
        val session=open(e,prepared)
        try {save(e);Opened(e,session,session.restore())}
        catch(ex:Exception){session.close();throw ex}
    }
    @Synchronized fun restore(id:String):Opened = locked {
        require(uuid.matches(id))
        val e=read(File(dir,"$id.entry"))
        val s=open(e,null)
        try{Opened(e,s,s.restore())}catch(ex:Exception){s.close();throw ex}
    }
    /** Explicit discard of the PRIVATE recovery directory only. UI must confirm.
     * An open/dirty editor cannot be discarded until it releases its writer lock.
     * Serializes against index open/restore across instances. No external URI IO. */
    @Synchronized fun discard(id:String) = locked {
        require(uuid.matches(id))
        val entryFile = File(dir,"$id.entry")
        read(entryFile)
        val docs = File(root,"documents")
        val originalDir = File(docs,id)
        require(originalDir.isDirectory && originalDir.canonicalFile.parentFile == docs.canonicalFile)
        val trash = File(docs,"discard-$id")
        require(!trash.exists()) {"Pending discard; private recovery retained"}
        RandomAccessFile(File(originalDir,"writer.lock"),"rw").use { file ->
            val sessionLock=file.channel.tryLock() ?: throw IOException("Editor is still open")
            sessionLock.use {
                Files.move(originalDir.toPath(),trash.toPath(),ATOMIC_MOVE)
                try {
                    FileChannel.open(docs.toPath(),READ).use {it.force(true)}
                    if(!entryFile.delete()) throw IOException("Cannot remove recovery index entry")
                } catch(e:Exception) {
                    if(entryFile.exists()) Files.move(trash.toPath(),originalDir.toPath(),ATOMIC_MOVE)
                    throw e
                }
                // Intentional user-confirmed discard: index gone before private data removal.
                FileChannel.open(dir.toPath(),READ).use {it.force(true)}
                if(!trash.deleteRecursively()) throw IOException("Private discard cleanup incomplete")
            }
        }
    }
}
