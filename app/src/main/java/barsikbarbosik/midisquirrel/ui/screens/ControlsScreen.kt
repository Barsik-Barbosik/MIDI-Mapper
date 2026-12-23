package barsikbarbosik.midisquirrel.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import barsikbarbosik.midisquirrel.ControlGrid
import barsikbarbosik.midisquirrel.ControlMapping
import barsikbarbosik.midisquirrel.ControlType
import barsikbarbosik.midisquirrel.ControlPage
import barsikbarbosik.midisquirrel.ControlSettings
import barsikbarbosik.midisquirrel.ui.ScreenHint
import barsikbarbosik.midisquirrel.ui.controls.EditOutlineColor
import barsikbarbosik.midisquirrel.ui.controls.FocusOutlineColor
import barsikbarbosik.midisquirrel.ui.controls.ButtonFace
import barsikbarbosik.midisquirrel.ui.controls.ControlShape
import barsikbarbosik.midisquirrel.ui.controls.ListFace
import barsikbarbosik.midisquirrel.ui.controls.PickerDialog
import barsikbarbosik.midisquirrel.ui.controls.RotaryKnob
import barsikbarbosik.midisquirrel.ui.controls.SelectFace
import barsikbarbosik.midisquirrel.ui.controls.ToggleFace
import barsikbarbosik.midisquirrel.ui.controls.VerticalSlider
import barsikbarbosik.midisquirrel.ui.controls.focusOutline
import barsikbarbosik.midisquirrel.ui.controls.focusRing
import barsikbarbosik.midisquirrel.ui.hint
import barsikbarbosik.midisquirrel.ui.theme.KnobColors
import barsikbarbosik.midisquirrel.ui.theme.MidiOrange

private val GRID_SPACING = 8.dp
private val RING_ROOM = 8.dp      // the focus ring is drawn 2 dp + 5 dp outside the knob
private val LABEL_HEIGHT = 36.dp  // name + mapping line under a knob

/**
 * A page of controls (knobs, sliders, switches, buttons, select boxes and lists), one equal cell each, sized so the whole page fits the screen (no scrolling on a TV); on a narrow screen it falls
 * back to a scrolling grid. Header: page chips (switch page) and the Configure / Done toggle.
 * Switching pages keeps this screen and its tiles (the grid reuses them by index), only their settings and
 * values change: much faster than a new screen per page on the TV box.
 */
@Composable
fun ControlsScreen(
    pages: List<ControlPage>,
    pageIndex: Int,
    onGoToPage: (Int) -> Unit,
    controlValues: List<Int>,
    controls: List<ControlSettings>,
    onControlValueChange: (Int, Int) -> Unit,
    learningIndex: Int?,
    bridgeActive: Boolean,
    onStartLearning: (Int) -> Unit,
    onCancelLearning: () -> Unit,
    navController: NavController
) {
    var isConfigurable by rememberSaveable { mutableStateOf(false) }
    // the control whose settings were opened: it gets the remote focus back on return
    var lastOpened by rememberSaveable { mutableStateOf(-1) }
    // leaving Configure mode (or this page) stops a pending MIDI-learn
    LaunchedEffect(isConfigurable) { if (!isConfigurable && learningIndex != null) onCancelLearning() }
    DisposableEffect(Unit) { onDispose { onCancelLearning() } }

    ScreenHint(
        if (isConfigurable) "Configure: OK opens a control's settings \u00B7 hold OK (or long-press) learns its CC"
        else "Move to a control: this line says how to use it \u00B7 CH+/CH\u2212: next/previous page"
    )

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val chips = rememberLazyListState()
            LaunchedEffect(pageIndex) { chips.animateScrollToItem(pageIndex) }
            LazyRow(
                state = chips,
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(4.dp)
            ) {
                itemsIndexed(pages) { index, page ->
                    FilterChip(
                        selected = index == pageIndex,
                        onClick = { if (index != pageIndex) onGoToPage(index) },
                        label = { Text(page.name, maxLines = 1) },
                        modifier = Modifier
                            .focusOutline(FilterChipDefaults.shape)
                            .hint("Page ${index + 1} of ${pages.size}: ${page.name}")
                    )
                }
            }
            Button(
                onClick = { isConfigurable = !isConfigurable },
                modifier = Modifier.focusOutline().hint(
                    if (isConfigurable) "Done: back to playing the controls."
                    else "Configure: choose each control's type, map it to a controller CC and set what it sends."
                ),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isConfigurable) MidiOrange else MaterialTheme.colorScheme.primary
                ),
                contentPadding = PaddingValues(horizontal = 16.dp)
            ) {
                Icon(if (isConfigurable) Icons.Filled.Done else Icons.Filled.Tune, contentDescription = null)
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text(if (isConfigurable) "Done" else "Configure")
            }
        }

        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val fit = ControlGrid.fit(
                count = controls.size,
                width = maxWidth.value,
                height = maxHeight.value,
                label = LABEL_HEIGHT.value,
                spacing = GRID_SPACING.value,
                ring = RING_ROOM.value
            )
            // doesn't fit (phone in portrait): 4 columns of a readable size, scrolling
            val columns = if (fit.fits) fit.columns else maxOf(3, (maxWidth / 96.dp).toInt())
            val knobSize = if (fit.fits) fit.knob.dp else minOf(72.dp, maxWidth / columns - RING_ROOM * 2 - GRID_SPACING)
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(GRID_SPACING, if (fit.fits) Alignment.CenterVertically else Alignment.Top),
                horizontalArrangement = Arrangement.spacedBy(GRID_SPACING)
            ) {
                // content type: a cell only reuses a control of the same type when the page changes
                items(controls.size, contentType = { controls[it].type }) { index ->
                    ControlTile(
                        index = index,
                        page = pageIndex,
                        setting = controls[index],
                        value = controlValues.getOrElse(index) { 0 },
                        knobSize = knobSize,
                        isConfigurable = isConfigurable,
                        learning = learningIndex == index,
                        bridgeActive = bridgeActive,
                        refocus = index == lastOpened,
                        onValueChange = { onControlValueChange(index, it) },
                        onOpenSettings = {
                            lastOpened = index
                            navController.navigate("control-settings/$pageIndex/$index")
                        },
                        onStartLearning = { onStartLearning(index) },
                        onCancelLearning = onCancelLearning
                    )
                }
            }
        }
    }
}

private fun isOk(e: KeyEvent) = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter

/** What OK and the arrows do on a control in play mode, for the hint line. */
private fun playHint(type: ControlType) = when (type) {
    ControlType.KNOB -> "Knob: OK starts/stops turning it, arrows turn it (hold = faster)."
    ControlType.SLIDER -> "Slider: OK starts/stops moving it, arrows move it (hold = faster)."
    ControlType.TOGGLE -> "Switch: OK flips it on/off."
    ControlType.BUTTON -> "Button: OK presses it (held OK holds it)."
    ControlType.SELECT -> "Select box: OK opens its choices."
    ControlType.LIST -> "Select list: OK starts/stops choosing, up/down chooses."
}

@OptIn(ExperimentalFoundationApi::class) // BringIntoViewRequester
@Composable
private fun ControlTile(
    index: Int,
    page: Int,
    setting: ControlSettings,
    value: Int,
    knobSize: Dp,
    isConfigurable: Boolean,
    learning: Boolean,
    bridgeActive: Boolean,
    refocus: Boolean,
    onValueChange: (Int) -> Unit,
    onOpenSettings: () -> Unit,
    onStartLearning: () -> Unit,
    onCancelLearning: () -> Unit
) {
    // scroll the whole tile (control + name + mapping) into view when it gets focus, not just the control
    val tileInView = remember { BringIntoViewRequester() }
    val type = setting.type
    Column(
        modifier = Modifier.bringIntoViewRequester(tileInView).padding(vertical = RING_ROOM), // the grid clips: keep the ring inside the cell
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        // Remote control: focus a control with the arrows; what OK does depends on the type (see playHint).
        // In Configure mode OK opens the settings and holding OK starts MIDI-learn, for every type.
        var focused by remember { mutableStateOf(false) }
        // per page: after a page flip nothing carries over to the control that took this tile's place
        var editing by remember(page) { mutableStateOf(false) }     // knob / slider / list: arrows change it
        var longPressed by remember(page) { mutableStateOf(false) } // OK held in Configure mode: don't also open settings
        var okDown by remember(page) { mutableStateOf(false) }      // select: open on key up, after a key down here
        var picking by remember(page) { mutableStateOf(false) }     // select: the choices dialog is open
        val focusRequester = remember { FocusRequester() }
        LaunchedEffect(Unit) { if (refocus) focusRequester.requestFocus() }
        fun toggleLearning() = if (learning) onCancelLearning() else onStartLearning()
        LaunchedEffect(focused) { if (focused) tileInView.bringIntoView() }
        val range = ControlMapping.stateRange(setting)
        val labels = setting.options.map { it.label }
        val shape = if (type == ControlType.KNOB || type == ControlType.BUTTON) CircleShape else ControlShape

        // every face is centred in the same square, so names line up across a row; the focus ring hugs the face
        Box(Modifier.size(knobSize), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .focusRequester(focusRequester)
                // before focusable(): onFocusChanged only sees the focus targets after it
                .hint(
                    when {
                        isConfigurable -> "${type.label} ${index + 1}: OK opens its settings, hold OK learns its CC."
                        else -> playHint(type)
                    }
                )
                .onFocusChanged {
                    focused = it.isFocused
                    if (!it.isFocused) {
                        editing = false
                        okDown = false
                        if (type == ControlType.BUTTON && value != 0 && !isConfigurable) onValueChange(0) // don't leave it held
                    }
                }
                .onKeyEvent { e ->
                    val ok = isOk(e)
                    if (isConfigurable && ok) {
                        // Configure mode: short OK = settings, hold OK = MIDI-learn (decided on key up / first repeat)
                        when {
                            e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0 -> longPressed = false
                            e.type == KeyEventType.KeyDown && !longPressed -> { longPressed = true; toggleLearning() }
                            e.type == KeyEventType.KeyUp && !longPressed ->
                                if (learning) onCancelLearning() else onOpenSettings()
                        }
                        return@onKeyEvent true
                    }
                    if (isConfigurable && learning && (e.key == Key.Back || e.key == Key.Escape)) {
                        if (e.type == KeyEventType.KeyDown) onCancelLearning()
                        return@onKeyEvent true
                    }
                    if (isConfigurable) return@onKeyEvent false
                    val down = e.type == KeyEventType.KeyDown
                    val first = down && e.nativeKeyEvent.repeatCount == 0
                    when (type) {
                        ControlType.TOGGLE -> if (ok) { if (first) onValueChange(if (value != 0) 0 else 1); true } else false
                        ControlType.BUTTON -> if (ok) {
                            if (first) onValueChange(1) else if (e.type == KeyEventType.KeyUp) onValueChange(0)
                            true
                        } else false
                        ControlType.SELECT -> if (ok) {
                            if (first) okDown = true
                            else if (e.type == KeyEventType.KeyUp && okDown) { okDown = false; picking = true }
                            true
                        } else false
                        ControlType.KNOB, ControlType.SLIDER, ControlType.LIST -> {
                            if (!down) return@onKeyEvent false
                            // knob / slider: ~128 steps over the range (a 0..16383 knob would otherwise take forever);
                            // list: one option per press
                            val step = if (type == ControlType.LIST) 1
                            else maxOf(1, kotlin.math.abs(setting.maxValue - setting.minValue) / 127) *
                                if (e.nativeKeyEvent.repeatCount > 8) 5 else 1
                            fun change(delta: Int) = onValueChange((value + delta * step).coerceIn(range))
                            // a list runs top to bottom: down = next option
                            val up = if (type == ControlType.LIST) -1 else 1
                            when (e.key) {
                                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                    if (first) editing = !editing
                                    true
                                }
                                Key.DirectionLeft -> if (editing) { change(-1); true } else false
                                Key.DirectionRight -> if (editing) { change(1); true } else false
                                Key.DirectionDown -> if (editing) { change(-up); true } else false
                                Key.DirectionUp -> if (editing) { change(up); true } else false
                                Key.Back, Key.Escape -> if (editing) { editing = false; true } else false
                                else -> false
                            }
                        }
                    }
                }
                .focusable()
                .focusRing(
                    visible = editing || focused || learning,
                    shape = shape,
                    color = if (editing || learning) EditOutlineColor else FocusOutlineColor,
                    width = if (editing || learning) 5.dp else 3.dp,
                    gap = 2.dp // outside: the arc stroke reaches past the bounds, and a dark knob would hide an inner ring
                )
                .pointerInput(isConfigurable, learning) {
                    if (isConfigurable) {
                        detectTapGestures(
                            onTap = { if (learning) onCancelLearning() else onOpenSettings() },
                            onLongPress = { toggleLearning() }
                        )
                    }
                }
        ) {
            val circleColor = Color(setting.color)
            val arcColor = KnobColors.accentFor(circleColor)
            val face = Modifier.size(knobSize)
            // a switch and a select box are wider than tall: a square would leave an empty frame around them
            val wide = { ratio: Float -> Modifier.width(knobSize).height(knobSize * ratio) }
            val play = !isConfigurable
            when (type) {
                ControlType.KNOB -> RotaryKnob(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = face,
                    min = setting.minValue,
                    max = setting.maxValue,
                    offset = setting.offset,
                    color = circleColor,
                    accent = arcColor
                )
                ControlType.SLIDER -> VerticalSlider(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = face,
                    min = setting.minValue,
                    max = setting.maxValue,
                    offset = setting.offset,
                    color = circleColor,
                    accent = arcColor,
                    enabled = play
                )
                ControlType.TOGGLE -> ToggleFace(
                    on = value != 0,
                    onToggle = { onValueChange(if (value != 0) 0 else 1) },
                    modifier = wide(0.62f),
                    color = circleColor,
                    accent = arcColor,
                    enabled = play
                )
                ControlType.BUTTON -> ButtonFace(
                    pressed = value != 0,
                    onPress = { onValueChange(1) },
                    onRelease = { onValueChange(0) },
                    modifier = face,
                    color = circleColor,
                    accent = arcColor,
                    enabled = play
                )
                ControlType.SELECT -> SelectFace(
                    label = labels.getOrNull(value) ?: "\u2014",
                    onOpen = { picking = true },
                    modifier = wide(0.46f),
                    color = circleColor,
                    accent = arcColor,
                    enabled = play
                )
                ControlType.LIST -> ListFace(
                    labels = labels,
                    selected = value,
                    onSelect = onValueChange,
                    modifier = face,
                    color = circleColor,
                    accent = arcColor,
                    enabled = play
                )
            }
        }
        }
        if (picking) {
            PickerDialog(
                title = setting.name,
                names = labels,
                onPick = { picking = false; onValueChange(it) },
                onDismiss = { picking = false },
                selected = value
            )
        }
        Text(
            setting.name,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        // what this control listens to and what it sends, at a glance (a fixed line, so the layout doesn't jump)
        val channel = setting.channel?.let { " \u00B7 ch $it" } ?: ""
        Text(
            text = when {
                learning && !bridgeActive -> "Connect first\u2026"
                learning -> "Move a control\u2026"
                !isConfigurable -> ""
                setting.cc == null -> if (setting.sysex.isNotBlank()) "SysEx" else "not mapped"
                setting.sysex.isNotBlank() -> "CC ${setting.cc}$channel \u2192 SysEx"
                else -> "CC ${setting.cc}$channel \u2192 passed on"
            },
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.height(14.dp),
            color = when {
                learning -> MidiOrange
                setting.cc == null && setting.sysex.isBlank() -> MaterialTheme.colorScheme.outline
                else -> MaterialTheme.colorScheme.primary
            }
        )
    }
}
