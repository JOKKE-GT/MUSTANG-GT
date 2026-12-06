package net.prototux.aare.ui.car

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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

/** Read-only vehicle telemetry. Missing or disconnected data is never simulated. */
@Composable
internal fun MustangWidget(modifier: Modifier = Modifier) {
    val car by CarData.state.collectAsState()
    val percent = if (car.connected) car.energyModel?.value?.batteryPercent
        ?.takeIf { it.isFinite() && it in 0f..100f } else null
    val range = if (car.connected) car.fuel?.value?.rangeKm?.takeIf { it >= 0 } else null
    Column(
        modifier.width(116.dp).clip(RoundedCornerShape(12.dp))
            .background(Color(0xB31A2028)).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text("MUSTANG GT", color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
        // Vehicle photograph will be added as a dedicated drawable resource.
        Text(percent?.let { "${it.roundToInt()}%" } ?: "— %", color = Color.White,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold))
        Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp))
            .background(Color(0xFF46515C))) {
            if (percent != null) {
                Box(Modifier.fillMaxWidth(percent / 100f).fillMaxHeight()
                    .background(Color(0xFF53C7AC)))
            }
        }
        Text(range?.let { "$it km" } ?: "— km", color = Color.White,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp))
    }
}

/** Vehicle speed in km/h; never substitute phone speed or invented readings. */
@Composable
internal fun MustangSpeedWidget(modifier: Modifier = Modifier) {
    val car by CarData.state.collectAsState()
    val speed = if (car.connected) car.speed?.value?.metersPerSecond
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
        Text("km/h", color = Color.White, style = MaterialTheme.typography.labelSmall)
    }
}
