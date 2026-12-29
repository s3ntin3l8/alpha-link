package dev.alpharemote.app.camera

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class LiveviewParserTest {
    @Test
    fun extractsJpegAndKeepsPartialPacket() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte(), 0, 1, 2)
        val packet = LiveviewParser.encodePacket(jpeg, 7)
        val (firstPackets, rest) = LiveviewParser.takePackets(packet.copyOf(40))
        assertEquals(0, firstPackets.size)
        assertEquals(40, rest.size)

        val joined = rest + packet.copyOfRange(40, packet.size) + packet
        val (packets, leftover) = LiveviewParser.takePackets(joined)
        assertEquals(2, packets.size)
        assertEquals(7, packets[0].sequence)
        assertArrayEquals(jpeg, packets[0].jpeg)
        assertEquals(0, leftover.size)
    }
}
