package net.prototux.aare.ui.car

import net.prototux.aare.car.PerformancePeaks
import net.prototux.aare.obdapp.track.SpeedTests
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MustangPerformanceDemoTest {
    @Test
    fun cycleSimulatesEveryInstrumentAndCompletesBothTimers() {
        val recorder = MustangDemoRecorder()
        val samples = List(16) { mustangDemoSample(it, it * DEMO_INTERVAL_MS) }
        val records = samples.map(recorder::record)
        val end = records.last()
        assertTrue(records[1].zeroToHundred.running)
        assertTrue(records[6].eightyToOneTwenty.running)
        assertEquals(4.55, end.zeroToHundred.bestSeconds!!, 0.001)
        assertEquals(1.75, end.eightyToOneTwenty.bestSeconds!!, 0.001)
        assertEquals(120f, end.peaks.speedKmh!!, 0f)
        assertTrue(end.peaks.powerKw!! > 0)
        assertTrue(end.peaks.regenerationKw!! > 0)
        assertTrue(samples.any { it.telemetry.lateralG!! < 0 })
        assertTrue(samples.any { it.telemetry.lateralG!! > 0 })
        assertTrue(samples.any { it.telemetry.longitudinalG!! < 0 })
        assertTrue(samples.all {
            with(it.telemetry) { headingDeg != null && altitudeMeters != null &&
                pitchDeg != null && rollDeg != null && gradePercent != null }
        })
    }

    @Test
    fun gapsAndBrakingCancelUnfinishedRuns() {
        val recorder = MustangDemoRecorder()
        fun record(speed: Int, time: Long) = recorder.record(mustangDemoSample(0, time).copy(speedKmh = speed))
        record(0, 0)
        assertTrue(record(60, 700).zeroToHundred.running)
        assertFalse(record(100, 3500).zeroToHundred.running)
        assertNull(record(110, 4200).zeroToHundred.bestSeconds)
        record(70, 4900)
        assertTrue(record(85, 5600).eightyToOneTwenty.running)
        assertFalse(record(81, 6300).eightyToOneTwenty.running)
        assertNull(record(120, 7000).eightyToOneTwenty.bestSeconds)
    }

    @Test
    fun newRecorderResetsTimesAndPeaksWithoutInheritingRun() {
        val previous = MustangDemoRecorder()
        (0..8).forEach { previous.record(mustangDemoSample(it, it * DEMO_INTERVAL_MS)) }
        val reset = MustangDemoRecorder()
        val sample = reset.record(mustangDemoSample(8, 8 * DEMO_INTERVAL_MS))
        assertNull(sample.zeroToHundred.bestSeconds)
        assertNull(sample.eightyToOneTwenty.bestSeconds)
        assertEquals(PerformancePeaks(), MustangDemoRecords().peaks)
        assertEquals(120f, sample.peaks.speedKmh!!, 0f)
    }

    @Test
    fun performanceEntryIsParkedOnlyAndStaysOutOfTheNavigationRail() {
        val state = CarUiState()
        val nav = CarAppEntry("nav", "maps", "Maps", null, CarAppKind.NAVIGATION)
        val performance = CarAppEntry("performance", "mustang", "Performance", null, CarAppKind.PERFORMANCE)
        state.apps.add(nav)
        state.performanceEntry = performance
        assertEquals(listOf(nav), state.launcherApps)
        assertNull(state.app(performance.id))
        state.performanceAvailable = true
        assertEquals(listOf(performance, nav), state.launcherApps)
        assertEquals(listOf(nav), state.apps.toList())
        assertEquals(performance, state.app(performance.id))
        state.performanceAvailable = false
        assertEquals(listOf(nav), state.launcherApps)
    }

    @Test
    fun existingObdAccelerationRunsCannotArmOrCollectWithPolicyDisabled() {
        val tests = SpeedTests(allowAcceleration = false)
        for (test in listOf(tests.zeroTo100, tests.from80To120, tests.quarterMile)) {
            tests.toggle(test)
            assertFalse(test.armed)
            // Even a direct arm cannot collect real samples through the reader.
            test.arm()
            tests.feed(100f, 700)
            assertFalse(test.armed)
            assertNull(test.result)
        }
        tests.toggle(tests.braking)
        assertTrue(tests.braking.armed)
    }
}
