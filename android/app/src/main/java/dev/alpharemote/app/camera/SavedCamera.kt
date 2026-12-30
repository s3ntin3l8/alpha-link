package dev.alpharemote.app.camera

data class SavedCamera(
    val ssid: String,
    val password: String,
    val host: String,
    val model: String? = null,
) {
    fun wifi(): CameraWifi = CameraWifi(ssid, password, model)
}

object SavedCameraCodec {
    fun encode(camera: SavedCamera): String {
        return listOf(
            escape(camera.ssid),
            escape(camera.password),
            escape(camera.host),
            escape(camera.model.orEmpty()),
        ).joinToString("\n")
    }

    fun decode(raw: String?): SavedCamera? {
        if (raw.isNullOrBlank()) return null
        val parts = raw.split('\n')
        if (parts.size < 3) return null
        val ssid = unescape(parts[0])
        val password = unescape(parts[1])
        val host = unescape(parts[2]).ifBlank { "192.168.122.1" }
        val model = parts.getOrNull(3)?.let(::unescape)?.ifBlank { null }
        if (ssid.isBlank() || password.length < 8) return null
        return SavedCamera(ssid, password, host, model)
    }

    private fun escape(value: String): String = value.replace("\\", "\\\\").replace("\n", "\\n")

    private fun unescape(value: String): String {
        val out = StringBuilder()
        var escaping = false
        for (ch in value) {
            when {
                escaping && ch == 'n' -> {
                    out.append('\n')
                    escaping = false
                }
                escaping -> {
                    out.append(ch)
                    escaping = false
                }
                ch == '\\' -> escaping = true
                else -> out.append(ch)
            }
        }
        if (escaping) out.append('\\')
        return out.toString()
    }
}
