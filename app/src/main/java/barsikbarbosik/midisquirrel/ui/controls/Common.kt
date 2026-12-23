package barsikbarbosik.midisquirrel.ui.controls

import androidx.compose.ui.graphics.Color
import androidx.compose.material3.LocalContentColor
import androidx.compose.material.icons.filled.Close
import android.content.Context
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import barsikbarbosik.midisquirrel.ControlType
import barsikbarbosik.midisquirrel.ui.theme.MidiGreen
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.ArrowDropDownCircle
import androidx.compose.material.icons.filled.LinearScale
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.ToggleOn
import kotlinx.coroutines.delay

/** The icon of a control type, the same wherever a type is chosen. */
val ControlType.icon: ImageVector
    get() = when (this) {
        ControlType.KNOB -> Icons.Filled.Speed
        ControlType.SLIDER -> Icons.Filled.LinearScale
        ControlType.TOGGLE -> Icons.Filled.ToggleOn
        ControlType.BUTTON -> Icons.Filled.RadioButtonChecked
        ControlType.SELECT -> Icons.Filled.ArrowDropDownCircle
        ControlType.LIST -> Icons.AutoMirrored.Filled.List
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
    enabled: Boolean = true,
    containerColor: Color = Color.Transparent, // e.g. white where the button sits on the grey page, not on a card
    itemIcons: List<ImageVector>? = null // one per item, in the dialog
) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(
        onClick = { open = true },
        modifier = modifier.focusOutline(),
        enabled = enabled,
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = containerColor,
            disabledContainerColor = containerColor
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null)
            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
        }
        Text(buttonText, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (open) {
        PickerDialog(
            title = title,
            names = items(),
            onPick = { index -> open = false; onPick(index, items().getOrElse(index) { "" }) },
            onDismiss = { open = false },
            icons = itemIcons
        )
    }
}

/**
 * The list dialog of [PickerButton]: focusable rows, the first one focused (or [selected], which is also marked
 * with a check); Back or Cancel closes it.
 */
@Composable
fun PickerDialog(
    title: String,
    names: List<String>,
    onPick: (index: Int) -> Unit,
    onDismiss: () -> Unit,
    icons: List<ImageVector>? = null,
    selected: Int? = null
) {
    val focusIndex = (selected ?: 0).coerceIn(0, maxOf(0, names.size - 1))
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
                                .then(if (index == focusIndex) Modifier.focusRequester(firstFocus) else Modifier)
                        ) {
                            icons?.getOrNull(index)?.let {
                                Icon(it, contentDescription = null)
                                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                            }
                            Text(name, modifier = Modifier.weight(1f))
                            if (index == selected) Icon(Icons.Filled.Check, contentDescription = "Chosen")
                        }
                    }
                }
                LaunchedEffect(Unit) { firstFocus.requestFocus() }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.focusOutline()) { IconLabel(Icons.Filled.Close, "Cancel") } }
    )
}

/** A button's content: icon + text, the way every button in the app shows it. */
@Composable
fun IconLabel(icon: ImageVector, text: String, color: Color = Color.Unspecified) {
    Icon(icon, contentDescription = null, tint = if (color == Color.Unspecified) LocalContentColor.current else color)
    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
    Text(text, color = color)
}

/**
 * A label + switch row that is one focus target: OK toggles it, and the focus ring wraps the whole row.
 * Keep the label to one line; longer explanations go in a [hint] on [modifier].
 */
@Composable
fun SwitchRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: @Composable ColumnScope.() -> Unit
) {
    val shape = MaterialTheme.shapes.medium
    Row(
        modifier = modifier
            .fillMaxWidth()
            .focusOutline(shape)
            .clip(shape)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), content = label)
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** A titled group: a tinted card with a small heading. */
@Composable
fun Section(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            content()
        }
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
    numeric: Boolean = false,
    placeholder: String = "\u2014"
) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(
        onClick = { open = true },
        modifier = modifier.focusOutline(MaterialTheme.shapes.small),
        shape = MaterialTheme.shapes.small,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Column(Modifier.fillMaxWidth()) {
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            Text(
                value.ifEmpty { placeholder },
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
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
        confirmButton = { TextButton(onClick = apply, modifier = Modifier.focusOutline()) { IconLabel(Icons.Filled.Check, "OK") } },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.focusOutline()) { IconLabel(Icons.Filled.Close, "Cancel") } }
    )
}

/** Yes/no dialog for something that can't be undone; Cancel has the focus, so a stray OK changes nothing. */
@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmIcon: ImageVector = Icons.Filled.Check
) {
    val cancelFocus = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.focusOutline()) {
                IconLabel(confirmIcon, confirmText, MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.focusOutline().focusRequester(cancelFocus)) { IconLabel(Icons.Filled.Close, "Cancel") }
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
    allowEmpty: Boolean = false,
    emptyText: String = "\u2014"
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
                .size(36.dp)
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
            numeric = numericKeyboard,
            placeholder = emptyText
        )
        StepButton(1)
    }
}

/** A round icon button (page rows: rename, move, delete), with the remote focus ring. */
@Composable
fun RoundIconButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    OutlinedIconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.size(36.dp).focusOutline(CircleShape)
    ) {
        Icon(icon, contentDescription = description)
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
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(12.dp)
                .background(if (lit) MidiGreen else MaterialTheme.colorScheme.outlineVariant, CircleShape)
        )
        Spacer(Modifier.size(4.dp))
        Text("$label $count", style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}
