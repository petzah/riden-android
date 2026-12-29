package uk.znik.ridenpsu.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import uk.znik.ridenpsu.BuildConfig
import uk.znik.ridenpsu.R

@Composable
fun SettingsTab(state: PsuState, model: PsuViewModel) {
    val context = LocalContext.current
    WhileVisible { model.pollSettings() }
    val s = state.settings
    val enabled = state.controllable && !state.busy
    Section(stringResource(R.string.psu_settings)) {
        if (s?.buzzer == null) {
            Text(stringResource(R.string.settings_unknown), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Toggle(stringResource(R.string.buzzer), s.buzzer, enabled) { model.changeSetting("buzzer", it) }
            Toggle(stringResource(R.string.output_on_power_up), s.outputOnPowerUp, enabled, stringResource(R.string.output_on_power_up_help)) {
                model.changeSetting("output_on_power_up", it)
            }
            Toggle(stringResource(R.string.keep_output_on_recall), s.keepOutputOnRecall, enabled) { model.changeSetting("keep_output_on_recall", it) }
            Toggle(stringResource(R.string.confirm_preset_recall), s.confirmPresetRecall, enabled) { model.changeSetting("confirm_preset_recall", it) }
            Toggle(stringResource(R.string.boot_logo), s.bootLogo, enabled) { model.changeSetting("boot_logo", it) }
            if (s.backlight != null) {
                Text(stringResource(R.string.backlight))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (level in 0..5) FilterChip(
                        s.backlight == level, { model.changeSetting("backlight", level) }, { Text("$level") }, enabled = enabled,
                    )
                }
            }
            OutlinedButton(model::syncClock, enabled = enabled) { Text(stringResource(R.string.sync_clock)) }
        }
    }
    Section(stringResource(R.string.app_settings)) {
        var confirm by remember { mutableStateOf(model.confirm) }
        Toggle(stringResource(R.string.confirm_on), confirm, true, stringResource(R.string.confirm_on_help)) {
            confirm = it
            model.confirm = it
        }
        LabelledValue(stringResource(R.string.app_version), BuildConfig.VERSION_NAME)
    }
    state.info?.let { info ->
        Section(stringResource(R.string.about_dongle)) {
            LabelledValue(stringResource(R.string.model), info.psu.model ?: "–")
            LabelledValue(stringResource(R.string.psu_firmware), info.psu.firmware ?: "–")
            LabelledValue(stringResource(R.string.dongle_firmware), info.dongle.version ?: "–")
            LabelledValue(stringResource(R.string.board), info.dongle.board ?: "–")
            LabelledValue(stringResource(R.string.address), state.url.substringAfter("://").removeSuffix("/"))
            val authority = state.authority
            LabelledValue(
                stringResource(R.string.connection),
                stringResource(if (!state.url.startsWith("https:")) R.string.connection_plain else R.string.connection_encrypted),
            )
            if (authority != null) Text(
                stringResource(if (authority.endorsed) R.string.certificate_endorsed else R.string.certificate_remembered),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            info.dongle.temperature?.let { LabelledValue(stringResource(R.string.dongle_temperature), quantity(it, 1, "°C")) }
            LabelledValue(stringResource(R.string.wifi_signal), info.dongle.rssi?.let { "$it dBm" } ?: "–")
            Text(stringResource(R.string.web_page_help), color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton({ openWebPage(context, state.url) }) { Text(stringResource(R.string.open_web_page)) }
        }
    }
}

@Composable
private fun Toggle(label: String, value: Boolean?, enabled: Boolean, help: String? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(value == true, enabled = enabled && value != null, role = Role.Switch, onValueChange = onChange),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label)
            if (help != null) Text(help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(value == true, null, enabled = enabled && value != null)
    }
}
