package uk.znik.ridenpsu.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import uk.znik.ridenpsu.R
import uk.znik.ridenpsu.net.Limits
import uk.znik.ridenpsu.net.Preset
import uk.znik.ridenpsu.net.Status

@Composable
fun PresetsTab(state: PsuState, model: PsuViewModel) {
    WhileVisible { model.pollPresets() }
    val limits = state.info?.limits ?: Limits()
    val vDigits = decimals(limits.voltageStep)
    val aDigits = decimals(limits.currentStep)
    var editing by remember { mutableStateOf<Preset?>(null) }
    var recalling by remember { mutableStateOf<Preset?>(null) }
    val presets = state.presets.orEmpty().filter { it.voltage != null }.sortedBy { it.slot }
    if (presets.isEmpty()) {
        Text(stringResource(R.string.presets_unknown), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    for (p in presets) {
        val active = state.status?.preset == p.slot
        Section(null) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Text("M${p.slot}", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f)) {
                    Text("${quantity(p.voltage, vDigits, "V")} · ${quantity(p.current, aDigits, "A")}", fontWeight = FontWeight.Medium)
                    Text(
                        stringResource(R.string.preset_limits, quantity(p.ovp, vDigits, "V"), quantity(p.ocp, aDigits, "A")),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (p.slot == 0) Text(stringResource(R.string.preset_manual), style = MaterialTheme.typography.bodySmall)
                    if (active) Text(
                        stringResource(R.string.preset_active), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (p.slot != 0) TextButton({ editing = p }, Modifier.testTag("edit ${p.slot}"), enabled = state.controllable && !state.busy) {
                    Text(stringResource(R.string.edit))
                }
                TextButton(
                    { if (state.status?.output?.enabled == true && model.confirm) recalling = p else model.recall(p.slot) },
                    Modifier.testTag("recall ${p.slot}"), enabled = state.controllable && !state.busy && !active,
                ) { Text(stringResource(R.string.recall)) }
            }
        }
    }
    recalling?.let { p ->
        ConfirmDialog(
            stringResource(R.string.recall_title, "M${p.slot}"),
            stringResource(R.string.recall_text, quantity(p.voltage, vDigits, "V"), quantity(p.current, aDigits, "A")),
            stringResource(R.string.recall), onDismiss = { recalling = null },
        ) { model.recall(p.slot) }
    }
    editing?.let { p -> PresetDialog(p, limits, state.status, { editing = null }, model::savePreset) }
}

@Composable
private fun PresetDialog(preset: Preset, limits: Limits, status: Status?, onDismiss: () -> Unit, onSave: (Preset) -> Unit) {
    val vDigits = decimals(limits.voltageStep)
    val aDigits = decimals(limits.currentStep)
    var v by rememberSaveable { mutableStateOf(number(preset.voltage, vDigits)) }
    var a by rememberSaveable { mutableStateOf(number(preset.current, aDigits)) }
    var ovp by rememberSaveable { mutableStateOf(number(preset.ovp, vDigits)) }
    var ocp by rememberSaveable { mutableStateOf(number(preset.ocp, aDigits)) }
    val volts = parseNumber(v, limits.voltageMax)
    val amps = parseNumber(a, limits.currentMax)
    val overVolts = parseNumber(ovp, limits.ovpMax)
    val overAmps = parseNumber(ocp, limits.ocpMax)
    val valid = volts != null && amps != null && overVolts != null && overAmps != null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_preset, "M${preset.slot}")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val wide = Modifier.fillMaxWidth()
                NumberField(stringResource(R.string.voltage), "V", v, limits.voltageMax, vDigits, wide.testTag("preset voltage")) { v = it }
                NumberField(stringResource(R.string.current), "A", a, limits.currentMax, aDigits, wide) { a = it }
                NumberField(stringResource(R.string.ovp), "V", ovp, limits.ovpMax, vDigits, wide) { ovp = it }
                NumberField(stringResource(R.string.ocp), "A", ocp, limits.ocpMax, aDigits, wide) { ocp = it }
                if (status?.setpoint?.voltage != null) TextButton({
                    v = number(status.setpoint.voltage, vDigits)
                    a = number(status.setpoint.current, aDigits)
                    ovp = number(status.protection.ovp, vDigits)
                    ocp = number(status.protection.ocp, aDigits)
                }) { Text(stringResource(R.string.use_present)) }
            }
        },
        confirmButton = {
            TextButton({
                if (volts != null && amps != null && overVolts != null && overAmps != null) {
                    onDismiss()
                    onSave(
                        Preset(
                            preset.slot, roundTo(volts, vDigits), roundTo(amps, aDigits), roundTo(overVolts, vDigits), roundTo(overAmps, aDigits),
                        ),
                    )
                }
            }, Modifier.testTag("save"), enabled = valid) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
