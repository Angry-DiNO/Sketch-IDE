package com.sketchide.app.editor

import androidx.lifecycle.ViewModel
import com.sketchide.app.util.Op
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Open editor tabs for the current project; survives configuration changes. */
class EditorSession : ViewModel() {
    var projectRoot: File? = null
        private set
    val buffers = ArrayList<EditorBuffer>()
    var active = -1
    val output = ArrayList<String>()

    fun start(root: File) {
        if (projectRoot?.canonicalPath != root.canonicalPath) {
            clear()
            projectRoot = root
        }
    }

    fun clear() {
        buffers.forEach { it.detach() }
        buffers.clear()
        active = -1
        output.clear()
    }

    fun open(file: File): Op<EditorBuffer> {
        val existing = buffers.indexOfFirst { it.file.canonicalPath == file.canonicalPath }
        if (existing >= 0) { active = existing; return Op.Ok(buffers[existing]) }
        return when (val r = EditorBuffer.open(file)) {
            is Op.Ok -> { buffers += r.value; active = buffers.lastIndex; r }
            is Op.Err -> r
        }
    }

    fun close(buffer: EditorBuffer) {
        val i = buffers.indexOf(buffer)
        if (i < 0) return
        buffer.detach()
        buffers.removeAt(i)
        active = if (buffers.isEmpty()) -1 else minOf(i, buffers.lastIndex)
    }

    fun dirtyBuffers(): List<EditorBuffer> = buffers.filter { it.isDirty() }

    fun log(message: String) {
        output += "${SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())}  $message"
    }

    companion object {
        /** True for res layout XML files, which open in the visual designer by default. */
        fun isLayoutXml(file: File): Boolean {
            if (file.extension.lowercase() != "xml") return false
            val dir = file.parentFile ?: return false
            return (dir.name == "layout" || dir.name.startsWith("layout-")) && dir.parentFile?.name == "res"
        }
    }
}
