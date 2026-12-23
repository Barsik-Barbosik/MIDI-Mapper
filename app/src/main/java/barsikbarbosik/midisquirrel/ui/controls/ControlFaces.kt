package barsikbarbosik.midisquirrel.ui.controls

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/*
 * The faces of the controls in the "light synth" style: each control sits on a pale panel tinted with its colour,
 * with a thin light track; the value (arc, fill, switch knob, button ring, select marker) is drawn in the
 * control's colour with a soft halo. The tile around a face handles focus and the remote. [enabled] false
 * (Configure mode): touch does nothing here, so a tap reaches the tile (open settings) instead.
 */

/** Corner shape of the panel controls (switch, select, list, slider focus ring). */
val ControlShape = RoundedCornerShape(12.dp)

/** Colours of the light synth style, derived from a control's body colour and its darker accent. */
object ControlStyle {
    val text = Color(0xFF24262F)
    val dim = Color(0xFF6E707D)
    // tints of the line colour (not of the body colour: a pale yellow tint would vanish on the grey page)
    fun panel(line: Color) = lerp(line, Color.White, 0.8f)
    fun edge(line: Color) = lerp(line, Color.White, 0.45f)
    fun track(line: Color) = lerp(line, Color.White, 0.66f)
    /**
     * The colour of the value, lines and markers: the body colour, or its darker accent where the body colour is
     * too light to read on the pale panel (yellow, orange, green, teal, light grey...).
     */
    fun line(color: Color, accent: Color) = if (color.luminance() > 0.3f) accent else color
}

/** Black or white, whichever reads on [background]. */
fun inkOn(background: Color): Color = if (background.luminance() > 0.5f) Color.Black else Color.White

/** The halo: the same shape drawn twice wider and faint under the line (a blur needs Android 12). */
internal fun DrawScope.withHalo(color: Color, width: Float, draw: DrawScope.(Color, Float) -> Unit) {
    draw(color.copy(alpha = 0.14f), width * 2.2f)
    draw(color.copy(alpha = 0.26f), width * 1.6f)
    draw(color, width)
}

/** Text centred at ([x], [baseline]), shrunk to [maxWidth]. */
internal fun DrawScope.label(text: String, x: Float, baseline: Float, size: Float, color: Color, maxWidth: Float,
                             align: Paint.Align = Paint.Align.CENTER, bold: Boolean = true) {
    drawContext.canvas.nativeCanvas.apply {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color.toArgb()
            textAlign = align
            textSize = size
            isFakeBoldText = bold
        }
        val w = paint.measureText(text)
        if (w > maxWidth) paint.textSize *= maxWidth / w
        drawText(text, x, baseline, paint)
    }
}

/** A vertical fader: a thin track, filled from the bottom up to the value, a dark thumb bar, the value beside it. */
@Composable
fun VerticalSlider(
    value: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    min: Int = 0,
    max: Int = 127,
    offset: Int = 0,
    color: Color = Color.Gray,
    accent: Color = Color.DarkGray,
    enabled: Boolean = true
) {
    val line = ControlStyle.line(color, accent)
    val fraction = if (max == min) 0f else ((value - min) / (max - min).toFloat()).coerceIn(0f, 1f)
    val change by rememberUpdatedState(onValueChange)
    Canvas(
        modifier.pointerInput(min, max, enabled) {
            if (!enabled) return@pointerInput
            fun valueAt(y: Float): Int {
                val top = size.height * 0.10f
                val bottom = size.height * 0.90f
                val f = ((bottom - y) / (bottom - top)).coerceIn(0f, 1f)
                return (min + f * (max - min)).roundToInt()
            }
            detectDragGestures(onDragStart = { change(valueAt(it.y)) }) { c, _ -> change(valueAt(c.position.y)) }
        }
    ) {
        val trackW = size.width * 0.07f
        val cx = size.width * 0.42f
        val top = size.height * 0.10f
        val bottom = size.height * 0.90f
        val r = CornerRadius(trackW / 2f)
        drawRoundRect(ControlStyle.track(line), Offset(cx - trackW / 2f, top), Size(trackW, bottom - top), r)
        val level = bottom - fraction * (bottom - top)
        if (level < bottom) {
            withHalo(line, trackW) { c, w ->
                drawLine(c, Offset(cx, level), Offset(cx, bottom), strokeWidth = w, cap = StrokeCap.Round)
            }
        }
        val thumbW = size.width * 0.34f
        val thumbH = maxOf(4.dp.toPx(), size.height * 0.05f)
        drawRoundRect(
            ControlStyle.text, Offset(cx - thumbW / 2f, level - thumbH / 2f), Size(thumbW, thumbH), CornerRadius(thumbH / 2f)
        )
        val textSize = size.height * 0.14f
        label(
            (value - offset).toString(), cx + thumbW / 2f + size.width * 0.05f, level + textSize * 0.36f, textSize,
            ControlStyle.text, size.width * 0.36f, Paint.Align.LEFT
        )
    }
}

/** A toggle switch: a pale pill with the knob right (on, in the control's colour) or left (off), ON / OFF below. */
@Composable
fun ToggleFace(
    on: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Color.Gray,
    accent: Color = Color.DarkGray,
    enabled: Boolean = true
) {
    val line = ControlStyle.line(color, accent)
    val toggle by rememberUpdatedState(onToggle)
    Canvas(modifier.pointerInput(enabled) { if (enabled) detectTapGestures { toggle() } }) {
        val pillW = size.width * 0.64f
        val pillH = size.width * 0.30f
        val left = (size.width - pillW) / 2f
        val top = size.height * 0.12f
        val corner = CornerRadius(pillH / 2f)
        drawRoundRect(ControlStyle.panel(line), Offset(left, top), Size(pillW, pillH), corner)
        drawRoundRect(ControlStyle.edge(line), Offset(left, top), Size(pillW, pillH), corner, style = Stroke(1.5.dp.toPx()))
        val knobR = pillH * 0.38f
        val knobX = if (on) left + pillW - pillH / 2f else left + pillH / 2f
        val center = Offset(knobX, top + pillH / 2f)
        if (on) withHalo(line, knobR * 2f) { c, w -> drawCircle(c, w / 2f, center) }
        else drawCircle(ControlStyle.edge(line), knobR, center)
        label(
            if (on) "ON" else "OFF", size.width / 2f, size.height * 0.88f, size.width * 0.14f,
            if (on) line else ControlStyle.dim, size.width * 0.8f
        )
    }
}

/** A round push button: a pale disc with a ring in the control's colour, filled (lit) while pressed. */
@Composable
fun ButtonFace(
    pressed: Boolean,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Color.Gray,
    accent: Color = Color.DarkGray,
    enabled: Boolean = true
) {
    val line = ControlStyle.line(color, accent)
    val press by rememberUpdatedState(onPress)
    val release by rememberUpdatedState(onRelease)
    Canvas(
        modifier.pointerInput(enabled) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                awaitFirstDown()
                press()
                waitForUpOrCancellation()
                release()
            }
        }
    ) {
        val radius = minOf(size.width, size.height) / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        val edge = radius * 0.04f
        drawCircle(ControlStyle.panel(line), radius - edge, center)
        drawCircle(ControlStyle.edge(line), radius - edge, center, style = Stroke(edge * 1.5f))
        val ring = radius * 0.5f
        if (pressed) withHalo(line, ring * 1.25f) { c, w -> drawCircle(c, w / 2f, center) }
        else withHalo(line, radius * 0.09f) { c, w -> drawCircle(c, ring, center, style = Stroke(w)) }
    }
}

/** A select box: a pale panel with a colour marker, the chosen option and a ▾; tap opens the choices. */
@Composable
fun SelectFace(
    label: String,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Color.Gray,
    accent: Color = Color.DarkGray,
    enabled: Boolean = true
) {
    val line = ControlStyle.line(color, accent)
    val open by rememberUpdatedState(onOpen)
    Row(
        modifier
            .background(ControlStyle.panel(line), ControlShape)
            .border(1.5.dp, ControlStyle.edge(line), ControlShape)
            .pointerInput(enabled) { if (enabled) detectTapGestures { open() } }
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(5.dp).fillMaxHeight(0.62f).background(line, RoundedCornerShape(3.dp)))
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            color = ControlStyle.text,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text("\u25BE", color = line, style = MaterialTheme.typography.titleSmall)
    }
}

/**
 * A select list: a pale panel showing as many options as fit, around the chosen one, which has a colour marker
 * and coloured bold text. Tap an option to choose it. Rows are [rowHeight] high.
 */
@Composable
fun ListFace(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Color.Gray,
    accent: Color = Color.DarkGray,
    enabled: Boolean = true,
    rowHeight: Dp = 20.dp
) {
    val line = ControlStyle.line(color, accent)
    val select by rememberUpdatedState(onSelect)
    BoxWithConstraints(
        modifier
            .background(ControlStyle.panel(line), ControlShape)
            .border(1.5.dp, ControlStyle.edge(line), ControlShape)
            .padding(vertical = 5.dp, horizontal = 4.dp)
    ) {
        val visible = maxOf(1, (maxHeight / rowHeight).toInt())
        // a window of rows that keeps the chosen one in it, centred where possible
        val start = (selected - visible / 2).coerceIn(0, maxOf(0, labels.size - visible))
        val shown = labels.drop(start).take(visible)
        Column(
            Modifier.pointerInput(enabled, start, labels.size) {
                if (!enabled) return@pointerInput
                detectTapGestures { pos ->
                    val row = start + (pos.y / rowHeight.toPx()).toInt()
                    if (row in labels.indices) select(row)
                }
            },
            verticalArrangement = Arrangement.Center
        ) {
            if (labels.isEmpty()) Text("no options", color = ControlStyle.dim, style = MaterialTheme.typography.labelSmall)
            shown.forEachIndexed { i, label ->
                val chosen = start + i == selected
                Row(Modifier.fillMaxWidth().height(rowHeight), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.width(4.dp).fillMaxHeight(0.8f)
                            .background(if (chosen) line else Color.Transparent, RoundedCornerShape(2.dp))
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        label,
                        color = if (chosen) line else ControlStyle.dim,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
