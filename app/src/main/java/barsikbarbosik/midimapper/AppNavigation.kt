package barsikbarbosik.midimapper

import android.media.midi.MidiDeviceInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import android.os.SystemClock
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.bringIntoViewRequester
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Download
import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.foundation.focusable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import android.content.Context
import android.view.inputmethod.InputMethodManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import barsikbarbosik.midimapper.ui.controls.EditOutlineColor
import barsikbarbosik.midimapper.ui.controls.FocusOutlineColor
import barsikbarbosik.midimapper.ui.controls.RotaryKnob
import barsikbarbosik.midimapper.ui.controls.focusOutline
import barsikbarbosik.midimapper.ui.controls.focusRing
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import barsikbarbosik.midimapper.ui.theme.KnobColors
import barsikbarbosik.midimapper.ui.theme.MidiGreen
import barsikbarbosik.midimapper.ui.theme.MidiOrange
import androidx.compose.material3.Surface
import kotlinx.serialization.Serializable

@Serializable
data class KnobSettings(
    var name: String,
    var minValue: Int,
    var maxValue: Int,
    var sysex: String,
    var offset: Int = 0,
    var cc: Int? = null,
    /** MIDI channel 1..16 the CC must come on, or null for any channel. */
    var channel: Int? = null,
    var color: Long = 0xFF808080, // Gray
    /** true: an incoming CC's 0..127 is scaled onto minValue..maxValue; false: it is clamped to that range. */
    var scale: Boolean = false
)

@Serializable
data class KnobPage(
    var name: String,
    var knobSettings: List<KnobSettings>
)

const val KNOBS_PER_PAGE = 20

fun defaultKnobSettings(index: Int, name: String = "Knob ${index + 1}") = KnobSettings(
    name = name,
    minValue = 0,
    maxValue = 127,
    sysex = "",
    offset = 0,
    cc = null,
    color = Color.Gray.toArgb().toLong()
)

fun defaultKnobPage(pageNumber: Int) = KnobPage(
    name = "User Page $pageNumber",
    knobSettings = List(KNOBS_PER_PAGE) { defaultKnobSettings(it) }
)

@Serializable
data class MidiConfig(
    var configName: String = "Default",
    var selectedSourceDeviceName: String? = null,
    var selectedTargetDeviceName: String? = null,
    var pages: List<KnobPage> = listOf(defaultKnobPage(1)),
    /** Fixed SysEx (no value placeholder) sent once to a connecting target before its knob values, e.g. Zoom editor mode. */
    var resendPrelude: String = ""
)


@Composable
fun AppNavigation(
    modifier: Modifier = Modifier,
    midiViewModel: MidiViewModel,
    navController: NavHostController
) {
    val autoConnect by midiViewModel.autoConnect.collectAsState()
    val devices by midiViewModel.devices.collectAsState()
    val selectedSourceName by midiViewModel.selectedSourceName.collectAsState()
    val selectedTargetName by midiViewModel.selectedTargetName.collectAsState()
    val midiConfig by midiViewModel.midiConfig.collectAsState()
    val learnedCc by midiViewModel.learnedCc.collectAsState()
    val knobValues by midiViewModel.knobValues.collectAsState()
    val bridgeStatus by midiViewModel.bridgeStatus.collectAsState()
    val traffic by midiViewModel.traffic.collectAsState()
    val reverseRouting by midiViewModel.reverseRouting.collectAsState()
    val receivedMidiMessages by midiViewModel.receivedMidiMessages.collectAsState()
    val openAtBoot by midiViewModel.openAtBoot.collectAsState()
    val learningKnob by midiViewModel.learningKnob.collectAsState()
    val panicSent by midiViewModel.panicSent.collectAsState()
    val deviceFilters by midiViewModel.deviceFilters.collectAsState()

    NavHost(navController = navController, startDestination = "main", modifier = modifier) {
        composable("main") {
            MainScreen(
                devices = devices,
                selectedSourceName = selectedSourceName,
                selectedTargetName = selectedTargetName,
                onSelectSource = midiViewModel::selectSource,
                onSelectTarget = midiViewModel::selectTarget,
                bridgeStatus = bridgeStatus,
                traffic = traffic,
                midiConfig = midiConfig,
                onConnect = midiViewModel::connect,
                onDisconnect = { midiViewModel.disconnect() },
                onPanic = { midiViewModel.panic() },
                panicSent = panicSent,
                reverseRouting = reverseRouting,
                onReverseRoutingChange = midiViewModel::setReverseRouting,
                autoConnect = autoConnect,
                onAutoConnectChange = midiViewModel::setAutoConnect,
                openAtBoot = openAtBoot,
                onOpenAtBootChange = midiViewModel::setOpenAtBoot,
                navController = navController,
                receivedMidiMessages = receivedMidiMessages
            )
        }
        composable("devices") {
            DevicesScreen(
                devices = devices,
                filters = deviceFilters,
                onFilterChange = midiViewModel::setDeviceFilter
            )
        }
        composable("setup") {
            val savedConfig by midiViewModel.savedConfig.collectAsState()
            SetupScreen(
                midiConfig = midiConfig,
                unsaved = savedConfig?.let { it.configName != midiConfig.configName || it.pages != midiConfig.pages || it.resendPrelude != midiConfig.resendPrelude } ?: true,
                onConfigNameChange = { midiViewModel.updateConfigName(it) },
                onSaveConfig = { midiViewModel.saveMidiConfig() },
                onLoadConfig = { midiViewModel.loadMidiConfig(midiViewModel.configFileName(it)) },
                onDeleteConfig = { midiViewModel.deleteConfig(it) },
                onExportConfig = { midiViewModel.exportConfig(it) },
                onImportConfig = { midiViewModel.importConfig(it) },
                onExportToUsb = { midiViewModel.exportToUsb() },
                resendKnobs = midiViewModel.resendKnobs.collectAsState().value,
                onResendKnobsChange = { midiViewModel.setResendKnobs(it) },
                onResendPreludeChange = { midiViewModel.updateResendPrelude(it) },
                usbConfigFiles = { midiViewModel.usbConfigFiles() },
                onImportFromUsb = { midiViewModel.importFromUsb(it) },
                getAvailableConfigs = { midiViewModel.getAvailableConfigs() },
                onAddPage = { midiViewModel.addPage() },
                onMovePage = { from, to -> midiViewModel.movePage(from, to) },
                onRenamePage = { index, name -> midiViewModel.renamePage(index, name) },
                onDeletePage = { midiViewModel.deletePage(it) },
                navController = navController
            )
        }
        composable(
            "page/{pageIndex}",
            arguments = listOf(navArgument("pageIndex") { type = NavType.IntType })
        ) { backStackEntry ->
            val pageIndex = backStackEntry.arguments?.getInt("pageIndex")
            if (pageIndex != null) {
                val page = midiConfig.pages.getOrNull(pageIndex)
                if (page != null) {
                    val knobsBefore =
                        midiConfig.pages.take(pageIndex).sumOf { it.knobSettings.size }
                    val pageKnobValues = knobValues.drop(knobsBefore).take(page.knobSettings.size)
                    KnobsScreen(
                        pageIndex = pageIndex,
                        knobValues = pageKnobValues,
                        knobSettings = page.knobSettings,
                        onKnobValueChange = { index, value ->
                            val globalKnobIndex = knobsBefore + index
                            midiViewModel.onKnobValueChange(
                                globalKnobIndex,
                                value
                            )
                        },
                        learningIndex = learningKnob?.takeIf { it.first == pageIndex }?.second,
                        bridgeActive = bridgeStatus.active,
                        onStartLearning = { midiViewModel.startLearning(pageIndex, it) },
                        onCancelLearning = { midiViewModel.cancelLearning() },
                        navController = navController
                    )
                }
            }
        }
        composable(
            "page/{pageIndex}/knob-settings/{knobIndex}",
            arguments = listOf(
                navArgument("pageIndex") { type = NavType.IntType },
                navArgument("knobIndex") { type = NavType.IntType }
            )
        ) { backStackEntry ->
            val pageIndex = backStackEntry.arguments?.getInt("pageIndex")
            val knobIndex = backStackEntry.arguments?.getInt("knobIndex")
            if (pageIndex != null && knobIndex != null) {
                KnobSettingsScreen(
                    navController = navController,
                    knobIndex = knobIndex,
                    knobSetting = midiConfig.pages.getOrNull(pageIndex)?.knobSettings?.getOrElse(
                        knobIndex
                    ) {
                        defaultKnobSettings(0, name = "")
                    } ?: defaultKnobSettings(0, name = ""),
                    onSave = { newSettings ->
                        midiViewModel.updateKnobSetting(pageIndex, knobIndex, newSettings)
                    },
                    onStartLearning = { midiViewModel.startLearning(pageIndex, it) },
                    learnedCc = learnedCc
                )
            }
        }
    }
}

/**
 * Remote/D-pad friendly replacement for dropdown menus: a button that opens a dialog with a list of
 * focusable rows (OK/Enter picks, Back cancels). Material's ExposedDropdownMenu can't be driven by a remote.
 */
@Composable
fun PickerButton(
    title: String,
    buttonText: String,
    items: () -> List<String>,
    onPick: (index: Int, name: String) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = modifier.focusOutline(), enabled = enabled) {
        if (icon != null) {
            Icon(icon, contentDescription = null)
            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
        }
        Text(buttonText)
    }
    if (open) {
        PickerDialog(
            title = title,
            names = items(),
            onPick = { index -> open = false; onPick(index, items().getOrElse(index) { "" }) },
            onDismiss = { open = false }
        )
    }
}

/** The list dialog of [PickerButton]: focusable rows, the first one focused; Back or Cancel closes it. */
@Composable
fun PickerDialog(title: String, names: List<String>, onPick: (index: Int) -> Unit, onDismiss: () -> Unit) {
    run {
        val firstFocus = remember { FocusRequester() }
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(title) },
            text = {
                if (names.isEmpty()) {
                    Text("Nothing to choose from")
                } else {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(8.dp)) {
                        names.forEachIndexed { index, name ->
                            TextButton(
                                onClick = { onPick(index) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusOutline()
                                    .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier)
                            ) {
                                Text(name)
                            }
                        }
                    }
                    LaunchedEffect(Unit) { firstFocus.requestFocus() }
                }
            },
            confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.focusOutline()) { Text("Cancel") } }
        )
    }
}

/** A label + switch row that is one focus target: OK toggles it, and the focus ring wraps the whole row. */
@Composable
fun SwitchRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    label: @Composable ColumnScope.() -> Unit
) {
    val shape = MaterialTheme.shapes.medium
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .focusOutline(shape)
            .clip(shape)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), content = label)
        Switch(checked = checked, onCheckedChange = null)
    }
}

/**
 * Remote/D-pad friendly text field: shows the label and current value as a button; OK opens a dialog with
 * the real text field and keyboard. A TextField placed directly in a screen grabs D-pad focus and won't let go.
 */
@Composable
fun DialogTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    numeric: Boolean = false
) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(
        onClick = { open = true },
        modifier = modifier.focusOutline(MaterialTheme.shapes.small),
        shape = MaterialTheme.shapes.small,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Column(Modifier.fillMaxWidth()) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Text(
                value.ifEmpty { "—" },
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2
            )
        }
    }
    if (open) {
        TextInputDialog(
            title = label,
            initial = value,
            numeric = numeric,
            onDone = { onValueChange(it); open = false },
            onDismiss = { open = false }
        )
    }
}

/** A dialog with one text field that raises the soft keyboard (also with a TV remote); OK gives the text. */
@Composable
fun TextInputDialog(
    title: String,
    initial: String,
    onDone: (String) -> Unit,
    onDismiss: () -> Unit,
    numeric: Boolean = false
) {
    run {
        var draft by remember { mutableStateOf(TextFieldValue(initial, TextRange(initial.length))) }
        val fieldFocus = remember { FocusRequester() }
        val apply = { onDone(draft.text) }
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(title) },
            text = {
                // Read inside the dialog: it is its own window with its own view, focus and keyboard.
                val keyboard = LocalSoftwareKeyboardController.current
                val focusManager = LocalFocusManager.current
                val view = LocalView.current
                // Compose's controller alone doesn't raise the keyboard in a dialog on this TV ROM; ask the IMM too.
                val showKeyboard = {
                    keyboard?.show()
                    (view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                        .showSoftInput(view, 0)
                    Unit
                }
                TextField(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { apply() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(fieldFocus)
                        // A single-line field would swallow up/down; let the remote leave it to reach OK/Cancel.
                        .onPreviewKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (e.key) {
                                Key.DirectionDown -> { keyboard?.hide(); focusManager.moveFocus(FocusDirection.Down) }
                                Key.DirectionUp -> focusManager.moveFocus(FocusDirection.Up)
                                Key.DirectionCenter -> { showKeyboard(); true }
                                else -> false
                            }
                        }
                )
                LaunchedEffect(Unit) {
                    fieldFocus.requestFocus()
                    delay(300) // the dialog window must be focused before the keyboard can attach
                    showKeyboard()
                }
            },
            confirmButton = { TextButton(onClick = apply, modifier = Modifier.focusOutline()) { Text("OK") } },
            dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.focusOutline()) { Text("Cancel") } }
        )
    }
}

/** Yes/no dialog for something that can't be undone; Cancel has the focus, so a stray OK changes nothing. */
@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val cancelFocus = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.focusOutline()) {
                Text(confirmText, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.focusOutline().focusRequester(cancelFocus)) { Text("Cancel") }
            // requested from inside the dialog's window: from the screen behind it the request finds nothing
            LaunchedEffect(Unit) { cancelFocus.requestFocus() }
        }
    )
}

/**
 * Number field for the remote: [−] value [+]. OK on −/+ steps by 1, holding OK keeps stepping (faster after a
 * while); OK on the value opens the keyboard dialog. With [allowEmpty], stepping below the range clears the value.
 */
@Composable
fun NumberStepper(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    range: IntRange,
    modifier: Modifier = Modifier,
    numericKeyboard: Boolean = true,
    allowEmpty: Boolean = false
) {
    val current by rememberUpdatedState(value)
    fun step(delta: Int) {
        val n = current.trim().toIntOrNull()
        val next = when {
            n == null -> if (delta > 0) range.first else null
            allowEmpty && n + delta < range.first -> null
            else -> (n + delta).coerceIn(range)
        }
        onValueChange(next?.toString() ?: "")
    }
    @Composable
    fun StepButton(delta: Int) {
        OutlinedIconButton(
            onClick = { step(delta) },
            modifier = Modifier
                .size(40.dp)
                .focusOutline(CircleShape)
                // a held OK repeats key-down events: keep stepping, by 5 after a short while
                .onPreviewKeyEvent { e ->
                    val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                    val repeat = e.nativeKeyEvent.repeatCount
                    if (ok && e.type == KeyEventType.KeyDown && repeat > 0) {
                        step(if (repeat > 8) delta * 5 else delta)
                        true
                    } else false
                }
        ) {
            Icon(if (delta < 0) Icons.Filled.Remove else Icons.Filled.Add, if (delta < 0) "Decrease" else "Increase")
        }
    }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        StepButton(-1)
        DialogTextField(
            label = label,
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.weight(1f),
            numeric = numericKeyboard
        )
        StepButton(1)
    }
}

/** Big, glanceable bridge status: coloured dot + headline, detail/error line, traffic LEDs. */
@Composable
fun StatusCard(status: BridgeStatus, traffic: MidiTraffic, reverseRouting: Boolean) {
    val dotColor = when {
        status.problem -> MaterialTheme.colorScheme.error
        status.state == BridgeState.CONNECTED -> MidiGreen
        status.state == BridgeState.IDLE -> MaterialTheme.colorScheme.outline
        else -> MidiOrange // waiting / connecting
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(16.dp).background(dotColor, CircleShape))
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(status.headline, style = MaterialTheme.typography.titleLarge, maxLines = 1)
                if (status.detail != null) {
                    Text(
                        status.detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (status.problem) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (status.state == BridgeState.CONNECTED) {
                ActivityLed("S\u2192T", traffic.forward)
                if (reverseRouting) {
                    Spacer(Modifier.size(12.dp))
                    ActivityLed("T\u2192S", traffic.reverse)
                }
            }
        }
    }
}

/** Short device label for the UI: per-plug counter and the generic " MIDI 1.0" suffix dropped; null = any. */
fun pickLabel(name: String?): String =
    name?.replace(Regex("#\\d+"), "")?.removeSuffix(" MIDI 1.0")?.trim() ?: MidiViewModel.ANY_DEVICE

/**
 * Shown under the Auto-connect switch while it is on: what is saved for headless use, plus the boot caveat.
 * Hidden while auto-connect is off, so phone users never see it.
 */
@Composable
fun HeadlessInfo(configName: String, savedSource: String?, savedTarget: String?) {
    val fg = MaterialTheme.colorScheme.onSecondaryContainer
    val what = if (savedSource == null && savedTarget == null) "Hub: all connected devices"
    else "${pickLabel(savedSource)} \u2192 ${pickLabel(savedTarget)}"
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = fg)
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Ready: $what", style = MaterialTheme.typography.titleSmall, color = fg)
                Text(
                    "Saved in \"$configName\". Starts at boot and whenever devices are plugged in, no screen " +
                        "needed, and comes back by itself after an app update. After a force stop, open the app " +
                        "once: until then Android won't start it at boot.",
                    style = MaterialTheme.typography.bodySmall, color = fg
                )
            }
        }
    }
}

/**
 * "Open the app after boot" (for a TV box with a screen). Needs "Display over other apps": switching it on
 * without that permission opens the Android setting; the row says so until it is granted.
 */
@Composable
fun OpenAtBootRow(openAtBoot: Boolean, onChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    // re-checked whenever the screen resumes, e.g. coming back from the Android setting
    var allowed by remember { mutableStateOf(canOpenFromBackground(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) allowed = canOpenFromBackground(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    SwitchRow(
        checked = openAtBoot,
        onCheckedChange = { on ->
            onChange(on)
            if (on && !allowed) {
                try {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (e: Exception) {
                    e.printStackTrace() // some TV ROMs have no such settings screen: grant it with adb instead
                }
            }
        }
    ) {
        Text("Open the app after boot")
        Text(
            if (openAtBoot && !allowed) {
                "Needs the \"Display over other apps\" permission for MIDI Mapper (Android settings \u2192 Apps)."
            } else {
                "Shows this screen when the device starts, e.g. on a TV box. The bridge runs either way."
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (openAtBoot && !allowed) MaterialTheme.colorScheme.error else Color.Unspecified
        )
    }
}

/** A small LED that flashes whenever [count] changes (a MIDI message passed), with the running count. */
@Composable
fun ActivityLed(label: String, count: Long) {
    var lit by remember { mutableStateOf(false) }
    LaunchedEffect(count) {
        if (count == 0L) return@LaunchedEffect
        lit = true
        delay(120)
        lit = false
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(14.dp)
                .background(if (lit) MidiGreen else MaterialTheme.colorScheme.outlineVariant, CircleShape)
        )
        Text("$label $count", style = MaterialTheme.typography.labelSmall)
    }
}

/** Home: the MIDI bridge only (devices, connect, routing options). Configs, pages and knobs live on [SetupScreen]. */
@Composable
fun MainScreen(
    devices: List<MidiDeviceInfo>,
    selectedSourceName: String?,
    selectedTargetName: String?,
    onSelectSource: (String?) -> Unit,
    onSelectTarget: (String?) -> Unit,
    bridgeStatus: BridgeStatus,
    traffic: MidiTraffic,
    midiConfig: MidiConfig,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onPanic: () -> Unit,
    panicSent: Pair<Long, Int>?,
    reverseRouting: Boolean,
    onReverseRoutingChange: (Boolean) -> Unit,
    autoConnect: Boolean,
    onAutoConnectChange: (Boolean) -> Unit,
    openAtBoot: Boolean,
    onOpenAtBootChange: (Boolean) -> Unit,
    navController: NavController,
    receivedMidiMessages: List<String>
) {
    // a bridge session is running (maybe still waiting for devices): picks are locked, the button disconnects
    val isConnected = bridgeStatus.active
    val deviceNames = devices.map { it.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: "MIDI device ${it.id}" }
    // first entry = null = any connected device
    val pickItems = { listOf(MidiViewModel.ANY_DEVICE) + deviceNames.map { pickLabel(it) } }
    fun pickName(index: Int): String? = if (index == 0) null else deviceNames.getOrNull(index - 1)
    // a saved device that isn't plugged in stays picked: say so
    fun pickText(name: String?): String {
        val present = name == null || deviceNames.any { pickLabel(it) == pickLabel(name) }
        return pickLabel(name) + if (present) "" else " (not connected)"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        StatusCard(bridgeStatus, traffic, reverseRouting)

        PickerButton(
            title = "Select source",
            buttonText = "Source: " + pickText(selectedSourceName),
            items = pickItems,
            onPick = { index, _ -> onSelectSource(pickName(index)) },
            modifier = Modifier.fillMaxWidth(),
            enabled = !isConnected
        )

        PickerButton(
            title = "Select target",
            buttonText = "Target: " + pickText(selectedTargetName),
            items = pickItems,
            onPick = { index, _ -> onSelectTarget(pickName(index)) },
            modifier = Modifier.fillMaxWidth(),
            enabled = !isConnected
        )

        // One button that switches between Connect and Disconnect: two separate buttons would drop the remote's
        // focus (to the top bar) every time the state flips.
        // Panic sits next to it while the bridge runs (the Row is always there, so the remote focus stays put).
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = {
                    if (isConnected) onDisconnect() else onConnect()
                },
                modifier = Modifier.weight(1f).focusOutline(),
                colors = if (isConnected) ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ) else ButtonDefaults.buttonColors()
            ) {
                Icon(if (isConnected) Icons.Filled.LinkOff else Icons.Filled.Link, contentDescription = null)
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text(if (isConnected) "Disconnect" else "Connect")
            }
            if (isConnected) {
                // confirmation on the button itself for 2 s: on a TV there is no other feedback
                var confirm by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(panicSent) {
                    val sent = panicSent ?: return@LaunchedEffect
                    if (SystemClock.uptimeMillis() - sent.first > 2000) return@LaunchedEffect // old press
                    confirm = "Sent to ${sent.second} device${if (sent.second == 1) "" else "s"} \u2713"
                    delay(2000)
                    confirm = null
                }
                OutlinedButton(onClick = onPanic, modifier = Modifier.focusOutline()) {
                    Icon(Icons.Filled.VolumeOff, contentDescription = null)
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text(confirm ?: "Panic: all notes off")
                }
            }
        }

        SwitchRow(checked = reverseRouting, onCheckedChange = onReverseRoutingChange) {
            Text("Reverse routing (target \u2192 source)")
        }

        SwitchRow(checked = autoConnect, onCheckedChange = onAutoConnectChange) {
            Text("Auto-connect (headless)")
            Text(
                "Remembers the selected devices, reconnects them on plug-in and starts at boot as a background service.",
                style = MaterialTheme.typography.bodySmall
            )
        }

        if (autoConnect) {
            OpenAtBootRow(openAtBoot, onOpenAtBootChange)
            HeadlessInfo(midiConfig.configName, midiConfig.selectedSourceDeviceName, midiConfig.selectedTargetDeviceName)
        }

        OutlinedButton(
            onClick = { navController.navigate("devices") },
            modifier = Modifier.fillMaxWidth().focusOutline()
        ) {
            Icon(Icons.Filled.FilterAlt, contentDescription = null)
            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
            Text("Devices & filters")
        }

        Button(
            onClick = { navController.navigate("setup") },
            modifier = Modifier.fillMaxWidth().focusOutline()
        ) {
            Icon(Icons.Filled.Tune, contentDescription = null)
            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
            Text("Setup: configs, pages & knobs")
        }

        if (isConnected) {
            // Plain text, not a TextField: a read-only TextField still takes D-pad focus.
            Column(
                Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.small)
                    .padding(12.dp)
            ) {
                Text("Received MIDI Messages", style = MaterialTheme.typography.labelSmall)
                Text(
                    receivedMidiMessages.joinToString("\n").ifEmpty { "—" },
                    style = MaterialTheme.typography.bodySmall,
                    minLines = 5,
                    maxLines = 5
                )
            }
        }
    }
}

/** Advanced options: config save/load, knob pages. */
/**
 * Per-device filters: whether a device sends into / receives from the bridge, and which kinds of messages it
 * may send. Lists the connected devices plus any device that has a filter saved (so it can be reset unplugged).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DevicesScreen(
    devices: List<MidiDeviceInfo>,
    filters: Map<String, DeviceFilter>,
    onFilterChange: (String, DeviceFilter) -> Unit
) {
    val connected = devices.map {
        it.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: "MIDI device ${it.id}"
    }.distinctBy { pickLabel(it) }
    val offline = filters.keys.filter { key -> connected.none { pickLabel(it) == pickLabel(key) } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "Filters apply to every bridge mode and are kept for the device, whatever config is loaded. " +
                "Panic and the automatic note-offs still reach every device.",
            style = MaterialTheme.typography.bodySmall
        )
        if (connected.isEmpty() && offline.isEmpty()) {
            Text("No MIDI devices connected.", style = MaterialTheme.typography.bodyLarge)
        }
        (connected.map { it to true } + offline.map { it to false }).forEach { (name, isConnected) ->
            val f = filters.entries.firstOrNull { pickLabel(it.key) == pickLabel(name) }?.value ?: DeviceFilter()
            val set = { nf: DeviceFilter -> onFilterChange(name, nf) }
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        pickLabel(name) + if (isConnected) "" else " (not connected)",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(f.summary(), style = MaterialTheme.typography.bodySmall)
                    SwitchRow(checked = f.send, onCheckedChange = { set(f.copy(send = it)) }) {
                        Text("Sends into the bridge")
                    }
                    if (f.send) {
                        Text("Messages it may send:", style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(start = 12.dp))
                        FlowRow(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            @Composable
                            fun Type(label: String, on: Boolean, change: (Boolean) -> DeviceFilter) = FilterChip(
                                selected = on,
                                onClick = { set(change(!on)) },
                                label = { Text(label) },
                                leadingIcon = if (on) {
                                    { Icon(Icons.Filled.Done, null, Modifier.size(FilterChipDefaults.IconSize)) }
                                } else null,
                                modifier = Modifier.focusOutline(FilterChipDefaults.shape)
                            )
                            Type("Notes", f.notes) { f.copy(notes = it) }
                            Type("CC", f.cc) { f.copy(cc = it) }
                            Type("Program change", f.program) { f.copy(program = it) }
                            Type("Pitch bend & aftertouch", f.pitch) { f.copy(pitch = it) }
                            Type("Clock & sync", f.clock) { f.copy(clock = it) }
                            Type("SysEx", f.sysex) { f.copy(sysex = it) }
                        }
                    }
                    SwitchRow(checked = f.receive, onCheckedChange = { set(f.copy(receive = it)) }) {
                        Text("Receives from the bridge")
                    }
                    if (!f.isDefault) {
                        TextButton(
                            onClick = { set(DeviceFilter()) },
                            modifier = Modifier.focusOutline()
                        ) { Text("Reset: let everything pass") }
                    }
                }
            }
        }
    }
}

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
    resendKnobs: Boolean,
    onResendKnobsChange: (Boolean) -> Unit,
    onResendPreludeChange: (String) -> Unit,
    usbConfigFiles: suspend () -> List<java.io.File>,
    onImportFromUsb: suspend (java.io.File) -> String,
    getAvailableConfigs: () -> List<String>,
    onAddPage: () -> Unit,
    onMovePage: (from: Int, to: Int) -> Unit,
    onRenamePage: (Int, String) -> Unit,
    onDeletePage: (Int) -> Unit,
    navController: NavController
) {
    var renaming by remember { mutableStateOf<Int?>(null) }
    var deletingPage by remember { mutableStateOf<Int?>(null) }
    var deletingConfig by remember { mutableStateOf<String?>(null) }
    var configMessage by remember { mutableStateOf<String?>(null) }
    // Export / import through the system file picker: a USB stick shows up there once plugged in.
    val ioScope = rememberCoroutineScope()
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) ioScope.launch { configMessage = onExportConfig(uri) }
    }
    // */*: many pickers (and USB sticks) don't know the JSON type and would grey the file out
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) ioScope.launch { configMessage = onImportConfig(uri) }
    }
    // USB import: the app's own list (remote friendly), filled when the button is pressed
    var usbFiles by remember { mutableStateOf<List<java.io.File>?>(null) }

    fun launchPicker(start: () -> Unit) = try {
        start()
    } catch (e: ActivityNotFoundException) {
        configMessage = "This device has no file picker (Android's \"Files\" / DocumentsUI app is missing)"
    }

    // a deleted row took the remote focus with it: hand it to "Add page" instead of the top bar
    val addPageFocus = remember { FocusRequester() }
    var refocusAfterDelete by remember { mutableStateOf(false) }
    LaunchedEffect(midiConfig.pages.size) {
        if (refocusAfterDelete) {
            refocusAfterDelete = false
            addPageFocus.requestFocus()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Configuration", style = MaterialTheme.typography.titleMedium)

        DialogTextField(
            label = "Config Name",
            value = midiConfig.configName,
            onValueChange = onConfigNameChange,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Button(onClick = onSaveConfig, modifier = Modifier.weight(1f).focusOutline()) {
                Icon(Icons.Filled.Save, contentDescription = null)
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text("Save config")
            }
            PickerButton(
                title = "Load config",
                buttonText = "Load config",
                items = { getAvailableConfigs() },
                onPick = { _, configName -> onLoadConfig(configName) },
                modifier = Modifier.weight(1f),
                icon = Icons.Filled.FolderOpen
            )
            PickerButton(
                title = "Delete a saved config",
                buttonText = "Delete config",
                items = { getAvailableConfigs().filter { it != midiConfig.configName } },
                onPick = { _, configName -> deletingConfig = configName },
                modifier = Modifier.weight(1f),
                icon = Icons.Filled.Delete
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            OutlinedButton(
                onClick = { launchPicker { exportLauncher.launch(ConfigFiles.fileNameFor(midiConfig.configName)) } },
                modifier = Modifier.weight(1f).focusOutline()
            ) {
                Icon(Icons.Filled.Upload, contentDescription = null)
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text("Export to file…")
            }
            OutlinedButton(
                onClick = { launchPicker { importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*")) } },
                modifier = Modifier.weight(1f).focusOutline()
            ) {
                Icon(Icons.Filled.Download, contentDescription = null)
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text("Import from file…")
            }
        }
        // The system file picker above can't be used with a TV remote: these go straight to a USB stick.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            OutlinedButton(
                onClick = { ioScope.launch { configMessage = onExportToUsb() } },
                modifier = Modifier.weight(1f).focusOutline()
            ) {
                Icon(Icons.Filled.Usb, contentDescription = null)
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text("Export to USB stick")
            }
            OutlinedButton(
                onClick = {
                    ioScope.launch {
                        val files = usbConfigFiles()
                        if (files.isEmpty()) configMessage = "No config files on a USB stick (they go in Android/data/" +
                            "barsikbarbosik.midimapper/files on the stick)"
                        else usbFiles = files
                    }
                },
                modifier = Modifier.weight(1f).focusOutline()
            ) {
                Icon(Icons.Filled.Usb, contentDescription = null)
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text("Import from USB stick")
            }
        }
        Text(
            configMessage ?: if (unsaved) {
                "Unsaved changes: Save config keeps them after a restart. Saving under a new name keeps the old file too."
            } else {
                "Saved. The loaded config can't be deleted: load another one first."
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (unsaved && configMessage == null) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant
        )

        HorizontalDivider()

        Text("Pages", style = MaterialTheme.typography.titleMedium)

        SwitchRow(checked = resendKnobs, onCheckedChange = onResendKnobsChange) {
            Text("Send knob values when a device connects")
            Text(
                "Knob positions are kept between restarts. On: every knob with a SysEx sends its value to a " +
                    "target when it connects (e.g. after a replug), so the device matches the knobs.",
                style = MaterialTheme.typography.bodySmall
            )
        }

        if (resendKnobs) {
            DialogTextField(
                label = "SysEx sent first (optional)",
                value = midiConfig.resendPrelude,
                onValueChange = onResendPreludeChange,
                modifier = Modifier.fillMaxWidth()
            )
            val preludeProblem = SysexParser.check(midiConfig.resendPrelude, 0, requireValue = false)
            Text(
                preludeProblem ?: "Sent once to a connecting device before the knob values, e.g. a Zoom's editor mode: F0 52 00 <id> 50 F7",
                style = MaterialTheme.typography.bodySmall,
                color = if (preludeProblem != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        val pages = midiConfig.pages
        pages.forEachIndexed { index, page ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { navController.navigate("page/$index") },
                    modifier = Modifier.weight(1f).focusOutline()
                ) {
                    Text("${index + 1}. ${page.name}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                PageActionButton(Icons.Filled.Edit, "Rename") { renaming = index }
                PageActionButton(Icons.Filled.ArrowUpward, "Move up", enabled = index > 0) {
                    onMovePage(index, index - 1)
                }
                PageActionButton(Icons.Filled.ArrowDownward, "Move down", enabled = index < pages.lastIndex) {
                    onMovePage(index, index + 1)
                }
                PageActionButton(Icons.Filled.Delete, "Delete", enabled = pages.size > 1) { deletingPage = index }
            }
        }

        Button(onClick = onAddPage, modifier = Modifier.focusRequester(addPageFocus).focusOutline()) {
            Icon(Icons.Filled.NoteAdd, contentDescription = null)
            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
            Text("Add New User Page")
        }

        HorizontalDivider()
        Text(
            "MIDI-Mapper ${BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    usbFiles?.let { files ->
        PickerDialog(
            title = "Import from USB stick",
            names = files.map { it.name },
            onPick = { index ->
                usbFiles = null
                ioScope.launch { configMessage = onImportFromUsb(files[index]) }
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
            text = "\"${page?.name}\" and the settings of its ${page?.knobSettings?.size ?: 0} knobs will be removed " +
                "from this config (on disk after Save config).",
            confirmText = "Delete",
            onConfirm = { refocusAfterDelete = true; onDeletePage(index); deletingPage = null },
            onDismiss = { deletingPage = null }
        )
    }
    deletingConfig?.let { name ->
        ConfirmDialog(
            title = "Delete config?",
            text = "The saved config \"$name\" will be deleted. This can't be undone.",
            confirmText = "Delete",
            onConfirm = {
                configMessage = if (onDeleteConfig(name)) "Deleted \"$name\"." else "Could not delete \"$name\"."
                deletingConfig = null
            },
            onDismiss = { deletingConfig = null }
        )
    }
    // a delete confirmation shouldn't stay on screen forever
    LaunchedEffect(configMessage) { if (configMessage != null) { delay(6000); configMessage = null } }
}

/** A round icon button for the page rows (rename, move, delete), with the remote focus ring. */
@Composable
private fun PageActionButton(icon: ImageVector, description: String, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedIconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.focusOutline(CircleShape)
    ) {
        Icon(icon, contentDescription = description)
    }
}

@OptIn(ExperimentalFoundationApi::class) // BringIntoViewRequester
@Composable
fun KnobsScreen(
    pageIndex: Int,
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

    // Grid and bottom bar stacked, not overlaid: a knob hidden under the bar can't be scrolled into view,
    // and the remote's DOWN from the last row would find nothing below it.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(vertical = 10.dp), // room for the focus ring
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(knobSettings.size) { index ->
                val setting = knobSettings[index]
                // scroll the whole tile (knob + name + mapping) into view when the knob gets focus, not just the knob
                val tileInView = remember { BringIntoViewRequester() }
                Column(
                    modifier = Modifier.bringIntoViewRequester(tileInView),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Remote control: focus a knob with the arrows, OK = start/stop editing (arrows then turn it,
                    // hold for bigger steps); in Configure mode OK opens the knob settings.
                    var focused by remember { mutableStateOf(false) }
                    var editing by remember { mutableStateOf(false) }
                    var longPressed by remember { mutableStateOf(false) } // OK held: don't also open the settings
                    val learning = learningIndex == index
                    val currentValue = knobValues.getOrElse(index) { 0 }
                    val focusRequester = remember { FocusRequester() }
                    LaunchedEffect(Unit) { if (index == lastOpened) focusRequester.requestFocus() }
                    fun openSettings() {
                        lastOpened = index
                        navController.navigate("page/$pageIndex/knob-settings/$index")
                    }
                    fun toggleLearning() = if (learning) onCancelLearning() else onStartLearning(index)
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
                                            if (learning) onCancelLearning() else openSettings()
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
                                fun turn(delta: Int) = onKnobValueChange(
                                    index,
                                    (currentValue + delta * step).coerceIn(minOf(setting.minValue, setting.maxValue), maxOf(setting.minValue, setting.maxValue))
                                )
                                when (e.key) {
                                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                        if (e.nativeKeyEvent.repeatCount == 0) editing = !editing
                                        true
                                    }
                                    Key.DirectionLeft, Key.DirectionDown ->
                                        if (editing) { turn(-1); true } else false
                                    Key.DirectionRight, Key.DirectionUp ->
                                        if (editing) { turn(1); true } else false
                                    Key.Back, Key.Escape ->
                                        if (editing) { editing = false; true } else false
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
                                        onTap = { if (learning) onCancelLearning() else openSettings() },
                                        onLongPress = { toggleLearning() }
                                    )
                                }
                            }
                    ) {
                        val circleColor = Color(setting.color)
                        val colorIndex = KnobColors.palette1.indexOf(circleColor)
                        val arcColor = if (colorIndex != -1) {
                            KnobColors.palette2.getOrElse(colorIndex) { circleColor }
                        } else {
                            circleColor
                        }

                        RotaryKnob(
                            value = knobValues.getOrElse(index) { 0 },
                            onValueChange = { newValue -> onKnobValueChange(index, newValue) },
                            modifier = Modifier.size(80.dp),
                            min = setting.minValue,
                            max = setting.maxValue,
                            offset = setting.offset,
                            circleColor = circleColor,
                            arcColor = arcColor
                        )
                    }
                    Text(setting.name, style = MaterialTheme.typography.bodySmall)
                    if (isConfigurable) {
                        // what this knob listens to and what it sends, at a glance
                        Text(
                            text = when {
                                learning && !bridgeActive -> "Connect first\u2026"
                                learning -> "Move a control\u2026"
                                setting.cc == null -> "no CC"
                                setting.sysex.isNotBlank() -> "CC ${setting.cc}${setting.channel?.let { " \u00B7 ch $it" } ?: ""} \u2192 SysEx"
                                else -> "CC ${setting.cc}${setting.channel?.let { " \u00B7 ch $it" } ?: ""} \u2192 thru"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = when {
                                learning -> MidiOrange
                                setting.cc == null -> MaterialTheme.colorScheme.outline
                                else -> MaterialTheme.colorScheme.primary
                            }
                        )
                    }
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (isConfigurable) "OK on a knob: its settings \u00B7 hold OK: learn its CC from a controller \u00B7 CH+/CH\u2212: page"
                else "OK on a knob: start/stop editing \u00B7 arrows: turn it (hold = faster) \u00B7 CH+/CH\u2212: page",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
            Button(
                onClick = { isConfigurable = !isConfigurable },
                modifier = Modifier.fillMaxWidth().focusOutline(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isConfigurable) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            ) {
                if (isConfigurable) {
                    Icon(Icons.Filled.Done, "Done")
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Done")
                } else {
                    Icon(Icons.Filled.Tune, "Configure")
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Configure")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KnobSettingsScreen(
    navController: NavController,
    knobIndex: Int,
    knobSetting: KnobSettings,
    onSave: (KnobSettings) -> Unit,
    onStartLearning: (Int) -> Unit,
    learnedCc: Pair<Int, Int>?
) {
    var knobName by remember { mutableStateOf(knobSetting.name) }
    var minValue by remember { mutableStateOf(knobSetting.minValue.toString()) }
    var maxValue by remember { mutableStateOf(knobSetting.maxValue.toString()) }
    var offset by remember { mutableStateOf(knobSetting.offset.toString()) }
    var sysex by remember { mutableStateOf(knobSetting.sysex) }
    var cc by remember { mutableStateOf(knobSetting.cc?.toString() ?: "") }
    var selectedColor by remember { mutableStateOf(Color(knobSetting.color)) }
    var scale by remember { mutableStateOf(knobSetting.scale) }
    var channel by remember { mutableStateOf(knobSetting.channel?.toString() ?: "") }

    LaunchedEffect(learnedCc) {
        if (learnedCc != null) {
            cc = learnedCc.first.toString()
            channel = learnedCc.second.toString()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Configure Knob ${knobIndex + 1}", style = MaterialTheme.typography.titleMedium)

        // General Settings
        DialogTextField(
            label = "Knob Name",
            value = knobName,
            onValueChange = { knobName = it },
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            NumberStepper(
                label = "Min Value",
                value = minValue,
                onValueChange = { minValue = it },
                range = 0..SysexParser.MAX_VALUE,
                modifier = Modifier.weight(1f)
            )
            NumberStepper(
                label = "Max Value",
                value = maxValue,
                onValueChange = { maxValue = it },
                range = 0..SysexParser.MAX_VALUE,
                modifier = Modifier.weight(1f)
            )
            NumberStepper(
                label = "Offset",
                value = offset,
                onValueChange = { offset = it },
                range = -127..127,
                modifier = Modifier.weight(1f),
                numericKeyboard = false // text keyboard: offset may be negative
            )
        }

        Text("Knob Color", style = MaterialTheme.typography.bodyMedium)
        val colorRows = KnobColors.palette2.chunked(8)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            colorRows.forEach { rowColors ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    rowColors.forEach { color ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(32.dp)
                                .background(color)
                                .focusOutline(RectangleShape, width = 2.dp, gap = 1.dp) // fits the 4 dp gutter
                                .clickable { selectedColor = color }
                                .border(
                                    width = 2.dp,
                                    color = if (selectedColor == color) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    shape = RectangleShape
                                )
                        )
                    }
                }
            }
        }

        HorizontalDivider()

        // Event Listening Settings
        Text("Source Event Listening", style = MaterialTheme.typography.titleSmall)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NumberStepper(
                label = "MIDI CC",
                value = cc,
                onValueChange = { cc = it },
                range = 0..127,
                modifier = Modifier.weight(1f),
                allowEmpty = true // below 0 = no CC
            )
            NumberStepper(
                label = "Channel (\u2014 = any)",
                value = channel,
                onValueChange = { channel = it },
                range = 1..16,
                modifier = Modifier.weight(1f),
                allowEmpty = true // below 1 = any channel
            )
        }
        Button(
            onClick = { onStartLearning(knobIndex) },
            modifier = Modifier.fillMaxWidth().focusOutline()
        ) {
            Icon(Icons.Filled.Sensors, "Map Incoming Event")
            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
            Text("Map Incoming Event (learns CC and channel)")
        }
        SwitchRow(checked = scale, onCheckedChange = { scale = it }) {
            Text("Scale controller 0\u2013127 to Min\u2013Max")
            Text(
                if (scale) "The controller's whole travel covers ${minValue.ifBlank { "0" }}\u2013${maxValue.ifBlank { "127" }}."
                else "Off: the controller's value is used as is and clamped to Min\u2013Max.",
                style = MaterialTheme.typography.bodySmall
            )
        }

        HorizontalDivider()

        // Target Action Settings
        Text("Target Action", style = MaterialTheme.typography.titleSmall)
        DialogTextField(
            label = "SysEx Message",
            value = sysex,
            onValueChange = { sysex = it },
            modifier = Modifier.fillMaxWidth()
        )
        val sysexProblem = SysexParser.check(sysex, maxOf(minValue.toIntOrNull() ?: 0, maxValue.toIntOrNull() ?: 127))
        Text(
            sysexProblem ?: "Hex bytes, e.g. F0 52 00 6E 31 03 02 vl vh F7. vv = value as one byte (0\u2013127), " +
                "vl vh = value as two 7-bit bytes, low first (0\u2013${SysexParser.MAX_VALUE}). Empty: the CC passes through.",
            style = MaterialTheme.typography.bodySmall,
            color = if (sysexProblem != null) MaterialTheme.colorScheme.error else Color.Unspecified
        )

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Button(
                onClick = {
                    val newSettings = KnobSettings(
                        name = knobName,
                        minValue = minValue.toIntOrNull() ?: 0,
                        maxValue = maxValue.toIntOrNull() ?: 127,
                        sysex = sysex,
                        offset = offset.toIntOrNull() ?: 0,
                        cc = cc.toIntOrNull(),
                        channel = channel.toIntOrNull()?.takeIf { it in 1..16 },
                        color = selectedColor.toArgb().toLong(),
                        scale = scale
                    )
                    onSave(newSettings)
                    navController.popBackStack()
                },
                modifier = Modifier.weight(1f).focusOutline()
            ) {
                Icon(Icons.Filled.Save, "Save")
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text("Save")
            }
            Button(
                onClick = { navController.popBackStack() },
                modifier = Modifier.weight(1f).focusOutline(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                Icon(Icons.Filled.Cancel, "Cancel", tint = MaterialTheme.colorScheme.onError)
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text("Cancel", color = MaterialTheme.colorScheme.onError)
            }
        }
    }
}