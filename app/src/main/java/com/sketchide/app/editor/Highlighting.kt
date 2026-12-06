package com.sketchide.app.editor

enum class TokenType { KEYWORD, STRING, COMMENT, NUMBER, ANNOTATION, TYPE, FUNCTION, TAG, ATTRIBUTE, ATTR_VALUE }

data class Token(val start: Int, val end: Int, val type: TokenType)

/** Dependency-free, single-pass tokenizers. Only non-plain tokens are returned, in order. */
object SyntaxHighlighter {

    private val javaKeywords = setOf(
        "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const", "continue",
        "default", "do", "double", "else", "enum", "extends", "final", "finally", "float", "for", "goto", "if",
        "implements", "import", "instanceof", "int", "interface", "long", "native", "new", "package", "private",
        "protected", "public", "return", "short", "static", "strictfp", "super", "switch", "synchronized", "this",
        "throw", "throws", "transient", "try", "void", "volatile", "while", "true", "false", "null", "var", "record",
    )
    private val kotlinKeywords = setOf(
        "as", "break", "class", "continue", "do", "else", "false", "for", "fun", "if", "in", "interface", "is",
        "null", "object", "package", "return", "super", "this", "throw", "true", "try", "typealias", "val", "var",
        "when", "while", "by", "catch", "constructor", "delegate", "dynamic", "field", "file", "finally", "get",
        "import", "init", "param", "property", "receiver", "set", "setparam", "value", "where", "abstract",
        "actual", "annotation", "companion", "const", "crossinline", "data", "enum", "expect", "external", "final",
        "infix", "inline", "inner", "internal", "lateinit", "noinline", "open", "operator", "out", "override",
        "private", "protected", "public", "reified", "sealed", "suspend", "tailrec", "vararg",
    )
    private val gradleKeywords = javaKeywords + setOf("def", "task", "plugins", "dependencies", "repositories", "android")
    private val jsKeywords = setOf(
        "var", "let", "const", "function", "return", "if", "else", "for", "while", "do", "switch", "case", "break",
        "continue", "new", "this", "class", "extends", "import", "export", "from", "true", "false", "null",
        "undefined", "typeof", "instanceof", "try", "catch", "finally", "throw", "async", "await", "default",
    )
    private val jsonKeywords = setOf("true", "false", "null")

    fun tokenize(text: String, language: Language): List<Token> = when (language) {
        Language.JAVA -> cLike(text, javaKeywords, annotations = true, tripleQuote = true)
        Language.KOTLIN -> cLike(text, kotlinKeywords, annotations = true, tripleQuote = true)
        Language.GRADLE -> cLike(text, gradleKeywords, annotations = false, tripleQuote = true)
        Language.JS -> cLike(text, jsKeywords, annotations = false, tripleQuote = false)
        Language.JSON -> cLike(text, jsonKeywords, annotations = false, tripleQuote = false, functions = false)
        Language.CSS -> cLike(text, emptySet(), annotations = false, tripleQuote = false, functions = false)
        Language.XML, Language.HTML -> xml(text)
        Language.PROPERTIES -> properties(text)
        Language.PLAIN -> emptyList()
    }

    private fun isIdStart(c: Char) = c.isLetter() || c == '_' || c == '$'
    private fun isIdPart(c: Char) = c.isLetterOrDigit() || c == '_' || c == '$'

    private fun cLike(
        s: String, keywords: Set<String>, annotations: Boolean, tripleQuote: Boolean, functions: Boolean = true,
    ): List<Token> {
        val out = ArrayList<Token>()
        val n = s.length
        var i = 0
        while (i < n) {
            val c = s[i]
            when {
                c == '/' && i + 1 < n && s[i + 1] == '/' -> {
                    var j = i
                    while (j < n && s[j] != '\n') j++
                    out += Token(i, j, TokenType.COMMENT); i = j
                }
                c == '/' && i + 1 < n && s[i + 1] == '*' -> {
                    val close = s.indexOf("*/", i + 2)
                    val j = if (close < 0) n else close + 2
                    out += Token(i, j, TokenType.COMMENT); i = j
                }
                tripleQuote && c == '"' && s.startsWith("\"\"\"", i) -> {
                    val close = s.indexOf("\"\"\"", i + 3)
                    val j = if (close < 0) n else close + 3
                    out += Token(i, j, TokenType.STRING); i = j
                }
                c == '"' || c == '\'' -> {
                    var j = i + 1
                    while (j < n && s[j] != c && s[j] != '\n') {
                        if (s[j] == '\\' && j + 1 < n) j++
                        j++
                    }
                    if (j < n && s[j] == c) j++
                    out += Token(i, j, TokenType.STRING); i = j
                }
                annotations && c == '@' && i + 1 < n && isIdStart(s[i + 1]) -> {
                    var j = i + 1
                    while (j < n && (isIdPart(s[j]) || s[j] == '.')) j++
                    out += Token(i, j, TokenType.ANNOTATION); i = j
                }
                c.isDigit() -> {
                    var j = i
                    while (j < n && (s[j].isLetterOrDigit() || s[j] == '_' || s[j] == '.')) j++
                    out += Token(i, j, TokenType.NUMBER); i = j
                }
                isIdStart(c) -> {
                    var j = i
                    while (j < n && isIdPart(s[j])) j++
                    val word = s.substring(i, j)
                    when {
                        word in keywords -> out += Token(i, j, TokenType.KEYWORD)
                        functions && nextNonSpace(s, j) == '(' -> out += Token(i, j, TokenType.FUNCTION)
                        c.isUpperCase() && keywords.isNotEmpty() -> out += Token(i, j, TokenType.TYPE)
                    }
                    i = j
                }
                else -> i++
            }
        }
        return out
    }

    private fun nextNonSpace(s: String, from: Int): Char? {
        var k = from
        while (k < s.length && (s[k] == ' ' || s[k] == '\t')) k++
        return s.getOrNull(k)
    }

    private fun xml(s: String): List<Token> {
        val out = ArrayList<Token>()
        val n = s.length
        var i = 0
        while (i < n) {
            if (s[i] != '<') { i++; continue }
            when {
                s.startsWith("<!--", i) -> {
                    val close = s.indexOf("-->", i + 4)
                    val j = if (close < 0) n else close + 3
                    out += Token(i, j, TokenType.COMMENT); i = j
                }
                s.startsWith("<![CDATA[", i) -> {
                    val close = s.indexOf("]]>", i)
                    val j = if (close < 0) n else close + 3
                    out += Token(i, j, TokenType.STRING); i = j
                }
                s.startsWith("<?", i) -> {
                    val close = s.indexOf("?>", i + 2)
                    val j = if (close < 0) n else close + 2
                    out += Token(i, j, TokenType.KEYWORD); i = j
                }
                s.startsWith("<!", i) -> {
                    var j = i
                    while (j < n && s[j] != '>') j++
                    if (j < n) j++
                    out += Token(i, j, TokenType.KEYWORD); i = j
                }
                else -> i = xmlTag(s, i, out)
            }
        }
        return out
    }

    /** Tokenizes one tag starting at '<'; returns the index after it. */
    private fun xmlTag(s: String, start: Int, out: MutableList<Token>): Int {
        val n = s.length
        var i = start + 1
        if (i < n && s[i] == '/') i++
        val nameStart = i
        while (i < n && (s[i].isLetterOrDigit() || s[i] in "_:.-")) i++
        out += Token(start, i, TokenType.TAG)
        if (i == nameStart) return i
        while (i < n) {
            val c = s[i]
            when {
                c == '>' -> { out += Token(i, i + 1, TokenType.TAG); return i + 1 }
                c == '/' && i + 1 < n && s[i + 1] == '>' -> { out += Token(i, i + 2, TokenType.TAG); return i + 2 }
                c == '"' || c == '\'' -> {
                    var j = i + 1
                    while (j < n && s[j] != c) j++
                    if (j < n) j++
                    out += Token(i, j, TokenType.ATTR_VALUE); i = j
                }
                c.isLetter() || c == '_' -> {
                    var j = i
                    while (j < n && (s[j].isLetterOrDigit() || s[j] in "_:.-")) j++
                    out += Token(i, j, TokenType.ATTRIBUTE); i = j
                }
                c == '<' -> return i // unterminated tag: let the caller restart here
                else -> i++
            }
        }
        return i
    }

    private fun properties(s: String): List<Token> {
        val out = ArrayList<Token>()
        var i = 0
        while (i < s.length) {
            var end = s.indexOf('\n', i)
            if (end < 0) end = s.length
            val line = s.substring(i, end)
            val t = line.trimStart()
            val lead = line.length - t.length
            if (t.startsWith("#") || t.startsWith("!")) {
                out += Token(i + lead, end, TokenType.COMMENT)
            } else {
                val eq = t.indexOfFirst { it == '=' || it == ':' }
                if (eq > 0) {
                    out += Token(i + lead, i + lead + eq, TokenType.ATTRIBUTE)
                    if (i + lead + eq + 1 < end) out += Token(i + lead + eq + 1, end, TokenType.STRING)
                }
            }
            i = end + 1
        }
        return out
    }
}
