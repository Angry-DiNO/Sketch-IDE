package com.sketchide.app.designer

import com.sketchide.app.util.Op
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignerTest {

    private val sample = """<?xml version="1.0" encoding="utf-8"?>
<!-- top comment -->
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:app="http://schemas.android.com/apk/res-auto"
    android:layout_width="match_parent"
    android:layout_height="match_parent"
    android:orientation="vertical">

    <!-- keep me -->
    <TextView
        android:id="@+id/title"
        android:layout_width="wrap_content"
        android:layout_height="wrap_content"
        android:text="Hello &amp; welcome"
        app:customThing="x"
        tools:ignore="HardcodedText" />

    <com.example.FancyView
        android:id="@+id/fancy"
        android:layout_width="match_parent"
        android:layout_height="40dp">

        <Child foo="bar" />
    </com.example.FancyView>

    <Button
        android:id="@+id/ok"
        android:layout_width="wrap_content"
        android:layout_height="wrap_content"
        android:layout_below="@id/title"
        android:text="OK" />
</LinearLayout>
"""

    private fun parse(s: String = sample): XmlDocument = (XmlParser.parse(s) as ParseResult.Ok).doc

    // ---- parsing ----
    @Test fun parsesStructure() {
        val d = parse()
        assertEquals("LinearLayout", d.root.name)
        assertEquals(listOf("TextView", "com.example.FancyView", "Button"), d.root.elements().map { it.name })
        assertEquals("<?xml version=\"1.0\" encoding=\"utf-8\"?>", d.declaration)
        assertEquals(1, d.prolog.size)
    }

    @Test fun reportsInvalidXmlWithLineAndColumn() {
        val cases = mapOf(
            "<a><b></a>" to "Mismatched",
            "<a>" to "Unclosed",
            "<a b=c/>" to "quoted",
            "<a b=\"1\" b=\"2\"/>" to "Duplicate",
            "<a/><b/>" to "after the root",
            "" to "empty",
            "<a b=\"<\"/>" to "not allowed",
            "plain text" to "root element",
        )
        for ((src, expected) in cases) {
            val r = XmlParser.parse(src)
            assertTrue("$src -> $r", r is ParseResult.Error && r.message.contains(expected, ignoreCase = true))
        }
        val err = XmlParser.parse("<a>\n  <b>\n</a>") as ParseResult.Error
        assertEquals(3, err.line)
    }

    // ---- serialization & preservation ----
    @Test fun serializationIsIdempotent() {
        val once = XmlSerializer.serialize(parse())
        val twice = XmlSerializer.serialize(parse(once))
        assertEquals(once, twice)
    }

    @Test fun unknownContentSurvivesRoundTrip() {
        val out = XmlSerializer.serialize(parse())
        assertTrue(out.contains("<!-- top comment -->"))
        assertTrue(out.contains("<!-- keep me -->"))
        assertTrue(out.contains("<com.example.FancyView"))
        assertTrue(out.contains("<Child foo=\"bar\" />"))
        assertTrue(out.contains("app:customThing=\"x\""))
        assertTrue(out.contains("tools:ignore=\"HardcodedText\""))
        assertTrue(out.contains("Hello &amp; welcome"))
        assertTrue(out.contains("android:layout_below=\"@id/title\""))
        assertTrue(out.startsWith("<?xml version=\"1.0\" encoding=\"utf-8\"?>"))
    }

    @Test fun attributeOrderAndQuotesArePreserved() {
        val d = parse("<a z=\"1\" b='2' c=\"3\"/>")
        val out = XmlSerializer.serialize(d)
        assertTrue(out.indexOf("z=") < out.indexOf("b=") && out.indexOf("b=") < out.indexOf("c="))
        assertTrue(out.contains("b='2'"))
    }

    @Test fun textContentAndWhitespaceOnlyValuesAreKept() {
        val d = parse("<resources><string name=\"a\">Hi there</string><string name=\"sp\"> </string><item><![CDATA[x<y]]></item></resources>")
        val out = XmlSerializer.serialize(d)
        assertTrue(out.contains("<string name=\"a\">Hi there</string>"))
        assertTrue(out.contains("<string name=\"sp\"> </string>"))
        assertTrue(out.contains("<![CDATA[x<y]]>"))
        assertEquals(out, XmlSerializer.serialize(parse(out)))
    }

    @Test fun entityDecodeEncode() {
        assertEquals("a & b < c", XmlEntities.decode("a &amp; b &lt; c"))
        assertEquals("A", XmlEntities.decode("&#65;&#x41;".substring(0, 5)))
        assertEquals("&nbsp;", XmlEntities.decode("&nbsp;"))
        assertEquals("a &amp; &quot;b&quot; &lt;", XmlEntities.encodeAttr("a & \"b\" <"))
    }

    // ---- properties and design-to-XML sync ----
    private fun root() = parse().root
    private fun def(el: XmlElement, attr: String) = ComponentProperties.defsFor(el).first { it.attr == attr }

    @Test fun designChangeUpdatesXml() {
        val doc = parse()
        val title = doc.root.elements()[0]
        assertTrue(ComponentProperties.apply(doc.root, title, def(title, "android:text"), "New <title> & more") is Op.Ok)
        ComponentProperties.apply(doc.root, title, def(title, "android:layout_margin"), "12")
        ComponentProperties.apply(doc.root, title, def(title, "android:textColor"), "#FF0000")
        ComponentProperties.apply(doc.root, title, def(title, "android:visibility"), "gone")

        val reparsed = parse(XmlSerializer.serialize(doc))
        val t = reparsed.root.elements()[0]
        assertEquals("New <title> & more", ComponentProperties.displayValue(t, def(t, "android:text")))
        assertEquals("12dp", t.attr("android:layout_margin"))
        assertEquals("#FF0000", t.attr("android:textColor"))
        assertEquals("gone", t.attr("android:visibility"))
        // untouched unknown content is still there
        assertEquals("x", t.attr("app:customThing"))
        assertEquals("com.example.FancyView", reparsed.root.elements()[1].name)
    }

    @Test fun invalidPropertyValuesAreRejectedAndLeaveXmlUnchanged() {
        val doc = parse()
        val title = doc.root.elements()[0]
        val before = XmlSerializer.serialize(doc)
        assertTrue(ComponentProperties.apply(doc.root, title, def(title, "android:textColor"), "red") is Op.Err)
        assertTrue(ComponentProperties.apply(doc.root, title, def(title, "android:layout_width"), "") is Op.Err)
        assertTrue(ComponentProperties.apply(doc.root, title, def(title, "android:layout_width"), "huge") is Op.Err)
        assertTrue(ComponentProperties.apply(doc.root, title, def(title, "android:visibility"), "hidden") is Op.Err)
        assertTrue(ComponentProperties.apply(doc.root, title, def(title, "android:gravity"), "sideways") is Op.Err)
        assertEquals(before, XmlSerializer.serialize(doc))
    }

    @Test fun clearingAPropertyRemovesTheAttribute() {
        val doc = parse()
        val title = doc.root.elements()[0]
        ComponentProperties.apply(doc.root, title, def(title, "android:text"), "")
        assertNull(title.attr("android:text"))
    }

    @Test fun sizeAndGravityNormalisation() {
        val d = ComponentProperties.defsFor(root().elements()[0])
        val size = d.first { it.attr == "android:layout_width" }
        assertEquals(Op.Ok("match_parent"), ComponentProperties.normalize(size, " match_parent "))
        assertEquals(Op.Ok("48dp"), ComponentProperties.normalize(size, "48"))
        val g = d.first { it.attr == "android:gravity" }
        assertEquals(Op.Ok("top|end"), ComponentProperties.normalize(g, "top | end"))
    }

    @Test fun propertiesDependOnComponentType() {
        val r = root()
        assertTrue(ComponentProperties.defsFor(r).any { it.attr == "android:orientation" })
        assertFalse(ComponentProperties.defsFor(r).any { it.attr == "android:text" })
        assertTrue(ComponentProperties.defsFor(r.elements()[2]).any { it.attr == "android:textSize" })
    }

    // ---- id management ----
    @Test fun renamingIdUpdatesReferences() {
        val doc = parse()
        val title = doc.root.elements()[0]
        assertTrue(LayoutOps.renameId(doc.root, title, "heading") is Op.Ok)
        assertEquals("@+id/heading", title.attr("android:id"))
        assertEquals("@id/heading", doc.root.elements()[2].attr("android:layout_below"))
        assertTrue(LayoutOps.renameId(doc.root, title, "ok") is Op.Err) // already used
        assertTrue(LayoutOps.renameId(doc.root, title, "1bad") is Op.Err)
    }

    // ---- structure edits ----
    @Test fun addsComponentFromPaletteWithUniqueId() {
        val doc = parse()
        val tv = ComponentPalette.byTag("TextView")!!
        val a = LayoutOps.newElement(doc.root, tv)
        LayoutOps.add(doc.root, a)
        val b = LayoutOps.newElement(doc.root, tv)
        LayoutOps.add(doc.root, b, 0)
        assertEquals("@+id/textView1", a.attr("android:id"))
        assertEquals("@+id/textView2", b.attr("android:id"))
        assertTrue(doc.root.children.first() === b)
        assertTrue(parse(XmlSerializer.serialize(doc)).root.elements().size == 5)
    }

    @Test fun everyPaletteComponentSerializesToValidXml() {
        val doc = LayoutOps.newDocument()
        for (c in ComponentPalette.all) LayoutOps.add(doc.root, LayoutOps.newElement(doc.root, c).also { if (c.container) Unit })
        val out = XmlSerializer.serialize(doc)
        val back = (XmlParser.parse(out) as ParseResult.Ok).doc
        assertEquals(ComponentPalette.all.size, back.root.elements().size)
        assertEquals(ComponentPalette.all.size, back.root.elements().mapNotNull { LayoutOps.idOf(it) }.toSet().size)
    }

    @Test fun nonContainersAndScrollViewsRejectChildren() {
        val doc = parse()
        val tv = doc.root.elements()[0]
        val x = LayoutOps.newElement(doc.root, ComponentPalette.byTag("Button")!!)
        assertTrue(LayoutOps.add(tv, x) is Op.Err)
        val sv = XmlElement("ScrollView")
        assertTrue(LayoutOps.add(sv, x) is Op.Ok)
        assertTrue(LayoutOps.add(sv, LayoutOps.newElement(doc.root, ComponentPalette.byTag("Button")!!)) is Op.Err)
    }

    @Test fun deleteAndDuplicate() {
        val doc = parse()
        val ok = doc.root.elements()[2]
        val copy = (LayoutOps.duplicate(doc.root, ok) as Op.Ok).value
        assertEquals("@+id/ok1", copy.attr("android:id"))
        assertEquals(4, doc.root.elements().size)
        assertTrue(doc.root.elements()[3] === copy)
        assertTrue(LayoutOps.remove(doc.root, copy) is Op.Ok)
        assertEquals(3, doc.root.elements().size)
        assertTrue(LayoutOps.remove(doc.root, doc.root) is Op.Err)
        assertTrue(LayoutOps.duplicate(doc.root, doc.root) is Op.Err)
    }

    @Test fun movesBetweenParentsWithoutLosingContent() {
        val doc = parse()
        val fancy = doc.root.elements()[1]
        val button = doc.root.elements()[2]
        // custom views are not containers: moving into them is rejected and changes nothing
        assertTrue(LayoutOps.move(doc.root, button, fancy, -1) is Op.Err)
        assertEquals(3, doc.root.elements().size)
        val frame = XmlElement("FrameLayout")
        LayoutOps.add(doc.root, frame)
        assertTrue(LayoutOps.move(doc.root, button, frame, -1) is Op.Ok)
        assertEquals(3, doc.root.elements().size)
        assertTrue(frame.elements().last() === button)
        assertEquals("OK", button.attr("android:text"))
        // cannot move into own descendant or move the root
        assertTrue(LayoutOps.move(doc.root, frame, button, -1) is Op.Err)
        assertTrue(LayoutOps.move(doc.root, doc.root, frame, 0) is Op.Err)
    }

    @Test fun reorderWithinParent() {
        val doc = parse()
        val title = doc.root.elements()[0]
        assertTrue(LayoutOps.moveBy(doc.root, title, +1) is Op.Ok)
        assertEquals("com.example.FancyView", doc.root.elements()[0].name)
        assertTrue(doc.root.elements()[1] === title)
        assertTrue(LayoutOps.moveBy(doc.root, doc.root.elements()[0], -1) is Op.Err)
        // reorder through move() adjusts index when moving down
        val first = doc.root.elements()[0]
        assertTrue(LayoutOps.move(doc.root, first, doc.root, doc.root.children.size) is Op.Ok)
        assertTrue(doc.root.elements().last() === first)
    }

    @Test fun pathsRoundTrip() {
        val doc = parse()
        val child = doc.root.elements()[1].elements()[0]
        val path = LayoutOps.pathOf(doc.root, child)!!
        assertTrue(LayoutOps.byPath(doc.root, path) === child)
        assertEquals(path.take(1), LayoutOps.nearestPath(doc.root, path.take(1) + listOf(99)))
        assertNull(LayoutOps.byPath(doc.root, listOf(99)))
    }

    // ---- resources & colours ----
    @Test fun loadsStringsColorsAndDimens() {
        val s = HashMap<String, String>(); val c = HashMap<String, String>(); val d = HashMap<String, String>()
        ProjectResources.parseInto(
            """<resources><string name="app">My &amp; App</string><color name="brand">#112233</color>
               <color name="alias">@color/brand</color><dimen name="pad">16dp</dimen></resources>""", s, c, d,
        )
        val res = ProjectResources(s, c, d)
        assertEquals("My & App", res.strings["app"])
        assertEquals(0xFF112233.toInt(), ColorParser.parse("@color/alias", res))
        assertEquals(Dimen(16f, DimenUnit.DP), DimenParser.parse("@dimen/pad", res))
    }

    @Test fun parsesColorsAndDimensions() {
        val r = ProjectResources.EMPTY
        assertEquals(0xFFFF0000.toInt(), ColorParser.parse("#F00", r))
        assertEquals(0x80FF0000.toInt(), ColorParser.parse("#80FF0000", r))
        assertEquals(0xFFFFFFFF.toInt(), ColorParser.parse("@android:color/white", r))
        assertNull(ColorParser.parse("#12", r))
        assertNull(ColorParser.parse("@color/missing", r))
        assertEquals(Dimen(14.5f, DimenUnit.SP), DimenParser.parse("14.5sp", r))
        assertNull(DimenParser.parse("big", r))
    }

    @Test fun newDocumentIsValid() {
        val out = XmlSerializer.serialize(LayoutOps.newDocument())
        assertNotNull((XmlParser.parse(out) as? ParseResult.Ok)?.doc)
        assertTrue(out.contains("xmlns:android"))
    }
}
