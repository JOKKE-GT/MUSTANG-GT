package net.prototux.aare.audio

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.roundToInt

/** One meter per media capture. No PCM is retained, changed, or logged. */
class MediaLevelMeter {
    internal data class Level(val rmsDb: Int?, val peakDb: Int?, val atMs: Long)

    @Volatile private var enabled = false
    @Volatile private var last: Level? = null
    private var start = -1L
    private var samples = 0L
    private var energy = 0L
    private var peak = 0

    internal fun observe(value: Boolean) {
        enabled = value
        if (!value) last = null
    }

    internal fun reading(now: Long): Level? = last?.takeIf { enabled && now - it.atMs in 0..1_500L }

    /** Single writer, on the media thread. Samples are interleaved little-endian signed PCM16. */
    internal fun accept(bytes: ByteArray, offset: Int, length: Int, now: Long) {
        if (!enabled) {
            start = -1L
            return
        }
        if (start < 0 || now - start !in 0..1_500L) {
            samples = 0L
            energy = 0L
            peak = 0
            start = now
        }
        var i = offset
        while (i + 1 < offset + length) {
            val sample = (bytes[i].toInt() and 255) or (bytes[i + 1].toInt() shl 8)
            peak = maxOf(peak, abs(sample))
            energy += sample.toLong() * sample
            samples++
            i += 2
        }
        if (now - start < 750L || samples == 0L) return
        val rmsDb = if (energy == 0L) null else (10 * log10(energy.toDouble() / samples / (32768.0 * 32768.0))).roundToInt()
        val peakDb = if (peak == 0) null else (20 * log10(peak / 32768.0)).roundToInt()
        last = Level(rmsDb, peakDb, now)
        start = -1L
    }
}
