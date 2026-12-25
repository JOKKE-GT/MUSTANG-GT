package net.prototux.aare.ui.car

import org.junit.Assert.assertEquals
import org.junit.Test

class GtPadTest {
    @Test fun addressInput() {
        val keys = listOf("Spatie","A","Spatie","Spatie","1","2","⌫","3")
        assertEquals("A 13",keys.fold("",::gtEdit))
        assertEquals("",gtEdit("A 13","Wis"))
        assertEquals("",gtEdit("","⌫"))
        assertEquals(150,gtEdit("a".repeat(150),"b").length)
    }
}