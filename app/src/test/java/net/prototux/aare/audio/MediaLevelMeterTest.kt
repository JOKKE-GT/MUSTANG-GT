package net.prototux.aare.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaLevelMeterTest {
    private val meter = MediaLevelMeter()
    private val sound = byteArrayOf(127, 127, 0, 64, 0, -64, 42, 42)

    @Test fun halfScaleSignedPcmIsMinusSixAndHeadersStayOutOfMeasurement() {
        val before = sound.copyOf()
        meter.observe(true)
        meter.accept(sound, 2, 4, 10)
        assertNull(meter.reading(10))
        meter.accept(sound, 2, 4, 760)
        assertEquals(MediaLevelMeter.Level(-6, -6, 760), meter.reading(760))
        assertArrayEquals(before, sound)
    }

    @Test fun negativeFullScaleAndZeroGiveDifferentAverageAndPeak() {
        meter.observe(true)
        for (now in listOf(0L, 800L)) meter.accept(byteArrayOf(0, -128, 0, 0), 0, 4, now)
        assertEquals(MediaLevelMeter.Level(-3, 0, 800), meter.reading(900))
        assertNull(meter.reading(2400))
    }

    @Test fun silenceIsDifferentFromANonexistentCapture() {
        for (now in listOf(0L, 800L)) meter.accept(sound, 2, 4, now)
        assertNull(meter.reading(850))
        meter.observe(true)
        for (now in listOf(900L, 1700L)) meter.accept(ByteArray(16), 0, 16, now)
        assertEquals(MediaLevelMeter.Level(null, null, 1700), meter.reading(1700))
        meter.observe(false)
        assertNull(meter.reading(1701))
    }

    @Test fun aLongGapStartsANewWindow() {
        meter.observe(true)
        meter.accept(sound, 2, 4, 0)
        meter.accept(ByteArray(4), 0, 4, 5000)
        assertNull(meter.reading(5000))
        meter.accept(ByteArray(4), 0, 4, 5800)
        assertEquals(MediaLevelMeter.Level(null, null, 5800), meter.reading(5800))
    }
}
