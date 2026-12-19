package net.prototux.aare.ui.car

import androidx.compose.ui.geometry.Size
import net.prototux.aare.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class MustangAttitudeTest {
    @Test
    fun rightFacingProfileLiftsItsNoseAndFrontViewBanksClockwise() {
        assertEquals(R.drawable.mustang_gt_pitch, MustangAttitude.PITCH.image)
        assertEquals(R.drawable.mustang_gt_roll, MustangAttitude.ROLL.image)
        for (angle in listOf(-30f, -3.2f, 0f, 4.7f, 30f)) {
            assertEquals(-angle, MustangAttitude.PITCH.rotation(angle), 0f)
            assertEquals(angle, MustangAttitude.ROLL.rotation(angle), 0f)
        }
    }

    @Test
    fun missingAndInvalidReadingsDoNotActivateTheIndicator() {
        for (value in listOf(null, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, -181f, 181f)) {
            assertNull(attitudeDialDegrees(value))
        }
        assertEquals(0f, attitudeDialDegrees(0f)!!, 0f)
    }

    @Test
    fun dialPreservesSmallAnglesAndStopsAtThirtyDegrees() {
        assertEquals(2.75f, attitudeDialDegrees(2.75f)!!, 0f)
        assertEquals(-6.5f, attitudeDialDegrees(-6.5f)!!, 0f)
        assertEquals(30f, attitudeDialDegrees(180f)!!, 0f)
        assertEquals(-30f, attitudeDialDegrees(-31f)!!, 0f)
    }

    @Test
    fun bothViewsKeepTheirAspectRatioAndFitAtEveryIntermediateAngle() {
        for (image in listOf(Size(612f, 234f), Size(400f, 316f))) {
            for (area in listOf(Size(90f, 108f), Size(132f, 108f), Size(220f, 108f), Size(432f, 324f))) {
                val fitted = attitudeImageSize(image, area)
                assertTrue(fitted.width > 0f && fitted.height > 0f)
                assertEquals(image.width / image.height, fitted.width / fitted.height, 0.0001f)
                var fill = 0.0
                for (step in -300..300) {
                    val theta = Math.toRadians(step / 10.0)
                    val c = abs(cos(theta))
                    val s = abs(sin(theta))
                    val width = fitted.width * c + fitted.height * s
                    val height = fitted.height * c + fitted.width * s
                    assertTrue(width <= area.width + 0.001)
                    assertTrue(height <= area.height + 0.001)
                    fill = maxOf(fill, width / area.width, height / area.height)
                }
                assertTrue(fill > 0.99)
            }
        }
    }

    @Test
    fun zeroSpaceOrUnknownImageSizeSkipsTheDrawing() {
        val area = Size(132f, 108f)
        assertEquals(Size.Zero, attitudeImageSize(Size.Unspecified, area))
        assertEquals(Size.Zero, attitudeImageSize(Size.Zero, area))
        assertEquals(Size.Zero, attitudeImageSize(area, Size(-2f, 100f)))
        assertEquals(Size.Zero, attitudeImageSize(area, Size(48f, 0f)))
    }
}
