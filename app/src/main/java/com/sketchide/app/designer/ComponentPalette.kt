package com.sketchide.app.designer

/**
 * One insertable component. [tag] is the XML element name written to the layout; [key] identifies the
 * palette entry (two entries may share a tag, e.g. horizontal and vertical LinearLayout).
 * [dependency] is a Gradle coordinate the project needs for the view to work at runtime, or null for
 * views that ship with the platform. [childTemplates] are default children added with the component.
 */
data class Component(
    val tag: String,
    val label: String,
    val category: String,
    val container: Boolean,
    val idBase: String,
    val defaults: List<Pair<String, String>>,
    val key: String = tag,
    val dependency: String? = null,
    val childTemplates: List<Component> = emptyList(),
)

object ComponentPalette {
    const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    const val APP_NS = "http://schemas.android.com/apk/res-auto"
    const val TOOLS_NS = "http://schemas.android.com/tools"

    const val LAYOUTS = "Layouts"
    const val ANDROIDX = "AndroidX"
    const val WIDGETS = "Widgets"
    const val MATERIAL = "Material Components"
    val categories = listOf(LAYOUTS, ANDROIDX, WIDGETS, MATERIAL)

    private const val W = "android:layout_width"
    private const val H = "android:layout_height"
    private const val WRAP = "wrap_content"
    private const val MATCH = "match_parent"
    private const val MATERIAL_DEP = "com.google.android.material:material"
    private const val PKG_M = "com.google.android.material."

    private val radio = { n: Int ->
        Component("RadioButton", "RadioButton", WIDGETS, false, "radioButton", listOf(W to WRAP, H to WRAP, "android:text" to "Option $n"))
    }

    val all: List<Component> = listOf(
        // ---- Layouts
        Component("LinearLayout", "LinearLayout (Horizontal)", LAYOUTS, true, "linearLayout",
            listOf(W to MATCH, H to WRAP, "android:orientation" to "horizontal"), key = "LinearLayout.H"),
        Component("LinearLayout", "LinearLayout (Vertical)", LAYOUTS, true, "linearLayout",
            listOf(W to MATCH, H to WRAP, "android:orientation" to "vertical")),
        Component("FrameLayout", "FrameLayout", LAYOUTS, true, "frameLayout", listOf(W to MATCH, H to WRAP)),
        Component("RelativeLayout", "RelativeLayout", LAYOUTS, true, "relativeLayout", listOf(W to MATCH, H to WRAP)),
        Component("ScrollView", "ScrollView", LAYOUTS, true, "scrollView", listOf(W to MATCH, H to WRAP)),
        Component("HorizontalScrollView", "HorizontalScrollView", LAYOUTS, true, "horizontalScrollView", listOf(W to MATCH, H to WRAP)),
        Component("TableLayout", "TableLayout", LAYOUTS, true, "tableLayout", listOf(W to MATCH, H to WRAP),
            childTemplates = listOf(Component("TableRow", "TableRow", LAYOUTS, true, "tableRow", listOf(W to MATCH, H to WRAP)))),
        Component("GridLayout", "GridLayout", LAYOUTS, true, "gridLayout",
            listOf(W to MATCH, H to WRAP, "android:columnCount" to "2")),
        Component("RadioGroup", "RadioGroup", LAYOUTS, true, "radioGroup",
            listOf(W to WRAP, H to WRAP, "android:orientation" to "vertical"),
            childTemplates = listOf(radio(1), radio(2))),
        // ---- AndroidX
        Component("androidx.cardview.widget.CardView", "CardView", ANDROIDX, true, "cardView",
            listOf(W to MATCH, H to WRAP, "android:layout_margin" to "8dp", "app:cardCornerRadius" to "8dp", "app:cardElevation" to "4dp"),
            dependency = MATERIAL_DEP),
        Component("androidx.recyclerview.widget.RecyclerView", "RecyclerView", ANDROIDX, false, "recyclerView",
            listOf(W to MATCH, H to "200dp"), dependency = "androidx.recyclerview:recyclerview"),
        Component("androidx.viewpager.widget.ViewPager", "ViewPager", ANDROIDX, false, "viewPager",
            listOf(W to MATCH, H to "200dp"), dependency = "androidx.viewpager:viewpager"),
        Component(PKG_M + "tabs.TabLayout", "TabLayout", ANDROIDX, false, "tabLayout",
            listOf(W to MATCH, H to WRAP), dependency = MATERIAL_DEP),
        Component(PKG_M + "bottomnavigation.BottomNavigationView", "BottomNavigationView", ANDROIDX, false, "bottomNavigation",
            listOf(W to MATCH, H to WRAP), dependency = MATERIAL_DEP),
        Component("androidx.swiperefreshlayout.widget.SwipeRefreshLayout", "SwipeRefreshLayout", ANDROIDX, true, "swipeRefresh",
            listOf(W to MATCH, H to MATCH), dependency = "androidx.swiperefreshlayout:swiperefreshlayout"),
        // ---- Widgets
        Component("TextView", "TextView", WIDGETS, false, "textView", listOf(W to WRAP, H to WRAP, "android:text" to "TextView")),
        Component("EditText", "EditText", WIDGETS, false, "editText",
            listOf(W to MATCH, H to WRAP, "android:hint" to "Enter text", "android:inputType" to "text")),
        Component("Button", "Button", WIDGETS, false, "button", listOf(W to WRAP, H to WRAP, "android:text" to "Button")),
        Component("ImageView", "ImageView", WIDGETS, false, "imageView",
            listOf(W to WRAP, H to WRAP, "android:src" to "@android:drawable/ic_menu_gallery", "android:contentDescription" to "Image")),
        Component("ImageButton", "ImageButton", WIDGETS, false, "imageButton",
            listOf(W to WRAP, H to WRAP, "android:src" to "@android:drawable/ic_menu_add", "android:contentDescription" to "Button")),
        Component("CheckBox", "CheckBox", WIDGETS, false, "checkBox", listOf(W to WRAP, H to WRAP, "android:text" to "CheckBox")),
        Component("RadioButton", "RadioButton", WIDGETS, false, "radioButton", listOf(W to WRAP, H to WRAP, "android:text" to "RadioButton")),
        Component("Switch", "Switch", WIDGETS, false, "switch1", listOf(W to WRAP, H to WRAP, "android:text" to "Switch")),
        Component("ProgressBar", "ProgressBar", WIDGETS, false, "progressBar", listOf(W to WRAP, H to WRAP)),
        Component("SeekBar", "SeekBar", WIDGETS, false, "seekBar", listOf(W to MATCH, H to WRAP, "android:progress" to "40")),
        Component("RatingBar", "RatingBar", WIDGETS, false, "ratingBar", listOf(W to WRAP, H to WRAP, "android:numStars" to "5", "android:rating" to "3")),
        Component("Spinner", "Spinner", WIDGETS, false, "spinner", listOf(W to MATCH, H to WRAP)),
        Component("WebView", "WebView", WIDGETS, false, "webView", listOf(W to MATCH, H to "200dp")),
        // ---- Material Components
        Component(PKG_M + "button.MaterialButton", "MaterialButton", MATERIAL, false, "materialButton",
            listOf(W to WRAP, H to WRAP, "android:text" to "Button"), dependency = MATERIAL_DEP),
        Component(PKG_M + "textfield.TextInputLayout", "TextInputLayout", MATERIAL, true, "textInputLayout",
            listOf(W to MATCH, H to WRAP, "android:hint" to "Label"), dependency = MATERIAL_DEP,
            childTemplates = listOf(Component(PKG_M + "textfield.TextInputEditText", "TextInputEditText", MATERIAL, false, "textInputEditText",
                listOf(W to MATCH, H to WRAP), dependency = MATERIAL_DEP))),
        Component(PKG_M + "textfield.TextInputEditText", "TextInputEditText", MATERIAL, false, "textInputEditText",
            listOf(W to MATCH, H to WRAP, "android:hint" to "Enter text"), dependency = MATERIAL_DEP),
        Component(PKG_M + "card.MaterialCardView", "MaterialCardView", MATERIAL, true, "materialCardView",
            listOf(W to MATCH, H to WRAP, "android:layout_margin" to "8dp"), dependency = MATERIAL_DEP),
        Component(PKG_M + "floatingactionbutton.FloatingActionButton", "FloatingActionButton", MATERIAL, false, "fab",
            listOf(W to WRAP, H to WRAP, "android:src" to "@android:drawable/ic_input_add", "android:contentDescription" to "Add"),
            dependency = MATERIAL_DEP),
        Component(PKG_M + "chip.Chip", "Chip", MATERIAL, false, "chip",
            listOf(W to WRAP, H to WRAP, "android:text" to "Chip"), dependency = MATERIAL_DEP),
        Component(PKG_M + "chip.ChipGroup", "ChipGroup", MATERIAL, true, "chipGroup",
            listOf(W to MATCH, H to WRAP), dependency = MATERIAL_DEP,
            childTemplates = listOf(1, 2).map {
                Component(PKG_M + "chip.Chip", "Chip", MATERIAL, false, "chip", listOf(W to WRAP, H to WRAP, "android:text" to "Chip $it"), dependency = MATERIAL_DEP)
            }),
        Component(PKG_M + "appbar.MaterialToolbar", "MaterialToolbar", MATERIAL, false, "toolbar",
            listOf(W to MATCH, H to "?attr/actionBarSize", "app:title" to "Title"), dependency = MATERIAL_DEP),
        Component(PKG_M + "navigation.NavigationView", "NavigationView", MATERIAL, false, "navigationView",
            listOf(W to WRAP, H to MATCH), dependency = MATERIAL_DEP),
    )

    /** First palette entry for an XML tag (kept for existing callers). */
    fun byTag(tag: String): Component? = all.firstOrNull { it.tag == tag }
    fun byKey(key: String): Component? = all.firstOrNull { it.key == key }

    /** Tags that can hold children in the designer (simple names). */
    private val containerTags = setOf(
        "LinearLayout", "FrameLayout", "RelativeLayout", "ScrollView", "HorizontalScrollView", "NestedScrollView",
        "MaterialCardView", "CardView", "ConstraintLayout", "CoordinatorLayout", "RadioGroup", "TableLayout", "TableRow",
        "GridLayout", "ChipGroup", "TextInputLayout", "SwipeRefreshLayout",
    )
    private val singleChildTags = setOf("ScrollView", "HorizontalScrollView", "NestedScrollView", "TextInputLayout", "SwipeRefreshLayout")

    fun isContainer(el: XmlElement): Boolean = el.simpleName in containerTags
    fun isSingleChild(el: XmlElement): Boolean = el.simpleName in singleChildTags

    /** Components whose [Component.dependency] is not mentioned in the given Gradle file text. */
    fun missingDependency(component: Component, gradleText: String?): String? {
        val dep = component.dependency ?: return null
        if (gradleText == null) return null
        return if (gradleText.contains(dep)) null else dep
    }

    /** A custom view tag such as `com.example.MyView` (must look like a qualified class name). */
    fun customTagError(tag: String): String? = when {
        tag.isBlank() -> "Enter a class name."
        !Regex("""^[A-Za-z_][A-Za-z0-9_]*(\.[A-Za-z_][A-Za-z0-9_]*)+$""").matches(tag) ->
            "Use a fully qualified class name such as com.example.MyView."
        else -> null
    }

    fun customTag(key: String): String? = key.removePrefix("custom:").takeIf { key.startsWith("custom:") && customTagError(it) == null }

    fun customComponent(tag: String): Component =
        Component(tag, tag.substringAfterLast('.'), "Custom", false,
            tag.substringAfterLast('.').replaceFirstChar { it.lowercase() },
            listOf("android:layout_width" to WRAP, "android:layout_height" to WRAP), key = "custom:$tag")
}
