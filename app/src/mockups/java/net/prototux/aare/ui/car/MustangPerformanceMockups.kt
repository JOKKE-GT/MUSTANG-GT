package net.prototux.aare.ui.car

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import net.prototux.aare.car.LivePerformance
import net.prototux.aare.ui.theme.CarTheme
import org.junit.Rule
import org.junit.Test

/** Records the Performance instruments at narrow phone and wide tablet sizes in the optional JVM mockup workflow. */
class MustangPerformanceMockups {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = device(392, 820))

    @Test
    fun portraitPhone() = record(paparazzi)
}

class MustangPerformanceTabletMockups {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = device(1000, 1300))

    @Test
    fun portraitTablet() = record(paparazzi)
}

private fun device(width: Int, height: Int) = DeviceConfig.PIXEL_5.copy(
    screenWidth = width, screenHeight = height, xdpi = 160, ydpi = 160,
    density = Density.MEDIUM, orientation = ScreenOrientation.PORTRAIT, softButtons = false,
)

private fun record(paparazzi: Paparazzi) {
    val recorder = MustangDemoRecorder()
    val samples = (0..10).map { mustangDemoSample(it, it * DEMO_INTERVAL_MS) }
    val records = samples.map(recorder::record).last()
    val demo = MustangDemoControls(samples.last(), records, toggle = {}, reset = {})
    paparazzi.snapshot {
        CarTheme(night = true) {
            CompositionLocalProvider(LocalMustangDemo provides demo) {
                MustangDemoFrame {
                    MustangPerformanceScreen(LivePerformance(), onBack = {}, onResetLive = {}, modifier = Modifier)
                }
            }
        }
    }
}
