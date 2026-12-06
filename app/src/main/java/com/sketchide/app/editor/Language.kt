package com.sketchide.app.editor

import java.io.File

enum class Language { JAVA, KOTLIN, XML, JSON, GRADLE, JS, CSS, HTML, PROPERTIES, PLAIN;

    companion object {
        fun of(file: File): Language = when (file.extension.lowercase()) {
            "java" -> JAVA
            "kt", "kts" -> KOTLIN
            "xml" -> XML
            "json" -> JSON
            "gradle" -> GRADLE
            "js" -> JS
            "css" -> CSS
            "html", "htm" -> HTML
            "properties" -> PROPERTIES
            else -> PLAIN
        }
    }
}
