package net.prototux.aare.ui.car

import org.junit.Assert.*
import org.junit.Test

class GtMapTest {
    @Test fun mercator() {
        assertEquals(4096.0,GtPoint(0.0,0.0).y(13),0.00001)
        assertEquals(4096.0,GtPoint(0.0,0.0).x(13),0.00001)
        assertTrue(GtPoint(51.0,5.0).y(13)<4096)
        assertTrue(GtPoint(90.0,0.0).y(13).isFinite())
    }
    @Test fun tileOrder() {
        assertTrue(gtTile(13,42,55).endsWith("/13/55/42.jpg"))
        assertTrue(gtTile(16,42,55).endsWith("TILEROW=55&TILECOL=42"))
    }
}
