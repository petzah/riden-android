package uk.znik.ridenpsu.ui

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/** Digits after the point for a model's resolution: 0.01 -> 2, 0.001 -> 3. */
fun decimals(step: Double): Int = (0..4).firstOrNull { d ->
    val scaled = step * Math.pow(10.0, d.toDouble())
    scaled > 0.5 && abs(scaled - scaled.roundToLong()) < 1e-6
} ?: 2

/** With a point in every language, as on the PSU's display. */
fun number(value: Double?, decimals: Int): String =
    if (value == null) "–" else String.format(Locale.ROOT, "%.${decimals}f", value)

fun quantity(value: Double?, decimals: Int, unit: String): String =
    if (value == null) "–" else number(value, decimals) + "\u00A0" + unit

/** What someone typed; a comma works as well. null if it isn't a number from 0 to [max]. */
fun parseNumber(text: String, max: Double): Double? {
    val s = text.trim().replace(',', '.')
    if (!s.matches(Regex("""\d+(\.\d*)?|\.\d+"""))) return null
    return s.toDoubleOrNull()?.takeIf { it <= max + 1e-9 }
}

/** To the model's resolution, so that 0.1 + 0.2 is sent as 0.3. */
fun roundTo(value: Double, decimals: Int): Double = number(value, decimals).toDouble()
