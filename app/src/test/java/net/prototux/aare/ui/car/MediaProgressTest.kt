package net.prototux.aare.ui.car

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaProgressTest {
    @Test fun narrowPortraitSeparatesLabelAndTransport() {
        for (width in listOf(320, 336, 360, 384, 403)) {
            assertEquals(CompactMusicLayout.STACKED, compactMusicLayout(width.dp, 76.dp))
        }
        assertEquals(116.dp, compactMusicHeight(360.dp, 76.dp, 32.dp))
        assertEquals(152.dp, compactMusicHeight(360.dp, 96.dp, 48.dp))
    }

    @Test fun artworkOnlyReturnsWithSpaceForBothLines() {
        assertEquals(CompactMusicLayout.TEXT, compactMusicLayout(404.dp, 76.dp))
        assertEquals(CompactMusicLayout.TEXT, compactMusicLayout(499.dp, 76.dp))
        assertEquals(CompactMusicLayout.ART, compactMusicLayout(500.dp, 76.dp))
        assertEquals(CompactMusicLayout.TEXT, compactMusicLayout(500.dp, 96.dp))
    }

    @Test fun compactLabelAvoidsBlankOrDuplicateMetadata() {
        assertEquals("Qmusic", compactTrackLabel(null, " ", "Qmusic"))
        assertEquals("Radio", compactTrackLabel(" Radio ", "Radio", "Music"))
        assertEquals("Bro Hymn · Pennywise", compactTrackLabel("Bro Hymn", "Pennywise", "Music"))
        assertEquals("Pennywise", compactTrackLabel("", "Pennywise", "Music"))
    }

    @Test
    fun pausedStaysAtTheReportedPosition() {
        assertEquals(0.25f, mediaProgress(60_000, 240_000, false, 1_000, 31_000), 0.0001f)
    }

    @Test
    fun playingAdvancesWithTheTimeSinceTheSample() {
        assertEquals(0.375f, mediaProgress(60_000, 240_000, true, 1_000, 31_000), 0.0001f)
    }

    @Test
    fun stopsAtTheEndOfTheTrack() {
        assertEquals(1f, mediaProgress(230_000, 240_000, true, 0, 60_000), 0.0001f)
    }

    @Test
    fun unknownLengthGivesZero() {
        assertEquals(0f, mediaProgress(5_000, 0, true, 0, 1_000), 0.0001f)
    }

    @Test
    fun sampleLaterThanNowStaysAtTheReportedPosition() {
        assertEquals(0.25f, mediaProgress(60_000, 240_000, true, 10_000, 5_000), 0.0001f)
    }
}
