package barsikbarbosik.midimapper.ui.screens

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
import barsikbarbosik.midimapper.KnobGrid
import barsikbarbosik.midimapper.KnobPage
import barsikbarbosik.midimapper.KnobSettings
import barsikbarbosik.midimapper.ui.ScreenHint
import barsikbarbosik.midimapper.ui.controls.EditOutlineColor
import barsikbarbosik.midimapper.ui.controls.FocusOutlineColor
import barsikbarbosik.midimapper.ui.controls.RotaryKnob
import barsikbarbosik.midimapper.ui.controls.focusOutline
import barsikbarbosik.midimapper.ui.controls.focusRing
import barsikbarbosik.midimapper.ui.hint
import barsikbarbosik.midimapper.ui.theme.KnobColors
import barsikbarbosik.midimapper.ui.theme.MidiOrange

private val GRID_SPACING = 8.dp
private val RING_ROOM = 8.dp      // the focus ring is drawn 2 dp + 5 dp outside the knob
private val LABEL_HEIGHT = 36.dp  // name + mapping line under a knob

/**
 * A page of knobs, sized so the whole page fits the screen (no scrolling on a TV); on a narrow screen it falls
 * back to a scrolling grid. Header: page chips (switch page) and the Configure / Done toggle.
 * Switching pages keeps this screen and its tiles (the grid reuses them by index), only their settings and
 * values change: much faster than a new screen per page on the TV box.
 */
@Composable
fun KnobsScreen(
    pages: List<KnobPage>,
    pageIndex: Int,
    onGoToPage: (Int) -> Unit,
    knobValues: List<Int>,
    knobSettings: List<KnobSettings>,
    onKnobValueChange: (Int, Int) -> Unit,
    learningIndex: Int?,
    bridgeActive: Boolean,
    onStartLearning: (Int) -> Unit,
    onCancelLearning: () -> Unit,
    navController: NavController
) {
    var isConfigurable by rememberSaveable { mutableStateOf(false) }
    // the knob whose settings were opened: it gets the remote focus back on return
    var lastOpened by rememberSaveable { mutableStateOf(-1) }
    // leaving Configure mode (or this page) stops a pending MIDI-learn
    LaunchedEffect(isConfigurable) { if (!isConfigurable && learningIndex != null) onCancelLearning() }
    DisposableEffect(Unit) { onDispose { onCancelLearning() } }

    ScreenHint(
        if (isConfigurable) "Configure: OK on a knob opens its settings \u00B7 hold OK (or long-press) learns its CC from a controller"
        else "OK on a knob: start/stop turning it \u00B7 arrows turn it (hold = faster) \u00B7 CH+/CH\u2212: next/previous page"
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
                    if (isConfigurable) "Done: back to playing the knobs."
                    else "Configure: map knobs to controller CCs and set what they send."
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
            val fit = KnobGrid.fit(
                count = knobSettings.size,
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
                items(knobSettings.size) { index ->
                    KnobTile(
                        index = index,
                        page = pageIndex,
                        setting = knobSettings[index],
                        value = knobValues.getOrElse(index) { 0 },
                        knobSize = knobSize,
                        isConfigurable = isConfigurable,
                        learning = learningIndex == index,
                        bridgeActive = bridgeActive,
                        refocus = index == lastOpened,
                        onValueChange = { onKnobValueChange(index, it) },
                        onOpenSettings = {
                            lastOpened = index
                            navController.navigate("knob-settings/$pageIndex/$index")
                        },
                        onStartLearning = { onStartLearning(index) },
                        onCancelLearning = onCancelLearning
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class) // BringIntoViewRequester
@Composable
private fun KnobTile(
    index: Int,
    page: Int,
    setting: KnobSettings,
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
    // scroll the whole tile (knob + name + mapping) into view when the knob gets focus, not just the knob
    val tileInView = remember { BringIntoViewRequester() }
    Column(
        modifier = Modifier.bringIntoViewRequester(tileInView).padding(vertical = RING_ROOM), // the grid clips: keep the ring inside the cell
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        // Remote control: focus a knob with the arrows, OK = start/stop editing (arrows then turn it,
        // hold for bigger steps); in Configure mode OK opens the knob settings, holding OK starts MIDI-learn.
        var focused by remember { mutableStateOf(false) }
        // per page: after a page flip the arrows must not turn the knob that took this tile's place
        var editing by remember(page) { mutableStateOf(false) }
        var longPressed by remember(page) { mutableStateOf(false) } // OK held: don't also open the settings
        val focusRequester = remember { FocusRequester() }
        LaunchedEffect(Unit) { if (refocus) focusRequester.requestFocus() }
        fun toggleLearning() = if (learning) onCancelLearning() else onStartLearning()
        LaunchedEffect(focused) { if (focused) tileInView.bringIntoView() }
        Box(
            modifier = Modifier
                .focusRequester(focusRequester)
                .onFocusChanged {
                    focused = it.isFocused
                    if (!it.isFocused) editing = false
                }
                .onKeyEvent { e ->
                    val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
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
                    if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                    // ~128 steps over the knob's range (a 0..16383 knob would otherwise take forever)
                    val unit = maxOf(1, kotlin.math.abs(setting.maxValue - setting.minValue) / 127)
                    val step = unit * if (e.nativeKeyEvent.repeatCount > 8) 5 else 1
                    fun turn(delta: Int) = onValueChange(
                        (value + delta * step).coerceIn(
                            minOf(setting.minValue, setting.maxValue), maxOf(setting.minValue, setting.maxValue)
                        )
                    )
                    when (e.key) {
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            if (e.nativeKeyEvent.repeatCount == 0) editing = !editing
                            true
                        }
                        Key.DirectionLeft, Key.DirectionDown -> if (editing) { turn(-1); true } else false
                        Key.DirectionRight, Key.DirectionUp -> if (editing) { turn(1); true } else false
                        Key.Back, Key.Escape -> if (editing) { editing = false; true } else false
                        else -> false
                    }
                }
                .focusable()
                .focusRing(
                    visible = editing || focused || learning,
                    shape = CircleShape,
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
            val colorIndex = KnobColors.palette1.indexOf(circleColor)
            val arcColor = if (colorIndex != -1) KnobColors.palette2.getOrElse(colorIndex) { circleColor } else circleColor
            RotaryKnob(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.size(knobSize),
                min = setting.minValue,
                max = setting.maxValue,
                offset = setting.offset,
                circleColor = circleColor,
                arcColor = arcColor
            )
        }
        Text(
            setting.name,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        // what this knob listens to and what it sends, at a glance (a fixed line, so the layout doesn't jump)
        val channel = setting.channel?.let { " \u00B7 ch $it" } ?: ""
        Text(
            text = when {
                learning && !bridgeActive -> "Connect first\u2026"
                learning -> "Move a control\u2026"
                !isConfigurable -> ""
                setting.cc == null -> "not mapped"
                setting.sysex.isNotBlank() -> "CC ${setting.cc}$channel \u2192 SysEx"
                else -> "CC ${setting.cc}$channel \u2192 thru"
            },
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.height(14.dp),
            color = when {
                learning -> MidiOrange
                setting.cc == null -> MaterialTheme.colorScheme.outline
                else -> MaterialTheme.colorScheme.primary
            }
        )
    }
}
