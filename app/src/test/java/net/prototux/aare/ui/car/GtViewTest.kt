package net.prototux.aare.ui.car

import org.junit.Assert.*
import org.junit.Test

class GtViewTest {
    @Test fun heading() {
        val p=GtPoint(51.0,4.0)
        assertEquals(0.0,gtHeading(p,GtPoint(51.01,4.0)),0.01)
        assertEquals(90.0,gtHeading(p,GtPoint(51.0,4.01)),0.01)
        assertEquals(270.0,gtHeading(p,GtPoint(51.0,3.99)),0.01)
    }
    @Test fun junctions() {
        assertEquals(17,gtZoom(16,144,true))
        assertEquals(16,gtZoom(16,300,true))
        assertEquals(13,gtZoom(13,110,true))
        assertEquals(18,gtZoom(18,30,true))
        assertEquals("←",gtSymbol("Ga links · Steenweg"))
        assertEquals("↑",gtSymbol("Ga rechtdoor · rechts"))
    }
}