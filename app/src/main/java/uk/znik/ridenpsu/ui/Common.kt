package uk.znik.ridenpsu.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import uk.znik.ridenpsu.R
import uk.znik.ridenpsu.net.DongleException

@Composable
fun Section(title: String?, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            content()
        }
    }
}

@Composable
fun LabelledValue(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value)
    }
}

@Composable
fun problemText(problem: DongleException): String = when (problem) {
    is DongleException.Unreachable -> stringResource(R.string.unreachable)
    is DongleException.Unauthorized -> stringResource(R.string.login_needed)
    is DongleException.SetupMode -> stringResource(R.string.setup_mode)
    is DongleException.Untrusted -> stringResource(R.string.untrusted)
    is DongleException.NotADongle -> stringResource(R.string.not_a_dongle)
    is DongleException.OtherDongle -> stringResource(R.string.other_dongle, problem.name)
    is DongleException.Refused -> stringResource(R.string.refused, problem.message.orEmpty())
}

fun openWebPage(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (_: ActivityNotFoundException) {
        // A phone without a browser.
    }
}

@Composable
fun ConfirmDialog(title: String, text: String, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }, Modifier.testTag("confirm")) { Text(action) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun PasswordDialog(name: String, secure: Boolean, wrong: Boolean, busy: Boolean, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    // Not saveable: the password shouldn't end up in the saved state on disk.
    val password = remember { TextFieldState() }
    var visible by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val done = { if (password.text.isNotEmpty() && !busy) onDone(password.text.toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.password_for, name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.password_help))
                if (!secure) Text(stringResource(R.string.password_plain), color = MaterialTheme.colorScheme.error)
                OutlinedSecureTextField(
                    password, Modifier.fillMaxWidth().focusRequester(focus).testTag("password"),
                    label = { Text(stringResource(R.string.password)) },
                    isError = wrong,
                    supportingText = if (wrong) ({ Text(stringResource(R.string.wrong_password)) }) else null,
                    textObfuscationMode = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
                    trailingIcon = {
                        IconButton({ visible = !visible }) { Icon(Icons.Eye, stringResource(R.string.show_password)) }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    onKeyboardAction = { done() },
                )
            }
        },
        confirmButton = {
            TextButton(done, Modifier.testTag("login"), enabled = password.text.isNotEmpty() && !busy) {
                Text(stringResource(R.string.log_in))
            }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** A number field that starts selected, so typing replaces the old value. */
@Composable
fun NumberField(
    label: String, unit: String, text: String, max: Double, decimals: Int,
    modifier: Modifier = Modifier, focus: FocusRequester? = null, onDone: (() -> Unit)? = null, onChange: (String) -> Unit,
) {
    var field by remember { mutableStateOf(TextFieldValue(text, TextRange(0, text.length))) }
    if (field.text != text) field = TextFieldValue(text, TextRange(text.length))
    OutlinedTextField(
        field, { field = it; onChange(it.text) },
        modifier.then(if (focus != null) Modifier.focusRequester(focus) else Modifier),
        label = { Text(label) },
        suffix = { Text(unit) },
        singleLine = true,
        isError = parseNumber(text, max) == null,
        supportingText = { Text(stringResource(R.string.range, quantity(max, decimals, unit))) },
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Decimal, imeAction = if (onDone != null) ImeAction.Done else ImeAction.Next,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
    )
}

@Composable
fun ValueDialog(
    title: String, unit: String, value: Double?, max: Double, decimals: Int, onDismiss: () -> Unit, onSet: (Double) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf(if (value == null) "" else number(value, decimals)) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val parsed = parseNumber(text, max)
    val done = { if (parsed != null) { onDismiss(); onSet(roundTo(parsed, decimals)) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(title, unit, text, max, decimals, Modifier.fillMaxWidth().testTag("value"), focus, done) { text = it }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    for (step in listOf(-1.0, -0.1, 0.1, 1.0)) {
                        val stepText = number(kotlin.math.abs(step), 1)
                        TextButton({
                            text = number(((parsed ?: 0.0) + step).coerceIn(0.0, max), decimals)
                        }) { Text((if (step < 0) "−" else "+") + stepText) }
                    }
                }
            }
        },
        confirmButton = { TextButton(done, Modifier.testTag("set"), enabled = parsed != null) { Text(stringResource(R.string.set)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
