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
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Save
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
import barsikbarbosik.midimapper.ui.theme.KnobColors
import kotlinx.serialization.Serializable

@Serializable
data class KnobSettings(
    var name: String,
    var minValue: Int,
    var maxValue: Int,
    var sysex: String,
    var offset: Int = 0,
    var cc: Int? = null,
    var color: Long = 0xFF808080 // Gray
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
    var pages: List<KnobPage> = listOf(defaultKnobPage(1))
)


@Composable
fun AppNavigation(
    modifier: Modifier = Modifier,
    midiViewModel: MidiViewModel,
    navController: NavHostController
) {
    val autoConnect by midiViewModel.autoConnect.collectAsState()
    val devices by midiViewModel.devices.collectAsState()
    val selectedSourceDevice by midiViewModel.selectedSourceDevice.collectAsState()
    val selectedTargetDevice by midiViewModel.selectedTargetDevice.collectAsState()
    val midiConfig by midiViewModel.midiConfig.collectAsState()
    val learnedCc by midiViewModel.learnedCc.collectAsState()
    val knobValues by midiViewModel.knobValues.collectAsState()
    val connectionStatus by midiViewModel.connectionStatus.collectAsState()
    val reverseRouting by midiViewModel.reverseRouting.collectAsState()
    val connectionError by midiViewModel.connectionError.collectAsState()
    val receivedMidiMessages by midiViewModel.receivedMidiMessages.collectAsState()

    NavHost(navController = navController, startDestination = "main", modifier = modifier) {
        composable("main") {
            MainScreen(
                devices = devices,
                selectedSourceDevice = selectedSourceDevice,
                selectedTargetDevice = selectedTargetDevice,
                onSelectSource = midiViewModel::selectSource,
                onSelectTarget = midiViewModel::selectTarget,
                connectionStatus = connectionStatus,
                onConnect = midiViewModel::connect,
                onDisconnect = { midiViewModel.disconnect() },
                reverseRouting = reverseRouting,
                connectionError = connectionError,
                onReverseRoutingChange = midiViewModel::setReverseRouting,
                autoConnect = autoConnect,
                onAutoConnectChange = midiViewModel::setAutoConnect,
                navController = navController,
                receivedMidiMessages = receivedMidiMessages
            )
        }
        composable("setup") {
            SetupScreen(
                midiConfig = midiConfig,
                onConfigNameChange = { midiViewModel.updateConfigName(it) },
                onSaveConfig = { midiViewModel.saveMidiConfig(selectedSourceDevice, selectedTargetDevice) },
                onLoadConfig = { midiViewModel.loadMidiConfig(it) },
                getAvailableConfigs = { midiViewModel.getAvailableConfigs() },
                onAddPage = { midiViewModel.addPage() },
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
        val names = items()
        val firstFocus = remember { FocusRequester() }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = {
                if (names.isEmpty()) {
                    Text("Nothing to choose from")
                } else {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        names.forEachIndexed { index, name ->
                            TextButton(
                                onClick = {
                                    onPick(index, name)
                                    open = false
                                },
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
            confirmButton = { TextButton(onClick = { open = false }, modifier = Modifier.focusOutline()) { Text("Cancel") } }
        )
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
        var draft by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
        val fieldFocus = remember { FocusRequester() }
        val apply = {
            onValueChange(draft.text)
            open = false
        }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(label) },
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
            dismissButton = { TextButton(onClick = { open = false }, modifier = Modifier.focusOutline()) { Text("Cancel") } }
        )
    }
}

/** Home: the MIDI bridge only (devices, connect, routing options). Configs, pages and knobs live on [SetupScreen]. */
@Composable
fun MainScreen(
    devices: List<MidiDeviceInfo>,
    selectedSourceDevice: MidiDeviceInfo?,
    selectedTargetDevice: MidiDeviceInfo?,
    onSelectSource: (MidiDeviceInfo?) -> Unit,
    onSelectTarget: (MidiDeviceInfo?) -> Unit,
    connectionStatus: String,
    onConnect: (MidiDeviceInfo, MidiDeviceInfo) -> Unit,
    onDisconnect: () -> Unit,
    reverseRouting: Boolean,
    connectionError: String?,
    onReverseRoutingChange: (Boolean) -> Unit,
    autoConnect: Boolean,
    onAutoConnectChange: (Boolean) -> Unit,
    navController: NavController,
    receivedMidiMessages: List<String>
) {
    val isConnected = connectionStatus != "Not Connected"
    val deviceNames = { devices.map { it.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: "Unknown" } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("MIDI Bridge", style = MaterialTheme.typography.titleMedium)

        Text(
            text = if (isConnected) connectionStatus else "Not connected",
            color = if (isConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )

        PickerButton(
            title = "Select source",
            buttonText = "Source: " + (selectedSourceDevice?.properties?.getString(MidiDeviceInfo.PROPERTY_NAME)
                ?: "(select)"),
            items = deviceNames,
            onPick = { index, _ -> onSelectSource(devices.getOrNull(index)) },
            modifier = Modifier.fillMaxWidth(),
            enabled = !isConnected
        )

        PickerButton(
            title = "Select target",
            buttonText = "Target: " + (selectedTargetDevice?.properties?.getString(MidiDeviceInfo.PROPERTY_NAME)
                ?: "(select)"),
            items = deviceNames,
            onPick = { index, _ -> onSelectTarget(devices.getOrNull(index)) },
            modifier = Modifier.fillMaxWidth(),
            enabled = !isConnected
        )

        if (isConnected) {
            Button(
                onClick = onDisconnect,
                modifier = Modifier.fillMaxWidth().focusOutline(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                Icon(Icons.Filled.LinkOff, contentDescription = null, tint = MaterialTheme.colorScheme.onError)
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text("Disconnect", color = MaterialTheme.colorScheme.onError)
            }
        } else {
            Button(
                onClick = {
                    if (selectedSourceDevice != null && selectedTargetDevice != null) {
                        onConnect(selectedSourceDevice, selectedTargetDevice)
                    }
                },
                enabled = selectedSourceDevice != null && selectedTargetDevice != null,
                modifier = Modifier.fillMaxWidth().focusOutline()
            ) {
                Icon(Icons.Filled.Link, contentDescription = null)
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text("Connect")
            }
        }

        if (connectionError != null) {
            Text(connectionError, color = MaterialTheme.colorScheme.error)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Reverse routing (target \u2192 source)", modifier = Modifier.weight(1f))
            Switch(checked = reverseRouting, onCheckedChange = onReverseRoutingChange, modifier = Modifier.focusOutline())
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Auto-connect (headless)")
                Text(
                    "Remembers the selected devices, reconnects them on plug-in and starts at boot as a background service.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Switch(checked = autoConnect, onCheckedChange = onAutoConnectChange, modifier = Modifier.focusOutline())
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
@Composable
fun SetupScreen(
    midiConfig: MidiConfig,
    onConfigNameChange: (String) -> Unit,
    onSaveConfig: () -> Unit,
    onLoadConfig: (String) -> Unit,
    getAvailableConfigs: () -> List<String>,
    onAddPage: () -> Unit,
    navController: NavController
) {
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
                onPick = { _, configName -> onLoadConfig("$configName.json") },
                modifier = Modifier.weight(1f),
                icon = Icons.Filled.FolderOpen
            )
        }

        HorizontalDivider()

        Text("Pages", style = MaterialTheme.typography.titleMedium)

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(midiConfig.pages) { index, page ->
                Button(onClick = { navController.navigate("page/$index") }, modifier = Modifier.focusOutline()) {
                    Text(page.name)
                }
            }
        }

        Button(onClick = onAddPage, modifier = Modifier.focusOutline()) {
            Icon(Icons.Filled.NoteAdd, contentDescription = null)
            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
            Text("Add New User Page")
        }
    }
}

@Composable
fun KnobsScreen(
    pageIndex: Int,
    knobValues: List<Int>,
    knobSettings: List<KnobSettings>,
    onKnobValueChange: (Int, Int) -> Unit,
    navController: NavController
) {
    var isConfigurable by rememberSaveable { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(knobSettings.size) { index ->
                val setting = knobSettings[index]
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Remote control: focus a knob with the arrows, OK = start/stop editing (arrows then turn it,
                    // hold for bigger steps); in Configure mode OK opens the knob settings.
                    var focused by remember { mutableStateOf(false) }
                    var editing by remember { mutableStateOf(false) }
                    val currentValue = knobValues.getOrElse(index) { 0 }
                    Box(
                        modifier = Modifier
                            .onFocusChanged {
                                focused = it.isFocused
                                if (!it.isFocused) editing = false
                            }
                            .onKeyEvent { e ->
                                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                                val step = if (e.nativeKeyEvent.repeatCount > 8) 5 else 1
                                fun turn(delta: Int) = onKnobValueChange(
                                    index,
                                    (currentValue + delta * step).coerceIn(setting.minValue, setting.maxValue)
                                )
                                when (e.key) {
                                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                        if (e.nativeKeyEvent.repeatCount == 0) {
                                            if (isConfigurable) {
                                                navController.navigate("page/$pageIndex/knob-settings/$index")
                                            } else {
                                                editing = !editing
                                            }
                                        }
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
                            .then(
                                if (editing || focused) {
                                    Modifier.border(
                                        width = if (editing) 5.dp else 3.dp,
                                        color = if (editing) EditOutlineColor else FocusOutlineColor,
                                        shape = CircleShape
                                    )
                                } else Modifier
                            )
                            .pointerInput(isConfigurable) {
                                detectTapGestures(
                                    onPress = {
                                        if (isConfigurable) {
                                            navController.navigate("page/$pageIndex/knob-settings/$index")
                                        }
                                    }
                                )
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
                }
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(top = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (isConfigurable) "OK on a knob: open its settings \u00B7 Done: back to playing"
                else "OK on a knob: start/stop editing \u00B7 arrows: turn it (hold = faster) \u00B7 Back: stop editing",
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
    learnedCc: Int?
) {
    var knobName by remember { mutableStateOf(knobSetting.name) }
    var minValue by remember { mutableStateOf(knobSetting.minValue.toString()) }
    var maxValue by remember { mutableStateOf(knobSetting.maxValue.toString()) }
    var offset by remember { mutableStateOf(knobSetting.offset.toString()) }
    var sysex by remember { mutableStateOf(knobSetting.sysex) }
    var cc by remember { mutableStateOf(knobSetting.cc?.toString() ?: "") }
    var selectedColor by remember { mutableStateOf(Color(knobSetting.color)) }

    LaunchedEffect(learnedCc) {
        if (learnedCc != null) {
            cc = learnedCc.toString()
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
            DialogTextField(
                label = "Min Value",
                value = minValue,
                onValueChange = { minValue = it },
                modifier = Modifier.weight(1f),
                numeric = true
            )
            DialogTextField(
                label = "Max Value",
                value = maxValue,
                onValueChange = { maxValue = it },
                modifier = Modifier.weight(1f),
                numeric = true
            )
            DialogTextField(
                label = "Offset",
                value = offset,
                onValueChange = { offset = it },
                modifier = Modifier.weight(1f) // text keyboard: offset may be negative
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
                                .focusOutline(RectangleShape)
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
            DialogTextField(
                label = "MIDI CC",
                value = cc,
                onValueChange = { cc = it },
                modifier = Modifier.weight(1f),
                numeric = true
            )
            Button(
                onClick = { onStartLearning(knobIndex) },
                modifier = Modifier.weight(2f).focusOutline()
            ) {
                Icon(Icons.Filled.Sensors, "Map Incoming Event")
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text("Map Incoming Event")
            }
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
                        color = selectedColor.toArgb().toLong()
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