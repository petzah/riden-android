package uk.znik.ridenpsu.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uk.znik.ridenpsu.R
import uk.znik.ridenpsu.net.Limits

private enum class Edit { Voltage, Current, Ovp, Ocp }

@Composable
fun ControlTab(state: PsuState, model: PsuViewModel) {
    val status = state.status ?: return
    val limits = state.info?.limits ?: Limits()
    val vDigits = decimals(limits.voltageStep)
    val aDigits = decimals(limits.currentStep)
    val signals = LocalSignals.current
    val haptic = LocalHapticFeedback.current
    var edit by rememberSaveable { mutableStateOf<Edit?>(null) }
    var switchOn by rememberSaveable { mutableStateOf(false) }
    // Old values look old.
    val age = Modifier.alpha(if (state.live && status.connected) 1f else 0.45f)

    if (state.live && !status.remoteControl) Section(stringResource(R.string.released_title)) {
        Text(stringResource(R.string.released_text))
        Button(model::takeOver, Modifier.testTag("take over"), enabled = !state.busy) { Text(stringResource(R.string.take_over)) }
    } else if (state.live && !status.connected) Section(null) {
        Text(stringResource(R.string.psu_missing), color = MaterialTheme.colorScheme.error)
    }

    Section(null, age) {
        Row(Modifier.fillMaxWidth()) {
            Reading(stringResource(R.string.voltage), status.output.voltage, vDigits, "V", signals.voltage, Modifier.weight(1f).testTag("volts"))
            Reading(stringResource(R.string.current), status.output.current, aDigits, "A", signals.current, Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Reading(stringResource(R.string.power), status.output.power, 2, "W", signals.power, Modifier.weight(1f))
            Column(Modifier.weight(1f)) {
                val mode = status.output.mode
                if (mode != null) Surface(
                    color = when (mode) {
                        "CV" -> signals.on
                        "CC" -> signals.limiting
                        "OFF" -> signals.off
                        else -> signals.bad
                    },
                    contentColor = Color.White, shape = RoundedCornerShape(50), modifier = Modifier.padding(bottom = 6.dp),
                ) { Text(mode, Modifier.padding(horizontal = 14.dp, vertical = 4.dp).testTag("mode"), fontWeight = FontWeight.Bold) }
            }
        }
        status.protection.tripped?.let {
            Text(stringResource(R.string.tripped, it), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
        }

        val on = status.output.enabled
        Button(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                // Off is always immediate. On can hurt something, so it asks unless told not to.
                when {
                    on == true -> model.setOutput(false)
                    model.confirm -> switchOn = true
                    else -> model.setOutput(true)
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp).testTag("output"),
            // Switching off stays possible while another command is under way.
            enabled = state.controllable && on != null && (on || !state.busy),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = if (on == true) signals.on else signals.off, contentColor = Color.White),
        ) {
            Icon(Icons.Power, null, Modifier.size(28.dp))
            Column(Modifier.padding(start = 12.dp)) {
                Text(
                    stringResource(if (on == null) R.string.output_unknown else if (on) R.string.output_on else R.string.output_off),
                    fontSize = 20.sp, fontWeight = FontWeight.Bold,
                )
                if (on != null && state.controllable) Text(stringResource(if (on) R.string.tap_to_switch_off else R.string.tap_to_switch_on))
            }
        }
    }

    Section(stringResource(R.string.setpoints), age) {
        SetRow(stringResource(R.string.voltage), quantity(status.setpoint.voltage, vDigits, "V"), state.controllable, "set voltage") { edit = Edit.Voltage }
        SetRow(stringResource(R.string.current), quantity(status.setpoint.current, aDigits, "A"), state.controllable, "set current") { edit = Edit.Current }
    }
    Section(stringResource(R.string.protection), age) {
        SetRow(stringResource(R.string.ovp), quantity(status.protection.ovp, vDigits, "V"), state.controllable, "set ovp") { edit = Edit.Ovp }
        SetRow(stringResource(R.string.ocp), quantity(status.protection.ocp, aDigits, "A"), state.controllable, "set ocp") { edit = Edit.Ocp }
    }
    Section(stringResource(R.string.measurements), age) {
        LabelledValue(stringResource(R.string.input_voltage), quantity(status.inputVoltage, 2, "V"))
        LabelledValue(stringResource(R.string.temperature_internal), quantity(status.temperature.internal, 0, "°C"))
        if (status.temperature.probe != null) {
            LabelledValue(stringResource(R.string.temperature_probe), quantity(status.temperature.probe, 0, "°C"))
        }
        if (status.battery.mode == true) LabelledValue(stringResource(R.string.battery_voltage), quantity(status.battery.voltage, 2, "V"))
        LabelledValue(stringResource(R.string.charge), quantity(status.energy.chargeAh, 3, "Ah"))
        LabelledValue(stringResource(R.string.energy), quantity(status.energy.energyWh, 3, "Wh"))
    }
    if (state.live && status.remoteControl) {
        OutlinedButton(model::release, Modifier.fillMaxWidth().testTag("release"), enabled = !state.busy) { Text(stringResource(R.string.release)) }
    }

    if (switchOn) ConfirmDialog(
        stringResource(R.string.switch_on_title),
        stringResource(
            R.string.switch_on_text, quantity(status.setpoint.voltage, vDigits, "V"), quantity(status.setpoint.current, aDigits, "A"),
        ),
        stringResource(R.string.switch_on), onDismiss = { switchOn = false },
    ) { model.setOutput(true) }
    val close = { edit = null }
    when (edit) {
        null -> Unit
        Edit.Voltage -> ValueDialog(stringResource(R.string.voltage), "V", status.setpoint.voltage, limits.voltageMax, vDigits, close, model::setVoltage)
        Edit.Current -> ValueDialog(stringResource(R.string.current), "A", status.setpoint.current, limits.currentMax, aDigits, close, model::setCurrent)
        Edit.Ovp -> ValueDialog(stringResource(R.string.ovp), "V", status.protection.ovp, limits.ovpMax, vDigits, close, model::setOvp)
        Edit.Ocp -> ValueDialog(stringResource(R.string.ocp), "A", status.protection.ocp, limits.ocpMax, aDigits, close, model::setOcp)
    }
}

@Composable
private fun Reading(label: String, value: Double?, decimals: Int, unit: String, color: Color, modifier: Modifier) {
    Column(modifier) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row {
            // Digits of the same width, so the value doesn't wobble.
            Text(
                number(value, decimals), Modifier.alignByBaseline(), color = color, maxLines = 1,
                style = TextStyle(fontSize = 38.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
            )
            Text(unit, Modifier.alignByBaseline().padding(start = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SetRow(label: String, value: String, enabled: Boolean, tag: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled, onClick = onClick).heightIn(min = 48.dp).testTag(tag),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.Medium)
        if (enabled) Icon(Icons.Chevron, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
