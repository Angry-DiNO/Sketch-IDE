package com.sketchide.app.designer

import android.content.ClipData
import android.content.Context
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.view.Gravity
import androidx.appcompat.widget.PopupMenu
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.tabs.TabLayout
import com.sketchide.app.R
import com.sketchide.app.databinding.ViewDesignerBinding
import com.sketchide.app.editor.Diagnostic
import com.sketchide.app.editor.EditorBuffer
import com.sketchide.app.editor.EditorListener
import com.sketchide.app.editor.EditorSurface
import com.sketchide.app.editor.PanelItem
import com.sketchide.app.util.Background
import com.sketchide.app.util.Op
import com.sketchide.app.util.dp
import com.sketchide.app.util.themeColor
import java.io.File

/** View state kept per open layout file so tab switches and rotation restore it. */
class DesignerState(
    var mode: DesignerView.Mode = DesignerView.Mode.DESIGN,
    var selected: List<Int>? = null,
    var device: Int = 0,
    var landscape: Boolean = false,
)

/**
 * Visual editor for layout XML. The XML text (shown through [CodeEditorView]) is the single source of
 * truth: design operations change a parsed copy of the document and write it back as one undoable edit.
 * While the XML is invalid, design edits are refused so nothing is ever dropped silently.
 */
class DesignerView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : LinearLayout(context, attrs), EditorSurface, PreviewCanvas.Callbacks {

    enum class Mode { DESIGN, XML, SPLIT }

    private class Device(val label: String, val w: Int, val h: Int)

    private val devices = listOf(
        Device("Phone 360×760", 360, 760), Device("Small phone 320×568", 320, 568),
        Device("Large phone 412×915", 412, 915), Device("Tablet 800×1280", 800, 1280),
    )

    override var listener: EditorListener? = null

    private val b = ViewDesignerBinding.inflate(LayoutInflater.from(context), this)
    private val handler = Handler(Looper.getMainLooper())
    private val reparse = Runnable { parseNow() }
    private var buffer: EditorBuffer? = null
    private var state = DesignerState()
    private var doc: XmlDocument? = null
    private var virtualDoc = false
    private var parseError: String? = null
    private var suppressReparse = false
    private var suppressModeEvents = false
    private var rows: List<Pair<XmlElement, Int>> = emptyList()
    private val hierarchyAdapter = HierarchyAdapter()
    private val basePreviewNote = b.previewNote.text.toString()

    init {
        orientation = VERTICAL
        b.palette.layoutManager = LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false)
        b.palette.adapter = PaletteAdapter()
        b.hierarchyList.layoutManager = LinearLayoutManager(context)
        b.hierarchyList.adapter = hierarchyAdapter
        b.designerTabs.addTab(b.designerTabs.newTab().setText("Hierarchy"))
        b.designerTabs.addTab(b.designerTabs.newTab().setText("Properties"))
        b.designerTabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) = showPanel(tab.position)
            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })
        b.previewCanvas.callbacks = this
        b.props.onApply = { def, value -> applyProperty(def, value) }
        b.modeToggle.addOnButtonCheckedListener { _, id, checked ->
            if (checked && !suppressModeEvents) {
                setMode(when (id) { R.id.mode_xml -> Mode.XML; R.id.mode_split -> Mode.SPLIT; else -> Mode.DESIGN })
            }
        }
        b.deviceButton.setOnClickListener { showDeviceMenu(it) }
        b.actUp.setOnClickListener { act { root, el -> LayoutOps.moveBy(root, el, -1) } }
        b.actDown.setOnClickListener { act { root, el -> LayoutOps.moveBy(root, el, 1) } }
        b.actDuplicate.setOnClickListener {
            act { root, el ->
                when (val r = LayoutOps.duplicate(root, el)) {
                    is Op.Ok -> { selectElement(r.value); Op.Ok(Unit) }
                    is Op.Err -> r
                }
            }
        }
        b.actDelete.setOnClickListener {
            act { root, el ->
                val parent = LayoutOps.parentOf(root, el)
                val r = LayoutOps.remove(root, el)
                if (r is Op.Ok) selectElement(parent)
                r
            }
        }
        b.xmlEditor.listener = object : EditorListener {
            override fun onChanged() {
                if (!suppressReparse) { handler.removeCallbacks(reparse); handler.postDelayed(reparse, 400) }
                listener?.onChanged()
            }
            override fun onCursor(line: Int, column: Int) { listener?.onCursor(line, column) }
            override fun onDiagnostics(list: List<Diagnostic>) { listener?.onDiagnostics(list) }
            override fun onSearchResults(items: List<PanelItem>) { listener?.onSearchResults(items) }
            override fun onNotice(message: String) { listener?.onNotice(message) }
        }
    }

    // ------------------------------------------------------------------ EditorSurface

    override fun bind(buffer: EditorBuffer) {
        unbind()
        this.buffer = buffer
        state = (buffer.viewState as? DesignerState) ?: DesignerState().also { buffer.viewState = it }
        b.xmlEditor.bind(buffer)
        b.previewCanvas.projectResources = ProjectResources.EMPTY
        loadResources(buffer.file)
        applyDevice()
        parseNow()
        applyMode()
        showPanel(if (state.selected != null) 1 else 0)
    }

    override fun unbind() {
        handler.removeCallbacks(reparse)
        b.xmlEditor.unbind()
        buffer = null
        doc = null
    }

    override fun undo() { b.xmlEditor.undo(); parseNow() }
    override fun redo() { b.xmlEditor.redo(); parseNow() }
    override val canUndo: Boolean get() = b.xmlEditor.canUndo
    override val canRedo: Boolean get() = b.xmlEditor.canRedo

    override fun selectAll() { forceTextMode(); b.xmlEditor.selectAll() }
    override fun goToLine(line: Int, column: Int) { forceTextMode(); b.xmlEditor.goToLine(line, column) }

    override fun showSearch(show: Boolean) {
        if (show) forceTextMode()
        b.xmlEditor.showSearch(show)
    }

    override fun isSearchVisible(): Boolean = b.xmlEditor.isSearchVisible()

    override fun formatDocument(): String? {
        parseNow()
        val err = b.xmlEditor.formatDocument()
        parseNow()
        return err
    }

    override fun applyPrefs() { b.xmlEditor.applyPrefs() }

    // ------------------------------------------------------------------ modes / layout

    private fun forceTextMode() { if (state.mode == Mode.DESIGN) setMode(Mode.XML) }

    private fun setMode(mode: Mode) {
        if (state.mode == mode && b.xmlEditor.visibility == (if (mode == Mode.DESIGN) GONE else VISIBLE)) return
        if (mode != Mode.XML) { handler.removeCallbacks(reparse); parseNow() }
        state.mode = mode
        applyMode()
    }

    private fun applyMode() {
        val mode = state.mode
        suppressModeEvents = true
        b.modeToggle.check(when (mode) { Mode.DESIGN -> R.id.mode_design; Mode.XML -> R.id.mode_xml; Mode.SPLIT -> R.id.mode_split })
        suppressModeEvents = false
        val wide = resources.getBoolean(R.bool.is_wide)
        b.body.orientation = if (wide) HORIZONTAL else VERTICAL
        val showPreview = mode != Mode.XML
        val showPanel = mode == Mode.DESIGN
        val showXml = mode != Mode.DESIGN
        b.previewArea.visibility = if (showPreview) VISIBLE else GONE
        b.panelArea.visibility = if (showPanel) VISIBLE else GONE
        b.xmlEditor.visibility = if (showXml) VISIBLE else GONE
        b.palette.visibility = if (showPreview) VISIBLE else GONE
        weight(b.previewArea, if (mode == Mode.XML) 0f else 3f, wide)
        weight(b.panelArea, 2f, wide)
        weight(b.xmlEditor, 2f, wide)
        b.deviceButton.visibility = if (showPreview) VISIBLE else GONE
        refreshPreview()
    }

    private fun weight(v: View, w: Float, wide: Boolean) {
        val lp = v.layoutParams as LinearLayout.LayoutParams
        lp.width = if (wide) 0 else ViewGroup.LayoutParams.MATCH_PARENT
        lp.height = if (wide) ViewGroup.LayoutParams.MATCH_PARENT else 0
        lp.weight = w
        v.layoutParams = lp
    }

    private fun showPanel(position: Int) {
        b.hierarchyList.visibility = if (position == 0) VISIBLE else GONE
        b.propsScroll.visibility = if (position == 1) VISIBLE else GONE
        if (b.designerTabs.selectedTabPosition != position) b.designerTabs.getTabAt(position)?.select()
    }

    private fun showDeviceMenu(anchor: View) {
        val menu = PopupMenu(context, anchor, Gravity.END)
        devices.forEachIndexed { i, d -> menu.menu.add(0, i, i, d.label) }
        menu.menu.add(1, 100, 100, if (state.landscape) "Portrait" else "Landscape")
        menu.setOnMenuItemClickListener {
            if (it.itemId == 100) state.landscape = !state.landscape else state.device = it.itemId
            applyDevice(); true
        }
        menu.show()
    }

    private fun applyDevice() {
        val d = devices[state.device.coerceIn(0, devices.lastIndex)]
        b.previewCanvas.deviceWidthDp = d.w
        b.previewCanvas.deviceHeightDp = d.h
        b.previewCanvas.landscape = state.landscape
        b.deviceButton.text = d.label.substringBefore(' ') + if (state.landscape) " ↻" else ""
        refreshPreview()
    }

    private fun loadResources(file: File) {
        var dir: File? = file.parentFile
        var root: File? = null
        var depth = 0
        while (dir != null && depth < 8) {
            if (File(dir, ".sketchide").isDirectory || File(dir, "settings.gradle").exists() || File(dir, "settings.gradle.kts").exists()) { root = dir; break }
            dir = dir.parentFile; depth++
        }
        val base = root ?: return
        val expected = buffer
        Background.run({ ProjectResources.load(base) }) { r ->
            val res = r.getOrNull() ?: return@run
            if (buffer === expected && buffer != null) { b.previewCanvas.projectResources = res; refreshPreview() }
        }
    }

    // ------------------------------------------------------------------ document

    private fun parseNow() {
        handler.removeCallbacks(reparse)
        val buf = buffer ?: return
        val text = b.xmlEditor.currentText()
        val oldPath = state.selected
        if (text.isBlank()) {
            doc = LayoutOps.newDocument(); virtualDoc = true; parseError = null
        } else {
            when (val r = XmlParser.parse(text)) {
                is ParseResult.Ok -> { doc = r.doc; virtualDoc = false; parseError = null }
                is ParseResult.Error -> parseError = "Line ${r.line}, column ${r.column}: ${r.message}"
            }
        }
        val root = doc?.root
        state.selected = if (root != null && oldPath != null && parseError == null) LayoutOps.nearestPath(root, oldPath) else if (parseError == null) null else oldPath
        if (buf.readOnly) parseError = parseError ?: null
        refresh(rebuildProps = true)
    }

    private fun root(): XmlElement? = doc?.root
    private fun selected(): XmlElement? {
        val r = root() ?: return null
        val p = state.selected ?: return null
        return LayoutOps.byPath(r, p)
    }

    private fun selectElement(el: XmlElement?) {
        val r = root()
        state.selected = if (r != null && el != null) LayoutOps.pathOf(r, el) else null
    }

    /** Writes the edited document back into the text as one undoable edit. */
    private fun commit(rebuildProps: Boolean) {
        val d = doc ?: return
        val text = XmlSerializer.serialize(d)
        suppressReparse = true
        try { b.xmlEditor.setTextAsEdit(text) } finally { suppressReparse = false }
        virtualDoc = false
        refresh(rebuildProps)
    }

    private fun guardEditable(): XmlDocument? {
        if (buffer?.readOnly == true) { listener?.onNotice("This file is read-only."); return null }
        val err = parseError
        if (err != null) { listener?.onNotice("Fix the XML error first ($err). The designer never rewrites invalid XML."); return null }
        return doc
    }

    private fun refresh(rebuildProps: Boolean) {
        refreshPreview()
        val r = root()
        rows = if (r == null) emptyList() else buildList {
            fun walk(e: XmlElement, depth: Int) { add(e to depth); e.elements().forEach { walk(it, depth + 1) } }
            walk(r, 0)
        }
        hierarchyAdapter.notifyDataSetChanged()
        if (rebuildProps) b.props.bind(selected())
        val err = parseError
        b.errorBanner.visibility = if (err != null) VISIBLE else GONE
        if (err != null) b.errorBanner.text = "Invalid XML — $err. The preview shows the last valid version."
        b.previewCanvas.setSelected(selected())
    }

    private fun refreshPreview() {
        if (buffer == null) return
        b.previewCanvas.setContent(root(), selected(), null)
    }

    // ------------------------------------------------------------------ operations

    private fun act(block: (XmlElement, XmlElement) -> Op<Unit>) {
        val d = guardEditable() ?: return
        val el = selected() ?: run { listener?.onNotice("Select a component first."); return }
        when (val r = block(d.root, el)) {
            is Op.Err -> listener?.onNotice(r.message)
            is Op.Ok -> commit(rebuildProps = true)
        }
    }

    private fun applyProperty(def: PropertyDef, value: String): String? {
        val d = guardEditable() ?: return "Cannot edit while the XML is invalid or the file is read-only."
        val el = selected() ?: return "No component selected."
        return when (val r = ComponentProperties.apply(d.root, el, def, value)) {
            is Op.Err -> r.message
            is Op.Ok -> { commit(rebuildProps = false); null }
        }
    }

    private fun addComponent(tag: String, parent: XmlElement?, index: Int) {
        val d = guardEditable() ?: return
        val comp = ComponentPalette.byTag(tag) ?: return
        val sel = selected()
        val target = parent ?: when {
            sel != null && LayoutOps.canContain(sel) == null -> sel
            sel != null -> LayoutOps.parentOf(d.root, sel) ?: d.root
            else -> d.root
        }
        val el = LayoutOps.newElement(d.root, comp)
        when (val r = LayoutOps.add(target, el, index)) {
            is Op.Err -> listener?.onNotice(r.message)
            is Op.Ok -> { selectElement(el); commit(rebuildProps = true); showPanel(1) }
        }
    }

    // ------------------------------------------------------------------ PreviewCanvas.Callbacks

    override fun onSelect(element: XmlElement?) {
        selectElement(element)
        b.props.bind(selected())
        b.previewCanvas.setSelected(selected())
        hierarchyAdapter.notifyDataSetChanged()
        if (element != null) showPanel(1)
    }

    override fun onDropAdd(tag: String, parent: XmlElement, index: Int) = addComponent(tag, parent, index)

    override fun onDropMove(element: XmlElement, parent: XmlElement, index: Int) {
        val d = guardEditable() ?: return
        when (val r = LayoutOps.move(d.root, element, parent, index)) {
            is Op.Err -> listener?.onNotice(r.message)
            is Op.Ok -> { selectElement(element); commit(rebuildProps = true) }
        }
    }

    override fun onNotes(notes: List<String>) {
        b.previewNote.text = if (notes.isEmpty()) basePreviewNote else basePreviewNote + "\n" + notes.joinToString("; ")
    }

    // ------------------------------------------------------------------ adapters

    private inner class HierarchyAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = rows.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_hierarchy, parent, false)
            return object : RecyclerView.ViewHolder(v) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val (el, depth) = rows[position]
            val tv = holder.itemView as TextView
            val id = LayoutOps.idOf(el)?.let { "  #$it" } ?: ""
            tv.text = el.simpleName + id
            tv.setPadding(tv.dp(12 + depth * 16), tv.paddingTop, tv.paddingRight, tv.paddingBottom)
            val isSel = el === selected()
            tv.setTypeface(null, if (isSel) Typeface.BOLD else Typeface.NORMAL)
            tv.setBackgroundColor(if (isSel) (tv.context.themeColor(com.google.android.material.R.attr.colorSecondaryContainer)) else 0)
            tv.setOnClickListener { onSelect(el) }
        }
    }

    private inner class PaletteAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private val items = ComponentPalette.all
        override fun getItemCount() = items.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_palette, parent, false)
            return object : RecyclerView.ViewHolder(v) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val c = items[position]
            holder.itemView.findViewById<TextView>(R.id.label).text = c.label
            holder.itemView.setOnClickListener { addComponent(c.tag, null, -1) }
            holder.itemView.setOnLongClickListener { v ->
                if (state.mode == Mode.XML) false else {
                    v.startDragAndDrop(ClipData.newPlainText("add", c.tag), View.DragShadowBuilder(v), PreviewCanvas.Payload.Add(c.tag), 0)
                }
            }
        }
    }
}
