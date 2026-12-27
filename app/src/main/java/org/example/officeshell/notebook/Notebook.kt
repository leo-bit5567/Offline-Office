package org.example.officeshell.notebook

import java.io.*
import java.nio.charset.StandardCharsets
import java.util.zip.CRC32

data class InkPoint(val x: Float, val y: Float, val pressure: Float)
data class InkStroke(val color: Int, val width: Float, val points: List<InkPoint>)
/** Paper codes are stable on disk; new kinds must have explicitly assigned codes. */
enum class NotebookPaper(val code: Int, val label: String) {
    BLANK(0, "Blank"), RULED(1, "Ruled"), GRID(2, "Grid"), DOTS(3, "Dotted");
    companion object {
        fun fromCode(code: Int): NotebookPaper = entries.firstOrNull { it.code == code }
            ?: throw IllegalArgumentException("Unsupported notebook paper")
    }
}
data class NotebookPage(val note: String = "", val strokes: List<InkStroke> = emptyList(),
                        val paper: NotebookPaper = NotebookPaper.BLANK)
data class Notebook(val title: String = "Untitled notebook", val pages: List<NotebookPage> = listOf(NotebookPage()))

/** Versioned, length-prefixed ink vectors. No Android classes; bounded before allocation. */
object NotebookCodec {
    const val MAX_BYTES = 16 * 1024 * 1024
    const val MAX_PAGES = 100
    const val MAX_STROKES = 25_000
    const val MAX_POINTS = 500_000
    const val MAX_STROKE_POINTS = 20_000
    const val MAX_TEXT_BYTES = 64 * 1024
    private const val MAGIC = 0x4f4e4231
    private const val MAGIC_PAPER = 0x4f4e4232
    private fun DataOutputStream.writeText(value: String, limit: Int) {
        val bytes = value.toByteArray(StandardCharsets.UTF_8)
        require(bytes.size <= limit) { "Text too long" }
        writeInt(bytes.size); write(bytes)
    }
    private fun DataInputStream.readText(limit: Int): String {
        val n = readInt(); require(n in 0..limit) { "Invalid text length" }
        val bytes = ByteArray(n); readFully(bytes)
        return StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
    }
    private fun checkPoint(p: InkPoint) {
        require(p.x.isFinite() && p.y.isFinite() && p.pressure.isFinite() &&
            p.x in 0f..1f && p.y in 0f..1f && p.pressure in 0f..1f) { "Invalid ink point" }
    }
    private fun checkWidth(width: Float) { require(width.isFinite() && width in 0.0005f..0.1f) { "Invalid pen width" } }
    /** Validate the exact encoded length without allocating a full notebook on the
     * UI thread after each completed pen/eraser gesture. The writer still runs
     * the full encoder, CRC, fsync and readback off the main thread. */
    internal fun validate(book: Notebook): Int {
        require(book.pages.size in 1..MAX_PAGES)
        val titleBytes=book.title.toByteArray(StandardCharsets.UTF_8).size
        require(titleBytes<=1024) { "Text too long" }
        var size=16L+titleBytes // magic, title length, page count, CRC
        val hasPaper=book.pages.any { it.paper!=NotebookPaper.BLANK }
        var strokes=0;var points=0
        for(page in book.pages) {
            val noteBytes=page.note.toByteArray(StandardCharsets.UTF_8).size
            require(noteBytes<=MAX_TEXT_BYTES) { "Text too long" }
            size+=8L+noteBytes+if(hasPaper)1 else 0
            require(page.strokes.size<=MAX_STROKES-strokes);strokes+=page.strokes.size
            for(stroke in page.strokes) {
                checkWidth(stroke.width);require(stroke.points.size in 1..MAX_STROKE_POINTS)
                require(stroke.points.size<=MAX_POINTS-points);points+=stroke.points.size
                for(p in stroke.points)checkPoint(p)
                size+=12L+12L*stroke.points.size
            }
        }
        require(size<=MAX_BYTES) { "Notebook exceeds size limit" }
        return size.toInt()
    }
    fun encode(book: Notebook): ByteArray {
        require(book.pages.size in 1..MAX_PAGES)
        val raw = ByteArrayOutputStream()
        var strokes = 0; var points = 0
        DataOutputStream(raw).use { out ->
            val hasPaper = book.pages.any { it.paper != NotebookPaper.BLANK }
            // Preserve the existing ONB1 byte layout for all-blank notebooks.
            out.writeInt(if (hasPaper) MAGIC_PAPER else MAGIC)
            out.writeText(book.title, 1024)
            out.writeInt(book.pages.size)
            for (page in book.pages) {
                if (hasPaper) out.writeByte(page.paper.code)
                out.writeText(page.note, MAX_TEXT_BYTES)
                strokes += page.strokes.size; require(strokes <= MAX_STROKES)
                out.writeInt(page.strokes.size)
                for (stroke in page.strokes) {
                    checkWidth(stroke.width); require(stroke.points.size in 1..MAX_STROKE_POINTS)
                    points += stroke.points.size; require(points <= MAX_POINTS)
                    out.writeInt(stroke.color); out.writeFloat(stroke.width); out.writeInt(stroke.points.size)
                    for (p in stroke.points) {
                        checkPoint(p); out.writeFloat(p.x); out.writeFloat(p.y); out.writeFloat(p.pressure)
                    }
                }
            }
        }
        val bytes = raw.toByteArray(); require(bytes.size <= MAX_BYTES - 4)
        val crc = CRC32().apply { update(bytes) }
        return ByteArrayOutputStream(bytes.size + 4).also { b ->
            DataOutputStream(b).use { it.write(bytes); it.writeInt(crc.value.toInt()) }
        }.toByteArray()
    }

    fun decode(bytes: ByteArray): Notebook {
        require(bytes.size in 16..MAX_BYTES) { "Invalid notebook size" }
        val crc = CRC32().apply { update(bytes, 0, bytes.size - 4) }.value.toInt()
        require(crc == java.nio.ByteBuffer.wrap(bytes, bytes.size - 4, 4).int) { "Notebook checksum failed" }
        val input = DataInputStream(ByteArrayInputStream(bytes, 0, bytes.size - 4))
        val magic = input.readInt()
        require(magic == MAGIC || magic == MAGIC_PAPER) { "Unsupported notebook format" }
        val title = input.readText(1024)
        val count = input.readInt(); require(count in 1..MAX_PAGES)
        var strokes = 0; var points = 0
        val pages = List(count) {
            val paper = if (magic == MAGIC_PAPER) NotebookPaper.fromCode(input.readUnsignedByte()) else NotebookPaper.BLANK
            val text = input.readText(MAX_TEXT_BYTES)
            val sCount = input.readInt(); require(sCount in 0..MAX_STROKES - strokes); strokes += sCount
            val ink = List(sCount) {
                val color = input.readInt()
                val width = input.readFloat(); checkWidth(width)
                val pCount = input.readInt()
                require(pCount in 1..MAX_STROKE_POINTS && pCount <= MAX_POINTS - points &&
                    input.available() >= pCount * 12)
                points += pCount
                InkStroke(color, width, List(pCount) {
                    InkPoint(input.readFloat(), input.readFloat(), input.readFloat()).also(::checkPoint)
                })
            }
            NotebookPage(text, ink, paper)
        }
        require(input.available() == 0) { "Unexpected notebook content" }
        return Notebook(title, pages)
    }
    fun readBounded(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream(); val buf = ByteArray(32 * 1024)
        while (true) {
            val n = input.read(buf); if (n < 0) break
            if (n == 0) throw IOException("Input stalled")
            require(out.size() <= MAX_BYTES - n) { "Notebook exceeds size limit" }; out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}

/** Two independently verified slots; fsync staged file before same-directory atomic move.
 * No removal of previous valid generation on failure. */
class NotebookJournal(private val directory: File) {
    data class Saved(val generation: Long, val book: Notebook)
    private fun file(i: Int) = File(directory, "notebook-$i.onj")
    private fun readSlot(file: File): Saved? = try {
        require(file.length() in 24..(NotebookCodec.MAX_BYTES + 8L))
        DataInputStream(FileInputStream(file)).use {
            val generation = it.readLong(); require(generation > 0)
            val bytes = NotebookCodec.readBounded(it)
            Saved(generation, NotebookCodec.decode(bytes))
        }
    } catch (_: Exception) { null }
    @Synchronized fun load(): Saved? {
        val valid = listOfNotNull(readSlot(file(0)), readSlot(file(1))).maxByOrNull { it.generation }
        if (valid == null && (file(0).exists() || file(1).exists()))
            throw IOException("Both notebook recovery copies are damaged; they have been kept intact.")
        return valid
    }
    @Synchronized fun save(book: Notebook): Saved {
        val bytes = NotebookCodec.encode(book)
        if (!directory.exists() && !directory.mkdirs()) throw IOException("Unable to create notebook storage")
        val next = Math.addExact(load()?.generation ?: 0L, 1L)
        val target = file((next and 1L).toInt())
        val temp = File.createTempFile("notebook-", ".tmp", directory)
        try {
            FileOutputStream(temp).use { f ->
                val out = DataOutputStream(f); out.writeLong(next); out.write(bytes); out.flush(); f.fd.sync()
            }
            require(readSlot(temp) == Saved(next, book)) { "Staged notebook verification failed" }
            java.nio.file.Files.move(temp.toPath(), target.toPath(),
                java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            return Saved(next, book)
        } finally { temp.delete() }
    }
}

/** History snapshots share immutable page data; bounded actions. */
class NotebookSession(initial: Notebook) {
    private val undo = ArrayDeque<Notebook>()
    private val redo = ArrayDeque<Notebook>()
    var book = initial; private set
    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()
    fun edit(next: Notebook) {
        if (next == book) return
        NotebookCodec.validate(next) // validate exact byte/count bounds without encoding on the UI thread
        undo.addLast(book); while (undo.size > 24) undo.removeFirst()
        redo.clear(); book = next
    }
    fun undo() { if (canUndo) { redo.addLast(book); book = undo.removeLast() } }
    fun redo() { if (canRedo) { undo.addLast(book); book = redo.removeLast() } }
    fun page(index: Int, replacement: NotebookPage) =
        edit(book.copy(pages = book.pages.toMutableList().apply { this[index] = replacement }))
    /** One completed eraser gesture is exactly one undoable page edit. */
    internal fun erase(index:Int,expected:NotebookPage,gesture:List<InkPoint>):Boolean {
        val current=book.pages[index]
        require(current===expected){"Page changed; retry the eraser gesture."}
        val remaining=NotebookGeometry.erase(current.strokes,gesture)
        if(remaining===current.strokes)return false
        page(index,current.copy(strokes=remaining))
        return true
    }
    internal fun moveSelection(index:Int,expected:NotebookPage,selected:Set<Int>,dx:Float,dy:Float):Boolean {
        val current=book.pages[index]
        require(current===expected){"Page changed; select the strokes again."}
        val moved=NotebookSelection.move(current.strokes,selected,dx,dy)
        if(moved===current.strokes)return false
        page(index,current.copy(strokes=moved));return true
    }
    internal fun deleteSelection(index:Int,expected:NotebookPage,selected:Set<Int>):Boolean {
        val current=book.pages[index]
        require(current===expected){"Page changed; select the strokes again."}
        val kept=NotebookSelection.remove(current.strokes,selected)
        if(kept===current.strokes)return false
        page(index,current.copy(strokes=kept));return true
    }
    fun addPage() = edit(book.copy(pages = book.pages + NotebookPage()))
    fun duplicatePage(index: Int) {
        require(index in book.pages.indices && book.pages.size < NotebookCodec.MAX_PAGES)
        edit(book.copy(pages = book.pages.toMutableList().apply { add(index + 1, this[index]) }))
    }
    fun movePage(from: Int, to: Int) {
        require(from in book.pages.indices && to in book.pages.indices)
        if (from == to) return
        edit(book.copy(pages = book.pages.toMutableList().apply { add(to, removeAt(from)) }))
    }
    fun changePaper(index: Int, paper: NotebookPaper) = page(index, book.pages[index].copy(paper = paper))
    fun removePage(index: Int) {
        require(book.pages.size > 1)
        edit(book.copy(pages = book.pages.toMutableList().apply { removeAt(index) }))
    }
}
