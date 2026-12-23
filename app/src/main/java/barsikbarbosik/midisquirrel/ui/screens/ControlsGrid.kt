package barsikbarbosik.midisquirrel.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import barsikbarbosik.midisquirrel.ControlGrid
import barsikbarbosik.midisquirrel.ControlMapping
import barsikbarbosik.midisquirrel.ControlPage
import barsikbarbosik.midisquirrel.ControlSettings
import barsikbarbosik.midisquirrel.ControlType
import barsikbarbosik.midisquirrel.PageLayout
import barsikbarbosik.midisquirrel.ui.controls.ButtonFace
import barsikbarbosik.midisquirrel.ui.controls.ControlShape
import barsikbarbosik.midisquirrel.ui.controls.EditOutlineColor
import barsikbarbosik.midisquirrel.ui.controls.FocusOutlineColor
import barsikbarbosik.midisquirrel.ui.controls.ListFace
import barsikbarbosik.midisquirrel.ui.controls.PickerDialog
import barsikbarbosik.midisquirrel.ui.controls.RotaryKnob
import barsikbarbosik.midisquirrel.ui.controls.SelectFace
import barsikbarbosik.midisquirrel.ui.controls.ToggleFace
import barsikbarbosik.midisquirrel.ui.controls.VerticalSlider
import barsikbarbosik.midisquirrel.ui.controls.focusRing
import barsikbarbosik.midisquirrel.ui.hint
import barsikbarbosik.midisquirrel.ui.theme.KnobColors
import barsikbarbosik.midisquirrel.ui.theme.MidiOrange
import kotlin.math.roundToInt

private val GRID_SPACING = 8.dp
private val RING_ROOM = 8.dp      // the focus ring is drawn 2 dp + 5 dp outside the knob
private val LABEL_HEIGHT = 36.dp  // name + mapping line under a knob

/**
 * The page's controls in their grid cells, sized so the whole grid fits the screen (no scrolling on a TV);
 * bigger grids scroll. On a screen too narrow for the columns (a phone in portrait) play mode skips the gaps
 * and flows the controls; Configure mode always shows the real grid.
 */
@Composable
internal fun ControlsGrid(
    page: ControlPage,
    pageIndex: Int,
    columns: Int,
    rows: Int,
    values: List<Int>,
    configurable: Boolean,
    learningIndex: Int?,
    bridgeActive: Boolean,
    moving: Int?,
    focusCell: PageLayout.Cell?,
    onFocused: (PageLayout.Cell) -> Unit,
    onFocusTaken: () -> Unit,
    onValueChange: (Int, Int) -> Unit,
    /** OK or a tap in Configure mode. */
    onActivate: (PageLayout.Cell) -> Unit,
    onMove: (index: Int, to: PageLayout.Cell) -> Unit,
    onFinishMove: () -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier) {
        if (page.controls.isEmpty() && !configurable) {
            Text(
                "Empty page: press Configure to add controls",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.Center)
            )
            return@BoxWithConstraints
        }
        val size = ControlGrid.cell(
            columns = columns,
            rows = rows,
            width = maxWidth.value,
            height = maxHeight.value,
            label = LABEL_HEIGHT.value,
            spacing = GRID_SPACING.value,
            ring = RING_ROOM.value
        )
        val flow = size.narrow && !configurable
        val knobSize = if (flow) minOf(72.dp, maxWidth / 3 - RING_ROOM * 2 - GRID_SPACING) else size.knob.dp
        val cellWidth: Dp
        val cellRows: List<List<PageLayout.Cell?>> // null: a filler after the last control of a flowed row
        if (flow) {
            val perRow = maxOf(3, (maxWidth / 96.dp).toInt())
            cellWidth = (maxWidth - GRID_SPACING * (perRow - 1)) / perRow
            cellRows = PageLayout.ordered(page)
                .map { PageLayout.cellOf(page.controls[it]) }
                .chunked(perRow)
                .map { row -> List(perRow) { row.getOrNull(it) } }
        } else {
            cellWidth = size.width.dp
            cellRows = List(rows) { row -> List(columns) { PageLayout.Cell(it, row) } }
        }
        val cellHeight = knobSize + LABEL_HEIGHT + RING_ROOM * 2
        var draggedRow by remember(pageIndex) { mutableStateOf(-1) }
        val density = LocalDensity.current
        val pitchX = with(density) { (cellWidth + GRID_SPACING).toPx() }
        val pitchY = with(density) { (cellHeight + GRID_SPACING).toPx() }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .horizontalScroll(rememberScrollState()),
            // a grid that fits is centred (the scroll modifiers keep the minimum size)
            verticalArrangement = Arrangement.spacedBy(GRID_SPACING, if (flow) Alignment.Top else Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            cellRows.forEachIndexed { rowNumber, row ->
                Row(
                    modifier = Modifier.zIndex(if (rowNumber == draggedRow) 1f else 0f),
                    horizontalArrangement = Arrangement.spacedBy(GRID_SPACING)
                ) {
                    row.forEach { at ->
                        if (at == null) {
                            Box(Modifier.size(cellWidth, cellHeight))
                            return@forEach
                        }
                        val index = PageLayout.indexAt(page, at.column, at.row)
                        ControlCell(
                            cell = at,
                            page = pageIndex,
                            setting = index?.let { page.controls[it] },
                            value = index?.let { values.getOrElse(it) { 0 } } ?: 0,
                            width = cellWidth,
                            height = cellHeight,
                            knobSize = knobSize,
                            configurable = configurable,
                            learning = index != null && learningIndex == index,
                            bridgeActive = bridgeActive,
                            moveActive = moving != null,
                            isMoving = index != null && moving == index,
                            takeFocus = focusCell == at,
                            onFocused = { onFocused(at) },
                            onFocusTaken = onFocusTaken,
                            onValueChange = { v -> if (index != null) onValueChange(index, v) },
                            onOk = { if (moving != null) onFinishMove() else onActivate(at) },
                            onTap = {
                                if (moving != null) {
                                    onMove(moving, at)
                                    onFinishMove()
                                } else onActivate(at)
                            },
                            onArrow = { dx, dy ->
                                val to = PageLayout.Cell(
                                    (at.column + dx).coerceIn(0, columns - 1),
                                    (at.row + dy).coerceIn(0, rows - 1)
                                )
                                if (moving != null && to != at) onMove(moving, to)
                            },
                            onDragStart = { draggedRow = rowNumber },
                            onDragEnd = { offset ->
                                draggedRow = -1
                                val to = PageLayout.Cell(
                                    (at.column + (offset.x / pitchX).roundToInt()).coerceIn(0, columns - 1),
                                    (at.row + (offset.y / pitchY).roundToInt()).coerceIn(0, rows - 1)
                                )
                                if (index != null && to != at) onMove(index, to)
                            }
                        )
                    }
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

/**
 * One cell of the grid, empty ([setting] null) or with a control. The focus target is the same element either
 * way, so the focus stays on the cell while its content changes (a control added, moved in or deleted).
 */
@OptIn(ExperimentalFoundationApi::class) // BringIntoViewRequester
@Composable
private fun ControlCell(
    cell: PageLayout.Cell,
    page: Int,
    setting: ControlSettings?,
    value: Int,
    width: Dp,
    height: Dp,
    knobSize: Dp,
    configurable: Boolean,
    learning: Boolean,
    bridgeActive: Boolean,
    moveActive: Boolean,
    isMoving: Boolean,
    takeFocus: Boolean,
    onFocused: () -> Unit,
    onFocusTaken: () -> Unit,
    onValueChange: (Int) -> Unit,
    onOk: () -> Unit,
    onTap: () -> Unit,
    onArrow: (dx: Int, dy: Int) -> Unit,
    onDragStart: () -> Unit,
    onDragEnd: (Offset) -> Unit
) {
    // scroll the whole tile (control + name + mapping) into view when it gets focus, not just the control
    val tileInView = remember { BringIntoViewRequester() }
    var drag by remember(page) { mutableStateOf(Offset.Zero) }
    Column(
        modifier = Modifier
            .size(width, height)
            .zIndex(if (drag != Offset.Zero) 1f else 0f)
            .graphicsLayer { translationX = drag.x; translationY = drag.y }
            .bringIntoViewRequester(tileInView)
            .padding(vertical = RING_ROOM), // the grid clips: keep the ring inside the cell
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        // Remote control: focus a control with the arrows; what OK does depends on the type (see playHint).
        // In Configure mode OK opens the control's menu, or adds one to an empty cell.
        var focused by remember { mutableStateOf(false) }
        // per page: after a page flip nothing carries over to the control that took this cell's place
        var editing by remember(page) { mutableStateOf(false) }  // knob / slider / list: arrows change it
        var okDown by remember(page) { mutableStateOf(false) }   // act on key up, after a key down here
        var picking by remember(page) { mutableStateOf(false) }  // select: the choices dialog is open
        val focusRequester = remember { FocusRequester() }
        LaunchedEffect(takeFocus) {
            if (takeFocus) {
                focusRequester.requestFocus()
                onFocusTaken()
            }
        }
        LaunchedEffect(focused) { if (focused) tileInView.bringIntoView() }
        val type = setting?.type
        val range = setting?.let(ControlMapping::stateRange) ?: 0..0
        val labels = setting?.options?.map { it.label }.orEmpty()
        val shape = if (type == ControlType.KNOB || type == ControlType.BUTTON) CircleShape else ControlShape
        // the callbacks are used inside pointer handlers that outlive a recomposition
        val tap by rememberUpdatedState(onTap)
        val dragStart by rememberUpdatedState(onDragStart)
        val dragEnd by rememberUpdatedState(onDragEnd)

        // every face is centred in the same square, so names line up across a row; the focus ring hugs the face
        Box(Modifier.size(knobSize), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .focusRequester(focusRequester)
                // before focusable(): onFocusChanged only sees the focus targets after it
                .hint(
                    when {
                        moveActive && configurable -> "Moving: arrows move the control, OK or Back: done (touch: tap a cell)."
                        setting == null -> if (configurable) "Empty cell: OK adds a control here." else ""
                        configurable -> "${setting.name}: OK opens its menu (settings, learn CC, move\u2026)."
                        else -> playHint(setting.type)
                    }
                )
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) onFocused()
                    else {
                        editing = false
                        okDown = false
                        if (type == ControlType.BUTTON && value != 0 && !configurable) onValueChange(0) // don't leave it held
                    }
                }
                .onKeyEvent { e ->
                    val ok = isOk(e)
                    val down = e.type == KeyEventType.KeyDown
                    val first = down && e.nativeKeyEvent.repeatCount == 0
                    if (configurable) {
                        if (ok) {
                            if (first) okDown = true
                            else if (e.type == KeyEventType.KeyUp && okDown) { okDown = false; onOk() }
                            return@onKeyEvent true
                        }
                        if (!moveActive) return@onKeyEvent false
                        // moving: the arrows belong to the control, also at the grid's edges
                        val (dx, dy) = when (e.key) {
                            Key.DirectionLeft -> -1 to 0
                            Key.DirectionRight -> 1 to 0
                            Key.DirectionUp -> 0 to -1
                            Key.DirectionDown -> 0 to 1
                            else -> return@onKeyEvent false
                        }
                        if (down) onArrow(dx, dy)
                        return@onKeyEvent true
                    }
                    if (setting == null) return@onKeyEvent false
                    when (setting.type) {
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
                            val step = if (setting.type == ControlType.LIST) 1
                            else maxOf(1, kotlin.math.abs(setting.maxValue - setting.minValue) / 127) *
                                if (e.nativeKeyEvent.repeatCount > 8) 5 else 1
                            fun change(delta: Int) = onValueChange((value + delta * step).coerceIn(range))
                            // a list runs top to bottom: down = next option
                            val up = if (setting.type == ControlType.LIST) -1 else 1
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
                .focusable(enabled = configurable || setting != null)
                .focusRing(
                    visible = editing || focused || learning || isMoving,
                    shape = shape,
                    color = if (editing || learning || isMoving) EditOutlineColor else FocusOutlineColor,
                    width = if (editing || learning || isMoving) 5.dp else 3.dp,
                    gap = 2.dp // outside: the arc stroke reaches past the bounds, and a dark knob would hide an inner ring
                )
                .pointerInput(configurable) {
                    if (configurable) detectTapGestures(onTap = { tap() })
                }
                // long-press and drag moves a control (after the tap handler: the drag takes the events first)
                .pointerInput(configurable, setting != null, page) {
                    if (configurable && setting != null) detectDragGesturesAfterLongPress(
                        onDragStart = { dragStart() },
                        onDrag = { change, amount -> change.consume(); drag += amount },
                        onDragEnd = { val moved = drag; drag = Offset.Zero; dragEnd(moved) },
                        onDragCancel = { drag = Offset.Zero; dragEnd(Offset.Zero) }
                    )
                }
        ) {
            val face = Modifier.size(knobSize)
            if (setting == null) {
                // an empty cell: nothing in play mode, a "+" to add a control in Configure mode
                Box(face, contentAlignment = Alignment.Center) {
                    if (configurable) Box(
                        Modifier.size(knobSize * 0.8f)
                            .border(1.dp, MaterialTheme.colorScheme.outline, ControlShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "Add a control", tint = MaterialTheme.colorScheme.outline)
                    }
                }
            } else {
                val circleColor = Color(setting.color)
                val arcColor = KnobColors.accentFor(circleColor)
                // a switch and a select box are wider than tall: a square would leave an empty frame around them
                val wide = { ratio: Float -> Modifier.width(knobSize).height(knobSize * ratio) }
                val play = !configurable
                when (setting.type) {
                    ControlType.KNOB -> RotaryKnob(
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
        }
        if (setting == null) return@Column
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
                !configurable -> ""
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
