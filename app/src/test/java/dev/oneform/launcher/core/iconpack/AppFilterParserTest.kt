package dev.oneform.launcher.core.iconpack

import dev.oneform.launcher.core.icons.IconStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.xml.stream.XMLInputFactory
import javax.xml.stream.XMLStreamConstants
import javax.xml.stream.XMLStreamReader

/** The JDK's StAX reader behind [XmlEvents], as Android's XmlPullParser is on the device. */
private class StaxEvents(private val r: XMLStreamReader) : XmlEvents {
    override fun next(): Int {
        if (!r.hasNext()) return XmlEvents.END_DOCUMENT
        return when (r.next()) {
            XMLStreamConstants.START_ELEMENT -> XmlEvents.START_TAG
            XMLStreamConstants.END_ELEMENT -> XmlEvents.END_TAG
            XMLStreamConstants.END_DOCUMENT -> XmlEvents.END_DOCUMENT
            else -> 0
        }
    }
    override val name: String? get() = if (r.isStartElement || r.isEndElement) r.localName else null
    override fun attr(name: String): String? = r.getAttributeValue(null, name)
}

class AppFilterParserTest {
    private fun parse(text: String) = AppFilterParser.parse(StaxEvents(XMLInputFactory.newInstance().createXMLStreamReader(text.reader())))
    private fun fixture() = parse(javaClass.getResource("/iconpack/appfilter.xml")!!.readText())

    @Test fun mappings() {
        val f = fixture()
        assertEquals("chrome", f.drawableFor("com.android.chrome/com.google.android.apps.chrome.Main"))
        assertEquals("example", f.drawableFor("com.example.app/com.example.app.MainActivity"))   // relative class, first wins
        assertEquals("chrome", f.drawableFor("com.android.chrome/some.OtherActivity"))             // same package
        assertNull(f.drawableFor("com.unknown/.A"))
        assertNull(f.drawableFor("com.missing.drawable/com.missing.drawable.A"))
        assertEquals(3, f.items.size)
    }

    @Test fun fallbackTreatment() {
        val f = fixture()
        assertEquals(listOf("back_a", "back_b"), f.backs)
        assertEquals(listOf("mask"), f.masks)
        assertEquals(listOf("upon"), f.upons)
        assertEquals(0.8f, f.scale, 0.0001f)
        assertTrue(f.hasFallback)
        assertEquals(f.pick(f.backs, "a/b"), f.pick(f.backs, "a/b"))   // stable per app
    }

    @Test fun calendarAndClock() {
        val f = fixture()
        assertEquals("calendar_", f.calendarFor("com.google.android.calendar/com.android.calendar.AllInOneActivity"))
        assertEquals("clock", f.clocks["com.google.android.deskclock/com.android.deskclock.DeskClock"])
    }

    @Test fun malformedDocumentKeepsWhatWasRead() {
        val f = parse("""<resources><item component="ComponentInfo{a.b/.C}" drawable="c"/><item component=""")
        assertEquals("c", f.drawableFor("a.b/a.b.C"))
    }

    @Test fun componentForms() {
        assertEquals("a.b/a.b.C", AppFilterParser.component("ComponentInfo{a.b/.C}"))
        assertEquals("a.b/x.y.C", AppFilterParser.component(" ComponentInfo{a.b/x.y.C} "))
        assertNull(AppFilterParser.component("ComponentInfo{a.b}"))
        assertNull(AppFilterParser.component("ComponentInfo{a.b/}"))
        assertNull(AppFilterParser.component("a.b/.C"))
        assertNull(AppFilterParser.component(null))
    }
}

class IconKeyTest {
    private val base = IconStyle()

    @Test fun keyChangesExactlyWhenAnInputChanges() {
        val v = IconStyle.version(100, 144, base, null, null)
        assertEquals(v, IconStyle.version(100, 144, IconStyle(), null, null))
        assertNotEquals(v, IconStyle.version(101, 144, base, null, null))
        assertNotEquals(v, IconStyle.version(100, 150, base, null, null))
        assertNotEquals(v, IconStyle.version(100, 144, base.copy(shape = "circle"), null, null))
        assertNotEquals(v, IconStyle.version(100, 144, base.copy(pack = "p"), null, null))
        assertNotEquals(
            IconStyle.version(100, 144, base.copy(pack = "p", packVersion = 1), null, null),
            IconStyle.version(100, 144, base.copy(pack = "p", packVersion = 2), null, null),
        )
        assertNotEquals(v, IconStyle.version(100, 144, base.copy(themed = true), null, null))
        assertNotEquals(v, IconStyle.version(100, 144, base, "pack:x:y", null))
        assertNotEquals(v, IconStyle.version(100, 144, base, null, 11))
    }

    @Test fun themeColoursMatterOnlyWhenThemed() {
        assertEquals(base.copy(plate = 1, glyph = 2).key, base.key)
        assertNotEquals(base.copy(themed = true, plate = 1).key, base.copy(themed = true, plate = 2).key)
    }
}
