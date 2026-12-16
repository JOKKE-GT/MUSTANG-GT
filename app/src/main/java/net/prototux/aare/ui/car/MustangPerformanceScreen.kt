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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.car.LivePerformance
import net.prototux.aare.car.METRIC_HP_PER_KW
import net.prototux.aare.car.PerformancePeaks
import net.prototux.aare.car.PerformanceTelemetry
import net.prototux.aare.car.TripSummary
import net.prototux.aare.car.TripPoint
import net.prototux.aare.ui.theme.LocalCarDimens
import kotlin.math.roundToInt

private val background = Color(0xFF090B0D)
private val panel = Color(0xFF171B20)
private val orange = Color(0xFFFF842C)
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
                TripPanel(if (sim) demo.records.trip else live.trip, measured, calculated)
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
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            AttitudePlot(sample.pitchDeg, front = false)
                            Text("Pitch", color = muted, style = MaterialTheme.typography.labelSmall)
                        }
                        Column(Modifier.weight(1f)) {
                            AttitudePlot(sample.rollDeg, front = true)
                            Text("Roll", color = muted, style = MaterialTheme.typography.labelSmall)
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
    Canvas(Modifier.fillMaxWidth().height(184.dp)) {
        val radius = size.minDimension * 0.44f
        val line = muted.copy(alpha = 0.35f)
        drawCircle(orange.copy(alpha = 0.08f), radius, center)
        for (fraction in listOf(0.25f, 0.5f, 0.75f, 1f)) {
            val ringColor = if (fraction == 1f) orange.copy(alpha = 0.85f) else line
            drawCircle(ringColor, radius * fraction, center, style = Stroke(if (fraction == 1f) 2.dp.toPx() else 1.dp.toPx()))
        }
        drawLine(line, center - Offset(radius, 0f), center + Offset(radius, 0f))
        drawLine(line, center - Offset(0f, radius), center + Offset(0f, radius))
        when {
            longitudinal != null && lateral != null -> {
                val point = Offset(x, -y)
                val limited = point / maxOf(1f, point.getDistance())
                val marker = center + limited * radius
                drawCircle(orange.copy(alpha = 0.16f), 14.dp.toPx(), marker)
                drawCircle(orange.copy(alpha = 0.38f), 9.dp.toPx(), marker)
                drawCircle(orange, 5.dp.toPx(), marker)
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
internal fun CompassPlot(heading: Float?, diameter: androidx.compose.ui.unit.Dp = 100.dp) {
    val valid = heading?.takeIf { it.isFinite() && it >= 0f && it <= 360f }
    Box(Modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.minDimension * 0.46f
            drawCircle(panel, radius)
            drawCircle(orange.copy(alpha = 0.75f), radius, style = Stroke(1.dp.toPx()))
            repeat(24) { i ->
                val angle = Math.toRadians(i * 15.0)
                val d = Offset(kotlin.math.sin(angle).toFloat(), -kotlin.math.cos(angle).toFloat())
                drawLine(muted.copy(alpha = 0.55f), center + d * radius * 0.84f,
                    center + d * radius * 0.93f, 1.dp.toPx())
            }
            if (valid != null) {
                val r = Math.toRadians(valid.toDouble())
                val d = Offset(kotlin.math.sin(r).toFloat(), -kotlin.math.cos(r).toFloat())
                val side = Offset(-d.y, d.x)
                val needle = androidx.compose.ui.graphics.Path().apply {
                    moveTo(center.x + d.x * radius * 0.55f, center.y + d.y * radius * 0.55f)
                    lineTo(center.x + side.x * radius * 0.13f, center.y + side.y * radius * 0.13f)
                    lineTo(center.x - side.x * radius * 0.13f, center.y - side.y * radius * 0.13f)
                    close()
                }
                drawLine(muted, center, center - d * radius * 0.48f, 2.dp.toPx())
                drawPath(needle, orange)
                drawCircle(Color.White, 2.dp.toPx(), center)
            }
        }
        val labelStyle = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
        Text("N", Modifier.align(Alignment.TopCenter).padding(top = diameter * 0.11f), color = orange, style = labelStyle)
        Text("O", Modifier.align(Alignment.CenterEnd).padding(end = diameter * 0.12f), color = Color.White, style = labelStyle)
        Text("Z", Modifier.align(Alignment.BottomCenter).padding(bottom = diameter * 0.11f), color = Color.White, style = labelStyle)
        Text("W", Modifier.align(Alignment.CenterStart).padding(start = diameter * 0.12f), color = Color.White, style = labelStyle)
        if (valid == null) Text("—", color = muted, style = labelStyle)
    }
}

/** Stylised Mach-E GT attitude, not a road-grade measurement. */
@Composable
private fun AttitudePlot(degrees: Float?, front: Boolean) {
    val valid = degrees?.takeIf { it.isFinite() && it in -180f..180f }
    val angle by animateFloatAsState(valid?.coerceIn(-30f, 30f) ?: 0f, tween(240), label = "attitude")
    Box(Modifier.fillMaxWidth().height(132.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val scale = minOf(size.width / 2.8f, size.height / 2.6f)
            if (scale <= 0f) return@Canvas
            // Front view: approximate 1.25:1 width-to-height, rather than a flattened silhouette.
            fun p(x: Float, y: Float) = center + Offset(x * scale, y * scale)
            fun shape(color: Color, vararg points: Pair<Float, Float>) {
                val path = androidx.compose.ui.graphics.Path().apply {
                    points.forEachIndexed { i, (x,y) ->
                        val q = p(x,y)
                        if (i == 0) moveTo(q.x,q.y) else lineTo(q.x,q.y)
                    }
                    close()
                }
                drawPath(path,color)
            }
            drawLine(muted.copy(alpha = 0.55f), p(-1.22f,0f), p(1.22f,0f), 1.dp.toPx())
            for (tick in -30..30 step 10) {
                val rad = Math.toRadians(tick.toDouble())
                val d = Offset(kotlin.math.sin(rad).toFloat(), -kotlin.math.cos(rad).toFloat())
                drawLine(if (tick == 0) orange else muted, center + d * scale * 0.82f,
                    center + d * scale * 0.98f, 1.dp.toPx())
            }
            if (valid != null) {
                rotate(if (front) angle else -angle, center) {
                    // Preserve a taller front profile while keeping the rotation pivot fixed.
                    val frontHeight = 1.65f
                    fun p(x: Float, y: Float) = center + Offset(x * scale, y * scale * if (front) frontHeight else 1f)
                    fun shape(color: Color, vararg points: Pair<Float, Float>) {
                        val path = androidx.compose.ui.graphics.Path().apply {
                            points.forEachIndexed { i, (x, y) ->
                                val q = p(x, y)
                                if (i == 0) moveTo(q.x, q.y) else lineTo(q.x, q.y)
                            }
                            close()
                        }
                        drawPath(path, color)
                    }
                    // Layered bodywork highlights retain the approved silhouette and pivot.
                    val paint = Color(0xFF687B89)
                    val highlight = Color(0xFF9BAEBB)
                    val shadow = Color(0xFF354854)
                    val glass = Color(0xFF182A36)
                    if (front) {
                        for (x in listOf(-0.77f,0.77f)) {
                            drawRoundRect(background, p(x-0.13f,0.04f), Size(scale*0.26f,scale*0.36f*frontHeight),
                                androidx.compose.ui.geometry.CornerRadius(scale*0.05f))
                        }
                        shape(paint,-0.98f to 0.24f,-0.99f to -0.07f,-0.85f to -0.23f,-0.58f to -0.30f,
                            -0.39f to -0.57f,0.39f to -0.57f,0.58f to -0.30f,0.85f to -0.23f,0.99f to -0.07f,0.98f to 0.24f)
                        shape(shadow,-0.98f to 0.12f,0.98f to 0.12f,0.98f to 0.24f,-0.98f to 0.24f)
                        shape(highlight,-0.85f to -0.23f,-0.58f to -0.30f,0.58f to -0.30f,0.85f to -0.23f,0.52f to -0.17f,-0.52f to -0.17f)
                        shape(glass,-0.49f to -0.30f,-0.34f to -0.51f,0.34f to -0.51f,0.49f to -0.30f)
                        shape(background,-0.52f to -0.12f,0.52f to -0.12f,0.43f to 0.12f,-0.43f to 0.12f)
                        shape(background,-0.75f to 0.16f,0.75f to 0.16f,0.63f to 0.25f,-0.63f to 0.25f)
                        for (sign in listOf(-1f,1f)) {
                            drawLine(Color.White,p(sign*0.87f,-0.16f),p(sign*0.56f,-0.10f),3.dp.toPx())
                            for (i in 0..2) drawLine(Color.White,p(sign*(0.62f+i*0.07f),-0.10f),
                                p(sign*(0.62f+i*0.07f),-0.04f),1.dp.toPx())
                        }
                    } else {
                        shape(paint,-1.12f to 0.19f,-1.12f to -0.04f,-0.98f to -0.23f,-0.67f to -0.34f,
                            -0.38f to -0.56f,0.13f to -0.57f,0.49f to -0.33f,0.92f to -0.22f,
                            1.12f to -0.08f,1.10f to 0.19f)
                        shape(shadow,-1.10f to 0.09f,1.10f to 0.09f,1.10f to 0.19f,-1.12f to 0.19f)
                        shape(highlight,-0.98f to -0.23f,-0.67f to -0.34f,0.49f to -0.33f,0.92f to -0.22f,0.55f to -0.17f,-0.85f to -0.17f)
                        shape(glass,-0.75f to -0.32f,-0.36f to -0.51f,0.10f to -0.51f,0.39f to -0.32f)
                        drawLine(background,p(-0.05f,-0.51f),p(-0.05f,-0.31f),3.dp.toPx())
                        drawLine(shadow,p(-0.05f,-0.30f),p(-0.05f,0.09f),1.dp.toPx())
                        drawLine(shadow,p(0.39f,-0.31f),p(0.48f,0.09f),1.dp.toPx())
                        drawLine(highlight,p(-0.28f,-0.19f),p(-0.12f,-0.19f),1.dp.toPx())
                        drawLine(highlight,p(0.13f,-0.19f),p(0.29f,-0.19f),1.dp.toPx())
                        drawLine(background,p(-0.92f,0.15f),p(0.94f,0.15f),3.dp.toPx())
                        drawLine(Color.White,p(0.83f,-0.19f),p(1.07f,-0.10f),3.dp.toPx())
                        drawLine(Color(0xFFFF5353),p(-1.06f,-0.17f),p(-0.91f,-0.17f),3.dp.toPx())
                        for (x in listOf(-0.72f,0.72f)) {
                            drawCircle(background,scale*0.25f,p(x,0.18f))
                            drawCircle(muted,scale*0.16f,p(x,0.18f),style=Stroke(2.dp.toPx()))
                            for (i in 0..4) {
                                val rad = Math.toRadians(i*72.0)
                                val d = Offset(kotlin.math.cos(rad).toFloat(),kotlin.math.sin(rad).toFloat())
                                drawLine(muted,p(x,0.18f),p(x,0.18f)+d*scale*0.14f,1.5.dp.toPx())
                            }
                        }
                    }
                }
            }
        }
        Text(valid?.let { "${formatMeasurement(it, 1)}°" } ?: "—",
            Modifier.align(Alignment.BottomCenter), color = if (valid == null) muted else orange,
            style = MaterialTheme.typography.labelLarge)
        Text("−30°   0°   +30°", Modifier.align(Alignment.TopCenter), color = muted,
            style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun PowerPanel(sample: PerformanceTelemetry, peaks: PerformancePeaks, source: String) {
    PerformancePanel(R.string.mustang_power) {
        Readout(R.string.mustang_drive_power, sample.powerKw, "kW", source, peak = peaks.powerKw)
        Readout(R.string.mustang_metric_hp, sample.powerKw?.times(METRIC_HP_PER_KW),
            stringResource(R.string.mustang_hp_unit), source, peak = peaks.powerKw?.times(METRIC_HP_PER_KW))
        PowerDial(sample.powerKw, 350f, orange)
        Readout(R.string.mustang_regeneration, sample.regenerationKw, "kW", source, peak = peaks.regenerationKw)
        PowerDial(sample.regenerationKw, 120f, Color(0xFF4DD9A0))
        if (sample.powerKw == null && sample.regenerationKw == null) {
            Text(stringResource(R.string.mustang_power_unavailable), color = muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun PowerDial(value: Float?, fullScale: Float, accent: Color) {
    val fraction by animateFloatAsState(value?.div(fullScale)?.coerceIn(0f, 1f) ?: 0f, tween(240), label = "power")
    Canvas(Modifier.fillMaxWidth().height(100.dp)) {
        // Semicircle fits both a narrow phone and a wide tablet column.
        val stroke = 8.dp.toPx()
        val radius = minOf((size.width - stroke) / 2f, size.height - stroke * 2f).coerceAtLeast(0f)
        if (radius <= 0f) return@Canvas
        val pivot = Offset(center.x, size.height - stroke)
        val topLeft = pivot - Offset(radius, radius)
        val bounds = Size(radius * 2f, radius * 2f)
        drawArc(muted.copy(alpha = 0.24f), 180f, 180f, false, topLeft, bounds, style = Stroke(stroke))
        for (i in 0..10) {
            val angle = Math.toRadians(180.0 + 18.0 * i)
            val direction = Offset(kotlin.math.cos(angle).toFloat(), kotlin.math.sin(angle).toFloat())
            drawLine(muted.copy(alpha = 0.55f), pivot + direction * (radius * 0.76f),
                pivot + direction * (radius * 0.88f), 1.dp.toPx())
        }
        // Never render a needle or active arc for missing telemetry.
        if (value != null) {
            drawArc(accent, 180f, 180f * fraction, false, topLeft, bounds, style = Stroke(stroke))
            val angle = Math.toRadians(180.0 + 180.0 * fraction)
            val direction = Offset(kotlin.math.cos(angle).toFloat(), kotlin.math.sin(angle).toFloat())
            drawLine(accent, pivot, pivot + direction * (radius * 0.67f), 3.dp.toPx())
            drawCircle(accent, 4.dp.toPx(), pivot)
        }
    }
}

@Composable
private fun Timing(label: Int, timing: DemoTiming) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(stringResource(label), color = Color.White)
        Column(horizontalAlignment = Alignment.End) {
            Text(timing.bestSeconds?.let { stringResource(R.string.mustang_best_time, it) } ?: "—", color = Color.White,
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (timing.running) Text(stringResource(R.string.mustang_timing), color = orange, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun TripPanel(trip: TripSummary, source: String, calculated: String) {
    val latest = trip.points.lastOrNull()
    val duration = trip.observedMillis / 1000
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(panel).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Trip & Energy", color = orange, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Snelheid · 60 s", color = Color.White, style = MaterialTheme.typography.labelLarge)
        TripGraph(trip.points, false)
        val peak = trip.points.mapNotNull { it.speed }.maxOrNull()
        Text(peak?.let { "Piek 60 s: ${it.roundToInt()} km/h" } ?: "Piek 60 s: —",
            color = Color(0xFFFF5353), style = MaterialTheme.typography.labelSmall)
        Text("Gem. ${trip.averageSpeed?.let { "%.1f".format(it) } ?: "—"} km/h",
            color = Color.White, style = MaterialTheme.typography.titleMedium)
        Text("Top ${trip.topSpeed?.roundToInt()?.toString() ?: "—"} km/h",
            color = Color(0xFFFF5353), style = MaterialTheme.typography.titleMedium)
        Text("Afstand: ${if (trip.observedMillis > 0) "%.2f".format(trip.distanceKm) else "—"} km",
            color = Color.White)
        Text("Gemeten tijd: ${if (trip.observedMillis > 0) "%d:%02d".format(duration / 60, duration % 60) else "—"}",
            color = Color.White)
        Text(calculated, color = muted, style = MaterialTheme.typography.labelSmall)
        Text("Vermogen / recuperatie · 60 s · kW", color = Color.White, style = MaterialTheme.typography.labelLarge)
        TripGraph(trip.points, true)
        Text("Oranje: aandrijving · groen: recuperatie", color = muted, style = MaterialTheme.typography.labelSmall)
        Text("Aandrijving ${latest?.power?.roundToInt()?.toString() ?: "—"} kW · Recuperatie ${latest?.regen?.roundToInt()?.toString() ?: "—"} kW",
            color = Color.White, style = MaterialTheme.typography.bodySmall)
        Text(source, color = muted, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun TripGraph(points: List<TripPoint>, energy: Boolean) {
    val green = Color(0xFF4DD9A0)
    val red = Color(0xFFFF5353)
    val hasData = points.any { if (energy) it.power != null || it.regen != null else it.speed != null }
    Box(Modifier.fillMaxWidth().height(100.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val left = 5.dp.toPx()
            val right = size.width - left
            val top = left
            val bottom = size.height - left
            if (right <= left || bottom <= top) return@Canvas
            val end = points.lastOrNull()?.atMillis ?: 0L
            val start = end - 60000L
            val baseline = if (energy) (top + bottom) / 2f else bottom
            val maxSpeed = maxOf(1f, points.mapNotNull { it.speed }.maxOrNull() ?: 1f)
            val maxPower = maxOf(1f, points.mapNotNull { it.power }.maxOrNull() ?: 1f,
                points.mapNotNull { it.regen }.maxOrNull() ?: 1f)
            fun x(p: TripPoint) = left + (right-left) * ((p.atMillis-start)/60000f).coerceIn(0f,1f)
            for (i in 0..4) {
                val y = top + (bottom-top)*i/4f
                drawLine(muted.copy(alpha=0.15f), Offset(left,y), Offset(right,y))
            }
            drawLine(muted.copy(alpha=0.55f), Offset(left,baseline), Offset(right,baseline))
            fun y(v: Float, negative: Boolean): Float =
                if (energy) baseline + (if (negative) 1f else -1f) * v/maxPower*(bottom-top)/2f
                else bottom - v/maxSpeed*(bottom-top)
            fun series(color: Color, negative: Boolean, get: (TripPoint)->Float?) {
                points.zipWithNext().forEach { (a,b) ->
                    val av = get(a)
                    val bv = get(b)
                    if (av != null && bv != null && b.atMillis-a.atMillis in 1..2500) {
                        val ax=x(a); val bx=x(b); val ay=y(av,negative); val by=y(bv,negative)
                        val area=androidx.compose.ui.graphics.Path().apply {
                            moveTo(ax,baseline); lineTo(ax,ay); lineTo(bx,by); lineTo(bx,baseline); close()
                        }
                        drawPath(area,color.copy(alpha=0.20f))
                        drawLine(color,Offset(ax,ay),Offset(bx,by),2.dp.toPx())
                    }
                }
            }
            if (energy) {
                series(orange,false) { it.power }
                series(green,true) { it.regen }
            } else {
                series(orange,false) { it.speed }
                val peak = points.filter { it.speed != null }.maxByOrNull { it.speed ?: 0f }
                if (peak != null) peak.speed?.let { drawCircle(red,4.dp.toPx(),Offset(x(peak),y(it,false))) }
            }
        }
        if (!hasData) Text("—", color = muted)
    }
}
