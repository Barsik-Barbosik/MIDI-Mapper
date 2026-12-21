package barsikbarbosik.midimapper.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Sensors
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import barsikbarbosik.midimapper.KnobSettings
import barsikbarbosik.midimapper.SysexParser
import barsikbarbosik.midimapper.ui.ScreenHint
import barsikbarbosik.midimapper.ui.controls.DialogTextField
import barsikbarbosik.midimapper.ui.controls.NumberStepper
import barsikbarbosik.midimapper.ui.controls.Section
import barsikbarbosik.midimapper.ui.controls.SwitchRow
import barsikbarbosik.midimapper.ui.controls.focusOutline
import barsikbarbosik.midimapper.ui.hint
import barsikbarbosik.midimapper.ui.theme.KnobColors
import barsikbarbosik.midimapper.ui.theme.MidiOrange

/**
 * One knob's settings. Left: the knob itself (name, range, colour); right: what it listens to and what it
 * sends. Save / Cancel stay pinned at the bottom.
 */
@Composable
fun KnobSettingsScreen(
    navController: NavController,
    knobIndex: Int,
    knobSetting: KnobSettings,
    onSave: (KnobSettings) -> Unit,
    onStartLearning: (Int) -> Unit,
    learning: Boolean,
    bridgeActive: Boolean,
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

    ScreenHint("Knob ${knobIndex + 1}: changes apply when you press Save; Back or Cancel drops them.")
    // start on the Name field, not on the navigation rail
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { firstFocus.requestFocus() }

    val knobCard = @Composable { modifier: Modifier ->
        Section("Knob ${knobIndex + 1}", modifier) {
            DialogTextField(
                label = "Name",
                value = knobName,
                onValueChange = { knobName = it },
                modifier = Modifier.fillMaxWidth().focusRequester(firstFocus).hint("The label under the knob.")
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NumberStepper(
                    label = "Min",
                    value = minValue,
                    onValueChange = { minValue = it },
                    range = 0..SysexParser.MAX_VALUE,
                    modifier = Modifier.weight(1f).hint("Lowest value sent (0\u2013${SysexParser.MAX_VALUE}). Min above Max inverts the knob.")
                )
                NumberStepper(
                    label = "Max",
                    value = maxValue,
                    onValueChange = { maxValue = it },
                    range = 0..SysexParser.MAX_VALUE,
                    modifier = Modifier.weight(1f).hint("Highest value sent (0\u2013${SysexParser.MAX_VALUE}).")
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NumberStepper(
                    label = "Display offset",
                    value = offset,
                    onValueChange = { offset = it },
                    range = -127..127,
                    modifier = Modifier.weight(1f).hint(
                        "Subtracted from the number shown on the knob only (e.g. 64 shows a 0\u2013127 pan as \u221264\u202663)."
                    ),
                    numericKeyboard = false // text keyboard: offset may be negative
                )
                Spacer(Modifier.weight(1f))
            }
            Text("Colour", style = MaterialTheme.typography.labelMedium)
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                KnobColors.palette2.chunked(8).forEach { rowColors ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        rowColors.forEach { color ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(28.dp)
                                    .background(color)
                                    .focusOutline(RectangleShape, width = 2.dp, gap = 1.dp) // fits the 4 dp gutter
                                    .clickable { selectedColor = color }
                                    // selected: white ring with a black edge, visible on light and dark swatches
                                    .then(
                                        if (selectedColor == color) Modifier
                                            .border(4.dp, Color.White, RectangleShape)
                                            .border(1.dp, Color.Black, RectangleShape)
                                        else Modifier
                                    )
                            )
                        }
                    }
                }
            }
        }
    }

    val mappingCards = @Composable { modifier: Modifier ->
        Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Section("Listens to (from the source)", Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    NumberStepper(
                        label = "CC number",
                        value = cc,
                        onValueChange = { cc = it },
                        range = 0..127,
                        modifier = Modifier.weight(1f).hint("The controller's CC that moves this knob. \u2014 = none."),
                        allowEmpty = true, // below 0 = no CC
                        emptyText = "none"
                    )
                    NumberStepper(
                        label = "Channel",
                        value = channel,
                        onValueChange = { channel = it },
                        range = 1..16,
                        modifier = Modifier.weight(1f).hint("MIDI channel 1\u201316 the CC must come on. \u2014 = any channel."),
                        allowEmpty = true, // below 1 = any channel
                        emptyText = "any"
                    )
                }
                OutlinedButton(
                    onClick = { onStartLearning(knobIndex) },
                    modifier = Modifier.fillMaxWidth().focusOutline().hint(
                        "Learn: press, then move a control on your controller; its CC and channel are filled in."
                    )
                ) {
                    Icon(Icons.Filled.Sensors, contentDescription = null)
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text(
                        when {
                            learning && !bridgeActive -> "Connect the bridge first (Home)"
                            learning -> "Move a control on the controller\u2026"
                            else -> "Learn from controller"
                        },
                        color = if (learning) MidiOrange else Color.Unspecified
                    )
                }
                SwitchRow(
                    checked = scale,
                    onCheckedChange = { scale = it },
                    modifier = Modifier.hint(
                        if (scale) "On: the controller's whole travel 0\u2013127 covers ${minValue.ifBlank { "0" }}\u2013${maxValue.ifBlank { "127" }}."
                        else "Off: the controller's value is used as is and clamped to Min\u2013Max."
                    )
                ) {
                    Text("Scale 0\u2013127 to Min\u2013Max")
                }
            }
            Section("Sends (to the target)", Modifier.fillMaxWidth()) {
                DialogTextField(
                    label = "SysEx message (empty: the CC passes through)",
                    value = sysex,
                    onValueChange = { sysex = it },
                    modifier = Modifier.fillMaxWidth().hint(
                        "Hex bytes, e.g. F0 52 00 6E 31 03 02 vl vh F7. vv = value as one byte (0\u2013127), " +
                            "vl vh = value as two 7-bit bytes, low first (0\u2013${SysexParser.MAX_VALUE})."
                    ),
                    placeholder = "none"
                )
                val sysexProblem = SysexParser.check(sysex, maxOf(minValue.toIntOrNull() ?: 0, maxValue.toIntOrNull() ?: 127))
                Text(
                    sysexProblem ?: if (sysex.isBlank()) "No SysEx: the CC is forwarded unchanged."
                    else "\u2713 Valid: sent instead of the CC.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (sysexProblem != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            if (maxWidth >= TWO_PANE_MIN_WIDTH) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                        knobCard(Modifier.fillMaxWidth())
                    }
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                        mappingCards(Modifier.fillMaxWidth())
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    knobCard(Modifier.fillMaxWidth())
                    mappingCards(Modifier.fillMaxWidth())
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = {
                    onSave(
                        KnobSettings(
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
                    )
                    navController.popBackStack()
                },
                modifier = Modifier.weight(1f).focusOutline().hint("Keeps these settings (Save in Setup writes them to disk).")
            ) {
                Icon(Icons.Filled.Save, contentDescription = null)
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text("Save")
            }
            OutlinedButton(
                onClick = { navController.popBackStack() },
                modifier = Modifier.weight(1f).focusOutline().hint("Drops the changes.")
            ) {
                Text("Cancel")
            }
        }
    }
}
