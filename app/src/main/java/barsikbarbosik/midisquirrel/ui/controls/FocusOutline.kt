package barsikbarbosik.midisquirrel.ui.controls

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import barsikbarbosik.midisquirrel.ui.theme.MidiGreenDark
import barsikbarbosik.midisquirrel.ui.theme.MidiOrange

/** Outline colours for remote-control (D-pad) focus; Material's own focus tint is far too faint on a TV. */
val FocusOutlineColor = MidiGreenDark
val EditOutlineColor = MidiOrange

/**
 * Draws a ring in [shape] when [visible].
 * - [gap] null (default): on the edge, inside the control, along exactly the same outline (same corner radius).
 * - [gap] set: a ring [gap] outside the bounds (negative = inside) on a resized copy of the shape; fine for
 *   circles and rectangles, where resizing keeps the outline parallel.
 */
fun Modifier.focusRing(
    visible: Boolean,
    shape: Shape,
    color: Color = FocusOutlineColor,
    width: Dp = 3.dp,
    gap: Dp? = null
): Modifier = drawWithContent {
    drawContent()
    if (!visible) return@drawWithContent
    val stroke = width.toPx()
    if (gap == null) {
        // stroke the real outline twice as wide and keep only the inner half: follows the control's own curve
        val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithContent)) }
        clipPath(path) { drawPath(path, color, style = Stroke(stroke * 2)) }
    } else {
        val inset = gap.toPx() + stroke / 2
        val outline = shape.createOutline(
            Size(size.width + inset * 2, size.height + inset * 2), layoutDirection, this
        )
        translate(-inset, -inset) { drawOutline(outline, color, style = Stroke(stroke)) }
    }
}

/**
 * [focusRing] shown while this element (or one of its children) has focus. Apply to the outside of a control,
 * with the control's own [shape]. By default the ring sits on the control's edge; pass [gap] to move it.
 */
fun Modifier.focusOutline(
    shape: Shape = RoundedCornerShape(50),
    color: Color = FocusOutlineColor,
    width: Dp = 4.dp, // on the edge 1 dp also covers the anti-aliasing seam against a filled button
    gap: Dp? = null
): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    this
        .onFocusChanged { focused = it.hasFocus }
        .focusRing(focused, shape, color, width, gap)
}
