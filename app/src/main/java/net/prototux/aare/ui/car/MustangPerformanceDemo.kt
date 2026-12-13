package net.prototux.aare.ui.car

import net.prototux.aare.car.TripRecorder
import net.prototux.aare.car.TripSummary
import net.prototux.aare.car.PerformancePeaks
import net.prototux.aare.car.PerformanceTelemetry
import net.prototux.aare.car.STANDARD_GRAVITY
import kotlin.math.cos
import kotlin.math.sin

private val demoSpeeds = listOf(0, 10, 25, 40, 55, 70, 90, 110, 120, 100, 80, 60, 40, 20, 0, 0)
internal const val DEMO_INTERVAL_MS = 700L

internal data class MustangDemoSample(
    val percent: Float,
    val rangeKm: Int,
    val speedKmh: Int,
    val atMillis: Long,
    val telemetry: PerformanceTelemetry,
) {
    val accelerationG get() = telemetry.longitudinalG ?: 0f
}

internal fun mustangDemoSample(index: Int, atMillis: Long): MustangDemoSample {
    val step = index % demoSpeeds.size
    val speed = demoSpeeds[step]
    val previous = demoSpeeds[(step + demoSpeeds.lastIndex) % demoSpeeds.size]
    val acceleration = (speed - previous) / (3.6f * (DEMO_INTERVAL_MS / 1000f) * STANDARD_GRAVITY)
    val corner = sin(step * 0.55f)
    val slope = sin(step * 0.3f)
    return MustangDemoSample(
        percent = 78f - step / 5f,
        rangeKm = 342 - step,
        speedKmh = speed,
        atMillis = atMillis,
        telemetry = PerformanceTelemetry(
            speedKmh = speed.toFloat(),
            longitudinalG = acceleration,
            lateralG = corner * speed / 220f,
            powerKw = when {
                acceleration > 0 -> 30f + speed * 1.9f
                acceleration < 0 -> 0f
                else -> speed * 0.12f
            },
            regenerationKw = if (acceleration < 0) 12f + previous * 0.65f else 0f,
            headingDeg = (350f + 50f * (1f - cos(step * 0.55f))) % 360f,
            altitudeMeters = 126f + 16f * (1f - cos(step * 0.3f)),
            pitchDeg = slope * 4f + acceleration * 1.4f,
            rollDeg = corner * speed / 12f,
        ),
    )
}

internal data class DemoTiming(val running: Boolean = false, val bestSeconds: Double? = null)
internal data class MustangDemoRecords(
    val peaks: PerformancePeaks = PerformancePeaks(),
    val zeroToHundred: DemoTiming = DemoTiming(),
    val eightyToOneTwenty: DemoTiming = DemoTiming(),
    val trip: TripSummary = TripSummary(),
)

/** Timers accept only preview samples. No live telemetry can arm or complete a run. */
internal class MustangDemoRecorder {
    private val standstill = DemoTimer(0, 100)
    private val rolling = DemoTimer(80, 120)
    private var previous: MustangDemoSample? = null
    private var peaks = PerformancePeaks()
    private val trip = TripRecorder()

    fun record(sample: MustangDemoSample): MustangDemoRecords {
        standstill.record(previous, sample)
        rolling.record(previous, sample)
        previous = sample
        peaks = peaks.with(sample.telemetry)
        trip.record(sample.atMillis, sample.telemetry)
        return MustangDemoRecords(peaks, standstill.timing, rolling.timing, trip.snapshot(sample.atMillis))
    }

    private class DemoTimer(private val from: Int, private val to: Int) {
        private var startedAt: Double? = null
        private var bestSeconds: Double? = null
        val timing get() = DemoTiming(startedAt != null, bestSeconds)

        fun record(previous: MustangDemoSample?, sample: MustangDemoSample) {
            if (previous == null || sample.atMillis - previous.atMillis !in 1..2 * DEMO_INTERVAL_MS ||
                sample.speedKmh < previous.speedKmh
            ) {
                startedAt = null
                return
            }
            if (sample.speedKmh == previous.speedKmh) return
            val startCrossed = if (from == 0) previous.speedKmh == 0
                else previous.speedKmh <= from && sample.speedKmh > from
            if (startedAt == null && startCrossed) startedAt = crossAt(previous, sample, from)
            val start = startedAt ?: return
            if (previous.speedKmh < to && sample.speedKmh >= to) {
                val seconds = (crossAt(previous, sample, to) - start) / 1000.0
                if (seconds > 0 && (bestSeconds?.let { seconds < it } != false)) bestSeconds = seconds
                startedAt = null
            }
        }

        private fun crossAt(previous: MustangDemoSample, sample: MustangDemoSample, limit: Int): Double =
            previous.atMillis + (sample.atMillis - previous.atMillis) *
                (limit - previous.speedKmh).toDouble() / (sample.speedKmh - previous.speedKmh)
    }
}
