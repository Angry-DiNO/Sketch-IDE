package com.sketchide.app.designer

import java.io.File

/** String, colour and dimension resources found in a project's res values folders. */
class ProjectResources(
    val strings: Map<String, String> = emptyMap(),
    val colors: Map<String, String> = emptyMap(),
    val dimens: Map<String, String> = emptyMap(),
) {
    companion object {
        val EMPTY = ProjectResources()

        fun parseInto(
            xml: String,
            strings: MutableMap<String, String>, colors: MutableMap<String, String>, dimens: MutableMap<String, String>,
        ) {
            val r = XmlParser.parse(xml) as? ParseResult.Ok ?: return
            if (r.doc.root.name != "resources") return
            for (e in r.doc.root.elements()) {
                val name = e.attr("name") ?: continue
                val text = e.children.filterIsInstance<XmlText>().joinToString("") { it.raw }.trim()
                when (e.name) {
                    "string" -> strings[name] = XmlEntities.decode(text).removeSurrounding("\"")
                    "color" -> colors[name] = text
                    "dimen" -> dimens[name] = text
                }
            }
        }

        fun load(projectRoot: File): ProjectResources {
            val s = HashMap<String, String>(); val c = HashMap<String, String>(); val d = HashMap<String, String>()
            projectRoot.walkTopDown().maxDepth(7)
                .onEnter { it.name != "build" && !it.name.startsWith(".") }
                .filter { it.isFile && it.extension == "xml" && it.parentFile?.name == "values" && it.length() < 500_000 }
                .forEach { f -> runCatching { parseInto(f.readText(), s, c, d) } }
            return ProjectResources(s, c, d)
        }
    }
}

object ColorParser {
    private val named = mapOf(
        "white" to 0xFFFFFFFF.toInt(), "black" to 0xFF000000.toInt(), "transparent" to 0,
        "darker_gray" to 0xFFAAAAAA.toInt(), "background_dark" to 0xFF000000.toInt(),
        "background_light" to 0xFFFFFFFF.toInt(), "holo_blue_light" to 0xFF33B5E5.toInt(),
        "holo_red_light" to 0xFFFF4444.toInt(), "holo_green_light" to 0xFF99CC00.toInt(),
        "holo_orange_light" to 0xFFFFBB33.toInt(),
    )

    /** Parses a colour reference/literal to ARGB, or null if it cannot be resolved. */
    fun parse(value: String, res: ProjectResources, depth: Int = 0): Int? {
        val v = value.trim()
        if (depth > 5) return null
        if (v.startsWith("#")) {
            val h = v.substring(1)
            if (!h.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
            return when (h.length) {
                3 -> argb3(h)
                4 -> argb4(h)
                6 -> (0xFF000000L or h.toLong(16)).toInt()
                8 -> h.toLong(16).toInt()
                else -> null
            }
        }
        if (v.startsWith("@android:color/")) return named[v.removePrefix("@android:color/")]
        if (v.startsWith("@color/")) return res.colors[v.removePrefix("@color/")]?.let { parse(it, res, depth + 1) }
        return null
    }

    private fun argb3(h: String): Int {
        val r = "${h[0]}${h[0]}".toInt(16); val g = "${h[1]}${h[1]}".toInt(16); val b = "${h[2]}${h[2]}".toInt(16)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
    private fun argb4(h: String): Int {
        val a = "${h[0]}${h[0]}".toInt(16); val r = "${h[1]}${h[1]}".toInt(16)
        val g = "${h[2]}${h[2]}".toInt(16); val b = "${h[3]}${h[3]}".toInt(16)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }
}

enum class DimenUnit { DP, SP, PX, PT, MM, IN }

data class Dimen(val value: Float, val unit: DimenUnit)

object DimenParser {
    private val re = Regex("""^(-?\d+(?:\.\d+)?)(dp|dip|sp|px|pt|mm|in)$""")

    fun parse(value: String, res: ProjectResources, depth: Int = 0): Dimen? {
        val v = value.trim()
        if (depth > 5) return null
        if (v.startsWith("@dimen/")) return res.dimens[v.removePrefix("@dimen/")]?.let { parse(it, res, depth + 1) }
        val m = re.matchEntire(v) ?: return null
        val unit = when (m.groupValues[2]) {
            "dp", "dip" -> DimenUnit.DP; "sp" -> DimenUnit.SP; "px" -> DimenUnit.PX
            "pt" -> DimenUnit.PT; "mm" -> DimenUnit.MM; else -> DimenUnit.IN
        }
        return Dimen(m.groupValues[1].toFloat(), unit)
    }
}
