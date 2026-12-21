package barsikbarbosik.midimapper.ui.controls

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Drag knob: a 300° range arc (starting at 120°, lower left), the knob body, a pointer stroke near the rim and
 * the value (minus [offset]) in the middle, where the pointer never covers it.
 */
@Composable
fun RotaryKnob(
    value: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    min: Int = 0,
    max: Int = 127,
    offset: Int = 0,
    circleColor: Color = Color.Gray,
    arcColor: Color = Color.LightGray
) {
    val startAngle = 120f
    val sweepAngle = 300f

    // min == max: no range to show (and no division by zero); min > max (inverted knob) works as is
    val fraction = if (max == min) 0f else ((value - min) / (max - min).toFloat()).coerceIn(0f, 1f)
    val angle = startAngle + fraction * sweepAngle
    // pointer and number in black or white, whichever reads on the knob's color
    val inkColor = if (circleColor.luminance() > 0.5f) Color.Black else Color.White

    Canvas(
        modifier
            .pointerInput(min, max) {
                detectDragGestures { change, _ ->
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

        // Arc showing the knob's range
        drawArc(
            color = arcColor,
            startAngle = startAngle,
            sweepAngle = sweepAngle,
            useCenter = false,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = androidx.compose.ui.geometry.Size(radius * 2, radius * 2),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 12f)
        )

        // Knob body
        drawCircle(circleColor, radius * 0.85f, center)

        // Pointer: a stroke near the rim, leaving the middle free for the number
        val rad = Math.toRadians(angle.toDouble())
        val dir = Offset(cos(rad).toFloat(), sin(rad).toFloat())
        drawLine(
            inkColor,
            center + dir * (radius * 0.52f),
            center + dir * (radius * 0.78f),
            strokeWidth = 12f,
            cap = StrokeCap.Round
        )

        // Value in the middle, shrunk to fit inside the pointer's inner end (e.g. 16383 or -127)
        drawContext.canvas.nativeCanvas.apply {
            val text = (value - offset).toString()
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = inkColor.toArgb()
                textAlign = Paint.Align.CENTER
                textSize = radius * 0.42f
            }
            val maxWidth = radius * 0.9f
            val width = paint.measureText(text)
            if (width > maxWidth) paint.textSize *= maxWidth / width
            // vertically centered: baseline half the glyph height below the middle
            val baseline = center.y - (paint.ascent() + paint.descent()) / 2f
            drawText(text, center.x, baseline, paint)
        }
    }
}
