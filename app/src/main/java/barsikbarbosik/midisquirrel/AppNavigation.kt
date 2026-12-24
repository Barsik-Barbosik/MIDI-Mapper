package barsikbarbosik.midisquirrel

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import barsikbarbosik.midisquirrel.ui.screens.DevicesScreen
import barsikbarbosik.midisquirrel.ui.screens.ControlSettingsScreen
import barsikbarbosik.midisquirrel.ui.screens.ControlsScreen
import barsikbarbosik.midisquirrel.ui.screens.MainScreen
import barsikbarbosik.midisquirrel.ui.screens.SetupScreen
import kotlinx.serialization.Serializable

/** What a control is on screen and how it turns into a value. [short] names new controls ("Slider 3"). */
@Serializable
enum class ControlType(val label: String, val short: String) {
    KNOB("Knob", "Knob"),
    SLIDER("Slider", "Slider"),
    TOGGLE("Toggle switch", "Switch"),
    BUTTON("Button", "Button"),
    SELECT("Select box", "Select"),
    LIST("Select list", "List")
}

/** One choice of a select box / select list: [value] is what its SysEx carries. */
@Serializable
data class SelectOption(var label: String, var value: Int)

/**
 * One on-screen control. Its state (the flat values list in the engine) depends on [type]:
 * knob / slider: the value (min..max); toggle: 0 = off, 1 = on; button: 1 while pressed;
 * select box / list: the index of the chosen option. [ControlMapping] turns states into sent values.
 */
@Serializable
data class ControlSettings(
    var name: String,
    /** Knob / slider: lowest value. Toggle: value sent for off. Button: value sent on release. */
    var minValue: Int,
    /** Knob / slider: highest value. Toggle: value sent for on. Button: value sent on press. */
    var maxValue: Int,
    var sysex: String,
    var offset: Int = 0,
    var cc: Int? = null,
    /** MIDI channel 1..16 the CC must come on, or null for any channel. */
    var channel: Int? = null,
    var color: Long = 0xFF9E9E9E, // grey (KnobColors.default)
    /**
     * Knob / slider: an incoming CC's 0..127 is scaled onto minValue..maxValue (else clamped).
     * Select: the CC's 0..127 is spread over the options (else the option whose value equals the CC value).
     */
    var scale: Boolean = false,
    var type: ControlType = ControlType.KNOB,
    /** Toggle: each CC press (value > 0) flips it; false: it follows the CC (64 and up = on). */
    var flipOnPress: Boolean = false,
    /** Button: also sends [minValue] when released (else only [maxValue] on press). */
    var sendOnRelease: Boolean = false,
    /** Select box / list: the choices, in order. */
    var options: List<SelectOption> = emptyList(),
    /** The cell of the page's grid it sits in, from 0; -1 = not placed yet ([PageLayout.normalize] places it). */
    var column: Int = -1,
    var row: Int = -1
)

@Serializable
data class ControlPage(
    var name: String,
    var controls: List<ControlSettings>
)

/** Knobs a new page starts with (fewer if the grid is smaller). */
const val CONTROLS_PER_PAGE = 8
const val DEFAULT_COLUMNS = 8
const val DEFAULT_ROWS = 3
/** The grid a new config starts with on a phone (smallest screen width under [PHONE_BELOW_WIDTH_DP]). */
const val PHONE_COLUMNS = 4
const val PHONE_ROWS = 5
const val PHONE_BELOW_WIDTH_DP = 480

/** Choices a new select box / list starts with. */
fun defaultOptions() = List(3) { SelectOption("Option ${it + 1}", it) }

fun defaultControl(index: Int, name: String = "Knob ${index + 1}") = ControlSettings(
    name = name,
    minValue = 0,
    maxValue = 127,
    sysex = "",
    offset = 0,
    cc = null,
    color = 0xFF9E9E9E // grey: KnobColors.default (the model has no UI imports)
)

fun defaultControlPage(pageNumber: Int, columns: Int = DEFAULT_COLUMNS, rows: Int = DEFAULT_ROWS) = ControlPage(
    name = "Page $pageNumber",
    controls = List(minOf(CONTROLS_PER_PAGE, columns * rows)) {
        defaultControl(it).copy(column = it % columns, row = it / columns)
    }
)

/** A control added to a page in Configure mode, in the cell [column], [row]. */
fun newControl(page: ControlPage, type: ControlType, column: Int, row: Int) =
    defaultControl(0, name = PageLayout.nextName(page, type)).copy(
        type = type,
        options = if (type == ControlType.SELECT || type == ControlType.LIST) defaultOptions() else emptyList(),
        column = column,
        row = row
    )

@Serializable
data class MidiConfig(
    var configName: String = "Default",
    var selectedSourceDeviceName: String? = null,
    var selectedTargetDeviceName: String? = null,
    var pages: List<ControlPage> = listOf(defaultControlPage(1)),
    /** Fixed SysEx (no value placeholder) sent once to a connecting target before its control values, e.g. Zoom editor mode. */
    var resendPrelude: String = "",
    /** The grid every page's controls sit in. */
    var columns: Int = DEFAULT_COLUMNS,
    var rows: Int = DEFAULT_ROWS
)

/**
 * Goes to a top-level screen without growing the back stack: Home stays at the bottom, so Back from any of them
 * returns Home (and Back on Home leaves the app).
 */
fun NavController.goTo(route: String) = navigate(route) {
    popUpTo("main")
    launchSingleTop = true
}

@Composable
fun AppNavigation(
    modifier: Modifier = Modifier,
    midiViewModel: MidiViewModel,
    navController: NavHostController,
    /** The knob page shown on the "controls" screen: flipping pages swaps it there, no navigation (that was slow). */
    controlPage: Int,
    onControlPageChange: (Int) -> Unit
) {
    val autoConnect by midiViewModel.autoConnect.collectAsState()
    val devices by midiViewModel.devices.collectAsState()
    val selectedSourceName by midiViewModel.selectedSourceName.collectAsState()
    val selectedTargetName by midiViewModel.selectedTargetName.collectAsState()
    val midiConfig by midiViewModel.midiConfig.collectAsState()
    val learnedCc by midiViewModel.learnedCc.collectAsState()
    val controlValues by midiViewModel.controlValues.collectAsState()
    val bridgeStatus by midiViewModel.bridgeStatus.collectAsState()
    val reverseRouting by midiViewModel.reverseRouting.collectAsState()
    val receivedMidiMessages by midiViewModel.receivedMidiMessages.collectAsState()
    val openAtBoot by midiViewModel.openAtBoot.collectAsState()
    val learningControl by midiViewModel.learningControl.collectAsState()
    val deviceFilters by midiViewModel.deviceFilters.collectAsState()
    val savedConfig by midiViewModel.savedConfig.collectAsState()
    // pages, grid and name differ from the file (device picks are saved along, but don't count)
    val unsaved = savedConfig?.let {
        it.configName != midiConfig.configName || it.pages != midiConfig.pages ||
            it.resendPrelude != midiConfig.resendPrelude ||
            it.columns != midiConfig.columns || it.rows != midiConfig.rows
    } ?: true

    NavHost(navController = navController, startDestination = "main", modifier = modifier) {
        composable("main") {
            MainScreen(
                devices = devices,
                selectedSourceName = selectedSourceName,
                selectedTargetName = selectedTargetName,
                onSelectSource = midiViewModel::selectSource,
                onSelectTarget = midiViewModel::selectTarget,
                bridgeStatus = bridgeStatus,
                midiConfig = midiConfig,
                onConnect = midiViewModel::connect,
                onDisconnect = { midiViewModel.disconnect() },
                reverseRouting = reverseRouting,
                onReverseRoutingChange = midiViewModel::setReverseRouting,
                autoConnect = autoConnect,
                onAutoConnectChange = midiViewModel::setAutoConnect,
                openAtBoot = openAtBoot,
                onOpenAtBootChange = midiViewModel::setOpenAtBoot,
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
            SetupScreen(
                midiConfig = midiConfig,
                unsaved = unsaved,
                onGridSizeChange = midiViewModel::setGridSize,
                onConfigNameChange = { midiViewModel.updateConfigName(it) },
                onSaveConfig = { midiViewModel.saveMidiConfig() },
                onLoadConfig = { midiViewModel.loadMidiConfig(midiViewModel.configFileName(it)) },
                onDeleteConfig = { midiViewModel.deleteConfig(it) },
                onExportConfig = { midiViewModel.exportConfig(it) },
                onImportConfig = { midiViewModel.importConfig(it) },
                onExportToUsb = { midiViewModel.exportToUsb() },
                resendControls = midiViewModel.resendControls.collectAsState().value,
                onResendControlsChange = { midiViewModel.setResendControls(it) },
                onResendPreludeChange = { midiViewModel.updateResendPrelude(it) },
                usbConfigFiles = { midiViewModel.usbConfigFiles() },
                onImportFromUsb = { midiViewModel.importFromUsb(it) },
                getAvailableConfigs = { midiViewModel.getAvailableConfigs() },
                onAddPage = { midiViewModel.addPage() },
                onMovePage = { from, to -> midiViewModel.movePage(from, to) },
                onRenamePage = { index, name -> midiViewModel.renamePage(index, name) },
                onDeletePage = { midiViewModel.deletePage(it) },
                onOpenPage = { onControlPageChange(it); navController.navigate("controls") }
            )
        }
        composable("controls") {
            val pageIndex = controlPage.coerceIn(0, maxOf(0, midiConfig.pages.size - 1))
            val page = midiConfig.pages.getOrNull(pageIndex) ?: return@composable
            val controlsBefore = midiConfig.pages.take(pageIndex).sumOf { it.controls.size }
            val pageControlValues = controlValues.drop(controlsBefore).take(page.controls.size)
            ControlsScreen(
                pages = midiConfig.pages,
                pageIndex = pageIndex,
                columns = midiConfig.columns,
                rows = midiConfig.rows,
                unsaved = unsaved,
                onSave = { midiViewModel.saveMidiConfig() },
                onAddControl = { type, column, row -> midiViewModel.addControl(pageIndex, type, column, row) },
                onDuplicateControl = { midiViewModel.duplicateControl(pageIndex, it) },
                onDeleteControl = { midiViewModel.removeControl(pageIndex, it) },
                onMoveControl = { index, column, row -> midiViewModel.moveControl(pageIndex, index, column, row) },
                onAddPage = { midiViewModel.addPage() },
                onRenamePage = { index, name -> midiViewModel.renamePage(index, name) },
                onMovePage = { from, to -> midiViewModel.movePage(from, to) },
                onDeletePage = { midiViewModel.deletePage(it) },
                onGoToPage = onControlPageChange,
                controlValues = pageControlValues,
                onControlValueChange = { index, value -> midiViewModel.onControlValueChange(controlsBefore + index, value) },
                learningIndex = learningControl?.takeIf { it.first == pageIndex }?.second,
                bridgeActive = bridgeStatus.active,
                onStartLearning = { midiViewModel.startLearning(pageIndex, it) },
                onCancelLearning = { midiViewModel.cancelLearning() },
                navController = navController
            )
        }
        composable(
            "control-settings/{pageIndex}/{controlIndex}",
            arguments = listOf(
                navArgument("pageIndex") { type = NavType.IntType },
                navArgument("controlIndex") { type = NavType.IntType }
            )
        ) { backStackEntry ->
            val pageIndex = backStackEntry.arguments?.getInt("pageIndex") ?: return@composable
            val controlIndex = backStackEntry.arguments?.getInt("controlIndex") ?: return@composable
            ControlSettingsScreen(
                navController = navController,
                controlIndex = controlIndex,
                page = midiConfig.pages.getOrNull(pageIndex) ?: ControlPage("", emptyList()),
                control = midiConfig.pages.getOrNull(pageIndex)?.controls?.getOrNull(controlIndex)
                    ?: defaultControl(0, name = ""),
                onSave = { newSettings -> midiViewModel.updateControl(pageIndex, controlIndex, newSettings) },
                onStartLearning = { midiViewModel.startLearning(pageIndex, it) },
                learning = learningControl == (pageIndex to controlIndex),
                bridgeActive = bridgeStatus.active,
                learnedCc = learnedCc
            )
        }
    }
}
