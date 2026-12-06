package com.sketchide.app.editor

data class Match(val start: Int, val end: Int)

/** Find / replace over a text. Invalid regular expressions yield no matches and an [error]. */
class SearchController {
    var query: String = ""
    var caseSensitive: Boolean = false
    var wholeWord: Boolean = false
    var useRegex: Boolean = false
    var error: String? = null
        private set

    private fun compile(): Regex? {
        error = null
        if (query.isEmpty()) return null
        return try {
            var pattern = if (useRegex) query else Regex.escape(query)
            if (wholeWord) pattern = "\\b(?:$pattern)\\b"
            Regex(pattern, if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE))
        } catch (e: Exception) {
            error = "Invalid regular expression"
            null
        }
    }

    fun findAll(text: String, limit: Int = 10_000): List<Match> {
        val re = compile() ?: return emptyList()
        val out = ArrayList<Match>()
        for (m in re.findAll(text)) {
            if (m.value.isEmpty()) continue
            out += Match(m.range.first, m.range.last + 1)
            if (out.size >= limit) break
        }
        return out
    }

    /** First match at or after [from], wrapping around. */
    fun next(text: String, from: Int): Match? {
        val all = findAll(text)
        return all.firstOrNull { it.start >= from } ?: all.firstOrNull()
    }

    /** Last match that ends at or before [before], wrapping around. */
    fun previous(text: String, before: Int): Match? {
        val all = findAll(text)
        return all.lastOrNull { it.end <= before } ?: all.lastOrNull()
    }

    /** Returns the text with every match replaced, and the number of replacements. */
    fun replaceAll(text: String, replacement: String): Pair<String, Int> {
        val matches = findAll(text)
        if (matches.isEmpty()) return text to 0
        val sb = StringBuilder()
        var last = 0
        val re = compile()
        for (m in matches) {
            sb.append(text, last, m.start)
            sb.append(if (useRegex && re != null) re.replace(text.substring(m.start, m.end), replacement) else replacement)
            last = m.end
        }
        sb.append(text, last, text.length)
        return sb.toString() to matches.size
    }

    /** The edit that replaces [match] with [replacement]. */
    fun replaceEdit(text: String, match: Match, replacement: String): Edit {
        val repl = if (useRegex) {
            compile()?.replace(text.substring(match.start, match.end), replacement) ?: replacement
        } else replacement
        return Edit(match.start, text.substring(match.start, match.end), repl)
    }
}
