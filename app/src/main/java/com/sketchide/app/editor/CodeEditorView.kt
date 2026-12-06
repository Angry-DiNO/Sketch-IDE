package com.sketchide.app.editor

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.Spannable
import android.text.TextWatcher
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import com.google.android.material.button.MaterialButton
import com.sketchide.app.R
import com.sketchide.app.core.EditorPrefs
import com.sketchide.app.databinding.ViewCodeEditorBinding
import com.sketchide.app.designer.ParseResult
import com.sketchide.app.designer.XmlParser
import com.sketchide.app.designer.XmlSerializer
import com.sketchide.app.util.Background
import com.sketchide.app.util.dp
import com.sketchide.app.util.themeColor

/**
 * Code editor: line-number gutter, syntax highlighting, auto indentation, bracket matching,
 * search/replace, undo/redo, diagnostics. Text lives in an [EditorEditText]; the bound
 * [EditorBuffer] owns the undo history and saved-state tracking.
 */
class CodeEditorView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : LinearLayout(context, attrs), EditorSurface {

    private class SyntaxSpan(color: Int) : ForegroundColorSpan(color)
    private class BracketSpan(color: Int) : BackgroundColorSpan(color)
    private class MatchSpan(color: Int) : BackgroundColorSpan(color)

    override var listener: EditorListener? = null

    private val b = ViewCodeEditorBinding.inflate(LayoutInflater.from(context), this)
    private val handler = Handler(Looper.getMainLooper())
    private val search = SearchController()

    private var buffer: EditorBuffer? = null
    private var applying = false
    private var pendingRemoved = ""
    private var highlightVersion = 0
    private var tokens: List<Token> = emptyList()
    private var tokensVersion = -1
    private var dark = false
    private var currentMatch: Match? = null

    private val highlightRunnable = Runnable { runHighlight() }

    init {
        orientation = VERTICAL
        b.gutter.attach(b.editor)
        buildSymbolBar()
        b.editor.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {
                pendingRemoved = if (!applying && count > 0) s.subSequence(start, start + count).toString() else ""
            }

            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
                if (applying) return
                val inserted = s.subSequence(start, start + count).toString()
                buffer?.undo?.record(Edit(start, pendingRemoved, inserted))
            }

            override fun afterTextChanged(s: Editable) {
                if (applying) return
                scheduleHighlight()
                if (b.searchBar.visibility == View.VISIBLE) refreshSearch(select = false)
                listener?.onChanged()
            }
        })
        b.editor.onSelectionMoved = { offset ->
            reportCursor(offset)
            highlightBrackets(offset)
            b.gutter.invalidate()
            keepCaretVisible(offset)
        }
        b.editorScroll.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            b.editor.minHeight = bottom - top
        }
        wireSearch()
        applyPrefs()
    }

    /** Scrolls sideways just enough to keep the caret on screen (the system only does this while typing). */
    private fun keepCaretVisible(offset: Int) {
        val layout = b.editor.layout ?: return
        val hs = b.hScroll
        if (hs.width == 0 || offset !in 0..b.editor.length()) return
        val x = (layout.getPrimaryHorizontal(offset) + b.editor.totalPaddingLeft).toInt()
        val margin = (24 * resources.displayMetrics.density).toInt()
        when {
            x < hs.scrollX + margin -> hs.smoothScrollTo((x - margin).coerceAtLeast(0), 0)
            x > hs.scrollX + hs.width - margin -> hs.smoothScrollTo(x - hs.width + margin, 0)
        }
    }

    // ------------------------------------------------------------------ binding

    override fun bind(buffer: EditorBuffer) {
        unbind()
        this.buffer = buffer
        applying = true
        b.editor.setText(buffer.text(), android.widget.TextView.BufferType.EDITABLE)
        applying = false
        buffer.live = b.editor.text
        b.editor.isEnabled = true
        b.editor.isCursorVisible = !buffer.readOnly
        b.editor.showSoftInputOnFocus = !buffer.readOnly
        b.editor.setSelection(buffer.cursor.coerceIn(0, b.editor.length()))
        applyPrefs()
        b.editorScroll.post { b.editorScroll.scrollTo(0, buffer.scrollY) }
        runHighlight()
        reportCursor(b.editor.selectionStart)
        if (buffer.readOnly) listener?.onNotice("This file is read-only.")
    }

    override fun unbind() {
        handler.removeCallbacks(highlightRunnable)
        highlightVersion++
        buffer?.let {
            it.cursor = b.editor.selectionStart.coerceAtLeast(0)
            it.scrollY = b.editorScroll.scrollY
            it.detach()
        }
        buffer = null
    }

    // ------------------------------------------------------------------ prefs / theme

    override fun applyPrefs() {
        val pref = EditorPrefs.syntaxTheme(context)
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        dark = when (pref) {
            EditorPrefs.THEME_DARK -> true
            EditorPrefs.THEME_LIGHT -> false
            else -> night
        }
        val auto = pref == EditorPrefs.THEME_AUTO
        b.editor.textSize = EditorPrefs.fontSize(context).toFloat()
        b.editor.tabSize = EditorPrefs.tabSize(context)
        val plain = if (auto) context.themeColor(com.google.android.material.R.attr.colorOnSurface) else SyntaxTheme.text(dark)
        b.editor.setTextColor(plain)
        b.editor.currentLineColor = if (dark) 0x22FFFFFF else 0x14000000
        val bg = if (auto) Color.TRANSPARENT else SyntaxTheme.background(dark)
        b.editorScroll.setBackgroundColor(bg)
        val gutterColor = if (auto) context.themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant) else SyntaxTheme.gutterText(dark)
        b.gutter.normalColor = (gutterColor and 0x00FFFFFF) or (0x99 shl 24)
        b.gutter.currentColor = plain
        b.gutter.refreshStyle()
        if (buffer != null) runHighlight()
    }

    // ------------------------------------------------------------------ highlighting

    private fun scheduleHighlight() {
        handler.removeCallbacks(highlightRunnable)
        handler.postDelayed(highlightRunnable, 180)
    }

    private fun runHighlight() {
        val buf = buffer ?: return
        val editable = b.editor.text ?: return
        val version = ++highlightVersion
        val lang = buf.language
        if (editable.length > EditorBuffer.HIGHLIGHT_LIMIT) {
            clearSpans(editable)
            tokens = emptyList()
            b.gutter.errorLines = emptySet()
            listener?.onDiagnostics(emptyList())
            listener?.onNotice("Large file: syntax highlighting and problem checks are off.")
            return
        }
        val snapshot = editable.toString()
        Background.run({
            val toks = SyntaxHighlighter.tokenize(snapshot, lang)
            val diags = DiagnosticsEngine.analyze(snapshot, lang) { text ->
                (XmlParser.parse(text) as? ParseResult.Error)?.let { Diagnostic(it.line, it.column, Severity.ERROR, it.message) }
            }
            toks to diags
        }) { result ->
            val r = result.getOrNull() ?: return@run
            if (version != highlightVersion || buffer !== buf) return@run
            val ed = b.editor.text ?: return@run
            if (ed.length != snapshot.length) return@run
            clearSpans(ed)
            for (t in r.first) {
                if (t.end <= ed.length) {
                    ed.setSpan(SyntaxSpan(SyntaxTheme.color(t.type, dark)), t.start, t.end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            tokens = r.first
            tokensVersion = version
            b.gutter.errorLines = r.second.filter { it.severity == Severity.ERROR }.map { it.line }.toSet()
            listener?.onDiagnostics(r.second)
            highlightBrackets(b.editor.selectionStart)
        }
    }

    private fun clearSpans(ed: Editable) {
        for (s in ed.getSpans(0, ed.length, SyntaxSpan::class.java)) ed.removeSpan(s)
    }

    private fun highlightBrackets(offset: Int) {
        val ed = b.editor.text ?: return
        for (s in ed.getSpans(0, ed.length, BracketSpan::class.java)) ed.removeSpan(s)
        if (ed.length > 100_000 || offset < 0) return
        val pair = BracketMatcher.find(ed.toString(), offset, if (tokensVersion == highlightVersion) tokens else emptyList()) ?: return
        val color = if (dark) 0x66FFD54F else 0x66FFB300
        for (p in listOf(pair.first, pair.second)) {
            ed.setSpan(BracketSpan(color), p, p + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun reportCursor(offset: Int) {
        val text = b.editor.text ?: return
        val o = offset.coerceIn(0, text.length)
        var line = 1
        var lineStart = 0
        for (i in 0 until o) if (text[i] == '\n') { line++; lineStart = i + 1 }
        listener?.onCursor(line, o - lineStart + 1)
    }

    // ------------------------------------------------------------------ editing API

    override fun undo() {
        val e = buffer?.undo?.undo() ?: return
        applyEditProgrammatically { it.replace(e.start, e.start + e.inserted.length, e.removed) }
        b.editor.setSelection((e.start + e.removed.length).coerceIn(0, b.editor.length()))
    }

    override fun redo() {
        val e = buffer?.undo?.redo() ?: return
        applyEditProgrammatically { it.replace(e.start, e.start + e.removed.length, e.inserted) }
        b.editor.setSelection((e.start + e.inserted.length).coerceIn(0, b.editor.length()))
    }

    private fun applyEditProgrammatically(block: (Editable) -> Unit) {
        val ed = b.editor.text ?: return
        applying = true
        block(ed)
        applying = false
        scheduleHighlight()
        if (b.searchBar.visibility == View.VISIBLE) refreshSearch(select = false)
        listener?.onChanged()
    }

    override val canUndo: Boolean get() = buffer?.undo?.canUndo == true
    override val canRedo: Boolean get() = buffer?.undo?.canRedo == true

    /** Replaces the whole text with [newText] as one undoable edit (used by the designer). */
    fun setTextAsEdit(newText: String) {
        val ed = b.editor.text ?: return
        val edit = Edit.diff(ed.toString(), newText) ?: return
        ed.replace(edit.start, edit.start + edit.removed.length, edit.inserted)
    }

    fun currentText(): String = b.editor.text?.toString().orEmpty()

    override fun selectAll() {
        b.editor.requestFocus()
        b.editor.selectAll()
    }

    override fun goToLine(line: Int, column: Int) {
        val text = currentText()
        var offset = 0
        var cur = 1
        while (cur < line && offset < text.length) {
            val nl = text.indexOf('\n', offset)
            if (nl < 0) { offset = text.length; break }
            offset = nl + 1; cur++
        }
        offset = (offset + column - 1).coerceIn(0, text.length)
        b.editor.requestFocus()
        b.editor.setSelection(offset)
        reveal(offset)
    }

    private fun reveal(offset: Int) {
        b.editor.post {
            val l = b.editor.layout ?: return@post
            val line = l.getLineForOffset(offset.coerceIn(0, b.editor.length()))
            val y = l.getLineTop(line) + b.editor.totalPaddingTop
            b.editorScroll.smoothScrollTo(0, (y - b.editorScroll.height / 3).coerceAtLeast(0))
            val x = l.getPrimaryHorizontal(offset.coerceIn(0, b.editor.length())).toInt()
            val hs = b.hScroll
            if (x < hs.scrollX || x > hs.scrollX + hs.width - 60) hs.smoothScrollTo((x - hs.width / 2).coerceAtLeast(0), 0)
        }
    }

    override fun formatDocument(): String? {
        val buf = buffer ?: return "No file is open."
        if (buf.readOnly) return "This file is read-only."
        if (buf.language != Language.XML) return "Formatting is only available for XML files."
        return when (val r = XmlParser.parse(currentText())) {
            is ParseResult.Error -> "Cannot format: line ${r.line}, column ${r.column}: ${r.message}"
            is ParseResult.Ok -> { setTextAsEdit(XmlSerializer.serialize(r.doc)); null }
        }
    }

    // ------------------------------------------------------------------ symbol bar

    private fun buildSymbolBar() {
        val keys = listOf("TAB", "{", "}", "(", ")", "[", "]", ";", "\"", "'", "<", ">", "/", "=", ":", ".", ",", "_", "!", "&", "|", "+", "-", "*")
        for (k in keys) {
            val btn = MaterialButton(context, null, com.google.android.material.R.attr.borderlessButtonStyle)
            btn.text = if (k == "TAB") "⇥" else k
            btn.minWidth = 0
            btn.minimumWidth = dp(40)
            btn.insetTop = 0; btn.insetBottom = 0
            btn.contentDescription = if (k == "TAB") "Insert tab" else "Insert $k"
            btn.setOnClickListener {
                if (k == "TAB") b.editor.insertTab() else b.editor.insertText(k)
            }
            b.symbolRow.addView(btn, LayoutParams(LayoutParams.WRAP_CONTENT, dp(44)))
        }
    }

    // ------------------------------------------------------------------ search / replace

    override fun showSearch(show: Boolean) {
        b.searchBar.visibility = if (show) View.VISIBLE else View.GONE
        if (show) {
            b.editor.text?.let { ed ->
                val a = b.editor.selectionStart; val z = b.editor.selectionEnd
                if (a in 0 until z && z - a < 100 && !ed.subSequence(a, z).contains('\n')) {
                    b.findInput.setText(ed.subSequence(a, z))
                }
            }
            b.findInput.requestFocus()
            b.findInput.setSelection(b.findInput.length())
            refreshSearch(select = false)
        } else {
            clearMatchSpans()
            b.editor.requestFocus()
        }
    }

    override fun isSearchVisible() = b.searchBar.visibility == View.VISIBLE

    private fun wireSearch() {
        b.findInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, bf: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                search.query = s?.toString().orEmpty()
                refreshSearch(select = true)
            }
        })
        b.findInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) { step(forward = true); true } else false
        }
        b.findNext.setOnClickListener { step(true) }
        b.findPrev.setOnClickListener { step(false) }
        b.findClose.setOnClickListener { showSearch(false) }
        b.optCase.setOnCheckedChangeListener { _, c -> search.caseSensitive = c; refreshSearch(true) }
        b.optWord.setOnCheckedChangeListener { _, c -> search.wholeWord = c; refreshSearch(true) }
        b.optRegex.setOnCheckedChangeListener { _, c -> search.useRegex = c; refreshSearch(true) }
        b.replaceOne.setOnClickListener { replaceCurrent() }
        b.replaceAll.setOnClickListener { replaceEverything() }
    }

    private fun clearMatchSpans() {
        val ed = b.editor.text ?: return
        for (s in ed.getSpans(0, ed.length, MatchSpan::class.java)) ed.removeSpan(s)
    }

    private fun refreshSearch(select: Boolean) {
        val ed = b.editor.text ?: return
        clearMatchSpans()
        val text = ed.toString()
        val matches = search.findAll(text)
        val color = if (dark) 0x55FFEB3B else 0x66FFEB3B
        for (m in matches.take(800)) ed.setSpan(MatchSpan(color), m.start, m.end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (select && matches.isNotEmpty()) {
            val m = search.next(text, b.editor.selectionStart.coerceAtLeast(0))!!
            selectMatch(m)
        } else if (matches.isEmpty()) currentMatch = null
        b.matchCount.text = when {
            search.error != null -> "invalid"
            search.query.isEmpty() -> ""
            matches.isEmpty() -> "0"
            else -> {
                val idx = currentMatch?.let { cm -> matches.indexOfFirst { it.start == cm.start } } ?: -1
                if (idx >= 0) "${idx + 1}/${matches.size}" else "${matches.size}"
            }
        }
        listener?.onSearchResults(matches.take(200).map { m ->
            val lineStart = text.lastIndexOf('\n', m.start - 1) + 1
            val lineEnd = text.indexOf('\n', m.start).let { if (it < 0) text.length else it }
            val line = text.substring(0, m.start).count { it == '\n' } + 1
            PanelItem("$line: ${text.substring(lineStart, lineEnd).trim().take(120)}", line, m.start - lineStart + 1)
        })
    }

    private fun selectMatch(m: Match) {
        currentMatch = m
        b.editor.setSelection(m.start, m.end)
        reveal(m.start)
    }

    private fun step(forward: Boolean) {
        val text = currentText()
        val from = b.editor.selectionEnd.coerceAtLeast(0)
        val m = if (forward) search.next(text, if (currentMatch != null) from else b.editor.selectionStart.coerceAtLeast(0))
        else search.previous(text, b.editor.selectionStart.coerceAtLeast(0))
        if (m != null) { selectMatch(m); refreshCountOnly() }
    }

    private fun refreshCountOnly() {
        val matches = search.findAll(currentText())
        val idx = currentMatch?.let { cm -> matches.indexOfFirst { it.start == cm.start } } ?: -1
        b.matchCount.text = if (idx >= 0) "${idx + 1}/${matches.size}" else "${matches.size}"
    }

    private fun replaceCurrent() {
        if (buffer?.readOnly == true) { listener?.onNotice("This file is read-only."); return }
        val text = currentText()
        val a = b.editor.selectionStart; val z = b.editor.selectionEnd
        val sel = search.findAll(text).firstOrNull { it.start == a && it.end == z }
        if (sel == null) { step(true); return }
        val e = search.replaceEdit(text, sel, b.replaceInput.text.toString())
        b.editor.text?.replace(e.start, e.start + e.removed.length, e.inserted)
        step(true)
    }

    private fun replaceEverything() {
        if (buffer?.readOnly == true) { listener?.onNotice("This file is read-only."); return }
        val text = currentText()
        val (out, n) = search.replaceAll(text, b.replaceInput.text.toString())
        if (n == 0) { listener?.onNotice("Nothing to replace."); return }
        setTextAsEdit(out)
        listener?.onNotice("Replaced $n occurrence${if (n == 1) "" else "s"}.")
    }
}
