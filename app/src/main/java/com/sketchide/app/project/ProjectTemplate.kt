package com.sketchide.app.project

/** Initial project templates. [forcedLanguage] is set when the template fixes the language. */
enum class ProjectTemplate(
    val label: String,
    val description: String,
    val forcedLanguage: ProjectLanguage? = null,
) {
    EMPTY("Empty Activity", "A single blank screen"),
    BASIC("Basic Activity", "A screen with a text and a button"),
    JAVA("Java Activity", "Java 7-style code: anonymous classes, no lambdas", ProjectLanguage.JAVA),
    KOTLIN("Kotlin Activity", "A counter screen written in Kotlin", ProjectLanguage.KOTLIN),
    MATERIAL3("Material 3 Activity", "Toolbar, card, text field and button"),
    WEBVIEW("WebView App", "Shows a bundled HTML page in a WebView");

    companion object {
        fun fromName(name: String?): ProjectTemplate? = entries.firstOrNull { it.name == name }
    }
}

/** User input for creating a project. */
data class NewProjectSpec(
    val name: String,
    val packageName: String,
    val language: ProjectLanguage,
    val minSdk: Int,
    val targetSdk: Int,
    val template: ProjectTemplate,
)
