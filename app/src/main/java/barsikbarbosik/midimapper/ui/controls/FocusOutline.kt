package barsikbarbosik.midimapper.ui.controls

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/** Outline colours for remote-control (D-pad) focus; Material's own focus tint is far too faint on a TV. */
val FocusOutlineColor = Color(0xFF1565C0)
val EditOutlineColor = Color(0xFFFF6D00)

/** Draws a clear border while this element (or one of its children) has focus. Apply to the outside of a button. */
fun Modifier.focusOutline(shape: Shape = RoundedCornerShape(50)): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    this
        .onFocusChanged { focused = it.hasFocus }
        .then(if (focused) Modifier.border(3.dp, FocusOutlineColor, shape) else Modifier) // 0.dp would draw a hairline
}
