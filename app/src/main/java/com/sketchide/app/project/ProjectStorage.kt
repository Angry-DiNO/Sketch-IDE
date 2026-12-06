package com.sketchide.app.project

import java.io.File

/**
 * Where projects live. Implementations hand out a root directory that the app may read and
 * write without broad storage permissions (scoped-storage compatible). Future providers
 * (for example a removable volume) implement this interface.
 */
interface ProjectStorage {
    val id: String
    val displayName: String
    fun isAvailable(): Boolean
    fun projectsRoot(): File
}

/** Plain directory storage; used by the app (app-specific storage) and by tests. */
class DirectoryProjectStorage(
    private val root: File,
    override val id: String = "app",
    override val displayName: String = "App storage",
) : ProjectStorage {
    override fun isAvailable(): Boolean = root.isDirectory || root.mkdirs()
    override fun projectsRoot(): File = root.also { it.mkdirs() }
}
