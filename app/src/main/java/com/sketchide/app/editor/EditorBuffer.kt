package com.sketchide.app.editor

import com.sketchide.app.util.Op
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/**
 * The in-memory state of one open file: text, saved baseline, undo history and view state.
 * While an editor view is attached, [live] is its text and is the source of truth.
 * Line endings are normalised to "\n" for editing and restored (CRLF) on save.
 */
class EditorBuffer private constructor(
    val file: File,
    private var savedText: String,
    private var snapshot: String,
    val crlf: Boolean,
    val readOnly: Boolean,
    private var loadedModified: Long,
) {
    val undo = UndoManager()
    var live: CharSequence? = null
    var cursor: Int = 0
    var scrollY: Int = 0

    /** Free slot for per-view state (e.g. the XML designer's mode and selection). */
    var viewState: Any? = null

    val language: Language = Language.of(file)

    fun text(): String = live?.toString() ?: snapshot

    /** Called when the view detaches so the text survives without the view. */
    fun detach() {
        live?.let { snapshot = it.toString() }
        live = null
    }

    fun setSnapshot(text: String) { snapshot = text }

    fun isDirty(): Boolean {
        val l = live
        return if (l != null) !contentEquals(l, savedText) else snapshot != savedText
    }

    /** True when the file on disk changed after it was loaded or last saved by us. */
    fun changedOnDisk(): Boolean = file.exists() && file.lastModified() != loadedModified

    fun save(force: Boolean = false): Op<Unit> {
        if (readOnly) return Op.Err("This file is read-only.")
        if (!force && changedOnDisk()) return Op.Err(CONFLICT)
        val text = text()
        return try {
            val out = if (crlf) text.replace("\n", "\r\n") else text
            val tmp = File(file.parentFile, ".${file.name}.sketchide-tmp")
            tmp.writeText(out)
            if (!tmp.renameTo(file)) {
                file.writeText(out)
                tmp.delete()
            }
            savedText = text
            loadedModified = file.lastModified()
            Op.Ok(Unit)
        } catch (e: Exception) {
            Op.Err("Could not save: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /** Reloads from disk, discarding edits and history. */
    fun reload(): Op<Unit> {
        val r = read(file)
        return if (r is LoadResult.Loaded) {
            savedText = r.text; snapshot = r.text; live = null; undo.clear()
            loadedModified = file.lastModified()
            Op.Ok(Unit)
        } else Op.Err("Could not reload the file.")
    }

    sealed class LoadResult {
        data class Loaded(val text: String, val crlf: Boolean) : LoadResult()
        data class Unsupported(val reason: String) : LoadResult()
    }

    companion object {
        const val CONFLICT = "The file changed on disk since it was opened."
        const val HIGHLIGHT_LIMIT = 300_000
        const val MAX_BYTES = 1_000_000

        fun contentEquals(a: CharSequence, b: String): Boolean {
            if (a.length != b.length) return false
            for (i in a.indices) if (a[i] != b[i]) return false
            return true
        }

        fun read(file: File): LoadResult {
            if (!file.isFile) return LoadResult.Unsupported("The file is no longer available.")
            if (file.length() > MAX_BYTES) {
                return LoadResult.Unsupported("This file is larger than 1 MB and is not opened in the editor.")
            }
            val bytes = try { file.readBytes() } catch (e: Exception) {
                return LoadResult.Unsupported("Could not read the file: ${e.message}")
            }
            if (bytes.take(8000).any { it.toInt() == 0 }) {
                return LoadResult.Unsupported("This looks like a binary file and cannot be edited as text.")
            }
            val decoded = try {
                Charsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString()
            } catch (e: CharacterCodingException) {
                return LoadResult.Unsupported("The file is not valid UTF-8 text.")
            }
            val crlf = decoded.contains("\r\n") && !Regex("(?<!\r)\n").containsMatchIn(decoded)
            return LoadResult.Loaded(if (crlf) decoded.replace("\r\n", "\n") else decoded, crlf)
        }

        fun open(file: File): Op<EditorBuffer> = when (val r = read(file)) {
            is LoadResult.Loaded -> Op.Ok(
                EditorBuffer(file, r.text, r.text, r.crlf, !file.canWrite(), file.lastModified())
            )
            is LoadResult.Unsupported -> Op.Err(r.reason)
        }
    }
}
