package com.sketchide.app.designer

/**
 * A small lossless-ish XML tree. Attribute and text values are stored RAW (still entity-escaped,
 * exactly as in the source) so untouched content round-trips unchanged; unknown elements,
 * attributes and comments are always kept.
 */
sealed class XmlNode

data class XmlAttribute(var name: String, var value: String, var quote: Char = '"')

class XmlElement(
    var name: String,
    val attributes: MutableList<XmlAttribute> = mutableListOf(),
    val children: MutableList<XmlNode> = mutableListOf(),
) : XmlNode() {

    fun attr(name: String): String? = attributes.firstOrNull { it.name == name }?.value

    /** Sets (or removes when [value] is null) an attribute, keeping its original position. */
    fun setAttr(name: String, value: String?) {
        val i = attributes.indexOfFirst { it.name == name }
        when {
            value == null -> if (i >= 0) attributes.removeAt(i)
            i >= 0 -> attributes[i].value = value
            else -> attributes += XmlAttribute(name, value)
        }
    }

    fun elements(): List<XmlElement> = children.filterIsInstance<XmlElement>()

    fun deepCopy(): XmlElement = XmlElement(
        name,
        attributes.mapTo(mutableListOf()) { it.copy() },
        children.mapTo(mutableListOf()) {
            when (it) {
                is XmlElement -> it.deepCopy()
                is XmlText -> XmlText(it.raw)
                is XmlComment -> XmlComment(it.text)
                is XmlCData -> XmlCData(it.text)
                is XmlOther -> XmlOther(it.raw)
            }
        },
    )

    /** Simple (unqualified) tag name: "com.x.Foo" -> "Foo". */
    val simpleName: String get() = name.substringAfterLast('.')
}

class XmlText(var raw: String) : XmlNode()
class XmlComment(var text: String) : XmlNode()
class XmlCData(var text: String) : XmlNode()
/** Processing instructions and DOCTYPE inside the content, kept verbatim. */
class XmlOther(var raw: String) : XmlNode()

class XmlDocument(
    var declaration: String?,
    val prolog: MutableList<XmlNode>,
    var root: XmlElement,
    val epilog: MutableList<XmlNode>,
)

object XmlEntities {
    fun decode(raw: String): String {
        if (!raw.contains('&')) return raw
        val sb = StringBuilder()
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '&') {
                val semi = raw.indexOf(';', i)
                if (semi > i && semi - i <= 10) {
                    val ent = raw.substring(i + 1, semi)
                    val rep = when {
                        ent == "lt" -> "<"
                        ent == "gt" -> ">"
                        ent == "amp" -> "&"
                        ent == "quot" -> "\""
                        ent == "apos" -> "'"
                        ent.startsWith("#x") -> ent.substring(2).toIntOrNull(16)?.let { String(Character.toChars(it)) }
                        ent.startsWith("#") -> ent.substring(1).toIntOrNull()?.let { String(Character.toChars(it)) }
                        else -> null
                    }
                    if (rep != null) { sb.append(rep); i = semi + 1; continue }
                }
            }
            sb.append(c); i++
        }
        return sb.toString()
    }

    /** Escapes a value for use inside an attribute (double-quoted). */
    fun encodeAttr(value: String): String =
        value.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;")
}

sealed class ParseResult {
    data class Ok(val doc: XmlDocument) : ParseResult()
    data class Error(val message: String, val line: Int, val column: Int) : ParseResult()
}

object XmlParser {
    private class Fail(val msg: String, val pos: Int) : Exception()

    fun parse(text: String): ParseResult {
        val p = P(text)
        return try {
            ParseResult.Ok(p.document())
        } catch (f: Fail) {
            val (line, col) = lineCol(text, f.pos)
            ParseResult.Error(f.msg, line, col)
        }
    }

    fun lineCol(text: String, pos: Int): Pair<Int, Int> {
        val p = pos.coerceIn(0, text.length)
        var line = 1
        var last = -1
        for (i in 0 until p) if (text[i] == '\n') { line++; last = i }
        return line to (p - last)
    }

    private class P(val s: String) {
        var i = 0

        fun fail(msg: String, at: Int = i): Nothing = throw Fail(msg, at)

        fun skipWs() { while (i < s.length && s[i].isWhitespace()) i++ }

        fun document(): XmlDocument {
            if (s.startsWith("﻿")) i = 1
            skipWs()
            var decl: String? = null
            if (s.startsWith("<?xml", i) && (i + 5 >= s.length || !s[i + 5].isLetterOrDigit())) {
                val end = s.indexOf("?>", i)
                if (end < 0) fail("Unterminated XML declaration")
                decl = s.substring(i, end + 2); i = end + 2
            }
            val prolog = mutableListOf<XmlNode>()
            while (true) {
                skipWs()
                when {
                    s.startsWith("<!--", i) -> prolog += comment()
                    s.startsWith("<?", i) -> prolog += other("?>")
                    s.startsWith("<!", i) -> prolog += doctype()
                    else -> break
                }
            }
            if (i >= s.length) fail("The document is empty: no root element")
            if (s[i] != '<') fail("Expected a root element starting with '<'")
            val root = element(0)
            val epilog = mutableListOf<XmlNode>()
            while (true) {
                skipWs()
                if (i >= s.length) break
                when {
                    s.startsWith("<!--", i) -> epilog += comment()
                    s.startsWith("<?", i) -> epilog += other("?>")
                    else -> fail("Unexpected content after the root element")
                }
            }
            return XmlDocument(decl, prolog, root, epilog)
        }

        fun comment(): XmlComment {
            val end = s.indexOf("-->", i + 4)
            if (end < 0) fail("Unterminated comment")
            val c = XmlComment(s.substring(i + 4, end)); i = end + 3
            return c
        }

        fun other(close: String): XmlOther {
            val end = s.indexOf(close, i)
            if (end < 0) fail("Unterminated processing instruction")
            val o = XmlOther(s.substring(i, end + close.length)); i = end + close.length
            return o
        }

        fun doctype(): XmlOther {
            val end = s.indexOf('>', i)
            if (end < 0) fail("Unterminated declaration")
            val o = XmlOther(s.substring(i, end + 1)); i = end + 1
            return o
        }

        fun isNameChar(c: Char) = c.isLetterOrDigit() || c == '_' || c == ':' || c == '.' || c == '-'

        fun name(): String {
            val st = i
            if (i >= s.length || !(s[i].isLetter() || s[i] == '_' || s[i] == ':')) fail("Expected a name")
            while (i < s.length && isNameChar(s[i])) i++
            return s.substring(st, i)
        }

        fun element(depth: Int): XmlElement {
            if (depth > 200) fail("Elements are nested too deeply")
            val tagStart = i
            i++ // '<'
            val el = XmlElement(name())
            while (true) {
                skipWs()
                if (i >= s.length) fail("Unclosed tag <${el.name}>", tagStart)
                if (s.startsWith("/>", i)) { i += 2; return el }
                if (s[i] == '>') { i++; break }
                val attrPos = i
                val an = name()
                skipWs()
                if (i >= s.length || s[i] != '=') fail("Attribute \"$an\" is missing '='")
                i++
                skipWs()
                if (i >= s.length || (s[i] != '"' && s[i] != '\'')) fail("Attribute \"$an\" value must be quoted")
                val q = s[i]
                val close = s.indexOf(q, i + 1)
                if (close < 0) fail("Unterminated value for attribute \"$an\"")
                val value = s.substring(i + 1, close)
                if (value.contains('<')) fail("'<' is not allowed in attribute values (\"$an\")", i + 1 + value.indexOf('<'))
                if (el.attributes.any { it.name == an }) fail("Duplicate attribute \"$an\"", attrPos)
                el.attributes += XmlAttribute(an, value, q)
                i = close + 1
            }
            var blankText: String? = null
            while (true) {
                if (i >= s.length) fail("Unclosed tag <${el.name}>", tagStart)
                if (s.startsWith("</", i)) {
                    val closePos = i
                    i += 2
                    val cn = name()
                    skipWs()
                    if (i >= s.length || s[i] != '>') fail("Malformed closing tag </$cn")
                    i++
                    if (cn != el.name) fail("Mismatched closing tag </$cn>, expected </${el.name}>", closePos)
                    if (el.children.isEmpty() && blankText != null) el.children += XmlText(blankText)
                    return el
                }
                when {
                    s.startsWith("<!--", i) -> el.children += comment()
                    s.startsWith("<![CDATA[", i) -> {
                        val end = s.indexOf("]]>", i)
                        if (end < 0) fail("Unterminated CDATA section")
                        el.children += XmlCData(s.substring(i + 9, end)); i = end + 3
                    }
                    s.startsWith("<?", i) -> el.children += other("?>")
                    s.startsWith("<!", i) -> el.children += doctype()
                    s[i] == '<' -> el.children += element(depth + 1)
                    else -> {
                        val end = s.indexOf('<', i).let { if (it < 0) s.length else it }
                        val raw = s.substring(i, end)
                        if (raw.isBlank()) blankText = raw else el.children += XmlText(raw)
                        i = end
                    }
                }
            }
        }
    }
}

object XmlSerializer {
    const val INDENT = "    "

    fun serialize(doc: XmlDocument): String {
        val sb = StringBuilder()
        doc.declaration?.let { sb.append(it).append('\n') }
        doc.prolog.forEach { writeMisc(it, 0, sb) }
        element(doc.root, 0, sb)
        doc.epilog.forEach { writeMisc(it, 0, sb) }
        return sb.toString()
    }

    private fun writeMisc(n: XmlNode, level: Int, sb: StringBuilder) {
        val pad = INDENT.repeat(level)
        when (n) {
            is XmlComment -> sb.append(pad).append("<!--").append(n.text).append("-->\n")
            is XmlOther -> sb.append(pad).append(n.raw).append('\n')
            is XmlCData -> sb.append(pad).append("<![CDATA[").append(n.text).append("]]>\n")
            is XmlText -> if (n.raw.isNotBlank()) sb.append(pad).append(n.raw.trim()).append('\n')
            is XmlElement -> element(n, level, sb)
        }
    }

    private fun element(el: XmlElement, level: Int, sb: StringBuilder) {
        val pad = INDENT.repeat(level)
        sb.append(pad).append('<').append(el.name)
        el.attributes.forEachIndexed { idx, a ->
            if (idx == 0) sb.append(' ') else sb.append('\n').append(pad).append(INDENT)
            sb.append(a.name).append('=').append(a.quote).append(a.value).append(a.quote)
        }
        if (el.children.isEmpty()) {
            sb.append(if (el.attributes.isEmpty()) " />" else " />").append('\n')
            return
        }
        val only = el.children.singleOrNull()
        if (only is XmlText || only is XmlCData) {
            sb.append('>')
            if (only is XmlText) sb.append(only.raw) else sb.append("<![CDATA[").append((only as XmlCData).text).append("]]>")
            sb.append("</").append(el.name).append(">\n")
            return
        }
        sb.append(">\n")
        el.children.forEach { writeMisc(it, level + 1, sb) }
        sb.append(pad).append("</").append(el.name).append(">\n")
    }
}
