package net.prototux.aare.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectionPauseTest {
    @Test
    fun pausedRejectsAllProjectionEntryActions() {
        listOf(null, ProjectionService.ACTION_IDLE, ProjectionService.ACTION_USB,
            ProjectionService.ACTION_WIRELESS, ProjectionService.ACTION_PROBE_WIRELESS,
            ProjectionService.ACTION_AUDIO_CONSENT, "unknown").forEach {
            assertFalse(allowedWhileProjectionPaused(it))
        }
    }

    @Test
    fun pausedStillAllowsStopAndCertificateManagement() {
        assertTrue(allowedWhileProjectionPaused(ProjectionService.ACTION_STOP))
        assertTrue(allowedWhileProjectionPaused(ProjectionService.ACTION_DOWNLOAD_CERT))
    }
}
