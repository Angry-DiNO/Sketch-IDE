package com.sketchide.app.core

import android.content.Context

/** Editor preferences (font size, tab size, autosave, syntax theme). */
object EditorPrefs {
    private const val FILE = "sketchide_editor"
    private fun p(c: Context) = c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    const val THEME_AUTO = "auto"
    const val THEME_LIGHT = "light"
    const val THEME_DARK = "dark"

    fun fontSize(c: Context): Int = p(c).getInt("font_size", 14)
    fun setFontSize(c: Context, v: Int) = p(c).edit().putInt("font_size", v.coerceIn(10, 24)).apply()

    fun tabSize(c: Context): Int = p(c).getInt("tab_size", 4)
    fun setTabSize(c: Context, v: Int) = p(c).edit().putInt("tab_size", v).apply()

    fun autosave(c: Context): Boolean = p(c).getBoolean("autosave", false)
    fun setAutosave(c: Context, v: Boolean) = p(c).edit().putBoolean("autosave", v).apply()

    fun syntaxTheme(c: Context): String = p(c).getString("syntax_theme", THEME_AUTO) ?: THEME_AUTO
    fun setSyntaxTheme(c: Context, v: String) = p(c).edit().putString("syntax_theme", v).apply()
}
