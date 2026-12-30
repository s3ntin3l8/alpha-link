package dev.alpharemote.app.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WhiteBalanceTest {
    @Test
    fun parsesSonyKelvinRange() {
        val range = WhiteBalance.parseRange(9900, 2500, 100)
        assertEquals(ColorTemperatureRange(2500, 9900, 100), range)
        assertNull(WhiteBalance.parseRange(0, 0, 100))
        assertNull(WhiteBalance.kelvinOrNull(-1))
        assertEquals(5500, WhiteBalance.clamp(5499, range!!))
    }

    @Test
    fun hidesKelvinUnlessTheBodyListsIt() {
        val range = WhiteBalance.parseRange(9900, 2500, 100)
        assertFalse(
            WhiteBalance.visible("Auto WB", listOf("Auto WB"), range, simulator = false, availableApis = listOf("setWhiteBalance")),
        )
        assertFalse(
            WhiteBalance.visible(
                "Auto WB",
                listOf("Auto WB", "Color Temperature"),
                range,
                simulator = false,
                availableApis = listOf("getAvailableWhiteBalance"),
            ),
        )
        assertTrue(
            WhiteBalance.visible(
                "Color Temperature",
                listOf("Color Temperature"),
                range,
                simulator = false,
                availableApis = listOf("setWhiteBalance"),
            ),
        )
        assertTrue(
            WhiteBalance.visible(
                "Auto WB",
                listOf("Auto WB", "Color Temperature"),
                range,
                simulator = true,
                availableApis = emptyList(),
            ),
        )
    }
}
