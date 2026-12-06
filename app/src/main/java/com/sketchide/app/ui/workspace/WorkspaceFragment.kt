package com.sketchide.app.ui.workspace

import android.graphics.BitmapFactory
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.view.Gravity
import androidx.appcompat.widget.PopupMenu
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.sketchide.app.R
import com.sketchide.app.databinding.FragmentWorkspaceBinding
import com.sketchide.app.file.FileAction
import com.sketchide.app.file.FileListing
import com.sketchide.app.file.FileMenu
import com.sketchide.app.file.FileOperations
import com.sketchide.app.file.FileSort
import com.sketchide.app.file.FileType
import com.sketchide.app.file.TreeRow
import com.sketchide.app.project.ProjectServices
import com.sketchide.app.ui.Dialogs
import com.sketchide.app.util.Background
import com.sketchide.app.util.Op
import com.sketchide.app.util.dp
import java.io.File

/** File explorer for one project: tree, search, sorting and file operations confined to the project root. */
class WorkspaceFragment : Fragment() {

    private var _b: FragmentWorkspaceBinding? = null
    private val b get() = _b!!
    private lateinit var root: File
    private lateinit var ops: FileOperations
    private var sort = FileSort.NAME
    private val expanded = HashSet<String>()
    private var current: File? = null
    private var clip: Pair<File, Boolean>? = null
    private var query = ""
    private var rows: List<TreeRow> = emptyList()
    private val adapter = Adapter()

    private val backCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            if (query.isNotEmpty() || b.searchLayout.visibility == View.VISIBLE) closeSearch()
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        _b = FragmentWorkspaceBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        root = File(requireArguments().getString("projectPath")!!)
        ops = FileOperations(root)
        current = root
        b.toolbar.title = root.name
        b.toolbar.setNavigationOnClickListener { findNavController().popBackStack() }
        b.toolbar.inflateMenu(R.menu.workspace_menu)
        b.toolbar.setOnMenuItemClickListener { onMenu(it.itemId); true }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, backCallback)
        b.list.layoutManager = LinearLayoutManager(requireContext())
        b.list.adapter = adapter
        b.search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, c: Int, d: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, c: Int, d: Int) {}
            override fun afterTextChanged(s: Editable?) { query = s?.toString().orEmpty(); refresh() }
        })
        if (!root.isDirectory) { Snackbar.make(view, "This project's folder is missing.", Snackbar.LENGTH_LONG).show(); findNavController().popBackStack(); return }
        ProjectServices.repository(requireContext()).find(root)?.let { ProjectServices.repository(requireContext()).touch(it) }
    }

    override fun onResume() {
        super.onResume()
        if (!root.isDirectory) { findNavController().popBackStack(); return }
        refresh()
    }

    private fun toast(msg: String) { _b?.let { Snackbar.make(it.root, msg, Snackbar.LENGTH_LONG).show() } }

    private fun onMenu(id: Int) {
        when (id) {
            R.id.action_search -> { b.searchLayout.visibility = View.VISIBLE; b.search.requestFocus(); backCallback.isEnabled = true }
            R.id.action_create -> showCreateMenu()
            R.id.action_paste -> paste()
            R.id.action_sort -> chooseSort()
            R.id.action_refresh -> refresh()
            R.id.action_open_editor -> findNavController().navigate(R.id.editorFragment, bundleOf("projectPath" to root.absolutePath))
            R.id.action_project_details -> details(root)
        }
    }

    private fun closeSearch() {
        b.search.setText(""); b.searchLayout.visibility = View.GONE; query = ""; backCallback.isEnabled = false; refresh()
    }

    private fun chooseSort() {
        val items = FileSort.entries
        MaterialAlertDialogBuilder(requireContext()).setTitle("Sort by")
            .setSingleChoiceItems(items.map { it.label }.toTypedArray(), items.indexOf(sort)) { d, i -> sort = items[i]; d.dismiss(); refresh() }
            .show()
    }

    private fun targetDir(): File = current?.takeIf { it.isDirectory } ?: root

    // ------------------------------------------------------------------ tree

    private fun refresh() {
        val binding = _b ?: return
        val q = query.trim()
        val capturedSort = sort
        val exp = HashSet(expanded)
        Background.run({
            if (q.isNotEmpty()) FileListing.search(root, q).map { TreeRow(it, 0, false) }
            else FileListing.flatten(root, exp, capturedSort)
        }) { r ->
            if (_b == null) return@run
            rows = r.getOrDefault(emptyList())
            adapter.notifyDataSetChanged()
            binding.empty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
            binding.empty.text = if (q.isNotEmpty()) "No file matches \"$q\"." else "This folder is empty."
            renderBreadcrumbs()
            renderClip()
        }
    }

    private fun renderBreadcrumbs() {
        val bc = b.breadcrumbs
        bc.removeAllViews()
        val cur = current?.takeIf { it.exists() } ?: root.also { current = it }
        FileListing.breadcrumbs(root, cur, root.name).forEachIndexed { i, (label, file) ->
            if (i > 0) bc.addView(TextView(requireContext()).apply { text = "›"; gravity = android.view.Gravity.CENTER; setPadding(dp(2), 0, dp(2), 0) })
            bc.addView(MaterialButton(requireContext(), null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
                text = label; isAllCaps = false
                setOnClickListener { current = file; expanded.add(file.absolutePath); refresh() }
            })
        }
        (bc.parent as? android.widget.HorizontalScrollView)?.post { (bc.parent as android.widget.HorizontalScrollView).fullScroll(View.FOCUS_RIGHT) }
    }

    private fun renderClip() {
        val c = clip
        b.clipBar.visibility = if (c == null) View.GONE else View.VISIBLE
        if (c != null) b.clipBar.text = (if (c.second) "Moving " else "Copied ") + "\"${c.first.name}\" — open the destination folder and tap Paste."
        b.toolbar.menu.findItem(R.id.action_paste)?.isEnabled = c != null
    }

    private fun click(file: File) {
        if (file.isDirectory) {
            current = file
            if (!expanded.add(file.absolutePath)) expanded.remove(file.absolutePath)
            refresh()
        } else openFile(file)
    }

    private fun openFile(file: File) {
        when (FileType.of(file)) {
            FileType.IMAGE -> showImage(file)
            else -> if (FileType.of(file).isText) {
                findNavController().navigate(R.id.editorFragment, bundleOf("projectPath" to root.absolutePath, "filePath" to file.absolutePath))
            } else {
                Dialogs.info(requireContext(), file.name, "This file type cannot be edited as text. Use the details option to see its size and location.")
            }
        }
    }

    private fun showImage(file: File) {
        val bmp = try {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, o)
            val sample = maxOf(1, maxOf(o.outWidth, o.outHeight) / 1024)
            BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
        } catch (e: Throwable) { null }
        if (bmp == null) { toast("Cannot preview \"${file.name}\"."); return }
        val iv = ImageView(requireContext()).apply { setImageBitmap(bmp); adjustViewBounds = true; setPadding(dp(16), dp(16), dp(16), dp(16)) }
        MaterialAlertDialogBuilder(requireContext()).setTitle(file.name).setView(iv).setPositiveButton("Close", null).show()
    }

    // ------------------------------------------------------------------ operations

    private fun showCreateMenu() {
        val anchor = b.toolbar.findViewById<View>(R.id.action_create) ?: b.toolbar
        val m = PopupMenu(requireContext(), anchor, Gravity.END)
        m.menu.add(0, 0, 0, "New File")
        m.menu.add(0, 1, 1, "New Folder")
        m.setOnMenuItemClickListener { create(folder = it.itemId == 1, destination = targetDir()); true }
        m.show()
    }

    /** [destination] is the preselected folder (the current folder, or the folder whose menu was used). */
    private fun create(folder: Boolean, destination: File) {
        CreateDialog.show(requireContext(), root, ops, folder, destination) { created ->
            created.parentFile?.let { expanded.add(it.absolutePath); current = it }
            refresh()
            if (!folder) openFile(created)
        }
    }

    private fun paste(dest: File = targetDir()) {
        val (src, cut) = clip ?: return
        val r = if (cut) ops.move(src, dest) else ops.copy(src, dest)
        when (r) {
            is Op.Ok -> { if (cut) clip = null; expanded.add(dest.absolutePath); refresh() }
            is Op.Err -> toast(r.message)
        }
    }

    private fun details(file: File) {
        when (val r = ops.details(file)) {
            is Op.Err -> toast(r.message)
            is Op.Ok -> {
                val d = r.value
                Dialogs.info(requireContext(), d.name,
                    "Type: ${d.type.label}\nSize: ${Dialogs.size(d.sizeBytes)}\n" +
                        (d.childCount?.let { "Items: $it\n" } ?: "") +
                        "Modified: ${Dialogs.date(d.lastModified)}\nWritable: ${if (d.canWrite) "yes" else "no"}\nPath: ${d.path}")
            }
        }
    }

    private fun showMenu(anchor: View, file: File) {
        val actions = FileMenu.actions(file, ops.isRoot(file), clip != null)
        val m = PopupMenu(requireContext(), anchor, Gravity.END)
        actions.forEachIndexed { i, a -> m.menu.add(0, i, i, a.label) }
        m.setOnMenuItemClickListener {
            when (actions[it.itemId]) {
                FileAction.OPEN -> click(file)
                FileAction.NEW_FILE -> create(folder = false, destination = file)
                FileAction.NEW_FOLDER -> create(folder = true, destination = file)
                FileAction.RENAME -> Dialogs.prompt(requireContext(), "Rename", "New name", file.name, "Rename", validate = { n -> FileOperations.nameError(n) }) { n ->
                    when (val r = ops.rename(file, n)) { is Op.Ok -> refresh(); is Op.Err -> toast(r.message) }
                }
                FileAction.DUPLICATE -> when (val r = ops.duplicate(file)) { is Op.Ok -> refresh(); is Op.Err -> toast(r.message) }
                FileAction.COPY -> { clip = file to false; renderClip() }
                FileAction.CUT -> { clip = file to true; renderClip() }
                FileAction.PASTE -> paste(file)
                FileAction.DELETE -> Dialogs.confirm(requireContext(), "Delete \"${file.name}\"?",
                    if (file.isDirectory) "The folder and everything inside it will be deleted permanently." else "The file will be deleted permanently.", "Delete") {
                    when (val r = ops.delete(file, confirmed = true)) { is Op.Ok -> { if (current?.absolutePath?.startsWith(file.absolutePath) == true) current = root; refresh() }; is Op.Err -> toast(r.message) }
                }
                FileAction.DETAILS -> details(file)
            }
            true
        }
        m.show()
    }

    // ------------------------------------------------------------------ adapter

    private inner class Adapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = rows.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
            object : RecyclerView.ViewHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_file, parent, false)) {}

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val row = rows[position]
            val v = holder.itemView
            val f = row.file
            val type = FileType.of(f)
            val searching = query.isNotBlank()
            v.setPadding(v.dp(8 + minOf(row.depth, 8) * 14), v.paddingTop, v.paddingRight, v.paddingBottom)
            val chevron = v.findViewById<ImageView>(R.id.chevron)
            chevron.visibility = if (f.isDirectory && !searching) View.VISIBLE else View.INVISIBLE
            chevron.rotation = if (row.expanded) 90f else 0f
            val icon = v.findViewById<ImageView>(R.id.icon)
            icon.setImageResource(when (type) {
                FileType.FOLDER -> R.drawable.ic_folder
                FileType.IMAGE -> R.drawable.ic_image
                else -> R.drawable.ic_description
            })
            icon.setColorFilter(type.color)
            v.findViewById<TextView>(R.id.name).text = f.name
            val sub = v.findViewById<TextView>(R.id.sub)
            sub.visibility = if (searching) View.VISIBLE else View.GONE
            if (searching) sub.text = f.relativeTo(root).path
            v.setOnClickListener { click(f) }
            v.findViewById<View>(R.id.more).setOnClickListener { showMenu(it, f) }
        }
    }

    override fun onDestroyView() {
        b.list.adapter = null
        _b = null
        super.onDestroyView()
    }
}
