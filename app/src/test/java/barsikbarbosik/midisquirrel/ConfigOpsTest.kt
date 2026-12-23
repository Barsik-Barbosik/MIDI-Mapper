package barsikbarbosik.midisquirrel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigOpsTest {
    private fun page(name: String, knobs: Int) =
        ControlPage(name, List(knobs) { ControlSettings(name = "$name$it", minValue = 0, maxValue = 127, sysex = "") })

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

    // ---- controls ----

    private val grid = PageLayout.normalize(state.config).let { PagedState(it, state.values) }

    @Test fun addedControlGetsItsOwnValue() {
        val added = PageOps.addControl(grid, 0, ControlSettings("n", 0, 127, "", column = 5, row = 1))!!
        assertEquals(listOf(10, 11, 0, 20, 21, 22, 30), added.values)
        assertNull(PageOps.addControl(grid, 0, ControlSettings("n", 0, 127, "", column = 0, row = 0)))
    }

    @Test fun removedControlTakesItsValue() {
        val left = PageOps.removeControl(grid, 1, 1)!!
        assertEquals(listOf(10, 11, 20, 22, 30), left.values)
        assertEquals(listOf("B0", "B2"), left.config.pages[1].controls.map { it.name })
        assertNull(PageOps.removeControl(grid, 1, 3))
    }

    @Test fun duplicateCopiesTheValueButNotTheCc() {
        val mapped = grid.copy(config = grid.config.copy(pages = grid.config.pages.map { p ->
            p.copy(controls = p.controls.map { it.copy(cc = 7, channel = 1) })
        }))
        val copied = PageOps.duplicateControl(mapped, 0, 0)!!
        val copy = copied.config.pages[0].controls.last()
        assertEquals(listOf(10, 11, 10, 20, 21, 22, 30), copied.values)
        assertNull(copy.cc)
        assertNull(copy.channel)
        assertEquals(2 to 0, copy.column to copy.row) // the next free cell
        assertNull(PageOps.duplicateControl(mapped.copy(config = mapped.config.copy(columns = 2, rows = 1)), 0, 0))
    }

    @Test fun moveControlKeepsTheValues() {
        val moved = PageOps.moveControl(grid.config, 0, 0, 7, 2)!!
        assertEquals(7 to 2, moved.pages[0].controls[0].let { it.column to it.row })
        assertNull(PageOps.moveControl(grid.config, 0, 0, 8, 0))
    }

    @Test fun configFileNames() {
        assertEquals("Default.json", ConfigFiles.fileNameFor("Default"))
        assertEquals("Live set.json", ConfigFiles.fileNameFor("  Live set "))
        assertEquals("Zoom_Casio.json", ConfigFiles.fileNameFor("Zoom/Casio"))
        assertEquals("a_b_c_.json", ConfigFiles.fileNameFor("a:b*c?"))
        assertEquals("Config.json", ConfigFiles.fileNameFor("   "))
        assertEquals("hidden.json", ConfigFiles.fileNameFor("..hidden"))
    }

    // ---- import / export ----

    private fun ok(p: ConfigFiles.Parsed) = (p as ConfigFiles.Parsed.Ok).config
    private fun bad(p: ConfigFiles.Parsed) = (p as ConfigFiles.Parsed.Bad).problem

    @Test fun exportReadsBackTheSame() {
        val config = state.config.copy(
            selectedSourceDeviceName = "Casio",
            pages = listOf(ControlPage("P", listOf(ControlSettings("k", 0, 16383, "F0 vl vh F7", cc = 7, channel = 2, scale = true, column = 2, row = 1))))
        )
        assertEquals(config, ok(ConfigFiles.parse(ConfigFiles.toJson(config))))
    }

    @Test fun unknownFieldsFromANewerVersionAreIgnored() {
        val json = """{"configName":"New","futureField":1,"pages":[{"name":"P","extra":true,
            "controls":[{"name":"k","minValue":0,"maxValue":127,"sysex":"","newKnobField":"x"}]}]}"""
        val c = ok(ConfigFiles.parse(json))
        assertEquals("New", c.configName)
        assertEquals("k", c.pages[0].controls[0].name)
    }

    @Test fun badFilesAreRejectedWithAReason() {
        assertTrue(bad(ConfigFiles.parse("")).contains("empty"))
        bad(ConfigFiles.parse("not json"))
        bad(ConfigFiles.parse("[1,2]"))
        bad(ConfigFiles.parse("{}"))                                   // any object would decode: pages required
        bad(ConfigFiles.parse("""{"configName":"x","pages":[]}"""))
        bad(ConfigFiles.parse("""{"pages":[{"name":"P"}]}"""))          // controls missing
        bad(ConfigFiles.parse("""{"pages":"oops"}"""))
    }

    @Test fun anEmptyPageImports() =
        assertEquals(0, ok(ConfigFiles.parse("""{"pages":[{"name":"P","controls":[]}]}""")).pages[0].controls.size)

    @Test fun blankNameBecomesImported() =
        assertEquals("Imported", ok(ConfigFiles.parse("""{"configName":"  ","pages":[{"name":"P","controls":
            [{"name":"k","minValue":0,"maxValue":127,"sysex":""}]}]}""")).configName)

    @Test fun uniqueNameNeverOverwrites() {
        assertEquals("Live", ConfigFiles.uniqueName("Live", listOf("Default")))
        assertEquals("Default (2)", ConfigFiles.uniqueName("Default", listOf("Default")))
        assertEquals("Default (3)", ConfigFiles.uniqueName("Default", listOf("default", "Default (2)")))
        assertEquals("a/b (2)", ConfigFiles.uniqueName("a/b", listOf("a_b")))    // same file name
    }

    // ---- remembered knob values ----

    @Test fun knobValuesRoundTrip() {
        val v = listOf(0, 127, 16383, -5)
        assertEquals(v, ControlValues.decode(ControlValues.encode(v), 4))
    }

    @Test fun knobValuesFitTheCurrentKnobCount() {
        assertEquals(listOf(1, 2, 0, 0), ControlValues.decode("1,2", 4))      // a page was added
        assertEquals(listOf(1, 2), ControlValues.decode("1,2,3", 2))          // a page was deleted
        assertEquals(listOf(0, 0), ControlValues.decode(null, 2))             // never saved
        assertEquals(listOf(7, 0, 9), ControlValues.decode("7,x,9", 3))       // damaged entry
        assertEquals(emptyList<Int>(), ControlValues.decode("", 0))
    }

    @Test fun resendPreludeSurvivesExportAndImport() {
        val config = MidiConfig(configName = "Z", pages = listOf(page("A", 1)), resendPrelude = "F0 52 00 66 50 F7")
        val back = (ConfigFiles.parse(ConfigFiles.toJson(config)) as ConfigFiles.Parsed.Ok).config
        assertEquals("F0 52 00 66 50 F7", back.resendPrelude)
    }

    @Test fun configWithoutPreludeStillImports() {
        val old = """{"configName":"Old","pages":[{"name":"P","controls":[{"name":"k","minValue":0,"maxValue":127,"sysex":"","offset":0,"color":-1}]}]}"""
        val config = (ConfigFiles.parse(old) as ConfigFiles.Parsed.Ok).config
        assertEquals("", config.resendPrelude)
    }
}
