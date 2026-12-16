package net.prototux.aare.host

import androidx.car.app.model.SearchTemplate
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.navigation.model.RoutePreviewNavigationTemplate
import androidx.car.app.navigation.model.PlaceListNavigationTemplate
import androidx.car.app.navigation.model.MapWithContentTemplate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MustangNavigationOverlayTest {
    @Test
    fun onlyKnownNavigationCanvasCanShowOverlay() {
        assertTrue(allowsMustangNavigationOverlay(NavigationTemplate::class.java))
        assertFalse(allowsMustangNavigationOverlay(SearchTemplate::class.java))
        assertFalse(allowsMustangNavigationOverlay(RoutePreviewNavigationTemplate::class.java))
        assertFalse(allowsMustangNavigationOverlay(PlaceListNavigationTemplate::class.java))
        assertFalse(allowsMustangNavigationOverlay(MapWithContentTemplate::class.java))
        assertFalse(allowsMustangNavigationOverlay(null))
    }
}
