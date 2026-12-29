package uk.znik.ridenpsu.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import uk.znik.ridenpsu.R
import uk.znik.ridenpsu.net.Limits
import uk.znik.ridenpsu.net.Sample
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

private val SPANS = listOf(600.0 to R.string.range_10min, 3600.0 to R.string.range_1h, 86400.0 to R.string.range_24h)

@Composable
fun ChartsTab(state: PsuState, model: PsuViewModel) {
    var span by rememberSaveable { mutableIntStateOf(0) }
    val coarse = span == 2
    WhileVisible(coarse) { model.pollChart(coarse) }
    val fine by model.fine.collectAsStateWithLifecycle()
    val day by model.coarse.collectAsStateWithLifecycle()
    val data = if (coarse) day else fine
    val (seconds, _) = SPANS[span]
    val limits = state.info?.limits ?: Limits()
    val signals = LocalSignals.current

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SPANS.forEachIndexed { i, (_, title) -> FilterChip(span == i, { span = i }, { Text(stringResource(title)) }) }
    }
    val samples = data.samples.filter { data.now - it.time <= seconds }
    when {
        data.off -> Text(stringResource(R.string.chart_off))
        data.loaded && samples.none { it.voltage != null } -> Text(stringResource(R.string.chart_empty))
        data.loaded -> {
            // A gap (keypad released, dongle off) longer than this isn't bridged by a line.
            val gap = if (coarse) 700.0 else 30.0
            LineChart(stringResource(R.string.voltage), "V", decimals(limits.voltageStep), signals.voltage, samples, data.now, seconds, gap, Sample::voltage, Sample::voltageRange)
            LineChart(stringResource(R.string.current), "A", decimals(limits.currentStep), signals.current, samples, data.now, seconds, gap, Sample::current, Sample::currentRange)
            LineChart(stringResource(R.string.power), "W", 2, signals.power, samples, data.now, seconds, gap, Sample::power, Sample::powerRange)
        }
    }
}

/** A round axis from below [low] to above [high] with about 4 steps: first line, last line, step. */
internal fun axis(low: Double, high: Double): Triple<Double, Double, Double> {
    val range = (high - low).coerceAtLeast(0.05)
    val raw = range / 4
    val base = 10.0.pow(floor(log10(raw)))
    val step = listOf(1.0, 2.0, 5.0, 10.0).first { it * base >= raw * 0.999 } * base
    val first = floor(low / step + 1e-6).coerceAtLeast(0.0) * step
    var last = ceil(high / step - 1e-6) * step
    if (last <= first) last = first + step
    return Triple(first, last, step)
}

@Composable
private fun LineChart(
    title: String, unit: String, decimals: Int, color: Color, samples: List<Sample>, now: Double, seconds: Double, gap: Double,
    value: (Sample) -> Double?, range: (Sample) -> Pair<Double, Double>?,
) {
    val low = samples.mapNotNull { range(it)?.first ?: value(it) }.minOrNull() ?: return
    val high = samples.mapNotNull { range(it)?.second ?: value(it) }.maxOrNull() ?: return
    val measurer = rememberTextMeasurer()
    val small = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val grid = MaterialTheme.colorScheme.outlineVariant
    val summary = stringResource(R.string.chart_span, quantity(low, decimals, unit), quantity(high, decimals, unit))
    val start = stringResource(R.string.ago, stringResource(SPANS.first { it.first == seconds }.second))
    val end = stringResource(R.string.now)
    Section(null) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Text(title, color = color, style = MaterialTheme.typography.titleSmall)
            Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Canvas(Modifier.fillMaxWidth().height(150.dp).semantics { contentDescription = "$title: $summary" }) {
            val (bottom, top, step) = axis(low, high)
            val digits = decimals(step)
            val lines = generateSequence(0) { it + 1 }.map { bottom + it * step }.takeWhile { it <= top + step / 2 }.toList()
            val labels = lines.map { measurer.measure(number(it, digits), small) }
            val left = labels.maxOf { it.size.width } + 6.dp.toPx()
            val lineHeight = labels.first().size.height
            val plotTop = lineHeight / 2f
            val plotBottom = size.height - lineHeight * 1.7f
            fun x(t: Double) = (left + (size.width - left) * (1 - (now - t) / seconds)).toFloat()
            fun y(v: Double) = (plotBottom - (plotBottom - plotTop) * (v - bottom) / (top - bottom)).toFloat()
            lines.forEachIndexed { i, v ->
                drawLine(grid, Offset(left, y(v)), Offset(size.width, y(v)), 1.dp.toPx())
                drawText(labels[i], topLeft = Offset(left - 6.dp.toPx() - labels[i].size.width, y(v) - lineHeight / 2f))
            }
            val endText = measurer.measure(end, small)
            drawText(measurer.measure(start, small), topLeft = Offset(left, size.height - lineHeight))
            drawText(endText, topLeft = Offset(size.width - endText.size.width, size.height - lineHeight))

            // Pieces without gaps.
            val pieces = mutableListOf<MutableList<Sample>>()
            for (s in samples) {
                if (value(s) == null) continue
                val last = pieces.lastOrNull()?.last()
                if (last == null || s.time - last.time > gap) pieces.add(mutableListOf(s)) else pieces.last().add(s)
            }
            for (piece in pieces) {
                if (piece.all { range(it) != null }) {
                    val band = Path()
                    piece.forEachIndexed { i, s ->
                        val p = Offset(x(s.time), y(range(s)!!.second))
                        if (i == 0) band.moveTo(p.x, p.y) else band.lineTo(p.x, p.y)
                    }
                    piece.asReversed().forEach { band.lineTo(x(it.time), y(range(it)!!.first)) }
                    band.close()
                    drawPath(band, color.copy(alpha = 0.22f))
                }
                if (piece.size == 1) {
                    drawCircle(color, 2.dp.toPx(), Offset(x(piece[0].time), y(value(piece[0])!!)))
                    continue
                }
                val path = Path()
                piece.forEachIndexed { i, s ->
                    if (i == 0) path.moveTo(x(s.time), y(value(s)!!)) else path.lineTo(x(s.time), y(value(s)!!))
                }
                drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}
