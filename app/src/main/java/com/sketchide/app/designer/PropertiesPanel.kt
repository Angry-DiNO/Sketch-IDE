package com.sketchide.app.designer

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.sketchide.app.R
import com.sketchide.app.util.dp
import com.sketchide.app.util.themeColor

/**
 * Inspector form for the selected view. Sections: Recent, Basic, Layout, Margin, Padding, Text,
 * Appearance, Image and Other attributes. Only properties that apply to the component are listed.
 * Invalid input shows an error under the field and changes nothing.
 */
class PropertiesPanel @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

    /** Applies a value; returns an error message, or null on success. */
    var onApply: ((PropertyDef, String) -> String?)? = null
    /** Sets/removes an attribute that has no property definition; returns an error or null. */
    var onApplyRaw: ((String, String?) -> String?)? = null
    var resources: ProjectResources = ProjectResources.EMPTY
    var recentAttrs: List<String> = emptyList()

    private val openSections = hashSetOf(ComponentProperties.BASIC)

    fun bind(element: XmlElement?) {
        removeAllViews()
        if (element == null) {
            addView(TextView(context).apply {
                text = "Select a component in the preview or the hierarchy to edit its properties."
                setTextColor(context.themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant))
            })
            return
        }
        val defs = ComponentProperties.defsFor(element)
        val recent = recentAttrs.mapNotNull { a -> defs.firstOrNull { it.attr == a } }.take(5)
        if (recent.isNotEmpty()) section("Recently used", recent.map { field(element, it) }, "recent")
        for (group in ComponentProperties.groupOrder) {
            val g = defs.filter { it.group == group }
            if (g.isNotEmpty()) section(group, g.map { field(element, it) }, group)
        }
        section("Other attributes", otherFields(element), "other")
    }

    private fun section(title: String, fields: List<View>, id: String) {
        val body = LinearLayout(context).apply { orientation = VERTICAL }
        fields.forEach { body.addView(it) }
        val open = id in openSections
        body.visibility = if (open) View.VISIBLE else View.GONE
        val header = LayoutInflater.from(context).inflate(R.layout.item_palette_header, this, false)
        header.findViewById<TextView>(R.id.title).text = title
        header.findViewById<TextView>(R.id.count).text = ""
        val chevron = header.findViewById<ImageView>(R.id.chevron)
        chevron.rotation = if (open) 90f else 0f
        header.setOnClickListener {
            val nowOpen = body.visibility != View.VISIBLE
            body.visibility = if (nowOpen) View.VISIBLE else View.GONE
            chevron.rotation = if (nowOpen) 90f else 0f
            if (nowOpen) openSections += id else openSections -= id
        }
        addView(header)
        addView(body)
    }

    // ------------------------------------------------------------------ fields

    private fun field(el: XmlElement, def: PropertyDef): View = when {
        def.kind == PropKind.BOOL -> boolField(el, def)
        def.kind == PropKind.COLOR -> colorField(el, def)
        def.options.isNotEmpty() -> dropdownField(el, def)
        else -> textField(el, def)
    }

    private fun inflate(layout: Int) = LayoutInflater.from(context).inflate(layout, this, false) as TextInputLayout

    private fun textField(el: XmlElement, def: PropertyDef): View {
        val til = inflate(R.layout.item_prop_text)
        val edit = til.findViewById<TextInputEditText>(R.id.edit)
        til.hint = def.label
        val current = ComponentProperties.displayValue(el, def)
        edit.setText(current)
        edit.inputType = when (def.kind) {
            PropKind.NUMBER -> InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
            PropKind.INT -> InputType.TYPE_CLASS_NUMBER
            else -> InputType.TYPE_CLASS_TEXT
        }
        bindCommit(til, edit, current) { v -> onApply?.invoke(def, v) }
        return til
    }

    private fun dropdownField(el: XmlElement, def: PropertyDef): View {
        val til = inflate(R.layout.item_prop_dropdown)
        val auto = til.findViewById<MaterialAutoCompleteTextView>(R.id.auto)
        til.hint = def.label
        val labels = def.options.map { if (it.isEmpty()) NONE else it }
        auto.setAdapter(ArrayAdapter(context, android.R.layout.simple_list_item_1, labels))
        val free = def.kind == PropKind.SIZE || def.kind == PropKind.GRAVITY || def.kind == PropKind.FONT
        if (!free) auto.inputType = InputType.TYPE_NULL
        val current = ComponentProperties.displayValue(el, def)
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
        if (free) {
            auto.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_DONE) { commit(auto.text.toString()); auto.clearFocus() }; false }
            auto.setOnFocusChangeListener { _, focused -> if (!focused) commit(auto.text.toString()) }
        }
        return til
    }

    private fun boolField(el: XmlElement, def: PropertyDef): View {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(48)
        }
        row.addView(TextView(context).apply {
            text = def.label
            setTextColor(context.themeColor(com.google.android.material.R.attr.colorOnSurface))
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        val raw = ComponentProperties.displayValue(el, def)
        val sw = MaterialSwitch(context).apply { isChecked = (if (raw.isEmpty()) def.default else raw) == "true" }
        sw.setOnCheckedChangeListener { _, on ->
            val err = onApply?.invoke(def, on.toString())
            if (err != null) {
                sw.setOnCheckedChangeListener(null); sw.isChecked = !on
                MaterialAlertDialogBuilder(context).setMessage(err).setPositiveButton("OK", null).show()
            }
        }
        row.addView(sw)
        return row
    }

    private fun colorField(el: XmlElement, def: PropertyDef): View {
        val til = inflate(R.layout.item_prop_text)
        val edit = til.findViewById<TextInputEditText>(R.id.edit)
        til.hint = def.label
        val current = ComponentProperties.displayValue(el, def)
        edit.setText(current)
        fun swatch(value: String) {
            val c = ColorParser.parse(value, resources)
            if (c == null) { til.startIconDrawable = null; return }
            til.startIconDrawable = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(c); setSize(dp(24), dp(24)) }
            til.setStartIconTintList(null)
        }
        swatch(current)
        til.endIconMode = TextInputLayout.END_ICON_CUSTOM
        til.setEndIconDrawable(R.drawable.ic_edit)
        til.endIconContentDescription = "Pick color"
        var apply: (String) -> Unit = {}
        val committedHolder = arrayOf(current)
        apply = { v ->
            if (v != committedHolder[0]) {
                val err = onApply?.invoke(def, v)
                til.error = err
                if (err == null) { committedHolder[0] = v; swatch(v) }
            }
        }
        til.setEndIconOnClickListener {
            ColorPickerDialog.show(context, def.label, edit.text?.toString().orEmpty(), resources) { picked ->
                edit.setText(picked); apply(picked)
            }
        }
        edit.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_DONE) { apply(edit.text?.toString().orEmpty()); edit.clearFocus() }; false }
        edit.setOnFocusChangeListener { _, focused -> if (!focused) apply(edit.text?.toString().orEmpty()) }
        return til
    }

    private fun bindCommit(til: TextInputLayout, edit: TextInputEditText, initial: String, apply: (String) -> String?) {
        var committed = initial
        val commit = {
            val v = edit.text?.toString().orEmpty()
            if (v != committed) {
                val err = apply(v)
                til.error = err
                if (err == null) committed = v
            }
        }
        edit.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_DONE) { commit(); edit.clearFocus() }; false }
        edit.setOnFocusChangeListener { _, focused -> if (!focused) commit() }
    }

    // ------------------------------------------------------------------ other attributes

    private fun otherFields(el: XmlElement): List<View> {
        val out = ArrayList<View>()
        for (a in ComponentProperties.otherAttributes(el)) {
            val til = inflate(R.layout.item_prop_text)
            val edit = til.findViewById<TextInputEditText>(R.id.edit)
            til.hint = a.name
            val shown = XmlEntities.decode(a.value)
            edit.setText(shown)
            bindCommit(til, edit, shown) { v -> onApplyRaw?.invoke(a.name, v) }
            out += til
        }
        out += com.google.android.material.button.MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Add attribute"
            minHeight = dp(48)
            setOnClickListener { addAttributeDialog() }
        }
        return out
    }

    private fun addAttributeDialog() {
        val box = LinearLayout(context).apply { orientation = VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val nameL = TextInputLayout(context, null, com.google.android.material.R.attr.textInputOutlinedStyle).apply { hint = "Attribute (e.g. android:tag)" }
        val name = TextInputEditText(nameL.context).apply { setSingleLine() }
        nameL.addView(name)
        val valueL = TextInputLayout(context, null, com.google.android.material.R.attr.textInputOutlinedStyle).apply { hint = "Value" }
        val value = TextInputEditText(valueL.context).apply { setSingleLine() }
        valueL.addView(value)
        box.addView(nameL); box.addView(valueL)
        val dialog = MaterialAlertDialogBuilder(context).setTitle("Add attribute").setView(box)
            .setNegativeButton("Cancel", null).setPositiveButton("Add", null).create()
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val n = name.text?.toString().orEmpty().trim()
                val v = value.text?.toString().orEmpty()
                if (v.isEmpty()) { valueL.error = "Enter a value."; return@setOnClickListener }
                val err = onApplyRaw?.invoke(n, v)
                if (err != null) nameL.error = err else dialog.dismiss()
            }
        }
        dialog.show()
    }

    private companion object { const val NONE = "(none)" }
}
