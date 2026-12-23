package barsikbarbosik.midisquirrel

import barsikbarbosik.midisquirrel.PageLayout.Cell
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PageLayoutTest {
    private fun knob(name: String, column: Int = -1, row: Int = -1) =
        ControlSettings(name = name, minValue = 0, maxValue = 127, sysex = "", column = column, row = row)

    private fun page(vararg controls: ControlSettings) = ControlPage("P", controls.toList())

    private fun cells(page: ControlPage) = page.controls.map(PageLayout::cellOf)

    @Test fun unplacedControlsFillTheGridInReadingOrder() {
        val config = MidiConfig(pages = listOf(ControlPage("P", List(20) { knob("k$it") })))
        val normal = PageLayout.normalize(config)
        assertEquals(8 to 3, normal.columns to normal.rows)
        assertEquals(Cell(0, 0), cells(normal.pages[0])[0])
        assertEquals(Cell(7, 0), cells(normal.pages[0])[7])
        assertEquals(Cell(3, 2), cells(normal.pages[0])[19])
    }

    @Test fun rowsGrowForAPageThatDoesntFit() {
        val config = MidiConfig(pages = listOf(ControlPage("P", List(20) { knob("k$it") })), columns = 4, rows = 2)
        assertEquals(5, PageLayout.normalize(config).rows)
    }

    @Test fun takenAndOutsideCellsAreReplaced() {
        val p = PageLayout.normalize(page(knob("a", 1, 0), knob("b", 1, 0), knob("c", 9, 9), knob("d")), 3, 2)
        assertEquals(listOf(Cell(1, 0), Cell(0, 0), Cell(2, 0), Cell(0, 1)), cells(p))
    }

    @Test fun gapsAreKept() {
        val p = page(knob("a", 2, 1), knob("b", 0, 0))
        assertEquals(p, PageLayout.normalize(p, 3, 2))
    }

    @Test fun moveToAnEmptyCellAndSwap() {
        val p = page(knob("a", 0, 0), knob("b", 1, 0))
        assertEquals(listOf(Cell(2, 1), Cell(1, 0)), cells(PageLayout.move(p, 0, 2, 1)))
        assertEquals(listOf(Cell(1, 0), Cell(0, 0)), cells(PageLayout.move(p, 0, 1, 0)))
    }

    @Test fun freeCellAfterWrapsAround() {
        val p = page(knob("a", 0, 0), knob("b", 1, 1))
        assertEquals(Cell(1, 0), PageLayout.freeCell(p, 2, 2))
        assertEquals(Cell(1, 0), PageLayout.freeCell(p, 2, 2, after = Cell(1, 1)))
        assertEquals(Cell(0, 1), PageLayout.freeCell(p, 2, 2, after = Cell(1, 0)))
        assertNull(PageLayout.freeCell(page(knob("a", 0, 0)), 1, 1))
    }

    @Test fun resizeMovesDisplacedControlsOrRefuses() {
        val config = MidiConfig(pages = listOf(page(knob("a", 0, 0), knob("b", 7, 2))))
        val small = PageLayout.resize(config, 2, 1)!!
        assertEquals(listOf(Cell(0, 0), Cell(1, 0)), cells(small.pages[0]))
        assertNull(PageLayout.resize(config, 1, 1))
    }

    @Test fun names() {
        val p = page(knob("Knob 1"), knob("Knob 3"), knob("Volume"), knob("Slider 3"))
        assertEquals("Knob 2", PageLayout.nextName(p, ControlType.KNOB))
        assertEquals("Switch 1", PageLayout.nameForType(p, 0, "Knob 1", ControlType.KNOB, ControlType.TOGGLE))
        // "Slider 3" is taken: the next free number
        assertEquals("Slider 1", PageLayout.nameForType(p, 1, "Knob 3", ControlType.KNOB, ControlType.SLIDER))
        assertEquals("Volume", PageLayout.nameForType(p, 2, "Volume", ControlType.KNOB, ControlType.SLIDER))
    }

    @Test fun aNewPageFitsASmallGrid() {
        assertEquals(8, defaultControlPage(1).controls.size)
        val tiny = defaultControlPage(1, columns = 3, rows = 2)
        assertEquals(6, tiny.controls.size)
        assertEquals(tiny, PageLayout.normalize(tiny, 3, 2))
    }
}
