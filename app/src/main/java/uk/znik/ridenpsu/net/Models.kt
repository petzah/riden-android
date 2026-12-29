package uk.znik.ridenpsu.net

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray

// The dongle's REST API v1 (docs/api.md in petzah/esp32s3-riden). SI units; null = not read from the PSU.

@Serializable
data class Status(
    val connected: Boolean = false,
    /** false: the PSU's keypad is released, the dongle doesn't talk to the PSU. */
    @SerialName("remote_control") val remoteControl: Boolean = false,
    val model: String? = null,
    val output: Output = Output(),
    val setpoint: Setpoint = Setpoint(),
    val protection: Protection = Protection(),
    @SerialName("input_voltage") val inputVoltage: Double? = null,
    val temperature: Temperature = Temperature(),
    val energy: Energy = Energy(),
    val battery: Battery = Battery(),
    val preset: Int? = null,
) {
    /** The PSU answers and takes commands. */
    val controllable get() = connected && remoteControl
}

@Serializable
data class Output(
    val enabled: Boolean? = null,
    val mode: String? = null,
    val voltage: Double? = null,
    val current: Double? = null,
    val power: Double? = null,
)

@Serializable
data class Setpoint(val voltage: Double? = null, val current: Double? = null)

@Serializable
data class Protection(val ovp: Double? = null, val ocp: Double? = null, val tripped: String? = null)

@Serializable
data class Temperature(val internal: Double? = null, val probe: Double? = null)

@Serializable
data class Energy(
    @SerialName("charge_ah") val chargeAh: Double? = null,
    @SerialName("energy_wh") val energyWh: Double? = null,
)

@Serializable
data class Battery(val mode: Boolean? = null, val voltage: Double? = null)

@Serializable
data class Info(val psu: Psu = Psu(), val limits: Limits = Limits(), val dongle: Dongle = Dongle())

@Serializable
data class Psu(
    val model: String? = null,
    val firmware: String? = null,
    val serial: String? = null,
)

@Serializable
data class Limits(
    @SerialName("voltage_max") val voltageMax: Double = 0.0,
    @SerialName("current_max") val currentMax: Double = 0.0,
    @SerialName("ovp_max") val ovpMax: Double = 0.0,
    @SerialName("ocp_max") val ocpMax: Double = 0.0,
    @SerialName("voltage_step") val voltageStep: Double = 0.01,
    @SerialName("current_step") val currentStep: Double = 0.01,
)

@Serializable
data class Https(val running: Boolean = false)

@Serializable
data class Dongle(
    val name: String = "",
    val https: Https? = null,
    /** °C, from the sensor on its board; null without one. */
    val temperature: Double? = null,
    val board: String? = null,
    val version: String? = null,
    val rssi: Int? = null,
    val ip: String? = null,
)

@Serializable
data class Preset(
    val slot: Int,
    val voltage: Double? = null,
    val current: Double? = null,
    val ovp: Double? = null,
    val ocp: Double? = null,
)

@Serializable
data class PsuSettings(
    val buzzer: Boolean? = null,
    val backlight: Int? = null,
    @SerialName("boot_logo") val bootLogo: Boolean? = null,
    @SerialName("output_on_power_up") val outputOnPowerUp: Boolean? = null,
    @SerialName("confirm_preset_recall") val confirmPresetRecall: Boolean? = null,
    @SerialName("keep_output_on_recall") val keepOutputOnRecall: Boolean? = null,
)

@Serializable
internal data class HistoryPage(
    @SerialName("now_ms") val nowMs: Long,
    val next: Long = 0,
    val more: Boolean = false,
    val samples: List<JsonArray> = emptyList(),
)

@Serializable
internal data class ErrorBody(val error: String? = null)
