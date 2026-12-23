package barsikbarbosik.midisquirrel.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import barsikbarbosik.midisquirrel.ControlPage
import barsikbarbosik.midisquirrel.ControlType
import barsikbarbosik.midisquirrel.PageLayout
import barsikbarbosik.midisquirrel.ui.LocalNotify
import barsikbarbosik.midisquirrel.ui.ScreenHint
import barsikbarbosik.midisquirrel.ui.controls.ConfirmDialog
import barsikbarbosik.midisquirrel.ui.controls.PickerDialog
import barsikbarbosik.midisquirrel.ui.controls.RoundIconButton
import barsikbarbosik.midisquirrel.ui.controls.TextInputDialog
import barsikbarbosik.midisquirrel.ui.controls.focusOutline
import barsikbarbosik.midisquirrel.ui.hint
import barsikbarbosik.midisquirrel.ui.theme.MidiOrange
import kotlin.math.abs

/** A grid cell as one number (for saved state). */
private fun code(cell: PageLayout.Cell) = cell.row * 100 + cell.column
private fun cell(code: Int) = PageLayout.Cell(code % 100, code / 100)

/**
 * A page of controls (knobs, sliders, switches, buttons, select boxes and lists) on the config's grid
 * ([ControlsGrid]). Header: page chips, Save (when there are unsaved changes) and Configure / Done; in Configure
 * mode also "add page" and the page menu. In Configure mode OK on a control opens its menu (settings, learn CC,
 * move, duplicate, delete) and OK on an empty cell adds a control.
 * Switching pages keeps this screen and its cells, only their contents change: much faster than a new screen per
 * page on the TV box.
 */
@Composable
fun ControlsScreen(
    pages: List<ControlPage>,
    pageIndex: Int,
    columns: Int,
    rows: Int,
    controlValues: List<Int>,
    unsaved: Boolean,
    onSave: () -> Unit,
    onGoToPage: (Int) -> Unit,
    onControlValueChange: (Int, Int) -> Unit,
    learningIndex: Int?,
    bridgeActive: Boolean,
    onStartLearning: (Int) -> Unit,
    onCancelLearning: () -> Unit,
    onAddControl: (type: ControlType, column: Int, row: Int) -> Unit,
    onDuplicateControl: (Int) -> Unit,
    onDeleteControl: (Int) -> Unit,
    onMoveControl: (index: Int, column: Int, row: Int) -> Unit,
    onAddPage: () -> Unit,
    onRenamePage: (Int, String) -> Unit,
    onMovePage: (from: Int, to: Int) -> Unit,
    onDeletePage: (Int) -> Unit,
    navController: NavController
) {
    val page = pages[pageIndex]
    val notify = LocalNotify.current
    var isConfigurable by rememberSaveable { mutableStateOf(false) }
    // the cell whose settings were opened: it gets the remote focus back on return
    var openedCell by rememberSaveable { mutableStateOf(-1) }
    // a cell that should take the focus (after a move, a new control, a dialog)
    var focusCell by remember { mutableStateOf(openedCell.takeIf { it >= 0 }?.let(::cell)) }
    // where the focus was last in the grid, for a page flip; null = it is elsewhere
    var lastFocused by remember { mutableStateOf<PageLayout.Cell?>(null) }
    // per page: a page flip ends a move and closes the dialogs
    var moving by remember(pageIndex) { mutableStateOf<Int?>(null) }   // the control the arrows move
    var menuFor by remember(pageIndex) { mutableStateOf<Int?>(null) }  // control menu
    var addingAt by remember(pageIndex) { mutableStateOf<PageLayout.Cell?>(null) }
    var deleting by remember(pageIndex) { mutableStateOf<Int?>(null) }
    var pageMenu by remember(pageIndex) { mutableStateOf(false) }
    var renamingPage by remember(pageIndex) { mutableStateOf(false) }
    var deletingPage by remember(pageIndex) { mutableStateOf(false) }
    val configureFocus = remember { FocusRequester() }

    // leaving Configure mode (or this page) stops a pending MIDI-learn
    LaunchedEffect(isConfigurable) {
        if (!isConfigurable) {
            moving = null
            if (learningIndex != null) onCancelLearning()
        }
    }
    DisposableEffect(Unit) { onDispose { onCancelLearning() } }

    // the focused cell may be empty on the new page, and an empty cell can't be focused in play mode
    LaunchedEffect(pageIndex) {
        val was = lastFocused ?: return@LaunchedEffect
        if (isConfigurable || PageLayout.indexAt(page, was.column, was.row) != null) return@LaunchedEffect
        val nearest = page.controls.map(PageLayout::cellOf)
            .minByOrNull { abs(it.column - was.column) + abs(it.row - was.row) * 2 }
        if (nearest != null) focusCell = nearest else configureFocus.requestFocus()
    }

    BackHandler(enabled = isConfigurable) {
        when {
            moving != null -> moving = null
            learningIndex != null -> onCancelLearning()
            else -> isConfigurable = false
        }
    }

    val movingName = moving?.let { page.controls.getOrNull(it)?.name }
    ScreenHint(
        when {
            movingName != null -> "Moving \"$movingName\": arrows move it, OK or Back: done (touch: tap a cell)"
            isConfigurable -> "Configure: OK on a control: settings, learn CC, move\u2026 \u00B7 OK on + adds one"
            else -> "Move to a control: this line says how to use it \u00B7 CH+/CH\u2212: next/previous page"
        }
    )

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(
            modifier = Modifier.onFocusChanged { if (it.hasFocus) lastFocused = null },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val chips = rememberLazyListState()
            LaunchedEffect(pageIndex, pages.size) { chips.animateScrollToItem(pageIndex) }
            LazyRow(
                state = chips,
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(4.dp)
            ) {
                itemsIndexed(pages) { index, p ->
                    FilterChip(
                        selected = index == pageIndex,
                        onClick = { if (index != pageIndex) onGoToPage(index) },
                        label = { Text(p.name, maxLines = 1) },
                        modifier = Modifier
                            .focusOutline(FilterChipDefaults.shape)
                            .hint("Page ${index + 1} of ${pages.size}: ${p.name}")
                    )
                }
            }
            if (isConfigurable) {
                RoundIconButton(Icons.Filled.NoteAdd, "Add page", modifier = Modifier.hint("Adds a page at the end.")) {
                    onAddPage()
                    onGoToPage(pages.size)
                }
                RoundIconButton(
                    Icons.Filled.MoreVert, "Page menu",
                    modifier = Modifier.hint("Rename, move or delete \"${page.name}\".")
                ) { pageMenu = true }
            }
            if (unsaved) {
                OutlinedButton(
                    onClick = {
                        onSave()
                        notify("Saved")
                        configureFocus.requestFocus() // this button goes away
                    },
                    modifier = Modifier.focusOutline().hint("Unsaved changes: writes the config to the device."),
                    contentPadding = PaddingValues(horizontal = 16.dp)
                ) {
                    Icon(Icons.Filled.Save, contentDescription = null)
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Save")
                }
            }
            Button(
                onClick = { isConfigurable = !isConfigurable },
                modifier = Modifier.focusRequester(configureFocus).focusOutline().hint(
                    if (isConfigurable) "Done: back to playing the controls."
                    else "Configure: add, move and remove controls, map them to CCs and set what they send."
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

        ControlsGrid(
            page = page,
            pageIndex = pageIndex,
            columns = columns,
            rows = rows,
            values = controlValues,
            configurable = isConfigurable,
            learningIndex = learningIndex,
            bridgeActive = bridgeActive,
            moving = moving,
            focusCell = focusCell,
            onFocused = { lastFocused = it },
            onFocusTaken = { focusCell = null; openedCell = -1 },
            onValueChange = onControlValueChange,
            onActivate = { at ->
                val index = PageLayout.indexAt(page, at.column, at.row)
                when {
                    index == null -> addingAt = at
                    learningIndex == index -> onCancelLearning()
                    else -> menuFor = index
                }
            },
            onMove = { index, to ->
                onMoveControl(index, to.column, to.row)
                focusCell = to
            },
            onFinishMove = { moving = null },
            modifier = Modifier.fillMaxWidth().weight(1f)
        )
    }

    // ---- dialogs ----

    addingAt?.let { at ->
        PickerDialog(
            title = "Add a control",
            names = ControlType.entries.map { it.label },
            icons = List(ControlType.entries.size) { Icons.Filled.Widgets },
            onPick = { i ->
                addingAt = null
                onAddControl(ControlType.entries[i], at.column, at.row)
                focusCell = at
            },
            onDismiss = { addingAt = null; focusCell = at }
        )
    }
    menuFor?.let { index ->
        val control = page.controls.getOrNull(index) ?: return@let
        val at = PageLayout.cellOf(control)
        PickerDialog(
            title = control.name,
            names = listOf("Settings", "Learn CC", "Move", "Duplicate", "Delete"),
            icons = listOf(
                Icons.Filled.Settings, Icons.Filled.Sensors, Icons.Filled.OpenWith,
                Icons.Filled.ContentCopy, Icons.Filled.Delete
            ),
            onPick = { choice ->
                menuFor = null
                if (choice != 0) focusCell = at
                when (choice) {
                    0 -> {
                        openedCell = code(at) // focused again on return
                        navController.navigate("control-settings/$pageIndex/$index")
                    }
                    1 -> onStartLearning(index)
                    2 -> { onCancelLearning(); moving = index }
                    3 -> {
                        val free = PageLayout.freeCell(page, columns, rows, at)
                        if (free == null) notify("No free cell: make the grid bigger in Setup")
                        else {
                            onDuplicateControl(index)
                            focusCell = free
                        }
                    }
                    4 -> deleting = index
                }
            },
            onDismiss = { menuFor = null; focusCell = at }
        )
    }
    deleting?.let { index ->
        val control = page.controls.getOrNull(index) ?: return@let
        val at = PageLayout.cellOf(control)
        ConfirmDialog(
            title = "Delete control?",
            text = "\"${control.name}\" and its settings will be removed from this page (on disk after Save).",
            confirmText = "Delete",
            confirmIcon = Icons.Filled.Delete,
            onConfirm = { deleting = null; onDeleteControl(index); focusCell = at },
            onDismiss = { deleting = null; focusCell = at }
        )
    }
    if (pageMenu) {
        val items = buildList {
            add(Triple("Rename page", Icons.Filled.Edit) { renamingPage = true })
            if (pageIndex > 0) add(Triple("Move page left", Icons.AutoMirrored.Filled.ArrowBack) {
                onMovePage(pageIndex, pageIndex - 1)
                onGoToPage(pageIndex - 1)
            })
            if (pageIndex < pages.lastIndex) add(Triple("Move page right", Icons.AutoMirrored.Filled.ArrowForward) {
                onMovePage(pageIndex, pageIndex + 1)
                onGoToPage(pageIndex + 1)
            })
            if (pages.size > 1) add(Triple("Delete page", Icons.Filled.Delete) { deletingPage = true })
        }
        PickerDialog(
            title = page.name,
            names = items.map { it.first },
            icons = items.map { it.second },
            onPick = { pageMenu = false; items[it].third() },
            onDismiss = { pageMenu = false }
        )
    }
    if (renamingPage) {
        TextInputDialog(
            title = "Page name",
            initial = page.name,
            onDone = { name ->
                if (name.isNotBlank()) onRenamePage(pageIndex, name)
                renamingPage = false
            },
            onDismiss = { renamingPage = false }
        )
    }
    if (deletingPage) {
        ConfirmDialog(
            title = "Delete page?",
            text = "\"${page.name}\" and the settings of its ${page.controls.size} controls will be removed " +
                "from this config (on disk after Save).",
            confirmText = "Delete",
            confirmIcon = Icons.Filled.Delete,
            onConfirm = {
                deletingPage = false
                onDeletePage(pageIndex)
                configureFocus.requestFocus()
            },
            onDismiss = { deletingPage = false }
        )
    }
}
