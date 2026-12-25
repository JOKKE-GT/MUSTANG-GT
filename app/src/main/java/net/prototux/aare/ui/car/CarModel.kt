package net.prototux.aare.ui.car

import net.prototux.aare.Settings
import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import net.prototux.aare.car.CarChrome
import net.prototux.aare.car.NextEvent
import net.prototux.aare.car.Weather
import net.prototux.aare.notify.PhoneGuidance
import net.prototux.aare.ui.theme.AareTheme

/**
 * What kind of app an entry in the launcher is, which decides where its UI goes. [EXIT] has no UI:
 * it hands the screen back to the car's own.
 */
enum class CarAppKind { NAVIGATION, MEDIA, TEMPLATED, ASSISTANT, MESSAGING, PHONE_SCREEN, BROWSER, CAR_DATA, PERFORMANCE, HOME, OBD, STANDALONE, PHONE, SETTINGS, NOTIFICATIONS, EXIT }

/** One launchable app on the car screen. */
@Stable
class CarAppEntry(
    val id: String,
    val packageName: String,
    val label: String,
    val icon: Bitmap?,
    val kind: CarAppKind,
    /**
     * Takes the navigation app's place (rail, dashboard, "navigate to"): a hosted navigation app, or
     * a phone navigation app launched on the car screen ([CarAppKind.STANDALONE]).
     */
    val isNavigation: Boolean = kind == CarAppKind.NAVIGATION,
)

/** Only prefer explicitly enabled phone navigation. Spotify can also expose a media browser. */
internal fun preferredGtApps(entries: List<CarAppEntry>): List<CarAppEntry> {
    val preferred = entries.filter {
        when (it.packageName) {
            "com.waze", "com.google.android.apps.maps" -> it.kind == CarAppKind.STANDALONE && it.isNavigation
            "com.spotify.music" -> it.kind == CarAppKind.MEDIA || it.kind == CarAppKind.STANDALONE
            else -> false
        }
    }.map { it.packageName }.toSet()
    return entries.filterNot { it.packageName in preferred &&
        (it.kind == CarAppKind.TEMPLATED || it.kind == CarAppKind.NAVIGATION) }
}

@Stable
class NowPlaying(
    val appId: String,
    val title: String,
    val subtitle: String,
    val art: Bitmap?,
    val playing: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAtMs: Long,
)

internal enum class GtShortcut { PERFORMANCE, BACK }

/** The car UI's navigation: the dashboard, the app grid, or one app full screen. */
sealed interface CarScreen {
    data object Dashboard : CarScreen
    data object Launcher : CarScreen
    data class App(val appId: String) : CarScreen
}

/** A transient card, e.g. an incoming message or a toast from a car app. */
@Stable
class CarNotice(
    val key: String,
    val title: String,
    val text: String,
    val icon: Bitmap?,
    val actions: List<Pair<String, () -> Unit>> = emptyList(),
    val timeMs: Long = System.currentTimeMillis(),
    /** A message from a contact: its text is hidden while driving, like in the messaging screens. */
    val message: Boolean = false,
    /** A tap on it: its app on the car screen, if there is one. */
    val open: (() -> Unit)? = null,
)

/** Head-unit geometry: the drawable area inside the video margins, and the rail side. */
data class CarGeometry(
    val widthPx: Int,
    val heightPx: Int,
    val dpi: Int,
    /** Rail on the left (left-hand drive) or right. */
    val railStart: Boolean = true,
)

/**
 * All state the car UI reads. The session and hosts write it from the main thread.
 */
@Stable
class CarUiState {
    internal var gtWelcome by mutableStateOf(true)
    internal var gtHomeAvailable by mutableStateOf(false)
    internal val showAppGridButton get() = screen == CarScreen.Dashboard &&
        !gtMap && (gtWelcome || !gtHomeAvailable)

    internal fun returnToMustang() {
        gtMap = false
        gtWelcome = true
        secondaryAppId = null
        focusedPane = CarPane.PRIMARY
        screen = CarScreen.Dashboard
    }

    internal var gtMap by mutableStateOf(false)
    internal var gtTrip by mutableStateOf<GtTrip?>(null)
    var night by mutableStateOf(true)
    var screen by mutableStateOf<CarScreen>(CarScreen.Dashboard)
    /**
     * Every app the car can open, in the user's order: also the built-ins hidden from the app grid,
     * since the bell, the call card, the rail's phone button and the steering-wheel keys open them
     * from here. The grids show [launcherApps].
     */
    val apps = mutableStateListOf<CarAppEntry>()
    /** Ids of built-in apps (CarRuntime.HIDEABLE_BUILTIN_IDS) the user hid from the app grid only. */
    var launcherHidden by mutableStateOf<Set<String>>(emptySet())
    /** Keep Performance separate from navigation apps and the list of recents. */
    internal var performanceEntry by mutableStateOf<CarAppEntry?>(null)
    val launcherApps: List<CarAppEntry> get() =
        listOfNotNull(performanceEntry.takeIf { performanceAvailable }) + apps.withoutLauncherHidden(launcherHidden)
    var nowPlaying by mutableStateOf<NowPlaying?>(null)
    /** The navigation app whose map is shown on the dashboard. */
    var activeNavAppId by mutableStateOf<String?>(null)
    /** User opt-in lives for this projection only. Never copy it to a different navigation app. */
    private var widgetApps by mutableStateOf<Set<String>>(emptySet())

    internal var previewMapWidgets by mutableStateOf<Boolean?>(null)
    internal var savePreviewWidgets: (Boolean) -> Unit = {}

    internal fun widgetsEnabled(id: String) = previewMapWidgets ?: (id in widgetApps)

    internal fun toggleWidgets(id: String) {
        previewMapWidgets?.let {
            previewMapWidgets = !it
            savePreviewWidgets(!it)
            return
        }
        widgetApps = if (widgetsEnabled(id)) widgetApps - id else widgetApps + id
    }

    // Separate from overlays: never draw a gauge on the navigator's own surface.
    private val routeTiles = androidx.compose.runtime.mutableStateMapOf<String, Set<RouteTile>>()

    // Null on the head unit. An empty set in preview means explicitly switched off.
    internal var previewRouteTiles by mutableStateOf<Set<RouteTile>?>(null)

    // Real dashboard has separate, persistent choices. Never opt into map overlays here.
    internal var dashboardTiles by mutableStateOf<Set<RouteTile>?>(null)

    internal fun routeNavigatorId(): String? {
        if (previewRouteTiles != null) {
            val foreground = (screen as? CarScreen.App)?.appId
            if (foreground != null && app(foreground)?.isNavigation == true) return foreground
        }
        return activeNavAppId ?: if (dashboardTiles != null && screen == CarScreen.Dashboard) "gt-dashboard" else null
    }

    internal fun selectedTiles(id: String): Set<RouteTile> = previewRouteTiles ?: dashboardTiles ?: routeTiles[id].orEmpty()

    internal fun toggleRouteTile(id: String, tile: RouteTile) {
        if (gtShortcut() != GtShortcut.BACK) return
        val old = selectedTiles(id)
        val next = if (tile in old) old - tile else old + tile
        when {
            previewRouteTiles != null -> previewRouteTiles = next
            dashboardTiles != null -> dashboardTiles = next
            else -> routeTiles[id] = next
        }
    }

    internal fun visibleTiles(hostGuiding: Boolean): Set<RouteTile> {
        if (layout != CarLayout.TASKBAR || gtShortcut() != GtShortcut.PERFORMANCE) return emptySet()
        val id = routeNavigatorId() ?: return emptySet()
        if (screen != CarScreen.Dashboard && screen != CarScreen.App(id)) return emptySet()
        if (dashboardTiles == null && previewRouteTiles == null && !hostGuiding && trip == null && phoneGuidance == null) return emptySet()
        return selectedTiles(id)
    }

    // A taskbar action occupies no map space. Route guidance hides the map widgets, but
    // need not remove a parked shortcut. The runtime checks the live car again on tap.
    internal fun gtShortcut(): GtShortcut? {
        val entry = performanceEntry ?: return null
        if (!performanceAvailable || secondaryAppId != null || drivingRestricted || call != null ||
            notices.isNotEmpty() || listening || assistantAppId != null || assistantStandalonePkg != null) return null
        return when (val current = screen) {
            CarScreen.Dashboard -> GtShortcut.PERFORMANCE
            CarScreen.Launcher -> null
            is CarScreen.App -> when {
                current.appId == entry.id -> GtShortcut.BACK
                app(current.appId)?.isNavigation == true -> GtShortcut.PERFORMANCE
                else -> null
            }
        }
    }

    // Standalone maps have no CarAppConnection. Only a foreground navigation
    // surface may take this path, never a media app or a dashboard placeholder.
    internal fun standaloneMapReady(id: String, driving: Boolean): Boolean {
        if (driving || screen != CarScreen.App(id) || !canOfferWidgets(id, screen)) return false
        val entry = app(id) ?: return false
        return entry.kind == CarAppKind.STANDALONE && entry.isNavigation
    }

    /** Only the destination of a screen change can show widgets, never the outgoing layer. */
    internal fun canOfferWidgets(id: String, surface: CarScreen): Boolean {
        if (screen != surface || secondaryAppId != null || drivingRestricted ||
            (previewMapWidgets == null && (trip != null || phoneGuidance != null)) || call != null || notices.isNotEmpty() || listening ||
            assistantAppId != null || assistantStandalonePkg != null) return false
        return when (surface) {
            CarScreen.Dashboard -> activeNavAppId == id
            is CarScreen.App -> surface.appId == id
            CarScreen.Launcher -> false
        }
    }
    /** The media app the dashboard's media card controls. */
    var activeMediaAppId by mutableStateOf<String?>(null)
    val notices = mutableStateListOf<CarNotice>()
    internal var performanceAvailable by mutableStateOf(false)
    var drivingRestricted by mutableStateOf(false)
    var headUnitName by mutableStateOf("")
    var listening by mutableStateOf(false)
    /** Recent notifications (messages), newest first, for the notification centre. */
    val history = mutableStateListOf<CarNotice>()
    /** Notifications not seen in the notification centre yet. */
    var unseen by mutableStateOf(0)
    /** The dashboard's wallpaper: a built-in name, or "custom" with [wallpaperImage]. */
    var wallpaper by mutableStateOf("none")
    var wallpaperImage by mutableStateOf<Bitmap?>(null)
    /** The hosted navigation app's trip (next step, distances), for the cluster's turn card. */
    var trip by mutableStateOf<androidx.car.app.navigation.model.Trip?>(null)
    /** The package that sent [trip]: its maneuver icons are opened on that app's behalf. */
    var tripPackage by mutableStateOf<String?>(null)
    /** The weather next to the clock, if known and wanted. */
    var weather by mutableStateOf<Weather?>(null)
    /** The next calendar events, earliest first (a setting decides how many), for the dashboard. */
    var nextEvents by mutableStateOf<List<NextEvent>>(emptyList())
    /** The phone call ringing or on, if any. */
    var call by mutableStateOf<CarCall?>(null)
    /** The apps opened last, newest first (ids): the rail shows the recent ones. */
    val recentAppIds = mutableStateListOf<String>()
    /** The voice assistant showing as a bar over the screen (an app entry id), or null. */
    var assistantAppId by mutableStateOf<String?>(null)
    /** A phone assistant without a car app, opened on the car screen through the launcher (see [assistantAppId]). */
    var assistantStandalonePkg by mutableStateOf<String?>(null)
    /** How the assistant is stopped (Settings.ASSISTANT_STOP_*). */
    var assistantStopStyle by mutableStateOf(Settings.ASSISTANT_STOP_VOICE_BUTTON)
    /** The voice button is a stop button now: the assistant is on, and that's the chosen way to stop it. */
    val voiceButtonIsStop: Boolean
        get() = assistantStopStyle == Settings.ASSISTANT_STOP_VOICE_BUTTON &&
            (listening || assistantAppId != null || assistantStandalonePkg != null)
    /** Turn-by-turn from a navigation app running on the phone (Google Maps, Waze…). */
    var phoneGuidance by mutableStateOf<PhoneGuidance?>(null)
    /** Right-hand drive: the rail goes to the right, next to the driver. */
    var railOnRight by mutableStateOf(false)
    /** The driver sits on the right (right-hand drive): the voice button goes on that side. */
    var driverOnRight by mutableStateOf(false)
    /** The rail stays dark even with day colors (a setting). */
    var darkBar by mutableStateOf(false)
    /** The rail's status widgets, in order (a setting). */
    var railWidgets by mutableStateOf(RailWidget.DEFAULT)
    /** The rail's chosen apps, in order (a setting; empty = the rail's built-in set). */
    var railApps by mutableStateOf<List<String>>(emptyList())
    /** A narrower rail: smaller icons, tighter spacing (a setting). */
    var compactRail by mutableStateOf(false)
    /** The space between the rail's apps in dp (a setting; null = the standard one, [railGapDp]). */
    var railSpacing by mutableStateOf<Int?>(null)
    /** The dashboard's cards, in order (a setting). */
    var dashboardCards by mutableStateOf(DashCard.DEFAULT)
    /** The map keeps the big space wherever it is in [dashboardCards] (a setting). */
    var dashboardMapBig by mutableStateOf(false)
    /** The weather next to the clock (a setting; the weather card is one of [dashboardCards]). */
    var weatherInBar by mutableStateOf(true)
    /** The clock, phone signal and battery the bar shows: not those the car draws itself (and a setting). */
    var chrome by mutableStateOf(CarChrome.ALL)
    /** The theme (a setting, with the phone's accent colours if asked). */
    var theme by mutableStateOf(AareTheme)
    /** Where things go: a taskbar and dashboard, or a dock and app pages (a setting). */
    var layout by mutableStateOf(CarLayout.TASKBAR)
    /** The rail runs along the bottom instead of a side. */
    var railBottom by mutableStateOf(false)
    /** Split screen is on (a setting): an app can be opened beside the current one. */
    var splitScreenSetting by mutableStateOf(false)
    /** The app sharing the screen with the current one, when split; null for one pane. */
    var secondaryAppId by mutableStateOf<String?>(null)
    /** The primary pane's share of the content width while split; one of [snapSplitRatio]'s rest points. */
    var splitRatio by mutableStateOf(0.5f)
    /** Which pane the rotary/D-pad knob is in, while split: where a physical back key applies. */
    var focusedPane by mutableStateOf(CarPane.PRIMARY)
    /** Smart-home buttons and values (the phone's "Home actions"), for the Home card and app. */
    var home by mutableStateOf(HomeUi())
    /** Font-scale multiplier for the car screen's text (a setting). Independent of [controlScale]. */
    var textScale by mutableStateOf(1f)
    /** Multiplier for [net.prototux.aare.ui.theme.CarDimens] (touch targets, icons…) (a setting). */
    var controlScale by mutableStateOf(1f)

    fun app(id: String?): CarAppEntry? = apps.firstOrNull { it.id == id }
        ?: performanceEntry?.takeIf { it.id == id && performanceAvailable }
}

/** The smart-home buttons and values the car shows. */
@Immutable
data class HomeUi(val buttons: List<HomeButton> = emptyList(), val tiles: List<HomeTileUi> = emptyList()) {
    val isEmpty: Boolean get() = buttons.isEmpty() && tiles.isEmpty()
}

/** One action's button: [confirm] asks first; [running] while it is being sent. */
@Immutable
data class HomeButton(val id: String, val label: String, val confirm: Boolean, val onCard: Boolean, val running: Boolean)

/** One value: [value] null while unknown; [failed] when the last update didn't work. */
@Immutable
data class HomeTileUi(val id: String, val label: String, val value: String?, val unit: String, val failed: Boolean)

/** These apps without the [hidden] ones, for the app grid: everything else still reaches them. */
internal fun List<CarAppEntry>.withoutLauncherHidden(hidden: Set<String>): List<CarAppEntry> =
    if (hidden.isEmpty()) this else filter { it.id !in hidden }

/** A phone call, ringing or on, for the car's call card. */
@Stable
data class CarCall(val ringing: Boolean, val name: String, val sinceMs: Long)

/** Actions the car UI asks for; implemented by the session. */
interface CarActions {
    fun openApp(app: CarAppEntry)
    fun goHome()
    fun leavePerformance() { goHome() }
    fun openLauncher()
    fun assistant()
    fun mediaPlayPause()
    fun mediaNext()
    fun mediaPrevious()
    fun dismissNotice(notice: CarNotice)
    fun answerCall()
    fun endCall()
    /** Navigate to a place (an address or a name) in the car's navigation app. */
    fun navigateTo(place: String)
    /** Opens [app] beside the current one (a long-press in the rail): only for [canOpenBeside] kinds. */
    fun openBeside(app: CarAppEntry)
    /** Closes the second pane; the current app stays, full screen. */
    fun closeSplit()
    /** The divider was released at this raw ratio (0..1 of the primary pane's share): snaps it, or
     * closes whichever pane the drag reached the edge of. */
    fun commitSplitRatio(raw: Float)
    /** The rotary/D-pad knob (or a tap) moved into this pane. */
    fun focusPane(pane: CarPane)
    /** Send a home action (its confirmation, if it has one, was already asked). */
    fun runHomeAction(id: String)
}

/** The app a message from [packageName] opens: its conversations where the car screen has them, else any app of it. */
fun messageApp(apps: List<CarAppEntry>, packageName: String): CarAppEntry? =
    apps.filter { it.packageName == packageName }.let { own -> own.firstOrNull { it.kind == CarAppKind.MESSAGING } ?: own.firstOrNull() }

/** The standard space between the rail's apps, in dp: tighter on a [compact] rail, wider on a [bottom] bar. */
fun railGapDp(compact: Boolean, bottom: Boolean): Int = (if (compact) 6 else 8) + (if (bottom) 4 else 0)
