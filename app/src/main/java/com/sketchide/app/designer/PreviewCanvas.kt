package com.sketchide.app.designer

import android.content.ClipData
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.DragEvent
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.sketchide.app.R
import com.sketchide.app.util.themeColor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Shows the rendered layout inside a phone-like frame, handles selection by tap, moving by
 * long-press drag, and drops from the component palette. The preview is drawn at a reduced
 * density so it fits; it approximates, and is not, the Android runtime.
 */
class PreviewCanvas @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    sealed class Payload {
        data class Add(val tag: String) : Payload()
        data class Move(val element: XmlElement) : Payload()
    }

    interface Callbacks {
        fun onSelect(element: XmlElement?)
        fun onDropAdd(tag: String, parent: XmlElement, index: Int)
        fun onDropMove(element: XmlElement, parent: XmlElement, index: Int)
        fun onNotes(notes: List<String>)
        /** An entry of the component action menu was chosen (see [ACTIONS]). */
        fun onAction(element: XmlElement, action: String)
    }

    companion object {
        const val ACTIONS_COPY = "Copy"
        const val ACTIONS_PASTE = "Paste inside"
        const val ACTIONS_DUPLICATE = "Duplicate"
        const val ACTIONS_UP = "Move up"
        const val ACTIONS_DOWN = "Move down"
        const val ACTIONS_PARENT = "Select parent"
        const val ACTIONS_DELETE = "Delete"
        val ACTIONS = listOf(ACTIONS_COPY, ACTIONS_PASTE, ACTIONS_DUPLICATE, ACTIONS_UP, ACTIONS_DOWN, ACTIONS_PARENT, ACTIONS_DELETE)
        const val MIN_ZOOM = 0.5f
        const val MAX_ZOOM = 3f
    }

    private class Drop(val container: XmlElement, val index: Int, val line: RectF?)

    var callbacks: Callbacks? = null
    var projectResources: ProjectResources = ProjectResources.EMPTY
    var deviceWidthDp = 360
    var deviceHeightDp = 760
    var landscape = false

    /** 1.0 = fit to the available space. Larger values zoom in; drag to pan. */
    var zoom = 1f
        private set
    private var panX = 0f
    private var panY = 0f
    private var chipRect: RectF? = null
    private var frameView: View? = null
    private val menuAnchor = View(context)
    /** Whether the component menu offers Paste (a component was copied). */
    var canPaste = false
    /** False for read-only displays (full-screen preview): no selection, drag or menus. */
    var interactive = true

    fun zoomBy(factor: Float) { setZoom(zoom * factor) }
    fun setZoom(z: Float) {
        zoom = z.coerceIn(MIN_ZOOM, MAX_ZOOM)
        if (zoom <= 1f) { panX = 0f; panY = 0f }
        render()
    }
    fun fit() { zoom = 1f; panX = 0f; panY = 0f; render() }

    private var root: XmlElement? = null
    private var selected: XmlElement? = null
    private var result: RenderResult? = null
    private var screen: FrameLayout? = null
    private var drop: Drop? = null
    private var message: String? = null

    private val overlay = object : View(context) {
        override fun onDraw(canvas: Canvas) = drawOverlay(canvas)
    }
    private val density = resources.displayMetrics.density
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2 * density }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11 * density }
    private val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 2 * density; pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
    }

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            if (!interactive) return true
            val chip = chipRect
            val sel = selected
            if (chip != null && sel != null && chip.contains(e.x, e.y)) { showActions(sel, chip); return true }
            callbacks?.onSelect(hitNode(e.x, e.y))
            return true
        }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            if (zoom > 1f || frameW > width || frameH > height) { pan(dx, dy); return true }
            return false
        }

        override fun onLongPress(e: MotionEvent) {
            if (!interactive) return
            val el = hitNode(e.x, e.y) ?: return
            if (el === root) return
            val v = result?.nodeToView?.get(el) ?: return
            callbacks?.onSelect(el)
            startDragAndDrop(ClipData.newPlainText("move", el.name), DragShadowBuilder(v), Payload.Move(el), 0)
        }
    })

    init {
        setOnDragListener { _, ev ->
            val payload = ev.localState as? Payload
            when (ev.action) {
                DragEvent.ACTION_DRAG_STARTED -> payload != null
                DragEvent.ACTION_DRAG_ENTERED, DragEvent.ACTION_DRAG_LOCATION -> {
                    drop = payload?.let { computeDrop(ev.x, ev.y, it) }; overlay.invalidate(); true
                }
                DragEvent.ACTION_DROP -> {
                    val d = payload?.let { computeDrop(ev.x, ev.y, it) }
                    drop = null; overlay.invalidate()
                    if (d != null) when (payload) {
                        is Payload.Add -> callbacks?.onDropAdd(payload.tag, d.container, d.index)
                        is Payload.Move -> callbacks?.onDropMove(payload.element, d.container, d.index)
                        null -> {}
                    }
                    true
                }
                DragEvent.ACTION_DRAG_EXITED, DragEvent.ACTION_DRAG_ENDED -> { drop = null; overlay.invalidate(); true }
                else -> false
            }
        }
    }

    // ------------------------------------------------------------------ content

    fun setContent(root: XmlElement?, selected: XmlElement?, message: String? = null) {
        this.root = root; this.selected = selected; this.message = message
        render()
    }

    fun setSelected(element: XmlElement?) { selected = element; overlay.invalidate() }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        if (w > 0 && h > 0 && (w != ow || h != oh)) render()
    }

    private fun render() {
        removeAllViews()
        result = null; screen = null; drop = null
        if (width == 0 || height == 0) return
        val rootEl = root
        if (rootEl == null) {
            addView(TextView(context).apply {
                text = message ?: "Nothing to preview"
                gravity = Gravity.CENTER; setPadding(48, 48, 48, 48)
                setTextColor(context.themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant))
            }, LayoutParams(-1, -1))
            addView(overlay, LayoutParams(-1, -1))
            return
        }
        val dW = if (landscape) deviceHeightDp else deviceWidthDp
        val dH = if (landscape) deviceWidthDp else deviceHeightDp
        val bezel = (6 * density).roundToInt()
        val availW = width - 2 * bezel - 16 * density
        val availH = height - 2 * bezel - 16 * density
        val fit = min(availW / (dW * density), availH / (dH * density)).coerceIn(0.2f, 1f)
        val scale = (fit * zoom).coerceIn(0.15f, 3f)

        val cfg = Configuration(context.resources.configuration)
        cfg.densityDpi = max(40, (160 * density * scale).roundToInt())
        val themed = ContextThemeWrapper(context.createConfigurationContext(cfg), R.style.Theme_SketchIde)

        val pxW = (dW * density * scale).roundToInt()
        val pxH = (dH * density * scale).roundToInt()
        val statusH = (24 * density * scale).roundToInt()

        val frame = FrameLayout(context).apply {
            background = GradientDrawable().apply {
                setColor(0xFF2B2B30.toInt()); cornerRadius = 18 * density
            }
            setPadding(bezel, bezel, bezel, bezel)
        }
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val status = TextView(themed).apply {
            text = "  9:41"
            setTextSize(TypedValue.COMPLEX_UNIT_PX, statusH * 0.5f)
            setTextColor(0xFF444444.toInt()); setBackgroundColor(0xFFE9E7EC.toInt())
            gravity = Gravity.CENTER_VERTICAL
        }
        val screenView = FrameLayout(themed).apply {
            setBackgroundColor(themed.themeColor(com.google.android.material.R.attr.colorSurface, 0xFFFFFFFF.toInt()))
            clipChildren = true
        }
        column.addView(status, LinearLayout.LayoutParams(pxW, statusH))
        column.addView(screenView, LinearLayout.LayoutParams(pxW, pxH - statusH))
        frame.addView(column)
        addView(frame, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        frameView = frame
        clampPan(pxW + 2 * bezel, pxH + 2 * bezel)
        frame.translationX = panX; frame.translationY = panY

        val r = PreviewRenderer(themed, projectResources).render(rootEl)
        screenView.addView(r.root, r.root.layoutParams)
        result = r
        screen = screenView
        addView(overlay, LayoutParams(-1, -1))
        callbacks?.onNotes(r.notes)
    }

    private var frameW = 0
    private var frameH = 0
    private fun clampPan(fw: Int, fh: Int) {
        frameW = fw; frameH = fh
        val mx = max(0f, (fw - width) / 2f + 16 * density)
        val my = max(0f, (fh - height) / 2f + 16 * density)
        panX = panX.coerceIn(-mx, mx); panY = panY.coerceIn(-my, my)
    }

    private fun pan(dx: Float, dy: Float) {
        panX -= dx; panY -= dy
        clampPan(frameW, frameH)
        frameView?.let { it.translationX = panX; it.translationY = panY }
        overlay.invalidate()
    }

    private fun showActions(el: XmlElement, rect: RectF) {
        menuAnchor.layoutParams = LayoutParams(1, 1).also { it.leftMargin = rect.left.toInt(); it.topMargin = rect.bottom.toInt() }
        if (menuAnchor.parent == null) addView(menuAnchor)
        val m = androidx.appcompat.widget.PopupMenu(context, menuAnchor)
        ACTIONS.forEachIndexed { i, a ->
            if (a == ACTIONS_PASTE && !canPaste) return@forEachIndexed
            if (el === root && (a == ACTIONS_DELETE || a == ACTIONS_DUPLICATE || a == ACTIONS_UP || a == ACTIONS_DOWN || a == ACTIONS_PARENT)) return@forEachIndexed
            m.menu.add(0, i, i, a)
        }
        m.setOnMenuItemClickListener { callbacks?.onAction(el, ACTIONS[it.itemId]); true }
        m.show()
    }

    // ------------------------------------------------------------------ geometry

    private fun rectOf(v: View): RectF {
        val a = IntArray(2); val b = IntArray(2)
        v.getLocationOnScreen(a); getLocationOnScreen(b)
        val l = (a[0] - b[0]).toFloat(); val t = (a[1] - b[1]).toFloat()
        return RectF(l, t, l + v.width, t + v.height)
    }

    private fun hitNode(x: Float, y: Float): XmlElement? {
        val s = screen ?: return null
        val r = result ?: return null
        val sr = rectOf(s)
        val sx = x - sr.left; val sy = y - sr.top
        if (sx < 0 || sy < 0 || sx > s.width || sy > s.height) return null
        return hit(s, sx, sy, r)
    }

    private fun hit(v: View, x: Float, y: Float, r: RenderResult): XmlElement? {
        if (v is android.view.ViewGroup) {
            for (i in v.childCount - 1 downTo 0) {
                val c = v.getChildAt(i)
                val cx = x + v.scrollX - c.left
                val cy = y + v.scrollY - c.top
                if (cx >= 0 && cy >= 0 && cx <= c.width && cy <= c.height) hit(c, cx, cy, r)?.let { return it }
            }
        }
        return r.viewToNode[v]
    }

    private fun computeDrop(x: Float, y: Float, payload: Payload): Drop? {
        val r = result ?: return null
        val rootEl = root ?: return null
        val dragged = (payload as? Payload.Move)?.element
        var container: XmlElement? = hitNode(x, y) ?: rootEl
        while (container != null) {
            val invalid = dragged != null && (container === dragged || LayoutOps.contains(dragged, container))
            val sameParent = dragged != null && LayoutOps.parentOf(rootEl, dragged) === container
            if (!invalid && (sameParent || LayoutOps.canContain(container) == null)) break
            container = LayoutOps.parentOf(rootEl, container)
        }
        val c = container ?: return null
        val horizontal = (r.nodeToView[c] as? LinearLayout)?.orientation == LinearLayout.HORIZONTAL
        var index = c.children.size
        var line: RectF? = null
        var lastRect: RectF? = null
        for ((i, ch) in c.children.withIndex()) {
            if (ch !is XmlElement || ch === dragged) continue
            val v = r.nodeToView[ch] ?: continue
            val rect = rectOf(v)
            lastRect = rect
            val center = if (horizontal) rect.centerX() else rect.centerY()
            if ((if (horizontal) x else y) < center) {
                index = i
                line = if (horizontal) RectF(rect.left - 3, rect.top, rect.left + 3, rect.bottom)
                else RectF(rect.left, rect.top - 3, rect.right, rect.top + 3)
                break
            }
        }
        if (line == null && lastRect != null) {
            line = if (horizontal) RectF(lastRect.right - 3, lastRect.top, lastRect.right + 3, lastRect.bottom)
            else RectF(lastRect.left, lastRect.bottom - 3, lastRect.right, lastRect.bottom + 3)
        }
        return Drop(c, index, line)
    }

    // ------------------------------------------------------------------ touch + overlay

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = true

    override fun onTouchEvent(event: MotionEvent): Boolean {
        gestures.onTouchEvent(event)
        return true
    }

    private fun drawOverlay(canvas: Canvas) {
        val r = result ?: return
        chipRect = null
        val primary = context.themeColor(androidx.appcompat.R.attr.colorPrimary, 0xFF4355B9.toInt())
        selected?.let { el ->
            r.nodeToView[el]?.let { v ->
                val rect = rectOf(v)
                fillPaint.color = (primary and 0x00FFFFFF) or 0x22000000
                canvas.drawRect(rect, fillPaint)
                strokePaint.color = primary
                canvas.drawRect(rect, strokePaint)
                val label = el.simpleName
                val w = labelPaint.measureText(label) + 12 * density
                val top = max(0f, rect.top - 18 * density)
                fillPaint.color = primary
                canvas.drawRect(rect.left, top, rect.left + w, top + 18 * density, fillPaint)
                labelPaint.color = context.themeColor(com.google.android.material.R.attr.colorOnPrimary, 0xFFFFFFFF.toInt())
                canvas.drawText(label, rect.left + 6 * density, top + 13 * density, labelPaint)
                // Action chip: tap for the component menu (the label strip is too small to hit reliably, so it is 36dp wide).
                val chip = RectF(rect.left + w, top, rect.left + w + 36 * density, top + 18 * density)
                fillPaint.color = primary
                canvas.drawRect(chip, fillPaint)
                canvas.drawText("•••", chip.left + 8 * density, top + 13 * density, labelPaint)
                // Touch target is larger than the drawn chip.
                chipRect = RectF(chip.left - 6 * density, chip.top - 8 * density, chip.right + 6 * density, chip.bottom + 14 * density)
            }
        }
        drop?.let { d ->
            r.nodeToView[d.container]?.let { v ->
                dashPaint.color = primary
                canvas.drawRect(rectOf(v), dashPaint)
            }
            d.line?.let { fillPaint.color = primary; canvas.drawRect(it, fillPaint) }
        }
    }
}
