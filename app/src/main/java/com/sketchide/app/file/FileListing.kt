package com.sketchide.app.file

import java.io.File

enum class FileSort(val label: String) { NAME("Name"), DATE("Date"), TYPE("Type") }

/** One visible row in the explorer tree. */
data class TreeRow(val file: File, val depth: Int, val expanded: Boolean)

object FileListing {
    const val MAX_ENTRIES_PER_FOLDER = 5000
    private val hiddenDirs = setOf(".sketchide")

    /** Folders first, then files, ordered by [sort]. Hidden metadata is excluded. */
    fun list(dir: File, sort: FileSort, filter: String = ""): List<File> {
        val raw = dir.listFiles() ?: return emptyList()
        val q = filter.trim().lowercase()
        val visible = raw.asSequence()
            .filter { it.name !in hiddenDirs }
            .filter { q.isEmpty() || it.name.lowercase().contains(q) }
            .take(MAX_ENTRIES_PER_FOLDER)
            .toList()
        return visible.sortedWith(comparator(sort))
    }

    fun comparator(sort: FileSort): Comparator<File> {
        val dirsFirst = compareBy<File> { if (it.isDirectory) 0 else 1 }
        return when (sort) {
            FileSort.NAME -> dirsFirst.thenBy { it.name.lowercase() }
            FileSort.DATE -> dirsFirst.thenByDescending { it.lastModified() }.thenBy { it.name.lowercase() }
            FileSort.TYPE -> dirsFirst.thenBy { FileType.of(it).label }.thenBy { it.name.lowercase() }
        }
    }

    /** Recursive name search under [root]; bounded so huge trees stay responsive. */
    fun search(root: File, query: String, limit: Int = 300): List<File> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val out = ArrayList<File>()
        root.walkTopDown()
            .onEnter { it.name !in hiddenDirs }
            .filter { it != root && it.name.lowercase().contains(q) }
            .take(limit)
            .forEach { out += it }
        return out.sortedWith(comparator(FileSort.NAME))
    }

    /**
     * Flattens [dir] into rows, descending only into folders in [expanded] (lazy loading:
     * collapsed folders are never listed).
     */
    fun flatten(dir: File, expanded: Set<String>, sort: FileSort, depth: Int = 0): List<TreeRow> {
        val rows = ArrayList<TreeRow>()
        for (f in list(dir, sort)) {
            val open = f.isDirectory && f.path in expanded
            rows += TreeRow(f, depth, open)
            if (open) rows += flatten(f, expanded, sort, depth + 1)
        }
        return rows
    }

    /** Breadcrumb segments from [root] down to [current]: (display name, directory). */
    fun breadcrumbs(root: File, current: File, rootLabel: String = root.name): List<Pair<String, File>> {
        val out = ArrayList<Pair<String, File>>()
        var f: File? = current
        while (f != null && f.path != root.path) {
            out += f.name to f
            f = f.parentFile
        }
        out += rootLabel to root
        return out.reversed()
    }
}
