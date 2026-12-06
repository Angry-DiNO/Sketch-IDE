package com.sketchide.app.file

import java.io.File

/** File categories with a display label and a colour (ARGB) used for the explorer icon. */
enum class FileType(
    val label: String,
    val color: Int,
    val isText: Boolean,
    val extensions: Set<String>,
) {
    FOLDER("Folder", 0xFF8D6E63.toInt(), false, emptySet()),
    JAVA("Java", 0xFFE76F00.toInt(), true, setOf("java")),
    KOTLIN("Kotlin", 0xFF7F52FF.toInt(), true, setOf("kt")),
    XML("XML", 0xFF2E9E5B.toInt(), true, setOf("xml")),
    GRADLE("Gradle", 0xFF1B8A99.toInt(), true, setOf("gradle")),
    KTS("Kotlin script", 0xFF7F52FF.toInt(), true, setOf("kts")),
    JSON("JSON", 0xFFC9A400.toInt(), true, setOf("json")),
    PROPERTIES("Properties", 0xFF6D8B3A.toInt(), true, setOf("properties")),
    TEXT("Text", 0xFF757575.toInt(), true, setOf("txt", "pro", "gitignore", "cfg", "ini", "toml", "yml", "yaml", "sh", "bat")),
    MARKDOWN("Markdown", 0xFF3F7FBF.toInt(), true, setOf("md", "markdown")),
    HTML("HTML", 0xFFE44D26.toInt(), true, setOf("html", "htm")),
    CSS("CSS", 0xFF2965F1.toInt(), true, setOf("css")),
    JS("JavaScript", 0xFFB8A300.toInt(), true, setOf("js")),
    IMAGE("Image", 0xFFAD5FC0.toInt(), false, setOf("png", "jpg", "jpeg", "webp", "gif")),
    ARCHIVE("Library / archive", 0xFF9C6B30.toInt(), false, setOf("aar", "jar", "zip", "apk", "aab")),
    OTHER("File", 0xFF757575.toInt(), false, emptySet());

    companion object {
        fun of(file: File): FileType = when {
            file.isDirectory -> FOLDER
            else -> ofName(file.name)
        }

        fun ofName(name: String): FileType {
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext.isEmpty() && name.startsWith(".")) return TEXT
            return entries.firstOrNull { ext in it.extensions } ?: OTHER
        }
    }
}
