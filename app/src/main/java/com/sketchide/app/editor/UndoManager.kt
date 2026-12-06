package com.sketchide.app.editor

/** A text replacement: at [start], [removed] was replaced by [inserted]. */
data class Edit(val start: Int, val removed: String, val inserted: String) {
    fun applyForward(sb: StringBuilder) { sb.replace(start, start + removed.length, inserted) }
    fun applyReverse(sb: StringBuilder) { sb.replace(start, start + inserted.length, removed) }

    companion object {
        /** Smallest single edit turning [old] into [new] (common prefix/suffix removed). */
        fun diff(old: String, new: String): Edit? {
            if (old == new) return null
            var p = 0
            val max = minOf(old.length, new.length)
            while (p < max && old[p] == new[p]) p++
            var s = 0
            while (s < max - p && old[old.length - 1 - s] == new[new.length - 1 - s]) s++
            return Edit(p, old.substring(p, old.length - s), new.substring(p, new.length - s))
        }
    }
}

/** Undo/redo history with merging of consecutive typing and backspacing. */
class UndoManager(private val limit: Int = 1000) {
    private val undoStack = ArrayDeque<Edit>()
    private val redoStack = ArrayDeque<Edit>()
    private var lastMergeable = false

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun record(e: Edit) {
        if (e.removed.isEmpty() && e.inserted.isEmpty()) return
        redoStack.clear()
        val last = undoStack.lastOrNull()
        if (last != null && lastMergeable && tryMerge(last, e)) return
        undoStack.addLast(e)
        if (undoStack.size > limit) undoStack.removeFirst()
        lastMergeable = isSimple(e)
    }

    private fun isSimple(e: Edit) =
        ((e.removed.isEmpty() && e.inserted.length == 1 && e.inserted[0] != '\n' && !e.inserted[0].isWhitespace()) ||
            (e.inserted.isEmpty() && e.removed.length == 1 && e.removed[0] != '\n'))

    private fun tryMerge(last: Edit, e: Edit): Boolean {
        // Consecutive typing
        if (last.removed.isEmpty() && e.removed.isEmpty() && isSimple(e) &&
            e.start == last.start + last.inserted.length
        ) {
            undoStack[undoStack.size - 1] = Edit(last.start, "", last.inserted + e.inserted)
            return true
        }
        // Consecutive backspace
        if (last.inserted.isEmpty() && e.inserted.isEmpty() && isSimple(e) &&
            e.start + e.removed.length == last.start
        ) {
            undoStack[undoStack.size - 1] = Edit(e.start, e.removed + last.removed, "")
            return true
        }
        return false
    }

    /** Pops the edit to reverse (caller applies [Edit.applyReverse]); null when nothing to undo. */
    fun undo(): Edit? {
        val e = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(e)
        lastMergeable = false
        return e
    }

    /** Pops the edit to re-apply (caller applies [Edit.applyForward]). */
    fun redo(): Edit? {
        val e = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(e)
        lastMergeable = false
        return e
    }

    fun clear() { undoStack.clear(); redoStack.clear(); lastMergeable = false }
}
