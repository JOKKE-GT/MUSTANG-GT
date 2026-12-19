package net.prototux.aare.ui.car

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MustangWidgetsTest {
    private val map = CarScreen.App("nav")
    private val ui = CarUiState().apply { screen = map; activeNavAppId = "nav" }

    private fun visible(surface: CarScreen = map) =
        ui.canOfferWidgets("nav", surface) && ui.widgetsEnabled("nav")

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
