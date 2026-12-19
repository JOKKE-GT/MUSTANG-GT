package net.prototux.aare.ui

import android.media.AudioManager
import android.os.SystemClock
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay
import net.prototux.aare.R
import net.prototux.aare.audio.CaptureOrder
import net.prototux.aare.audio.CaptureStatus
import net.prototux.aare.audio.MediaLevelMeter

@Composable
internal fun MediaLevelCard(live: CaptureStatus.Live?) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val meter = live?.mediaMeter
    var level by remember(meter) { mutableStateOf<MediaLevelMeter.Level?>(null) }
    var volume by remember(meter) { mutableStateOf<Pair<Int, Int>?>(null) }
    var visible by remember(owner) { mutableStateOf(false) }
    DisposableEffect(owner, meter) {
        val observer = LifecycleEventObserver { _, _ ->
            visible = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            meter?.observe(visible)
            if (!visible) level = null
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            meter?.observe(false)
        }
    }
    LaunchedEffect(meter, visible) {
        if (meter == null || !visible) return@LaunchedEffect
        val audio = context.getSystemService(AudioManager::class.java) ?: return@LaunchedEffect
        while (true) {
            level = meter.reading(SystemClock.elapsedRealtime())
            volume = runCatching {
                audio.getStreamVolume(AudioManager.STREAM_MUSIC) to audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            }.getOrNull()
            delay(500)
        }
    }
    Section(stringResource(R.string.gt_level_title)) {
        val value = level
        Text(when {
            value == null -> stringResource(R.string.gt_level_wait)
            value.rmsDb == null || value.peakDb == null -> stringResource(R.string.gt_level_silence)
            else -> stringResource(R.string.gt_level_db, value.rmsDb, value.peakDb)
        }, style = MaterialTheme.typography.titleMedium)
        volume?.let { Text(stringResource(R.string.gt_level_phone, it.first, it.second)) }
        val mode = when {
            live?.active == null -> R.string.gt_level_inactive
            live.active !in CaptureOrder.POLICY -> R.string.gt_level_mixed
            live.fullVolumeRequested -> R.string.gt_level_full
            else -> R.string.gt_level_variable
        }
        Text(stringResource(mode), style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.gt_level_note), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
