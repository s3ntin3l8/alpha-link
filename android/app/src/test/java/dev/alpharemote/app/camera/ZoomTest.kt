package dev.alpharemote.app.camera

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoomTest {
    @Test
    fun hidesZoomUntilTheBodyListsItAndALensReports() {
        assertFalse(zoomControlVisible(false, listOf("actTakePicture"), 1, 20))
        assertFalse(zoomControlVisible(false, listOf("actZoom"), null, null))
        assertFalse(zoomControlVisible(false, listOf("actZoom"), 1, -1))
        assertTrue(zoomControlVisible(false, listOf("actZoom"), 1, 20))
        assertTrue(zoomControlVisible(true, emptyList(), null, null))
    }
}
