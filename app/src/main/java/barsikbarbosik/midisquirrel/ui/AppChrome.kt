package barsikbarbosik.midisquirrel.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.background
import androidx.compose.ui.res.painterResource
import barsikbarbosik.midisquirrel.R
import barsikbarbosik.midisquirrel.ui.theme.MidiGreenDark
import barsikbarbosik.midisquirrel.ui.controls.focusRing
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import barsikbarbosik.midisquirrel.BridgeState
import barsikbarbosik.midisquirrel.BridgeStatus
import barsikbarbosik.midisquirrel.MidiTraffic
import barsikbarbosik.midisquirrel.ui.controls.ActivityLed
import barsikbarbosik.midisquirrel.ui.theme.MidiGreen
import barsikbarbosik.midisquirrel.ui.theme.MidiOrange

/**
 * The one-line help at the bottom of the screen: the hint of the focused (or last touched) control, else the
 * screen's own hint. Explanations live here instead of under every control, so screens fit without scrolling.
 */
@Stable
class HintState {
    var focused by mutableStateOf<String?>(null)
    var screen by mutableStateOf<String?>(null)
    val text: String? get() = focused ?: screen
}

val LocalHint = staticCompositionLocalOf { HintState() }

/** Shows one-shot results (saved, exported, panic sent…) in the snackbar at the bottom of the screen. */
val LocalNotify = staticCompositionLocalOf<(String) -> Unit> { {} }

/** Puts [text] in the hint line while this element (or a child) has focus, or after it is touched. */
fun Modifier.hint(text: String): Modifier = composed {
    val state = LocalHint.current
    val current by rememberUpdatedState(text)
    var mine by remember { mutableStateOf(false) }
    DisposableEffect(state) { onDispose { if (mine && state.focused == current) state.focused = null } }
    // the text may change under the focus (e.g. a control moved into the focused cell)
    LaunchedEffect(text) { if (mine) state.focused = text }
    this
        .onFocusChanged {
            if (it.hasFocus) {
                state.focused = current; mine = true
            } else if (mine) {
                mine = false
                // the newly focused control may already have put its own hint there
                if (state.focused == current) state.focused = null
            }
        }
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    if (e.type == PointerEventType.Press) state.focused = current
                }
            }
        }
}

/** The screen's default hint, shown while no control has its own. */
@Composable
fun ScreenHint(text: String) {
    val state = LocalHint.current
    DisposableEffect(text) {
        state.screen = text
        onDispose { if (state.screen == text) state.screen = null }
    }
}

/** A thin line along the top or bottom edge, separating the strips from the page. */
@Composable
private fun Modifier.edgeLine(top: Boolean): Modifier {
    val color = MaterialTheme.colorScheme.outlineVariant
    return drawWithContent {
        drawContent()
        val w = 1.dp.toPx()
        val y = if (top) w / 2f else size.height - w / 2f
        drawLine(color, Offset(0f, y), Offset(size.width, y), strokeWidth = w)
    }
}

@Composable
fun HintLine(state: HintState, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .edgeLine(top = true)
            .padding(horizontal = 12.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.AutoMirrored.Filled.HelpOutline, contentDescription = null,
            modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.size(6.dp))
        Text(
            state.text ?: "",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** A rail lower than this (a phone on its side) has no room for the squirrel. */
private const val SHORT_RAIL_DP = 460

/** Whether the rail shows the squirrel; where it doesn't, Home shows it in place of the title. */
@Composable
fun railHasSquirrel(wide: Boolean): Boolean = wide && LocalConfiguration.current.screenHeightDp >= SHORT_RAIL_DP

/**
 * Status on every screen: title (or the squirrel), bridge state (dot, headline, detail) and activity LEDs.
 * Panic is in the rail or the bottom bar.
 */
@Composable
fun StatusStrip(
    title: String,
    status: BridgeStatus,
    traffic: MidiTraffic,
    reverseRouting: Boolean,
    modifier: Modifier = Modifier,
    squirrel: Boolean = false
) {
    val dotColor = when {
        status.problem -> MaterialTheme.colorScheme.error
        status.state == BridgeState.CONNECTED -> MidiGreen
        status.state == BridgeState.IDLE -> MaterialTheme.colorScheme.outline
        else -> MidiOrange // waiting / connecting
    }
    Surface(modifier = modifier.fillMaxWidth().edgeLine(top = false), color = MaterialTheme.colorScheme.surfaceVariant) {
        Row(
            modifier = Modifier.heightIn(min = 44.dp).padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (squirrel) Image(
                painterResource(R.drawable.ic_squirrel), contentDescription = title,
                modifier = Modifier.size(48.dp, 40.dp)
            ) else Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.size(16.dp))
            Box(Modifier.size(12.dp).background(dotColor, CircleShape))
            Spacer(Modifier.size(8.dp))
            Column(Modifier.weight(1f)) {
                Text(status.headline, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (status.detail != null) {
                    Text(
                        status.detail,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = if (status.problem) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (status.state == BridgeState.CONNECTED) {
                Spacer(Modifier.size(8.dp))
                ActivityLed("S\u2192T", traffic.forward)
                if (reverseRouting) {
                    Spacer(Modifier.size(8.dp))
                    ActivityLed("T\u2192S", traffic.reverse)
                }
            }
        }
    }
}

/** Top-level destinations of the navigation rail / bar. */
enum class Destination(val label: String, val icon: ImageVector, val hint: String) {
    HOME("Home", Icons.Filled.Home, "Home: choose devices and connect the bridge; incoming MIDI is shown on the right."),
    CONTROLS("Controls", Icons.Filled.Tune, "Controls: on-screen knobs, sliders, switches, buttons and lists that turn controller CCs into SysEx."),
    DEVICES("Devices", Icons.Filled.Usb, "Devices: per-device filters (what each device may send and receive)."),
    SETUP("Setup", Icons.Filled.Settings, "Setup: save, load, export and import configs; add and arrange control pages.")
}

/** Landscape / TV: a rail on the left, always reachable with LEFT from the screen. */
@Composable
fun NavRail(current: Destination?, onNavigate: (Destination) -> Unit, onPanic: () -> Unit) {
    // a phone on its side is too low for the squirrel and full-height tiles: Panic must still fit below them
    val short = !railHasSquirrel(wide = true)
    val tilePadding = if (short) 4.dp else 10.dp
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .width(88.dp)
            .background(MaterialTheme.colorScheme.primary)
            .padding(horizontal = 8.dp, vertical = if (short) 4.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(if (short) 2.dp else 8.dp)
    ) {
        if (!short) Image(
            painterResource(R.drawable.ic_squirrel), contentDescription = null,
            // the whole width of the rail, past its padding, so the cable reaches the edge
            modifier = Modifier.align(Alignment.CenterHorizontally).requiredSize(88.dp, 73.dp)
        )
        Destination.entries.forEach { d ->
            RailTile(d.icon, d.label, selected = d == current, onClick = { onNavigate(d) }, modifier = Modifier.hint(d.hint),
                verticalPadding = tilePadding)
        }
        // Panic at the bottom of the rail: UP/DOWN in the rail always reaches it
        Spacer(Modifier.weight(1f))
        RailTile(
            Icons.Filled.VolumeOff, "Panic", selected = false, onClick = onPanic,
            modifier = Modifier.hint("Panic: sends sustain off, All Sound Off and All Notes Off on all 16 channels to every device."),
            tint = Color(0xFFFFD8CC),
            verticalPadding = tilePadding
        )
    }
}

/**
 * One rail entry; the whole tile (icon and label) is filled: white when it is the current screen, a lighter
 * teal when it has the remote focus; current + focused adds a dark ring so the focus is still visible.
 */
@Composable
private fun RailTile(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
    verticalPadding: Dp = 10.dp
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    val content = if (selected) MaterialTheme.colorScheme.primary else tint
    Column(
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(
                when {
                    selected -> Color.White
                    focused -> Color.White.copy(alpha = 0.28f)
                    else -> Color.Transparent
                }
            )
            .focusRing(selected && focused, shape, color = MidiGreenDark, width = 3.dp)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(vertical = verticalPadding),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = null, tint = content)
        Spacer(Modifier.size(4.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = content
        )
    }
}

/** Portrait / phone: the same destinations and Panic as a bottom bar, with the rail's tiles. */
@Composable
fun NavBar(current: Destination?, onNavigate: (Destination) -> Unit, onPanic: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.primary)
            .windowInsetsPadding(NavigationBarDefaults.windowInsets)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Destination.entries.forEach { d ->
            Box(Modifier.weight(1f)) {
                RailTile(d.icon, d.label, selected = d == current, onClick = { onNavigate(d) }, modifier = Modifier.hint(d.hint))
            }
        }
        Box(Modifier.weight(1f)) {
            RailTile(
                Icons.Filled.VolumeOff, "Panic", selected = false, onClick = onPanic,
                modifier = Modifier.hint("Panic: sends sustain off, All Sound Off and All Notes Off on all 16 channels to every device."),
                tint = Color(0xFFFFD8CC)
            )
        }
    }
}
