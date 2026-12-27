package org.example.officeshell.recovery

import java.io.*
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardOpenOption.READ
import java.security.MessageDigest
import java.util.UUID

/**
 * One owner per private document directory. Never writes to the original URI.
 * Invoke all blocking operations on an IO dispatcher, not the UI thread.
 */
class RecoveryStore(private val privateRoot: File, private val maxBytes: Int = 24 * 1024 * 1024) {
    init { require(maxBytes > 0) }
    class Revision internal constructor(internal val owner: UUID, val number: Long)
    data class Restored(val bytes: ByteArray, val generation: Long, val differsFromOriginal: Boolean, val rejectedGenerations: Int)
    enum class Commit { VERIFIED, UNCHANGED, STALE }
    // A provider write is not atomic; read-back is mandatory. failure leaves internal stage.
    fun open(id: String, originalBytes: ByteArray?, validate: (ByteArray) -> Unit): Session =
        open(id,originalBytes,validate,{_,_->})
    fun open(id: String, originalBytes: ByteArray?, validate: (ByteArray) -> Unit, verifyAgainstOriginal: (ByteArray,ByteArray)->Unit): Session {
        require(id.matches(Regex("[A-Za-z0-9_-]{1,100}")))
        val dir = File(privateRoot, id)
        // Validate a fresh immutable input BEFORE allocating a persistent
        // document directory. Repeated bad/short provider reads must not
        // consume private-tab quota with orphan writer.lock directories.
        val prepared = if(!dir.exists()) {
            val copy = requireNotNull(originalBytes) { "Missing original bytes" }.copyOf()
            require(copy.size <= maxBytes) { "Snapshot exceeds recovery limit" }
            validate(copy.copyOf())
            copy
        } else null
        check(dir.mkdirs() || dir.isDirectory)
        check(dir.canonicalFile.parentFile == privateRoot.canonicalFile)
        // Persist the session-directory name before writing a recoverable generation.
        FileChannel.open(privateRoot.toPath(), READ).use { it.force(true) }
        val lockFile = RandomAccessFile(File(dir, "writer.lock"), "rw")
        var lock: FileLock? = null
        try {
            lock = lockFile.channel.tryLock() ?: throw IOException("Recovery session already open")
            return Session(dir, lockFile, lock, prepared ?: originalBytes, validate, verifyAgainstOriginal, maxBytes, prepared!=null)
        } catch (e: Throwable) {
            lock?.release()
            lockFile.close()
            throw e
        }
    }

    class Session internal constructor(
        private val dir: File, private val lockFile: RandomAccessFile, private val lock: FileLock,
        suppliedOriginal: ByteArray?, private val validate: (ByteArray)->Unit, private val verifyAgainstOriginal:(ByteArray,ByteArray)->Unit, private val cap: Int, prevalidated: Boolean=false
    ) : Closeable {
        private val owner = UUID.randomUUID()
        private var closed = false
        private val originalFile = File(dir, "original.bin")
        private val magic = 0x4F465231
        private val genPattern = Regex("g-([0-9]{1,19})\\.bin")
        private lateinit var original: ByteArray
        private var current: ByteArray
        private var revision: Long
        private var committed: Long
        private var generation: Long
        private var rejected = 0
        private var differs = false

        init {
            if (!originalFile.exists()) {
                requireNotNull(suppliedOriginal) {"Missing original bytes"}
                // Prevalidated bytes are already a private snapshot; the
                // actual staged readback and original reopen still repeat all
                // digest and format validations before exposing a session.
                val copy = if(prevalidated) suppliedOriginal else suppliedOriginal.copyOf()
                if(!prevalidated)checkBytes(copy)
                publish(originalFile, 0, copy)
            }
            original = read(originalFile,0)
            if (suppliedOriginal != null && !original.contentEquals(suppliedOriginal))
                throw IOException("Original changed; use a different document session")
            var newest: Pair<Long,ByteArray>? = null
            val files = generations()
            for ((n,file) in files) {
                try { val bytes = read(file,n); if (newest == null) newest = n to bytes }
                catch (_: Exception) { rejected++ }
            }
            generation = newest?.first ?: 0L
            current = newest?.second ?: original
            differs = !current.contentEquals(original)
            revision = maxOf(generation, files.maxOfOrNull { it.first } ?: 0L)
            committed = revision
            // A crash before publishing a temporary file cannot promote it.
            dir.listFiles()?.filter { it.name.startsWith("tmp-") }?.forEach { it.delete() }
        }

        private fun alive() { check(!closed) {"Session closed"} }
        private fun checkBytes(bytes: ByteArray) {
            require(bytes.size <= cap) {"Snapshot exceeds recovery limit"}
            validate(bytes.copyOf())
        }
        private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
        private fun generations(): List<Pair<Long,File>> =
            dir.listFiles()?.mapNotNull { f ->
                genPattern.matchEntire(f.name)?.groupValues?.get(1)?.toLongOrNull()?.let { n -> n to f }
            }?.sortedByDescending { it.first }.orEmpty()
        private fun syncDir() { FileChannel.open(dir.toPath(), READ).use { it.force(true) } }
        private fun publish(dest: File, number: Long, bytes: ByteArray) {
            val tmp = File.createTempFile("tmp-", ".part", dir)
            try {
                FileOutputStream(tmp).use { f ->
                    DataOutputStream(BufferedOutputStream(f)).apply {
                        writeInt(magic); writeLong(number); writeInt(bytes.size); write(digest(bytes)); write(bytes); flush()
                    }
                    f.fd.sync()
                }
                check(read(tmp, number).contentEquals(bytes))
                // No unsafe copy fallback. A durable commit uses same-filesystem atomic rename, then directory fsync.
                Files.move(tmp.toPath(), dest.toPath(), ATOMIC_MOVE)
                syncDir()
            } finally { tmp.delete() }
        }
        private fun read(file: File, number: Long): ByteArray {
            if (!file.isFile || file.length() !in 48L..(48L + cap)) throw IOException("Invalid snapshot length")
            DataInputStream(BufferedInputStream(FileInputStream(file))).use { r ->
                if (r.readInt() != magic || r.readLong() != number) throw IOException("Invalid snapshot header")
                val len = r.readInt()
                if (len !in 0..cap || file.length() != 48L + len) throw IOException("Invalid snapshot bounds")
                val hash = ByteArray(32).also { r.readFully(it) }
                val bytes = ByteArray(len).also { r.readFully(it) }
                if (r.read() != -1 || !digest(bytes).contentEquals(hash)) throw IOException("Invalid snapshot digest")
                checkBytes(bytes)
                if(number != 0L) verifyAgainstOriginal(original.copyOf(),bytes.copyOf())
                return bytes
            }
        }

        @Synchronized fun restore(): Restored {
            alive()
            return Restored(current.copyOf(),generation,differs,rejected)
        }
        /** Every user edit (not merely clean->dirty transition) advances the token. */
        @Synchronized fun markDirty(): Revision {
            alive()
            revision = Math.addExact(revision,1)
            return Revision(owner,revision)
        }
        @Synchronized fun token(): Revision { alive(); return Revision(owner,revision) }
        @Synchronized fun mayUnload(): Boolean { alive(); return revision == committed }
        @Synchronized fun checkpoint(token: Revision, candidate: ByteArray): Commit {
            alive()
            if (token.owner != owner || token.number != revision) return Commit.STALE
            val bytes = candidate.copyOf()
            checkBytes(bytes)
            if (bytes.contentEquals(current)) {
                committed = revision
                return Commit.UNCHANGED
            }
            // Never mutate in-memory committed state on validation or publish failure.
            val before = generations()
            // Retry after a failed post-rename sync must not grow the store unbounded.
            // Keep the committed generation and its verified predecessor, and discard an uncommitted candidate only while the live session is still present.
            if (before.size >= 3) {
                val keep = setOf(generation, before.firstOrNull { it.first < generation }?.first)
                before.filterNot { it.first in keep }.forEach { (n,f) ->
                    if (f.exists() && !f.delete()) throw IOException("Cannot prune recovery directory")
                }
                if (generations().size >= 3) throw IOException("Recovery directory has pending generations; reopen after recovery")
            }
            val next = Math.addExact(maxOf(revision, generations().maxOfOrNull {it.first} ?: 0),1)
            publish(File(dir,"g-$next.bin"),next,bytes)
            current = bytes
            generation = next
            differs = !bytes.contentEquals(original)
            revision = next
            committed = next
            // Keep two verified generations plus immutable original. Invalid files never displace a valid fallback.
            var kept = 0
            for ((n,file) in generations()) {
                val valid = try { read(file,n); true } catch (_:Exception) { false }
                if (!valid || ++kept > 2) file.delete()
            }
            return Commit.VERIFIED
        }
        /** Serialize provider copy and verify exact bytes. Caller must ensure destination differs from source URI. */
        @Synchronized fun exportVerified(write: (ByteArray)->Unit, readBack: ()->InputStream) {
            alive(); check(mayUnload()) {"Checkpoint latest edits before exporting"}
            val snapshot = current.copyOf()
            checkBytes(snapshot)
            write(snapshot.copyOf())
            readBack().use { input ->
                val buffer = ByteArray(8192)
                var offset = 0
                while (offset < snapshot.size) {
                    val count = input.read(buffer,0,minOf(buffer.size,snapshot.size-offset))
                    if (count <= 0) throw IOException("Short export")
                    for (i in 0 until count) if (buffer[i] != snapshot[offset+i]) throw IOException("Export differs")
                    offset += count
                }
                if (input.read() != -1) throw IOException("Extra export bytes")
            }
        }
        /** Release an unloaded session only when its latest edit is checkpointed. */
        @Synchronized override fun close() {
            if (closed) return
            check(mayUnload()) {"Uncheckpointed edits; keep session open"}
            releaseAfterHostDestroyed()
        }
        /** Lifecycle teardown, not a save. Last verified generation stays untouched.
         * Returns true if an uncheckpointed revision was present. */
        @Synchronized fun releaseAfterHostDestroyed(): Boolean {
            if (closed) return false
            val lost = revision != committed
            closed = true
            try { lock.release() } finally { lockFile.close() }
            return lost
        }
    }
}
