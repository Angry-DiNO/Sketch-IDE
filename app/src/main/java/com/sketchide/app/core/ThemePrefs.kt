package com.sketchide.app.core

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate

/** Persists appearance settings (theme mode and Dynamic Color). */
object ThemePrefs {
    private const val FILE = "sketchide_prefs"
    private const val KEY_MODE = "theme_mode"
    private const val KEY_DYNAMIC = "dynamic_color"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun mode(context: Context): ThemeMode =
        ThemeMode.fromKey(prefs(context).getString(KEY_MODE, null))

    fun setMode(context: Context, mode: ThemeMode) {
        prefs(context).edit().putString(KEY_MODE, mode.key).apply()
        applyNightMode(context)
    }

    fun dynamicColor(context: Context): Boolean = prefs(context).getBoolean(KEY_DYNAMIC, true)

    fun setDynamicColor(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_DYNAMIC, enabled).apply()
    }

    fun applyNightMode(context: Context) {
        AppCompatDelegate.setDefaultNightMode(mode(context).nightMode)
    }
}
