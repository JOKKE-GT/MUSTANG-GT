package net.prototux.aare.ui.car

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.SystemClock
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.prototux.aare.R
import net.prototux.aare.car.CarData
import net.prototux.aare.car.PerformanceTelemetry
import net.prototux.aare.car.evReadings
import net.prototux.aare.ui.theme.LocalCarDimens
import java.util.Locale
import kotlin.math.roundToInt

internal enum class RouteTile(val title: Int) {
    ENERGY(R.string.gt_route_energy), ATTITUDE(R.string.gt_route_tilt), ACCEL(R.string.gt_route_accel),
    GPS(R.string.gt_route_gps)
}

internal fun previewTilesFromNames(saved: Set<String>?): Set<RouteTile> =
    RouteTile.entries.filter { saved == null || it.name in saved || (it == RouteTile.GPS && saved.isNotEmpty() && "GPS_OFF" !in saved) }.toSet()

internal fun previewTileNames(tiles: Set<RouteTile>): Set<String> =
    tiles.map { it.name }.toSet() + if (RouteTile.GPS in tiles || tiles.isEmpty()) emptySet() else setOf("GPS_OFF")

// null means a busy or unavailable map, false allows a trip reported via phone guidance.
internal val LocalRouteGuidance = compositionLocalOf<(String) -> Boolean?> { { null } }
internal val LocalRouteSample = compositionLocalOf<() -> PerformanceTelemetry> { { PerformanceTelemetry() } }
private val amber = Color(0xFFFFA154)
private val mint = Color(0xFF66E2BC)
private val slate = Color(0xFF171D24)

@Composable
internal fun RouteSettings(selected: Set<RouteTile>, preview: Boolean, toggle: (RouteTile) -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(stringResource(if (preview) R.string.gt_route_preview else R.string.gt_route_title), color = amber, style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (tile in RouteTile.entries) {
                if (!preview && tile == RouteTile.GPS) continue
                val on = tile in selected
                Column(Modifier.weight(1f).heightIn(min = LocalCarDimens.current.touchTarget).clip(shape)
                    .background(if (on) Color(0xFF17362F) else slate)
                    .carClickable(shape, onClick = { toggle(tile) }).padding(4.dp),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(tile.title), color = Color.White, style = MaterialTheme.typography.labelMedium,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Text(stringResource(if (on) R.string.gt_route_on else R.string.gt_route_off),
                        color = if (on) mint else amber, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

internal fun routeFits(width: Dp, height: Dp) = width >= 300.dp && height >= 368.dp

@Composable
internal fun RouteStrip(state: CarUiState, width: Dp, height: Dp) {
    if (!routeFits(width, height)) return
    val id = state.routeNavigatorId() ?: return
    if (state.selectedTiles(id).isEmpty()) return
    val selected = state.visibleTiles(LocalRouteGuidance.current(id) ?: return)
    if (selected.isEmpty()) return
    val car by CarData.state.collectAsState()
    val demo = LocalMustangDemo.current.takeUnless { car.connected }?.sample
    val sample = demo?.telemetry ?: if (car.connected) LocalRouteSample.current() else PerformanceTelemetry()
    Row(Modifier.fillMaxWidth().background(Color(0xFF0B0F14)), horizontalArrangement = Arrangement.End) {
        val large = width >= 580.dp && height >= 450.dp
        Row(Modifier.widthIn(max = if (large) 760.dp else 540.dp).fillMaxWidth()
            .height(if (large) 116.dp else 96.dp).padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            if (RouteTile.GPS in selected && state.previewRouteTiles != null) {
                val speed = if (demo != null) demo.speedKmh.toFloat() else if (!car.connected) gpsSpeed() else null
                Tile(Modifier.weight(1f)) {
                    Caption(if (demo != null) "DEMO" else "GPS", amber)
                    Text(speed?.roundToInt()?.toString() ?: "—", color = Color.White,
                        fontSize = if (large) 34.sp else 22.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Caption("km/h", Color.White)
                }
            }
            if (RouteTile.ENERGY in selected) {
                val ev = if (car.connected) car.evReadings() else null
                val pct = demo?.percent ?: ev?.percent
                val range = demo?.rangeKm ?: ev?.rangeKm
                Tile(Modifier.weight(1.35f)) {
                    Image(painterResource(R.drawable.mustang_gt_widget_photo), "Mustang GT",
                        Modifier.fillMaxWidth().height(34.dp))
                    Caption(pct?.let { it.roundToInt().toString() + "%" } ?: "— %", mint)
                    Caption(range?.let { it.toString() + " km" } ?: "— km", Color.White)
                }
            }
            if (RouteTile.ATTITUDE in selected) {
                MiniTilt(MustangAttitude.PITCH, sample.pitchDeg, Modifier.weight(1.18f))
                MiniTilt(MustangAttitude.ROLL, sample.rollDeg, Modifier.weight(1.08f))
            }
            if (RouteTile.ACCEL in selected) {
                val g = sample.longitudinalG?.takeIf { it.isFinite() }
                Tile(Modifier.weight(1.15f)) {
                    Caption(stringResource(R.string.gt_route_accel), Color.White)
                    Canvas(Modifier.fillMaxWidth().padding(horizontal = 6.dp).height(18.dp)) {
                        drawLine(Color.Gray, Offset(0f, center.y), Offset(size.width, center.y), 2.dp.toPx())
                        drawLine(Color.White, Offset(center.x, 0f), Offset(center.x, size.height), 1.dp.toPx())
                        if (g != null) drawLine(if (g >= 0f) mint else amber, center,
                            Offset(center.x * (1f + g.coerceIn(-1f, 1f)), center.y), 6.dp.toPx())
                    }
                    Caption(g?.let { String.format(Locale.getDefault(), "%+.2f g", it) } ?: "— g",
                        if (g != null && g < 0f) amber else mint)
                }
            }
        }
    }
}

@Composable
private fun Tile(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(slate),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally, content = content)
}

@Composable
private fun Caption(value: String, tint: Color) {
    Text(value, color = tint, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
        fontSize = 12.sp, lineHeight = 15.sp)
}

@Composable
private fun MiniTilt(axis: MustangAttitude, degrees: Float?, modifier: Modifier) {
    val dial = attitudeDialDegrees(degrees)
    val angle by animateFloatAsState(dial ?: 0f, tween(240), label = axis.name)
    val image = painterResource(axis.image)
    Tile(modifier) {
        Caption(stringResource(axis.title), Color.White)
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            val base = attitudeImageSize(image.intrinsicSize, size)
            // Use more of the tile at small angles while keeping rotated corners inside.
            val radians = Math.toRadians(axis.rotation(angle).toDouble())
            val c = kotlin.math.abs(kotlin.math.cos(radians)).toFloat()
            val s = kotlin.math.abs(kotlin.math.sin(radians)).toFloat()
            val scale = minOf(1.55f, size.width / (base.width * c + base.height * s),
                size.height / (base.width * s + base.height * c))
            val fit = base * scale
            drawLine(Color.Gray, Offset(0f, center.y), Offset(size.width, center.y), 1.dp.toPx())
            rotate(axis.rotation(angle), center) {
                translate(center.x - fit.width / 2, center.y - fit.height / 2) {
                    with(image) { draw(size = fit, alpha = if (dial == null) 0.94f else 1f) }
                }
            }
        }
        Caption(if (degrees != null && dial != null) String.format(Locale.getDefault(), "%.1f°", degrees) else "—", amber)
    }
}

internal fun validGpsKmh(mps: Float, ageMs: Long, errorMps: Float?): Float? =
    if (mps.isFinite() && mps in 0f..120f && ageMs in 0L..2500L &&
        (errorMps == null || errorMps in 0f..1.5f)) mps * 3.6f else null

internal fun usableSpeedFix(gps: Boolean, mock: Boolean, speed: Float, ageMs: Long, error: Float?) =
    !mock && (gps || error != null) && validGpsKmh(speed, ageMs, error) != null

private fun Location.speedError(): Float? =
    if (android.os.Build.VERSION.SDK_INT >= 26 && hasSpeedAccuracy()) speedAccuracyMetersPerSecond else null

@Composable
internal fun gpsSpeed(): Float? {
    val context = LocalContext.current
    // A standalone navigator can own input focus while the preview is still visible.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var visible by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            visible = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    if (!visible ||
        context.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) !=
        android.content.pm.PackageManager.PERMISSION_GRANTED) return null
    val manager = context.getSystemService(LocationManager::class.java) ?: return null
    var fix by remember(manager) { mutableStateOf<Location?>(null) }
    DisposableEffect(manager) {
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                val age = (SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos) / 1_000_000L
                if (!location.hasSpeed() || !usableSpeedFix(location.provider == LocationManager.GPS_PROVIDER,
                        androidx.core.location.LocationCompat.isMock(location), location.speed, age, location.speedError())) return
                if (location.elapsedRealtimeNanos > (fix?.elapsedRealtimeNanos ?: -1L)) fix = location
            }
            override fun onProviderDisabled(provider: String) {
                if (fix?.provider == provider) fix = null
            }
            override fun onProviderEnabled(provider: String) = Unit
            @Deprecated("Legacy listener")
            override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
        }
        val providers = mutableListOf(LocationManager.GPS_PROVIDER)
        if (android.os.Build.VERSION.SDK_INT >= 31) providers.add(LocationManager.FUSED_PROVIDER)
        for (provider in providers) {
            try {
                manager.requestLocationUpdates(provider, 1000L, 0f, listener, android.os.Looper.getMainLooper())
            } catch (_: SecurityException) { continue }
              catch (_: IllegalArgumentException) { continue }
        }
        onDispose { runCatching { manager.removeUpdates(listener) } }
    }
    val reading = fix ?: return null
    val age = (SystemClock.elapsedRealtimeNanos() - reading.elapsedRealtimeNanos) / 1_000_000L
    LaunchedEffect(reading.elapsedRealtimeNanos) {
        kotlinx.coroutines.delay((2501L - age).coerceIn(0L, 2501L))
        if (fix === reading) fix = null
    }
    return validGpsKmh(reading.speed, age, reading.speedError())
}
