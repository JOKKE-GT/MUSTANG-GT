package net.prototux.aare.ui.car

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.foundation.Image
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import net.prototux.aare.car.CarData
import kotlin.math.roundToInt
import kotlin.math.abs

internal data class MustangDemoControls(
    val sample: MustangDemoSample?,
    val records: MustangDemoRecords,
    val toggle: () -> Unit,
    val reset: () -> Unit,
)

internal val LocalMustangDemo = compositionLocalOf<MustangDemoControls?> { null }

/** Only CarPreviewActivity installs this provider. The real car runtime defaults to no demo. */
@Composable
internal fun MustangDemoPreview(content: @Composable () -> Unit) {
    val car by CarData.state.collectAsState()
    var enabled by remember(car.connectionId) { mutableStateOf(false) }
    var sample by remember(car.connectionId) { mutableStateOf<MustangDemoSample?>(null) }
    var records by remember(car.connectionId) { mutableStateOf(MustangDemoRecords()) }
    var recorder by remember(car.connectionId) { mutableStateOf(MustangDemoRecorder()) }
    val session = car.connectionId
    fun demoAllowed() = CarData.state.value.let { !it.connected && it.connectionId == session }
    LaunchedEffect(enabled, car.connected, session) {
        if (enabled && demoAllowed()) {
            var step = 1
            while (true) {
                delay(DEMO_INTERVAL_MS)
                if (!demoAllowed()) break
                val next = mustangDemoSample(step++, SystemClock.elapsedRealtime())
                sample = next
                records = recorder.record(next)
            }
        }
    }
    val controls = if (car.connected) null else MustangDemoControls(
        sample = sample.takeIf { enabled },
        records = records,
        toggle = {
            if (demoAllowed()) {
                enabled = !enabled
                recorder = MustangDemoRecorder()
                val initial = if (enabled) mustangDemoSample(0, SystemClock.elapsedRealtime()) else null
                sample = initial
                records = initial?.let(recorder::record) ?: MustangDemoRecords()
            }
        },
        reset = {
            if (enabled && demoAllowed()) {
                recorder = MustangDemoRecorder()
                records = MustangDemoRecords()
            }
        },
    )
    CompositionLocalProvider(LocalMustangDemo provides controls) {
        MustangDemoFrame(content)
    }
}

@Composable
internal fun MustangDemoFrame(content: @Composable () -> Unit) {
    val demo = LocalMustangDemo.current
    Box(Modifier.fillMaxSize()) {
        content()
        if (demo?.sample != null) {
            Text("DEMO", Modifier.align(Alignment.TopCenter).systemBarsPadding()
                .padding(top = 4.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF21170E))
                .padding(horizontal = 12.dp, vertical = 4.dp),
                color = Color(0xFFFFB85C), style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold)
        }
    }
}

/**
 * Estimate longitudinal acceleration from two consecutive, time-stamped vehicle speed readings.
 * No synthetic values are written to CarData; stale or invalid readings extinguish the accent.
 */
@Composable
private fun untamedAccelerationG(): Float {
    val car by CarData.state.collectAsState()
    val demo = LocalMustangDemo.current.takeUnless { car.connected }?.sample
    val current = car.speed.takeIf { car.connected }
    var previous by remember(car.connected) { mutableStateOf<CarData.Timed<CarData.Speed>?>(null) }
    var acceleration by remember(car.connected) { mutableStateOf(0f) }
    LaunchedEffect(car.connected, current) {
        val old = previous
        val dt = if (old != null && current != null) (current.atMillis - old.atMillis) / 1000f else 0f
        val fresh = current != null && System.currentTimeMillis() - current.atMillis in 0L..2000L
        acceleration = if (fresh && current != null && old != null && dt in 0.1f..2f &&
            current.value.metersPerSecond.isFinite() && old.value.metersPerSecond.isFinite() &&
            current.value.metersPerSecond >= 0f && old.value.metersPerSecond >= 0f) {
            ((current.value.metersPerSecond - old.value.metersPerSecond) / dt / 9.81f).coerceIn(-1.5f, 1.5f)
        } else 0f
        previous = current
        delay(2000)
        acceleration = 0f
    }
    return demo?.accelerationG ?: acceleration
}

@Composable
private fun UntamedAccent(accelerationG: Float, mirrored: Boolean, modifier: Modifier = Modifier) {
    val progress by animateFloatAsState(
        targetValue = (abs(accelerationG) / 0.8f).coerceIn(0f, 1f),
        animationSpec = tween(300), label = "untamedAcceleration"
    )
    Canvas(modifier.height(23.dp)) {
        fun x(fraction: Float) = size.width * if (mirrored) 1f - fraction else fraction
        repeat(3) { i ->
            val y = size.height * (0.32f + i * 0.29f)
            val start = 0.04f + i * 0.08f
            val bend = 0.70f + i * 0.04f
            val end = bend + 0.12f
            val rise = size.height * 0.24f
            val track = Path().apply {
                moveTo(x(start), y)
                lineTo(x(bend), y)
                lineTo(x(end), y - rise)
            }
            drawPath(track, Color(0xFF70412A), style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
            if (progress > 0f) {
                val litEnd = start + (end - start) * progress
                val lit = Path().apply {
                    moveTo(x(start), y)
                    lineTo(x(minOf(litEnd, bend)), y)
                    if (litEnd > bend) lineTo(x(litEnd), y - rise * (litEnd - bend) / (end - bend))
                }
                drawPath(lit, Color(0xFFFF963F), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
            }
        }
    }
}

/** Live readings by default. Explicitly labelled simulation exists only in disconnected preview. */
@Composable
internal fun MustangWidget(modifier: Modifier = Modifier) {
    val car by CarData.state.collectAsState()
    val demo = LocalMustangDemo.current.takeUnless { car.connected }
    val percent = demo?.sample?.percent ?: if (car.connected) car.energyModel?.value?.batteryPercent
        ?.takeIf { it.isFinite() && it in 0f..100f } else null
    val accelerationG = untamedAccelerationG()
    val range = demo?.sample?.rangeKm ?: if (car.connected) car.fuel?.value?.rangeKm?.takeIf { it >= 0 } else null
    Column(
        modifier.width(202.dp).clip(RoundedCornerShape(12.dp))
            .background(Color(0xE61A2028)).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text("MUSTANG GT", color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
            if (demo != null) {
                Text(if (demo.sample != null) "DEMO STOP" else "DEMO START",
                    modifier = Modifier.clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF49321D)).carClickable(RoundedCornerShape(4.dp), onClick = demo.toggle).padding(horizontal = 5.dp, vertical = 4.dp),
                    color = Color(0xFFFFB85C), style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
        UntamedAccent(accelerationG, mirrored = false, modifier = Modifier.width(110.dp))
        val photo = remember {
            val bytes = Base64.decode("UklGRq4DAABXRUJQVlA4WAoAAAAQAAAAWwAAMQAAQUxQSCQBAAARP6CmbSQ2dzRuuq9bi4gA+ydagCvJtqpqXY3P5VmKkzqkDqlD6twYO/v/69o++1ka0f8JwH+80GyNx5vxuFUMBBTWmpLDSckyo1aaMk5tE/kzZZ9ZfPkXcVbZ1It4Ha45Mc8spicXffDUiT3MsTz46NplqJNRJ9vDTDlnZViS6et2M2nnkrSx2LAclyepTkxdzM6K9MXQR2QuZyYsFEaOsE8Ae0E1AAdBO2FkAzdJHnCXVJN3EDaX9AnkhSktyAcg6RPAMxJeRHwBuEdcVRxdtLEZgD4RhRYABM3RRRvpAlBnogqSg+KILSxZAKCKOaTXWa46rgfmZ4pOsVgMgkGcy3WI223GNmJPkS6483EektXqMimB/xiZQaxaXa8dSw6gLPy+VlA4IGQCAADwDwCdASpcADIAPwFusFErJiSirBOcQWAgCWcA0jm9cZ8dXdLpo6tHvtk4fLkkt++v7ddsJHYEuboaubh9zmm+wVoWhcLSR9lxYYQ/0lsLZc4g1k0EaGrGu7gREN+OLXfSNkzvlcPdQMLlSyF3+RFdq8ybV1geJX3ft6Hmp4S0LoaaJVEcVWugAP74R7H0XN0zX/AyEWcg+jJwnDEN7O8q6sFHzI4zsv4c4MlqABIjt8Wv6lcFPdTPAU0cQw7Gm9ddnCzyfUXKhUP9+228O3PevqYtRbYJXNt+AMrqfDCx1mHL+Zyztz9GMPpg2FIbUPz7VrSYD1tYiOZr4DDGs3Qnd9tey/xNsI0x6uGoi4SoxlZuYYCCIBtvLs73CPFpRIVq9Pj/tBa55oX5Y6+Gz1nF6RehB0kVzCGjkTQT8GJpvcDJvKQBSEALprJTKkW+HtO0yRmedJVGiqMmrxkgmSSgEeBosWG6+d53MDTd5hQTOwON7xHu1Uqw+QppQRoCvpVqvp2vQ3sT0a9YowZi/x0gGwzW8ur4PhfmYab2L08MNiB7WYWG0LDd25owkAdIu1TbtPtd5kJPXJ22Q2a+fZhlXsSiVF4qBTOHQxAZHzAb3Vjx4NDbVJ76QRpxWqrT415B/HvbkQB6a9QR9I+dV9JUYEyIYtAUDfdMO5oCl7C5ynsb8W56vkrOTVB69exREW6EEn9HUTpXqkBxu2w7hTMQnS7kCgpFi3DfHID1Ittu6wqOt1OpkMyB6QbhQpYgQGvkcRzv/9S69dr1mItMKCngcQ4r5zOZBBaMV63FKMqwEC74AAA=", Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (photo != null) Image(photo, contentDescription = "Mustang Mach-E GT", modifier = Modifier.width(104.dp).height(58.dp))
            Text(percent?.let { "${it.roundToInt()}%" } ?: "— %", color = Color.White,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        }
        Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp))
            .background(Color(0xFF46515C))) {
            if (percent != null) {
                Box(Modifier.fillMaxWidth(percent / 100f).fillMaxHeight()
                    .background(Color(0xFF53C7AC)))
            }
        }
        // Keep the compass inside the existing widget footprint, never over the map.
        val compass = car.compass.takeIf { car.connected }
        var freshHeading by remember(car.connectionId, compass) { mutableStateOf<Float?>(null) }
        LaunchedEffect(car.connectionId, car.connected, compass) {
            val age = compass?.let { System.currentTimeMillis() - it.atMillis }
            freshHeading = compass?.value?.bearingDeg?.takeIf {
                age != null && age in 0L..2500L && it.isFinite() && it in 0f..360f
            }
            if (freshHeading != null && age != null) {
                delay((2501L - age).coerceAtLeast(1L))
                freshHeading = null
            }
        }
        val heading = demo?.sample?.telemetry?.headingDeg ?: freshHeading.takeIf { car.connected }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text(range?.let { "$it km" } ?: "— km", color = Color.White,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp))
            CompassPlot(heading, 54.dp)
        }
        // Grade is an estimate from fresh chassis pitch, not a road survey.
        var freshPitch by remember(car.connectionId, compass) { mutableStateOf<Float?>(null) }
        LaunchedEffect(car.connectionId, car.connected, compass) {
            val age = compass?.let { System.currentTimeMillis() - it.atMillis }
            freshPitch = compass?.value?.pitchDeg?.takeIf {
                age != null && age in 0L..2500L && it.isFinite() && it in -45f..45f
            }
            if (freshPitch != null && age != null) {
                delay((2501L - age).coerceAtLeast(1L))
                freshPitch = null
            }
        }
        val grade = net.prototux.aare.car.PerformanceTelemetry(
            pitchDeg = demo?.sample?.telemetry?.pitchDeg ?: freshPitch.takeIf { car.connected }
        ).gradePercent
        Text(
            "Grade est. " + (grade?.let { String.format(java.util.Locale.getDefault(), "%+.1f%%", it) } ?: "— %"),
            color = Color.White, style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
        )
    }
}

/** Actual vehicle speed, or an explicitly labelled preview simulation. */
@Composable
internal fun MustangSpeedWidget(modifier: Modifier = Modifier) {
    val car by CarData.state.collectAsState()
    val demo = LocalMustangDemo.current.takeUnless { car.connected }?.sample
    val speed = demo?.speedKmh ?: if (car.connected) car.speed?.value?.metersPerSecond
        ?.takeIf { it.isFinite() && it >= 0f }?.let { (it * 3.6f).roundToInt() } else null
    val accelerationG = untamedAccelerationG()
    Column(modifier.width(112.dp).clip(RoundedCornerShape(12.dp))
        .background(Color(0xE61A2028)).padding(horizontal = 10.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        UntamedAccent(accelerationG, mirrored = true, modifier = Modifier.width(90.dp))
        Text(speed?.toString() ?: "—", color = Color.White, style = MaterialTheme.typography.titleLarge.copy(fontSize = 34.sp, fontWeight = FontWeight.Bold))
        Text(if (demo != null) "DEMO km/h" else "km/h", color = if (demo != null) Color(0xFFFFB85C) else Color.White, style = MaterialTheme.typography.labelSmall)
    }
}
