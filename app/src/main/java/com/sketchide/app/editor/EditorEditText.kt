package com.sketchide.app.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.InputFilter
import android.text.InputType
import android.util.AttributeSet
import android.view.Gravity
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import androidx.appcompat.widget.AppCompatEditText

/**
 * Monospaced, non-wrapping text input with current-line highlight, auto indentation and
 * hardware Tab support. Line numbers are drawn by [LineNumberView]; syntax colours are spans
 * applied by [CodeEditorView].
 */
class EditorEditText @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : AppCompatEditText(context, attrs) {

    var tabSize: Int = 4
    var onSelectionMoved: ((Int) -> Unit)? = null
    var currentLineColor: Int = 0x14808080

    private val linePaint = Paint()

    init {
        typeface = Typeface.MONOSPACE
        setHorizontallyScrolling(true)
        gravity = Gravity.TOP or Gravity.START
        background = null
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI
        filters = arrayOf(InputFilter { source, start, end, dest, dstart, _ ->
            if (end - start == 1 && source[start] == '\n') {
                val enter = AutoIndent.onEnter(dest.toString(), dstart, tabSize)
                val target = dstart + enter.caretOffset
                post { if (target <= length()) setSelection(target) }
                enter.insert
            } else null
        })
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        onSelectionMoved?.invoke(selStart)
    }

    override fun onDraw(canvas: Canvas) {
        val l = layout
        if (l != null && selectionStart >= 0 && selectionStart == selectionEnd && selectionStart <= length()) {
            val line = l.getLineForOffset(selectionStart)
            linePaint.color = currentLineColor
            val top = l.getLineTop(line) + totalPaddingTop
            val bottom = l.getLineBottom(line) + totalPaddingTop
            canvas.drawRect(0f, top.toFloat(), width.toFloat(), bottom.toFloat(), linePaint)
        }
        super.onDraw(canvas)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_TAB && !event.isShiftPressed) {
            insertTab()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    fun insertTab() = insertText(" ".repeat(tabSize))

    fun insertText(s: String) {
        val e = text ?: return
        val a = selectionStart.coerceAtLeast(0)
        val b = selectionEnd.coerceAtLeast(0)
        e.replace(minOf(a, b), maxOf(a, b), s)
    }
}
