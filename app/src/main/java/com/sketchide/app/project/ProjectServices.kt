package com.sketchide.app.project

import android.content.Context
import java.io.File

/** App-wide access to the project repository (app-specific storage, no storage permission needed). */
object ProjectServices {
    @Volatile private var repo: ProjectRepository? = null

    /** Home quick actions ask the Projects screen to start a flow: "new_project" or "import_project". */
    @Volatile var pendingAction: String? = null

    fun repository(context: Context): ProjectRepository {
        val app = context.applicationContext
        return repo ?: synchronized(this) {
            repo ?: ProjectRepository(
                DirectoryProjectStorage(File(app.filesDir, "projects")),
                wrapper = { loadWrapper(app) },
            ).also { repo = it }
        }
    }

    private fun loadWrapper(c: Context): WrapperFiles? = try {
        fun read(n: String) = c.assets.open("wrapper/$n").use { it.readBytes() }
        WrapperFiles(read("gradlew"), read("gradlew.bat"), read("gradle-wrapper.jar"))
    } catch (e: Exception) { null }
}
