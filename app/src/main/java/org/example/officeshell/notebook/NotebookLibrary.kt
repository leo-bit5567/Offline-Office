package org.example.officeshell.notebook

import java.io.*
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.channels.FileChannel
import java.util.UUID

/**
 * Private, bounded local notebook library. Directory IDs are generated UUIDs, never titles or URI paths.
 * Each save publishes a new immutable validated generation, then prunes older files to retain two.
 * Trash keeps the generations intact until an explicit permanent delete.
 */
class NotebookLibrary(
    private val root: File,
    private val maxBytes: Long = 64L * 1024 * 1024,
    private val maxItems: Int = 100
) {
    data class Entry(
        val id: String,
        val title: String?,
        val pages: Int,
        val generation: Long?,
        val trashed: Boolean,
        val modified: Long,
        val recovered: Boolean = false,
        val preview: List<InkStroke> = emptyList(),
        val paper: NotebookPaper = NotebookPaper.BLANK
    )
    data class Loaded(val book: Notebook, val generation: Long, val recovered: Boolean)
    private data class Generation(val number: Long, val path: File)
    private val mutex = lockFor(root.canonicalPath)
    private val uuidPattern = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
    private val generationPattern = Regex("g-([1-9][0-9]{0,18})\\.onb")

    private fun ensureRoot() {
        if (!root.exists() && !root.mkdirs()) throw IOException("Unable to create notebook library")
        if (!root.isDirectory || Files.isSymbolicLink(root.toPath())) throw IOException("Invalid notebook library")
    }
    private fun directory(id: String, trash: Boolean = false): File {
        require(uuidPattern.matches(id)) {"Invalid notebook ID"}
        return File(root, (if(trash) "trash-" else "book-")+id)
    }
    private fun checkDir(file: File) {
        if (!file.isDirectory || Files.isSymbolicLink(file.toPath())) throw IOException("Notebook unavailable")
    }
    private fun children(file: File): List<File> {
        val found = file.listFiles()?.toList() ?: throw IOException("Unable to read notebook storage")
        if(found.size > 4096) throw IOException("Notebook storage index exceeds limits")
        return found
    }
    private fun dirs(): List<Pair<File,Boolean>> {
        ensureRoot()
        return children(root).mapNotNull { dir ->
            val isTrash=dir.name.startsWith("trash-")
            val prefix=if(isTrash) "trash-" else "book-"
            if(!dir.name.startsWith(prefix)||!uuidPattern.matches(dir.name.removePrefix(prefix))) null
            else { checkDir(dir); dir to isTrash }
        }.also { require(it.size<=maxItems) {"Notebook library exceeds item limit"} }
    }
    private fun generations(dir:File): List<Generation> {
        checkDir(dir)
        return children(dir).mapNotNull { f ->
            val n=generationPattern.matchEntire(f.name)?.groupValues?.get(1)?.toLongOrNull() ?: return@mapNotNull null
            if(!f.isFile || Files.isSymbolicLink(f.toPath())) throw IOException("Invalid notebook generation")
            Generation(n,f)
        }.sortedByDescending { it.number }
    }
    private fun read(f: File): Notebook {
        require(f.length() in 16..NotebookCodec.MAX_BYTES.toLong()) {"Invalid notebook size"}
        return FileInputStream(f).use { NotebookCodec.decode(NotebookCodec.readBounded(it)) }
    }
    private fun latest(dir:File): Loaded {
        val all=generations(dir)
        for(g in all) {
            val parsed=try {read(g.path)} catch (_:Exception){null}
            if(parsed!=null) return Loaded(parsed,g.number,g.number!=all.first().number)
        }
        throw IOException("No valid notebook generation; originals preserved")
    }
    private fun bytesUsed():Long {
        var used=0L
        for((dir,_) in dirs()) {
            for(f in children(dir)) {
                if(Files.isSymbolicLink(f.toPath()) || !f.isFile) throw IOException("Invalid notebook storage entry")
                used=Math.addExact(used,f.length())
                require(used<=maxBytes) {"Notebook storage limit exceeded"}
            }
        }
        return used
    }
    private fun syncDir(dir:File) {
        // Directory fsync is filesystem/platform dependent. File fsync is mandatory.
        // Keep previous verified generation if it fails.
        try { FileChannel.open(dir.toPath(),StandardOpenOption.READ).use { it.force(true) } }
        catch (_:Exception) {}
    }
    private fun persist(dir:File, book:Notebook): Loaded {
        val bytes=NotebookCodec.encode(book)
        val before=generations(dir)
        val next=Math.addExact(before.firstOrNull()?.number ?: 0L,1L)
        require(bytesUsed() <= maxBytes-bytes.size) {"Notebook storage full; export or remove old notebooks first"}
        val stage=File.createTempFile("stage-", ".tmp", dir)
        try {
            FileOutputStream(stage).use { f->f.write(bytes);f.flush();f.fd.sync() }
            require(read(stage)==book) {"Staged notebook verification failed"}
            val dest=File(dir,"g-$next.onb")
            require(!dest.exists()) {"Notebook generation conflict"}
            Files.move(stage.toPath(),dest.toPath(),StandardCopyOption.ATOMIC_MOVE)
            syncDir(dir)
            require(read(dest)==book) {"Committed notebook verification failed"}
            // Retain latest TWO VERIFIED generations; damaged files remain for recovery/diagnosis.
            val valid=generations(dir).filter { g->try { read(g.path);true }catch(_:Exception){false} }
            valid.drop(2).forEach { g->g.path.delete() }
            syncDir(dir)
            return Loaded(book,next,false)
        }finally {stage.delete()}
    }

    fun create(book:Notebook=Notebook()):Entry=synchronized(mutex) {
        createWithId(UUID.randomUUID().toString(),book)
    }
    private fun createWithId(id:String,book:Notebook):Entry {
        val start=dirs()
        require(start.size<maxItems) {"Notebook count limit reached"}
        val dir=directory(id)
        require(!directory(id,true).exists() && dir.mkdir()) {"Unable to create new notebook"}
        try { persist(dir,book);syncDir(root); return entry(dir,false,id) }
        catch(e:Exception) {
            // Only remove an empty directory from a failed creation; never remove a committed generation.
            if(dir.list()?.isEmpty()==true) dir.delete()
            throw e
        }
    }
    /** Idempotent migration, read-only on legacy store. Fixed migration identity prevents duplicates after restart. */
    fun migrateLegacy(legacy:NotebookJournal):Boolean=synchronized(mutex) {
        val id=UUID.nameUUIDFromBytes("offline-office-notebook-v1".toByteArray(Charsets.UTF_8)).toString()
        ensureRoot()
        val marker=File(root,"legacy-migration.done")
        if(marker.exists()) return@synchronized false
        // Once copied, marker is written; crash at any earlier point may recover based on fixed id.
        val existing=directory(id)
        if(existing.exists() || directory(id,true).exists()) {
            // A committed generation is required; incomplete or corrupt copies fail closed.
            latest(if(existing.exists()) existing else directory(id,true))
        }else{
            val old=legacy.load() ?: return@synchronized false
            createWithId(id,old.book)
        }
        val tmp=File.createTempFile("migration-", ".tmp",root)
        try {
            FileOutputStream(tmp).use { it.write(1);it.fd.sync() }
            Files.move(tmp.toPath(),marker.toPath(),StandardCopyOption.ATOMIC_MOVE)
            syncDir(root)
        } finally {tmp.delete()}
        true
    }
    fun open(id:String):Loaded=synchronized(mutex){latest(directory(id))}
    fun save(id:String,book:Notebook,expectedGeneration:Long?=null):Loaded=synchronized(mutex) {
        val dir=directory(id)
        val current=latest(dir) // if completely corrupt refuse overwrite
        require(expectedGeneration==null || expectedGeneration==current.generation) {"Notebook changed in another session; reopen rather than overwriting newer edits"}
        if(current.book==book && !current.recovered) current else persist(dir,book)
    }
    fun rename(id:String,title:String):Loaded=synchronized(mutex) {
        val previous=latest(directory(id))
        require(title.isNotBlank()) {"Notebook title cannot be empty"}
        save(id,previous.book.copy(title=title))
    }
    private fun entry(dir:File,trash:Boolean,id:String):Entry {
        val loaded=try { latest(dir) }catch(_:Exception){ null }
        val preview=loaded?.book?.pages?.firstOrNull()?.strokes.orEmpty().take(24).map { s->
            val stride=(s.points.size/50).coerceAtLeast(1)
            val points=(0 until s.points.size step stride).take(50).map { s.points[it] }
            s.copy(points=points)
        }
        return Entry(id,loaded?.book?.title,loaded?.book?.pages?.size ?: 0,
            loaded?.generation,trash,dir.lastModified(),loaded?.recovered ?: false,preview,loaded?.book?.pages?.firstOrNull()?.paper ?: NotebookPaper.BLANK)
    }
    fun list():List<Entry> = synchronized(mutex) {
        dirs().map {(d,t)->entry(d,t,d.name.substringAfter('-'))}.sortedByDescending{it.modified}
    }
    fun trash(id:String)=synchronized(mutex) { move(id,false,true) }
    fun restore(id:String)=synchronized(mutex) { move(id,true,false) }
    private fun move(id:String,fromTrash:Boolean,toTrash:Boolean) {
        val from=directory(id,fromTrash); val dest=directory(id,toTrash)
        checkDir(from);require(!dest.exists()) {"Notebook move conflict"}
        Files.move(from.toPath(),dest.toPath(),StandardCopyOption.ATOMIC_MOVE)
        syncDir(root)
    }
    /** Caller MUST request explicit local confirmation. Only a trashed UUID can be permanently deleted. */
    fun purge(id:String)=synchronized(mutex) {
        val dir=directory(id,true)
        checkDir(dir)
        val files=children(dir)
        require(files.all{it.isFile&&!Files.isSymbolicLink(it.toPath())}){"Unexpected file in trash"}
        for(f in files) if(!f.delete()) throw IOException("Unable to delete notebook trash")
        if(!dir.delete()) throw IOException("Unable to remove notebook trash")
        syncDir(root)
    }
    companion object {
        private val locks=mutableMapOf<String,Any>()
        @Synchronized private fun lockFor(path:String):Any=locks.getOrPut(path){Any()}
    }
}
