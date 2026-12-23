package barsikbarbosik.midisquirrel.ui.screens

import androidx.compose.material.icons.filled.Close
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import barsikbarbosik.midisquirrel.ControlMapping
import barsikbarbosik.midisquirrel.ControlPage
import barsikbarbosik.midisquirrel.PageLayout
import barsikbarbosik.midisquirrel.ControlSettings
import barsikbarbosik.midisquirrel.ControlType
import barsikbarbosik.midisquirrel.SelectOption
import barsikbarbosik.midisquirrel.SysexParser
import barsikbarbosik.midisquirrel.defaultOptions
import barsikbarbosik.midisquirrel.ui.ScreenHint
import barsikbarbosik.midisquirrel.ui.controls.DialogTextField
import barsikbarbosik.midisquirrel.ui.controls.NumberStepper
import barsikbarbosik.midisquirrel.ui.controls.PickerButton
import barsikbarbosik.midisquirrel.ui.controls.RoundIconButton
import barsikbarbosik.midisquirrel.ui.controls.Section
import barsikbarbosik.midisquirrel.ui.controls.SwitchRow
import barsikbarbosik.midisquirrel.ui.controls.focusOutline
import barsikbarbosik.midisquirrel.ui.controls.icon
import barsikbarbosik.midisquirrel.ui.hint
import barsikbarbosik.midisquirrel.ui.theme.KnobColors
import barsikbarbosik.midisquirrel.ui.theme.MidiOrange

/** A select option being edited: the value stays text until Save (the field may be empty mid-edit). */
private data class OptionRow(val label: String, val value: String)

/**
 * One control's settings. Left: the control itself (type, name, its values or options, colour); right: what it
 * listens to and what it sends. Which fields show depends on the type. Save / Cancel stay pinned at the bottom.
 */
@Composable
fun ControlSettingsScreen(
    navController: NavController,
    controlIndex: Int,
    page: ControlPage,
    control: ControlSettings,
    onSave: (ControlSettings) -> Unit,
    onStartLearning: (Int) -> Unit,
    learning: Boolean,
    bridgeActive: Boolean,
    learnedCc: Pair<Int, Int>?
) {
    var type by remember { mutableStateOf(control.type) }
    var name by remember { mutableStateOf(control.name) }
    var minValue by remember { mutableStateOf(control.minValue.toString()) }
    var maxValue by remember { mutableStateOf(control.maxValue.toString()) }
    var offset by remember { mutableStateOf(control.offset.toString()) }
    var sysex by remember { mutableStateOf(control.sysex) }
    var cc by remember { mutableStateOf(control.cc?.toString() ?: "") }
    var selectedColor by remember { mutableStateOf(Color(control.color)) }
    var scale by remember { mutableStateOf(control.scale) }
    var channel by remember { mutableStateOf(control.channel?.toString() ?: "") }
    var flipOnPress by remember { mutableStateOf(control.flipOnPress) }
    var sendOnRelease by remember { mutableStateOf(control.sendOnRelease) }
    var options by remember { mutableStateOf(control.options.map { OptionRow(it.label, it.value.toString()) }) }

    LaunchedEffect(learnedCc) {
        if (learnedCc != null) {
            cc = learnedCc.first.toString()
            channel = learnedCc.second.toString()
        }
    }

    fun changeType(new: ControlType) {
        if (new == type) return
        // a default name ("Knob 3") follows the type ("Slider 3"); a name the user gave stays
        name = PageLayout.nameForType(page, controlIndex, name, type, new)
        if ((new == ControlType.SELECT || new == ControlType.LIST) && options.isEmpty()) {
            options = defaultOptions().map { OptionRow(it.label, it.value.toString()) }
        }
        type = new
    }

    /** The settings as they would be saved. */
    fun current() = control.copy( // keeps the grid cell
        name = name,
        minValue = minValue.toIntOrNull() ?: 0,
        maxValue = maxValue.toIntOrNull() ?: 127,
        sysex = sysex,
        offset = offset.toIntOrNull() ?: 0,
        cc = cc.toIntOrNull(),
        channel = channel.toIntOrNull()?.takeIf { it in 1..16 },
        color = selectedColor.toArgb().toLong(),
        scale = scale,
        type = type,
        flipOnPress = flipOnPress,
        sendOnRelease = sendOnRelease,
        options = options.map { SelectOption(it.label, it.value.toIntOrNull() ?: 0) }
    )

    val isSelect = type == ControlType.SELECT || type == ControlType.LIST
    ScreenHint("$name: changes apply when you press Save; Back or Cancel drops them.")
    // start on the Type picker, not on the navigation rail
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { firstFocus.requestFocus() }

    @Composable
    fun ValuePair(lowLabel: String, lowHint: String, highLabel: String, highHint: String) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NumberStepper(
                label = lowLabel,
                value = minValue,
                onValueChange = { minValue = it },
                range = 0..SysexParser.MAX_VALUE,
                modifier = Modifier.weight(1f).hint(lowHint)
            )
            NumberStepper(
                label = highLabel,
                value = maxValue,
                onValueChange = { maxValue = it },
                range = 0..SysexParser.MAX_VALUE,
                modifier = Modifier.weight(1f).hint(highHint)
            )
        }
    }

    val controlCard = @Composable { modifier: Modifier ->
        Section(type.label, modifier) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PickerButton(
                    title = "Control type",
                    buttonText = "Type: ${type.label}",
                    items = { ControlType.entries.map { it.label } },
                    onPick = { i, _ -> changeType(ControlType.entries[i]) },
                    icon = type.icon,
                    itemIcons = ControlType.entries.map { it.icon },
                    modifier = Modifier.weight(1f).focusRequester(firstFocus)
                        .hint("What this control is: knob, slider, toggle switch, button, select box or select list.")
                )
                DialogTextField(
                    label = "Name",
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.weight(1f).hint("The label under the control.")
                )
            }
            when (type) {
                ControlType.KNOB, ControlType.SLIDER -> {
                    ValuePair(
                        "Min", "Lowest value sent (0\u2013${SysexParser.MAX_VALUE}). Min above Max inverts it.",
                        "Max", "Highest value sent (0\u2013${SysexParser.MAX_VALUE})."
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        NumberStepper(
                            label = "Display offset",
                            value = offset,
                            onValueChange = { offset = it },
                            range = -127..127,
                            modifier = Modifier.weight(1f).hint(
                                "Subtracted from the number shown on the control only (e.g. 64 shows a 0\u2013127 pan as \u221264\u202663)."
                            ),
                            numericKeyboard = false // text keyboard: offset may be negative
                        )
                        Spacer(Modifier.weight(1f))
                    }
                }
                ControlType.TOGGLE -> ValuePair(
                    "Off value", "Value sent when the switch turns off.",
                    "On value", "Value sent when the switch turns on (e.g. 1 or 127)."
                )
                ControlType.BUTTON -> ValuePair(
                    "Release value", "Value sent when the button is released (only with \"Also send on release\").",
                    "Press value", "Value sent when the button is pressed."
                )
                ControlType.SELECT, ControlType.LIST -> {
                    Text("Options", style = MaterialTheme.typography.labelMedium)
                    options.forEachIndexed { i, row ->
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DialogTextField(
                                label = "Option ${i + 1}",
                                value = row.label,
                                onValueChange = { v -> options = options.toMutableList().also { it[i] = row.copy(label = v) } },
                                modifier = Modifier.weight(1f).hint("The option's name, shown on the control.")
                            )
                            NumberStepper(
                                label = "Value",
                                value = row.value,
                                onValueChange = { v -> options = options.toMutableList().also { it[i] = row.copy(value = v) } },
                                range = 0..SysexParser.MAX_VALUE,
                                modifier = Modifier.weight(1f).hint("The value the SysEx carries when this option is chosen.")
                            )
                            RoundIconButton(
                                icon = Icons.Filled.Delete,
                                description = "Delete option",
                                enabled = options.size > 1,
                                modifier = Modifier.hint("Deletes this option.")
                            ) { options = options.filterIndexed { j, _ -> j != i } }
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            val next = (options.mapNotNull { it.value.toIntOrNull() }.maxOrNull() ?: -1) + 1
                            options = options + OptionRow("Option ${options.size + 1}", next.toString())
                        },
                        modifier = Modifier.fillMaxWidth().focusOutline().hint("Adds an option at the end.")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Add option")
                    }
                }
            }
            Text("Colour", style = MaterialTheme.typography.labelMedium)
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                KnobColors.body.chunked(8).forEach { rowColors ->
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
                        modifier = Modifier.weight(1f).hint("The controller's CC that drives this control. Empty (\u2014) = not mapped."),
                        allowEmpty = true, // below 0 = no CC
                        emptyText = "none"
                    )
                    NumberStepper(
                        label = "Channel",
                        value = channel,
                        onValueChange = { channel = it },
                        range = 1..16,
                        modifier = Modifier.weight(1f).hint("MIDI channel 1\u201316 the CC must come on. Empty (\u2014) = any channel."),
                        allowEmpty = true, // below 1 = any channel
                        emptyText = "any"
                    )
                }
                OutlinedButton(
                    onClick = { onStartLearning(controlIndex) },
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
                when (type) {
                    ControlType.KNOB, ControlType.SLIDER -> SwitchRow(
                        checked = scale,
                        onCheckedChange = { scale = it },
                        modifier = Modifier.hint(
                            if (scale) "On: the controller's whole travel 0\u2013127 covers ${minValue.ifBlank { "0" }}\u2013${maxValue.ifBlank { "127" }}."
                            else "Off: the controller's value is used as is and clamped to Min\u2013Max."
                        )
                    ) { Text("Scale 0\u2013127 to Min\u2013Max") }
                    ControlType.TOGGLE -> SwitchRow(
                        checked = flipOnPress,
                        onCheckedChange = { flipOnPress = it },
                        modifier = Modifier.hint(
                            if (flipOnPress) "On: each press of a footswitch (CC above 0) flips the switch; the release is ignored."
                            else "Off: the switch follows the CC: 64 and up = on, below 64 = off."
                        )
                    ) { Text("Each press flips it") }
                    ControlType.BUTTON -> Text(
                        "A CC above 0 presses the button, 0 releases it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    ControlType.SELECT, ControlType.LIST -> SwitchRow(
                        checked = scale,
                        onCheckedChange = { scale = it },
                        modifier = Modifier.hint(
                            if (scale) "On: the controller's 0\u2013127 is split evenly over the options."
                            else "Off: the CC value picks the option with that value; other values are ignored."
                        )
                    ) { Text("Spread 0\u2013127 over the options") }
                }
            }
            Section("Sends (to the target)", Modifier.fillMaxWidth()) {
                val draft = current()
                DialogTextField(
                    label = "SysEx message (empty: the CC passes through)",
                    value = sysex,
                    onValueChange = { sysex = it },
                    modifier = Modifier.fillMaxWidth().hint(
                        "Hex bytes, e.g. F0 52 00 6E 31 03 02 vl vh F7. vv = value as one byte (0\u2013127), " +
                            "vl vh = value as two 7-bit bytes, low first (0\u2013${SysexParser.MAX_VALUE})." +
                            if (type == ControlType.BUTTON) " A button may send a fixed message without a value." else ""
                    ),
                    placeholder = "none"
                )
                val sysexProblem = SysexParser.check(sysex, ControlMapping.maxSent(draft), ControlMapping.needsValue(draft))
                Text(
                    sysexProblem ?: if (sysex.isBlank()) "No SysEx: the CC is forwarded unchanged."
                    else "\u2713 Valid: sent instead of the CC.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (sysexProblem != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (type == ControlType.BUTTON) {
                    SwitchRow(
                        checked = sendOnRelease,
                        onCheckedChange = { sendOnRelease = it },
                        modifier = Modifier.hint(
                            if (sendOnRelease) "On: the SysEx is sent on press (press value) and on release (release value)."
                            else "Off: the SysEx is sent only when the button is pressed."
                        )
                    ) { Text("Also send on release") }
                }
                if (isSelect && options.isEmpty()) {
                    Text("Add at least one option.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            if (maxWidth >= TWO_PANE_MIN_WIDTH) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                        controlCard(Modifier.fillMaxWidth())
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
                    controlCard(Modifier.fillMaxWidth())
                    mappingCards(Modifier.fillMaxWidth())
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = {
                    onSave(current())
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
                Icon(Icons.Filled.Close, contentDescription = null)
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text("Cancel")
            }
        }
    }
}
