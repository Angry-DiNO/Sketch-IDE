package com.sketchide.app.ui

import android.content.Context
import android.text.InputType
import android.widget.FrameLayout
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.sketchide.app.util.dp
import java.text.DateFormat
import java.util.Date

/** Small shared dialog helpers. */
object Dialogs {
    fun prompt(
        context: Context, title: String, hint: String, initial: String = "", positive: String = "OK",
        validate: (String) -> String? = { null }, onOk: (String) -> Unit,
    ) {
        val til = TextInputLayout(context).apply { this.hint = hint }
        val edit = TextInputEditText(til.context).apply {
            setText(initial); setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT
            setSelection(0, initial.length)
        }
        til.addView(edit)
        val holder = FrameLayout(context).apply {
            val p = dp(20); setPadding(p, dp(8), p, 0); addView(til)
        }
        val dialog = MaterialAlertDialogBuilder(context).setTitle(title).setView(holder)
            .setNegativeButton("Cancel", null).setPositiveButton(positive, null).create()
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val v = edit.text?.toString().orEmpty()
                val err = validate(v)
                if (err != null) til.error = err else { dialog.dismiss(); onOk(v) }
            }
        }
        dialog.show()
    }

    fun confirm(context: Context, title: String, message: String, positive: String, onYes: () -> Unit) {
        MaterialAlertDialogBuilder(context).setTitle(title).setMessage(message)
            .setNegativeButton("Cancel", null).setPositiveButton(positive) { _, _ -> onYes() }.show()
    }

    fun info(context: Context, title: String, message: String) {
        MaterialAlertDialogBuilder(context).setTitle(title).setMessage(message).setPositiveButton("OK", null).show()
    }

    fun date(ms: Long): String =
        if (ms <= 0) "never" else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))

    fun size(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
        else -> "%.1f MB".format(bytes / 1024.0 / 1024.0)
    }
}
