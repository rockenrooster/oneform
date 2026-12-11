package dev.oneform.launcher.home

import dev.oneform.launcher.ui.SystemInsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** DESIGN 2.3: the reference phone (412 x 915 dp, gesture navigation, 5 x 6) and its derived metrics. */
class HomeMetricsTest {
    private val density = 2.625f
    private fun dp(v: Float) = v * density

    private fun reference(showPill: Boolean = true) = HomeMetrics(
        width = (412 * density).toInt(), height = (915 * density).toInt(), density = density, fontScale = 1f,
        insets = SystemInsets(0, dp(36f).toInt(), 0, dp(24f).toInt(), 0, 0, 0, dp(24f).toInt(), 0),
        cols = 5, rows = 6, dockCount = 5, showSearchPill = showPill,
    )

    @Test fun workspaceMatchesTheMockup() {
        val m = reference()
        assertEquals(44f, m.workspaceTop / density, 0.5f)          // status 36 + 8
        assertEquals(683f, (m.workspaceBottom - m.workspaceTop) / density, 0.5f)
        assertEquals(79.2f, m.cellWidth / density, 0.1f)
        assertEquals(113.8f, m.cellHeight / density, 0.2f)
    }

    @Test fun bottomStackMatchesTheMockup() {
        val m = reference()
        val h = 915f
        assertEquals(32f, h - m.pillBottom / density, 0.5f)        // .pill bottom: 32
        assertEquals(88f, h - m.dockBottom / density, 0.5f)        // .dock bottom: 88
        assertEquals(164f, h - m.indicatorBottom / density, 0.5f)  // .pi bottom: 164
        assertEquals(76f, (m.dockBottom - m.dockTop) / density, 0.5f)
    }

    @Test fun withoutThePillTheDockMovesDown() {
        val m = reference(showPill = false)
        assertEquals(32f, 915f - m.dockBottom / density, 0.5f)
    }

    @Test fun iconIs54dpWithLabels() {
        val m = reference()
        assertEquals(dp(54f).toInt().toFloat(), m.iconPx.toFloat(), 1f)
        assertTrue(m.showLabels)
    }

    @Test fun shortLandscapeCellsShrinkIconsAndDropLabels() {
        val m = HomeMetrics(
            width = (915 * density).toInt(), height = (412 * density).toInt(), density = density, fontScale = 1f,
            insets = SystemInsets(0, dp(24f).toInt(), 0, dp(24f).toInt(), 0, 0, 0, 0, 0),
            cols = 5, rows = 6, dockCount = 5,
        )
        assertFalse(m.showLabels)
        assertTrue(m.iconPx <= m.cellHeight)
        assertEquals(8, m.drawerColumns)
    }

    @Test fun drawerColumnsFollowTheWidthOnLargeScreens() {
        fun cols(wDp: Int, hDp: Int) = HomeMetrics(
            width = (wDp * density).toInt(), height = (hDp * density).toInt(), density = density, fontScale = 1f,
            insets = SystemInsets(0, dp(24f).toInt(), 0, dp(24f).toInt(), 0, 0, 0, 0, 0),
            cols = 6, rows = 5, dockCount = 6,
        ).drawerColumns
        assertEquals(6, cols(600, 960))   // small tablet, unfolded foldable
        assertEquals(7, cols(800, 1280))  // tablet, portrait
        assertEquals(10, cols(1280, 800)) // tablet, landscape: capped
    }
}
