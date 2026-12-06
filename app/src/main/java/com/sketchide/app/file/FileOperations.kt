package com.sketchide.app.file

import com.sketchide.app.util.Op
import java.io.File
import java.io.IOException

data class FileDetails(
    val name: String,
    val path: String,
    val type: FileType,
    val sizeBytes: Long,
    val lastModified: Long,
    val childCount: Int?,
    val canWrite: Boolean,
)

/**
 * File operations confined to a project root. Every path is checked to stay inside [root],
 * nothing is overwritten silently, and deleting requires an explicit confirmation flag.
 */
class FileOperations(private val root: File) {

    private val rootCanonical: File = root.canonicalFile

    fun isInside(file: File): Boolean {
        val c = file.canonicalFile
        return c == rootCanonical || c.path.startsWith(rootCanonical.path + File.separator)
    }

    fun isRoot(file: File): Boolean = file.canonicalFile == rootCanonical

    fun createFile(parent: File, name: String): Op<File> = create(parent, name, folder = false)

    fun createFolder(parent: File, name: String): Op<File> = create(parent, name, folder = true)

    private fun create(parent: File, name: String, folder: Boolean): Op<File> {
        nameError(name)?.let { return Op.Err(it) }
        if (!parent.isDirectory || !isInside(parent)) return Op.Err("The destination folder is not available.")
        val target = File(parent, name)
        if (target.exists()) return Op.Err("\"$name\" already exists.")
        return try {
            val ok = if (folder) target.mkdir() else target.createNewFile()
            if (ok) Op.Ok(target) else Op.Err("Could not create \"$name\".")
        } catch (e: IOException) {
            Op.Err("Could not create \"$name\": ${e.message}")
        }
    }

    fun rename(file: File, newName: String): Op<File> {
        nameError(newName)?.let { return Op.Err(it) }
        if (!file.exists() || !isInside(file)) return Op.Err("The file is no longer available.")
        if (isRoot(file)) return Op.Err("The project folder cannot be renamed here. Use project settings.")
        val target = File(file.parentFile, newName)
        if (target.name == file.name) return Op.Ok(file)
        if (target.exists()) return Op.Err("\"$newName\" already exists.")
        return if (file.renameTo(target)) Op.Ok(target) else Op.Err("Could not rename \"${file.name}\".")
    }

    fun duplicate(file: File): Op<File> {
        if (!file.exists() || !isInside(file)) return Op.Err("The file is no longer available.")
        if (isRoot(file)) return Op.Err("The project folder cannot be duplicated here. Use the Projects screen.")
        val target = uniqueSibling(file.parentFile, file.name)
        return copyTo(file, target)
    }

    fun copy(src: File, destDir: File): Op<File> {
        if (!src.exists() || !isInside(src)) return Op.Err("The source is no longer available.")
        if (!destDir.isDirectory || !isInside(destDir)) return Op.Err("The destination folder is not available.")
        if (isRoot(src)) return Op.Err("The project folder cannot be copied into itself.")
        if (src.isDirectory && isSelfOrDescendant(destDir, src)) {
            return Op.Err("A folder cannot be copied into itself.")
        }
        val plain = File(destDir, src.name)
        return copyTo(src, if (plain.exists()) uniqueSibling(destDir, src.name) else plain)
    }

    fun move(src: File, destDir: File): Op<File> {
        if (!src.exists() || !isInside(src)) return Op.Err("The source is no longer available.")
        if (!destDir.isDirectory || !isInside(destDir)) return Op.Err("The destination folder is not available.")
        if (isRoot(src)) return Op.Err("The project folder cannot be moved.")
        if (src.isDirectory && isSelfOrDescendant(destDir, src)) return Op.Err("A folder cannot be moved into itself.")
        val target = File(destDir, src.name)
        if (target.canonicalFile == src.canonicalFile) return Op.Ok(src)
        if (target.exists()) return Op.Err("\"${src.name}\" already exists in the destination.")
        if (src.renameTo(target)) return Op.Ok(target)
        return when (val copied = copyTo(src, target)) {
            is Op.Ok -> if (src.deleteRecursively()) copied else Op.Err("Copied, but the original could not be removed.")
            is Op.Err -> copied
        }
    }

    /** Deletes [file]. Requires [confirmed]; the project root can never be deleted. */
    fun delete(file: File, confirmed: Boolean): Op<Unit> {
        if (!confirmed) return Op.Err("Deletion was not confirmed; nothing was deleted.")
        if (!isInside(file)) return Op.Err("Refusing to delete a file outside the project.")
        if (isRoot(file)) return Op.Err("The project folder cannot be deleted from inside the project.")
        if (!file.exists()) return Op.Err("The file is no longer available.")
        return if (file.deleteRecursively()) Op.Ok(Unit) else Op.Err("Could not delete \"${file.name}\" (permission denied?).")
    }

    fun details(file: File): Op<FileDetails> {
        if (!file.exists()) return Op.Err("The file is no longer available.")
        val children = if (file.isDirectory) file.list()?.size else null
        val size = if (file.isDirectory) file.walkTopDown().filter { it.isFile }.sumOf { it.length() } else file.length()
        return Op.Ok(
            FileDetails(file.name, file.path, FileType.of(file), size, file.lastModified(), children, file.canWrite())
        )
    }

    private fun copyTo(src: File, target: File): Op<File> = try {
        if (src.isDirectory) src.copyRecursively(target, overwrite = false)
        else src.copyTo(target, overwrite = false)
        Op.Ok(target)
    } catch (e: Exception) {
        target.deleteRecursively()
        Op.Err("Copy failed: ${e.message ?: e.javaClass.simpleName}")
    }

    private fun isSelfOrDescendant(candidate: File, ancestor: File): Boolean {
        val c = candidate.canonicalFile
        val a = ancestor.canonicalFile
        return c == a || c.path.startsWith(a.path + File.separator)
    }

    companion object {
        fun nameError(name: String): String? = when {
            name.isBlank() -> "Enter a name."
            name == "." || name == ".." -> "That name is not allowed."
            name.length > 255 -> "The name is too long."
            name.any { it == '/' || it == '\\' || it.isISOControl() } -> "The name contains invalid characters."
            name != name.trim() -> "Remove leading or trailing spaces."
            else -> null
        }

        /** "Main.java" -> "Main copy.java", then "Main copy 2.java" ... */
        fun uniqueSibling(dir: File?, name: String): File {
            val dot = name.lastIndexOf('.')
            val base = if (dot > 0) name.substring(0, dot) else name
            val ext = if (dot > 0) name.substring(dot) else ""
            var candidate = File(dir, "$base copy$ext")
            var n = 2
            while (candidate.exists()) {
                candidate = File(dir, "$base copy $n$ext")
                n++
            }
            return candidate
        }
    }
}
