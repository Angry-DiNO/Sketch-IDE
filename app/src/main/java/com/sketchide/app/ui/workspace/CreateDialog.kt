package com.sketchide.app.ui.workspace

import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.sketchide.app.R
import com.sketchide.app.file.FileOperations
import com.sketchide.app.file.FolderChoices
import com.sketchide.app.util.Op
import java.io.File

/** New File / New Folder dialog with an explicit, changeable destination folder inside the project. */
object CreateDialog {

    fun show(
        context: Context, root: File, ops: FileOperations, folder: Boolean, defaultDestination: File,
        onCreated: (File) -> Unit,
    ) {
        val v = LayoutInflater.from(context).inflate(R.layout.dialog_create_item, null)
        val nameL = v.findViewById<TextInputLayout>(R.id.name_layout)
        val name = v.findViewById<TextInputEditText>(R.id.name)
        val destView = v.findViewById<TextView>(R.id.dest)
        val preview = v.findViewById<TextView>(R.id.preview)
        val browse = v.findViewById<MaterialButton>(R.id.browse)
        val kind = if (folder) "Folder" else "File"
        nameL.hint = "$kind name"

        var dest = if (defaultDestination.isDirectory && ops.isInside(defaultDestination)) defaultDestination else root

        fun renderDest() {
            val label = FolderChoices.labelFor(root, dest)
            destView.text = label
            val n = name.text?.toString().orEmpty().trim()
            preview.text = "Will be created at: $label${if (n.isEmpty()) "…" else n}"
        }
        renderDest()
        name.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { nameL.error = null; renderDest() }
        })
        browse.setOnClickListener {
            val choices = FolderChoices.list(root)
            val checked = choices.indexOfFirst { it.dir.canonicalPath == dest.canonicalPath }
            MaterialAlertDialogBuilder(context).setTitle("Choose destination folder")
                .setSingleChoiceItems(choices.map { it.label }.toTypedArray(), checked) { d, i ->
                    dest = choices[i].dir; d.dismiss(); renderDest()
                }
                .setNegativeButton("Cancel", null).show()
        }

        val dialog = MaterialAlertDialogBuilder(context).setTitle("New $kind").setView(v)
            .setNegativeButton("Cancel", null).setPositiveButton("Create", null).create()
        dialog.setOnShowListener {
            name.requestFocus()
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val n = name.text?.toString().orEmpty()
                val r = if (folder) ops.createFolder(dest, n) else ops.createFile(dest, n)
                when (r) {
                    is Op.Err -> nameL.error = r.message
                    is Op.Ok -> { dialog.dismiss(); onCreated(r.value) }
                }
            }
        }
        dialog.show()
    }
}
