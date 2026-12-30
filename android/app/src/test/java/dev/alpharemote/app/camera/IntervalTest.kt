package dev.alpharemote.app.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntervalTest {
    @Test
    fun acceptsABoundedShotPlan() {
        assertEquals(IntervalRequest(5, 4), Interval.parse(5, 4))
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsAOneSecondInterval() {
        Interval.parse(1, 4)
    }

    @Test
    fun hidesIntervalWithoutStillCapture() {
        assertTrue(Interval.visible(simulator = true, shootMode = "still", availableApis = emptyList()))
        assertFalse(Interval.visible(simulator = false, shootMode = "movie", availableApis = listOf("actTakePicture")))
        assertFalse(Interval.visible(simulator = false, shootMode = "still", availableApis = listOf("startMovieRec")))
        assertTrue(Interval.visible(simulator = false, shootMode = "still", availableApis = listOf("actTakePicture")))
    }
}
