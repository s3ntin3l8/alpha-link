package dev.alpharemote.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExposureScaleTest {
    @Test
    fun dismissWithoutAMoveWritesNothing() {
        assertNull(
            exposureScaleCommit(
                ordered = true,
                enabled = true,
                moved = false,
                draft = "100",
                current = "400",
                alreadySent = null,
            ),
        )
    }

    @Test
    fun aMoveWritesOnlyWhenTheCameraHasNotAlreadyBeenSentThatValue() {
        assertEquals(
            "800",
            exposureScaleCommit(
                ordered = true,
                enabled = true,
                moved = true,
                draft = "800",
                current = "400",
                alreadySent = null,
            ),
        )
        assertNull(
            exposureScaleCommit(
                ordered = true,
                enabled = true,
                moved = true,
                draft = "800",
                current = "400",
                alreadySent = "800",
            ),
        )
        assertNull(
            exposureScaleCommit(
                ordered = true,
                enabled = true,
                moved = true,
                draft = "400",
                current = "400",
                alreadySent = null,
            ),
        )
    }
}
