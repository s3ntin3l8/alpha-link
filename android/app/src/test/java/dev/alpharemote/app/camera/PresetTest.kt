package dev.alpharemote.app.camera

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PresetTest {
    @Test
    fun saveKeepsListedSettersAndDropsMissingOnes() {
        val simulator = Simulator()
        val saved = Presets.capture(simulator.snapshot())
        assertEquals("still", saved["shootMode"])
        assertEquals("100", saved["iso"])
        assertEquals("XAVC S", saved["movieFileFormat"])
        assertFalse(saved.containsKey("colorTemperature"))

        val locked = CameraStatus(
            connected = true,
            availableApis = listOf("setIsoSpeedRate", "setWhiteBalance"),
            iso = "400",
            isos = listOf("100", "400"),
            shutter = "1/125",
            shutters = listOf("1/125"),
            whiteBalance = "Daylight",
            whiteBalances = listOf("Auto WB", "Daylight"),
            flashMode = "off",
            flashModes = emptyList(),
        )
        val partial = Presets.capture(locked)
        assertEquals(setOf("iso", "whiteBalance"), partial.keys)
        assertFalse(partial.containsKey("shutter"))
        assertFalse(partial.containsKey("flashMode"))

        val presets = Presets.upsert(emptyList(), "  Photo  ", saved, savedAt = "now")
        assertEquals("Photo", presets[0].name)
        val roundTrip = PresetCodec.decode(PresetCodec.encode(presets))
        assertEquals("100", roundTrip[0].settings["iso"])
        val overwritten = Presets.upsert(presets, "Photo", saved + ("iso" to "800"), id = presets[0].id)
        assertEquals(1, overwritten.size)
        assertEquals("800", overwritten[0].settings["iso"])
    }

    @Test
    fun applyRestoresListedValuesAndReportsTheRest() = runBlocking {
        val simulator = Simulator()
        val photo = Presets.capture(simulator.snapshot())
        simulator.set("iso", "800")
        simulator.set("whiteBalance", "Daylight")
        simulator.set("shootMode", "movie")
        val applied = Presets.apply(photo, { simulator.snapshot() }) { key, value -> simulator.set(key, value) }
        assertEquals("100", simulator.snapshot().iso)
        assertEquals("Auto WB", simulator.snapshot().whiteBalance)
        assertEquals("still", simulator.snapshot().shootMode)
        assertTrue(applied.skipped.isEmpty())

        simulator.set("iso", "1600")
        val partial = Presets.apply(
            mapOf("iso" to "400", "movieFileFormat" to "AVCHD", "flashMode" to "rearSync"),
            { simulator.snapshot() },
        ) { key, value -> simulator.set(key, value) }
        assertEquals("400", simulator.snapshot().iso)
        assertTrue(partial.skipped.any { it.key == "movieFileFormat" })
        assertEquals("XAVC S", simulator.snapshot().movieFileFormat)

        var status = CameraStatus(
            connected = true,
            availableApis = listOf("setIsoSpeedRate"),
            iso = "200",
            isos = listOf("200", "400"),
            driveMode = "Single",
            driveModes = listOf("Single"),
        )
        val skippedUnsupported = Presets.apply(
            mapOf("iso" to "400", "driveMode" to "Continuous"),
            { status },
        ) { key, value ->
            if (key == "iso") status = status.copy(iso = value)
        }
        assertEquals("400", status.iso)
        assertTrue(skippedUnsupported.applied.contains("iso"))
        assertEquals("driveMode", skippedUnsupported.skipped[0].key)

        var locked = CameraStatus(
            connected = true,
            availableApis = listOf("setIsoSpeedRate", "setShutterSpeed"),
            iso = "100",
            shutter = "1/60",
            isos = listOf("100", "400"),
            shutters = listOf("1/60", "1/125"),
        )
        val lockedResult = Presets.apply(
            mapOf("iso" to "400", "shutter" to "1/125"),
            { locked },
        ) { key, value ->
            if (key == "shutter") error("The camera is busy or not ready for that command.")
            if (key == "iso") locked = locked.copy(iso = value)
        }
        assertEquals("400", locked.iso)
        assertEquals("shutter", lockedResult.skipped[0].key)
        assertTrue(lockedResult.skipped[0].reason.contains("busy") || lockedResult.skipped[0].reason.contains("Shutter"))
    }
}
