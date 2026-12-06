package com.sketchide.app.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Editable
import android.text.TextWatcher
import android.util.AttributeSet
import android.view.View

/** Line-number gutter that draws only the visible lines of an attached [EditorEditText]. */
class LineNumberView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : View(context, attrs) {

    private var editor: EditorEditText? = null
    private val numberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE; textAlign = Paint.Align.RIGHT }
    private val errorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE5484D.toInt() }
    private var digits = 2
    var errorLines: Set<Int> = emptySet()
        set(value) { field = value; invalidate() }
    var currentColor: Int = 0xFF888888.toInt()
    var normalColor: Int = 0xFF888888.toInt()

    fun attach(e: EditorEditText) {
        editor = e
        e.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val d = maxOf(2, e.lineCount.toString().length)
                if (d != digits) requestLayout()
                invalidate()
            }
        })
        e.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> invalidate() }
    }

    fun refreshStyle() {
        val e = editor ?: return
        numberPaint.textSize = e.textSize
        requestLayout(); invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val e = editor
        digits = maxOf(2, (e?.lineCount ?: 1).toString().length)
        numberPaint.textSize = e?.textSize ?: numberPaint.textSize
        val w = (numberPaint.measureText("0") * digits + 2 * pad()).toInt()
        setMeasuredDimension(w, getDefaultSize(suggestedMinimumHeight, heightMeasureSpec))
    }

    private fun pad() = 8 * resources.displayMetrics.density

    override fun onDraw(canvas: Canvas) {
        val e = editor ?: return
        val layout = e.layout ?: return
        val top = e.totalPaddingTop
        val clip = canvas.clipBounds
        val first = layout.getLineForVertical(maxOf(0, clip.top - top))
        val last = layout.getLineForVertical(maxOf(0, clip.bottom - top))
        val cur = if (e.selectionStart in 0..e.length()) layout.getLineForOffset(e.selectionStart) else -1
        val r = 3 * resources.displayMetrics.density
        for (line in first..minOf(last, layout.lineCount - 1)) {
            val y = (layout.getLineBaseline(line) + top).toFloat()
            numberPaint.color = if (line == cur) currentColor else normalColor
            numberPaint.isFakeBoldText = line == cur
            canvas.drawText((line + 1).toString(), width - pad(), y, numberPaint)
            if ((line + 1) in errorLines) canvas.drawCircle(r + 2, y - numberPaint.textSize / 3, r, errorPaint)
        }
    }
}
