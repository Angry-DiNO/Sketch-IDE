package com.sketchide.app.designer

import com.sketchide.app.util.Op

/** Structural edits on a layout tree. All operations keep unknown content untouched. */
object LayoutOps {

    fun pathOf(root: XmlElement, target: XmlElement): List<Int>? {
        if (root === target) return emptyList()
        for ((i, c) in root.children.withIndex()) {
            if (c is XmlElement) pathOf(c, target)?.let { return listOf(i) + it }
        }
        return null
    }

    fun byPath(root: XmlElement, path: List<Int>): XmlElement? {
        var cur = root
        for (i in path) cur = cur.children.getOrNull(i) as? XmlElement ?: return null
        return cur
    }

    /** Longest valid prefix of [path]; used to keep a selection after the tree changes. */
    fun nearestPath(root: XmlElement, path: List<Int>): List<Int> {
        var cur = root
        val out = ArrayList<Int>()
        for (i in path) {
            val next = cur.children.getOrNull(i) as? XmlElement ?: break
            out += i; cur = next
        }
        return out
    }

    fun parentOf(root: XmlElement, target: XmlElement): XmlElement? {
        if (root.children.any { it === target }) return root
        for (c in root.children) if (c is XmlElement) parentOf(c, target)?.let { return it }
        return null
    }

    fun contains(ancestor: XmlElement, node: XmlElement): Boolean = pathOf(ancestor, node) != null

    fun allElements(root: XmlElement): List<XmlElement> {
        val out = ArrayList<XmlElement>()
        fun walk(e: XmlElement) { out += e; e.elements().forEach(::walk) }
        walk(root)
        return out
    }

    fun idOf(el: XmlElement): String? =
        el.attr("android:id")?.removePrefix("@+id/")?.removePrefix("@id/")

    fun uniqueId(root: XmlElement, base: String): String {
        val used = allElements(root).mapNotNull(::idOf).toSet()
        var n = 1
        while ("$base$n" in used) n++
        return "$base$n"
    }

    fun newElement(root: XmlElement?, c: Component): XmlElement {
        val el = XmlElement(c.tag)
        el.attributes += XmlAttribute("android:id", "@+id/" + (root?.let { uniqueId(it, c.idBase) } ?: "${c.idBase}1"))
        c.defaults.forEach { (k, v) -> el.attributes += XmlAttribute(k, v) }
        return el
    }

    /** A fresh document with a vertical LinearLayout root. */
    fun newDocument(): XmlDocument {
        val root = XmlElement("LinearLayout")
        root.attributes += XmlAttribute("xmlns:android", ComponentPalette.ANDROID_NS)
        root.attributes += XmlAttribute("android:layout_width", "match_parent")
        root.attributes += XmlAttribute("android:layout_height", "match_parent")
        root.attributes += XmlAttribute("android:orientation", "vertical")
        return XmlDocument("<?xml version=\"1.0\" encoding=\"utf-8\"?>", mutableListOf(), root, mutableListOf())
    }

    fun canContain(parent: XmlElement): String? = when {
        !ComponentPalette.isContainer(parent) -> "${parent.simpleName} cannot contain other views."
        ComponentPalette.isSingleChild(parent) && parent.elements().isNotEmpty() ->
            "${parent.simpleName} can host only one child."
        else -> null
    }

    fun add(parent: XmlElement, child: XmlElement, index: Int = -1): Op<XmlElement> {
        canContain(parent)?.let { return Op.Err(it) }
        val at = if (index < 0 || index > parent.children.size) parent.children.size else index
        parent.children.add(at, child)
        return Op.Ok(child)
    }

    fun remove(root: XmlElement, el: XmlElement): Op<Unit> {
        if (el === root) return Op.Err("The root view cannot be deleted.")
        val parent = parentOf(root, el) ?: return Op.Err("The view is no longer in the layout.")
        parent.children.removeAll { it === el }
        return Op.Ok(Unit)
    }

    fun duplicate(root: XmlElement, el: XmlElement): Op<XmlElement> {
        if (el === root) return Op.Err("The root view cannot be duplicated.")
        val parent = parentOf(root, el) ?: return Op.Err("The view is no longer in the layout.")
        if (ComponentPalette.isSingleChild(parent)) return Op.Err("${parent.simpleName} can host only one child.")
        val copy = el.deepCopy()
        // Give every copied id a new unique value.
        for (e in allElements(copy)) {
            val id = idOf(e) ?: continue
            val base = id.trimEnd { it.isDigit() }.ifEmpty { id }
            val prefix = if (e.attr("android:id")!!.startsWith("@id/")) "@id/" else "@+id/"
            var n = 1
            var candidate: String
            do { candidate = "$base$n"; n++ } while (allElements(root).any { idOf(it) == candidate } ||
                allElements(copy).any { it !== e && idOf(it) == candidate })
            e.setAttr("android:id", prefix + candidate)
        }
        val idx = parent.children.indexOfFirst { it === el }
        parent.children.add(idx + 1, copy)
        return Op.Ok(copy)
    }

    /** Moves [el] into [newParent] at child index [index] (index in newParent's children list). */
    fun move(root: XmlElement, el: XmlElement, newParent: XmlElement, index: Int): Op<Unit> {
        if (el === root) return Op.Err("The root view cannot be moved.")
        if (el === newParent || contains(el, newParent)) return Op.Err("A view cannot be moved into itself.")
        val oldParent = parentOf(root, el) ?: return Op.Err("The view is no longer in the layout.")
        if (oldParent !== newParent) canContain(newParent)?.let { return Op.Err(it) }
        val oldIndex = oldParent.children.indexOfFirst { it === el }
        var at = if (index < 0 || index > newParent.children.size) newParent.children.size else index
        oldParent.children.removeAt(oldIndex)
        if (oldParent === newParent && oldIndex < at) at--
        at = at.coerceIn(0, newParent.children.size)
        newParent.children.add(at, el)
        return Op.Ok(Unit)
    }

    /** Swaps [el] with its previous (-1) or next (+1) sibling element. */
    fun moveBy(root: XmlElement, el: XmlElement, delta: Int): Op<Unit> {
        val parent = parentOf(root, el) ?: return Op.Err("The root view cannot be moved.")
        val idx = parent.children.indexOfFirst { it === el }
        var j = idx + delta
        while (j in parent.children.indices && parent.children[j] !is XmlElement) j += delta
        if (j !in parent.children.indices) return Op.Err("Already at the ${if (delta < 0) "start" else "end"}.")
        val other = parent.children[j]
        parent.children[j] = el
        parent.children[idx] = other
        return Op.Ok(Unit)
    }

    private val idRegex = Regex("^[A-Za-z_][A-Za-z0-9_]*$")

    fun renameId(root: XmlElement, el: XmlElement, newId: String): Op<Unit> {
        if (!idRegex.matches(newId)) return Op.Err("An ID must start with a letter or _ and contain only letters, digits or _.")
        val old = idOf(el)
        if (old == newId) return Op.Ok(Unit)
        if (allElements(root).any { it !== el && idOf(it) == newId }) return Op.Err("The ID \"$newId\" is already used.")
        val prefix = if (el.attr("android:id")?.startsWith("@id/") == true) "@id/" else "@+id/"
        el.setAttr("android:id", prefix + newId)
        if (old != null) {
            for (e in allElements(root)) for (a in e.attributes) {
                if (a.name == "android:id") continue
                if (a.value == "@id/$old" || a.value == "@+id/$old") {
                    a.value = a.value.substringBefore("id/") + "id/" + newId
                }
            }
        }
        return Op.Ok(Unit)
    }
}
