package com.sketchide.app.editor

import java.io.File

/** One row in the bottom panel (problem, output or search result). */
data class PanelItem(val text: String, val line: Int = 0, val column: Int = 1, val file: File? = null)

interface EditorListener {
    fun onChanged()
    fun onCursor(line: Int, column: Int)
    fun onDiagnostics(list: List<Diagnostic>)
    fun onSearchResults(items: List<PanelItem>)
    fun onNotice(message: String)
}

/** What the editor screen needs from either the plain code editor or the XML designer. */
interface EditorSurface {
    var listener: EditorListener?
    fun bind(buffer: EditorBuffer)
    fun unbind()
    fun undo()
    fun redo()
    val canUndo: Boolean
    val canRedo: Boolean
    fun selectAll()
    fun goToLine(line: Int, column: Int = 1)
    fun showSearch(show: Boolean)
    fun isSearchVisible(): Boolean
    /** Formats the document when supported; returns an error message or null. */
    fun formatDocument(): String?
    fun applyPrefs()
}
