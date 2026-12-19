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
import net.prototux.aare.service.ProjectionService

/** Optional phone fallback. Never launch an Activity over an active projection. */
@Composable
internal fun WazeCard(refresh: Int) {
    val context = LocalContext.current
    val launch = remember(context, refresh) {
        runCatching { context.packageManager.getLaunchIntentForPackage(WAZE_PACKAGE) }.getOrNull()
    } ?: return
    val access = remember(context, refresh) {
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
    }
    val guidance by CarNotificationListener.guidance.collectAsState()
    val session by ProjectionService.state.collectAsState()
    Section(stringResource(R.string.gt_waze_title)) {
        val message = when {
            !access -> R.string.gt_waze_permission
            guidance?.packageName == WAZE_PACKAGE -> R.string.gt_waze_received
            session.connected -> R.string.gt_waze_connected
            else -> R.string.gt_waze_start
        }
        Text(stringResource(message), style = MaterialTheme.typography.bodySmall)
        if (!session.connected && !session.running) {
            Spacer(Modifier.height(10.dp))
            Pill(stringResource(R.string.gt_waze_open), null) {
                val current = ProjectionService.state.value
                if (!current.connected && !current.running && !CarData.state.value.connected) {
                    context.startSafely(launch)
                }
            }
        }
    }
}
