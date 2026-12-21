package barsikbarbosik.midimapper

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import barsikbarbosik.midimapper.ui.screens.DevicesScreen
import barsikbarbosik.midimapper.ui.screens.KnobSettingsScreen
import barsikbarbosik.midimapper.ui.screens.KnobsScreen
import barsikbarbosik.midimapper.ui.screens.MainScreen
import barsikbarbosik.midimapper.ui.screens.SetupScreen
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

/**
 * Goes to a top-level screen or a knob page without growing the back stack: Home stays at the bottom, so Back
 * from any of them returns Home (and Back on Home leaves the app).
 */
fun NavController.goTo(route: String) = navigate(route) {
    popUpTo("main")
    // not for pages: single-top would reuse the open page's entry (and its knob state) for another page
    launchSingleTop = !route.startsWith("page/")
}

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
    val reverseRouting by midiViewModel.reverseRouting.collectAsState()
    val receivedMidiMessages by midiViewModel.receivedMidiMessages.collectAsState()
    val openAtBoot by midiViewModel.openAtBoot.collectAsState()
    val learningKnob by midiViewModel.learningKnob.collectAsState()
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
            val pageIndex = backStackEntry.arguments?.getInt("pageIndex") ?: return@composable
            val page = midiConfig.pages.getOrNull(pageIndex) ?: return@composable
            val knobsBefore = midiConfig.pages.take(pageIndex).sumOf { it.knobSettings.size }
            val pageKnobValues = knobValues.drop(knobsBefore).take(page.knobSettings.size)
            KnobsScreen(
                pages = midiConfig.pages,
                pageIndex = pageIndex,
                onGoToPage = { navController.goTo("page/$it") },
                knobValues = pageKnobValues,
                knobSettings = page.knobSettings,
                onKnobValueChange = { index, value -> midiViewModel.onKnobValueChange(knobsBefore + index, value) },
                learningIndex = learningKnob?.takeIf { it.first == pageIndex }?.second,
                bridgeActive = bridgeStatus.active,
                onStartLearning = { midiViewModel.startLearning(pageIndex, it) },
                onCancelLearning = { midiViewModel.cancelLearning() },
                navController = navController
            )
        }
        composable(
            "page/{pageIndex}/knob-settings/{knobIndex}",
            arguments = listOf(
                navArgument("pageIndex") { type = NavType.IntType },
                navArgument("knobIndex") { type = NavType.IntType }
            )
        ) { backStackEntry ->
            val pageIndex = backStackEntry.arguments?.getInt("pageIndex") ?: return@composable
            val knobIndex = backStackEntry.arguments?.getInt("knobIndex") ?: return@composable
            KnobSettingsScreen(
                navController = navController,
                knobIndex = knobIndex,
                knobSetting = midiConfig.pages.getOrNull(pageIndex)?.knobSettings?.getOrNull(knobIndex)
                    ?: defaultKnobSettings(0, name = ""),
                onSave = { newSettings -> midiViewModel.updateKnobSetting(pageIndex, knobIndex, newSettings) },
                onStartLearning = { midiViewModel.startLearning(pageIndex, it) },
                learning = learningKnob == (pageIndex to knobIndex),
                bridgeActive = bridgeStatus.active,
                learnedCc = learnedCc
            )
        }
    }
}
