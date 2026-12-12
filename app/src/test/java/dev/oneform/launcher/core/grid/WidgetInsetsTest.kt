package dev.oneform.launcher.core.grid

import dev.oneform.launcher.core.grid.WidgetInsets.Edge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Per-widget fine-tuning: "+1" grows an edge by 1 dp, within the cell area, and survives the options text. */
class WidgetInsetsTest {
    @Test
    fun growOneEdgeAndAll() {
        val d = WidgetInsets.DEFAULT
        assertEquals(WidgetInsets(7, 8, 8, 8), d.grow(Edge.LEFT, 1, 300, 150))
        assertEquals(WidgetInsets(9, 8, 8, 8), d.grow(Edge.LEFT, -1, 300, 150))
        assertEquals(WidgetInsets(5, 5, 5, 5), d.grow(null, 3, 300, 150))
        assertEquals(1, d.grow(Edge.TOP, 1, 300, 150).growth(Edge.TOP))
        assertEquals(-4, d.grow(Edge.RIGHT, -4, 300, 150).growth(Edge.RIGHT))
    }

    @Test
    fun clampedToTheArea() {
        // Never past the area's edge (no negative margins).
        assertEquals(WidgetInsets(0, 0, 0, 0), WidgetInsets.DEFAULT.grow(null, 20, 300, 150))
        // Content keeps 32 dp: a 100 x 60 area can shrink to 32 x 32 at most, and stays centred.
        val small = WidgetInsets.DEFAULT.grow(null, -100, 100, 60)
        assertEquals(WidgetInsets(34, 14, 34, 14), small)
        // An area that shrank (grid change) pulls stored margins back in proportion.
        assertEquals(WidgetInsets(23, 8, 5, 8), WidgetInsets(40, 8, 8, 8).clamp(60, 100))
    }

    @Test
    fun optionsText() {
        assertEquals(WidgetInsets.DEFAULT, WidgetInsets.parse(null))
        assertEquals(WidgetInsets.DEFAULT, WidgetInsets.parse("inset=1,2"))
        assertEquals(WidgetInsets.DEFAULT, WidgetInsets.parse("inset=a,b,c,d"))
        val i = WidgetInsets(3, 8, 10, 0)
        val text = WidgetInsets.write(null, i)
        assertEquals("inset=3,8,10,0", text)
        assertEquals(i, WidgetInsets.parse(text))
        // Other keys stay; the default removes only its own key.
        assertEquals("x=1;inset=3,8,10,0", WidgetInsets.write("x=1", i))
        assertEquals("x=1", WidgetInsets.write("x=1;inset=3,8,10,0", WidgetInsets.DEFAULT))
        assertNull(WidgetInsets.write("inset=3,8,10,0", WidgetInsets.DEFAULT))
    }
}
