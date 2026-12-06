package com.sketchide.app.designer

import com.sketchide.app.util.Op

enum class PropKind { ID, TEXT, SIZE, DIMEN, SP, COLOR, ENUM, GRAVITY, NUMBER }

data class PropertyDef(
    val attr: String,
    val label: String,
    val kind: PropKind,
    val group: String,
    val options: List<String> = emptyList(),
)

object ComponentProperties {
    private val textLike = setOf(
        "TextView", "EditText", "Button", "CheckBox", "RadioButton", "Switch", "MaterialButton",
        "TextInputEditText", "AutoCompleteTextView", "SwitchCompat", "RadioGroup",
    )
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
    private val colorRegex = Regex("""^#([0-9a-fA-F]{3,4}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})$""")

    fun defsFor(el: XmlElement): List<PropertyDef> {
        val tag = el.simpleName
        val defs = ArrayList<PropertyDef>()
        defs += PropertyDef("android:id", "ID", PropKind.ID, "Basic")
        defs += PropertyDef("android:layout_width", "Width", PropKind.SIZE, "Basic", listOf("match_parent", "wrap_content"))
        defs += PropertyDef("android:layout_height", "Height", PropKind.SIZE, "Basic", listOf("match_parent", "wrap_content"))
        if (tag in textLike && tag != "RadioGroup") {
            defs += PropertyDef("android:text", "Text", PropKind.TEXT, "Text")
            if (tag == "EditText" || tag == "TextInputEditText") defs += PropertyDef("android:hint", "Hint", PropKind.TEXT, "Text")
            defs += PropertyDef("android:textSize", "Text size", PropKind.SP, "Text")
            defs += PropertyDef("android:textColor", "Text color", PropKind.COLOR, "Text")
            defs += PropertyDef("android:textStyle", "Text style", PropKind.ENUM, "Text", listOf("", "normal", "bold", "italic", "bold|italic"))
            defs += PropertyDef("android:gravity", "Gravity", PropKind.GRAVITY, "Text", gravityOptions)
            if (tag == "CheckBox" || tag == "RadioButton" || tag == "Switch" || tag == "SwitchCompat") {
                defs += PropertyDef("android:checked", "Checked", PropKind.ENUM, "Text", listOf("", "true", "false"))
            }
        }
        if (tag == "LinearLayout" || tag == "RadioGroup") {
            defs += PropertyDef("android:orientation", "Orientation", PropKind.ENUM, "Layout", listOf("horizontal", "vertical"))
            defs += PropertyDef("android:gravity", "Gravity", PropKind.GRAVITY, "Layout", gravityOptions)
        }
        if (tag == "ImageView" || tag == "ImageButton") {
            defs += PropertyDef("android:src", "Source", PropKind.TEXT, "Image")
            defs += PropertyDef("android:scaleType", "Scale type", PropKind.ENUM, "Image",
                listOf("", "center", "centerCrop", "centerInside", "fitCenter", "fitXY"))
        }
        defs += PropertyDef("android:layout_gravity", "Layout gravity", PropKind.GRAVITY, "Layout", gravityOptions)
        defs += PropertyDef("android:layout_weight", "Weight", PropKind.NUMBER, "Layout")
        defs += PropertyDef("android:background", "Background", PropKind.COLOR, "Style")
        defs += PropertyDef("android:visibility", "Visibility", PropKind.ENUM, "Style", listOf("visible", "invisible", "gone"))
        defs += PropertyDef("android:layout_margin", "Margin (all)", PropKind.DIMEN, "Margin")
        for ((s, l) in listOf("Start" to "Start", "Top" to "Top", "End" to "End", "Bottom" to "Bottom")) {
            defs += PropertyDef("android:layout_margin$s", "Margin $l", PropKind.DIMEN, "Margin")
        }
        defs += PropertyDef("android:padding", "Padding (all)", PropKind.DIMEN, "Padding")
        for ((s, l) in listOf("Start" to "Start", "Top" to "Top", "End" to "End", "Bottom" to "Bottom")) {
            defs += PropertyDef("android:padding$s", "Padding $l", PropKind.DIMEN, "Padding")
        }
        return defs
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
                if (numberRegex.matches(v)) Op.Ok(v) else Op.Err("Enter a number.")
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
            is Op.Ok -> { el.setAttr(def.attr, n.value); Op.Ok(Unit) }
        }
    }
}
