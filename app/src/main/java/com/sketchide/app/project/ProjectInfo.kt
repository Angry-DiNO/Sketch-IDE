package com.sketchide.app.project

import java.io.File

/** A project living in a directory. Metadata is stored in `.sketchide/project.properties`. */
data class ProjectInfo(
    val dir: File,
    val name: String,
    val packageName: String,
    val language: ProjectLanguage,
    val template: ProjectTemplate?,
    val minSdk: Int,
    val targetSdk: Int,
    val createdAt: Long,
    val lastOpened: Long,
)

enum class ProjectLanguage(val label: String) {
    JAVA("Java"), KOTLIN("Kotlin");

    companion object {
        fun fromName(name: String?): ProjectLanguage =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: JAVA
    }
}

enum class ProjectSort(val label: String) { RECENT("Recent"), NAME("Name"), CREATED("Created") }
