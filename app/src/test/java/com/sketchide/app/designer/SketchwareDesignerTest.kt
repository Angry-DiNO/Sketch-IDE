package com.sketchide.app.designer

import com.sketchide.app.editor.Edit
import com.sketchide.app.editor.UndoManager
import com.sketchide.app.util.Op
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Text buffer with undo/redo, standing in for the code editor behind the designer. */
class FakeSink(initial: String) : TextSink {
    private var sb = StringBuilder(initial)
    val undo = UndoManager()
    override fun text() = sb.toString()
    override fun replace(newText: String) {
        val e = Edit.diff(text(), newText) ?: return
        e.applyForward(sb); undo.record(e)
    }
    /** Simulates typing in XML mode. */
    fun type(newText: String) = replace(newText)
    fun undoOne() { undo.undo()?.applyReverse(sb) }
    fun redoOne() { undo.redo()?.applyForward(sb) }
}

class SketchwareDesignerTest {
    private val sample = """<?xml version="1.0" encoding="utf-8"?>
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:tools="http://schemas.android.com/tools"
    android:layout_width="match_parent"
    android:layout_height="match_parent"
    android:orientation="vertical">

    <!-- keep me -->
    <TextView
        android:id="@+id/title"
        android:layout_width="wrap_content"
        android:layout_height="wrap_content"
        android:text="Hello"
        tools:text="Preview" />

    <com.example.FancyView
        android:id="@+id/fancy"
        android:layout_width="match_parent"
        android:layout_height="48dp"
        app:custom="yes" />
</LinearLayout>
"""

    private lateinit var sink: FakeSink
    private lateinit var d: DesignerDocument

    @Before fun setUp() {
        // The sample uses app: without declaring it; add the declaration so it is valid XML.
        sink = FakeSink(sample.replace("xmlns:tools=", "xmlns:app=\"http://schemas.android.com/apk/res-auto\"\n    xmlns:tools="))
        d = DesignerDocument(sink)
        assertTrue(d.reparse())
    }

    private fun comp(key: String) = ComponentPalette.byKey(key)!!
    private fun ok(r: Op<XmlElement>) = (r as Op.Ok).value

    // ---- palette
    @Test fun everyListedComponentCanBeInsertedAndSerialisesToValidXml() {
        for (c in ComponentPalette.all) {
            val doc = DesignerDocument(FakeSink(""))
            doc.reparse()
            val el = ok(doc.add(c))
            assertEquals(c.tag, el.name)
            assertTrue("${c.label}: reparse", DesignerDocument(FakeSink(XmlSerializer.serialize(doc.doc!!))).reparse())
            assertEquals(c.childTemplates.size, el.elements().size)
        }
    }

    @Test fun paletteHasAllRequestedCategoriesAndComponents() {
        val labels = ComponentPalette.all.map { it.label }
        for (want in listOf("LinearLayout (Horizontal)", "LinearLayout (Vertical)", "FrameLayout", "RelativeLayout", "ScrollView",
            "HorizontalScrollView", "TableLayout", "GridLayout", "RadioGroup", "CardView", "RecyclerView", "ViewPager", "TabLayout",
            "BottomNavigationView", "SwipeRefreshLayout", "TextView", "EditText", "Button", "ImageView", "ImageButton", "CheckBox",
            "RadioButton", "Switch", "ProgressBar", "SeekBar", "RatingBar", "Spinner", "WebView", "MaterialButton", "TextInputLayout",
            "TextInputEditText", "MaterialCardView", "FloatingActionButton", "Chip", "ChipGroup", "MaterialToolbar", "NavigationView")) {
            assertTrue("missing $want", want in labels)
        }
        assertEquals(ComponentPalette.categories.toSet(), ComponentPalette.all.map { it.category }.toSet())
        assertEquals(ComponentPalette.all.size, ComponentPalette.all.map { it.key }.toSet().size)
    }

    @Test fun addingDeclaresNamespaceAndReportsMissingDependency() {
        val fresh = DesignerDocument(FakeSink("")); fresh.reparse()
        ok(fresh.add(comp("androidx.cardview.widget.CardView")))
        assertEquals(ComponentPalette.APP_NS, fresh.root!!.attr("xmlns:app"))
        val c = comp("androidx.recyclerview.widget.RecyclerView")
        assertEquals("androidx.recyclerview:recyclerview", ComponentPalette.missingDependency(c, "dependencies { }"))
        assertNull(ComponentPalette.missingDependency(c, "implementation(\"androidx.recyclerview:recyclerview:1.3.2\")"))
        assertNull(ComponentPalette.missingDependency(comp("TextView"), "anything"))
    }

    @Test fun customViewTagValidation() {
        assertNull(ComponentPalette.customTagError("com.example.MyView"))
        assertNotNull(ComponentPalette.customTagError("MyView"))
        assertNotNull(ComponentPalette.customTagError("com.1bad.View"))
        assertNotNull(ComponentPalette.customTagError(""))
        val c = ComponentPalette.customComponent("com.example.MyView")
        val el = ok(d.add(c))
        assertEquals("com.example.MyView", el.name)
    }

    // ---- add / remove / duplicate / ids
    @Test fun addIntoSelectedContainerSelectsNewElementAndWritesXml() {
        val el = ok(d.add(comp("TextView")))
        assertEquals(d.root, LayoutOps.parentOf(d.root!!, el))
        assertEquals(el, d.selectedElement)
        assertTrue(sink.text().contains("@+id/textView1"))
        assertTrue(DesignerDocument(FakeSink(sink.text())).reparse())
    }

    @Test fun addInsideSelectedLayoutNotNextToIt() {
        val row = ok(d.add(comp("LinearLayout.H")))
        val tv = ok(d.add(comp("TextView")))   // row is selected, so it goes inside
        assertEquals(row, LayoutOps.parentOf(d.root!!, tv))
    }

    @Test fun nonContainerSelectionAddsAsSibling() {
        d.selected = listOf(1)  // the TextView
        val btn = ok(d.add(comp("Button")))
        assertEquals(d.root, LayoutOps.parentOf(d.root!!, btn))
    }

    @Test fun parentChildRulesAreEnforced() {
        val title = d.root!!.elements()[0]
        assertTrue(d.add(comp("Button"), parent = title) is Op.Err)
        val sv = ok(d.add(comp("ScrollView")))
        ok(d.add(comp("TextView"), parent = sv))
        assertTrue(d.add(comp("TextView"), parent = sv) is Op.Err)
        val til = ok(d.add(comp(ComponentPalette.all.first { it.label == "TextInputLayout" }.key), parent = d.root))
        assertTrue(LayoutOps.canContain(til) != null)   // already has its TextInputEditText
        assertTrue(LayoutOps.canContain(d.root!!) == null)
    }

    @Test fun removeSelectsParentAndRootCannotBeRemoved() {
        val title = d.root!!.elements()[0]
        assertTrue(d.remove(title) is Op.Ok)
        assertEquals(d.root, d.selectedElement)
        assertFalse(sink.text().contains("@+id/title"))
        assertTrue(d.remove(d.root!!) is Op.Err)
    }

    @Test fun duplicateGetsFreshIdsAndIsSelected() {
        val title = d.root!!.elements()[0]
        val copy = ok(d.duplicate(title))
        assertEquals("title1", LayoutOps.idOf(copy))
        assertEquals(copy, d.selectedElement)
        assertEquals(3, d.root!!.elements().size)
    }

    @Test fun copyAndPasteCreatesIndependentCopyWithUniqueIds() {
        val title = d.root!!.elements()[0]
        val pasted = ok(d.paste(title))
        assertTrue(LayoutOps.idOf(pasted) != "title")
        val ids = LayoutOps.allElements(d.root!!).mapNotNull(LayoutOps::idOf)
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test fun changingIdsUpdatesXmlAndRejectsClashes() {
        val title = d.root!!.elements()[0]
        assertTrue(d.renameId(title, "heading") is Op.Ok)
        assertTrue(sink.text().contains("@+id/heading"))
        assertTrue(d.renameId(title, "fancy") is Op.Err)
        assertTrue(d.renameId(title, "9x") is Op.Err)
    }

    // ---- properties
    private fun def(el: XmlElement, attr: String) = ComponentProperties.defsFor(el).first { it.attr == attr }

    @Test fun propertySectionsMatchTheComponent() {
        val tv = d.root!!.elements()[0]
        val attrs = ComponentProperties.defsFor(tv).map { it.attr }
        for (a in listOf("android:id", "android:layout_width", "android:visibility", "android:enabled", "android:clickable", "android:focusable",
            "android:alpha", "android:rotation", "android:layout_gravity", "android:layout_weight", "android:minWidth", "android:minHeight",
            "android:text", "android:textSize", "android:textColor", "android:textStyle", "android:fontFamily", "android:maxLines", "android:singleLine",
            "android:background", "android:elevation")) assertTrue("TextView needs $a", a in attrs)
        assertFalse("android:src" in attrs)
        val img = ComponentProperties.defsFor(ComponentPalette.byTag("ImageView")!!.let { XmlElement("ImageView") }).map { it.attr }
        assertTrue("android:src" in img && "android:scaleType" in img && "android:tint" in img && "android:contentDescription" in img)
        assertFalse("android:text" in img)
        val card = ComponentProperties.defsFor(XmlElement("com.google.android.material.card.MaterialCardView")).map { it.attr }
        assertTrue("app:cardCornerRadius" in card && "app:strokeColor" in card && "app:strokeWidth" in card)
        val lin = ComponentProperties.defsFor(d.root!!).map { it.attr }
        assertTrue("android:orientation" in lin)
    }

    @Test fun booleanPropertiesRemoveTheAttributeWhenSetToDefault() {
        val tv = d.root!!.elements()[0]
        assertTrue(d.setProperty(tv, def(tv, "android:clickable"), "true") is Op.Ok)
        assertEquals("true", tv.attr("android:clickable"))
        assertTrue(d.setProperty(tv, def(tv, "android:clickable"), "false") is Op.Ok)
        assertNull(tv.attr("android:clickable"))
        assertTrue(d.setProperty(tv, def(tv, "android:enabled"), "false") is Op.Ok)
        assertEquals("false", tv.attr("android:enabled"))
    }

    @Test fun propertyChangesGoToXmlAndInvalidValuesAreRejected() {
        val tv = d.root!!.elements()[0]
        assertTrue(d.setProperty(tv, def(tv, "android:alpha"), "0.5") is Op.Ok)
        assertTrue(d.setProperty(tv, def(tv, "android:alpha"), "2") is Op.Err)
        assertTrue(d.setProperty(tv, def(tv, "android:maxLines"), "-1") is Op.Err)
        assertTrue(d.setProperty(tv, def(tv, "android:textColor"), "red") is Op.Err)
        assertTrue(d.setProperty(tv, def(tv, "android:fontFamily"), "serif") is Op.Ok)
        assertTrue(sink.text().contains("""android:alpha="0.5""""))
        assertTrue(sink.text().contains("""android:fontFamily="serif""""))
        assertFalse(sink.text().contains("android:maxLines"))
    }

    @Test fun appAttributesDeclareTheNamespace() {
        val fresh = DesignerDocument(FakeSink("")); fresh.reparse()
        val card = ok(fresh.add(comp(ComponentPalette.all.first { it.label == "MaterialCardView" }.key)))
        assertTrue(fresh.setProperty(card, def(card, "app:strokeWidth"), "2dp") is Op.Ok)
        assertEquals(ComponentPalette.APP_NS, fresh.root!!.attr("xmlns:app"))
    }

    @Test fun otherAttributesCanBeEditedAndUnknownPrefixesRefused() {
        val fancy = d.root!!.elements()[1]
        assertTrue(ComponentProperties.otherAttributes(fancy).any { it.name == "app:custom" })
        assertTrue(d.setRawAttribute(fancy, "app:custom", "no") is Op.Ok)
        assertEquals("no", fancy.attr("app:custom"))
        assertTrue(d.setRawAttribute(fancy, "foo:bar", "1") is Op.Err)
        assertTrue(d.setRawAttribute(fancy, "bad name", "1") is Op.Err)
        assertTrue(d.setRawAttribute(fancy, "app:custom", "") is Op.Ok)
        assertNull(fancy.attr("app:custom"))
    }

    // ---- serialization / parsing / unknown content
    @Test fun unknownContentCommentsAndNamespacesSurviveDesignEdits() {
        val title = d.root!!.elements()[0]
        d.setProperty(title, def(title, "android:text"), "Changed")
        val text = sink.text()
        assertTrue(text.contains("<!-- keep me -->"))
        assertTrue(text.contains("""tools:text="Preview""""))
        assertTrue(text.contains("com.example.FancyView"))
        assertTrue(text.contains("""app:custom="yes""""))
        assertTrue(text.contains("xmlns:tools="))
        val again = XmlSerializer.serialize((XmlParser.parse(text) as ParseResult.Ok).doc)
        assertEquals(text, again)
    }

    @Test fun parseErrorsReportLineAndColumn() {
        sink.type(sink.text().replace("</LinearLayout>", ""))
        assertFalse(d.reparse())
        val p = d.problem!!
        assertTrue(p.line >= 1 && p.column >= 1)
        assertTrue(p.toString().startsWith("Line "))
    }

    // ---- invalid XML recovery
    @Test fun invalidXmlBlocksDesignEditsKeepsLastGoodTreeAndCanRecover() {
        val good = sink.text()
        sink.type(good.replace("<TextView", "<TextView <"))
        assertFalse(d.reparse())
        assertNotNull(d.root)                       // last valid tree still drives the preview
        assertNotNull(d.blocked())
        val before = sink.text()
        assertTrue(d.add(comp("Button")) is Op.Err)
        assertEquals("invalid text must never be overwritten", before, sink.text())
        assertTrue(d.recover())
        assertEquals(good, sink.text())
        assertNull(d.problem)
        assertTrue(d.add(comp("Button")) is Op.Ok)
        // recovery is itself undoable
        sink.undoOne(); sink.undoOne()
        assertEquals(before, sink.text())
    }

    @Test fun readOnlyFilesRefuseDesignEdits() {
        d.readOnly = true
        assertTrue(d.add(comp("Button")) is Op.Err)
    }

    // ---- undo / redo across visual and XML edits
    @Test fun undoRedoSpanVisualAndXmlEdits() {
        val original = sink.text()
        ok(d.add(comp("Button")))                                   // visual edit
        val afterVisual = sink.text()
        sink.type(afterVisual.replace("Hello", "Hello world"))      // XML edit
        d.reparse()
        assertEquals("Hello world", d.root!!.elements()[0].attr("android:text")!!.let { it })
        sink.undoOne(); d.reparse()
        assertEquals(afterVisual, sink.text())
        assertEquals("Hello", d.root!!.elements()[0].attr("android:text"))
        sink.undoOne(); d.reparse()
        assertEquals(original, sink.text())
        assertEquals(2, d.root!!.elements().size)
        sink.redoOne(); d.reparse()
        assertEquals(3, d.root!!.elements().size)
    }

    // ---- hierarchy and preview synchronisation
    @Test fun hierarchyFollowsEveryEditFromEitherMode() {
        assertEquals(listOf("LinearLayout", "TextView", "FancyView"), d.rows().map { it.element.simpleName })
        ok(d.add(comp("Button")))
        assertEquals(listOf("LinearLayout", "TextView", "FancyView", "Button"), d.rows().map { it.element.simpleName })
        sink.type(sink.text().replace("<com.example.FancyView", "<Spinner").replace("app:custom=\"yes\" />", "/>"))
        assertTrue(d.reparse())
        assertTrue(d.rows().map { it.element.simpleName }.contains("Spinner"))
    }

    @Test fun hierarchySelectionPathMatchesPreviewSelection() {
        val title = d.root!!.elements()[0]
        d.selected = LayoutOps.pathOf(d.root!!, title)
        assertEquals(title, d.selectedElement)
        assertEquals(1, d.rows().first { it.element === title }.depth)
        assertEquals(d.selected, d.rows().first { it.element === title }.path)
    }

    @Test fun collapsedLayoutsHideTheirChildren() {
        val row = ok(d.add(comp("LinearLayout.H")))
        ok(d.add(comp("TextView")))
        val rowPath = LayoutOps.pathOf(d.root!!, row)!!
        assertEquals(5, d.rows().size)
        d.collapsed += rowPath
        assertEquals(4, d.rows().size)
        assertTrue(d.rows().first { it.element === row }.collapsed)
    }

    @Test fun revisionAdvancesSoThePreviewRedrawsOnEveryChange() {
        val r0 = d.revision
        ok(d.add(comp("Button")))
        val r1 = d.revision
        assertTrue(r1 > r0)
        sink.type(sink.text().replace("Hello", "Bye")); d.reparse()
        assertTrue(d.revision > r1)
        assertEquals("Bye", d.root!!.elements()[0].attr("android:text"))
    }

    @Test fun emptyFileShowsAVirtualDocumentThatIsNotWrittenUntilTheFirstEdit() {
        val s = FakeSink(""); val e = DesignerDocument(s); e.reparse()
        assertTrue(e.virtual); assertEquals("", s.text())
        ok(e.add(comp("TextView")))
        assertFalse(e.virtual); assertTrue(s.text().contains("<TextView"))
    }

    @Test fun moveUpDownAndIntoOtherParent() {
        val title = d.root!!.elements()[0]
        assertTrue(d.moveBy(title, 1) is Op.Ok)
        assertEquals("FancyView", d.root!!.elements()[0].simpleName)
        assertTrue(d.moveBy(title, 1) is Op.Err)
        val row = ok(d.add(comp("FrameLayout")))
        assertTrue(d.move(title, row, -1) is Op.Ok)
        assertEquals(row, LayoutOps.parentOf(d.root!!, title))
    }
}

class PaletteModelTest {
    private val allOpen = ComponentPalette.categories.toSet() + setOf(PaletteModel.RECENT, PaletteModel.FAVORITES, PaletteModel.CUSTOM)

    @Test fun sectionsAreInTheRequestedOrder() {
        val headers = PaletteModel.rows("", emptySet(), emptyList(), emptyList(), emptySet()).filterIsInstance<PaletteRow.Header>()
        assertEquals(listOf("Layouts", "AndroidX", "Widgets", "Material Components", "Custom"), headers.map { it.id })
    }

    @Test fun collapsedSectionsHideTheirItems() {
        val rows = PaletteModel.rows("", emptySet(), emptyList(), emptyList(), setOf("Widgets"))
        assertTrue(rows.filterIsInstance<PaletteRow.Item>().all { it.component.category == "Widgets" })
    }

    @Test fun searchFindsByLabelAndTagIgnoringCase() {
        val rows = PaletteModel.rows("chip", emptySet(), emptyList(), emptyList(), emptySet()).filterIsInstance<PaletteRow.Item>()
        assertEquals(setOf("Chip", "ChipGroup"), rows.map { it.component.label }.toSet())
        assertTrue(PaletteModel.rows("zzzz", emptySet(), emptyList(), emptyList(), emptySet()).isEmpty())
        assertTrue(PaletteModel.rows("material.card", emptySet(), emptyList(), emptyList(), emptySet()).isNotEmpty())
    }

    @Test fun recentAndFavoritesSectionsAppearWhenUsed() {
        val rows = PaletteModel.rows("", setOf("TextView"), listOf("Button", "TextView"), emptyList(), allOpen)
        val headers = rows.filterIsInstance<PaletteRow.Header>().map { it.id }
        assertEquals("Recently used", headers[0]); assertEquals("Favorites", headers[1])
        val favItem = rows.filterIsInstance<PaletteRow.Item>().first { it.component.key == "TextView" }
        assertTrue(favItem.favorite)
    }

    @Test fun recentListIsMostRecentFirstWithoutDuplicatesAndCapped() {
        var l = emptyList<String>()
        for (k in listOf("a", "b", "c", "a")) l = PaletteModel.pushRecent(l, k)
        assertEquals(listOf("a", "c", "b"), l)
        for (i in 1..20) l = PaletteModel.pushRecent(l, "k$i")
        assertEquals(PaletteModel.MAX_RECENT, l.size)
        assertEquals("k20", l.first())
    }

    @Test fun favoritesToggle() {
        assertEquals(setOf("x"), PaletteModel.toggle(emptySet(), "x"))
        assertEquals(emptySet<String>(), PaletteModel.toggle(setOf("x"), "x"))
    }

    @Test fun customViewsAppearUnderCustomWithAnAddRow() {
        val rows = PaletteModel.rows("", emptySet(), emptyList(), listOf("com.example.MyView"), allOpen)
        assertTrue(rows.any { it is PaletteRow.Item && it.component.tag == "com.example.MyView" })
        assertTrue(rows.last() is PaletteRow.AddCustom)
        assertEquals("com.example.MyView", PaletteModel.resolve("custom:com.example.MyView")!!.tag)
        assertNull(PaletteModel.resolve("custom:bad"))
        assertEquals("TextView", PaletteModel.resolve("TextView")!!.tag)
    }
}

class ComponentIconTest {
    @Test fun glyphsAreShortAndReadable() {
        assertEquals("LL", ComponentIcon.glyph("LinearLayout"))
        assertEquals("TV", ComponentIcon.glyph("TextView"))
        assertEquals("MB", ComponentIcon.glyph("MaterialButton"))
        assertEquals("Chip".take(2), ComponentIcon.glyph("Chip"))
        assertEquals("X", ComponentIcon.glyph("x"))
    }
}
