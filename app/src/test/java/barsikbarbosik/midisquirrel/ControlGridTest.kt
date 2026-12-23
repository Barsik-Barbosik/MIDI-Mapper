package barsikbarbosik.midisquirrel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlGridTest {
    private fun fit(count: Int, w: Float, h: Float) =
        ControlGrid.fit(count, w, h, label = 40f, spacing = 8f, ring = 8f)

    @Test
    fun tvLandscapeFitsAPageOfTwentyWithoutScrolling() {
        // T95: 960×540 dp minus rail, status strip, header, hint line and padding
        val f = fit(20, 856f, 400f)
        assertTrue(f.fits)
        assertTrue("columns ${f.columns}", f.columns >= 7)
        assertTrue("knob ${f.knob}", f.knob >= 70f)
        assertTrue(f.columns * f.rows >= 20)
    }

    @Test
    fun narrowPortraitDoesNotFitAndAsksToScroll() {
        val f = fit(20, 336f, 300f)
        assertFalse(f.fits)
    }

    @Test
    fun knobSizeIsCappedAndFewerRowsWinAtTheCap() {
        val f = fit(4, 2000f, 2000f)
        assertEquals(120f, f.knob)
        assertEquals(1, f.rows)
        assertEquals(4, f.columns)
    }

    @Test
    fun everyKnobGetsACell() {
        for (n in 1..40) {
            val f = fit(n, 856f, 400f)
            assertTrue("n=$n", f.columns * f.rows >= n)
        }
    }

    @Test
    fun emptyPage() {
        assertTrue(fit(0, 100f, 100f).fits)
    }
}
