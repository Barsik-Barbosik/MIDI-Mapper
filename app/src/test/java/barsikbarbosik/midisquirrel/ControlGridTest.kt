package barsikbarbosik.midisquirrel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlGridTest {
    private fun cell(columns: Int, rows: Int, w: Float, h: Float) =
        ControlGrid.cell(columns, rows, w, h, label = 36f, spacing = 8f, ring = 8f)

    // T95: 960×540 dp minus rail, status strip, header, hint line and padding
    @Test fun theDefaultGridFitsATvWithoutScrolling() {
        val c = cell(8, 3, 856f, 400f)
        assertTrue(c.fits)
        assertTrue("knob ${c.knob}", c.knob >= 70f)
        assertTrue(c.width * 8 + 8f * 7 <= 856f)
        assertTrue(c.height * 3 + 8f * 2 <= 400f)
    }

    @Test fun moreRowsScrollWithoutShrinkingBelowTheMinimum() {
        val c = cell(8, 5, 856f, 400f)
        assertFalse(c.fits)
        assertFalse(c.narrow)
        assertEquals(72f, c.knob)
    }

    @Test fun portraitPhoneIsNarrow() {
        val c = cell(8, 3, 336f, 600f)
        assertFalse(c.fits)
        assertTrue(c.narrow)
        assertEquals(56f, c.knob)
        assertEquals(72f, c.width) // face plus ring: the grid scrolls sideways
    }

    @Test fun knobSizeIsCapped() {
        assertEquals(120f, cell(2, 1, 2000f, 2000f).knob)
    }
}
