package com.sketchide.app.util

import android.content.Context
import android.util.TypedValue
import android.view.View

fun Context.dp(value: Int): Int =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

fun View.dp(value: Int): Int = context.dp(value)

fun Context.themeColor(attr: Int, fallback: Int = 0xFF888888.toInt()): Int {
    val tv = TypedValue()
    return if (theme.resolveAttribute(attr, tv, true)) {
        if (tv.resourceId != 0) androidx.core.content.ContextCompat.getColor(this, tv.resourceId) else tv.data
    } else fallback
}

/** Pads a view so it sits correctly inside an AlertDialog body. */
fun wrapForDialog(ctx: Context, v: View): View =
    android.widget.FrameLayout(ctx).apply {
        setPadding(ctx.dp(24), ctx.dp(8), ctx.dp(24), 0)
        addView(v, android.widget.FrameLayout.LayoutParams(-1, -2))
    }
