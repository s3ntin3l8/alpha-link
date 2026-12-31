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

    @Test
    fun acceptsALockDelayOfThreeFiveOrTen() {
        assertEquals(3, Interval.parseLockDelay(3))
        assertEquals(5, Interval.parseLockDelay(5))
        assertEquals(10, Interval.parseLockDelay(10))
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsAFourSecondLockDelay() {
        Interval.parseLockDelay(4)
    }
}
