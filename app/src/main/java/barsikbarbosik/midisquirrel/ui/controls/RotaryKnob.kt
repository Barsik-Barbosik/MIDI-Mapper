package barsikbarbosik.midisquirrel.ui.controls

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Drag knob in the light synth style: a thin 300° track (starting at 120°, lower left) with the value arc in the
 * knob's colour and a soft halo, a pale tinted disc with an outline, a pointer near its rim and the value
 * (minus [offset]) in the middle. [color]: the body colour; [accent]: its darker partner (used for lines when
 * the body colour is too light, see [ControlStyle.line]).
 */
@Composable
fun RotaryKnob(
    value: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    min: Int = 0,
    max: Int = 127,
    offset: Int = 0,
    color: Color = Color.Gray,
    accent: Color = Color.DarkGray,
    enabled: Boolean = true // false: dragging doesn't turn it (Configure mode)
) {
    val startAngle = 120f
    val sweepAngle = 300f

    // min == max: no range to show (and no division by zero); min > max (inverted knob) works as is
    val fraction = if (max == min) 0f else ((value - min) / (max - min).toFloat()).coerceIn(0f, 1f)
    val angle = startAngle + fraction * sweepAngle
    val line = ControlStyle.line(color, accent)

    Canvas(
        modifier
            .pointerInput(min, max, enabled) {
                if (enabled) detectDragGestures { change, _ ->
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val dx = change.position.x - center.x
                    val dy = change.position.y - center.y

                    // Angle in degrees 0..360
                    val touchAngle =
                        ((atan2(dy.toDouble(), dx.toDouble()) * 180 / Math.PI) + 360) % 360

                    // Relative angle from start
                    var relativeAngle = (touchAngle - startAngle + 360) % 360

                    if (relativeAngle > sweepAngle) {
                        // We are in the dead zone, snap to the nearest end
                        relativeAngle = if (relativeAngle > (360 + sweepAngle) / 2f) 0.0 else sweepAngle.toDouble()
                    }

                    val floatValue = min + (relativeAngle / sweepAngle) * (max - min)
                    onValueChange(floatValue.roundToInt().coerceIn(minOf(min, max), maxOf(min, max))) // min > max: inverted knob
                }
            }
    ) {
        val radius = min(size.width, size.height) / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        val stroke = radius * 0.12f
        // the arc keeps room for its halo inside the bounds (the focus ring is drawn just outside them)
        val arcRadius = radius - stroke * 1.1f
        val topLeft = Offset(center.x - arcRadius, center.y - arcRadius)
        val arcSize = Size(arcRadius * 2, arcRadius * 2)

        drawArc(ControlStyle.track(line), startAngle, sweepAngle, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
        if (fraction > 0f) {
            withHalo(line, stroke) { c, w ->
                drawArc(c, startAngle, fraction * sweepAngle, false, topLeft, arcSize, style = Stroke(w, cap = StrokeCap.Round))
            }
        }

        // the disc: pale tint of the colour, outlined
        val disc = radius * 0.70f
        drawCircle(ControlStyle.panel(line), disc, center)
        drawCircle(ControlStyle.edge(line), disc, center, style = Stroke(radius * 0.035f))

        // pointer near the disc's rim, leaving the middle free for the number
        val rad = Math.toRadians(angle.toDouble())
        val dir = Offset(cos(rad).toFloat(), sin(rad).toFloat())
        drawLine(line, center + dir * (radius * 0.44f), center + dir * (radius * 0.63f), strokeWidth = radius * 0.08f, cap = StrokeCap.Round)

        // value in the middle, dark and bold, shrunk to fit inside the pointer's inner end (e.g. 16383 or -127)
        val textSize = radius * 0.36f
        val paint = Paint().apply { this.textSize = textSize }
        val baseline = center.y - (paint.ascent() + paint.descent()) / 2f
        label((value - offset).toString(), center.x, baseline, textSize, ControlStyle.text, radius * 0.72f)
    }
}
