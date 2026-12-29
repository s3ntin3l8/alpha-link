package dev.alpharemote.app.camera

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import java.util.TimeZone

class LocationPacketTest {
    @Test
    fun encodesTheDocumentedCoordinateExample() {
        val fix = LocationFix(
            latitude = 20.077731,
            longitude = 110.3332775,
            timeMillis = Instant.parse("2020-11-05T04:02:42Z").toEpochMilli(),
        )
        val zone = TimeZone.getTimeZone("GMT+08:00")
        val packet = LocationPacket.encode(fix, includeTimezone = true, timeZone = zone)
        assertEquals(95, packet.size)
        assertEquals(0x5D, packet[1].toInt() and 0xFF)
        assertArrayEquals(byteArrayOf(0x08, 0x02, 0xFC.toByte(), 0x03), packet.copyOfRange(2, 6))
        val coords = ByteBuffer.wrap(packet, 11, 8).order(ByteOrder.BIG_ENDIAN)
        assertEquals(0x0BF79E5E, coords.int)
        assertEquals(0x41C385A7.toInt(), coords.int)
        assertEquals(2020, ByteBuffer.wrap(packet, 19, 2).order(ByteOrder.BIG_ENDIAN).short.toInt())
        assertEquals(11, packet[21].toInt())
        assertEquals(5, packet[22].toInt())
        assertEquals(4, packet[23].toInt())
        assertEquals(2, packet[24].toInt())
        assertEquals(42, packet[25].toInt())
        val offsets = ByteBuffer.wrap(packet, 91, 4).order(ByteOrder.BIG_ENDIAN)
        assertEquals(480, offsets.short.toInt())
        assertEquals(0, offsets.short.toInt())
    }

    @Test
    fun encodesSouthernAndWesternCoordinatesAsSignedValues() {
        val packet = LocationPacket.encode(
            LocationFix(-33.8688, -70.6693, Instant.parse("2026-01-02T03:04:05Z").toEpochMilli()),
            includeTimezone = false,
            timeZone = TimeZone.getTimeZone("UTC"),
        )
        assertEquals(91, packet.size)
        assertEquals(0x59, packet[1].toInt() and 0xFF)
        assertEquals(0x00, packet[5].toInt())
        val coords = ByteBuffer.wrap(packet, 11, 8).order(ByteOrder.BIG_ENDIAN)
        assertEquals(kotlin.math.round(-33.8688 * 10_000_000).toInt(), coords.int)
        assertEquals(kotlin.math.round(-70.6693 * 10_000_000).toInt(), coords.int)
    }

    @Test
    fun readsTheTimezoneFlagFromCameraConfig() {
        assertTrue(LocationPacket.requiresTimezone(byteArrayOf(0x06, 0x10, 0x00, 0x9C.toByte(), 0x02, 0x00)))
        assertFalse(LocationPacket.requiresTimezone(byteArrayOf(0x06, 0x10, 0x00, 0x9C.toByte(), 0x00, 0x00)))
    }

    @Test
    fun parsesSonyCameraAdvertisements() {
        val data = byteArrayOf(
            0x03, 0x00, 0x64, 0x00, 0x45, 0x31,
            0x22, 0xEF.toByte(), 0x00,
            0x00,
        )
        val parsed = SonyAdvertisementParser.parse(data)!!
        assertEquals(100, parsed.protocolVersion)
        assertEquals("E1", parsed.modelCode)
        assertTrue(parsed.pairingEnabled)
        assertTrue(parsed.locationSupported)
        assertFalse(parsed.locationEnabled)
        assertTrue(parsed.requiresLocationUnlock)
    }
}
