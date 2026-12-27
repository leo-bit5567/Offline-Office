package org.example.officeshell

/** Bounded native text history. Adjacent small edits form one typing gesture. */
class TextEditHistory(private val maxEntries: Int = 64, private val maxBytes: Int = 512 * 1024) {
    init { require(maxEntries > 0 && maxBytes > 0) }
    private data class Entry(val text: String, val bytes: Int)
    private data class Gesture(val insertion: Boolean, val nextPosition: Int, val stamp: Long)
    private val undo = ArrayDeque<Entry>()
    private val redo = ArrayDeque<Entry>()
    private var bytes = 0
    private var gesture: Gesture? = null
    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()
    val retainedBytes get() = bytes

    private fun discard(queue: ArrayDeque<Entry>) {
        while (queue.isNotEmpty()) bytes -= queue.removeFirst().bytes
    }

    private fun retain(queue: ArrayDeque<Entry>, text: String) {
        if (queue.lastOrNull()?.text == text) return
        val size = text.toByteArray(Charsets.UTF_8).size.coerceAtLeast(1)
        if (size > maxBytes) { clear(); return }
        queue.addLast(Entry(text, size)); bytes += size
        while (undo.size + redo.size > maxEntries || bytes > maxBytes) {
            val old = if (queue === undo && redo.isNotEmpty()) redo else if (queue === redo && undo.isNotEmpty()) undo else queue
            bytes -= old.removeFirst().bytes
        }
    }

    private fun take(queue: ArrayDeque<Entry>): String? {
        val e = queue.removeLastOrNull() ?: return null
        bytes -= e.bytes
        return e.text
    }

    /** Legacy explicit grouping, useful for paste/scripted whole-text edits. */
    fun push(previous: String) {
        gesture = null
        discard(redo)
        retain(undo, previous)
    }
    fun pop(): String? { gesture = null; discard(redo); return take(undo) }

    /** Coalesce contiguous single-codepoint edits within 800ms; never coalesce selection replacement,
     * multiline/paste, cursor jump, whitespace boundaries, or uncertain large diffs. */
    fun record(previous: String, next: String, nowMs: Long) {
        if (previous == next) return
        discard(redo)
        val delta = next.length - previous.length
        val short = if (delta > 0) previous else next
        val long = if (delta > 0) next else previous
        val magnitude = kotlin.math.abs(delta)
        var current: Gesture? = null
        if (magnitude in 1..2) {
            var prefix = 0
            // A bounded comparison avoids scanning very long documents on every keystroke.
            val maxPrefix = minOf(short.length, 8192)
            while (prefix < maxPrefix && short[prefix] == long[prefix]) prefix++
            if ((prefix < maxPrefix || prefix == short.length) && short.length - prefix <= 8192) {
                val added = long.substring(prefix, prefix + magnitude)
                val codePoint = added.codePointAt(0)
                if (added.codePointCount(0, added.length) == 1 &&
                    !Character.isWhitespace(codePoint) && !Character.isSpaceChar(codePoint) &&
                    (Character.isLetterOrDigit(codePoint) || Character.getType(codePoint) == Character.NON_SPACING_MARK.toInt()) &&
                    short.regionMatches(prefix, long, prefix + magnitude, short.length - prefix)) {
                    current = Gesture(delta > 0, if (delta > 0) prefix + magnitude else prefix, nowMs)
                    val prior = gesture
                    val expected = if (delta > 0) prefix else prefix + magnitude
                    if (prior != null && prior.insertion == current.insertion && prior.nextPosition == expected &&
                        nowMs >= prior.stamp && nowMs - prior.stamp <= 800 && undo.isNotEmpty()) {
                        gesture = current
                        return
                    }
                }
            }
        }
        retain(undo, previous)
        gesture = current
    }

    fun undo(current: String): String? {
        gesture = null
        val previous = take(undo) ?: return null
        retain(redo, current)
        return previous
    }

    fun redo(current: String): String? {
        gesture = null
        val next = take(redo) ?: return null
        retain(undo, current)
        return next
    }

    fun clear() { undo.clear(); redo.clear(); bytes = 0; gesture = null }
}
