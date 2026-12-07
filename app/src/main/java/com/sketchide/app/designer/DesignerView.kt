package com.sketchide.app.designer

import android.app.Dialog
import android.content.Context
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.PopupMenu
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.tabs.TabLayout
import com.sketchide.app.R
import com.sketchide.app.core.DesignerPrefs
import com.sketchide.app.databinding.ViewDesignerBinding
import com.sketchide.app.editor.Diagnostic
import com.sketchide.app.editor.EditorBuffer
import com.sketchide.app.editor.EditorListener
import com.sketchide.app.editor.EditorSurface
import com.sketchide.app.editor.PanelItem
import com.sketchide.app.ui.Dialogs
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
    var paletteOpen: Boolean = false,
)

/**
 * Visual editor for layout XML. One [DesignerDocument] (backed by the XML text in [CodeEditorView])
 * is shared by the preview, hierarchy, properties panel, palette actions and the XML editor, so
 * View, XML and Split modes always show the same document.
 */
class DesignerView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : LinearLayout(context, attrs), EditorSurface, PreviewCanvas.Callbacks {

    enum class Mode { DESIGN, XML, SPLIT }

    private class Device(val label: String, val w: Int, val h: Int)

    private val devices = listOf(
        Device("Phone 360×760", 360, 760), Device("Small phone 320×568", 320, 568),
        Device("Large phone 412×915", 412, 915), Device("Tablet 800×1280", 800, 1280),
        Device("Tall 360×1400 (long layouts)", 360, 1400),
    )

    override var listener: EditorListener? = null
    /** Save request from the inspector's Save button (the editor screen performs the save). */
    var onSave: (() -> Unit)? = null

    private val b = ViewDesignerBinding.inflate(LayoutInflater.from(context), this)
    private val handler = Handler(Looper.getMainLooper())
    private val reparse = Runnable { parseNow() }
    private var buffer: EditorBuffer? = null
    private var state = DesignerState()
    private var suppressReparse = false
    private var suppressModeEvents = false
    private var resources2: ProjectResources = ProjectResources.EMPTY
    private var gradleText: String? = null
    private val basePreviewNote = b.previewNote.text.toString()
    private val hierarchyAdapter = HierarchyAdapter()
    private val sheetBehavior = BottomSheetBehavior.from(b.sheet)
    private val wide get() = context.resources.getBoolean(R.bool.is_wide)

    private val sink = object : TextSink {
        override fun text() = b.xmlEditor.currentText()
        override fun replace(newText: String) {
            suppressReparse = true
            try { b.xmlEditor.setTextAsEdit(newText) } finally { suppressReparse = false }
        }
    }
    private val model = DesignerDocument(sink)

    companion object {
        /** Component copied with Copy; shared so it can be pasted into another layout file. */
        var clipboard: XmlElement? = null
    }

    init {
        orientation = VERTICAL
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
        b.palette.onAdd = { c -> addComponent(c, null, -1) }
        b.props.onApply = { def, value -> applyProperty(def, value) }
        b.props.onApplyRaw = { name, value -> applyRaw(name, value) }
        b.modeToggle.addOnButtonCheckedListener { _, id, checked ->
            if (checked && !suppressModeEvents) {
                setMode(when (id) { R.id.mode_xml -> Mode.XML; R.id.mode_split -> Mode.SPLIT; else -> Mode.DESIGN })
            }
        }
        b.paletteButton.setOnClickListener {
            state.paletteOpen = !state.paletteOpen
            if (state.mode == Mode.XML) setMode(Mode.DESIGN) else layoutPanels()
        }
        b.viewMenuButton.setOnClickListener { showViewMenu(it) }
        b.actUp.setOnClickListener { selectedOr { el -> moveBy(el, -1) } }
        b.actDown.setOnClickListener { selectedOr { el -> moveBy(el, 1) } }
        b.actDuplicate.setOnClickListener { selectedOr { el -> report(model.duplicate(el)) } }
        b.actDelete.setOnClickListener { selectedOr { el -> report(model.remove(el)) } }
        b.actSave.setOnClickListener { onSave?.invoke() }
        b.actPreview.setOnClickListener { showFullPreview() }
        b.errorGoto.setOnClickListener {
            model.problem?.let { p -> setMode(Mode.XML); b.xmlEditor.goToLine(p.line, p.column) }
        }
        b.errorRestore.setOnClickListener {
            if (model.recover()) { refresh(true); listener?.onChanged() } else listener?.onNotice("There is no earlier valid version to restore.")
        }
        sheetBehavior.state = BottomSheetBehavior.STATE_COLLAPSED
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
        model.readOnly = buffer.readOnly
        model.selected = state.selected
        resources2 = ProjectResources.EMPTY
        gradleText = null
        b.previewCanvas.projectResources = resources2
        b.props.resources = resources2
        loadProjectInfo(buffer.file)
        applyDevice()
        parseNow()
        applyMode()
        showPanel(if (model.selected != null) 1 else 0)
    }

    override fun unbind() {
        handler.removeCallbacks(reparse)
        state.selected = model.selected
        b.xmlEditor.unbind()
        buffer = null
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

    /** Enables the inspector's Save button only when there is something to save. */
    fun setSaveButtonEnabled(enabled: Boolean) { b.actSave.isEnabled = enabled }

    // ------------------------------------------------------------------ modes and panels

    private fun forceTextMode() { if (state.mode == Mode.DESIGN) setMode(Mode.XML) }

    private fun setMode(mode: Mode) {
        if (mode != Mode.XML) { handler.removeCallbacks(reparse); parseNow() }
        state.mode = mode
        applyMode()
    }

    private fun applyMode() {
        suppressModeEvents = true
        b.modeToggle.check(when (state.mode) { Mode.DESIGN -> R.id.mode_design; Mode.XML -> R.id.mode_xml; Mode.SPLIT -> R.id.mode_split })
        suppressModeEvents = false
        layoutPanels()
    }

    /** Positions palette, preview, XML editor and inspector for the current mode and screen width. */
    private fun layoutPanels() {
        val mode = state.mode
        val showPreview = mode != Mode.XML
        val showXml = mode != Mode.DESIGN
        val inspectorVisible = showPreview && mode == Mode.DESIGN || mode == Mode.SPLIT
        b.previewArea.visibility = if (showPreview) View.VISIBLE else View.GONE
        b.xmlEditor.visibility = if (showXml) View.VISIBLE else View.GONE
        (b.previewArea.layoutParams as LinearLayout.LayoutParams).weight = if (mode == Mode.DESIGN) 1f else 3f
        (b.xmlEditor.layoutParams as LinearLayout.LayoutParams).weight = if (mode == Mode.XML) 1f else 2f
        b.previewArea.requestLayout(); b.xmlEditor.requestLayout()
        b.paletteButton.visibility = if (wide) View.GONE else View.VISIBLE

        // Palette: persistent on the left for wide screens, a collapsible panel above the preview otherwise.
        (b.palette.parent as? ViewGroup)?.removeView(b.palette)
        val showPalette = showPreview && (wide || state.paletteOpen)
        if (wide) { b.paletteHostLeft.addView(b.palette, matchParent()) } else b.paletteHostTop.addView(b.palette, matchParent())
        b.paletteHostLeft.visibility = if (wide && showPalette) View.VISIBLE else View.GONE
        b.paletteHostTop.visibility = if (!wide && showPalette) View.VISIBLE else View.GONE

        // Inspector: right column on wide screens, draggable bottom sheet otherwise.
        (b.inspector.parent as? ViewGroup)?.removeView(b.inspector)
        if (wide) {
            b.inspectorHostRight.addView(b.inspector, matchParent())
            b.inspectorHostRight.visibility = if (inspectorVisible) View.VISIBLE else View.GONE
            b.sheet.visibility = View.GONE
            b.center.setPadding(0, 0, 0, 0)
        } else {
            b.sheet.addView(b.inspector, matchParent())
            b.inspectorHostRight.visibility = View.GONE
            b.sheet.visibility = if (inspectorVisible) View.VISIBLE else View.GONE
            b.center.setPadding(0, 0, 0, if (inspectorVisible) dp(148) else 0)
        }
        b.viewMenuButton.visibility = if (showPreview) View.VISIBLE else View.GONE
        refreshPreview()
    }

    private fun matchParent() = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)

    private fun showPanel(position: Int) {
        b.hierarchyList.visibility = if (position == 0) View.VISIBLE else View.GONE
        b.propsScroll.visibility = if (position == 1) View.VISIBLE else View.GONE
        if (b.designerTabs.selectedTabPosition != position) b.designerTabs.getTabAt(position)?.select()
    }

    private fun showViewMenu(anchor: View) {
        val menu = PopupMenu(context, anchor, Gravity.END)
        devices.forEachIndexed { i, d -> menu.menu.add(0, i, i, d.label).setCheckable(true).isChecked = i == state.device }
        menu.menu.setGroupCheckable(0, true, true)
        menu.menu.add(1, 100, 100, if (state.landscape) "Portrait" else "Landscape")
        menu.menu.add(2, 101, 101, "Zoom in")
        menu.menu.add(2, 102, 102, "Zoom out")
        menu.menu.add(2, 103, 103, "Fit to screen")
        menu.menu.add(3, 104, 104, "Full-screen preview").isEnabled = model.problem == null
        menu.setOnMenuItemClickListener {
            when (it.itemId) {
                100 -> { state.landscape = !state.landscape; applyDevice() }
                101 -> { b.previewCanvas.zoomBy(1.25f); updateZoomLabel() }
                102 -> { b.previewCanvas.zoomBy(0.8f); updateZoomLabel() }
                103 -> { b.previewCanvas.fit(); updateZoomLabel() }
                104 -> showFullPreview()
                else -> { state.device = it.itemId; applyDevice() }
            }
            true
        }
        menu.show()
    }

    private fun updateZoomLabel() {
        val z = b.previewCanvas.zoom
        b.zoomLabel.text = if (z == 1f) "" else "${(z * 100).toInt()}%"
    }

    private fun applyDevice() {
        val d = devices[state.device.coerceIn(0, devices.lastIndex)]
        b.previewCanvas.deviceWidthDp = d.w
        b.previewCanvas.deviceHeightDp = d.h
        b.previewCanvas.landscape = state.landscape
        b.previewCanvas.fit()
        updateZoomLabel()
    }

    private fun showFullPreview() {
        if (model.problem != null) { listener?.onNotice("Fix the XML error to preview the layout."); return }
        val root = model.root ?: return
        val canvas = PreviewCanvas(context).apply {
            interactive = false
            projectResources = resources2
            deviceWidthDp = b.previewCanvas.deviceWidthDp
            deviceHeightDp = b.previewCanvas.deviceHeightDp
            landscape = b.previewCanvas.landscape
        }
        val dialog = Dialog(context, R.style.Theme_SketchIde)
        val frame = FrameLayout(context).apply { setBackgroundColor(context.themeColor(com.google.android.material.R.attr.colorSurfaceContainerLow)) }
        frame.addView(canvas, FrameLayout.LayoutParams(-1, -1))
        frame.addView(TextView(context).apply {
            text = "Close"; setPadding(dp(20), dp(14), dp(20), dp(14)); minHeight = dp(48); gravity = Gravity.CENTER
            setTextColor(context.themeColor(androidx.appcompat.R.attr.colorPrimary))
            setOnClickListener { dialog.dismiss() }
        }, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END))
        dialog.setContentView(frame)
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        dialog.show()
        canvas.setContent(root, null, null)
    }

    // ------------------------------------------------------------------ project info

    private fun loadProjectInfo(file: File) {
        var dir: File? = file.parentFile
        var root: File? = null
        var depth = 0
        while (dir != null && depth < 8) {
            if (File(dir, ".sketchide").isDirectory || File(dir, "settings.gradle").exists() || File(dir, "settings.gradle.kts").exists()) { root = dir; break }
            dir = dir.parentFile; depth++
        }
        val base = root ?: return
        val expected = buffer
        Background.run({
            val gradle = listOf("app/build.gradle", "app/build.gradle.kts", "build.gradle", "build.gradle.kts")
                .map { File(base, it) }.firstOrNull { it.isFile && it.length() < 200_000 }?.readText()
            ProjectResources.load(base) to gradle
        }) { r ->
            val (res, gradle) = r.getOrNull() ?: return@run
            if (buffer === expected && buffer != null) {
                resources2 = res; gradleText = gradle
                b.previewCanvas.projectResources = res; b.props.resources = res
                refreshPreview()
            }
        }
    }

    // ------------------------------------------------------------------ model <-> views

    private fun parseNow() {
        handler.removeCallbacks(reparse)
        if (buffer == null) return
        model.reparse()
        refresh(rebuildProps = true)
    }

    private fun refresh(rebuildProps: Boolean) {
        refreshPreview()
        hierarchyAdapter.notifyDataSetChanged()
        val sel = model.selectedElement
        updateHeader(sel)
        if (rebuildProps) {
            b.props.recentAttrs = DesignerPrefs.recentProperties(context)
            b.props.bind(sel)
        }
        val p = model.problem
        b.errorBanner.visibility = if (p != null) View.VISIBLE else View.GONE
        if (p != null) b.errorText.text = "Invalid XML — $p. The preview shows the last valid version; design edits are paused so nothing is overwritten."
        b.errorRestore.isEnabled = model.lastValidText != null
        b.previewCanvas.canPaste = clipboard != null
        b.actPreview.isEnabled = p == null
        state.selected = model.selected
    }

    private fun refreshPreview() {
        if (buffer == null) return
        b.previewCanvas.setContent(model.root, model.selectedElement, null)
    }

    private fun updateHeader(sel: XmlElement?) {
        b.selGlyph.text = sel?.let { ComponentIcon.glyph(it.simpleName) } ?: "–"
        b.selName.text = sel?.simpleName ?: "Nothing selected"
        b.selId.text = sel?.let { LayoutOps.idOf(it)?.let { id -> "@+id/$id" } ?: "no id" } ?: "Tap a component in the preview or the hierarchy"
        val has = sel != null
        listOf(b.actUp, b.actDown, b.actDuplicate, b.actDelete).forEach { it.isEnabled = has; it.alpha = if (has) 1f else 0.4f }
    }

    private fun select(el: XmlElement?) {
        val r = model.root
        model.selected = if (r != null && el != null) LayoutOps.pathOf(r, el) else null
        state.selected = model.selected
        b.previewCanvas.setSelected(model.selectedElement)
        hierarchyAdapter.notifyDataSetChanged()
        updateHeader(model.selectedElement)
        b.props.recentAttrs = DesignerPrefs.recentProperties(context)
        b.props.bind(model.selectedElement)
    }

    private fun selectedOr(block: (XmlElement) -> Unit) {
        val el = model.selectedElement
        if (el == null) listener?.onNotice("Select a component first.") else block(el)
    }

    /** Shows the error of a failed operation, or refreshes every view after a successful one. */
    private fun <T> report(r: Op<T>): Boolean = when (r) {
        is Op.Err -> { listener?.onNotice(r.message); false }
        is Op.Ok -> { refresh(rebuildProps = true); listener?.onChanged(); true }
    }

    private fun moveBy(el: XmlElement, delta: Int) = report(model.moveBy(el, delta))

    // ------------------------------------------------------------------ operations

    private fun addComponent(c: Component, parent: XmlElement?, index: Int) {
        val r = model.add(c, parent, index)
        if (!report(r)) return
        b.palette.noteUsed(c)
        showPanel(1)
        if (!wide) sheetBehavior.state = BottomSheetBehavior.STATE_HALF_EXPANDED
        ComponentPalette.missingDependency(c, gradleText)?.let {
            listener?.onNotice("${c.label} needs $it in your Gradle dependencies, or the app will fail to build. (The dependency manager arrives in a later phase.)")
        }
        val p = model.selectedElement?.let { LayoutOps.parentOf(model.root!!, it) }
        if (p != null && p.simpleName in setOf("RelativeLayout", "ConstraintLayout", "CoordinatorLayout")) {
            listener?.onNotice("Added without a position: ${p.simpleName} places children from layout attributes (for example layout_below). Set them under Other attributes.")
        }
    }

    private fun applyProperty(def: PropertyDef, value: String): String? {
        val el = model.selectedElement ?: return "No component selected."
        return when (val r = model.setProperty(el, def, value)) {
            is Op.Err -> r.message
            is Op.Ok -> {
                DesignerPrefs.setRecentProperties(context, PaletteModel.pushRecent(DesignerPrefs.recentProperties(context), def.attr))
                refresh(rebuildProps = false)
                // The id can change how the hierarchy labels the row.
                listener?.onChanged()
                null
            }
        }
    }

    private fun applyRaw(name: String, value: String?): String? {
        val el = model.selectedElement ?: return "No component selected."
        return when (val r = model.setRawAttribute(el, name, value)) {
            is Op.Err -> r.message
            is Op.Ok -> { refresh(rebuildProps = false); listener?.onChanged(); null }
        }
    }

    private fun renameDialog(el: XmlElement) {
        val root = model.root ?: return
        Dialogs.prompt(context, "Rename ID", "ID", LayoutOps.idOf(el).orEmpty(), "Rename",
            validate = { LayoutOps.idError(root, el, it.trim()) }) { n ->
            report(model.renameId(el, n.trim()))
        }
    }

    private fun pasteInto(target: XmlElement?) {
        val src = clipboard ?: run { listener?.onNotice("Copy a component first."); return }
        val root = model.root ?: return
        val parent = target?.let { if (LayoutOps.canContain(it) == null) it else LayoutOps.parentOf(root, it) }
        report(model.paste(src, parent))
    }

    // ------------------------------------------------------------------ PreviewCanvas.Callbacks

    override fun onSelect(element: XmlElement?) {
        select(element)
        if (element != null) showPanel(1)
    }

    override fun onDropAdd(tag: String, parent: XmlElement, index: Int) {
        val c = PaletteModel.resolve(tag) ?: return
        addComponent(c, parent, index)
    }

    override fun onDropMove(element: XmlElement, parent: XmlElement, index: Int) {
        report(model.move(element, parent, index))
    }

    override fun onNotes(notes: List<String>) {
        b.previewNote.text = if (notes.isEmpty()) basePreviewNote else basePreviewNote + "\n" + notes.joinToString("; ")
    }

    override fun onAction(element: XmlElement, action: String) {
        select(element)
        when (action) {
            PreviewCanvas.ACTIONS_COPY -> { clipboard = element.deepCopy(); b.previewCanvas.canPaste = true; listener?.onNotice("Copied ${element.simpleName}.") }
            PreviewCanvas.ACTIONS_PASTE -> pasteInto(element)
            PreviewCanvas.ACTIONS_DUPLICATE -> report(model.duplicate(element))
            PreviewCanvas.ACTIONS_UP -> moveBy(element, -1)
            PreviewCanvas.ACTIONS_DOWN -> moveBy(element, 1)
            PreviewCanvas.ACTIONS_PARENT -> model.root?.let { r -> LayoutOps.parentOf(r, element)?.let { select(it) } }
            PreviewCanvas.ACTIONS_DELETE -> report(model.remove(element))
        }
    }

    // ------------------------------------------------------------------ hierarchy

    private fun showRowMenu(anchor: View, el: XmlElement) {
        val isRoot = el === model.root
        val m = PopupMenu(context, anchor, Gravity.END)
        val items = ArrayList<String>()
        items += "Rename ID"
        if (!isRoot) items += listOf("Move up", "Move down", "Duplicate")
        items += "Copy"
        if (clipboard != null) items += "Paste inside"
        if (!isRoot) items += "Delete"
        items.forEachIndexed { i, t -> m.menu.add(0, i, i, t) }
        m.setOnMenuItemClickListener {
            select(el)
            when (items[it.itemId]) {
                "Rename ID" -> renameDialog(el)
                "Move up" -> moveBy(el, -1)
                "Move down" -> moveBy(el, 1)
                "Duplicate" -> report(model.duplicate(el))
                "Copy" -> { clipboard = el.deepCopy(); listener?.onNotice("Copied ${el.simpleName}.") }
                "Paste inside" -> pasteInto(el)
                "Delete" -> report(model.remove(el))
            }
            true
        }
        m.show()
    }

    private inner class HierarchyAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = model.rows().size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
            object : RecyclerView.ViewHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_hierarchy, parent, false)) {}

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val row = model.rows()[position]
            val v = holder.itemView
            val el = row.element
            v.setPadding(v.dp(4 + minOf(row.depth, 8) * 14), v.paddingTop, v.paddingRight, v.paddingBottom)
            val chevron = v.findViewById<ImageView>(R.id.chevron)
            chevron.visibility = if (row.hasChildren) View.VISIBLE else View.INVISIBLE
            chevron.rotation = if (row.collapsed) 0f else 90f
            chevron.setOnClickListener {
                if (!model.collapsed.add(row.path)) model.collapsed.remove(row.path)
                notifyDataSetChanged()
            }
            v.findViewById<TextView>(R.id.glyph).text = ComponentIcon.glyph(el.simpleName)
            val cls = v.findViewById<TextView>(R.id.cls)
            cls.text = el.simpleName
            val selected = el === model.selectedElement
            cls.setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
            v.findViewById<TextView>(R.id.ident).text = LayoutOps.idOf(el)?.let { "@+id/$it" } ?: "no id"
            v.setBackgroundColor(if (selected) v.context.themeColor(com.google.android.material.R.attr.colorSecondaryContainer) else 0)
            v.setOnClickListener { select(el); showPanel(1) }
            v.findViewById<View>(R.id.more).setOnClickListener { showRowMenu(it, el) }
        }
    }
}
