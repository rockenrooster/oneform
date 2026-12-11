package dev.oneform.launcher.icons

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Golden-size checks (PLAN 09): mask coverage of each shape for an adaptive icon; legacy icons normalised. */
@RunWith(AndroidJUnit4::class)
class IconNormalizerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val renderer = IconRenderer(context, IconPackManager(context))
    private val size = 200

    private fun coverage(b: Bitmap): Float {
        var n = 0
        for (y in 0 until b.height) for (x in 0 until b.width) if (Color.alpha(b.getPixel(x, y)) > 127) n++
        return n.toFloat() / (b.width * b.height)
    }

    private fun adaptive() = AdaptiveIconDrawable(ColorDrawable(Color.RED), ColorDrawable(Color.TRANSPARENT))

    @Test fun shapesCoverWhatTheyShould() {
        val circle = coverage(renderer.renderDrawable(adaptive(), size, "circle"))
        val squircle = coverage(renderer.renderDrawable(adaptive(), size, "squircle"))
        val rounded = coverage(renderer.renderDrawable(adaptive(), size, "rounded"))
        assertEquals(Math.PI.toFloat() / 4f, circle, 0.02f)
        assertTrue("squircle $squircle", squircle > circle && squircle < 1f)
        assertTrue("rounded $rounded", rounded > circle && rounded < 1f)
        val system = coverage(renderer.renderDrawable(adaptive(), size, "system"))
        assertTrue("system $system", system > 0.6f && system <= 1f)
    }

    @Test fun shapedIconIsCentredAndFillsTheSquare() {
        val b = renderer.renderDrawable(adaptive(), size, "circle")
        assertEquals(0, Color.alpha(b.getPixel(2, 2)))
        assertEquals(255, Color.alpha(b.getPixel(size / 2, size / 2)))
        assertTrue(Color.alpha(b.getPixel(size / 2, 3)) > 0)
    }

    @Test fun legacyIconIsNormalised() {
        // A small 40 x 40 opaque square inside a 100 x 100 transparent bitmap: visible bounds are scanned and scaled.
        val src = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        for (y in 30 until 70) for (x in 30 until 70) src.setPixel(x, y, Color.BLUE)
        val legacy = BitmapDrawable(context.resources, src)
        val bare = renderer.renderDrawable(legacy, size, "system")
        // System shape: the visible square grows to 92% of the icon (anti-aliased edges count in the scan).
        assertEquals(0.92f, kotlin.math.sqrt(coverage(bare)), 0.03f)
        // A chosen shape: a plate in the shape, the icon at 70% on it.
        val plated = renderer.renderDrawable(legacy, size, "circle")
        assertEquals(Math.PI.toFloat() / 4f, coverage(plated), 0.02f)
        assertEquals(Color.BLUE, plated.getPixel(size / 2, size / 2))
    }
}
