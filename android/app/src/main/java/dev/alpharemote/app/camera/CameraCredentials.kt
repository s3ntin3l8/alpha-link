package dev.alpharemote.app.camera

data class CameraWifi(
    val ssid: String,
    val password: String,
    val model: String? = null,
)

object CameraCredentials {
    fun fromQr(raw: String): CameraWifi? {
        val text = raw.trim()
        if (text.startsWith("W01:", ignoreCase = true)) return fromSonyQr(text)
        if (text.startsWith("WIFI:", ignoreCase = true)) return fromWifiQr(text)
        return null
    }

    fun fromNdef(mimeType: String, payload: ByteArray): CameraWifi? {
        return when (mimeType.lowercase()) {
            "application/x-sony-pmm" -> fromSonyPmm(payload)
            "application/vnd.wfa.wsc" -> fromWsc(payload)
            else -> null
        }
    }

    fun fromSonyPmm(payload: ByteArray): CameraWifi? {
        parseSonyTlv(payload)?.let { return it }
        val marker = "DIRECT-".toByteArray(Charsets.US_ASCII)
        val at = indexOf(payload, marker)
        if (at <= 0) return null
        val ssidLen = payload[at - 1].toInt() and 0xFF
        if (ssidLen < marker.size || at + ssidLen > payload.size) return null
        val ssid = ascii(payload, at, ssidLen) ?: return null
        val from = at + ssidLen
        val end = minOf(payload.size, from + 8)
        for (i in from until end) {
            val len = payload[i].toInt() and 0xFF
            if (len in 8..63 && i + 1 + len <= payload.size) {
                val password = ascii(payload, i + 1, len) ?: continue
                return CameraWifi(ssid, password)
            }
        }
        return null
    }

    fun fromWsc(payload: ByteArray): CameraWifi? {
        val found = WscFields()
        walkWsc(payload, insideCredential = false, found)
        val ssid = found.ssid ?: return null
        val password = found.password ?: return null
        if (ssid.isBlank() || password.length < 8) return null
        return CameraWifi(ssid, password)
    }

    private fun fromSonyQr(text: String): CameraWifi? {
        val fields = text.substringAfter(':').split(';').mapNotNull { part ->
            val split = part.split(':', limit = 2)
            if (split.size == 2) split[0].uppercase() to split[1] else null
        }.toMap()
        val suffix = fields["S"]?.trim().orEmpty()
        val password = fields["P"]?.trim().orEmpty()
        val model = fields["C"]?.trim()?.ifBlank { null }
        if (suffix.isEmpty() || password.length < 8) return null
        val ssid = when {
            suffix.startsWith("DIRECT-", ignoreCase = true) -> suffix
            model != null -> "DIRECT-$suffix:$model"
            else -> "DIRECT-$suffix"
        }
        return CameraWifi(ssid, password, model)
    }

    private fun fromWifiQr(text: String): CameraWifi? {
        val body = text.substring(5)
        val fields = mutableMapOf<String, String>()
        val current = StringBuilder()
        var key: String? = null
        var escaping = false
        fun flush() {
            val name = key ?: return
            fields[name.uppercase()] = current.toString()
            current.clear()
        }
        for (ch in body) {
            when {
                escaping -> {
                    current.append(ch)
                    escaping = false
                }
                ch == '\\' -> escaping = true
                ch == ':' && key == null -> {
                    key = current.toString()
                    current.clear()
                }
                ch == ';' -> {
                    flush()
                    key = null
                }
                else -> current.append(ch)
            }
        }
        if (key != null) flush()
        val ssid = fields["S"]?.trim().orEmpty()
        val password = fields["P"].orEmpty()
        if (ssid.isEmpty() || password.length < 8) return null
        return CameraWifi(ssid, password)
    }

    private fun parseSonyTlv(payload: ByteArray): CameraWifi? {
        if (payload.size < 10) return null
        var index = 0
        if (payload[0] == 0.toByte() && payload.size > 6 && payload[5] == 0x10.toByte()) index = 5
        var ssid: String? = null
        var password: String? = null
        while (index + 4 <= payload.size) {
            if (payload[index] != 0x10.toByte()) return null
            val tag = payload[index + 1].toInt() and 0xFF
            val len = ((payload[index + 2].toInt() and 0xFF) shl 8) or (payload[index + 3].toInt() and 0xFF)
            val start = index + 4
            if (len < 0 || start + len > payload.size) return null
            val value = ascii(payload, start, len)
            when (tag) {
                0x00 -> ssid = value
                0x01 -> password = value
            }
            index = start + len
        }
        if (ssid.isNullOrBlank() || password == null || password.length < 8) return null
        return CameraWifi(ssid, password)
    }

    private class WscFields {
        var ssid: String? = null
        var password: String? = null
    }

    private fun walkWsc(payload: ByteArray, insideCredential: Boolean, found: WscFields) {
        var index = 0
        while (index + 4 <= payload.size) {
            val type = ((payload[index].toInt() and 0xFF) shl 8) or (payload[index + 1].toInt() and 0xFF)
            val len = ((payload[index + 2].toInt() and 0xFF) shl 8) or (payload[index + 3].toInt() and 0xFF)
            val start = index + 4
            if (len < 0 || start + len > payload.size) return
            val value = payload.copyOfRange(start, start + len)
            when {
                type == 0x100E && !insideCredential && looksLikeContainer(value) ->
                    walkWsc(value, insideCredential = true, found)
                type == 0x1026 && len > 1 ->
                    walkWsc(value, insideCredential = true, found)
                type == 0x1045 || (type == 0x100E && !insideCredential) ->
                    found.ssid = value.toString(Charsets.US_ASCII)
                type == 0x1027 || (type == 0x100F && !insideCredential) ->
                    found.password = value.toString(Charsets.US_ASCII)
            }
            index = start + len
        }
    }

    private fun looksLikeContainer(value: ByteArray): Boolean {
        if (value.size < 4) return false
        val type = ((value[0].toInt() and 0xFF) shl 8) or (value[1].toInt() and 0xFF)
        return type in 0x1000..0x10FF
    }

    private fun ascii(bytes: ByteArray, offset: Int, length: Int): String? {
        if (length <= 0 || offset < 0 || offset + length > bytes.size) return null
        for (i in offset until offset + length) {
            val b = bytes[i].toInt() and 0xFF
            if (b < 0x20 || b > 0x7E) return null
        }
        return String(bytes, offset, length, Charsets.US_ASCII)
    }

    private fun indexOf(haystack: ByteArray, needle: ByteArray): Int {
        outer@ for (i in 0..haystack.size - needle.size) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }
}
