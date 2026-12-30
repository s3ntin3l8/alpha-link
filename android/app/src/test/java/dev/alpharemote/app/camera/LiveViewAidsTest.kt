package dev.alpharemote.app.camera

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveViewAidsTest {
    @Test
    fun histogramCountsLumaBinsFromPixels() {
        val pixels = intArrayOf(
            0xFF000000.toInt(),
            0xFFFFFFFF.toInt(),
            0xFFFF0000.toInt(),
            0xFF00FF00.toInt(),
        )
        val counts = LiveViewAids.histogramFromPixels(pixels, 2, 2, stride = 1, bins = 64)
        assertEquals(4, counts.sum())
        assertEquals(1, counts[0])
        assertTrue(counts[63] >= 1)
        assertEquals(1, LiveViewAids.histogramPeak(intArrayOf(0, 0)))
        assertEquals(counts.max(), LiveViewAids.histogramPeak(counts))
    }

    @Test
    fun highlightMarksNearClippingChannels() {
        assertTrue(LiveViewAids.isHighlight(255, 10, 10))
        assertTrue(LiveViewAids.isHighlight(250, 0, 0))
        assertFalse(LiveViewAids.isHighlight(249, 249, 249))
        val pixels = intArrayOf(
            0xFF101010.toInt(),
            0xFFFFF0C0.toInt(),
            0xFF202020.toInt(),
            0xFF00FA00.toInt(),
        )
        assertEquals(2, LiveViewAids.highlightCount(pixels, 2, 2))
    }

    @Test
    fun gridUsesRuleOfThirds() {
        assertArrayEquals(floatArrayOf(1f / 3f, 2f / 3f), LiveViewAids.gridFractions(), 0.0001f)
    }
}
