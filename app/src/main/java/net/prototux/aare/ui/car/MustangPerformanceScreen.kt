package net.prototux.aare.ui.car

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.car.LivePerformance
import net.prototux.aare.car.METRIC_HP_PER_KW
import net.prototux.aare.car.PerformancePeaks
import net.prototux.aare.car.PerformanceTelemetry
import net.prototux.aare.ui.theme.LocalCarDimens
import kotlin.math.roundToInt

private val background = Color(0xFF101214)
private val panel = Color(0xFF1E2226)
private val orange = Color(0xFFFFA457)
private val muted = Color(0xFFBFC5CD)

@Composable
internal fun MustangPerformanceScreen(
    live: LivePerformance,
    onBack: () -> Unit,
    onResetLive: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val demo = LocalMustangDemo.current
    val sim = demo?.sample != null
    val sample = demo?.sample?.telemetry ?: live.sample
    val peaks = if (sim) demo.records.peaks else live.peaks
    val measured = stringResource(if (sim) R.string.mustang_simulated else R.string.mustang_measured)
    val calculated = stringResource(if (sim) R.string.mustang_simulated else R.string.mustang_calculated)

    BoxWithConstraints(modifier.fillMaxSize().background(background)) {
        val wide = maxWidth >= 680.dp
        Column(
            Modifier.fillMaxSize().padding(top = if (sim) 34.dp else 0.dp)
                .verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PerformanceButton(onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.mustang_back), tint = orange)
                }
                Column(Modifier.weight(1f)) {
                    Text("MUSTANG GT", color = orange, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    Text(stringResource(R.string.mustang_performance), color = Color.White,
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (sim || demo == null) {
                    PerformanceButton(if (sim) demo.reset else onResetLive) {
                        val reset = stringResource(R.string.mustang_reset)
                        if (wide) Text(reset, color = orange)
                        else Icon(Icons.Rounded.RestartAlt, contentDescription = reset, tint = orange)
                    }
                }
            }
            if (demo != null) {
                PerformanceButton(demo.toggle, Modifier.fillMaxWidth()) {
                    Text(stringResource(if (sim) R.string.mustang_stop_demo else R.string.mustang_start_demo), color = orange)
                }
            }

            val motion: @Composable ColumnScope.() -> Unit = {
                PerformancePanel(R.string.mustang_g_force) {
                    GPlot(sample.longitudinalG, sample.lateralG)
                    Readout(R.string.mustang_longitudinal, sample.longitudinalG, "g", calculated, 2, peaks.longitudinalG)
                    Readout(R.string.mustang_lateral, sample.lateralG, "g", calculated, 2, peaks.lateralG)
                    Readout(R.string.mustang_speed, sample.speedKmh, "km/h", measured, peak = peaks.speedKmh)
                }
                PerformancePanel(R.string.mustang_acceleration) {
                    if (sim) {
                        Timing(R.string.mustang_0_100, demo.records.zeroToHundred)
                        Timing(R.string.mustang_80_120, demo.records.eightyToOneTwenty)
                    } else {
                        Text(stringResource(R.string.mustang_acceleration_demo_only), color = muted)
                        Timing(R.string.mustang_0_100, DemoTiming())
                        Timing(R.string.mustang_80_120, DemoTiming())
                    }
                }
            }
            val instruments: @Composable ColumnScope.() -> Unit = {
                PowerPanel(sample, peaks, measured)
                PerformancePanel(R.string.mustang_orientation) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        CompassPlot(sample.headingDeg)
                        Column {
                            Readout(R.string.mustang_heading, sample.headingDeg, "°", measured)
                            Readout(R.string.mustang_altitude, sample.altitudeMeters, "m", measured)
                        }
                    }
                    Readout(R.string.mustang_grade, sample.gradePercent, "%", calculated, 1)
                    Readout(R.string.mustang_pitch, sample.pitchDeg, "°", measured, 1)
                    Readout(R.string.mustang_roll, sample.rollDeg, "°", measured, 1)
                }
            }
            if (wide) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp), content = motion)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp), content = instruments)
                }
            } else {
                motion()
                instruments()
            }
        }
    }
}

@Composable
private fun PerformanceButton(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier.heightIn(min = LocalCarDimens.current.touchTarget).clip(shape).background(panel)
            .carClickable(shape, onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun PerformancePanel(title: Int, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(panel).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(title), color = orange, style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun Readout(label: Int, value: Float?, unit: String, source: String, decimals: Int = 0, peak: Float? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(label), color = Color.White, style = MaterialTheme.typography.bodyMedium)
            if (value != null || peak != null) Text(source, color = muted, style = MaterialTheme.typography.labelSmall)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                value?.let { "${formatMeasurement(it, decimals)} $unit" } ?: "—",
                color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            )
            if (peak != null) Text(stringResource(R.string.mustang_max_value, formatMeasurement(peak, decimals), unit),
                color = muted, style = MaterialTheme.typography.labelSmall)
        }
    }
}

private fun formatMeasurement(value: Float, decimals: Int) =
    if (decimals == 0) value.roundToInt().toString() else "%.${decimals}f".format(value)

@Composable
private fun GPlot(longitudinal: Float?, lateral: Float?) {
    val x by animateFloatAsState(lateral?.coerceIn(-1f, 1f) ?: 0f, tween(240), label = "lateral g")
    val y by animateFloatAsState(longitudinal?.coerceIn(-1f, 1f) ?: 0f, tween(240), label = "longitudinal g")
    Canvas(Modifier.fillMaxWidth().height(126.dp)) {
        val radius = size.minDimension * 0.44f
        val line = muted.copy(alpha = 0.35f)
        for (fraction in listOf(0.5f, 1f)) {
            drawCircle(line, radius * fraction, center, style = Stroke(1.dp.toPx()))
        }
        drawLine(line, center - Offset(radius, 0f), center + Offset(radius, 0f))
        drawLine(line, center - Offset(0f, radius), center + Offset(0f, radius))
        when {
            longitudinal != null && lateral != null -> {
                val point = Offset(x, -y)
                val limited = point / maxOf(1f, point.getDistance())
                drawCircle(orange, 6.dp.toPx(), center + limited * radius)
            }
            longitudinal != null -> {
                val p = center - Offset(0f, y * radius)
                drawLine(orange, p - Offset(7.dp.toPx(), 0f), p + Offset(7.dp.toPx(), 0f), 3.dp.toPx())
            }
            lateral != null -> {
                val p = center + Offset(x * radius, 0f)
                drawLine(orange, p - Offset(0f, 7.dp.toPx()), p + Offset(0f, 7.dp.toPx()), 3.dp.toPx())
            }
        }
    }
}

@Composable
private fun CompassPlot(heading: Float?) {
    Box(Modifier.size(62.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.minDimension * 0.44f
            drawCircle(muted.copy(alpha = 0.45f), radius, style = Stroke(1.dp.toPx()))
            if (heading != null) rotateHeading(heading, radius)
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.rotateHeading(heading: Float, radius: Float) {
    val r = Math.toRadians(heading.toDouble())
    val tip = center + Offset(kotlin.math.sin(r).toFloat(), -kotlin.math.cos(r).toFloat()) * radius
    drawLine(orange, center, tip, 3.dp.toPx())
    drawCircle(orange, 3.dp.toPx(), tip)
}

@Composable
private fun PowerPanel(sample: PerformanceTelemetry, peaks: PerformancePeaks, source: String) {
    PerformancePanel(R.string.mustang_power) {
        Readout(R.string.mustang_drive_power, sample.powerKw, "kW", source, peak = peaks.powerKw)
        Readout(R.string.mustang_metric_hp, sample.powerKw?.times(METRIC_HP_PER_KW),
            stringResource(R.string.mustang_hp_unit), source, peak = peaks.powerKw?.times(METRIC_HP_PER_KW))
        PowerBar(sample.powerKw, 350f)
        Readout(R.string.mustang_regeneration, sample.regenerationKw, "kW", source, peak = peaks.regenerationKw)
        PowerBar(sample.regenerationKw, 120f)
        if (sample.powerKw == null && sample.regenerationKw == null) {
            Text(stringResource(R.string.mustang_power_unavailable), color = muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun PowerBar(value: Float?, fullScale: Float) {
    val fraction by animateFloatAsState(value?.div(fullScale)?.coerceIn(0f, 1f) ?: 0f, tween(240), label = "power")
    Canvas(Modifier.fillMaxWidth().height(7.dp)) {
        drawRect(muted.copy(alpha = 0.25f))
        if (value != null) drawRect(orange, size = size.copy(width = size.width * fraction))
    }
}

@Composable
private fun Timing(label: Int, timing: DemoTiming) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(stringResource(label), color = Color.White)
        Column(horizontalAlignment = Alignment.End) {
            Text(timing.bestSeconds?.let { stringResource(R.string.mustang_best_time, it) } ?: "—", color = Color.White)
            if (timing.running) Text(stringResource(R.string.mustang_timing), color = orange, style = MaterialTheme.typography.labelSmall)
        }
    }
}
