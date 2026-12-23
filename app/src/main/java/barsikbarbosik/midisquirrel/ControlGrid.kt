package barsikbarbosik.midisquirrel

import kotlin.math.ceil
import kotlin.math.floor

/**
 * Lays out a page of knobs so the whole page fits the available area without scrolling (pure: dp in, dp out).
 * Every column count is tried; the one giving the biggest knob wins.
 */
object ControlGrid {
    /** [fits] false: even the best layout would make knobs smaller than the minimum; scroll instead. */
    data class Fit(val columns: Int, val rows: Int, val knob: Float, val fits: Boolean)

    /**
     * @param label height under each knob (name, mapping line)
     * @param spacing gap between cells
     * @param ring room around a knob for its focus ring (each side)
     */
    fun fit(
        count: Int,
        width: Float,
        height: Float,
        label: Float,
        spacing: Float,
        ring: Float,
        minKnob: Float = 56f,
        maxKnob: Float = 120f,
        maxColumns: Int = 12
    ): Fit {
        if (count <= 0) return Fit(1, 0, maxKnob, true)
        var best = Fit(1, count, 0f, false)
        for (cols in 1..minOf(count, maxColumns)) {
            val rows = ceil(count / cols.toFloat()).toInt()
            val cellW = (width - spacing * (cols - 1)) / cols
            val cellH = (height - spacing * (rows - 1)) / rows
            val knob = floor(minOf(cellW - 2 * ring, cellH - label - 2 * ring)).coerceAtMost(maxKnob)
            // a bigger knob wins; at the cap, prefer fewer rows (the page reads left to right)
            if (knob > best.knob || (knob == best.knob && rows < best.rows)) best = Fit(cols, rows, knob, true)
        }
        return if (best.knob >= minKnob) best else best.copy(fits = false)
    }
}
