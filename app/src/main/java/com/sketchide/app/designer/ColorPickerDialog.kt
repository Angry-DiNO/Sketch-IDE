package com.sketchide.app.designer

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.sketchide.app.util.dp
import com.sketchide.app.util.themeColor

/** Color chooser: preset swatches, the project's own colors and a hex field. */
object ColorPickerDialog {
    private val presets = intArrayOf(
        0xFF000000.toInt(), 0xFF424242.toInt(), 0xFF9E9E9E.toInt(), 0xFFFFFFFF.toInt(),
        0xFFB71C1C.toInt(), 0xFFE53935.toInt(), 0xFFFF7043.toInt(), 0xFFFFA000.toInt(),
        0xFFFBC02D.toInt(), 0xFF7CB342.toInt(), 0xFF2E7D32.toInt(), 0xFF00897B.toInt(),
        0xFF00ACC1.toInt(), 0xFF1E88E5.toInt(), 0xFF3949AB.toInt(), 0xFF5E35B1.toInt(),
        0xFF8E24AA.toInt(), 0xFFD81B60.toInt(), 0xFF6D4C41.toInt(), 0xFF546E7A.toInt(),
    )

    fun hex(c: Int): String = "#%06X".format(c and 0xFFFFFF)

    private fun swatch(context: Context, color: Int, size: Int): View = View(context).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL; setColor(color)
            setStroke(context.dp(1), context.themeColor(com.google.android.material.R.attr.colorOutline, 0xFF888888.toInt()))
        }
    }

    /** [onPick] receives `#RRGGBB`/`#AARRGGBB`, `@color/name`, or "" to clear the value. */
    fun show(context: Context, title: String, current: String, res: ProjectResources, onPick: (String) -> Unit) {
        fun dp(v: Int) = context.dp(v)
        val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val til = TextInputLayout(context, null, com.google.android.material.R.attr.textInputOutlinedStyle).apply { hint = "Color (#RRGGBB or @color/name)" }
        val hexField = TextInputEditText(til.context).apply { setText(current); setSingleLine() }
        til.addView(hexField)
        content.addView(til)
        val preview = View(context)
        content.addView(preview, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(28)).also { it.topMargin = dp(8) })

        fun resolve(v: String): Int? = ColorParser.parse(v.trim(), res)
        fun showPreview() {
            val c = resolve(hexField.text?.toString().orEmpty())
            preview.background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat(); setColor(c ?: Color.TRANSPARENT)
                setStroke(dp(1), context.themeColor(com.google.android.material.R.attr.colorOutline, 0xFF888888.toInt()))
            }
        }
        hexField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { til.error = null; showPreview() }
        })
        showPreview()

        val grid = GridLayout(context).apply { columnCount = 5; setPadding(0, dp(12), 0, 0) }
        for (c in presets) {
            val sw = swatch(context, c, dp(40))
            sw.contentDescription = hex(c)
            sw.setOnClickListener { hexField.setText(hex(c)); hexField.setSelection(hexField.length()) }
            grid.addView(sw, GridLayout.LayoutParams().also { it.width = dp(44); it.height = dp(44); it.setMargins(dp(4), dp(4), dp(4), dp(4)) })
        }
        content.addView(grid)

        if (res.colors.isNotEmpty()) {
            content.addView(TextView(context).apply {
                text = "Project colors"; setPadding(0, dp(12), 0, dp(4))
                setTextColor(context.themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant))
            })
            for ((name, _) in res.colors.entries.take(40)) {
                val ref = "@color/$name"
                content.addView(TextView(context).apply {
                    text = "  $name"; minHeight = dp(44); gravity = android.view.Gravity.CENTER_VERTICAL
                    setTextColor(context.themeColor(com.google.android.material.R.attr.colorOnSurface))
                    val c = resolve(ref)
                    if (c != null) setCompoundDrawablesWithIntrinsicBounds(GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(c); setSize(dp(20), dp(20)) }, null, null, null)
                    compoundDrawablePadding = dp(8)
                    setOnClickListener { hexField.setText(ref); hexField.setSelection(hexField.length()) }
                })
            }
        }

        val dialog = MaterialAlertDialogBuilder(context).setTitle(title).setView(ScrollView(context).apply { addView(content) })
            .setNegativeButton("Cancel", null).setNeutralButton("Clear") { _, _ -> onPick("") }
            .setPositiveButton("OK", null).create()
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val v = hexField.text?.toString().orEmpty().trim()
                if (v.isNotEmpty() && resolve(v) == null) { til.error = "Use #RRGGBB, #AARRGGBB or an existing @color/name."; return@setOnClickListener }
                dialog.dismiss(); onPick(v)
            }
        }
        dialog.show()
    }
}
