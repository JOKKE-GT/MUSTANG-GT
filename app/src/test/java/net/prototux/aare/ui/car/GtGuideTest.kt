package net.prototux.aare.ui.car

import org.junit.Assert.*
import org.junit.Test

class GtGuideTest {
    private val a=GtPoint(51.0,4.0)
    private val b=GtPoint(51.01,4.0)
    private val track=GtTrack(listOf(a,a,b))
    @Test fun demoAndProgress() {
        assertEquals(1112.0,track.length,1.0)
        assertEquals(51.005,track.point(track.length/2).lat,0.00001)
        assertEquals(b,track.point(99999.0))
        assertEquals(556.0,track.match(GtPoint(51.005,4.0)).along,1.0)
        assertTrue(track.match(GtPoint(51.005,4.01)).gap>600)
    }
    @Test fun dutchTurns() {
        assertEquals("Ga links · Markt",gtInstruction("turn","left",0,"Markt"))
        assertEquals("Rotonde, afrit 2",gtInstruction("roundabout","right",2,""))
        assertEquals("Bestemming",gtInstruction("arrive","",0,""))
    }
    @Test fun recentPlaces() {
        val history=gtRecent(" Turnhout ",listOf("TURNHOUT","Gent")+(1..15).map { it.toString() })
        assertEquals(12,history.size)
        assertEquals(listOf("Turnhout","Gent"),history.take(2))
    }
}