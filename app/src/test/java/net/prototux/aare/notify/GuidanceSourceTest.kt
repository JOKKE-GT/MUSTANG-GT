package net.prototux.aare.notify

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidanceSourceTest {
    @Test fun discoveringWazeDoesNotDiscardItsDirections() {
        assertTrue(usePhoneGuidance("com.waze", hosted = true, nativeRoute = false))
        assertTrue(usePhoneGuidance("com.waze", hosted = false, nativeRoute = false))
    }

    @Test fun anyActiveNativeRouteTakesPriorityAndEndingItRestoresFallback() {
        for (hosted in listOf(false, true)) {
            assertFalse(usePhoneGuidance("com.waze", hosted, nativeRoute = true))
            assertTrue(usePhoneGuidance("com.waze", hosted, nativeRoute = false))
        }
    }

    @Test fun otherNavigationAppsKeepTheirPolicy() {
        for (active in listOf(false, true)) {
            assertFalse(usePhoneGuidance("other", hosted = true, nativeRoute = active))
            assertTrue(usePhoneGuidance("other", hosted = false, nativeRoute = active))
        }
    }
}
