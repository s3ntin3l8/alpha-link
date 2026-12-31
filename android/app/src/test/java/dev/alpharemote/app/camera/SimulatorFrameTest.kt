package dev.alpharemote.app.camera

import org.junit.Assert.assertEquals
import org.junit.Test

class SimulatorFrameTest {
    @Test
    fun stillFramesFollowTheA7R3Aspect() {
        assertEquals(640 to 427, SimulatorFrame.size("Landscape", "still"))
        assertEquals(427 to 640, SimulatorFrame.size("Portrait", "still"))
    }

    @Test
    fun movieFramesStayWidescreen() {
        assertEquals(640 to 360, SimulatorFrame.size("Landscape", "movie"))
        assertEquals(360 to 640, SimulatorFrame.size("portrait", "movie"))
    }

    @Test
    fun unknownOrientationStaysLandscape() {
        assertEquals("Landscape", SimulatorFrame.normalize("sideways"))
        assertEquals("Portrait", SimulatorFrame.normalize("PORTRAIT"))
    }
}
