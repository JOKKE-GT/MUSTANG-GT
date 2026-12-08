package net.prototux.aare.car

import aap_protobuf.service.sensorsource.message.GearOuterClass.Gear
import kotlin.math.abs
import kotlin.math.tan

internal const val PERFORMANCE_FRESH_MS = 2500L
internal const val STANDARD_GRAVITY = 9.80665f
internal const val METRIC_HP_PER_KW = 1.35962f

/** Live records come only from CarData. The preview has its own producer and records. */
internal data class PerformanceTelemetry(
    val speedKmh: Float? = null,
    val longitudinalG: Float? = null,
    val lateralG: Float? = null,
    val powerKw: Float? = null,
    val regenerationKw: Float? = null,
    val headingDeg: Float? = null,
    val altitudeMeters: Float? = null,
    val pitchDeg: Float? = null,
    val rollDeg: Float? = null,
) {
    // Vehicle pitch includes chassis attitude. Treat this as a grade estimate, especially on slopes.
    val gradePercent: Float?
        get() = pitchDeg?.takeIf { abs(it) <= 45f }
            ?.let { (100.0 * tan(Math.toRadians(it.toDouble()))).toFloat() }
}

internal data class PerformancePeaks(
    val speedKmh: Float? = null,
    val longitudinalG: Float? = null,
    val lateralG: Float? = null,
    val powerKw: Float? = null,
    val regenerationKw: Float? = null,
) {
    fun with(sample: PerformanceTelemetry) = PerformancePeaks(
        peak(speedKmh, sample.speedKmh),
        peak(longitudinalG, sample.longitudinalG?.let { abs(it) }),
        peak(lateralG, sample.lateralG?.let { abs(it) }),
        peak(powerKw, sample.powerKw),
        peak(regenerationKw, sample.regenerationKw),
    )

    private fun peak(old: Float?, current: Float?): Float? = when {
        current == null -> old
        old == null -> current
        else -> maxOf(old, current)
    }
}

internal data class LivePerformance(
    val sample: PerformanceTelemetry = PerformanceTelemetry(),
    val peaks: PerformancePeaks = PerformancePeaks(),
)

private fun <T> CarData.Timed<T>?.fresh(now: Long): T? =
    this?.takeIf { now - it.atMillis in 0..PERFORMANCE_FRESH_MS }?.value

private fun CarData.Speed?.validMps(): Float? =
    this?.metersPerSecond?.takeIf { it.isFinite() && it in 0f..120f }

private fun CarData.Compass?.validBearing(): Float? =
    this?.bearingDeg?.takeIf { it.isFinite() && it >= 0f && it < 360f }

/** Use the car's restrictions even when passenger mode has lifted the usual UI restrictions. */
internal fun performanceAccessible(car: CarData.State, preview: Boolean, restricted: Boolean, now: Long): Boolean {
    if (restricted) return false
    if (preview) return !car.connected
    // Gear and driving status can be event-driven. Require both in this session, plus fresh zero speed.
    return car.connected && car.drivingStatus?.value == 0 &&
        car.gear?.value == Gear.GEAR_PARK.number && car.speed.fresh(now).validMps() == 0f
}

/** One monitor per projected runtime. Session changes and missing samples break derivative history. */
internal class PerformanceMonitor {
    private var connectionId = 0L
    private var speed: CarData.Timed<CarData.Speed>? = null
    private var oldSpeed: CarData.Timed<CarData.Speed>? = null
    private var compass: CarData.Timed<CarData.Compass>? = null
    private var oldCompass: CarData.Timed<CarData.Compass>? = null
    private var peaks = PerformancePeaks()

    fun resetPeaks() {
        peaks = PerformancePeaks()
    }

    fun update(car: CarData.State, now: Long): LivePerformance {
        if (!car.connected || connectionId != car.connectionId) {
            connectionId = car.connectionId
            speed = null
            oldSpeed = null
            compass = null
            oldCompass = null
            resetPeaks()
        }
        if (!car.connected) return LivePerformance()

        val speedChanged = car.speed != speed
        val compassChanged = car.compass != compass
        if (speedChanged) {
            oldSpeed = speed
            speed = car.speed
        }
        if (compassChanged) {
            oldCompass = compass
            compass = car.compass
        }

        val speedMps = speed.fresh(now).validMps()
        val previousMps = oldSpeed.fresh(now).validMps()
        val speedDt = sampleInterval(speed, oldSpeed)
        val heading = compass.fresh(now)
        val bearing = heading.validBearing()
        val previousBearing = oldCompass.fresh(now).validBearing()
        val headingDt = sampleInterval(compass, oldCompass)
        val gear = car.gear?.value
        val forward = gear == Gear.GEAR_DRIVE.number || gear in 1..10
        val aligned = speed?.let { s -> compass?.let { c -> abs(s.atMillis - c.atMillis) <= 500L } } == true
        // Differentiating heading estimates cornering acceleration. No AAP axis convention
        // is assumed for the raw accelerometer or gyroscope, and course-over-ground isn't heading.
        val lateral = if (forward && speedMps != null && speedMps >= 2f && bearing != null &&
            previousBearing != null && headingDt != null && aligned
        ) {
            val turnDegrees = (bearing - previousBearing + 540f) % 360f - 180f
            (speedMps * Math.toRadians(turnDegrees.toDouble()).toFloat() / headingDt / STANDARD_GRAVITY)
                .takeIf { abs(it) <= 2f }
        } else null
        val longitudinal = if (speedMps != null && previousMps != null && speedDt != null &&
            car.gear?.value != Gear.GEAR_REVERSE.number
        ) {
            ((speedMps - previousMps) / speedDt / STANDARD_GRAVITY).takeIf { abs(it) <= 2f }
        } else null

        val sample = PerformanceTelemetry(
            speedKmh = speedMps?.times(3.6f),
            longitudinalG = longitudinal,
            lateralG = lateral,
            headingDeg = bearing,
            altitudeMeters = car.altitudeMeters.fresh(now)?.takeIf { it.isFinite() && it in -1000f..10_000f },
            pitchDeg = heading?.pitchDeg?.takeIf { it.isFinite() && it in -90f..90f },
            rollDeg = heading?.rollDeg?.takeIf { it.isFinite() && it in -180f..180f },
        )
        peaks = peaks.with(sample.copy(
            speedKmh = sample.speedKmh.takeIf { speedChanged },
            longitudinalG = sample.longitudinalG.takeIf { speedChanged },
            lateralG = sample.lateralG.takeIf { speedChanged || compassChanged },
        ))
        return LivePerformance(sample, peaks)
    }

    private fun sampleInterval(new: CarData.Timed<*>?, old: CarData.Timed<*>?): Float? {
        if (new == null || old == null) return null
        return (new.atMillis - old.atMillis).takeIf { it in 100..2000 }?.div(1000f)
    }
}
