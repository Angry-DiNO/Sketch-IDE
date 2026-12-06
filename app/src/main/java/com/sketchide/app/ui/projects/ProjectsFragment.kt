package com.sketchide.app.ui.projects

import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.view.Gravity
import androidx.appcompat.widget.PopupMenu
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.os.bundleOf
import androidx.documentfile.provider.DocumentFile
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.sketchide.app.R
import com.sketchide.app.databinding.FragmentProjectsBinding
import com.sketchide.app.project.NewProjectSpec
import com.sketchide.app.project.ProjectInfo
import com.sketchide.app.project.ProjectLanguage
import com.sketchide.app.project.ProjectListing
import com.sketchide.app.project.ProjectRepository
import com.sketchide.app.project.ProjectServices
import com.sketchide.app.project.ProjectSort
import com.sketchide.app.project.ProjectTemplate
import com.sketchide.app.project.ProjectValidator
import com.sketchide.app.project.ZipExtractor
import com.sketchide.app.ui.Dialogs
import com.sketchide.app.util.Background
import com.sketchide.app.util.Op
import java.io.File
import java.io.FileOutputStream

/** Create, open, import, rename, duplicate, delete and configure projects. */
class ProjectsFragment : Fragment() {

    private var _binding: FragmentProjectsBinding? = null
    private val binding get() = _binding!!
    private lateinit var repo: ProjectRepository
    private var all: List<ProjectInfo> = emptyList()
    private var sort = ProjectSort.RECENT
    private val adapter = Adapter()

    private val pickTree = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) importTree(uri)
    }
    private val pickZip = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importZip(uri)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        _binding = FragmentProjectsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        repo = ProjectServices.repository(requireContext())
        binding.list.layoutManager = LinearLayoutManager(requireContext())
        binding.list.adapter = adapter
        binding.search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = render()
        })
        binding.sortGroup.setOnCheckedStateChangeListener { _, ids ->
            sort = when (ids.firstOrNull()) { R.id.sort_name -> ProjectSort.NAME; R.id.sort_created -> ProjectSort.CREATED; else -> ProjectSort.RECENT }
            render()
        }
        binding.newProject.setOnClickListener { showNewProject() }
        binding.importProject.setOnClickListener { showImportChoice() }
    }

    override fun onResume() {
        super.onResume()
        reload()
        when (ProjectServices.pendingAction) {
            "new_project" -> showNewProject()
            "import_project" -> showImportChoice()
        }
        ProjectServices.pendingAction = null
    }

    private fun reload() {
        Background.run({ repo.list() }) { r ->
            if (_binding == null) return@run
            all = r.getOrDefault(emptyList())
            render()
        }
    }

    private fun render() {
        val b = _binding ?: return
        val shown = ProjectListing.filterAndSort(all, b.search.text?.toString().orEmpty(), sort)
        adapter.submit(shown)
        b.empty.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
        b.empty.text = if (all.isEmpty()) "You have no projects yet.\nCreate one from a template or import an existing Android project."
        else "No project matches your search."
    }

    private fun busy(on: Boolean) {
        val b = _binding ?: return
        b.progress.visibility = if (on) View.VISIBLE else View.GONE
        b.newProject.isEnabled = !on; b.importProject.isEnabled = !on
    }

    private fun toast(msg: String) {
        _binding?.let { Snackbar.make(it.root, msg, Snackbar.LENGTH_LONG).show() }
    }

    fun open(info: ProjectInfo) {
        if (!info.dir.isDirectory) { toast("The folder of \"${info.name}\" is missing."); reload(); return }
        repo.touch(info)
        findNavController().navigate(R.id.workspaceFragment, bundleOf("projectPath" to info.dir.absolutePath))
    }

    // ------------------------------------------------------------------ create

    private fun showNewProject() {
        val ctx = requireContext()
        val v = LayoutInflater.from(ctx).inflate(R.layout.dialog_new_project, null)
        val name = v.findViewById<TextInputEditText>(R.id.name)
        val pkg = v.findViewById<TextInputEditText>(R.id.package_name)
        val nameL = v.findViewById<TextInputLayout>(R.id.name_layout)
        val pkgL = v.findViewById<TextInputLayout>(R.id.package_layout)
        val minL = v.findViewById<TextInputLayout>(R.id.min_layout)
        val targetL = v.findViewById<TextInputLayout>(R.id.target_layout)
        val min = v.findViewById<TextInputEditText>(R.id.min_sdk)
        val target = v.findViewById<TextInputEditText>(R.id.target_sdk)
        val template = v.findViewById<MaterialAutoCompleteTextView>(R.id.template)
        val language = v.findViewById<MaterialAutoCompleteTextView>(R.id.language)
        val hint = v.findViewById<TextView>(R.id.template_hint)
        val templates = ProjectTemplate.entries
        val languages = ProjectLanguage.entries
        var chosenTemplate = ProjectTemplate.EMPTY
        var chosenLanguage = ProjectLanguage.JAVA
        var packageEdited = false
        var settingPackage = false

        template.setAdapter(ArrayAdapter(ctx, android.R.layout.simple_list_item_1, templates.map { it.label }))
        language.setAdapter(ArrayAdapter(ctx, android.R.layout.simple_list_item_1, languages.map { it.label }))
        min.setText("26"); target.setText(ProjectValidator.SDK_HIGHEST.toString())

        fun showTemplate() {
            template.setText(chosenTemplate.label, false)
            language.setText(chosenLanguage.label, false)
            hint.text = chosenTemplate.description +
                (chosenTemplate.forcedLanguage?.let { " (language fixed to ${it.label})" } ?: "")
            language.isEnabled = chosenTemplate.forcedLanguage == null
        }
        showTemplate()
        template.setOnItemClickListener { _, _, pos, _ ->
            chosenTemplate = templates[pos]
            chosenTemplate.forcedLanguage?.let { chosenLanguage = it }
            showTemplate()
        }
        language.setOnItemClickListener { _, _, pos, _ -> chosenLanguage = languages[pos] }
        name.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                nameL.error = null
                if (!packageEdited) { settingPackage = true; pkg.setText(ProjectValidator.suggestPackage(s?.toString().orEmpty())); settingPackage = false }
            }
        })
        pkg.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { pkgL.error = null; if (!settingPackage) packageEdited = true }
        })

        val dialog = MaterialAlertDialogBuilder(ctx).setTitle("New project").setView(v)
            .setNegativeButton("Cancel", null).setPositiveButton("Create", null).create()
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val n = name.text?.toString().orEmpty()
                val p = pkg.text?.toString().orEmpty().trim()
                val mn = min.text?.toString()?.toIntOrNull()
                val tg = target.text?.toString()?.toIntOrNull()
                var ok = true
                ProjectValidator.nameError(n)?.let { nameL.error = it; ok = false }
                ProjectValidator.packageError(p)?.let { pkgL.error = it; ok = false }
                if (mn == null) { minL.error = "Enter a number"; ok = false }
                if (tg == null) { targetL.error = "Enter a number"; ok = false }
                if (mn != null && tg != null) ProjectValidator.sdkError(mn, tg)?.let { targetL.error = it; ok = false }
                if (!ok) return@setOnClickListener
                dialog.dismiss()
                create(NewProjectSpec(n, p, chosenLanguage, mn!!, tg!!, chosenTemplate))
            }
        }
        dialog.show()
    }

    private fun create(spec: NewProjectSpec) {
        busy(true)
        Background.run({ repo.create(spec) }) { r ->
            busy(false)
            when (val res = r.getOrNull()) {
                is Op.Ok -> { reload(); open(res.value) }
                is Op.Err -> toast(res.message)
                null -> toast("Project creation failed: ${r.exceptionOrNull()?.message}")
            }
        }
    }

    // ------------------------------------------------------------------ import

    private fun showImportChoice() {
        MaterialAlertDialogBuilder(requireContext()).setTitle("Import project")
            .setItems(arrayOf("From a folder", "From a ZIP file")) { _, which ->
                if (which == 0) pickTree.launch(null) else pickZip.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
            }.setNegativeButton("Cancel", null).show()
    }

    private fun importTree(uri: Uri) {
        val ctx = requireContext().applicationContext
        val tree = DocumentFile.fromTreeUri(ctx, uri)
        if (tree == null) { toast("Could not read that folder."); return }
        busy(true)
        Background.run({
            val temp = repo.newTempDir()
            try {
                copyDocument(ctx, tree, temp, 0)
                repo.importDirectory(temp, tree.name ?: "Imported project")
            } catch (e: Exception) {
                temp.deleteRecursively(); Op.Err("Import failed: ${e.message}")
            }
        }) { r -> finishImport(r) }
    }

    private fun copyDocument(ctx: android.content.Context, src: DocumentFile, dest: File, depth: Int) {
        if (depth > 40) throw IllegalStateException("Folder structure is too deep")
        for (child in src.listFiles()) {
            val name = child.name ?: continue
            if (name == "build" && child.isDirectory) continue
            val out = File(dest, name)
            if (child.isDirectory) { out.mkdirs(); copyDocument(ctx, child, out, depth + 1) }
            else ctx.contentResolver.openInputStream(child.uri)?.use { input -> FileOutputStream(out).use { input.copyTo(it) } }
        }
    }

    private fun importZip(uri: Uri) {
        val ctx = requireContext().applicationContext
        busy(true)
        Background.run({
            val temp = repo.newTempDir()
            val stream = ctx.contentResolver.openInputStream(uri)
            if (stream == null) { temp.deleteRecursively(); return@run Op.Err("Could not open the ZIP file.") }
            when (val ex = stream.use { ZipExtractor.extract(it, temp) }) {
                is Op.Err -> { temp.deleteRecursively(); Op.Err(ex.message) }
                is Op.Ok -> {
                    val base = DocumentFile.fromSingleUri(ctx, uri)?.name?.removeSuffix(".zip") ?: "Imported project"
                    repo.importDirectory(temp, base).also { if (it is Op.Err) temp.deleteRecursively() }
                }
            }
        }) { r -> finishImport(r) }
    }

    private fun finishImport(r: Result<Op<ProjectInfo>>) {
        busy(false)
        when (val res = r.getOrNull()) {
            is Op.Ok -> { toast("Imported \"${res.value.name}\"."); reload() }
            is Op.Err -> toast(res.message)
            null -> toast("Import failed: ${r.exceptionOrNull()?.message}")
        }
    }

    // ------------------------------------------------------------------ per-project actions

    private fun showMenu(anchor: View, info: ProjectInfo) {
        val m = PopupMenu(requireContext(), anchor, Gravity.END)
        listOf("Open", "Rename", "Duplicate", "Details", "Settings", "Delete").forEachIndexed { i, t -> m.menu.add(0, i, i, t) }
        m.setOnMenuItemClickListener {
            when (it.itemId) {
                0 -> open(info)
                1 -> rename(info)
                2 -> duplicate(info)
                3 -> details(info)
                4 -> settings(info)
                5 -> delete(info)
            }
            true
        }
        m.show()
    }

    private fun rename(info: ProjectInfo) {
        Dialogs.prompt(requireContext(), "Rename project", "Project name", info.name, "Rename",
            validate = { ProjectValidator.nameError(it) }) { n ->
            when (val r = repo.rename(info, n)) { is Op.Ok -> reload(); is Op.Err -> toast(r.message) }
        }
    }

    private fun duplicate(info: ProjectInfo) {
        busy(true)
        Background.run({ repo.duplicate(info) }) { r ->
            busy(false)
            when (val res = r.getOrNull()) { is Op.Ok -> { toast("Created \"${res.value.name}\"."); reload() }; is Op.Err -> toast(res.message); null -> toast("Duplicate failed.") }
        }
    }

    private fun delete(info: ProjectInfo) {
        Dialogs.confirm(requireContext(), "Delete \"${info.name}\"?",
            "The whole project folder and all its files will be deleted permanently. This cannot be undone.", "Delete") {
            busy(true)
            Background.run({ repo.delete(info, confirmed = true) }) { r ->
                busy(false)
                when (val res = r.getOrNull()) { is Op.Err -> toast(res.message); else -> {} }
                reload()
            }
        }
    }

    private fun details(info: ProjectInfo) {
        Background.run({ info.dir.walkTopDown().filter { it.isFile }.fold(0L to 0) { a, f -> (a.first + f.length()) to (a.second + 1) } }) { r ->
            val (bytes, count) = r.getOrDefault(0L to 0)
            Dialogs.info(requireContext(), info.name,
                "Package: ${info.packageName}\nLanguage: ${info.language.label}\nTemplate: ${info.template?.label ?: "imported / unknown"}\n" +
                    "Min SDK: ${info.minSdk}   Target SDK: ${info.targetSdk}\nCreated: ${Dialogs.date(info.createdAt)}\n" +
                    "Last opened: ${Dialogs.date(info.lastOpened)}\nFiles: $count (${Dialogs.size(bytes)})\nLocation: ${info.dir.absolutePath}")
        }
    }

    private fun settings(info: ProjectInfo) {
        val ctx = requireContext()
        val v = LayoutInflater.from(ctx).inflate(R.layout.dialog_new_project, null)
        listOf(R.id.name_layout, R.id.package_layout).forEach { v.findViewById<View>(it).visibility = View.GONE }
        v.findViewById<View>(R.id.template).let { (it.parent.parent as View).visibility = View.GONE }
        v.findViewById<View>(R.id.language).let { (it.parent.parent as View).visibility = View.GONE }
        val min = v.findViewById<TextInputEditText>(R.id.min_sdk).apply { setText(info.minSdk.toString()) }
        val target = v.findViewById<TextInputEditText>(R.id.target_sdk).apply { setText(info.targetSdk.toString()) }
        val targetL = v.findViewById<TextInputLayout>(R.id.target_layout)
        v.findViewById<TextView>(R.id.template_hint).text = "Also updates minSdk/targetSdk in build.gradle when the file uses a standard layout."
        val dialog = MaterialAlertDialogBuilder(ctx).setTitle("Project settings").setView(v)
            .setNegativeButton("Cancel", null).setPositiveButton("Save", null).create()
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val mn = min.text?.toString()?.toIntOrNull(); val tg = target.text?.toString()?.toIntOrNull()
                if (mn == null || tg == null) { targetL.error = "Enter numbers"; return@setOnClickListener }
                val err = ProjectValidator.sdkError(mn, tg)
                if (err != null) { targetL.error = err; return@setOnClickListener }
                dialog.dismiss()
                when (val r = repo.updateSdk(info, mn, tg, rewriteGradle = true)) { is Op.Ok -> reload(); is Op.Err -> toast(r.message) }
            }
        }
        dialog.show()
    }

    // ------------------------------------------------------------------ adapter

    private inner class Adapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private var items: List<ProjectInfo> = emptyList()
        fun submit(list: List<ProjectInfo>) { items = list; notifyDataSetChanged() }
        override fun getItemCount() = items.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
            object : RecyclerView.ViewHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_project, parent, false)) {}

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val info = items[position]
            val v = holder.itemView
            v.findViewById<TextView>(R.id.name).text = info.name
            v.findViewById<TextView>(R.id.meta).text =
                "${info.packageName} · ${info.language.label} · opened ${Dialogs.date(info.lastOpened)}"
            v.setOnClickListener { open(info) }
            v.findViewById<View>(R.id.more).setOnClickListener { showMenu(it, info) }
        }
    }

    override fun onDestroyView() {
        binding.list.adapter = null
        _binding = null
        super.onDestroyView()
    }
}
