package net.prototux.aare.ui.car

import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import net.prototux.aare.R
import net.prototux.aare.host.CarRuntime
import net.prototux.aare.launch.AppLauncher
import net.prototux.aare.media.Placeholder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Hosts an ordinary phone app on the car screen (NewPipe, an emulator, a browser app…). A
 * [TextureView] gives its surface to the privileged [AppLauncher], which puts a virtual display
 * there, launches [packageName] on it, and receives the car's touches we forward.
 *
 * Not an Android Auto app, so — like the phone-screen mirror — it is paused while driving unless
 * its driving rule says otherwise: the caller decides, through [driving] (false for a navigation
 * app) and [audioOnly]. The privileged core is device-tested; here it just wires the surface,
 * touches, places to open and lifecycle.
 */
@Composable
internal fun StandaloneAppScreen(
    runtime: CarRuntime,
    driving: Boolean,
    packageName: String,
    modifier: Modifier,
    /** While [driving], the app keeps playing under the card ("audio only"), rather than being paused. */
    audioOnly: Boolean = false,
    /** Handles the car's Back instead of the launched app (true if handled), e.g. to close a media app's video. */
    onBack: (() -> Boolean)? = null,
    /**
     * After a drive, hand the app (still running on its display) the new surface instead of
     * relaunching it: for a media app's video, where a relaunch would end playback. Other launched
     * apps keep the relaunch they always had on parking again ("audio only" ones resume too, see below).
     */
    resumeAfterDrive: Boolean = false,
    /** The car app this is the screen of, which Back is looked up by: a media app's video is its media app's. */
    appId: String = CarRuntime.standaloneId(packageName),
) {
    var attempt by remember(packageName) { mutableStateOf(0) }
    androidx.compose.runtime.key(packageName, attempt) {
        StandaloneSession(runtime, driving, packageName, modifier, audioOnly, onBack, resumeAfterDrive, appId) { attempt++ }
    }
}

@Composable
private fun StandaloneSession(
    runtime: CarRuntime, driving: Boolean, packageName: String, modifier: Modifier,
    audioOnly: Boolean, onBack: (() -> Boolean)?, resumeAfterDrive: Boolean, appId: String,
    retry: () -> Unit,
) {
    val context = LocalContext.current
    // Outgoing and incoming screens overlap during a fade. Never share a display helper.
    val launcher = remember { AppLauncher(context, "gt_" + java.util.UUID.randomUUID().toString().replace("-", "")) }
    var started by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val nav = runtime.ui.app(appId)?.isNavigation == true
    val parked = !runtime.ui.drivingRestricted && runtime.ui.performanceAvailable
    LaunchedEffect(launcher, started, driving) {
        if (started || driving) return@LaunchedEffect
        kotlinx.coroutines.delay(12000)
        if (!started) failed = true
    }


    val backOverride by rememberUpdatedState(onBack)
    DisposableEffect(packageName) {
        // Hardware / head-unit Back goes to the launched app, unless the caller takes it.
        val back: () -> Boolean = {
            backOverride?.invoke() ?: run {
                val t = android.os.SystemClock.uptimeMillis()
                launcher.key(t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)
                launcher.key(t, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)
                launcher.connected
            }
        }
        runtime.registerScreenBack(appId, back)
        onDispose {
            runtime.unregisterScreenBack(appId, back)
            // A place that never made it (no launcher) mustn't come back on the next, unrelated open.
            runtime.standaloneViews.remove(packageName)
            launcher.release()
        }
    }

    // A destination for a navigation app ("navigate to"), opened on its display once that is up.
    val pendingView = runtime.standaloneViews[packageName]
    var placeFailed by remember { mutableStateOf(false) }
    LaunchedEffect(started, pendingView) {
        if (!started || pendingView == null) return@LaunchedEffect
        // Removing the effect key before the IO call can cancel the dispatch.
        val allowed = !pendingView.fromPhone || runtime.acceptsPhonePlace()
        val sent = allowed && withContext(Dispatchers.IO) { launcher.view(pendingView.uri, packageName) }
        if (runtime.standaloneViews[packageName] === pendingView) {
            placeFailed = !sent
            runtime.standaloneViews.remove(packageName)
        }
    }

    // An app allowed while driving (a navigation app) stays on its display: its keyboard goes back
    // to the phone once driving starts, and to the car screen when parked again.
    val keyboardInCar = !runtime.ui.drivingRestricted
    LaunchedEffect(started, keyboardInCar) {
        if (started) withContext(Dispatchers.IO) { launcher.keyboardInCar(keyboardInCar) }
    }

    Box(modifier.background(Color.Black)) {
        if (!driving) {
            androidx.compose.foundation.layout.Column(Modifier.fillMaxSize()) {
                androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().heightIn(min = if (nav) 48.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (parked && placeFailed) "Adres niet geopend. Stuur opnieuw vanuit Mustang GT." else stringResource(R.string.standalone_not_native),
                        style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 3.dp),
                    )
                    if (parked && (nav || failed)) {
                        val ui = runtime.ui
                        if (nav && ui.previewMapWidgets == null && ui.canOfferWidgets(appId, ui.screen) &&
                            LocalMustangOverlayAllowed.current(appId)) {
                            androidx.compose.material3.TextButton(onClick = {
                                if (ui.canOfferWidgets(appId, ui.screen)) ui.toggleWidgets(appId)
                            }) { Text(if (ui.widgetsEnabled(appId)) "Widgets −" else "Widgets +") }
                        }
                        androidx.compose.material3.TextButton(onClick = {
                            if (!ui.drivingRestricted && ui.performanceAvailable) retry()
                        }) { Text("Herlaad") }
                    }
                }
                LaunchedAppSurface(launcher, packageName, runtime.densityDpi, Modifier.fillMaxSize(),
                    start = { surface, w, h -> launcher.keyboardInCar(!runtime.ui.drivingRestricted); launcher.start(surface, w, h, runtime.densityDpi, packageName, runtime.settings.standaloneKeepScreenAwake) },
                    onStarted = { started = it; failed = !it },
                    // Back from a drive: the app kept running on its display, so it gets the new
                    // surface rather than a restart (start() relaunches it, which would end a video, or
                    // the audio an "audio only" app kept playing through the drive).
                    resumeInstead = { started && (resumeAfterDrive || audioOnly) })
            }
            if (!started && failed) Text("App start niet. Controleer Shizuku op je telefoon.", Modifier.align(Alignment.Center), color = Color.White)
            else if (!started) Placeholder(stringResource(R.string.standalone_starting), loading = true)
        } else {
            if (audioOnly) Placeholder(stringResource(R.string.standalone_audio_only_driving), loading = false, icon = Icons.Rounded.Headphones)
            else Placeholder(stringResource(R.string.standalone_paused_driving), loading = false, icon = Icons.Rounded.PauseCircle)
        }
    }
}

/**
 * A launched app's picture and touches: a [TextureView] whose surface [start] hands to [launcher]
 * (after connecting it, which blocks, so off the main thread), and the car's touches forwarded to
 * the app's display. [onStarted] gets whether it started, on the main thread.
 *
 * The connection can finish after this left the screen (the app closed, or driving began), and
 * after its owner released [launcher]: then nothing is started, or what was started is released
 * again, and [onStarted] isn't called.
 */
@Composable
internal fun LaunchedAppSurface(
    launcher: AppLauncher,
    packageName: String,
    /** The car screen's density, for the display. */
    dpi: Int,
    modifier: Modifier,
    /** Creates the display into the surface (width, height) and launches the app: its id, or -1. */
    start: (Surface, Int, Int) -> Int,
    onStarted: (Boolean) -> Unit,
    /** True to hand a new surface to the app already running on its display instead of starting it again. */
    resumeInstead: () -> Boolean = { false },
) {
    val shown = remember(launcher) { AtomicBoolean(true) }
    DisposableEffect(shown) {
        shown.set(true)
        onDispose { shown.set(false) }
    }
    val latestStart by rememberUpdatedState(start)
    val latestOnStarted by rememberUpdatedState(onStarted)
    val latestDpi by rememberUpdatedState(dpi)
    val latestResumeInstead by rememberUpdatedState(resumeInstead)
    // A Column would otherwise measure the input sibling with zero remaining height.
    Box(modifier.fillMaxSize()) {
        androidx.compose.ui.viewinterop.AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                            val surface = Surface(st)
                            if (latestResumeInstead()) {
                                launcher.resize(surface, w, h, latestDpi)
                                return
                            }
                            Thread {
                                val id = if (shown.get() && launcher.connect() && shown.get()) latestStart(surface, w, h) else -1
                                if (!shown.get()) {
                                    // Gone meanwhile: its owner's release() may have run before this connected or started.
                                    launcher.release()
                                    return@Thread
                                }
                                Handler(Looper.getMainLooper()).post { if (shown.get()) latestOnStarted(id >= 0) }
                            }.apply { isDaemon = true }.start()
                        }
                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                            launcher.resize(Surface(st), w, h, latestDpi)
                        }
                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean = true
                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                    }
                }
            },
            modifier = Modifier.matchParentSize(),
        )
        // Forward the car's touches to the launched app's display (single pointer for now).
        Box(Modifier.matchParentSize().pointerInput(launcher, packageName) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val t0 = down.uptimeMillis
                launcher.touch(t0, t0, MotionEvent.ACTION_DOWN, down.position.x, down.position.y, 0)
                down.consume()
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (change.pressed) {
                        launcher.touch(t0, change.uptimeMillis, MotionEvent.ACTION_MOVE, change.position.x, change.position.y, 0)
                    } else {
                        launcher.touch(t0, change.uptimeMillis, MotionEvent.ACTION_UP, change.position.x, change.position.y, 0)
                        change.consume()
                        break
                    }
                    change.consume()
                }
            }
        })
    }
}
