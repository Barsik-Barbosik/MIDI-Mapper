package barsikbarbosik.midisquirrel.ui.screens

import androidx.compose.material.icons.filled.Dashboard
import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.ImportExport
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import barsikbarbosik.midisquirrel.BuildConfig
import barsikbarbosik.midisquirrel.ConfigFiles
import barsikbarbosik.midisquirrel.MidiConfig
import barsikbarbosik.midisquirrel.PageLayout
import barsikbarbosik.midisquirrel.SysexParser
import barsikbarbosik.midisquirrel.ui.LocalNotify
import barsikbarbosik.midisquirrel.ui.ScreenHint
import barsikbarbosik.midisquirrel.ui.controls.ConfirmDialog
import barsikbarbosik.midisquirrel.ui.controls.DialogTextField
import barsikbarbosik.midisquirrel.ui.controls.NumberStepper
import barsikbarbosik.midisquirrel.ui.controls.PickerButton
import barsikbarbosik.midisquirrel.ui.controls.PickerDialog
import barsikbarbosik.midisquirrel.ui.controls.RoundIconButton
import barsikbarbosik.midisquirrel.ui.controls.Section
import barsikbarbosik.midisquirrel.ui.controls.SwitchRow
import barsikbarbosik.midisquirrel.ui.controls.TextInputDialog
import barsikbarbosik.midisquirrel.ui.controls.focusOutline
import barsikbarbosik.midisquirrel.ui.hint
import kotlinx.coroutines.launch

/** Setup: the config (save, load, delete, export/import, startup options) on the left, its pages on the right. */
@Composable
fun SetupScreen(
    midiConfig: MidiConfig,
    unsaved: Boolean,
    onConfigNameChange: (String) -> Unit,
    onSaveConfig: () -> Unit,
    onLoadConfig: (String) -> Unit,
    onDeleteConfig: (String) -> Boolean,
    onExportConfig: suspend (Uri) -> String,
    onImportConfig: suspend (Uri) -> String,
    onExportToUsb: suspend () -> String,
    resendControls: Boolean,
    onResendControlsChange: (Boolean) -> Unit,
    onResendPreludeChange: (String) -> Unit,
    usbConfigFiles: suspend () -> List<java.io.File>,
    onImportFromUsb: suspend (java.io.File) -> String,
    getAvailableConfigs: () -> List<String>,
    onGridSizeChange: (columns: Int, rows: Int) -> Unit,
    onAddPage: () -> Unit,
    onMovePage: (from: Int, to: Int) -> Unit,
    onRenamePage: (Int, String) -> Unit,
    onDeletePage: (Int) -> Unit,
    onOpenPage: (Int) -> Unit
) {
    val notify = LocalNotify.current
    var renaming by remember { mutableStateOf<Int?>(null) }
    var deletingPage by remember { mutableStateOf<Int?>(null) }
    var deletingConfig by remember { mutableStateOf<String?>(null) }
    var transferOpen by remember { mutableStateOf(false) }
    // Export / import through the system file picker (phones; a USB stick shows up there once plugged in).
    val ioScope = rememberCoroutineScope()
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) ioScope.launch { notify(onExportConfig(uri)) }
    }
    // */*: many pickers (and USB sticks) don't know the JSON type and would grey the file out
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) ioScope.launch { notify(onImportConfig(uri)) }
    }
    // USB import: the app's own list (remote friendly), filled when chosen
    var usbFiles by remember { mutableStateOf<List<java.io.File>?>(null) }

    fun launchPicker(start: () -> Unit) = try {
        start()
    } catch (e: ActivityNotFoundException) {
        notify("This device has no file picker (Android's \"Files\" app is missing): use the USB stick instead")
    }

    // a deleted row took the remote focus with it: hand it to "Add page" instead
    val addPageFocus = remember { FocusRequester() }
    var refocusAfterDelete by remember { mutableStateOf(false) }
    LaunchedEffect(midiConfig.pages.size) {
        if (refocusAfterDelete) {
            refocusAfterDelete = false
            addPageFocus.requestFocus()
        }
    }

    ScreenHint("A config holds the control pages and the chosen devices. Save keeps changes after a restart.")

    // one grid for all pages; a size too small for the fullest page is refused
    val resize = { columns: Int, rows: Int ->
        val needed = PageLayout.fullest(midiConfig)
        if (needed > columns * rows) notify("A page has $needed controls: too many for $columns \u00D7 $rows")
        else onGridSizeChange(columns, rows)
    }

    val configCard = @Composable { modifier: Modifier ->
        Section("Configuration", modifier) {
            DialogTextField(
                label = "Config name",
                value = midiConfig.configName,
                onValueChange = onConfigNameChange,
                modifier = Modifier.fillMaxWidth().hint("Saving under a new name keeps the old config file too.")
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onSaveConfig(); notify("Saved \"${midiConfig.configName}\"") },
                    modifier = Modifier.weight(1f).focusOutline().hint("Writes this config, its pages and control settings to the device."),
                    contentPadding = PaddingValues(horizontal = 12.dp)
                ) {
                    Icon(Icons.Filled.Save, contentDescription = null)
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Save", maxLines = 1)
                }
                PickerButton(
                    title = "Load config",
                    buttonText = "Load\u2026",
                    items = { getAvailableConfigs() },
                    onPick = { _, configName -> onLoadConfig(configName); notify("Loaded \"$configName\"") },
                    modifier = Modifier.weight(1f).hint("Switches to another saved config (unsaved changes here are lost)."),
                    icon = Icons.Filled.FolderOpen
                )
                PickerButton(
                    title = "Delete a saved config",
                    buttonText = "Delete\u2026",
                    items = { getAvailableConfigs().filter { it != midiConfig.configName } },
                    onPick = { _, configName -> deletingConfig = configName },
                    modifier = Modifier.weight(1f).hint("Deletes another saved config. The loaded one can't be deleted."),
                    icon = Icons.Filled.Delete
                )
            }
            Text(
                if (unsaved) "\u25CF Unsaved changes" else "\u2713 Saved",
                style = MaterialTheme.typography.bodySmall,
                color = if (unsaved) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
            )
            OutlinedButton(
                onClick = { transferOpen = true },
                modifier = Modifier.fillMaxWidth().focusOutline().hint(
                    "Copy configs to or from a USB stick (works with the remote) or any file (phone file picker)."
                )
            ) {
                Icon(Icons.Filled.ImportExport, contentDescription = null)
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text("Export / import\u2026")
            }
        }
    }

    val startupCard = @Composable { modifier: Modifier ->
        Section("When a device connects", modifier) {
            SwitchRow(
                checked = resendControls,
                onCheckedChange = onResendControlsChange,
                modifier = Modifier.hint(
                    "Control values are kept between restarts. On: every control with a SysEx (except buttons) sends its value to a " +
                        "target when it connects (e.g. after a replug), so the device matches the controls."
                )
            ) {
                Text("Send control values")
            }
            if (resendControls) {
                DialogTextField(
                    label = "SysEx sent before the values (optional)",
                    value = midiConfig.resendPrelude,
                    onValueChange = onResendPreludeChange,
                    modifier = Modifier.fillMaxWidth().hint(
                        "Sent once before the control values, e.g. a Zoom's editor mode: F0 52 00 <id> 50 F7"
                    )
                )
                SysexParser.check(midiConfig.resendPrelude, 0, requireValue = false)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    val version = @Composable {
        Text(
            "MIDI Squirrel ${BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= TWO_PANE_MIN_WIDTH) {
            Row(Modifier.fillMaxSize().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(
                    Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    configCard(Modifier.fillMaxWidth())
                    startupCard(Modifier.fillMaxWidth())
                    version()
                }
                Section("Pages", Modifier.weight(1f).fillMaxHeight()) {
                    GridSizeRow(midiConfig.columns, midiConfig.rows, resize)
                    PagesList(
                        midiConfig, onAddPage, onMovePage, addPageFocus, onOpenPage,
                        onRename = { renaming = it }, onDelete = { deletingPage = it },
                        listModifier = Modifier.weight(1f)
                    )
                }
            }
        } else {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                configCard(Modifier.fillMaxWidth())
                Section("Pages", Modifier.fillMaxWidth()) {
                    GridSizeRow(midiConfig.columns, midiConfig.rows, resize)
                    PagesList(
                        midiConfig, onAddPage, onMovePage, addPageFocus, onOpenPage,
                        onRename = { renaming = it }, onDelete = { deletingPage = it },
                        listModifier = Modifier.heightIn(max = 320.dp)
                    )
                }
                startupCard(Modifier.fillMaxWidth())
                version()
            }
        }
    }

    if (transferOpen) {
        PickerDialog(
            title = "Export / import config",
            names = listOf("Export to USB stick", "Import from USB stick", "Export to file\u2026", "Import from file\u2026"),
            icons = listOf(Icons.Filled.Usb, Icons.Filled.Usb, Icons.Filled.Upload, Icons.Filled.Download),
            onPick = { index ->
                transferOpen = false
                when (index) {
                    0 -> ioScope.launch { notify(onExportToUsb()) }
                    1 -> ioScope.launch {
                        val files = usbConfigFiles()
                        if (files.isEmpty()) notify(
                            "No configs on a USB stick (they go in Android/data/barsikbarbosik.midisquirrel/files on the stick)"
                        )
                        else usbFiles = files
                    }
                    2 -> launchPicker { exportLauncher.launch(ConfigFiles.fileNameFor(midiConfig.configName)) }
                    3 -> launchPicker {
                        importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*"))
                    }
                }
            },
            onDismiss = { transferOpen = false }
        )
    }
    usbFiles?.let { files ->
        PickerDialog(
            title = "Import from USB stick",
            names = files.map { it.name },
            onPick = { index ->
                usbFiles = null
                ioScope.launch { notify(onImportFromUsb(files[index])) }
            },
            onDismiss = { usbFiles = null }
        )
    }
    renaming?.let { index ->
        TextInputDialog(
            title = "Page name",
            initial = midiConfig.pages.getOrNull(index)?.name ?: "",
            onDone = { name ->
                if (name.isNotBlank()) onRenamePage(index, name)
                renaming = null
            },
            onDismiss = { renaming = null }
        )
    }
    deletingPage?.let { index ->
        val page = midiConfig.pages.getOrNull(index)
        ConfirmDialog(
            title = "Delete page?",
            text = "\"${page?.name}\" and the settings of its ${page?.controls?.size ?: 0} controls will be removed " +
                "from this config (on disk after Save).",
            confirmText = "Delete",
            confirmIcon = Icons.Filled.Delete,
            onConfirm = { refocusAfterDelete = true; onDeletePage(index); deletingPage = null },
            onDismiss = { deletingPage = null }
        )
    }
    deletingConfig?.let { name ->
        ConfirmDialog(
            title = "Delete config?",
            text = "The saved config \"$name\" will be deleted. This can't be undone.",
            confirmText = "Delete",
            confirmIcon = Icons.Filled.Delete,
            onConfirm = {
                notify(if (onDeleteConfig(name)) "Deleted \"$name\"" else "Could not delete \"$name\"")
                deletingConfig = null
            },
            onDismiss = { deletingConfig = null }
        )
    }
}

/** Columns and rows of the grid the controls of every page sit in. */
@Composable
private fun GridSizeRow(columns: Int, rows: Int, onChange: (columns: Int, rows: Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        NumberStepper(
            label = "Grid columns",
            value = columns.toString(),
            onValueChange = { v -> v.toIntOrNull()?.let { onChange(it.coerceIn(PageLayout.COLUMNS), rows) } },
            range = PageLayout.COLUMNS,
            modifier = Modifier.weight(1f).hint("Cells across every page. Big grids get small controls, or scroll.")
        )
        NumberStepper(
            label = "Grid rows",
            value = rows.toString(),
            onValueChange = { v -> v.toIntOrNull()?.let { onChange(columns, it.coerceIn(PageLayout.ROWS)) } },
            range = PageLayout.ROWS,
            modifier = Modifier.weight(1f).hint("Cells down every page. More than 3 rows scroll on a TV.")
        )
    }
}

/** Page rows (open, rename, move, delete) in their own scrolling list, "Add page" below it. */
@Composable
private fun ColumnScope.PagesList(
    midiConfig: MidiConfig,
    onAddPage: () -> Unit,
    onMovePage: (from: Int, to: Int) -> Unit,
    addPageFocus: FocusRequester,
    onOpenPage: (Int) -> Unit,
    onRename: (Int) -> Unit,
    onDelete: (Int) -> Unit,
    listModifier: Modifier
) {
    val pages = midiConfig.pages
    LazyColumn(
        modifier = listModifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(vertical = 2.dp)
    ) {
        itemsIndexed(pages) { index, page ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    onClick = { onOpenPage(index) },
                    modifier = Modifier.weight(1f).focusOutline().hint("Opens the page's controls."),
                    contentPadding = PaddingValues(horizontal = 12.dp)
                ) {
                    Icon(Icons.Filled.Dashboard, contentDescription = null)
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text(
                        "${index + 1}. ${page.name}", maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "${page.controls.count { it.cc != null }}/${page.controls.size} mapped",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                RoundIconButton(Icons.Filled.Edit, "Rename", modifier = Modifier.hint("Rename \"${page.name}\".")) {
                    onRename(index)
                }
                RoundIconButton(
                    Icons.Filled.ArrowUpward, "Move up", enabled = index > 0,
                    modifier = Modifier.hint("Move \"${page.name}\" one place up.")
                ) { onMovePage(index, index - 1) }
                RoundIconButton(
                    Icons.Filled.ArrowDownward, "Move down", enabled = index < pages.lastIndex,
                    modifier = Modifier.hint("Move \"${page.name}\" one place down.")
                ) { onMovePage(index, index + 1) }
                RoundIconButton(
                    Icons.Filled.Delete, "Delete", enabled = pages.size > 1,
                    modifier = Modifier.hint(
                        if (pages.size > 1) "Delete \"${page.name}\" (asks first)." else "The last page can't be deleted."
                    )
                ) { onDelete(index) }
            }
        }
    }
    Button(
        onClick = onAddPage,
        modifier = Modifier.focusRequester(addPageFocus).focusOutline().hint("Adds a page with 8 knobs at the end.")
    ) {
        Icon(Icons.Filled.NoteAdd, contentDescription = null)
        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
        Text("Add page")
    }
}
