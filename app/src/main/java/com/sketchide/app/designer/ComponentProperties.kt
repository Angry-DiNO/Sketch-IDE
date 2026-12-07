package com.sketchide.app.designer

import com.sketchide.app.util.Op

enum class PropKind { ID, TEXT, SIZE, DIMEN, SP, COLOR, ENUM, GRAVITY, NUMBER, INT, BOOL, FONT }

/**
 * One editable attribute. [default] is the value Android assumes when the attribute is absent; a
 * BOOL property set to its default is removed from the XML instead of being written.
 */
data class PropertyDef(
    val attr: String,
    val label: String,
    val kind: PropKind,
    val group: String,
    val options: List<String> = emptyList(),
    val default: String = "",
)

object ComponentProperties {
    const val BASIC = "Basic"
    const val LAYOUT = "Layout"
    const val TEXT = "Text"
    const val APPEARANCE = "Appearance"
    const val IMAGE = "Image"
    const val MARGIN = "Margin"
    const val PADDING = "Padding"
    val groupOrder = listOf(BASIC, LAYOUT, MARGIN, PADDING, TEXT, APPEARANCE, IMAGE)

    private val textLike = setOf(
        "TextView", "EditText", "Button", "CheckBox", "RadioButton", "Switch", "MaterialButton",
        "TextInputEditText", "AutoCompleteTextView", "SwitchCompat", "Chip", "MaterialSwitch",
    )
    private val editable = setOf("EditText", "TextInputEditText", "AutoCompleteTextView")
    private val checkable = setOf("CheckBox", "RadioButton", "Switch", "SwitchCompat", "MaterialSwitch", "Chip")
    private val imageLike = setOf("ImageView", "ImageButton", "FloatingActionButton")
    private val cardLike = setOf("MaterialCardView", "CardView")
    private val strokeLike = setOf("MaterialCardView", "MaterialButton", "Chip")
    private val fonts = listOf("", "sans-serif", "sans-serif-medium", "sans-serif-light", "serif", "monospace", "cursive")
    private val gravityTokens = setOf(
        "top", "bottom", "start", "end", "left", "right", "center", "center_vertical", "center_horizontal",
        "fill", "fill_vertical", "fill_horizontal", "clip_vertical", "clip_horizontal",
    )
    private val gravityOptions = listOf(
        "", "start", "end", "top", "bottom", "center", "center_horizontal", "center_vertical",
        "top|start", "top|end", "bottom|start", "bottom|end", "center|bottom",
    )
    private val sizeRegex = Regex("""^-?\d+(\.\d+)?(dp|dip|px|sp|pt|mm|in)$""")
    private val numberRegex = Regex("""^-?\d+(\.\d+)?$""")
    private val intRegex = Regex("""^-?\d+$""")
    private val colorRegex = Regex("""^#([0-9a-fA-F]{3,4}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})$""")
    private val attrNameRegex = Regex("""^([A-Za-z_][\w.\-]*:)?[A-Za-z_][\w.\-]*$""")

    fun defsFor(el: XmlElement): List<PropertyDef> {
        val tag = el.simpleName
        val d = ArrayList<PropertyDef>()
        val isLinear = tag == "LinearLayout" || tag == "RadioGroup"
        // ---- Basic
        d += PropertyDef("android:id", "ID", PropKind.ID, BASIC)
        d += PropertyDef("android:layout_width", "Width", PropKind.SIZE, BASIC, listOf("match_parent", "wrap_content"))
        d += PropertyDef("android:layout_height", "Height", PropKind.SIZE, BASIC, listOf("match_parent", "wrap_content"))
        d += PropertyDef("android:visibility", "Visibility", PropKind.ENUM, BASIC, listOf("visible", "invisible", "gone"))
        d += PropertyDef("android:enabled", "Enabled", PropKind.BOOL, BASIC, default = "true")
        d += PropertyDef("android:clickable", "Clickable", PropKind.BOOL, BASIC, default = "false")
        d += PropertyDef("android:focusable", "Focusable", PropKind.BOOL, BASIC, default = "false")
        d += PropertyDef("android:alpha", "Alpha (0–1)", PropKind.NUMBER, BASIC)
        d += PropertyDef("android:rotation", "Rotation (°)", PropKind.NUMBER, BASIC)
        // ---- Layout
        if (isLinear) d += PropertyDef("android:orientation", "Orientation", PropKind.ENUM, LAYOUT, listOf("horizontal", "vertical"))
        if (tag == "GridLayout") d += PropertyDef("android:columnCount", "Columns", PropKind.INT, LAYOUT)
        if (isLinear) d += PropertyDef("android:gravity", "Gravity", PropKind.GRAVITY, LAYOUT, gravityOptions)
        d += PropertyDef("android:layout_gravity", "Layout gravity", PropKind.GRAVITY, LAYOUT, gravityOptions)
        d += PropertyDef("android:layout_weight", "Weight", PropKind.NUMBER, LAYOUT)
        d += PropertyDef("android:minWidth", "Minimum width", PropKind.DIMEN, LAYOUT)
        d += PropertyDef("android:minHeight", "Minimum height", PropKind.DIMEN, LAYOUT)
        d += PropertyDef("android:layout_margin", "Margin (all)", PropKind.DIMEN, MARGIN)
        for (s in listOf("Start", "Top", "End", "Bottom")) d += PropertyDef("android:layout_margin$s", "Margin $s", PropKind.DIMEN, MARGIN)
        d += PropertyDef("android:padding", "Padding (all)", PropKind.DIMEN, PADDING)
        for (s in listOf("Start", "Top", "End", "Bottom")) d += PropertyDef("android:padding$s", "Padding $s", PropKind.DIMEN, PADDING)
        // ---- Text
        if (tag in textLike) {
            d += PropertyDef("android:text", "Text", PropKind.TEXT, TEXT)
            if (tag in editable) d += PropertyDef("android:hint", "Hint", PropKind.TEXT, TEXT)
            d += PropertyDef("android:textSize", "Text size", PropKind.SP, TEXT)
            d += PropertyDef("android:textColor", "Text color", PropKind.COLOR, TEXT)
            d += PropertyDef("android:textStyle", "Text style", PropKind.ENUM, TEXT, listOf("", "normal", "bold", "italic", "bold|italic"))
            d += PropertyDef("android:fontFamily", "Font family", PropKind.FONT, TEXT, fonts)
            d += PropertyDef("android:gravity", "Text gravity", PropKind.GRAVITY, TEXT, gravityOptions)
            d += PropertyDef("android:maxLines", "Max lines", PropKind.INT, TEXT)
            d += PropertyDef("android:singleLine", "Single line", PropKind.BOOL, TEXT, default = "false")
            if (tag in checkable) d += PropertyDef("android:checked", "Checked", PropKind.BOOL, TEXT, default = "false")
        }
        if (tag == "TextInputLayout") d += PropertyDef("android:hint", "Hint", PropKind.TEXT, TEXT)
        // ---- Appearance
        d += PropertyDef("android:background", "Background color / drawable", PropKind.COLOR, APPEARANCE)
        if (tag in cardLike) d += PropertyDef("app:cardCornerRadius", "Corner radius", PropKind.DIMEN, APPEARANCE)
        if (tag == "MaterialButton") d += PropertyDef("app:cornerRadius", "Corner radius", PropKind.DIMEN, APPEARANCE)
        if (tag in strokeLike) {
            d += PropertyDef("app:strokeColor", "Stroke color", PropKind.COLOR, APPEARANCE)
            d += PropertyDef("app:strokeWidth", "Stroke width", PropKind.DIMEN, APPEARANCE)
        }
        if (tag in cardLike) d += PropertyDef("app:cardElevation", "Card elevation", PropKind.DIMEN, APPEARANCE)
        d += PropertyDef("android:elevation", "Elevation", PropKind.DIMEN, APPEARANCE)
        if (tag in imageLike || tag in textLike && tag.endsWith("Button")) d += PropertyDef("app:backgroundTint", "Background tint", PropKind.COLOR, APPEARANCE)
        // ---- Image
        if (tag in imageLike) {
            d += PropertyDef("android:src", "Image source", PropKind.TEXT, IMAGE)
            if (tag != "FloatingActionButton") d += PropertyDef("android:scaleType", "Scale type", PropKind.ENUM, IMAGE,
                listOf("", "center", "centerCrop", "centerInside", "fitCenter", "fitXY"))
            d += PropertyDef("android:tint", "Image tint", PropKind.COLOR, IMAGE)
            d += PropertyDef("android:contentDescription", "Content description", PropKind.TEXT, IMAGE)
        }
        return d
    }

    /** Attributes present on [el] that no [defsFor] entry covers (namespace declarations excluded). */
    fun otherAttributes(el: XmlElement): List<XmlAttribute> {
        val known = defsFor(el).map { it.attr }.toSet()
        return el.attributes.filter { !it.name.startsWith("xmlns") && it.name !in known }
    }

    /**
     * Sets a raw attribute value for names not covered by [defsFor]. The prefix must be declared on
     * the root (app and tools are declared automatically). [value] null or blank removes it.
     */
    fun setRawAttribute(root: XmlElement, el: XmlElement, name: String, value: String?): Op<Unit> {
        if (!attrNameRegex.matches(name)) return Op.Err("\"$name\" is not a valid attribute name.")
        val prefix = name.substringBefore(':', "")
        if (prefix.isNotEmpty() && root.attr("xmlns:$prefix") == null) {
            if (prefix == "app" || prefix == "tools" || prefix == "android") LayoutOps.ensureNamespace(root, prefix)
            else return Op.Err("The namespace prefix \"$prefix\" is not declared on the root element.")
        }
        el.setAttr(name, if (value.isNullOrEmpty()) null else XmlEntities.encodeAttr(value))
        return Op.Ok(Unit)
    }

    /** Value shown in the properties panel for [def]. */
    fun displayValue(el: XmlElement, def: PropertyDef): String {
        val raw = el.attr(def.attr) ?: return ""
        return when (def.kind) {
            PropKind.ID -> raw.removePrefix("@+id/").removePrefix("@id/")
            PropKind.TEXT -> XmlEntities.decode(raw)
            else -> raw
        }
    }

    /**
     * Validates [input] for [def]. Returns the raw attribute value to store, null to remove the
     * attribute, or an error message.
     */
    fun normalize(def: PropertyDef, input: String): Op<String?> {
        val v = input.trim()
        if (v.isEmpty()) {
            return if (def.kind == PropKind.SIZE) Op.Err("${def.label} is required.") else Op.Ok(null)
        }
        return when (def.kind) {
            PropKind.ID -> Op.Ok(v)
            PropKind.TEXT -> Op.Ok(XmlEntities.encodeAttr(input))
            PropKind.SIZE ->
                if (v == "match_parent" || v == "wrap_content" || v == "fill_parent" || sizeRegex.matches(v) || v.startsWith("@dimen/"))
                    Op.Ok(v)
                else if (numberRegex.matches(v)) Op.Ok("${v}dp")
                else Op.Err("Use match_parent, wrap_content or a size like 16dp.")
            PropKind.DIMEN ->
                if (sizeRegex.matches(v) || v.startsWith("@dimen/")) Op.Ok(v)
                else if (numberRegex.matches(v)) Op.Ok("${v}dp")
                else Op.Err("Use a size like 16dp.")
            PropKind.SP ->
                if (sizeRegex.matches(v) || v.startsWith("@dimen/")) Op.Ok(v)
                else if (numberRegex.matches(v)) Op.Ok("${v}sp")
                else Op.Err("Use a size like 16sp.")
            PropKind.COLOR ->
                if (colorRegex.matches(v) || v.startsWith("@") || v.startsWith("?")) Op.Ok(v)
                else Op.Err("Use #RRGGBB, #AARRGGBB or @color/name.")
            PropKind.NUMBER ->
                if (!numberRegex.matches(v)) Op.Err("Enter a number.")
                else if (def.attr == "android:alpha" && v.toDouble() !in 0.0..1.0) Op.Err("Alpha must be between 0 and 1.")
                else Op.Ok(v)
            PropKind.INT -> if (intRegex.matches(v) && v.toLong() >= 0) Op.Ok(v) else Op.Err("Enter a whole number (0 or more).")
            PropKind.BOOL -> if (v == "true" || v == "false") Op.Ok(if (v == def.default) null else v) else Op.Err("Use true or false.")
            PropKind.FONT ->
                if (Regex("""^[@A-Za-z0-9_\-/]+$""").matches(v)) Op.Ok(v) else Op.Err("Use a font name such as sans-serif or @font/name.")
            PropKind.ENUM ->
                if (v in def.options || (def.attr == "android:textStyle" && v.split('|').all { it in setOf("bold", "italic", "normal") }))
                    Op.Ok(v)
                else Op.Err("Choose one of: ${def.options.filter { it.isNotEmpty() }.joinToString(", ")}.")
            PropKind.GRAVITY ->
                if (v.split('|').all { it.trim() in gravityTokens }) Op.Ok(v.split('|').joinToString("|") { it.trim() })
                else Op.Err("Use gravity values such as start, center or top|end.")
        }
    }

    /** Applies [input] to [el] for [def]; the caller handles IDs through [LayoutOps.renameId]. */
    fun apply(root: XmlElement, el: XmlElement, def: PropertyDef, input: String): Op<Unit> {
        if (def.kind == PropKind.ID) {
            return if (input.isBlank()) Op.Err("An ID cannot be empty.") else LayoutOps.renameId(root, el, input.trim())
        }
        return when (val n = normalize(def, input)) {
            is Op.Err -> n
            is Op.Ok -> {
                el.setAttr(def.attr, n.value)
                if (def.attr.startsWith("app:")) LayoutOps.ensureNamespace(root, "app")
                Op.Ok(Unit)
            }
        }
    }
}
