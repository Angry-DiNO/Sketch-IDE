package com.sketchide.app.designer

data class Component(
    val tag: String,
    val label: String,
    val category: String,
    val container: Boolean,
    val idBase: String,
    val defaults: List<Pair<String, String>>,
)

object ComponentPalette {
    const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    private const val W = "android:layout_width"
    private const val H = "android:layout_height"
    private const val WRAP = "wrap_content"
    private const val MATCH = "match_parent"

    val all: List<Component> = listOf(
        Component("LinearLayout", "LinearLayout", "Layouts", true, "linearLayout",
            listOf(W to MATCH, H to WRAP, "android:orientation" to "vertical")),
        Component("FrameLayout", "FrameLayout", "Layouts", true, "frameLayout", listOf(W to MATCH, H to WRAP)),
        Component("RelativeLayout", "RelativeLayout", "Layouts", true, "relativeLayout", listOf(W to MATCH, H to WRAP)),
        Component("ScrollView", "ScrollView", "Layouts", true, "scrollView", listOf(W to MATCH, H to WRAP)),
        Component("com.google.android.material.card.MaterialCardView", "CardView", "Layouts", true, "cardView",
            listOf(W to MATCH, H to WRAP, "android:layout_margin" to "8dp")),
        Component("TextView", "TextView", "Widgets", false, "textView",
            listOf(W to WRAP, H to WRAP, "android:text" to "TextView")),
        Component("EditText", "EditText", "Widgets", false, "editText",
            listOf(W to MATCH, H to WRAP, "android:hint" to "Enter text", "android:inputType" to "text")),
        Component("Button", "Button", "Widgets", false, "button",
            listOf(W to WRAP, H to WRAP, "android:text" to "Button")),
        Component("ImageView", "ImageView", "Widgets", false, "imageView",
            listOf(W to WRAP, H to WRAP, "android:src" to "@android:drawable/ic_menu_gallery",
                "android:contentDescription" to "Image")),
        Component("ImageButton", "ImageButton", "Widgets", false, "imageButton",
            listOf(W to WRAP, H to WRAP, "android:src" to "@android:drawable/ic_menu_add",
                "android:contentDescription" to "Button")),
        Component("CheckBox", "CheckBox", "Widgets", false, "checkBox",
            listOf(W to WRAP, H to WRAP, "android:text" to "CheckBox")),
        Component("RadioButton", "RadioButton", "Widgets", false, "radioButton",
            listOf(W to WRAP, H to WRAP, "android:text" to "RadioButton")),
        Component("Switch", "Switch", "Widgets", false, "switch1",
            listOf(W to WRAP, H to WRAP, "android:text" to "Switch")),
        Component("ProgressBar", "ProgressBar", "Widgets", false, "progressBar",
            listOf(W to WRAP, H to WRAP)),
    )

    fun byTag(tag: String): Component? = all.firstOrNull { it.tag == tag }

    /** Tags that can hold children in the designer. */
    private val containerTags = setOf(
        "LinearLayout", "FrameLayout", "RelativeLayout", "ScrollView", "HorizontalScrollView",
        "MaterialCardView", "CardView", "ConstraintLayout", "CoordinatorLayout", "RadioGroup", "TableLayout", "TableRow",
    )
    private val singleChildTags = setOf("ScrollView", "HorizontalScrollView")

    fun isContainer(el: XmlElement): Boolean = el.simpleName in containerTags
    fun isSingleChild(el: XmlElement): Boolean = el.simpleName in singleChildTags
}
