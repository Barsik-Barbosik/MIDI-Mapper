package barsikbarbosik.midimapper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConfigOpsTest {
    private fun page(name: String, knobs: Int) =
        KnobPage(name, List(knobs) { KnobSettings(name = "$name$it", minValue = 0, maxValue = 127, sysex = "") })

    /** Pages A (2 knobs), B (3 knobs), C (1 knob); each knob's value names its page and position. */
    private val state = PagedState(
        MidiConfig(configName = "Test", pages = listOf(page("A", 2), page("B", 3), page("C", 1))),
        listOf(10, 11, 20, 21, 22, 30)
    )

    private fun names(s: PagedState) = s.config.pages.map { it.name }

    @Test fun moveCarriesTheKnobValuesAlong() {
        val moved = PageOps.move(state, from = 1, to = 0)!!
        assertEquals(listOf("B", "A", "C"), names(moved))
        assertEquals(listOf(20, 21, 22, 10, 11, 30), moved.values)
    }

    @Test fun moveDown() {
        val moved = PageOps.move(state, from = 0, to = 2)!!
        assertEquals(listOf("B", "C", "A"), names(moved))
        assertEquals(listOf(20, 21, 22, 30, 10, 11), moved.values)
    }

    @Test fun moveOutOfRangeDoesNothing() {
        assertNull(PageOps.move(state, from = 0, to = 3))
        assertNull(PageOps.move(state, from = -1, to = 0))
        assertEquals(state, PageOps.move(state, 1, 1))
    }

    @Test fun deleteRemovesThePageAndItsValues() {
        val left = PageOps.delete(state, 1)!!
        assertEquals(listOf("A", "C"), names(left))
        assertEquals(listOf(10, 11, 30), left.values)
    }

    @Test fun theLastPageCantBeDeleted() {
        val one = PagedState(MidiConfig(pages = listOf(page("A", 2))), listOf(1, 2))
        assertNull(PageOps.delete(one, 0))
        assertNull(PageOps.delete(state, 5))
    }

    @Test fun addAppendsZeroValues() {
        val added = PageOps.add(state, page("D", 2))
        assertEquals(listOf("A", "B", "C", "D"), names(added))
        assertEquals(listOf(10, 11, 20, 21, 22, 30, 0, 0), added.values)
    }

    @Test fun shortValueListIsPaddedNotShifted() {
        val short = state.copy(values = listOf(10, 11, 20))
        // C (no value → 0) moves before B (20, then missing → 0, 0)
        assertEquals(listOf(10, 11, 0, 20, 0, 0), PageOps.move(short, 2, 1)!!.values)
    }

    @Test fun renameTrimsAndRejectsBlank() {
        assertEquals("Drums", PageOps.rename(state.config, 0, "  Drums ")!!.pages[0].name)
        assertNull(PageOps.rename(state.config, 0, "   "))
        assertNull(PageOps.rename(state.config, 9, "X"))
    }

    @Test fun pageEditsLeaveTheOriginalUntouched() {
        PageOps.delete(state, 0)
        PageOps.rename(state.config, 0, "Z")
        assertEquals(listOf("A", "B", "C"), names(state))
    }

    @Test fun configFileNames() {
        assertEquals("Default.json", ConfigFiles.fileNameFor("Default"))
        assertEquals("Live set.json", ConfigFiles.fileNameFor("  Live set "))
        assertEquals("Zoom_Casio.json", ConfigFiles.fileNameFor("Zoom/Casio"))
        assertEquals("a_b_c_.json", ConfigFiles.fileNameFor("a:b*c?"))
        assertEquals("Config.json", ConfigFiles.fileNameFor("   "))
        assertEquals("hidden.json", ConfigFiles.fileNameFor("..hidden"))
    }
}
