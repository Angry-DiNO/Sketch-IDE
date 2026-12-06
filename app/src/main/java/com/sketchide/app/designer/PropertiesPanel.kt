package com.sketchide.app.designer

import android.content.Context
import android.text.InputType
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.sketchide.app.R
import com.sketchide.app.util.dp
import com.sketchide.app.util.themeColor

/** Form for the selected view's attributes. Invalid input shows an error and changes nothing. */
class PropertiesPanel @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

    /** Applies a value; returns an error message, or null on success. */
    var onApply: ((PropertyDef, String) -> String?)? = null

    fun bind(element: XmlElement?) {
        removeAllViews()
        if (element == null) {
            addView(TextView(context).apply {
                text = "Select a component in the preview or the hierarchy to edit its properties."
                setTextColor(context.themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant))
            })
            return
        }
        var group = ""
        for (def in ComponentProperties.defsFor(element)) {
            if (def.group != group) {
                group = def.group
                addView(TextView(context).apply {
                    text = group
                    setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
                    setTextColor(context.themeColor(androidx.appcompat.R.attr.colorPrimary))
                    setPadding(0, dp(10), 0, dp(4))
                })
            }
            addView(field(element, def))
        }
    }

    private fun field(el: XmlElement, def: PropertyDef): View {
        val inflater = LayoutInflater.from(context)
        val current = ComponentProperties.displayValue(el, def)
        val useDropdown = def.options.isNotEmpty()
        if (!useDropdown) {
            val til = inflater.inflate(R.layout.item_prop_text, this, false) as TextInputLayout
            val edit = til.findViewById<TextInputEditText>(R.id.edit)
            til.hint = def.label
            edit.setText(current)
            if (def.kind == PropKind.NUMBER) edit.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
            var committed = current
            val commit = {
                val v = edit.text?.toString().orEmpty()
                if (v != committed) {
                    val err = onApply?.invoke(def, v)
                    til.error = err
                    if (err == null) {
                        committed = v
                    }
                }
            }
            edit.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_DONE) { commit(); edit.clearFocus() }; false }
            edit.setOnFocusChangeListener { _, focused -> if (!focused) commit() }
            return til
        }
        val til = inflater.inflate(R.layout.item_prop_dropdown, this, false) as TextInputLayout
        val auto = til.findViewById<MaterialAutoCompleteTextView>(R.id.auto)
        til.hint = def.label
        val labels = def.options.map { if (it.isEmpty()) NONE else it }
        auto.setAdapter(ArrayAdapter(context, android.R.layout.simple_list_item_1, labels))
        val editable = def.kind == PropKind.SIZE || def.kind == PropKind.GRAVITY
        if (!editable) auto.inputType = InputType.TYPE_NULL
        auto.setText(current, false)
        var committed = current
        val commit = { v: String ->
            val value = if (v == NONE) "" else v
            if (value != committed) {
                val err = onApply?.invoke(def, value)
                til.error = err
                if (err == null) committed = value
            }
        }
        auto.setOnItemClickListener { _, _, pos, _ -> commit(labels[pos]) }
        if (editable) {
            auto.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_DONE) { commit(auto.text.toString()); auto.clearFocus() }; false }
            auto.setOnFocusChangeListener { _, focused -> if (!focused) commit(auto.text.toString()) }
        }
        return til
    }

    private companion object { const val NONE = "(none)" }
}
