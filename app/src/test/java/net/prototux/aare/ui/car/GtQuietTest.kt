package net.prototux.aare.ui.car
import org.junit.Assert.*
import org.junit.Test

class GtQuietTest {
    @Test fun noRepeatOrChatter() {
        val gate=GtSpeechGate()
        val a=GtTurn(400.0,"Ga links")
        val b=GtTurn(520.0,"Ga rechts")
        assertFalse(gate.due(a,500,0))
        assertTrue(gate.due(a,240,1000))
        gate.mark(a,1000)
        assertFalse(gate.due(a,55,12000))
        assertFalse(gate.due(b,70,9000))
        assertTrue(gate.due(b,40,11000))
        assertFalse(gate.due(GtTurn(900.0,"Ga rechtdoor"),200,22000))
    }
    @Test fun gradual() {
        assertEquals(1f,gtMagnify(16,220,true),0.001f)
        assertTrue(gtMagnify(16,150,true) in 1.1f..1.3f)
        assertEquals(1.38f,gtMagnify(16,50,true),0.001f)
        assertEquals(1f,gtMagnify(16,50,false),0.001f)
    }
}