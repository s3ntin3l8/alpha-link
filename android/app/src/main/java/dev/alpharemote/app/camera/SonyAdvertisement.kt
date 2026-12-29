package dev.alpharemote.app.camera

data class SonyAdvertisement(
    val protocolVersion: Int,
    val modelCode: String,
    val pairingEnabled: Boolean,
    val locationSupported: Boolean,
    val locationEnabled: Boolean,
) {
    val requiresLocationUnlock: Boolean
        get() = protocolVersion >= 65
}

object SonyAdvertisementParser {
    const val COMPANY_ID = 0x012D
    private const val CAMERA_TYPE = 0x0003

    fun parse(manufacturerData: ByteArray?): SonyAdvertisement? {
        val data = manufacturerData ?: return null
        if (data.size < 6) return null
        val deviceType = (data[0].toInt() and 0xFF) or ((data[1].toInt() and 0xFF) shl 8)
        if (deviceType != CAMERA_TYPE) return null
        val protocol = data[2].toInt() and 0xFF
        val model = buildString {
            val first = data[4].toInt() and 0xFF
            val second = data[5].toInt() and 0xFF
            if (first in 32..126) append(first.toChar())
            if (second in 32..126) append(second.toChar())
        }
        var pairing = false
        var locationSupported = false
        var locationEnabled = false
        var offset = 6
        while (offset + 1 < data.size) {
            val type = data[offset].toInt() and 0xFF
            if (type == 0) break
            val flags = data[offset + 1].toInt() and 0xFF
            if (type == 0x22) {
                pairing = flags and 0x40 != 0
                locationSupported = flags and 0x20 != 0
                locationEnabled = flags and 0x10 != 0
            }
            offset += 3
        }
        return SonyAdvertisement(protocol, model, pairing, locationSupported, locationEnabled)
    }
}
