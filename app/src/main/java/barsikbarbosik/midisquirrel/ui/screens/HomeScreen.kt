package barsikbarbosik.midisquirrel.ui.screens

import androidx.compose.foundation.background
import android.content.Intent
import barsikbarbosik.midisquirrel.BridgeDevice
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import barsikbarbosik.midisquirrel.BridgeState
import barsikbarbosik.midisquirrel.BridgeStatus
import barsikbarbosik.midisquirrel.MidiConfig
import barsikbarbosik.midisquirrel.MidiViewModel
import barsikbarbosik.midisquirrel.canOpenFromBackground
import barsikbarbosik.midisquirrel.ui.ScreenHint
import barsikbarbosik.midisquirrel.ui.controls.PickerButton
import barsikbarbosik.midisquirrel.ui.controls.SwitchRow
import barsikbarbosik.midisquirrel.ui.controls.focusOutline
import barsikbarbosik.midisquirrel.ui.hint

/** Wide enough for side-by-side columns (TV box, tablet, phone in landscape). */
val TWO_PANE_MIN_WIDTH: Dp = 600.dp

/** Short device label for the UI: per-plug counter and the generic " MIDI 1.0" suffix dropped; null = any. */
fun pickLabel(name: String?): String =
    name?.replace(Regex("#\\d+"), "")?.removeSuffix(" MIDI 1.0")?.trim() ?: MidiViewModel.ANY_DEVICE

/** "Casio → Zoom", or the hub wording when both sides are "any". */
fun routeLabel(source: String?, target: String?): String =
    if (source == null && target == null) "Hub: every device \u2192 every other device"
    else "${pickLabel(source)} \u2192 ${pickLabel(target)}"

/**
 * Home: the bridge. Left: devices, Connect and the bridge options; right: the MIDI monitor, filling the height.
 * Narrow screens stack both in one scrolling column.
 */
@Composable
fun MainScreen(
    devices: List<BridgeDevice>,
    selectedSourceName: String?,
    selectedTargetName: String?,
    onSelectSource: (String?) -> Unit,
    onSelectTarget: (String?) -> Unit,
    bridgeStatus: BridgeStatus,
    midiConfig: MidiConfig,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    reverseRouting: Boolean,
    onReverseRoutingChange: (Boolean) -> Unit,
    autoConnect: Boolean,
    onAutoConnectChange: (Boolean) -> Unit,
    openAtBoot: Boolean,
    onOpenAtBootChange: (Boolean) -> Unit,
    receivedMidiMessages: List<String>
) {
    ScreenHint(
        if (devices.isEmpty()) "No MIDI devices found: plug in a USB MIDI device (OTG adapter or hub) or pair a Bluetooth one."
        else "Pick a source and a target (or keep \"Any\" to connect everything), then Connect."
    )
    val controls = @Composable {
        BridgeControls(
            devices, selectedSourceName, selectedTargetName, onSelectSource, onSelectTarget, bridgeStatus,
            midiConfig, onConnect, onDisconnect, reverseRouting, onReverseRoutingChange, autoConnect,
            onAutoConnectChange, openAtBoot, onOpenAtBootChange
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = maxWidth
        if (width >= TWO_PANE_MIN_WIDTH) {
            Row(
                Modifier.fillMaxSize().padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    Modifier.width(minOf(380.dp, width * 0.45f)).fillMaxHeight().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) { controls() }
                MidiMonitor(
                    bridgeStatus, selectedSourceName, selectedTargetName, receivedMidiMessages,
                    Modifier.weight(1f).fillMaxHeight()
                )
            }
        } else {
            // a scrolling column can't use weight: the monitor gets what the controls leave of the screen
            val screenHeight = maxHeight
            var controlsHeight by remember { mutableIntStateOf(0) }
            val left = screenHeight - with(LocalDensity.current) { controlsHeight.toDp() } - 32.dp // padding, gap
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(
                    Modifier.onSizeChanged { controlsHeight = it.height },
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) { controls() }
                MidiMonitor(
                    bridgeStatus, selectedSourceName, selectedTargetName, receivedMidiMessages,
                    Modifier.fillMaxWidth().height(maxOf(220.dp, left))
                )
            }
        }
    }
}

@Composable
private fun BridgeControls(
    devices: List<BridgeDevice>,
    selectedSourceName: String?,
    selectedTargetName: String?,
    onSelectSource: (String?) -> Unit,
    onSelectTarget: (String?) -> Unit,
    bridgeStatus: BridgeStatus,
    midiConfig: MidiConfig,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    reverseRouting: Boolean,
    onReverseRoutingChange: (Boolean) -> Unit,
    autoConnect: Boolean,
    onAutoConnectChange: (Boolean) -> Unit,
    openAtBoot: Boolean,
    onOpenAtBootChange: (Boolean) -> Unit
) {
    // a bridge session is running (maybe still waiting for devices): picks are locked, the button disconnects
    val isConnected = bridgeStatus.active
    val deviceNames = devices.map { it.name }
    // first entry = null = any connected device
    val pickItems = { listOf(MidiViewModel.ANY_DEVICE) + deviceNames.map { pickLabel(it) } }
    fun pickName(index: Int): String? = if (index == 0) null else deviceNames.getOrNull(index - 1)
    // a saved device that isn't plugged in stays picked: say so
    fun pickText(name: String?): String {
        val present = name == null || deviceNames.any { pickLabel(it) == pickLabel(name) }
        return pickLabel(name) + if (present) "" else " (not connected)"
    }
    val lockedHint = if (isConnected) " Disconnect first to change it." else ""

    PickerButton(
        title = "Listen to (source)",
        buttonText = "From: " + pickText(selectedSourceName),
        items = pickItems,
        onPick = { index, _ -> onSelectSource(pickName(index)) },
        modifier = Modifier.fillMaxWidth().hint(
            "Source: the device(s) whose MIDI is read (e.g. your controller). \"Any\" = every USB/Bluetooth MIDI device.$lockedHint"
        ),
        icon = Icons.AutoMirrored.Filled.Login,
        enabled = !isConnected,
        containerColor = Color.White
    )
    PickerButton(
        title = "Send to (target)",
        buttonText = "To: " + pickText(selectedTargetName),
        items = pickItems,
        onPick = { index, _ -> onSelectTarget(pickName(index)) },
        modifier = Modifier.fillMaxWidth().hint(
            "Target: the device(s) that receive the MIDI and the controls' SysEx (e.g. an effects pedal).$lockedHint"
        ),
        icon = Icons.AutoMirrored.Filled.Logout,
        enabled = !isConnected,
        containerColor = Color.White
    )

    // One button that switches between Connect and Disconnect: two separate buttons would drop the remote's
    // focus every time the state flips.
    Button(
        onClick = { if (isConnected) onDisconnect() else onConnect() },
        modifier = Modifier.fillMaxWidth().focusOutline().hint(
            if (isConnected) "Stops the bridge and releases the devices." else "Starts bridging the chosen devices."
        ),
        colors = if (isConnected) ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError
        ) else ButtonDefaults.buttonColors()
    ) {
        Icon(if (isConnected) Icons.Filled.LinkOff else Icons.Filled.Link, contentDescription = null)
        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
        Text(if (isConnected) "Disconnect" else "Connect")
    }

    Spacer(Modifier.height(4.dp))
    Text("Options", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

    SwitchRow(
        checked = reverseRouting,
        onCheckedChange = onReverseRoutingChange,
        modifier = Modifier.hint("Reverse routing: also pass the target's own messages back to the source(s), unchanged.")
    ) {
        Text("Also pass target \u2192 source")
    }

    SwitchRow(
        checked = autoConnect,
        onCheckedChange = onAutoConnectChange,
        modifier = Modifier.hint(
            "Auto-connect: remembers these devices, reconnects them when plugged in and starts at boot in the " +
                "background, no screen needed. After a force stop, open the app once."
        )
    ) {
        Text("Auto-connect (runs in background)")
    }

    if (autoConnect) {
        OpenAtBootRow(openAtBoot, onOpenAtBootChange)
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.size(6.dp))
            Text(
                "Auto-connects: " +
                    (if (midiConfig.selectedSourceDeviceName == null && midiConfig.selectedTargetDeviceName == null)
                        "hub, every device \u2194 every other"
                    else routeLabel(midiConfig.selectedSourceDeviceName, midiConfig.selectedTargetDeviceName)) +
                    " \u00B7 config \"${midiConfig.configName}\"",
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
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
    val missing = openAtBoot && !allowed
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
        },
        modifier = Modifier.hint(
            if (missing) "Needs the \"Display over other apps\" permission for MIDI Squirrel (Android settings \u2192 Apps)."
            else "Shows this screen when the device starts, e.g. on a TV box. The bridge runs either way."
        )
    ) {
        Text("Open the app after boot")
        if (missing) {
            Text("Permission missing", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}

/** The live message log: as many of the latest lines as fit the height. Plain text: it never takes focus. */
@Composable
private fun MidiMonitor(
    status: BridgeStatus,
    source: String?,
    target: String?,
    messages: List<String>,
    modifier: Modifier
) {
    Column(
        modifier
            .background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.medium)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("MIDI monitor", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.size(12.dp))
            Text(
                routeLabel(source, target),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
            val lineHeight = with(LocalDensity.current) { style.lineHeight.toDp() }
            val fitting = maxOf(1, (maxHeight / lineHeight).toInt())
            val placeholder = when {
                !status.active -> "Not connected. Press Connect to start the bridge."
                status.monitoring -> "Play or move a control: messages show up here."
                status.state != BridgeState.CONNECTED -> "Waiting for the devices\u2026"
                else -> "Connected. Play or move a control: messages show up here."
            }
            Text(
                if (messages.isEmpty()) placeholder else messages.takeLast(fitting).joinToString("\n"),
                style = if (messages.isEmpty()) MaterialTheme.typography.bodyMedium else style,
                color = if (messages.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
                maxLines = fitting,
                overflow = TextOverflow.Clip
            )
        }
    }
}
