package barsikbarbosik.midisquirrel

import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.Icons
import android.content.Intent
import android.hardware.usb.UsbManager
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import barsikbarbosik.midisquirrel.ui.Destination
import barsikbarbosik.midisquirrel.ui.HintLine
import barsikbarbosik.midisquirrel.ui.HintState
import barsikbarbosik.midisquirrel.ui.LocalHint
import barsikbarbosik.midisquirrel.ui.LocalNotify
import barsikbarbosik.midisquirrel.ui.NavBar
import barsikbarbosik.midisquirrel.ui.NavRail
import barsikbarbosik.midisquirrel.ui.StatusStrip
import barsikbarbosik.midisquirrel.ui.railHasSquirrel
import barsikbarbosik.midisquirrel.ui.controls.ConfirmDialog
import barsikbarbosik.midisquirrel.ui.screens.TWO_PANE_MIN_WIDTH
import barsikbarbosik.midisquirrel.ui.theme.MidiSquirrelTheme
import kotlinx.coroutines.launch
import android.graphics.Color as AndroidColor

class MainActivity : ComponentActivity() {
    private val viewModel by lazy { MidiViewModel.get(this) }

    /** Next (+1) / previous (−1) page; set by the composition, null where page keys don't apply. */
    private var pageStep: ((Int) -> Unit)? = null

    // Remote: CH+/CH−, Page Up/Down, L1/R1 and media next/previous flip pages, wherever the focus is.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val delta = when (event.keyCode) {
            KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_BUTTON_R1,
            KeyEvent.KEYCODE_MEDIA_NEXT -> 1
            KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_BUTTON_L1,
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> -1
            else -> 0
        }
        val step = pageStep
        if (delta != 0 && step != null) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) step(delta)
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    // only the android5 build declares this intent: elsewhere Android's MIDI service finds the devices
    private fun checkUsbAttach(intent: Intent?) {
        if (intent?.action == UsbManager.ACTION_USB_DEVICE_ATTACHED) viewModel.onUsbAttached()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        checkUsbAttach(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        // Without autoconnect nothing keeps the process alive: keep the old behaviour of closing the MIDI ports.
        if (isFinishing && !viewModel.autoConnect.value) viewModel.shutdown()
    }

    @OptIn(ExperimentalComposeUiApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        checkUsbAttach(intent)
        if (viewModel.autoConnect.value) MidiService.start(this) // e.g. after an app update
        // the status strip under the system bar is light: dark status bar icons
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT))

        setContent {
            MidiSquirrelTheme(darkTheme = false, dynamicColor = false) { // always light: the box is in system night mode
                val navController = rememberNavController()
                val currentBackStackEntry by navController.currentBackStackEntryAsState()
                val midiConfig by viewModel.midiConfig.collectAsState()
                val bridgeStatus by viewModel.bridgeStatus.collectAsState()
                val traffic by viewModel.traffic.collectAsState()
                val reverseRouting by viewModel.reverseRouting.collectAsState()
                val panicSent by viewModel.panicSent.collectAsState()
                val autoConnect by viewModel.autoConnect.collectAsState()

                // Back on Home would close the app (a stray press on a remote is easy): ask first
                var confirmExit by remember { mutableStateOf(false) }
                BackHandler(enabled = currentBackStackEntry?.destination?.route == "main") { confirmExit = true }
                if (confirmExit) {
                    ConfirmDialog(
                        title = "Exit MIDI Squirrel?",
                        text = if (autoConnect) "Auto-connect is on: the bridge keeps running in the background."
                        else if (bridgeStatus.active) "The bridge stops and the MIDI devices are released."
                        else "The app closes.",
                        confirmText = "Exit",
                        confirmIcon = Icons.AutoMirrored.Filled.ExitToApp,
                        onConfirm = { confirmExit = false; finish() },
                        onDismiss = { confirmExit = false }
                    )
                }

                val route = currentBackStackEntry?.destination?.route
                val pageCount = midiConfig.pages.size
                // the page shown on the controls screen (kept while away, so "Controls" in the rail reopens it);
                // a page flip only changes this, the screen stays and swaps its knobs
                var controlPage by rememberSaveable { mutableIntStateOf(0) }
                val shownPage = controlPage.coerceIn(0, maxOf(0, pageCount - 1))
                val showPage = { p: Int ->
                    if (p != shownPage) viewModel.cancelLearning() // a pending MIDI-learn belongs to the old page
                    controlPage = p
                }
                val onKnobs = route == "controls"
                val pageIndex = if (onKnobs || route?.startsWith("control-settings/") == true) shownPage else null

                SideEffect {
                    pageStep = when {
                        onKnobs -> { d ->
                            when {
                                d > 0 && shownPage < pageCount - 1 -> showPage(shownPage + 1)
                                d < 0 && shownPage > 0 -> showPage(shownPage - 1)
                                d < 0 -> navController.goTo("main")
                            }
                        }
                        route == "main" -> { d -> if (d > 0 && pageCount > 0) { showPage(0); navController.goTo("controls") } }
                        else -> null
                    }
                }

                val current = when {
                    route == "main" -> Destination.HOME
                    route == "devices" -> Destination.DEVICES
                    route == "setup" -> Destination.SETUP
                    pageIndex != null -> Destination.CONTROLS
                    else -> null
                }
                val title = when {
                    route?.contains("control-settings") == true -> "Control settings"
                    pageIndex != null -> "Controls"
                    current == Destination.HOME -> "MIDI Squirrel"
                    else -> current?.label ?: ""
                }
                val onNavigate = { d: Destination ->
                    when (d) {
                        Destination.HOME -> navController.goTo("main")
                        Destination.CONTROLS -> navController.goTo("controls")
                        Destination.DEVICES -> navController.goTo("devices")
                        Destination.SETUP -> navController.goTo("setup")
                    }
                }

                val hint = remember { HintState() }
                val snackbar = remember { SnackbarHostState() }
                val scope = rememberCoroutineScope()
                val notify: (String) -> Unit = remember {
                    { msg ->
                        scope.launch {
                            snackbar.currentSnackbarData?.dismiss()
                            snackbar.showSnackbar(msg)
                        }
                    }
                }
                LaunchedEffect(panicSent) {
                    val sent = panicSent ?: return@LaunchedEffect
                    if (SystemClock.uptimeMillis() - sent.first > 2000) return@LaunchedEffect // old press
                    notify(if (sent.second == 0) "Panic: no device is connected, nothing sent"
                        else "Panic: all notes off sent to ${sent.second} device${if (sent.second == 1) "" else "s"} \u2713")
                }

                CompositionLocalProvider(LocalHint provides hint, LocalNotify provides notify) {
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val wide = maxWidth >= TWO_PANE_MIN_WIDTH
                        Scaffold(
                            modifier = Modifier.fillMaxSize(),
                            bottomBar = { if (!wide) NavBar(current, onNavigate, onPanic = { viewModel.panic() }) }
                        ) { innerPadding ->
                            Row(Modifier.padding(innerPadding).fillMaxSize()) {
                                if (wide) NavRail(current, onNavigate, onPanic = { viewModel.panic() })
                                // Up/Down stop at the first and last item of a page instead of jumping to the
                                // rail (Left goes there). Narrow screens need Down to reach the bottom bar.
                                val keepVertical = if (!wide) Modifier else Modifier
                                    .focusProperties {
                                        exit = {
                                            if (it == FocusDirection.Up || it == FocusDirection.Down) FocusRequester.Cancel
                                            else FocusRequester.Default
                                        }
                                    }
                                    .focusGroup()
                                Column(Modifier.weight(1f).fillMaxHeight().then(keepVertical)) {
                                    StatusStrip(
                                        title = title,
                                        status = bridgeStatus,
                                        traffic = traffic,
                                        reverseRouting = reverseRouting,
                                        squirrel = current == Destination.HOME && !railHasSquirrel(wide)
                                    )
                                    Box(Modifier.fillMaxWidth().weight(1f)) {
                                        AppNavigation(
                                            modifier = Modifier.fillMaxSize(),
                                            midiViewModel = viewModel,
                                            navController = navController,
                                            controlPage = shownPage,
                                            onControlPageChange = showPage
                                        )
                                        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
                                    }
                                    HintLine(hint)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
