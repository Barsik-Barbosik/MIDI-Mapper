package barsikbarbosik.midisquirrel

import kotlin.math.floor

/**
 * Sizes the cells of a page's grid (pure: dp in, dp out) so that the whole grid fits the available area, which
 * means no scrolling on a TV.
 */
object ControlGrid {
    /**
     * @param knob size of a control's face
     * @param fits false: the grid would need faces smaller than the minimum, so it scrolls
     * @param narrow false unless even the columns don't fit: the play screen then ignores the grid and flows
     */
    data class Cell(val knob: Float, val width: Float, val height: Float, val fits: Boolean, val narrow: Boolean)

    /**
     * @param label height under each control (name, mapping line)
     * @param spacing gap between cells
     * @param ring room around a control for its focus ring (each side)
     */
    fun cell(
        columns: Int,
        rows: Int,
        width: Float,
        height: Float,
        label: Float,
        spacing: Float,
        ring: Float,
        minKnob: Float = 56f,
        maxKnob: Float = 120f,
        scrollKnob: Float = 72f
    ): Cell {
        val cellW = (width - spacing * (columns - 1)) / columns
        val cellH = (height - spacing * (rows - 1)) / rows
        val byWidth = cellW - 2 * ring
        val best = floor(minOf(byWidth, cellH - label - 2 * ring, maxKnob))
        val fits = best >= minKnob
        val knob = if (fits) best else floor(byWidth).coerceIn(minKnob, scrollKnob)
        return Cell(knob, maxOf(floor(cellW), knob + 2 * ring), knob + label + 2 * ring, fits, floor(byWidth) < minKnob)
    }
}
