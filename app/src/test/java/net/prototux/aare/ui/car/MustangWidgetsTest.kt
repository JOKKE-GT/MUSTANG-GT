package net.prototux.aare.ui.car

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MustangWidgetsTest {
    private val map = CarScreen.App("nav")
    private val ui = CarUiState().apply { screen = map; activeNavAppId = "nav" }

    private fun visible(surface: CarScreen = map) =
        ui.canOfferWidgets("nav", surface) && ui.widgetsEnabled("nav")

    private fun enablePerformance() {
        ui.performanceEntry = CarAppEntry("gt", "app", "Performance", null, CarAppKind.PERFORMANCE)
        ui.apps.add(CarAppEntry("nav", "maps", "Maps", null, CarAppKind.NAVIGATION))
        ui.performanceAvailable = true
    }

    @Test fun parkedShortcutSurvivesGuidanceWithoutRevealingWidgets() {
        enablePerformance()
        ui.toggleWidgets("nav")
        ui.phoneGuidance = net.prototux.aare.notify.PhoneGuidance(
            "route", "maps", "Maps", "100 m", "Turn", "", null, null, "Turn")
        assertFalse(visible())
        assertTrue(ui.gtShortcut() == GtShortcut.PERFORMANCE)
        ui.screen = CarScreen.Dashboard
        assertFalse(visible(CarScreen.Dashboard))
        assertTrue(ui.gtShortcut() == GtShortcut.PERFORMANCE)
        ui.screen = CarScreen.App("gt")
        assertTrue(ui.gtShortcut() == GtShortcut.BACK)
        ui.screen = map
        ui.phoneGuidance = null
        assertTrue(visible())
    }

    @Test fun shortcutNeedsLiveAccessAndAppropriateScreen() {
        assertTrue(ui.gtShortcut() == null)
        enablePerformance()
        ui.performanceAvailable = false
        assertTrue(ui.gtShortcut() == null)
        ui.performanceAvailable = true
        ui.drivingRestricted = true
        assertTrue(ui.gtShortcut() == null)
        ui.drivingRestricted = false
        ui.secondaryAppId = "media"
        assertTrue(ui.gtShortcut() == null)
        ui.secondaryAppId = null
        ui.screen = CarScreen.Launcher
        assertTrue(ui.gtShortcut() == null)
        ui.screen = CarScreen.App("unrelated")
        assertTrue(ui.gtShortcut() == null)
        ui.screen = map
        assertTrue(ui.gtShortcut() == GtShortcut.PERFORMANCE)
    }

    @Test fun phoneAndAssistantTakePriorityOverShortcut() {
        enablePerformance()
        ui.call = CarCall(true, "caller", 0)
        assertTrue(ui.gtShortcut() == null)
        ui.call = null
        ui.listening = true
        assertTrue(ui.gtShortcut() == null)
        ui.listening = false
        ui.assistantStandalonePkg = "voice"
        assertTrue(ui.gtShortcut() == null)
        ui.assistantStandalonePkg = null
        ui.notices.add(CarNotice("id", "alert", "text", null))
        assertTrue(ui.gtShortcut() == null)
        ui.notices.clear()
        assertTrue(ui.gtShortcut() == GtShortcut.PERFORMANCE)
    }

    @Test fun dashboardDefaultsNeedParkButNoRouteOrPreview() {
        enablePerformance()
        ui.dashboardTiles = setOf(RouteTile.ENERGY, RouteTile.ATTITUDE)
        ui.screen = CarScreen.Dashboard
        ui.activeNavAppId = null
        assertTrue(ui.visibleTiles(false).size == 2)
        ui.drivingRestricted = true
        assertTrue(ui.visibleTiles(false).isEmpty())
        ui.drivingRestricted = false
        ui.activeNavAppId = "nav"
        ui.screen = CarScreen.App("gt")
        ui.toggleRouteTile("nav", RouteTile.ENERGY)
        ui.screen = map
        assertTrue(ui.visibleTiles(false) == setOf(RouteTile.ATTITUDE))
        assertFalse(ui.widgetsEnabled("nav"))
    }

    @Test fun onlyReplaceHostedAppsWithUsableAlternatives() {
        val waze = CarAppEntry("w", "com.waze", "Waze", null, CarAppKind.NAVIGATION)
        val phone = CarAppEntry("p", "com.waze", "Waze", null, CarAppKind.STANDALONE, true)
        val spotify = CarAppEntry("s", "com.spotify.music", "Spotify", null, CarAppKind.TEMPLATED)
        val media = CarAppEntry("m", "com.spotify.music", "Spotify", null, CarAppKind.MEDIA)
        assertTrue(preferredGtApps(listOf(waze, spotify)) == listOf(waze, spotify))
        assertTrue(preferredGtApps(listOf(waze, phone, spotify, media)) == listOf(phone, media))
    }

    private fun choose(vararg tiles: RouteTile) {
        enablePerformance()
        ui.screen = CarScreen.App("gt")
        tiles.forEach { ui.toggleRouteTile("nav", it) }
        ui.screen = map
    }

    @Test fun routeTilesAreOptInAndDoNotEnableMapOverlays() {
        choose(RouteTile.ENERGY, RouteTile.ATTITUDE, RouteTile.ACCEL)
        assertTrue(ui.visibleTiles(false).isEmpty())
        assertTrue(ui.visibleTiles(true) == RouteTile.entries.toSet() - RouteTile.GPS)
        assertFalse(ui.widgetsEnabled("nav"))
        ui.screen = CarScreen.Dashboard
        assertTrue(ui.visibleTiles(true).size == 3)
        ui.activeNavAppId = "other"
        assertTrue(ui.visibleTiles(true).isEmpty())
        assertTrue(CarUiState().selectedTiles("nav").isEmpty())
    }

    @Test fun phoneRouteAndIndependentSwitches() {
        choose(RouteTile.ENERGY, RouteTile.ATTITUDE, RouteTile.ENERGY)
        ui.phoneGuidance = net.prototux.aare.notify.PhoneGuidance(
            "route", "maps", "Maps", "100 m", "Turn", "", null, null, "Turn")
        assertTrue(ui.visibleTiles(false) == setOf(RouteTile.ATTITUDE))
        assertFalse(ui.canOfferWidgets("nav", map))
        ui.phoneGuidance = null
        assertTrue(ui.visibleTiles(false).isEmpty())
    }

    @Test fun routeTilesRespectInterruptionsAndParkGate() {
        choose(RouteTile.ACCEL)
        ui.call = CarCall(true, "call", 0)
        assertTrue(ui.visibleTiles(true).isEmpty())
        ui.call = null
        ui.secondaryAppId = "music"
        assertTrue(ui.visibleTiles(true).isEmpty())
        ui.secondaryAppId = null
        ui.drivingRestricted = true
        assertTrue(ui.visibleTiles(true).isEmpty())
        ui.drivingRestricted = false
        ui.performanceAvailable = false
        assertTrue(ui.visibleTiles(true).isEmpty())
        ui.toggleRouteTile("nav", RouteTile.ENERGY)
        ui.performanceAvailable = true
        assertTrue(ui.visibleTiles(true) == setOf(RouteTile.ACCEL))
        ui.screen = CarScreen.Launcher
        assertTrue(ui.visibleTiles(true).isEmpty())
    }

    @Test fun compactStripLeavesRoomForMap() {
        assertTrue(routeFits(360.dp, 650.dp))
        assertTrue(routeFits(700.dp, 380.dp))
        assertFalse(routeFits(280.dp, 650.dp))
        assertFalse(routeFits(360.dp, 310.dp))
    }

    @Test fun previewShowsAllTilesOnForegroundMapWithoutGuidance() {
        enablePerformance()
        ui.previewRouteTiles = previewTilesFromNames(null)
        ui.activeNavAppId = null
        assertTrue(ui.routeNavigatorId() == "nav")
        assertTrue(ui.visibleTiles(false) == RouteTile.entries.toSet())
        ui.screen = CarScreen.Dashboard
        assertTrue(ui.visibleTiles(false).isEmpty())
        ui.activeNavAppId = "nav"
        assertTrue(ui.visibleTiles(false).size == 4)
    }

    @Test fun previewHonoursSavedChoicesIncludingAllOff() {
        enablePerformance()
        ui.previewRouteTiles = previewTilesFromNames(setOf("ACCEL", "obsolete", "GPS_OFF"))
        assertTrue(ui.visibleTiles(false) == setOf(RouteTile.ACCEL))
        ui.screen = CarScreen.App("gt")
        ui.toggleRouteTile("preview", RouteTile.ACCEL)
        val saved = ui.selectedTiles("preview").map { it.name }.toSet()
        assertTrue(saved.isEmpty())
        ui.previewRouteTiles = previewTilesFromNames(saved)
        ui.screen = map
        assertTrue(ui.visibleTiles(true).isEmpty())
    }

    @Test fun gpsStartsEnabledAndRemembersOptOut() {
        assertTrue(RouteTile.GPS in previewTilesFromNames(setOf("ENERGY")))
        for (mask in 0 until 16) {
            val selection = RouteTile.entries.filter { mask and (1 shl it.ordinal) != 0 }.toSet()
            assertTrue(previewTilesFromNames(previewTileNames(selection)) == selection)
        }
    }

    @Test fun gpsRejectsStaleOrUnreliableReadings() {
        assertTrue(validGpsKmh(25f, 100, 0.3f) == 90f)
        assertTrue(validGpsKmh(0f, 0, null) == 0f)
        assertTrue(validGpsKmh(10f, 2501, null) == null)
        assertTrue(validGpsKmh(10f, 1, 3f) == null)
        assertTrue(validGpsKmh(Float.NaN, 0, null) == null)
    }

    @Test fun previewMapWidgetsSurviveGuidanceAndRememberTheSwitch() {
        enablePerformance()
        ui.previewMapWidgets = true
        var saved: Boolean? = null
        ui.savePreviewWidgets = { saved = it }
        ui.phoneGuidance = net.prototux.aare.notify.PhoneGuidance(
            "route", "maps", "Maps", "100 m", "Turn", "", null, null, "Turn")
        assertTrue(visible())
        ui.toggleWidgets("nav")
        assertTrue(saved == false)
        assertFalse(visible())
        assertTrue(ui.canOfferWidgets("nav", map))
        ui.toggleWidgets("nav")
        assertTrue(saved == true)
        ui.drivingRestricted = true
        assertFalse(visible())
        ui.drivingRestricted = false
        ui.listening = true
        assertFalse(visible())
    }

    @Test fun previewStillRespectsParkAndScreenGates() {
        enablePerformance()
        ui.previewRouteTiles = previewTilesFromNames(null)
        ui.drivingRestricted = true
        assertTrue(ui.visibleTiles(true).isEmpty())
        ui.drivingRestricted = false
        ui.screen = CarScreen.App("gt")
        assertTrue(ui.visibleTiles(true).isEmpty())
        ui.screen = CarScreen.Launcher
        assertTrue(ui.visibleTiles(true).isEmpty())
    }

    @Test fun hideDuringSwitchThenRestoreOnSameNavigator() {
        assertFalse(visible())
        ui.toggleWidgets("nav")
        assertTrue(visible())
        ui.screen = CarScreen.Launcher
        assertFalse(visible())
        assertFalse(visible(CarScreen.Launcher))
        ui.screen = CarScreen.Dashboard
        assertFalse(visible())
        assertTrue(visible(CarScreen.Dashboard))
        ui.activeNavAppId = "another"
        assertFalse(visible(CarScreen.Dashboard))
        ui.screen = map
        assertTrue(visible())
    }

    @Test fun manualHideAndNewSessionStayOff() {
        ui.toggleWidgets("nav")
        assertFalse(ui.widgetsEnabled("another"))
        assertFalse(CarUiState().widgetsEnabled("nav"))
        ui.toggleWidgets("nav")
        ui.screen = CarScreen.Launcher
        ui.screen = map
        assertFalse(visible())
    }

    @Test fun driveAndSplitScreenNeverOfferWidgets() {
        ui.toggleWidgets("nav")
        ui.drivingRestricted = true
        assertFalse(visible())
        ui.drivingRestricted = false
        ui.secondaryAppId = "music"
        assertFalse(visible())
        ui.secondaryAppId = null
        assertTrue(visible())
    }

    @Test fun callsAssistantAndNotificationsTemporarilyTakePrecedence() {
        ui.toggleWidgets("nav")
        ui.call = CarCall(true, "caller", 0)
        assertFalse(visible())
        ui.call = null
        ui.assistantStandalonePkg = "voice"
        assertFalse(visible())
        ui.assistantStandalonePkg = null
        ui.listening = true
        assertFalse(visible())
        ui.listening = false
        ui.notices.add(CarNotice("id", "alert", "text", null))
        assertFalse(visible())
        ui.notices.clear()
        assertTrue(visible())
    }

    @Test fun standaloneMapNeedsParkedForegroundNavigation() {
        ui.previewMapWidgets = true
        ui.apps.add(CarAppEntry("nav", "com.waze", "Waze", null, CarAppKind.STANDALONE, isNavigation = true))
        assertTrue(ui.standaloneMapReady("nav", false))
        assertFalse(ui.standaloneMapReady("nav", true))
        ui.drivingRestricted = true
        assertFalse(ui.standaloneMapReady("nav", false))
        ui.drivingRestricted = false
        ui.screen = CarScreen.Dashboard
        assertFalse(ui.standaloneMapReady("nav", false))
        ui.screen = map
        ui.apps.clear()
        ui.apps.add(CarAppEntry("nav", "video", "Video", null, CarAppKind.STANDALONE))
        assertFalse(ui.standaloneMapReady("nav", false))
    }

    @Test fun fusedSpeedRequiresAccuracyAndRealFreshMeasurement() {
        assertTrue(usableSpeedFix(false, false, 19f, 50L, 0.4f))
        assertTrue(usableSpeedFix(true, false, 0f, 10L, null))
        assertFalse(usableSpeedFix(false, false, 19f, 50L, null))
        assertFalse(usableSpeedFix(false, false, 19f, 50L, 2f))
        assertFalse(usableSpeedFix(false, true, 19f, 50L, 0.4f))
        assertFalse(usableSpeedFix(false, false, 19f, 2501L, 0.4f))
    }
}
