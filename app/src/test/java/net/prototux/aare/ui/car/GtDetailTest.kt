package net.prototux.aare.ui.car

import org.junit.Assert.*
import org.junit.Test

class GtDetailTest {
    @Test fun priorityFollowsBend() {
        val grid=gtAheadGrid(20.3,30.2,listOf(20 to 29,20 to 28,21 to 27,22 to 27))
        assertEquals(20 to 30,grid.first())
        assertTrue(grid.indexOf(22 to 27) in 1 until grid.indexOf(18 to 32))
        assertEquals(grid.size,grid.distinct().size)
        assertTrue(grid.size<=88)
    }
    @Test fun onlyTiltedOrthophotos() {
        assertNull(gtDetailLevel(13,true))
        assertNull(gtDetailLevel(16,false))
        assertEquals(18,gtDetailLevel(16,true))
        assertEquals(20,gtDetailLevel(18,true))
    }
    @Test fun detailAndRouteStayAligned() {
        val p=GtPoint(51.32,4.94)
        for(z in 14..18) {
            val detail=gtDetailLevel(z,true)!!
            assertEquals(p.x(z),p.x(detail)*0.25,1e-8)
            assertEquals(p.y(z),p.y(detail)*0.25,1e-8)
        }
    }
    @Test fun centerFirstAndNeighborReuse() {
        val grid=gtDetailGrid(100.2,110.6)
        assertEquals(100 to 110,grid.first())
        assertEquals(49,grid.toSet().size)
        assertEquals(42,grid.intersect(gtDetailGrid(101.2,110.6).toSet()).size)
    }
}