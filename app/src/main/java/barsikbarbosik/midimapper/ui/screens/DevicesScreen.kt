package barsikbarbosik.midimapper.ui.screens

import barsikbarbosik.midimapper.ui.controls.IconLabel
import androidx.compose.material.icons.filled.RestartAlt
import android.media.midi.MidiDeviceInfo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Done
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import barsikbarbosik.midimapper.DeviceFilter
import barsikbarbosik.midimapper.ui.ScreenHint
import barsikbarbosik.midimapper.ui.controls.Section
import barsikbarbosik.midimapper.ui.controls.SwitchRow
import barsikbarbosik.midimapper.ui.controls.focusOutline
import barsikbarbosik.midimapper.ui.hint

/**
 * Per-device filters: whether a device sends into / receives from the bridge, and which kinds of messages it
 * may send. Lists the connected devices plus any device that has a filter saved (so it can be reset unplugged).
 * Cards sit side by side on a wide screen.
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
    val all = connected.map { it to true } + offline.map { it to false }

    ScreenHint(
        "Filters are kept per device, whatever config is loaded. Panic and automatic note-offs still reach every device."
    )

    LazyVerticalGrid(
        columns = GridCells.Adaptive(380.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (all.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    "No MIDI devices. Plug in a USB MIDI device or pair a Bluetooth one; it shows up here.",
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }
        items(all, key = { it.first }) { (name, isConnected) ->
            val f = filters.entries.firstOrNull { pickLabel(it.key) == pickLabel(name) }?.value ?: DeviceFilter()
            val set = { nf: DeviceFilter -> onFilterChange(name, nf) }
            Section(
                title = pickLabel(name) + if (isConnected) "" else " (not connected)",
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(f.summary(), style = MaterialTheme.typography.bodySmall)
                SwitchRow(
                    checked = f.send,
                    onCheckedChange = { set(f.copy(send = it)) },
                    modifier = Modifier.hint("Off: nothing this device sends goes into the bridge.")
                ) {
                    Text("Sends into the bridge")
                }
                if (f.send) {
                    Column(Modifier.padding(horizontal = 12.dp)) {
                        Text("Lets through:", style = MaterialTheme.typography.labelMedium)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            @Composable
                            fun Type(label: String, on: Boolean, change: (Boolean) -> DeviceFilter) = FilterChip(
                                selected = on,
                                onClick = { set(change(!on)) },
                                label = { Text(label) },
                                leadingIcon = if (on) {
                                    { Icon(Icons.Filled.Done, null, Modifier.size(FilterChipDefaults.IconSize)) }
                                } else null,
                                modifier = Modifier
                                    .focusOutline(FilterChipDefaults.shape)
                                    .hint("$label from this device: ${if (on) "passes (OK blocks it)" else "blocked (OK lets it pass)"}.")
                            )
                            Type("Notes", f.notes) { f.copy(notes = it) }
                            Type("CC", f.cc) { f.copy(cc = it) }
                            Type("Program change", f.program) { f.copy(program = it) }
                            Type("Pitch bend & aftertouch", f.pitch) { f.copy(pitch = it) }
                            Type("Clock & sync", f.clock) { f.copy(clock = it) }
                            Type("SysEx", f.sysex) { f.copy(sysex = it) }
                        }
                    }
                }
                SwitchRow(
                    checked = f.receive,
                    onCheckedChange = { set(f.copy(receive = it)) },
                    modifier = Modifier.hint("Off: the bridge sends nothing to this device.")
                ) {
                    Text("Receives from the bridge")
                }
                if (!f.isDefault) {
                    TextButton(
                        onClick = { set(DeviceFilter()) },
                        modifier = Modifier.focusOutline()
                    ) { IconLabel(Icons.Filled.RestartAlt, "Reset: let everything pass") }
                }
            }
        }
    }
}
