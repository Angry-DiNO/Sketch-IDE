package com.sketchide.app.project

import com.sketchide.app.util.Op
import java.io.File
import java.io.IOException

/**
 * Creates, lists, renames, duplicates, deletes and imports projects inside a [ProjectStorage].
 * The list of projects is derived from the directories that exist, so projects that were
 * moved or deleted outside the app simply disappear instead of leaving dangling entries.
 */
class ProjectRepository(
    private val storage: ProjectStorage,
    private val wrapper: () -> WrapperFiles? = { null },
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    fun root(): File = storage.projectsRoot()

    fun list(): List<ProjectInfo> =
        root().listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") }
            ?.map { ProjectMetadata.read(it) }
            ?: emptyList()

    fun recent(limit: Int = 5): List<ProjectInfo> =
        list().filter { it.lastOpened > 0 }.sortedByDescending { it.lastOpened }.take(limit)

    fun create(spec: NewProjectSpec, progress: (String) -> Unit = {}): Op<ProjectInfo> {
        val valid = ProjectValidator.validate(spec)
        if (valid is Op.Err) return valid
        val dirName = ProjectValidator.dirName(spec.name)
        if (nameTaken(dirName, except = null)) {
            return Op.Err("A project named \"$dirName\" already exists. Choose another name.")
        }
        val target = File(root(), dirName)
        val temp = File(root(), ".creating-$dirName")
        return try {
            temp.deleteRecursively()
            progress("Creating project folder")
            temp.mkdirs()
            TemplateGenerator.generate(temp, spec, wrapper(), progress)
            val now = clock()
            ProjectMetadata.write(
                ProjectInfo(temp, spec.name, spec.packageName, spec.language, spec.template,
                    spec.minSdk, spec.targetSdk, now, now)
            )
            progress("Finishing")
            if (!temp.renameTo(target)) throw IOException("Could not create the project folder.")
            Op.Ok(ProjectMetadata.read(target))
        } catch (e: Exception) {
            temp.deleteRecursively()
            Op.Err("Project creation failed: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    fun rename(info: ProjectInfo, newName: String): Op<ProjectInfo> {
        ProjectValidator.nameError(newName)?.let { return Op.Err(it) }
        if (!info.dir.isDirectory) return Op.Err("The project folder no longer exists.")
        if (newName == info.dir.name && newName == info.name) return Op.Ok(info)
        if (nameTaken(newName, except = info.dir)) {
            return Op.Err("A project named \"$newName\" already exists.")
        }
        val target = File(root(), newName)
        if (info.dir.name != newName && !info.dir.renameTo(target)) {
            return Op.Err("Could not rename the project folder.")
        }
        val updated = ProjectMetadata.read(target).copy(name = newName)
        ProjectMetadata.write(updated)
        return Op.Ok(updated)
    }

    fun duplicate(info: ProjectInfo): Op<ProjectInfo> {
        if (!info.dir.isDirectory) return Op.Err("The project folder no longer exists.")
        var n = 1
        var name: String
        do {
            name = if (n == 1) "${info.name} copy" else "${info.name} copy $n"
            n++
        } while (nameTaken(name, except = null))
        val target = File(root(), name)
        return try {
            info.dir.copyRecursively(target, overwrite = false)
            val copy = ProjectMetadata.read(target).copy(name = name, createdAt = clock(), lastOpened = 0L)
            ProjectMetadata.write(copy)
            Op.Ok(copy)
        } catch (e: Exception) {
            target.deleteRecursively()
            Op.Err("Duplicating failed: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /** Deleting always requires explicit [confirmed] = true (the UI asks the user first). */
    fun delete(info: ProjectInfo, confirmed: Boolean): Op<Unit> {
        if (!confirmed) return Op.Err("Deletion was not confirmed; nothing was deleted.")
        if (!isInsideRoot(info.dir) || info.dir.canonicalFile == root().canonicalFile) {
            return Op.Err("Refusing to delete a folder outside the projects directory.")
        }
        if (!info.dir.exists()) return Op.Ok(Unit)
        return if (info.dir.deleteRecursively()) Op.Ok(Unit) else Op.Err("Some files could not be deleted.")
    }

    /** Records that the project was just opened (drives the Recent list). */
    fun touch(info: ProjectInfo): Op<ProjectInfo> {
        if (!info.dir.isDirectory) return Op.Err("The project folder no longer exists.")
        val updated = info.copy(lastOpened = clock())
        ProjectMetadata.write(updated)
        return Op.Ok(updated)
    }

    fun find(dir: File): ProjectInfo? = if (dir.isDirectory) ProjectMetadata.read(dir) else null

    /**
     * Changes the SDK versions in the project metadata and, when [rewriteGradle] is set, in
     * `app/build.gradle(.kts)`. Only the numbers after `minSdk`/`targetSdk` are changed.
     */
    fun updateSdk(info: ProjectInfo, minSdk: Int, targetSdk: Int, rewriteGradle: Boolean): Op<ProjectInfo> {
        ProjectValidator.sdkError(minSdk, targetSdk)?.let { return Op.Err(it) }
        if (!info.dir.isDirectory) return Op.Err("The project folder no longer exists.")
        if (rewriteGradle) {
            for (name in listOf("app/build.gradle", "app/build.gradle.kts")) {
                val f = File(info.dir, name)
                if (f.isFile) {
                    val text = f.readText()
                    val out = rewriteSdk(text, minSdk, targetSdk)
                    if (out != text) f.writeText(out)
                }
            }
        }
        val updated = info.copy(minSdk = minSdk, targetSdk = targetSdk)
        ProjectMetadata.write(updated)
        return Op.Ok(updated)
    }

    /**
     * Adopts an already prepared directory (for example a folder copied from a document tree
     * or an extracted ZIP) as a project. The directory is moved into the projects root.
     */
    fun importDirectory(prepared: File, desiredName: String): Op<ProjectInfo> {
        val unwrapped = unwrapSingleFolder(prepared)
        if (!looksLikeAndroidProject(unwrapped)) {
            return Op.Err("This folder does not look like an Android project (no Gradle settings file or AndroidManifest.xml found).")
        }
        val base = sanitizeName(desiredName)
        var name = base
        var n = 2
        while (nameTaken(name, except = null)) name = "$base $n".also { n++ }
        val target = File(root(), name)
        return try {
            if (!unwrapped.renameTo(target)) {
                unwrapped.copyRecursively(target, overwrite = false)
                unwrapped.deleteRecursively()
            }
            if (prepared.exists()) prepared.deleteRecursively()
            val info = ProjectMetadata.read(target).copy(name = name)
            ProjectMetadata.write(info.copy(lastOpened = 0L, createdAt = clock()))
            Op.Ok(ProjectMetadata.read(target))
        } catch (e: Exception) {
            target.deleteRecursively()
            Op.Err("Import failed: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    fun newTempDir(): File = File(root(), ".import-${clock()}").also { it.mkdirs() }

    private fun nameTaken(name: String, except: File?): Boolean =
        root().listFiles()?.any {
            it.name.equals(name, ignoreCase = true) && (except == null || it.canonicalFile != except.canonicalFile)
        } ?: false

    private fun isInsideRoot(dir: File): Boolean {
        val r = root().canonicalPath + File.separator
        return dir.canonicalPath.startsWith(r)
    }

    companion object {
        fun rewriteSdk(text: String, minSdk: Int, targetSdk: Int): String =
            text
                .replace(Regex("""(minSdk(?:Version)?\s*=?\s*)\d+"""), "$1$minSdk")
                .replace(Regex("""(targetSdk(?:Version)?\s*=?\s*)\d+"""), "$1$targetSdk")

        fun sanitizeName(raw: String): String {
            val cleaned = raw.trim().map { if (it.isLetterOrDigit() || it in " ._-") it else '-' }
                .joinToString("").trim().trimStart('.', '-', '_', ' ').trimEnd('.')
            return cleaned.take(50).ifEmpty { "Imported project" }
        }

        fun looksLikeAndroidProject(dir: File): Boolean {
            if (File(dir, "settings.gradle").isFile || File(dir, "settings.gradle.kts").isFile) return true
            return dir.walkTopDown().maxDepth(7).any { it.name == "AndroidManifest.xml" }
        }

        /** If [dir] holds exactly one folder and nothing else, returns that folder. */
        fun unwrapSingleFolder(dir: File): File {
            val children = dir.listFiles()?.filter { !it.name.startsWith(".") || it.name == ".sketchide" } ?: return dir
            return if (children.size == 1 && children[0].isDirectory &&
                !File(dir, "settings.gradle").exists() && !File(dir, "settings.gradle.kts").exists()
            ) children[0] else dir
        }
    }
}

/** Project list filtering and sorting (used by the Projects screen search and sort). */
object ProjectListing {
    fun filterAndSort(list: List<ProjectInfo>, query: String, sort: ProjectSort): List<ProjectInfo> {
        val q = query.trim().lowercase()
        val filtered = if (q.isEmpty()) list else list.filter {
            it.name.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
        return when (sort) {
            ProjectSort.RECENT -> filtered.sortedWith(
                compareByDescending<ProjectInfo> { it.lastOpened }.thenByDescending { it.createdAt }
            )
            ProjectSort.NAME -> filtered.sortedBy { it.name.lowercase() }
            ProjectSort.CREATED -> filtered.sortedByDescending { it.createdAt }
        }
    }
}
