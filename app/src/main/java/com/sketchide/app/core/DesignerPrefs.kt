package com.sketchide.app.core

import android.content.Context

/** Per-device designer preferences: favorites, recently used components and properties, custom views. */
object DesignerPrefs {
    private fun p(c: Context) = c.applicationContext.getSharedPreferences("sketchide_designer", Context.MODE_PRIVATE)
    private fun list(c: Context, key: String): List<String> =
        p(c).getString(key, "")!!.split('\n').filter { it.isNotBlank() }
    private fun save(c: Context, key: String, v: List<String>) = p(c).edit().putString(key, v.joinToString("\n")).apply()

    fun favorites(c: Context): Set<String> = list(c, "favorites").toSet()
    fun setFavorites(c: Context, v: Set<String>) = save(c, "favorites", v.toList())
    fun recentComponents(c: Context): List<String> = list(c, "recent_components")
    fun setRecentComponents(c: Context, v: List<String>) = save(c, "recent_components", v)
    fun customTags(c: Context): List<String> = list(c, "custom_tags")
    fun setCustomTags(c: Context, v: List<String>) = save(c, "custom_tags", v)
    fun recentProperties(c: Context): List<String> = list(c, "recent_props")
    fun setRecentProperties(c: Context, v: List<String>) = save(c, "recent_props", v)
    fun expandedSections(c: Context): Set<String> =
        if (p(c).contains("expanded")) list(c, "expanded").toSet() else setOf("Layouts", "Widgets")
    fun setExpandedSections(c: Context, v: Set<String>) = save(c, "expanded", v.toList())
}
