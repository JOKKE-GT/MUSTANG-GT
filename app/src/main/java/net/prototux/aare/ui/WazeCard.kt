package net.prototux.aare.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import net.prototux.aare.R
import net.prototux.aare.car.CarData
import net.prototux.aare.notify.CarNotificationListener
import net.prototux.aare.notify.WAZE_PACKAGE
import net.prototux.aare.notify.MAPS_PACKAGE
import net.prototux.aare.notify.phoneRouteUrl
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.material3.OutlinedTextField
import android.content.Intent
import android.net.Uri
import net.prototux.aare.service.ProjectionService

/** Optional phone fallback. Never launch an Activity over an active projection. */
@Composable
internal fun WazeCard(refresh: Int) {
    val context = LocalContext.current
    val apps = remember(context, refresh) {
        listOf(WAZE_PACKAGE, MAPS_PACKAGE).mapNotNull { pkg ->
            context.packageManager.getLaunchIntentForPackage(pkg)?.let { pkg to it }
        }
    }

    val access = remember(context, refresh) {
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
    }
    val guidance by CarNotificationListener.guidance.collectAsState()
    val session by ProjectionService.state.collectAsState()
    val car by CarData.state.collectAsState()
    var address by remember { mutableStateOf("") }
    var feedback by remember(address, session.connected) { mutableStateOf("") }
    val busy = session.running || session.connected || car.connected
    Section(stringResource(R.string.gt_waze_title)) {
        val active = guidance?.takeIf { g -> apps.any { it.first == g.packageName } }
        val message = when {
            !access -> R.string.gt_waze_permission
            active != null -> R.string.gt_waze_received
            busy -> R.string.gt_waze_connected
            else -> R.string.gt_waze_start
        }
        Text(stringResource(message, active?.appLabel.orEmpty()), style = MaterialTheme.typography.bodySmall)
        val projected = session.connected && car.connected
        if (!busy || projected) {
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(value = address, onValueChange = { address = it.take(300) },
                singleLine = true, label = { Text(stringResource(R.string.gt_route_address)) })
            net.prototux.aare.ui.car.GtPlanner(address, projected)
            for ((pkg, launch) in apps) {
                Spacer(Modifier.height(8.dp))
                if (projected) {
                    val label = if (pkg == WAZE_PACKAGE) "Waze" else "Google Maps"
                    Pill("Stuur naar $label op autoscherm", null) {
                        val runtime = net.prototux.aare.host.CarRuntime.active
                        feedback = when {
                            address.isBlank() -> "Vul eerst een bestemming in."
                            !ProjectionService.state.value.connected || runtime == null ||
                                !runtime.acceptsPhonePlace() -> "Verbind Mustang GT en zet de auto in P."
                            runtime.sendPhonePlace(pkg, address) -> "Doorgestuurd naar $label. Controleer de bestemming op het autoscherm."
                            else -> "Schakel $label in als navigatieapp bij de telefoonapps van Mustang GT."
                        }
                    }
                } else Pill(stringResource(if (pkg == WAZE_PACKAGE) R.string.gt_waze_open else R.string.gt_maps_open), null) {
                    val current = ProjectionService.state.value
                    if (!current.connected && !current.running && !CarData.state.value.connected) {
                        val url = phoneRouteUrl(pkg, address)
                        val intent = if (url == null) launch else Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg)
                        context.startSafely(intent)
                    }
                }
            }
            if (projected) Text(feedback.ifEmpty { "Alleen in P. Kies een adres en bevestig het in de navigatieapp." },
                style = MaterialTheme.typography.bodySmall)
        }
    }
}
