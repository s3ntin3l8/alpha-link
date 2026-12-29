package dev.alpharemote.app.camera

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import java.time.ZoneOffset
import java.util.TimeZone
import kotlin.math.roundToInt

data class LocationFix(
    val latitude: Double,
    val longitude: Double,
    val timeMillis: Long,
)

object LocationPacket {
    const val SIZE_WITH_TIMEZONE = 95
    const val SIZE_WITHOUT_TIMEZONE = 91
    private const val SCALE = 10_000_000.0

    fun requiresTimezone(config: ByteArray): Boolean {
        if (config.size < 5) return false
        return (config[4].toInt() and 0x02) == 0x02
    }

    fun encode(
        fix: LocationFix,
        includeTimezone: Boolean,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): ByteArray {
        require(fix.latitude in -90.0..90.0) { "Latitude is out of range." }
        require(fix.longitude in -180.0..180.0) { "Longitude is out of range." }
        val size = if (includeTimezone) SIZE_WITH_TIMEZONE else SIZE_WITHOUT_TIMEZONE
        val packet = ByteArray(size)
        val buffer = ByteBuffer.wrap(packet).order(ByteOrder.BIG_ENDIAN)
        buffer.putShort((size - 2).toShort())
        packet[2] = 0x08
        packet[3] = 0x02
        packet[4] = 0xFC.toByte()
        packet[5] = if (includeTimezone) 0x03 else 0x00
        packet[8] = 0x10
        packet[9] = 0x10
        packet[10] = 0x10
        buffer.position(11)
        buffer.putInt((fix.latitude * SCALE).roundToInt())
        buffer.putInt((fix.longitude * SCALE).roundToInt())
        val utc = Instant.ofEpochMilli(fix.timeMillis).atOffset(ZoneOffset.UTC)
        buffer.putShort(utc.year.toShort())
        packet[21] = utc.monthValue.toByte()
        packet[22] = utc.dayOfMonth.toByte()
        packet[23] = utc.hour.toByte()
        packet[24] = utc.minute.toByte()
        packet[25] = utc.second.toByte()
        if (includeTimezone) {
            val dst = timeZone.getDSTSavings().let { savings ->
                if (timeZone.inDaylightTime(java.util.Date(fix.timeMillis))) savings else 0
            }
            val standard = timeZone.getOffset(fix.timeMillis) - dst
            buffer.position(91)
            buffer.putShort((standard / 60_000).toShort())
            buffer.putShort((dst / 60_000).toShort())
        }
        return packet
    }
}
