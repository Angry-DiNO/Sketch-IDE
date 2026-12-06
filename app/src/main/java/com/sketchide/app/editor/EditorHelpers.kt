package com.sketchide.app.editor

object BracketMatcher {
    private const val OPEN = "([{"
    private const val CLOSE = ")]}"
    private const val MAX_SCAN = 50_000

    /**
     * If a bracket is next to [cursor] (before it, else after it), returns the pair
     * (bracket index, matching bracket index). Brackets inside strings/comments are skipped
     * when [skip] tokens are provided.
     */
    fun find(text: String, cursor: Int, tokens: List<Token> = emptyList()): Pair<Int, Int>? {
        val ignored = tokens.filter { it.type == TokenType.STRING || it.type == TokenType.COMMENT }
        fun isIgnored(i: Int) = ignored.any { i >= it.start && i < it.end }
        for (pos in intArrayOf(cursor - 1, cursor)) {
            if (pos < 0 || pos >= text.length) continue
            val c = text[pos]
            if (isIgnored(pos)) continue
            val o = OPEN.indexOf(c)
            val cl = CLOSE.indexOf(c)
            if (o >= 0) {
                var depth = 0
                var i = pos
                val stop = minOf(text.length, pos + MAX_SCAN)
                while (i < stop) {
                    val ch = text[i]
                    if (!isIgnored(i)) {
                        if (ch == c) depth++ else if (ch == CLOSE[o]) { depth--; if (depth == 0) return pos to i }
                    }
                    i++
                }
            } else if (cl >= 0) {
                var depth = 0
                var i = pos
                val stop = maxOf(0, pos - MAX_SCAN)
                while (i >= stop) {
                    val ch = text[i]
                    if (!isIgnored(i)) {
                        if (ch == c) depth++ else if (ch == OPEN[cl]) { depth--; if (depth == 0) return pos to i }
                    }
                    i--
                }
            }
        }
        return null
    }
}

object AutoIndent {
    /** Text to insert instead of a typed newline, and where the caret goes within it. */
    data class Enter(val insert: String, val caretOffset: Int)

    fun onEnter(text: String, cursor: Int, tabSize: Int): Enter {
        val lineStart = text.lastIndexOf('\n', cursor - 1) + 1
        val line = text.substring(lineStart, cursor)
        val indent = line.takeWhile { it == ' ' || it == '\t' }
        val trimmed = line.trimEnd()
        val tab = " ".repeat(tabSize)
        val opens = trimmed.endsWith("{") || trimmed.endsWith("(") || trimmed.endsWith("[")
        val nextChar = text.getOrNull(cursor)
        val closes = nextChar == '}' || nextChar == ')' || nextChar == ']'
        return when {
            opens && closes -> {
                val first = "\n$indent$tab"
                Enter(first + "\n" + indent, first.length)
            }
            opens -> Enter("\n$indent$tab", 1 + indent.length + tab.length)
            else -> Enter("\n$indent", 1 + indent.length)
        }
    }
}

enum class Severity { ERROR, WARNING }

data class Diagnostic(val line: Int, val column: Int, val severity: Severity, val message: String)

/**
 * Basic structural checks only (balanced brackets; well-formed XML). This is not a
 * compiler: it cannot find type errors or missing symbols.
 */
object DiagnosticsEngine {
    fun analyze(text: String, language: Language, xmlError: (String) -> Diagnostic?): List<Diagnostic> {
        if (text.length > EditorBuffer.HIGHLIGHT_LIMIT) return emptyList()
        return when (language) {
            Language.XML, Language.HTML -> if (language == Language.XML) listOfNotNull(xmlError(text)) else emptyList()
            Language.JAVA, Language.KOTLIN, Language.GRADLE, Language.JS, Language.JSON -> brackets(text, language)
            else -> emptyList()
        }
    }

    private fun brackets(text: String, language: Language): List<Diagnostic> {
        val tokens = SyntaxHighlighter.tokenize(text, language)
        val skip = BooleanArray(text.length)
        for (t in tokens) if (t.type == TokenType.STRING || t.type == TokenType.COMMENT) {
            for (k in t.start until minOf(t.end, text.length)) skip[k] = true
        }
        val out = ArrayList<Diagnostic>()
        val stack = ArrayDeque<Pair<Char, Int>>()
        val pairs = mapOf(')' to '(', ']' to '[', '}' to '{')
        for (i in text.indices) {
            if (skip[i]) continue
            val c = text[i]
            when (c) {
                '(', '[', '{' -> stack.addLast(c to i)
                ')', ']', '}' -> {
                    val top = stack.lastOrNull()
                    if (top == null || top.first != pairs[c]) {
                        out += diag(text, i, "Unmatched '$c'")
                    } else stack.removeLast()
                }
            }
        }
        for ((c, i) in stack) out += diag(text, i, "Unclosed '$c'")
        return out.sortedBy { it.line }
    }

    private fun diag(text: String, index: Int, message: String): Diagnostic {
        val line = text.substring(0, index).count { it == '\n' } + 1
        val col = index - (text.lastIndexOf('\n', index - 1) + 1) + 1
        return Diagnostic(line, col, Severity.ERROR, message)
    }
}
