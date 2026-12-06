package net.prototux.aare.ui.car

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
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

private data class MustangDemoSample(val percent: Float, val rangeKm: Int, val speedKmh: Int)
private data class MustangDemoControls(val sample: MustangDemoSample?, val toggle: () -> Unit)
private val LocalMustangDemo = compositionLocalOf<MustangDemoControls?> { null }

// Short, accelerated test cycle. This never updates CarData or the hosted navigation app.
private val demoSpeeds = listOf(0, 10, 25, 40, 55, 70, 90, 110, 120, 100, 80, 60, 40, 20, 0, 0)
private fun demoSample(step: Int): MustangDemoSample =
    MustangDemoSample(78f - step / 5f, 342 - step, demoSpeeds[step])

/** Only CarPreviewActivity installs this provider. The real car runtime defaults to no demo. */
@Composable
internal fun MustangDemoPreview(content: @Composable () -> Unit) {
    val car by CarData.state.collectAsState()
    var enabled by remember { mutableStateOf(false) }
    var step by remember { mutableStateOf(0) }
    LaunchedEffect(enabled, car.connected) {
        step = 0
        if (car.connected) {
            enabled = false
        } else if (enabled) {
            while (true) {
                delay(700)
                step = (step + 1) % demoSpeeds.size
            }
        }
    }
    val controls = if (car.connected) null else MustangDemoControls(
        sample = if (enabled) demoSample(step) else null,
        toggle = { step = 0; enabled = !enabled }
    )
    CompositionLocalProvider(LocalMustangDemo provides controls, content = content)
}

/** Live readings by default. Explicitly labelled simulation exists only in disconnected preview. */
@Composable
internal fun MustangWidget(modifier: Modifier = Modifier) {
    val car by CarData.state.collectAsState()
    val demo = LocalMustangDemo.current.takeUnless { car.connected }
    val percent = demo?.sample?.percent ?: if (car.connected) car.energyModel?.value?.batteryPercent
        ?.takeIf { it.isFinite() && it in 0f..100f } else null
    val range = demo?.sample?.rangeKm ?: if (car.connected) car.fuel?.value?.rangeKm?.takeIf { it >= 0 } else null
    Column(
        modifier.width(202.dp).clip(RoundedCornerShape(12.dp))
            .background(Color(0xB31A2028)).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text("MUSTANG GT", color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
            if (demo != null) {
                Text(if (demo.sample != null) "DEMO STOP" else "DEMO START",
                    modifier = Modifier.clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF49321D)).clickable(onClick = demo.toggle).padding(horizontal = 5.dp, vertical = 4.dp),
                    color = Color(0xFFFFB85C), style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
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
        Text(range?.let { "$it km" } ?: "— km", color = Color.White,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp))
    }
}

/** Actual vehicle speed, or an explicitly labelled preview simulation. */
@Composable
internal fun MustangSpeedWidget(modifier: Modifier = Modifier) {
    val car by CarData.state.collectAsState()
    val demo = LocalMustangDemo.current.takeUnless { car.connected }?.sample
    val speed = demo?.speedKmh ?: if (car.connected) car.speed?.value?.metersPerSecond
        ?.takeIf { it.isFinite() && it >= 0f }?.let { (it * 3.6f).roundToInt() } else null
    Column(modifier.clip(RoundedCornerShape(12.dp))
        .background(Color(0xB31A2028)).padding(horizontal = 10.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val progress by animateFloatAsState(
            targetValue = ((speed ?: 0) / 200f).coerceIn(0f, 1f),
            animationSpec = tween(350), label = "untamedSpeed"
        )
        Canvas(Modifier.width(64.dp).height(18.dp)) {
            repeat(3) { i ->
                val y = size.height * (0.25f + i * 0.30f)
                val start = size.width * (0.06f + i * 0.12f)
                val bend = start + size.width * 0.12f
                val end = size.width * 0.96f
                val track = Path().apply {
                    moveTo(start, y - size.height * 0.16f)
                    lineTo(bend, y)
                    lineTo(end, y)
                }
                drawPath(track, Color(0xFF594139), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                if (progress > 0f) {
                    val lit = Path().apply {
                        moveTo(end, y)
                        lineTo(end - (end - bend) * progress, y)
                    }
                    drawPath(lit, Color(0xFFFF923F), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                }
            }
        }
        Text(speed?.toString() ?: "—", color = Color.White, style = MaterialTheme.typography.titleLarge.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold))
        Text(if (demo != null) "DEMO km/h" else "km/h", color = if (demo != null) Color(0xFFFFB85C) else Color.White, style = MaterialTheme.typography.labelSmall)
    }
}
