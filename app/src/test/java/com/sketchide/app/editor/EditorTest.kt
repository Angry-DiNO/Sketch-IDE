package com.sketchide.app.editor

import com.sketchide.app.designer.ParseResult
import com.sketchide.app.designer.XmlParser
import com.sketchide.app.util.Op
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class EditorTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun file(name: String, text: String): File = File(tmp.root, name).apply { writeText(text) }
    private fun buffer(name: String, text: String) = (EditorBuffer.open(file(name, text)) as Op.Ok).value

    // ---- loading / saving / dirty ----
    @Test fun loadsFileText() {
        val b = buffer("A.java", "class A {}\n")
        assertEquals("class A {}\n", b.text())
        assertEquals(Language.JAVA, b.language)
        assertFalse(b.isDirty())
    }

    @Test fun tracksUnsavedStateThroughLiveText() {
        val b = buffer("A.java", "abc")
        val live = StringBuilder("abc")
        b.live = live
        assertFalse(b.isDirty())
        live.append("d")
        assertTrue(b.isDirty())
        live.setLength(3)
        assertFalse(b.isDirty()) // back to the saved text
        live.append("x")
        b.detach()
        assertEquals("abcx", b.text())
        assertTrue(b.isDirty())
    }

    @Test fun savesAndClearsDirtyFlag() {
        val f = file("A.txt", "one")
        val b = (EditorBuffer.open(f) as Op.Ok).value
        b.live = StringBuilder("two")
        assertTrue(b.isDirty())
        assertTrue(b.save() is Op.Ok)
        assertEquals("two", f.readText())
        assertFalse(b.isDirty())
    }

    @Test fun preservesCrlfLineEndings() {
        val f = file("W.txt", "a\r\nb\r\n")
        val b = (EditorBuffer.open(f) as Op.Ok).value
        assertTrue(b.crlf)
        assertEquals("a\nb\n", b.text())
        b.live = StringBuilder("a\nb\nc\n")
        b.save()
        assertEquals("a\r\nb\r\nc\r\n", f.readText())
    }

    @Test fun detectsExternalChangeBeforeSaving() {
        val f = file("C.txt", "x")
        val b = (EditorBuffer.open(f) as Op.Ok).value
        f.writeText("changed elsewhere")
        f.setLastModified(f.lastModified() + 5000)
        b.live = StringBuilder("mine")
        val r = b.save()
        assertEquals(EditorBuffer.CONFLICT, (r as Op.Err).message)
        assertEquals("changed elsewhere", f.readText())
        assertTrue(b.save(force = true) is Op.Ok)
        assertEquals("mine", f.readText())
    }

    @Test fun refusesBinaryInvalidUtf8AndHugeFiles() {
        val bin = File(tmp.root, "b.bin").apply { writeBytes(byteArrayOf(1, 0, 2)) }
        assertTrue(EditorBuffer.open(bin) is Op.Err)
        val bad = File(tmp.root, "bad.txt").apply { writeBytes(byteArrayOf(0xC3.toByte(), 0x28)) }
        assertTrue(EditorBuffer.open(bad) is Op.Err)
        val big = File(tmp.root, "big.txt").apply { writeBytes(ByteArray(EditorBuffer.MAX_BYTES + 1) { 'a'.code.toByte() }) }
        assertTrue(EditorBuffer.open(big) is Op.Err)
        assertTrue(EditorBuffer.open(File(tmp.root, "missing.txt")) is Op.Err)
    }

    @Test fun reloadDiscardsEdits() {
        val f = file("R.txt", "disk")
        val b = (EditorBuffer.open(f) as Op.Ok).value
        b.live = StringBuilder("edited")
        assertTrue(b.reload() is Op.Ok)
        assertEquals("disk", b.text())
        assertFalse(b.isDirty())
    }

    // ---- undo / redo ----
    private fun type(u: UndoManager, sb: StringBuilder, pos: Int, s: String) {
        val e = Edit(pos, "", s); e.applyForward(sb); u.record(e)
    }

    @Test fun undoRedoRestoresText() {
        val u = UndoManager(); val sb = StringBuilder()
        type(u, sb, 0, "a"); type(u, sb, 1, "b"); type(u, sb, 2, "c")
        assertEquals("abc", sb.toString())
        u.undo()!!.applyReverse(sb) // typing merged into one step
        assertEquals("", sb.toString())
        assertFalse(u.canUndo); assertTrue(u.canRedo)
        u.redo()!!.applyForward(sb)
        assertEquals("abc", sb.toString())
    }

    @Test fun newEditClearsRedoAndWordsSplitUndoSteps() {
        val u = UndoManager(); val sb = StringBuilder()
        type(u, sb, 0, "ab"); type(u, sb, 2, " "); type(u, sb, 3, "cd")
        u.undo()!!.applyReverse(sb)
        assertEquals("ab ", sb.toString())
        type(u, sb, 3, "X")
        assertFalse(u.canRedo)
    }

    @Test fun backspaceMergesAndUndoes() {
        val u = UndoManager(); val sb = StringBuilder("abc")
        for (pos in listOf(2, 1)) { val e = Edit(pos, sb.substring(pos, pos + 1), ""); e.applyForward(sb); u.record(e) }
        assertEquals("a", sb.toString())
        u.undo()!!.applyReverse(sb)
        assertEquals("abc", sb.toString())
    }

    @Test fun diffFindsMinimalEdit() {
        val e = Edit.diff("hello world", "hello brave world")!!
        assertEquals(Edit(6, "", "brave "), e)
        val sb = StringBuilder("hello world"); e.applyForward(sb)
        assertEquals("hello brave world", sb.toString())
        assertNull(Edit.diff("same", "same"))
    }

    // ---- syntax highlighting ----
    private fun kinds(text: String, lang: Language) =
        SyntaxHighlighter.tokenize(text, lang).map { text.substring(it.start, it.end) to it.type }

    @Test fun highlightsJava() {
        val src = "@Override\npublic void run() { String s = \"hi\"; int n = 42; // c\n}"
        val k = kinds(src, Language.JAVA)
        assertTrue("@Override" to TokenType.ANNOTATION in k)
        assertTrue("public" to TokenType.KEYWORD in k)
        assertTrue("run" to TokenType.FUNCTION in k)
        assertTrue("String" to TokenType.TYPE in k)
        assertTrue("\"hi\"" to TokenType.STRING in k)
        assertTrue("42" to TokenType.NUMBER in k)
        assertTrue("// c" to TokenType.COMMENT in k)
    }

    @Test fun highlightsKotlin() {
        val k = kinds("import a.b\nclass Foo { fun bar() = \"\"\"x\ny\"\"\" /* k */ }", Language.KOTLIN)
        assertTrue("import" to TokenType.KEYWORD in k)
        assertTrue("class" to TokenType.KEYWORD in k)
        assertTrue("Foo" to TokenType.TYPE in k)
        assertTrue("fun" to TokenType.KEYWORD in k)
        assertTrue("bar" to TokenType.FUNCTION in k)
        assertTrue("\"\"\"x\ny\"\"\"" to TokenType.STRING in k)
        assertTrue("/* k */" to TokenType.COMMENT in k)
    }

    @Test fun keywordsInsideStringsAndCommentsAreNotKeywords() {
        val k = kinds("// class\nString s = \"public\";", Language.JAVA)
        assertFalse(k.any { it.second == TokenType.KEYWORD })
    }

    @Test fun highlightsXml() {
        val src = "<?xml version=\"1.0\"?>\n<!-- c -->\n<Button android:text=\"Hi\" />"
        val k = kinds(src, Language.XML)
        assertTrue(k.any { it.second == TokenType.COMMENT && it.first == "<!-- c -->" })
        assertTrue("<Button" to TokenType.TAG in k)
        assertTrue("android:text" to TokenType.ATTRIBUTE in k)
        assertTrue("\"Hi\"" to TokenType.ATTR_VALUE in k)
        assertTrue("/>" to TokenType.TAG in k)
    }

    @Test fun tokensAreOrderedAndNonOverlapping() {
        val src = "class A { String s = \"x\" + 'c'; /* z */ int y = 0x1F; }"
        val t = SyntaxHighlighter.tokenize(src, Language.JAVA)
        for (i in 1 until t.size) assertTrue(t[i].start >= t[i - 1].end)
    }

    @Test fun malformedInputDoesNotCrash() {
        SyntaxHighlighter.tokenize("\"unterminated\n/* open", Language.JAVA)
        SyntaxHighlighter.tokenize("<a b=\"x", Language.XML)
        SyntaxHighlighter.tokenize("<", Language.XML)
    }

    // ---- search ----
    @Test fun findsAndNavigatesMatches() {
        val s = SearchController().apply { query = "ab" }
        val text = "ab cd AB ab"
        assertEquals(3, s.findAll(text).size)
        assertEquals(Match(3 + 3, 3 + 5), s.next(text, 4))
        assertEquals(Match(0, 2), s.next(text, 100)) // wraps
        assertEquals(Match(9, 11), s.previous(text, 0)) // wraps
        s.caseSensitive = true
        assertEquals(2, s.findAll(text).size)
    }

    @Test fun wholeWordAndRegexSearch() {
        val s = SearchController().apply { query = "cat"; wholeWord = true }
        assertEquals(1, s.findAll("cat concat cat.").size - 1)
        val r = SearchController().apply { query = "a.c"; useRegex = true }
        assertEquals(2, r.findAll("abc a-c axc".substring(0, 7)).size)
        val bad = SearchController().apply { query = "(["; useRegex = true }
        assertTrue(bad.findAll("x").isEmpty())
        assertNotNull(bad.error)
    }

    @Test fun replacesOneAndAll() {
        val s = SearchController().apply { query = "foo" }
        val text = "foo bar foo"
        val (out, n) = s.replaceAll(text, "X")
        assertEquals("X bar X", out); assertEquals(2, n)
        val e = s.replaceEdit(text, Match(0, 3), "Z")
        val sb = StringBuilder(text); e.applyForward(sb)
        assertEquals("Z bar foo", sb.toString())
    }

    // ---- brackets, indentation, diagnostics ----
    @Test fun matchesBrackets() {
        val t = "f(a[1], {b})"
        assertEquals(1 to 11, BracketMatcher.find(t, 2))
        assertEquals(11 to 1, BracketMatcher.find(t, 12))
        assertNull(BracketMatcher.find("abc", 1))
        val src = "x(\")\")"
        val toks = SyntaxHighlighter.tokenize(src, Language.JAVA)
        assertEquals(1 to 5, BracketMatcher.find(src, 2, toks))
    }

    @Test fun autoIndentKeepsAndAddsIndent() {
        assertEquals(AutoIndent.Enter("\n    ", 5), AutoIndent.onEnter("    int a;", 10, 4))
        val open = AutoIndent.onEnter("void f() {", 10, 4)
        assertEquals("\n    ", open.insert)
        val between = AutoIndent.onEnter("  if (x) {}", 10, 2)
        assertEquals("\n    \n  ", between.insert)
        assertEquals(5, between.caretOffset)
    }

    private val noXml: (String) -> Diagnostic? = { null }

    @Test fun diagnosticsFindUnbalancedBrackets() {
        val d = DiagnosticsEngine.analyze("class A {\n  void f( {\n}\n", Language.JAVA, noXml)
        assertTrue(d.any { it.message.contains("Unclosed '('") && it.line == 2 })
        assertTrue(d.any { it.message.contains("Unclosed '{'") && it.line == 1 })
        assertTrue(DiagnosticsEngine.analyze("class A { String s = \"}\"; }", Language.JAVA, noXml).isEmpty())
    }

    @Test fun diagnosticsReportXmlErrors() {
        val xmlDiag: (String) -> Diagnostic? = {
            (XmlParser.parse(it) as? ParseResult.Error)?.let { e -> Diagnostic(e.line, e.column, Severity.ERROR, e.message) }
        }
        val d = DiagnosticsEngine.analyze("<a>\n<b></a>", Language.XML, xmlDiag)
        assertEquals(1, d.size)
        assertEquals(2, d[0].line)
        assertTrue(DiagnosticsEngine.analyze("<a/>", Language.XML, xmlDiag).isEmpty())
    }

    @Test fun languageFromFileName() {
        assertEquals(Language.KOTLIN, Language.of(File("a.kts")))
        assertEquals(Language.XML, Language.of(File("a.xml")))
        assertEquals(Language.PLAIN, Language.of(File("a.bin")))
    }
}
