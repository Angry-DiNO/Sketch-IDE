package com.sketchide.app.designer

/** A row in the component palette list. */
sealed class PaletteRow {
    data class Header(val id: String, val title: String, val count: Int, val expanded: Boolean) : PaletteRow()
    data class Item(val component: Component, val favorite: Boolean) : PaletteRow()
    /** Entry that asks for a fully qualified class name to insert as a custom view. */
    object AddCustom : PaletteRow()
}

/** Pure logic behind the palette: sections, search, recently used and favorites. */
object PaletteModel {
    const val RECENT = "Recently used"
    const val FAVORITES = "Favorites"
    const val CUSTOM = "Custom"
    const val MAX_RECENT = 8

    fun resolve(key: String): Component? =
        if (key.startsWith("custom:")) ComponentPalette.customTag(key)?.let { ComponentPalette.customComponent(it) }
        else ComponentPalette.byKey(key)

    fun rows(
        query: String, favorites: Set<String>, recent: List<String>, customTags: List<String>, expanded: Set<String>,
    ): List<PaletteRow> {
        val q = query.trim().lowercase()
        val customs = customTags.map { ComponentPalette.customComponent(it) }
        if (q.isNotEmpty()) {
            return (ComponentPalette.all + customs)
                .filter { it.label.lowercase().contains(q) || it.tag.lowercase().contains(q) }
                .map { PaletteRow.Item(it, it.key in favorites) }
        }
        val out = ArrayList<PaletteRow>()
        fun section(id: String, items: List<Component>) {
            val open = id in expanded
            out += PaletteRow.Header(id, id, items.size, open)
            if (open) items.forEach { out += PaletteRow.Item(it, it.key in favorites) }
        }
        val recents = recent.mapNotNull(::resolve)
        if (recents.isNotEmpty()) section(RECENT, recents)
        val favs = (ComponentPalette.all + customs).filter { it.key in favorites }
        if (favs.isNotEmpty()) section(FAVORITES, favs)
        for (c in ComponentPalette.categories) section(c, ComponentPalette.all.filter { it.category == c })
        section(CUSTOM, customs)
        if (CUSTOM in expanded) out += PaletteRow.AddCustom
        return out
    }

    /** [key] moved to the front of [list], without duplicates, capped at [MAX_RECENT]. */
    fun pushRecent(list: List<String>, key: String): List<String> =
        (listOf(key) + list.filter { it != key }).take(MAX_RECENT)

    fun toggle(set: Set<String>, key: String): Set<String> = if (key in set) set - key else set + key
}

/** Two-letter badge used as the component "icon" in the palette, hierarchy and inspector. */
object ComponentIcon {
    fun glyph(simpleName: String): String {
        val caps = simpleName.filter { it.isUpperCase() }
        return when {
            caps.length >= 2 -> caps.take(2)
            simpleName.length >= 2 -> simpleName.take(2).replaceFirstChar { it.uppercase() }
            else -> simpleName.uppercase().ifEmpty { "?" }
        }
    }
}
