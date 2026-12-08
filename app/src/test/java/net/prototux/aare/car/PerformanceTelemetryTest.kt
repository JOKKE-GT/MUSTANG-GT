package net.prototux.aare.car

import aap_protobuf.service.sensorsource.message.GearOuterClass.Gear
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformanceTelemetryTest {
    private val now = 10_000L
    private val parked = CarData.State(
        connected = true,
        connectionId = 1,
        speed = speed(0f, now),
        gear = CarData.Timed(Gear.GEAR_PARK.number, now - 60_000),
        drivingStatus = CarData.Timed(0, now - 60_000),
    )

    @Test
    fun accessRequiresParkStatusAndFreshStandstill() {
        assertTrue(accessible(parked))
        assertFalse(accessible(parked.copy(speed = speed(0.1f, now))))
        assertFalse(accessible(parked.copy(speed = speed(0f, now - PERFORMANCE_FRESH_MS - 1))))
        assertFalse(accessible(parked.copy(speed = speed(0f, now + 1))))
        assertFalse(accessible(parked.copy(speed = null)))
        assertFalse(accessible(parked.copy(gear = null)))
        assertFalse(accessible(parked.copy(gear = CarData.Timed(Gear.GEAR_DRIVE.number, now))))
        assertFalse(accessible(parked.copy(drivingStatus = null)))
        assertFalse(accessible(parked.copy(drivingStatus = CarData.Timed(1, now))))
        assertFalse(accessible(parked, restricted = true))
    }

    @Test
    fun onlyDisconnectedPreviewGetsAccessWithoutParkSignals() {
        assertFalse(accessible(CarData.State()))
        assertTrue(accessible(CarData.State(), preview = true))
        assertFalse(accessible(CarData.State(), preview = true, restricted = true))
        assertFalse(accessible(parked, preview = true))
    }

    @Test
    fun calculatesSignedGAndHandlesCompassWrap() {
        val monitor = PerformanceMonitor()
        val driving = parked.copy(gear = CarData.Timed(Gear.GEAR_DRIVE.number, now))
        monitor.update(driving.copy(speed = speed(18f, now - 500), compass = compass(359f, now - 500)), now - 500)
        val current = driving.copy(speed = speed(20f, now), compass = compass(1f, now))
        val sample = monitor.update(current, now).sample
        assertEquals(4f / STANDARD_GRAVITY, sample.longitudinalG!!, 0.001f)
        assertEquals(20f * Math.toRadians(4.0).toFloat() / STANDARD_GRAVITY, sample.lateralG!!, 0.001f)
        val braking = current.copy(speed = speed(17f, now + 500), compass = compass(359f, now + 500))
        val brakingReading = monitor.update(braking, now + 500)
        assertTrue(brakingReading.sample.longitudinalG!! < 0f)
        assertTrue(brakingReading.sample.lateralG!! < 0f)
        assertEquals(6f / STANDARD_GRAVITY, brakingReading.peaks.longitudinalG!!, 0.001f)
    }

    @Test
    fun expiresSamplesButKeepsHistoricalPeaksUntilReset() {
        val monitor = PerformanceMonitor()
        val car = parked.copy(speed = speed(10f, now), compass = compass(120f, now),
            altitudeMeters = CarData.Timed(-5f, now))
        val current = monitor.update(car, now).sample
        assertEquals(120f, current.headingDeg!!, 0f)
        assertEquals(-5f, current.altitudeMeters!!, 0f)
        assertEquals(100f * kotlin.math.tan(Math.toRadians(5.0)).toFloat(), current.gradePercent!!, 0.001f)
        assertNull(current.powerKw)
        assertNull(current.regenerationKw)
        val late = monitor.update(car, now + PERFORMANCE_FRESH_MS + 1)
        assertEquals(PerformanceTelemetry(), late.sample)
        assertEquals(36f, late.peaks.speedKmh!!, 0f)
        monitor.resetPeaks()
        assertEquals(PerformancePeaks(), monitor.update(car, now).peaks)
    }

    @Test
    fun rejectsMissingInvalidAndCrossSessionSamples() {
        val monitor = PerformanceMonitor()
        monitor.update(parked.copy(speed = speed(12f, now - 500)), now - 500)
        val next = parked.copy(connectionId = 2, speed = speed(0f, now))
        val reading = monitor.update(next, now)
        assertNull(reading.sample.longitudinalG)
        assertEquals(0f, reading.peaks.speedKmh!!, 0f)
        val missing = next.copy(speed = null, compass = compass(Float.NaN, now), altitudeMeters = CarData.Timed(Float.NaN, now))
        val invalid = monitor.update(missing, now).sample
        assertNull(invalid.speedKmh)
        assertNull(invalid.headingDeg)
        assertNull(invalid.altitudeMeters)
        assertNull(monitor.update(next.copy(speed = speed(1f, now + 500)), now + 500).sample.longitudinalG)
        assertEquals(LivePerformance(), monitor.update(CarData.State(), now + 500))
    }

    @Test
    fun lateralNeedsAlignedSamplesAndKnownForwardGear() {
        val monitor = PerformanceMonitor()
        val old = parked.copy(speed = speed(10f, now - 1000), compass = compass(90f, now - 1000))
        monitor.update(old, now - 1000)
        val misaligned = old.copy(gear = CarData.Timed(Gear.GEAR_DRIVE.number, now),
            speed = speed(10f, now), compass = compass(92f, now - 700))
        assertNull(monitor.update(misaligned, now).sample.lateralG)
        val park = misaligned.copy(gear = parked.gear, compass = compass(94f, now))
        assertNull(monitor.update(park, now).sample.lateralG)
    }

    private fun accessible(car: CarData.State, preview: Boolean = false, restricted: Boolean = false) =
        performanceAccessible(car, preview, restricted, now)

    private fun speed(mps: Float, time: Long) = CarData.Timed(CarData.Speed(mps, null, null), time)
    private fun compass(bearing: Float, time: Long) = CarData.Timed(CarData.Compass(bearing, 5f, -2f), time)
}
