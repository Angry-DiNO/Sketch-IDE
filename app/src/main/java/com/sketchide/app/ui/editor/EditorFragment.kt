package com.sketchide.app.ui.editor

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.activity.OnBackPressedCallback
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.tabs.TabLayout
import com.sketchide.app.R
import com.sketchide.app.core.EditorPrefs
import com.sketchide.app.databinding.FragmentEditorBinding
import com.sketchide.app.editor.Diagnostic
import com.sketchide.app.editor.EditorBuffer
import com.sketchide.app.editor.EditorListener
import com.sketchide.app.editor.EditorSession
import com.sketchide.app.editor.EditorSurface
import com.sketchide.app.editor.PanelItem
import com.sketchide.app.file.FileType
import com.sketchide.app.ui.PanelAdapter
import com.sketchide.app.util.Op
import com.sketchide.app.util.Background
import com.sketchide.app.util.wrapForDialog
import java.io.File

/** Hosts open files as tabs: plain code editor, or the visual designer for layout XML. */
class EditorFragment : Fragment(), EditorListener {

    private var _b: FragmentEditorBinding? = null
    private val b get() = _b!!
    private val session: EditorSession by activityViewModels()
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var root: File
    private var surface: EditorSurface? = null
    private var suppressTabEvents = false

    private var diagnostics: List<Diagnostic> = emptyList()
    private var searchItems: List<PanelItem> = emptyList()
    private var projectItems: List<PanelItem> = emptyList()
    private val panelAdapter = PanelAdapter { onPanelItem(it) }

    private val autosave = Runnable {
        val buf = current() ?: return@Runnable
        if (buf.isDirty() && !buf.readOnly) {
            val r = buf.save()
            if (r is Op.Ok) { session.log("Autosaved ${buf.file.name}"); updateChrome() }
            else if ((r as Op.Err).message == EditorBuffer.CONFLICT) onNotice("Autosave skipped: ${buf.file.name} changed on disk. Save manually.")
        }
    }

    private val backCallback = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() = leave()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        _b = FragmentEditorBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        root = File(requireArguments().getString("projectPath")!!)
        session.start(root)
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, backCallback)

        b.toolbar.setNavigationOnClickListener { leave() }
        b.designer.onSave = { current()?.let { save(it) } }
        b.toolbar.inflateMenu(R.menu.editor_menu)
        b.toolbar.setOnMenuItemClickListener { onMenu(it.itemId) }

        b.tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) { if (!suppressTabEvents) show(tab.position) }
            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })

        b.panelList.layoutManager = LinearLayoutManager(requireContext())
        b.panelList.adapter = panelAdapter
        for (t in listOf("Problems", "Output", "Search results")) b.panelTabs.addTab(b.panelTabs.newTab().setText(t))
        b.panelTabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) { setPanelExpanded(true); refreshPanel() }
            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) { setPanelExpanded(b.panelList.visibility != View.VISIBLE); refreshPanel() }
        })
        b.panelToggle.setOnClickListener { setPanelExpanded(b.panelList.visibility != View.VISIBLE) }

        requireArguments().getString("filePath")?.let { openFile(File(it)) }
            ?: if (session.buffers.isNotEmpty()) { rebuildTabs(); show(session.active) } else showNotice(true)
        updateChrome()
    }

    override fun onDestroyView() {
        handler.removeCallbacks(autosave)
        surface?.unbind()
        surface = null
        _b = null
        super.onDestroyView()
    }

    // ------------------------------------------------------------ tabs and surfaces

    private fun current(): EditorBuffer? = session.buffers.getOrNull(session.active)

    private fun openFile(file: File) {
        when (val r = session.open(file)) {
            is Op.Err -> { onNotice(r.message); if (session.buffers.isEmpty()) showNotice(true, r.message) }
            is Op.Ok -> { session.log("Opened ${file.name}"); rebuildTabs(); show(session.active) }
        }
    }

    private fun rebuildTabs() {
        suppressTabEvents = true
        b.tabs.removeAllTabs()
        session.buffers.forEach { b.tabs.addTab(b.tabs.newTab().setText(tabTitle(it)), false) }
        b.tabs.getTabAt(session.active)?.select()
        suppressTabEvents = false
        b.tabs.visibility = if (session.buffers.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun tabTitle(buf: EditorBuffer) = (if (buf.isDirty()) "● " else "") + buf.file.name

    private fun showNotice(show: Boolean, message: String? = null) {
        b.notice.visibility = if (show) View.VISIBLE else View.GONE
        if (message != null) b.notice.text = message
        if (show) { b.codeEditor.visibility = View.GONE; b.designer.visibility = View.GONE }
    }

    private fun show(index: Int) {
        surface?.unbind()
        surface = null
        val buf = session.buffers.getOrNull(index)
        if (buf == null) { showNotice(true, "Open a file from the project explorer."); updateChrome(); return }
        session.active = index
        showNotice(false)
        val s: EditorSurface = if (EditorSession.isLayoutXml(buf.file)) {
            b.codeEditor.visibility = View.GONE; b.designer.visibility = View.VISIBLE; b.designer
        } else {
            b.designer.visibility = View.GONE; b.codeEditor.visibility = View.VISIBLE; b.codeEditor
        }
        s.listener = this
        surface = s
        diagnostics = emptyList(); searchItems = emptyList()
        s.bind(buf)
        updateChrome()
        refreshPanel()
    }

    // ------------------------------------------------------------ toolbar

    private fun onMenu(id: Int): Boolean {
        val s = surface
        val buf = current()
        when (id) {
            R.id.action_save -> buf?.let { save(it) }
            R.id.action_undo -> s?.undo()
            R.id.action_redo -> s?.redo()
            R.id.action_search -> s?.let { it.showSearch(!it.isSearchVisible()) }
            R.id.action_select_all -> s?.selectAll()
            R.id.action_format -> s?.formatDocument()?.let { onNotice(it) }
            R.id.action_find_project -> findInProject()
            R.id.action_reload -> buf?.let { reloadFromDisk(it) }
            R.id.action_close_tab -> buf?.let { closeTab(it) }
        }
        return true
    }

    private fun updateChrome() {
        if (_b == null) return
        val buf = current()
        val menu = b.toolbar.menu
        b.toolbar.title = (if (buf?.isDirty() == true) "● " else "") + (buf?.file?.name ?: "Editor")
        b.toolbar.subtitle = buf?.file?.relativeToOrNull(root)?.path
        menu.findItem(R.id.action_save)?.isEnabled = buf != null && buf.isDirty() && !buf.readOnly
        menu.findItem(R.id.action_undo)?.isEnabled = surface?.canUndo == true
        menu.findItem(R.id.action_redo)?.isEnabled = surface?.canRedo == true
        menu.findItem(R.id.action_format)?.isVisible = buf?.file?.extension.equals("xml", true)
        listOf(R.id.action_save, R.id.action_undo, R.id.action_redo).forEach {
            menu.findItem(it)?.icon?.alpha = if (menu.findItem(it).isEnabled) 255 else 90
        }
        b.designer.setSaveButtonEnabled(buf != null && buf.isDirty() && !buf.readOnly)
        session.buffers.forEachIndexed { i, x -> b.tabs.getTabAt(i)?.text = tabTitle(x) }
    }

    // ------------------------------------------------------------ save / close / reload

    private fun save(buf: EditorBuffer, then: (() -> Unit)? = null) {
        when (val r = buf.save()) {
            is Op.Ok -> { session.log("Saved ${buf.file.name}"); updateChrome(); refreshPanel(); then?.invoke() }
            is Op.Err ->
                if (r.message == EditorBuffer.CONFLICT) {
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle("File changed on disk")
                        .setMessage("${buf.file.name} was modified outside the editor. Overwrite it with your version, or reload the disk version (your edits are lost)?")
                        .setPositiveButton("Overwrite") { _, _ -> save2(buf, then) }
                        .setNeutralButton("Reload") { _, _ -> reloadFromDisk(buf) }
                        .setNegativeButton("Cancel", null).show()
                } else { session.log("Save failed: ${r.message}"); onNotice(r.message) }
        }
    }

    private fun save2(buf: EditorBuffer, then: (() -> Unit)?) {
        val r = buf.save(force = true)
        if (r is Op.Ok) { session.log("Saved ${buf.file.name} (overwrote disk changes)"); updateChrome(); then?.invoke() }
        else onNotice((r as Op.Err).message)
    }

    private fun reloadFromDisk(buf: EditorBuffer) {
        val r = buf.reload()
        if (r is Op.Err) { onNotice(r.message); return }
        session.log("Reloaded ${buf.file.name}")
        if (buf === current()) show(session.active)
    }

    private fun closeTab(buf: EditorBuffer) {
        val doClose = {
            if (buf === current()) { surface?.unbind(); surface = null }
            session.close(buf)
            rebuildTabs()
            show(session.active)
        }
        if (buf.isDirty()) {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Unsaved changes")
                .setMessage("Save changes to ${buf.file.name} before closing?")
                .setPositiveButton("Save") { _, _ -> save(buf) { doClose() } }
                .setNegativeButton("Discard") { _, _ -> doClose() }
                .setNeutralButton("Cancel", null).show()
        } else doClose()
    }

    private fun leave() {
        val dirty = session.dirtyBuffers()
        if (dirty.isEmpty()) { exit(); return }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Unsaved changes")
            .setMessage("${dirty.size} file${if (dirty.size == 1) " has" else "s have"} unsaved changes: ${dirty.joinToString { it.file.name }}")
            .setPositiveButton("Save all") { _, _ ->
                var ok = true
                for (d in dirty) {
                    val r = d.save()
                    if (r is Op.Err) { ok = false; onNotice("${d.file.name}: ${r.message}") }
                }
                if (ok) exit() else updateChrome()
            }
            .setNegativeButton("Discard") { _, _ -> exit() }
            .setNeutralButton("Cancel", null).show()
    }

    private fun exit() {
        surface?.unbind(); surface = null
        session.clear()
        findNavController().popBackStack()
    }

    // ------------------------------------------------------------ bottom panel

    private fun setPanelExpanded(expanded: Boolean) {
        b.panelList.visibility = if (expanded) View.VISIBLE else View.GONE
        b.panelToggle.rotation = if (expanded) 0f else 180f
    }

    private fun refreshPanel() {
        if (_b == null) return
        b.panelTabs.getTabAt(0)?.text = "Problems (${diagnostics.size})"
        when (b.panelTabs.selectedTabPosition) {
            0 -> panelAdapter.submit(
                if (diagnostics.isEmpty()) listOf(PanelItem("No problems found. (Basic structural checks only; this is not a compiler.)"))
                else diagnostics.map { PanelItem("${it.severity.name.lowercase()}  ${it.line}:${it.column}  ${it.message}", it.line, it.column) }
            )
            1 -> panelAdapter.submit(session.output.takeLast(200).map { PanelItem(it) })
            else -> panelAdapter.submit(
                (if (projectItems.isNotEmpty()) projectItems else searchItems)
                    .ifEmpty { listOf(PanelItem("No search results. Use the search icon or \"Find in project…\".")) }
            )
        }
    }

    private fun onPanelItem(item: PanelItem) {
        if (item.line <= 0) return
        val f = item.file
        if (f != null && f.canonicalPath != current()?.file?.canonicalPath) {
            openFile(f)
            b.root.post { surface?.goToLine(item.line, item.column) }
        } else surface?.goToLine(item.line, item.column)
    }

    private fun findInProject() {
        val input = EditText(requireContext()).apply { hint = "Text to find"; setSingleLine() }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Find in project")
            .setView(wrapForDialog(requireContext(), input))
            .setPositiveButton("Search") { _, _ ->
                val q = input.text.toString()
                if (q.isBlank()) return@setPositiveButton
                onNotice("Searching…")
                Background.run({ searchProject(q) }) { r ->
                    if (_b == null) return@run
                    projectItems = r.getOrDefault(emptyList())
                    session.log("Search \"$q\": ${projectItems.size} result(s)")
                    b.panelTabs.getTabAt(2)?.select()
                    setPanelExpanded(true)
                    if (projectItems.isEmpty()) projectItems = listOf(PanelItem("No results for \"$q\"."))
                    refreshPanel()
                }
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun searchProject(q: String): List<PanelItem> {
        val skip = setOf("build", ".git", ".gradle", ".sketchide", ".idea")
        val out = ArrayList<PanelItem>()
        root.walkTopDown().onEnter { it.name !in skip }
            .filter { it.isFile && FileType.of(it).isText && it.length() < 512_000 }
            .forEach { f ->
                if (out.size >= 500) return@forEach
                runCatching {
                    f.useLines { lines ->
                        lines.forEachIndexed { i, line ->
                            val col = line.indexOf(q, ignoreCase = true)
                            if (col >= 0 && out.size < 500) {
                                out += PanelItem("${f.relativeTo(root).path}:${i + 1}  ${line.trim().take(100)}", i + 1, col + 1, f)
                            }
                        }
                    }
                }
            }
        return out
    }

    // ------------------------------------------------------------ EditorListener

    override fun onChanged() {
        updateChrome()
        handler.removeCallbacks(autosave)
        if (EditorPrefs.autosave(requireContext())) handler.postDelayed(autosave, 1500)
    }

    override fun onCursor(line: Int, column: Int) {
        val buf = current() ?: return
        b.status.text = "Ln $line, Col $column  ·  ${buf.language.name.lowercase().replaceFirstChar { it.uppercase() }}  ·  UTF-8" +
            (if (buf.crlf) "  ·  CRLF" else "") + (if (buf.readOnly) "  ·  read-only" else "")
    }

    override fun onDiagnostics(list: List<Diagnostic>) { diagnostics = list; refreshPanel() }

    override fun onSearchResults(items: List<PanelItem>) {
        searchItems = items.map { it.copy(file = current()?.file) }
        projectItems = emptyList()
        if (b.panelTabs.selectedTabPosition == 2) refreshPanel()
    }

    override fun onNotice(message: String) {
        if (_b != null) Snackbar.make(b.root, message, Snackbar.LENGTH_LONG).show()
    }
}
