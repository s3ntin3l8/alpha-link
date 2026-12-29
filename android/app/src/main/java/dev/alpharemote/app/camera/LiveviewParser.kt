package dev.alpharemote.app.camera

data class LiveviewPacket(
    val sequence: Int,
    val jpeg: ByteArray?,
)

object LiveviewParser {
    private val magic = byteArrayOf(0x24, 0x35, 0x68, 0x79)

    fun takePackets(buffer: ByteArray): Pair<List<LiveviewPacket>, ByteArray> {
        val packets = mutableListOf<LiveviewPacket>()
        var offset = 0
        while (offset + 8 <= buffer.size) {
            if (buffer[offset] != 0xFF.toByte()) {
                val next = indexOfStart(buffer, offset + 1)
                if (next < 0) return packets to buffer.copyOfRange(offset, buffer.size)
                offset = next
                continue
            }
            val type = buffer[offset + 1].toInt() and 0xFF
            if (type != 0x01 && type != 0x02) {
                offset += 1
                continue
            }
            if (offset + 136 > buffer.size) break
            if (!buffer.copyOfRange(offset + 8, offset + 12).contentEquals(magic)) {
                offset += 1
                continue
            }
            val dataSize = readU24(buffer, offset + 12)
            val padding = buffer[offset + 15].toInt() and 0xFF
            val packetSize = 136 + dataSize + padding
            if (dataSize > 8_000_000 || packetSize > 8_000_136) {
                offset += 1
                continue
            }
            if (offset + packetSize > buffer.size) break
            val sequence = ((buffer[offset + 2].toInt() and 0xFF) shl 8) or (buffer[offset + 3].toInt() and 0xFF)
            val jpeg = if (type == 0x01 && dataSize > 1) {
                val frame = buffer.copyOfRange(offset + 136, offset + 136 + dataSize)
                if (frame[0] == 0xFF.toByte() && frame[1] == 0xD8.toByte()) frame else null
            } else {
                null
            }
            packets += LiveviewPacket(sequence, jpeg)
            offset += packetSize
        }
        return packets to buffer.copyOfRange(offset, buffer.size)
    }

    fun encodePacket(jpeg: ByteArray, sequence: Int): ByteArray {
        val padding = (4 - (jpeg.size % 4)) % 4
        val packet = ByteArray(136 + jpeg.size + padding)
        packet[0] = 0xFF.toByte()
        packet[1] = 0x01
        packet[2] = ((sequence shr 8) and 0xFF).toByte()
        packet[3] = (sequence and 0xFF).toByte()
        magic.copyInto(packet, 8)
        packet[12] = ((jpeg.size shr 16) and 0xFF).toByte()
        packet[13] = ((jpeg.size shr 8) and 0xFF).toByte()
        packet[14] = (jpeg.size and 0xFF).toByte()
        packet[15] = padding.toByte()
        jpeg.copyInto(packet, 136)
        return packet
    }

    private fun indexOfStart(buffer: ByteArray, from: Int): Int {
        for (i in from until buffer.size) {
            if (buffer[i] == 0xFF.toByte()) return i
        }
        return -1
    }

    private fun readU24(buffer: ByteArray, offset: Int): Int {
        return ((buffer[offset].toInt() and 0xFF) shl 16) or
            ((buffer[offset + 1].toInt() and 0xFF) shl 8) or
            (buffer[offset + 2].toInt() and 0xFF)
    }
}
