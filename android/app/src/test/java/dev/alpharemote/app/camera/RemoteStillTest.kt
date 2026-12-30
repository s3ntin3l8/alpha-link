package dev.alpharemote.app.camera

import org.junit.Assert.assertEquals
import org.junit.Test

class RemoteStillTest {
    @Test
    fun namesAStillFromTheCaptureId() {
        assertEquals(
            "alpha-remote-2026-12-30T15-33-00-000Z.jpg",
            remoteStillFileName("2026-12-30T15:33:00.000Z"),
        )
    }
}
