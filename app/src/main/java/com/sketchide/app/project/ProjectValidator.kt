package com.sketchide.app.project

import com.sketchide.app.util.Op

object ProjectValidator {
    const val MIN_SDK_LOWEST = 21
    const val SDK_HIGHEST = 35

    private val javaKeywords = setOf(
        "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const",
        "continue", "default", "do", "double", "else", "enum", "extends", "final", "finally", "float",
        "for", "goto", "if", "implements", "import", "instanceof", "int", "interface", "long", "native",
        "new", "package", "private", "protected", "public", "return", "short", "static", "strictfp",
        "super", "switch", "synchronized", "this", "throw", "throws", "transient", "try", "void",
        "volatile", "while", "true", "false", "null",
    )
    private val reservedNames = setOf(
        "con", "prn", "aux", "nul", "com1", "com2", "com3", "lpt1", "lpt2", "lpt3",
    )
    private val nameChars = Regex("^[\\p{L}\\p{N}][\\p{L}\\p{N} _.-]*$")
    private val segment = Regex("^[a-z][a-z0-9_]*$")

    /** Returns an error message or null when the project name is valid. */
    fun nameError(name: String): String? {
        val n = name.trim()
        return when {
            n.isEmpty() -> "Enter a project name."
            n.length > 50 -> "Use at most 50 characters."
            n != name -> "Remove leading or trailing spaces."
            !nameChars.matches(n) ->
                "Use letters, digits, spaces, '.', '-' or '_', starting with a letter or digit."
            n.endsWith(".") -> "The name cannot end with a dot."
            n.lowercase() in reservedNames -> "\"$n\" is a reserved name."
            else -> null
        }
    }

    fun packageError(pkg: String): String? {
        if (pkg.isEmpty()) return "Enter a package name."
        val parts = pkg.split('.')
        if (parts.size < 2) return "Use at least two segments, e.g. com.example.app."
        for (p in parts) {
            if (!segment.matches(p)) {
                return "Each segment must start with a lowercase letter and contain only a-z, 0-9 or _ (\"$p\")."
            }
            if (p in javaKeywords) return "\"$p\" is a Java keyword."
        }
        return null
    }

    fun sdkError(minSdk: Int, targetSdk: Int): String? = when {
        minSdk !in MIN_SDK_LOWEST..SDK_HIGHEST -> "Minimum SDK must be $MIN_SDK_LOWEST-$SDK_HIGHEST."
        targetSdk !in MIN_SDK_LOWEST..SDK_HIGHEST -> "Target SDK must be $MIN_SDK_LOWEST-$SDK_HIGHEST."
        targetSdk < minSdk -> "Target SDK cannot be lower than the minimum SDK."
        else -> null
    }

    fun validate(spec: NewProjectSpec): Op<NewProjectSpec> {
        nameError(spec.name)?.let { return Op.Err(it) }
        packageError(spec.packageName)?.let { return Op.Err(it) }
        sdkError(spec.minSdk, spec.targetSdk)?.let { return Op.Err(it) }
        val forced = spec.template.forcedLanguage
        if (forced != null && forced != spec.language) {
            return Op.Err("The ${spec.template.label} template requires ${forced.label}.")
        }
        return Op.Ok(spec)
    }

    /** Suggests a package for [name]: com.example.<lowercase letters and digits>. */
    fun suggestPackage(name: String): String {
        var tail = name.lowercase().filter { it in 'a'..'z' || it in '0'..'9' }
        if (tail.isEmpty() || !tail[0].isLetter()) tail = "app$tail"
        if (tail in javaKeywords) tail += "app"
        return "com.example.$tail"
    }

    /** Directory name for a project: the name with spaces kept; already validated characters only. */
    fun dirName(name: String): String = name.trim()
}
