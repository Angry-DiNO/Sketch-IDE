package com.sketchide.app.designer

import com.sketchide.app.util.Op

/** Where the designer's XML text lives (the code editor in the app, a fake in tests). */
interface TextSink {
    fun text(): String
    /** Replaces the whole text as ONE undoable edit. */
    fun replace(newText: String)
}

data class ParseProblem(val message: String, val line: Int, val column: Int) {
    override fun toString() = "Line $line, column $column: $message"
}

/** One row of the component tree. */
data class HierarchyRow(val element: XmlElement, val path: List<Int>, val depth: Int, val hasChildren: Boolean, val collapsed: Boolean)

object HierarchyModel {
    /** Visible rows of the tree; children of [collapsed] paths are skipped. */
    fun rows(root: XmlElement, collapsed: Set<List<Int>>): List<HierarchyRow> {
        val out = ArrayList<HierarchyRow>()
        fun walk(e: XmlElement, path: List<Int>, depth: Int) {
            val kids = e.children.withIndex().filter { it.value is XmlElement }
            val isCollapsed = path in collapsed
            out += HierarchyRow(e, path, depth, kids.isNotEmpty(), isCollapsed)
            if (!isCollapsed) for ((i, c) in kids) walk(c as XmlElement, path + i, depth + 1)
        }
        walk(root, emptyList(), 0)
        return out
    }
}

/**
 * The single model shared by the visual designer, hierarchy, properties panel, preview and the XML
 * editor. The XML text (behind [TextSink]) is the source of truth: every design operation edits the
 * parsed [doc] and writes it back as one undoable edit; every text change is re-parsed. While the
 * text is invalid, [doc] keeps the last valid tree (for the preview) but design edits are refused, so
 * nothing is ever rewritten from a stale tree.
 */
class DesignerDocument(private val sink: TextSink) {
    var doc: XmlDocument? = null; private set
    /** True when the file is empty and [doc] is a placeholder that has not been written yet. */
    var virtual = false; private set
    var problem: ParseProblem? = null; private set
    var lastValidText: String? = null; private set
    /** Increments whenever [doc] changes; views redraw the preview and hierarchy when it moves. */
    var revision = 0; private set
    var selected: List<Int>? = null
    val collapsed = HashSet<List<Int>>()
    var readOnly = false

    val root: XmlElement? get() = doc?.root
    val selectedElement: XmlElement? get() = root?.let { r -> selected?.let { LayoutOps.byPath(r, it) } }

    /** Re-reads the text. Returns true when the text is valid. */
    fun reparse(): Boolean {
        val text = sink.text()
        if (text.isBlank()) {
            doc = LayoutOps.newDocument(); virtual = true; problem = null; lastValidText = null
            selected = null
            revision++
            return true
        }
        return when (val r = XmlParser.parse(text)) {
            is ParseResult.Ok -> {
                doc = r.doc; virtual = false; problem = null; lastValidText = text
                selected = selected?.let { p -> doc?.root?.let { LayoutOps.nearestPath(it, p) } }
                collapsed.removeAll { p -> LayoutOps.byPath(r.doc.root, p) == null }
                revision++
                true
            }
            is ParseResult.Error -> { problem = ParseProblem(r.message, r.line, r.column); false }
        }
    }

    /** Why design edits are not possible right now, or null when they are. */
    fun blocked(): String? = when {
        readOnly -> "This file is read-only."
        problem != null -> "Fix the XML error first (${problem}). The designer never rewrites invalid XML."
        doc == null -> "Nothing to edit."
        else -> null
    }

    /** Puts the last valid text back (one undoable edit). Returns false when there is none. */
    fun recover(): Boolean {
        val good = lastValidText ?: return false
        sink.replace(good)
        return reparse()
    }

    private fun commit() {
        val d = doc ?: return
        sink.replace(XmlSerializer.serialize(d))
        virtual = false
        problem = null
        lastValidText = sink.text()
        revision++
    }

    private inline fun <T> edit(block: (XmlElement) -> Op<T>): Op<T> {
        blocked()?.let { return Op.Err(it) }
        val r = block(root!!)
        if (r is Op.Ok) commit()
        return r
    }

    private fun select(el: XmlElement?) {
        val r = root
        selected = if (r != null && el != null) LayoutOps.pathOf(r, el) else null
    }

    /** The container a new component goes into by default: the selection, its parent, or the root. */
    fun defaultParent(): XmlElement? {
        val r = root ?: return null
        val sel = selectedElement ?: return r
        return when {
            LayoutOps.canContain(sel) == null -> sel
            else -> LayoutOps.parentOf(r, sel) ?: r
        }
    }

    fun add(component: Component, parent: XmlElement? = null, index: Int = -1): Op<XmlElement> {
        var created: XmlElement? = null
        val r = edit { root ->
            val p = parent ?: defaultParent() ?: root
            LayoutOps.insertComponent(root, p, component, index).also { if (it is Op.Ok) created = it.value }
        }
        if (r is Op.Ok) select(created)
        return r
    }

    fun move(el: XmlElement, parent: XmlElement, index: Int): Op<Unit> {
        val r = edit { root -> LayoutOps.move(root, el, parent, index) }
        if (r is Op.Ok) select(el)
        return r
    }

    fun moveBy(el: XmlElement, delta: Int): Op<Unit> = edit { root -> LayoutOps.moveBy(root, el, delta) }

    fun remove(el: XmlElement): Op<Unit> {
        val parent = root?.let { LayoutOps.parentOf(it, el) }
        val r = edit { root -> LayoutOps.remove(root, el) }
        if (r is Op.Ok) select(parent)
        return r
    }

    fun duplicate(el: XmlElement): Op<XmlElement> {
        val r = edit { root -> LayoutOps.duplicate(root, el) }
        if (r is Op.Ok) select(r.value)
        return r
    }

    /** Pastes [source] into the default parent (or [parent]). */
    fun paste(source: XmlElement, parent: XmlElement? = null): Op<XmlElement> {
        val r = edit { root -> LayoutOps.paste(root, parent ?: defaultParent() ?: root, source) }
        if (r is Op.Ok) select(r.value)
        return r
    }

    fun renameId(el: XmlElement, newId: String): Op<Unit> = edit { root -> LayoutOps.renameId(root, el, newId) }

    fun setProperty(el: XmlElement, def: PropertyDef, value: String): Op<Unit> =
        edit { root -> ComponentProperties.apply(root, el, def, value) }

    fun setRawAttribute(el: XmlElement, name: String, value: String?): Op<Unit> =
        edit { root -> ComponentProperties.setRawAttribute(root, el, name, value) }

    fun rows(): List<HierarchyRow> = root?.let { HierarchyModel.rows(it, collapsed) } ?: emptyList()
}
