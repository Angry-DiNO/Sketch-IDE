package com.sketchide.app.file

import java.io.File

/** Actions offered in an explorer row's three-dot menu. */
enum class FileAction(val label: String) {
    OPEN("Open"), NEW_FILE("New File"), NEW_FOLDER("New Folder"), RENAME("Rename"),
    DUPLICATE("Duplicate"), COPY("Copy"), CUT("Cut"), PASTE("Paste"), DELETE("Delete"), DETAILS("Details"),
}

object FileMenu {
    /**
     * Folders get the create actions and (when the clipboard holds something) Paste; files get only
     * file actions. The project root cannot be renamed, duplicated, copied, cut or deleted.
     */
    fun actions(file: File, isRoot: Boolean, hasClipboard: Boolean): List<FileAction> {
        val out = ArrayList<FileAction>()
        out += FileAction.OPEN
        if (file.isDirectory) { out += FileAction.NEW_FILE; out += FileAction.NEW_FOLDER }
        if (!isRoot) out += listOf(FileAction.RENAME, FileAction.DUPLICATE, FileAction.COPY, FileAction.CUT)
        if (file.isDirectory && hasClipboard) out += FileAction.PASTE
        if (!isRoot) out += FileAction.DELETE
        out += FileAction.DETAILS
        return out
    }
}

/** A folder that can be picked as a destination. [label] is relative to the project root. */
data class FolderChoice(val dir: File, val label: String, val depth: Int)

object FolderChoices {
    private val skipped = setOf(".sketchide", ".git", ".gradle", "build", ".idea")

    /** The project root first, then every nested folder in path order (capped by [limit]). */
    fun list(root: File, limit: Int = 500): List<FolderChoice> {
        val out = ArrayList<FolderChoice>()
        out += FolderChoice(root, labelFor(root, root), 0)
        fun walk(dir: File, depth: Int) {
            val kids = dir.listFiles { f -> f.isDirectory && f.name !in skipped }?.sortedBy { it.name.lowercase() } ?: return
            for (k in kids) {
                if (out.size >= limit) return
                out += FolderChoice(k, labelFor(root, k), depth)
                walk(k, depth + 1)
            }
        }
        walk(root, 1)
        return out
    }

    /** "testing/" for the root, "app/src/main/" for nested folders. */
    fun labelFor(root: File, dir: File): String {
        val rel = try { dir.canonicalFile.relativeTo(root.canonicalFile).path } catch (e: Exception) { dir.name }
        return if (rel.isEmpty() || rel == ".") root.name + "/" else rel.replace(File.separatorChar, '/') + "/"
    }
}
