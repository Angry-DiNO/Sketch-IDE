package com.sketchide.app.designer

import android.content.Context
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.RelativeLayout
import android.widget.GridLayout
import android.widget.RatingBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TableLayout
import android.widget.TableRow
import android.widget.Switch
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.navigation.NavigationView
import com.google.android.material.tabs.TabLayout
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.google.android.material.card.MaterialCardView
import com.sketchide.app.R
import java.util.IdentityHashMap

class RenderResult(
    val root: View,
    val viewToNode: Map<View, XmlElement>,
    val nodeToView: Map<XmlElement, View>,
    val notes: List<String>,
)

/** Stand-in for elements the preview cannot draw. The element stays in the XML untouched. */
class PlaceholderView(context: Context, private val label: String) : View(context) {
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = 0xFF8A8D96.toInt()
        strokeWidth = 1.5f * resources.displayMetrics.density
        pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f)
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF5F6168.toInt() }

    override fun onMeasure(w: Int, h: Int) {
        val d = resources.displayMetrics.density
        setMeasuredDimension(resolveSize((96 * d).toInt(), w), resolveSize((40 * d).toInt(), h))
    }

    override fun onDraw(canvas: Canvas) {
        val inset = stroke.strokeWidth
        canvas.drawRect(inset, inset, width - inset, height - inset, stroke)
        text.textSize = minOf(height * 0.35f, 14f * resources.displayMetrics.density)
        text.textAlign = Paint.Align.CENTER
        canvas.drawText(label, width / 2f, height / 2f + text.textSize / 3, text)
    }
}

/**
 * Draws a layout tree with real Android views created from built-in widget classes only.
 * It never loads or runs project code. This is an approximation of the Android runtime:
 * custom views, most drawables and many attributes are not reproduced.
 */
class PreviewRenderer(private val ctx: Context, private val res: ProjectResources) {

    private val metrics = ctx.resources.displayMetrics
    private val viewToNode = IdentityHashMap<View, XmlElement>()
    private val nodeToView = IdentityHashMap<XmlElement, View>()
    private val notes = ArrayList<String>()
    private val ids = HashMap<String, Int>()

    fun render(root: XmlElement): RenderResult {
        for (e in LayoutOps.allElements(root)) {
            LayoutOps.idOf(e)?.let { ids.getOrPut(it) { View.generateViewId() } }
        }
        val v = build(root)
        v.layoutParams = FrameLayout.LayoutParams(size(root.attr("android:layout_width")), size(root.attr("android:layout_height")))
        return RenderResult(v, viewToNode, nodeToView, notes.distinct())
    }

    private fun build(el: XmlElement): View {
        val view = try {
            create(el)
        } catch (e: Exception) {
            notes += "<${el.name}> could not be drawn (${e.javaClass.simpleName})."
            PlaceholderView(ctx, el.simpleName)
        }
        viewToNode[view] = el
        nodeToView[el] = view
        LayoutOps.idOf(el)?.let { name -> ids[name]?.let { view.id = it } }
        try { style(view, el) } catch (e: Exception) { notes += "Some attributes of <${el.name}> were ignored." }
        if (view is ViewGroup) {
            for (child in el.elements()) {
                val cv = build(child)
                try {
                    view.addView(cv, layoutParams(view, child))
                } catch (e: IllegalStateException) {
                    notes += "${el.simpleName} can host only one child; extra children are not drawn."
                }
            }
        }
        return view
    }

    private fun create(el: XmlElement): View = when (el.simpleName) {
        "LinearLayout" -> LinearLayout(ctx).apply {
            orientation = if (el.attr("android:orientation") == "vertical") LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        }
        "RadioGroup" -> RadioGroup(ctx).apply {
            orientation = if (el.attr("android:orientation") == "horizontal") LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        }
        "FrameLayout" -> FrameLayout(ctx)
        "RelativeLayout" -> RelativeLayout(ctx)
        "ScrollView", "NestedScrollView" -> ScrollView(ctx)
        "HorizontalScrollView" -> HorizontalScrollView(ctx)
        "MaterialCardView", "CardView" -> MaterialCardView(ctx)
        "ConstraintLayout", "CoordinatorLayout" -> {
            notes += "${el.simpleName} is drawn as a FrameLayout (children are not positioned by constraints)."
            FrameLayout(ctx)
        }
        "TableLayout" -> TableLayout(ctx)
        "TableRow" -> TableRow(ctx)
        "GridLayout" -> GridLayout(ctx).apply { columnCount = el.attr("android:columnCount")?.toIntOrNull()?.coerceIn(1, 12) ?: 2 }
        "SwipeRefreshLayout" -> {
            notes += "SwipeRefreshLayout is drawn as a plain frame (no pull-to-refresh)."
            FrameLayout(ctx)
        }
        "ChipGroup" -> ChipGroup(ctx)
        "TextInputLayout" -> TextInputLayout(ctx)
        "TextView" -> TextView(ctx)
        "TextInputEditText" -> TextInputEditText(ctx)
        "EditText", "AutoCompleteTextView" -> EditText(ctx)
        "SeekBar" -> SeekBar(ctx).apply { progress = el.attr("android:progress")?.toIntOrNull() ?: 0 }
        "RatingBar" -> RatingBar(ctx).apply {
            numStars = el.attr("android:numStars")?.toIntOrNull()?.coerceIn(1, 10) ?: 5
            rating = el.attr("android:rating")?.toFloatOrNull() ?: 0f
        }
        "Spinner" -> Spinner(ctx).apply { adapter = ArrayAdapter(ctx, android.R.layout.simple_spinner_item, listOf("Item 1", "Item 2")) }
        "FloatingActionButton" -> FloatingActionButton(ctx)
        "Chip" -> Chip(ctx)
        "TabLayout" -> TabLayout(ctx).apply { for (i in 1..3) addTab(newTab().setText("Tab $i")) }
        "BottomNavigationView" -> BottomNavigationView(ctx).apply {
            menu.add(0, 1, 0, "Home").setIcon(R.drawable.ic_home)
            menu.add(0, 2, 1, "Search").setIcon(R.drawable.ic_search)
            menu.add(0, 3, 2, "Settings").setIcon(R.drawable.ic_settings)
            notes += "BottomNavigationView shows sample items; its real menu comes from app:menu."
        }
        "MaterialToolbar" -> MaterialToolbar(ctx)
        "NavigationView" -> NavigationView(ctx).also { notes += "NavigationView content comes from its menu and header, which the preview does not load." }
        "RecyclerView", "ViewPager", "WebView" -> {
            notes += "${el.simpleName} is shown as a placeholder (needs runtime data or a browser engine). It is kept in the XML."
            PlaceholderView(ctx, el.simpleName)
        }
        "Button", "MaterialButton" -> MaterialButton(ctx)
        "ImageView" -> ImageView(ctx)
        "ImageButton" -> ImageButton(ctx)
        "CheckBox" -> CheckBox(ctx)
        "RadioButton" -> RadioButton(ctx)
        "Switch", "SwitchCompat", "MaterialSwitch" -> Switch(ctx)
        "ProgressBar" ->
            if (el.attr("style")?.contains("Horizontal") == true) {
                ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply { progress = 50 }
            } else ProgressBar(ctx)
        else -> {
            notes += "<${el.name}> is not supported by the preview. It is kept unchanged in the XML."
            PlaceholderView(ctx, el.simpleName)
        }
    }

    // ------------------------------------------------------------------ attributes

    private fun style(view: View, el: XmlElement) {
        val all = px(el.attr("android:padding"))
        val pl = px(el.attr("android:paddingLeft")) ?: px(el.attr("android:paddingStart"))
        val pr = px(el.attr("android:paddingRight")) ?: px(el.attr("android:paddingEnd"))
        val pt = px(el.attr("android:paddingTop"))
        val pb = px(el.attr("android:paddingBottom"))
        if (all != null || pl != null || pr != null || pt != null || pb != null) {
            view.setPadding(pl ?: all ?: view.paddingLeft, pt ?: all ?: view.paddingTop, pr ?: all ?: view.paddingRight, pb ?: all ?: view.paddingBottom)
        }
        el.attr("android:background")?.let { bg ->
            ColorParser.parse(bg, res)?.let { view.setBackgroundColor(it) }
                ?: run { if (bg.startsWith("@drawable") || bg.startsWith("@mipmap")) notes += "Drawable backgrounds are not drawn." }
        }
        var alpha = el.attr("android:alpha")?.toFloatOrNull()?.coerceIn(0f, 1f) ?: 1f
        el.attr("android:rotation")?.toFloatOrNull()?.let { view.rotation = it }
        px(el.attr("android:minWidth"))?.let { view.minimumWidth = it }
        px(el.attr("android:minHeight"))?.let { view.minimumHeight = it }
        px(el.attr("android:elevation"))?.let { view.elevation = it.toFloat() }
        if (view is MaterialCardView) {
            px(el.attr("app:cardCornerRadius"))?.let { view.radius = it.toFloat() }
            px(el.attr("app:cardElevation"))?.let { view.cardElevation = it.toFloat() }
        }
        if (view is MaterialCardView || view is MaterialButton || view is Chip) {
            px(el.attr("app:strokeWidth"))?.let { w ->
                when (view) {
                    is MaterialCardView -> view.strokeWidth = w
                    is MaterialButton -> view.strokeWidth = w
                    is Chip -> view.chipStrokeWidth = w.toFloat()
                }
            }
            el.attr("app:strokeColor")?.let { c -> ColorParser.parse(c, res)?.let { col ->
                when (view) {
                    is MaterialCardView -> view.strokeColor = col
                    is MaterialButton -> view.strokeColor = android.content.res.ColorStateList.valueOf(col)
                    is Chip -> view.chipStrokeColor = android.content.res.ColorStateList.valueOf(col)
                }
            } }
        }
        if (view is MaterialButton) px(el.attr("app:cornerRadius"))?.let { view.cornerRadius = it }
        if (view is TextInputLayout) el.attr("android:hint")?.let { view.hint = resolveString(it) }
        if (view is MaterialToolbar) el.attr("app:title")?.let { view.title = resolveString(it) }
        if (el.attr("android:visibility") == "invisible" || el.attr("android:visibility") == "gone") alpha = 0.35f
        if (el.attr("android:enabled") == "false") alpha *= 0.6f
        view.alpha = alpha

        if (view is LinearLayout) gravity(el.attr("android:gravity"))?.let { view.gravity = it }
        if (view is TextView) styleText(view, el)
        if (view is ImageView) styleImage(view, el)
    }

    private fun styleText(tv: TextView, el: XmlElement) {
        el.attr("android:text")?.let { tv.text = resolveString(it) }
        el.attr("android:hint")?.let { tv.hint = resolveString(it) }
        px(el.attr("android:textSize"))?.let { tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, it.toFloat()) }
        el.attr("android:textColor")?.let { c -> ColorParser.parse(c, res)?.let { tv.setTextColor(it) } }
        el.attr("android:textStyle")?.let { s ->
            val style = (if (s.contains("bold")) android.graphics.Typeface.BOLD else 0) or
                (if (s.contains("italic")) android.graphics.Typeface.ITALIC else 0)
            tv.setTypeface(tv.typeface, style)
        }
        gravity(el.attr("android:gravity"))?.let { tv.gravity = it }
        el.attr("android:maxLines")?.toIntOrNull()?.let { tv.maxLines = it.coerceAtLeast(1) }
        if (el.attr("android:singleLine") == "true") tv.setSingleLine(true)
        when (el.attr("android:fontFamily")) {
            "sans-serif", "sans-serif-medium", "sans-serif-light", "serif", "monospace", "cursive" ->
                tv.typeface = android.graphics.Typeface.create(el.attr("android:fontFamily"), tv.typeface?.style ?: 0)
        }
        if (tv is android.widget.CompoundButton && el.attr("android:checked") == "true") tv.isChecked = true
    }

    private fun styleImage(iv: ImageView, el: XmlElement) {
        val d = drawable(el.attr("android:src") ?: el.attr("app:srcCompat"))
        if (d != null) {
            iv.setImageDrawable(d)
        } else {
            iv.setImageResource(R.drawable.ic_image)
            iv.setBackgroundColor(0xFFE3E1EC.toInt())
            iv.minimumWidth = dim(48); iv.minimumHeight = dim(48)
            notes += "Images from the project are shown as placeholders."
        }
        el.attr("android:tint")?.let { c -> ColorParser.parse(c, res)?.let { iv.setColorFilter(it) } }
        when (el.attr("android:scaleType")) {
            "centerCrop" -> iv.scaleType = ImageView.ScaleType.CENTER_CROP
            "centerInside" -> iv.scaleType = ImageView.ScaleType.CENTER_INSIDE
            "fitXY" -> iv.scaleType = ImageView.ScaleType.FIT_XY
            "center" -> iv.scaleType = ImageView.ScaleType.CENTER
            "fitCenter" -> iv.scaleType = ImageView.ScaleType.FIT_CENTER
        }
    }

    private fun drawable(src: String?): Drawable? {
        if (src == null || !src.startsWith("@android:drawable/")) return null
        val id = Resources.getSystem().getIdentifier(src.removePrefix("@android:drawable/"), "drawable", "android")
        if (id == 0) return null
        return runCatching { ResourcesCompat.getDrawable(Resources.getSystem(), id, null) }.getOrNull()
    }

    private fun resolveString(raw: String): String =
        if (raw.startsWith("@string/")) res.strings[raw.removePrefix("@string/")] ?: raw
        else XmlEntities.decode(raw).replace("\\n", "\n").replace("\\'", "'")

    // ------------------------------------------------------------------ layout params

    private fun layoutParams(parent: ViewGroup, el: XmlElement): ViewGroup.LayoutParams {
        val w = size(el.attr("android:layout_width"))
        val h = size(el.attr("android:layout_height"))
        val lp: ViewGroup.MarginLayoutParams = when (parent) {
            is LinearLayout -> LinearLayout.LayoutParams(w, h).also {
                it.weight = el.attr("android:layout_weight")?.toFloatOrNull() ?: 0f
                gravity(el.attr("android:layout_gravity"))?.let { g -> it.gravity = g }
            }
            is RelativeLayout -> RelativeLayout.LayoutParams(w, h).also { rules(it, el) }
            is FrameLayout -> FrameLayout.LayoutParams(w, h).also {
                gravity(el.attr("android:layout_gravity"))?.let { g -> it.gravity = g }
            }
            else -> ViewGroup.MarginLayoutParams(w, h)
        }
        val all = px(el.attr("android:layout_margin"))
        val l = px(el.attr("android:layout_marginLeft")) ?: px(el.attr("android:layout_marginStart")) ?: all ?: 0
        val r = px(el.attr("android:layout_marginRight")) ?: px(el.attr("android:layout_marginEnd")) ?: all ?: 0
        val t = px(el.attr("android:layout_marginTop")) ?: all ?: 0
        val b = px(el.attr("android:layout_marginBottom")) ?: all ?: 0
        lp.setMargins(l, t, r, b)
        return lp
    }

    private fun rules(lp: RelativeLayout.LayoutParams, el: XmlElement) {
        val bools = mapOf(
            "layout_alignParentTop" to RelativeLayout.ALIGN_PARENT_TOP,
            "layout_alignParentBottom" to RelativeLayout.ALIGN_PARENT_BOTTOM,
            "layout_alignParentLeft" to RelativeLayout.ALIGN_PARENT_LEFT,
            "layout_alignParentRight" to RelativeLayout.ALIGN_PARENT_RIGHT,
            "layout_alignParentStart" to RelativeLayout.ALIGN_PARENT_START,
            "layout_alignParentEnd" to RelativeLayout.ALIGN_PARENT_END,
            "layout_centerInParent" to RelativeLayout.CENTER_IN_PARENT,
            "layout_centerHorizontal" to RelativeLayout.CENTER_HORIZONTAL,
            "layout_centerVertical" to RelativeLayout.CENTER_VERTICAL,
        )
        for ((k, rule) in bools) if (el.attr("android:$k") == "true") lp.addRule(rule)
        val anchors = mapOf(
            "layout_below" to RelativeLayout.BELOW, "layout_above" to RelativeLayout.ABOVE,
            "layout_toLeftOf" to RelativeLayout.LEFT_OF, "layout_toRightOf" to RelativeLayout.RIGHT_OF,
            "layout_toStartOf" to RelativeLayout.START_OF, "layout_toEndOf" to RelativeLayout.END_OF,
            "layout_alignLeft" to RelativeLayout.ALIGN_LEFT, "layout_alignRight" to RelativeLayout.ALIGN_RIGHT,
            "layout_alignTop" to RelativeLayout.ALIGN_TOP, "layout_alignBottom" to RelativeLayout.ALIGN_BOTTOM,
            "layout_alignBaseline" to RelativeLayout.ALIGN_BASELINE,
        )
        for ((k, rule) in anchors) {
            val ref = el.attr("android:$k")?.removePrefix("@+id/")?.removePrefix("@id/") ?: continue
            ids[ref]?.let { lp.addRule(rule, it) }
        }
    }

    private fun size(v: String?): Int = when (v) {
        null, "wrap_content" -> ViewGroup.LayoutParams.WRAP_CONTENT
        "match_parent", "fill_parent" -> ViewGroup.LayoutParams.MATCH_PARENT
        else -> px(v) ?: ViewGroup.LayoutParams.WRAP_CONTENT
    }

    private fun dim(dp: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp.toFloat(), metrics).toInt()

    private fun px(v: String?): Int? {
        val d = DimenParser.parse(v ?: return null, res) ?: return null
        val unit = when (d.unit) {
            DimenUnit.DP -> TypedValue.COMPLEX_UNIT_DIP
            DimenUnit.SP -> TypedValue.COMPLEX_UNIT_SP
            DimenUnit.PX -> TypedValue.COMPLEX_UNIT_PX
            DimenUnit.PT -> TypedValue.COMPLEX_UNIT_PT
            DimenUnit.MM -> TypedValue.COMPLEX_UNIT_MM
            DimenUnit.IN -> TypedValue.COMPLEX_UNIT_IN
        }
        return TypedValue.applyDimension(unit, d.value, metrics).toInt()
    }

    private fun gravity(v: String?): Int? {
        v ?: return null
        var g = 0
        for (t in v.split('|')) {
            g = g or when (t.trim()) {
                "top" -> Gravity.TOP; "bottom" -> Gravity.BOTTOM; "left" -> Gravity.LEFT; "right" -> Gravity.RIGHT
                "start" -> Gravity.START; "end" -> Gravity.END; "center" -> Gravity.CENTER
                "center_vertical" -> Gravity.CENTER_VERTICAL; "center_horizontal" -> Gravity.CENTER_HORIZONTAL
                "fill" -> Gravity.FILL; "fill_vertical" -> Gravity.FILL_VERTICAL; "fill_horizontal" -> Gravity.FILL_HORIZONTAL
                else -> 0
            }
        }
        return g
    }
}
