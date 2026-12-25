package net.prototux.aare.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.car.app.connection.CarConnection
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Observer
import kotlinx.coroutines.delay
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.car.CarData
import net.prototux.aare.car.PERFORMANCE_FRESH_MS
import net.prototux.aare.car.ParkingBlock
import net.prototux.aare.car.parkingBlock
import net.prototux.aare.service.ProjectionChoice
import net.prototux.aare.service.ProjectionService
import net.prototux.aare.service.projectionChoice
import net.prototux.aare.service.canRetryWireless
import net.prototux.aare.setup.ShizukuSetup
import net.prototux.aare.setup.ShizukuSetupClient

/** This selector only changes Mustang's own behaviour. Keep Google's app and the Bluetooth pair intact. */
@Composable
internal fun ProjectionModeCard(settings: Settings, state: ProjectionService.State, refresh: Int) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val client = remember(context) { ShizukuSetupClient(context) }
    var paused by remember(refresh) { mutableStateOf(settings.projectionPaused) }
    var stock by remember(refresh) { mutableStateOf(client.androidAutoState()) }
    val connection = remember(context, refresh) { CarConnection(context).type }
    var projection by remember(connection) { mutableStateOf<Int?>(null) }
    DisposableEffect(owner, connection) {
        val observer = Observer<Int> { projection = it }
        connection.observe(owner, observer)
        onDispose { connection.removeObserver(observer) }
    }
    val car by CarData.state.collectAsState()
    // Expire the parked indication even when the head unit stops sending speed.
    var expired by remember(car.connectionId, car.speed?.atMillis) { mutableStateOf(false) }
    LaunchedEffect(car.connectionId, car.speed?.atMillis) {
        val time = car.speed?.atMillis ?: return@LaunchedEffect
        delay((time + PERFORMANCE_FRESH_MS + 1 - System.currentTimeMillis()).coerceIn(0L, PERFORMANCE_FRESH_MS + 1))
        expired = true
    }
    val displayedId = car.connectionId
    val snapshot = if (expired) car.copy(speed = null) else car
    val now = System.currentTimeMillis()
    val choice = projectionChoice(paused, state, snapshot, stock,
        projection?.let { it != CarConnection.CONNECTION_TYPE_NOT_CONNECTED },
        now)
    val label = when (choice) {
        ProjectionChoice.USE_MUSTANG -> R.string.mustang_projection_resume
        ProjectionChoice.USE_STOCK -> R.string.mustang_projection_pause
        ProjectionChoice.ENABLE_STOCK -> R.string.aa_app_info
        else -> null
    }
    val hint = when (choice) {
        ProjectionChoice.PARK_FIRST -> when (parkingBlock(snapshot, now)) {
            ParkingBlock.MOVING -> R.string.gt_switch_moving
            ParkingBlock.NOT_IN_PARK -> R.string.gt_switch_gear
            ParkingBlock.GEAR_UNKNOWN -> R.string.gt_switch_no_gear
            ParkingBlock.STATUS_UNKNOWN -> R.string.gt_switch_no_status
            ParkingBlock.RESTRICTED -> R.string.gt_switch_restricted
            ParkingBlock.SPEED_UNKNOWN -> R.string.gt_switch_no_speed
            ParkingBlock.DISCONNECTED, null -> R.string.mustang_park_required
        }
        ProjectionChoice.WAIT_FOR_STOP -> R.string.mustang_wait
        ProjectionChoice.CHECKING -> R.string.mustang_checking
        ProjectionChoice.LEAVE_STOCK_FIRST -> R.string.mustang_leave_stock
        ProjectionChoice.ENABLE_STOCK -> R.string.mustang_stock_off
        ProjectionChoice.STOCK_MISSING -> R.string.mustang_stock_missing
        ProjectionChoice.USE_MUSTANG -> when (stock) {
            ShizukuSetup.AndroidAutoState.DISABLED -> R.string.mustang_stock_off
            ShizukuSetup.AndroidAutoState.NOT_INSTALLED -> R.string.mustang_stock_missing
            else -> R.string.mustang_projection_paused
        }
        ProjectionChoice.USE_STOCK -> R.string.mustang_projection_hint
    }
    val run = net.prototux.aare.BuildConfig.DASHBOARD_RUN
    val title = stringResource(R.string.mustang_projection_mode)
    Section(if (run > 0) "$title · Build #$run" else title) {
        Text(stringResource(if (paused) R.string.mustang_stock_selected else R.string.mustang_projection_active),
            style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(stringResource(hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val usb by ProjectionService.usbNotice.collectAsState()
        if (!state.connected && usb != null) {
            Spacer(Modifier.height(6.dp))
            Text("Laatste USB-poging · " + usb.orEmpty(), style = MaterialTheme.typography.bodySmall)
        }
        if (state.connected && state.certificate.isNotBlank()) {
            Text(stringResource(R.string.setup_status_certificate, state.certificate),
                style = MaterialTheme.typography.bodySmall)
        }
        val failure by ProjectionService.wirelessFailure.collectAsState()
        if (canRetryWireless(settings.wireless, paused, state.connected, car.connected,
                projection?.let { it != CarConnection.CONNECTION_TYPE_NOT_CONNECTED })) {
            var waiting by remember { mutableStateOf(false) }
            LaunchedEffect(waiting) {
                if (waiting) {
                    delay(4000L)
                    waiting = false
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(stringResource(if (waiting) R.string.gt_probe_requested else failure ?: R.string.gt_probe_idle),
                style = MaterialTheme.typography.bodySmall)
            if (!waiting) {
                Spacer(Modifier.height(8.dp))
                Pill(stringResource(R.string.gt_probe_retry), null) {
                    val live = CarData.state.value
                    if (!waiting && live.connectionId == displayedId &&
                        canRetryWireless(settings.wireless, settings.projectionPaused,
                            ProjectionService.state.value.connected, live.connected,
                            connection.value?.let { it != CarConnection.CONNECTION_TYPE_NOT_CONNECTED })) {
                        waiting = true
                        ProjectionService.probeWireless(context)
                    }
                }
            }
        }
        if (label != null) {
            Spacer(Modifier.height(12.dp))
            Pill(stringResource(label), null) {
                // A notification, a reconnect or an expired zero-speed sample can race the tap.
                val live = CarData.state.value
                stock = client.androidAutoState()
                val checked = projectionChoice(settings.projectionPaused, ProjectionService.state.value, live, stock,
                    connection.value?.let { it != CarConnection.CONNECTION_TYPE_NOT_CONNECTED }, System.currentTimeMillis())
                if (checked != choice || live.connectionId != displayedId) return@Pill
                when (checked) {
                    ProjectionChoice.USE_STOCK -> {
                        ProjectionService.yieldToAndroidAuto(context, settings)
                        paused = true
                    }
                    ProjectionChoice.USE_MUSTANG -> {
                        ProjectionService.clearUsbNotice()
                        settings.projectionPaused = false
                        paused = false
                        ProjectionService.startIdleIfEnabled(context)
                        ProjectionService.probeUsb(context)
                        ProjectionService.probeWireless(context)
                    }
                    ProjectionChoice.ENABLE_STOCK -> context.startSafely(Intent(
                        AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", ShizukuSetup.ANDROID_AUTO, null)))
                    else -> Unit
                }
            }
        }
    }
    // Keep package changes explicit and separate from the projection preference.
    fun idleForSwitch(): Boolean = !ProjectionService.state.value.connected &&
        !CarData.state.value.connected && CarData.state.value.connectionId == displayedId &&
        connection.value == CarConnection.CONNECTION_TYPE_NOT_CONNECTED
    if (!state.connected && !car.connected && projection == CarConnection.CONNECTION_TYPE_NOT_CONNECTED) {
        AndroidAutoCard(refresh, canChange = { idleForSwitch() }, onChanged = {
            stock = client.androidAutoState()
        })
    }
}
