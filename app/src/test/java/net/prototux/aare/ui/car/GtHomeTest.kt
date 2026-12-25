package net.prototux.aare.ui.car

import org.junit.Assert.*
import org.junit.Test

class GtHomeTest {
    @Test fun dashboardAndMapOfferHomeThenGrid() {
        val ui = CarUiState()
        ui.gtHomeAvailable = true
        ui.gtWelcome = false
        assertFalse(ui.showAppGridButton)
        ui.gtMap = true
        ui.returnToMustang()
        assertTrue(ui.showAppGridButton)
        assertFalse(ui.gtMap)
        assertTrue(ui.gtWelcome)
        ui.screen = CarScreen.App("music")
        ui.secondaryAppId = "nav"
        ui.focusedPane = CarPane.SECONDARY
        ui.returnToMustang()
        assertEquals(CarScreen.Dashboard, ui.screen)
        assertNull(ui.secondaryAppId)
        assertEquals(CarPane.PRIMARY, ui.focusedPane)
    }

    @Test fun unavailableWelcomeKeepsAppsReachable() {
        val ui = CarUiState()
        ui.gtWelcome = false
        ui.gtHomeAvailable = false
        assertTrue(ui.showAppGridButton)
    }
}