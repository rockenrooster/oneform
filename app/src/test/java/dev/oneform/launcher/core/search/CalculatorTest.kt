package dev.oneform.launcher.core.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The calculator in search: sums are evaluated, everything else (app names, numbers alone) is not. */
class CalculatorTest {
    private fun calc(s: String) = Calculator.evaluate(s)?.let { Calculator.format(it) }

    @Test
    fun sums() {
        assertEquals("84", calc("12*7"))
        assertEquals("84", calc("12 x 7"))
        assertEquals("84", calc("12×7"))
        assertEquals("3.5", calc("(3+4)/2"))
        assertEquals("1024", calc("2^10"))
        assertEquals("12", calc("15% * 80"))
        assertEquals("1", calc("10 % 3"))
        assertEquals("-2", calc("3 - 5"))
        assertEquals("7", calc("-3 + 10"))
        assertEquals("0.3333333333", calc("1/3"))
        assertEquals("2.5", calc("1,5+1"))
        assertEquals("14", calc("2+3*4"))
        assertEquals("20", calc("(2+3)*4"))
        assertEquals("512", calc("2^3^2"))
    }

    @Test
    fun notSums() {
        for (s in listOf("", "maps", "12", "-5", "x", "2x", "1/0", "(1+2", "1+", "spotify 2", "3+4)", "12 7")) {
            assertNull(s, calc(s))
        }
    }
}
