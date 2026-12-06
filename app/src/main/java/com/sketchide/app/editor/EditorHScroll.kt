package com.sketchide.app.editor

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.HorizontalScrollView
import kotlin.math.abs

/**
 * Horizontal scroller for the code editor, nested inside the vertical editor scroller. It claims a
 * gesture as soon as it is mostly horizontal so the parent does not steal sideways drags, and it
 * only does so while there is something to scroll.
 */
class EditorHScroll @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : HorizontalScrollView(context, attrs) {

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var claimed = false

    private fun canScroll(): Boolean {
        val child = getChildAt(0) ?: return false
        return child.width > width - paddingLeft - paddingRight
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x; downY = ev.y; claimed = false
                if (canScroll()) parent?.requestDisallowInterceptTouchEvent(false)
            }
            MotionEvent.ACTION_MOVE -> if (!claimed && canScroll()) {
                val dx = abs(ev.x - downX)
                val dy = abs(ev.y - downY)
                if (dx > slop && dx > dy) { claimed = true; parent?.requestDisallowInterceptTouchEvent(true) }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                claimed = false
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return super.dispatchTouchEvent(ev)
    }
}
