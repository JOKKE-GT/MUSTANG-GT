package net.prototux.aare.ui.car

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import net.prototux.aare.R
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

internal const val ATTITUDE_LIMIT = 30f

// Two views of the black GT from mustang_gt_widget_photo. The side view faces right:
// positive pitch lifts the nose, while positive roll turns the front view clockwise.
internal enum class MustangAttitude(val title: Int, val image: Int, private val direction: Float) {
    PITCH(R.string.mustang_pitch, R.drawable.mustang_gt_pitch, -1f),
    ROLL(R.string.mustang_roll, R.drawable.mustang_gt_roll, 1f);

    fun rotation(dialDegrees: Float) = direction * dialDegrees
}

/** Limit only the visual tilt. A valid measurement outside the scale still has its original readout. */
internal fun attitudeDialDegrees(degrees: Float?): Float? =
    degrees?.takeIf { it.isFinite() && it in -180f..180f }?.coerceIn(-ATTITUDE_LIMIT, ATTITUDE_LIMIT)

/** Fit the entire sweep once, so the car never zooms as it tilts. */
internal fun attitudeImageSize(source: Size, area: Size): Size {
    if (!source.isSpecified || !area.isSpecified || source.width <= 0f || source.height <= 0f ||
        area.width <= 0f || area.height <= 0f) return Size.Zero

    // The projected span can peak *between* zero and the end stop, especially for the side view.
    fun span(a: Float, b: Float): Float {
        val angle = minOf(atan2(b, a), Math.toRadians(ATTITUDE_LIMIT.toDouble()).toFloat())
        return a * cos(angle) + b * sin(angle)
    }
    val scale = minOf(
        area.width / span(source.width, source.height),
        area.height / span(source.height, source.width),
    )
    return Size(source.width * scale, source.height * scale)
}
