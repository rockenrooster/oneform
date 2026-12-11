package dev.oneform.launcher.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class IconDbTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: IconDb

    @Before fun open() {
        context.deleteDatabase(NAME)
        db = IconDb(context, NAME)
    }

    @After fun close() {
        db.close()
        context.deleteDatabase(NAME)
    }

    private fun bitmap(): Bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
        for (y in 0 until 64) for (x in 0 until 64) setPixel(x, y, Color.argb(255 - x, x * 4, y * 4, (x + y) * 2))
    }

    @Test fun bitmapsRoundTripLosslessly() {
        val key = IconDb.Key("com.example/.Main", 0)
        val original = bitmap()
        db.put(key, "1:142", "Example", original)
        val entry = db.get(listOf(key))[key]
        assertNotNull(entry)
        assertEquals("Example", entry!!.label)
        assertEquals("1:142", entry.version)
        val decoded = IconDb.decode(entry.bitmap)!!
        assertEquals(64, decoded.width)
        for (y in 0 until 64 step 7) for (x in 0 until 64 step 7) {
            val a = original.getPixel(x, y)
            val b = decoded.getPixel(x, y)
            // Lossless up to premultiplied-alpha rounding.
            assertTrue("pixel $x,$y", Color.alpha(a) == Color.alpha(b) && kotlin.math.abs(Color.red(a) - Color.red(b)) <= 1)
        }
    }

    @Test fun versionsAndDeleteMissing() {
        val a = IconDb.Key("a/.A", 0)
        val b = IconDb.Key("b/.B", 0)
        db.put(a, "1", "A", bitmap())
        db.put(b, "2", "B", bitmap())
        db.put(a, "3", "A", bitmap())   // replace
        assertEquals(mapOf(a to "3", b to "2"), db.versions())
        db.deleteMissing(setOf(b))
        assertEquals(setOf(b), db.versions().keys)
    }

    private companion object {
        const val NAME = "test-icons.db"
    }
}
