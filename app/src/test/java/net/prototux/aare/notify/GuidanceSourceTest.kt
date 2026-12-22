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

    @Test fun mapsAlsoYieldsToAnActiveCarRoute() {
        for (hosted in listOf(false, true)) {
            assertTrue(usePhoneGuidance(MAPS_PACKAGE, hosted, false))
            assertFalse(usePhoneGuidance(MAPS_PACKAGE, hosted, true))
        }
    }

    @Test fun destinationStaysOneParameter() {
        for (pkg in listOf(WAZE_PACKAGE, MAPS_PACKAGE)) {
            val url = phoneRouteUrl(pkg, "  Café + A&B #1 ")!!
            assertTrue(url.contains("Caf%C3%A9%20%2B%20A%26B%20%231"))
            assertTrue(phoneRouteUrl(pkg, "  ") == null)
        }
        assertTrue(phoneRouteUrl("other", "Turnhout") == null)
        assertTrue(phoneRouteUrl(MAPS_PACKAGE, "Gent")!!.endsWith("destination=Gent"))
        assertTrue(phoneRouteUrl(WAZE_PACKAGE, "Gent")!!.contains("?q=Gent&navigate=yes"))
    }
}
