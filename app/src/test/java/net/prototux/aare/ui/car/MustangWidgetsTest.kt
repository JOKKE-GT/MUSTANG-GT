package net.prototux.aare.ui.car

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
}
