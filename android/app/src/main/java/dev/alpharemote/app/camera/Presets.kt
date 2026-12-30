package dev.alpharemote.app.camera

data class CameraPreset(
    val id: String,
    val name: String,
    val savedAt: String,
    val settings: Map<String, String>,
)

data class PresetSkip(
    val key: String,
    val value: String,
    val reason: String,
)

data class PresetApplyResult(
    val applied: List<String>,
    val skipped: List<PresetSkip>,
)

object Presets {
    val applyOrder = listOf(
        "shootMode",
        "exposureMode",
        "movieFileFormat",
        "movieQuality",
        "whiteBalance",
        "colorTemperature",
        "iso",
        "shutter",
        "aperture",
        "ev",
        "focusMode",
        "driveMode",
        "selfTimer",
        "flashMode",
        "wirelessFlash",
        "programShift",
    )

    private val labels = mapOf(
        "shootMode" to "Shoot mode",
        "exposureMode" to "Exposure mode",
        "iso" to "ISO",
        "shutter" to "Shutter",
        "aperture" to "Aperture",
        "ev" to "Compensation",
        "whiteBalance" to "White balance",
        "colorTemperature" to "Color temperature",
        "focusMode" to "Focus mode",
        "selfTimer" to "Self-timer",
        "flashMode" to "Flash",
        "driveMode" to "Drive mode",
        "movieQuality" to "Movie quality",
        "movieFileFormat" to "Movie file format",
        "wirelessFlash" to "Wireless flash",
        "programShift" to "Program shift",
    )

    private val setters = mapOf(
        "shootMode" to "setShootMode",
        "exposureMode" to "setExposureMode",
        "iso" to "setIsoSpeedRate",
        "shutter" to "setShutterSpeed",
        "aperture" to "setFNumber",
        "ev" to "setExposureCompensation",
        "whiteBalance" to "setWhiteBalance",
        "colorTemperature" to "setWhiteBalance",
        "focusMode" to "setFocusMode",
        "selfTimer" to "setSelfTimer",
        "flashMode" to "setFlashMode",
        "driveMode" to "setContShootingMode",
        "movieQuality" to "setMovieQuality",
        "movieFileFormat" to "setMovieFileFormat",
        "wirelessFlash" to "setWirelessFlashSetting",
        "programShift" to "setProgramShift",
    )

    fun normalizeName(raw: String): String = raw.trim().replace(Regex("\\s+"), " ").take(40)

    fun capture(status: CameraStatus): Map<String, String> {
        val settings = linkedMapOf<String, String>()
        for (key in applyOrder) {
            if (!listed(status, key)) continue
            val value = current(status, key)
            if (value.isNotBlank()) settings[key] = value
        }
        return settings
    }

    fun listed(status: CameraStatus, key: String): Boolean {
        if (!setterListed(status, key)) return false
        return when (key) {
            "ev" -> status.evMax > status.evMin
            "programShift" -> status.showProgramShift
            "colorTemperature" ->
                status.whiteBalance == "Color Temperature" &&
                    status.colorTemperature != null &&
                    status.showColorTemperature
            "movieFileFormat" -> status.showMovieFileFormat
            "shootMode" -> status.shootMode.isNotBlank()
            else -> {
                val options = candidates(status, key)
                options.isNotEmpty() && current(status, key).isNotBlank()
            }
        }
    }

    fun skipReason(status: CameraStatus, key: String, value: String): String? {
        val label = labels[key] ?: key
        if (key == "colorTemperature") {
            if (!setterListed(status, key) || status.colorTemperatureRange == null) {
                return "$label is not listed on the camera now."
            }
            val listedKelvin =
                status.whiteBalance == "Color Temperature" || status.whiteBalances.contains("Color Temperature")
            if (!listedKelvin && !status.simulator) {
                return "$label is not listed on the camera now."
            }
            val kelvin = value.toIntOrNull()
            val range = status.colorTemperatureRange
            if (kelvin == null || range == null || kelvin < range.min || kelvin > range.max) {
                return "$label $value is not available now."
            }
            return null
        }
        if (key == "programShift") {
            if (!listed(status, key)) return "$label is not listed on the camera now."
            val shift = value.toIntOrNull()
            if (shift == null || shift < status.programShiftMin || shift > status.programShiftMax) {
                return "$label $value is not available now."
            }
            return null
        }
        if (!listed(status, key) && key != "shootMode") {
            return "$label is not listed on the camera now."
        }
        if (key == "shootMode") {
            if (!setterListed(status, key)) return "$label is not listed on the camera now."
            if (value != "still" && value != "movie") return "$label $value is not available now."
            return null
        }
        if (key == "ev") {
            val ev = value.toIntOrNull()
            if (ev == null || ev < status.evMin || ev > status.evMax) {
                return "$label $value is not available now."
            }
            return null
        }
        val options = candidates(status, key)
        if (options.isEmpty()) return "$label is not listed on the camera now."
        if (!options.contains(value)) return "$label $value is not available now."
        return null
    }

    fun skipMessage(name: String, skipped: List<PresetSkip>): String? {
        if (skipped.isEmpty()) return null
        val detail = skipped.joinToString("; ") { it.reason.trimEnd('.') }
        return "Applied $name. Did not apply: $detail."
    }

    suspend fun apply(
        settings: Map<String, String>,
        readStatus: () -> CameraStatus,
        setOne: suspend (String, String) -> Unit,
    ): PresetApplyResult {
        val applied = mutableListOf<String>()
        val skipped = mutableListOf<PresetSkip>()
        for (key in applyOrder) {
            val value = settings[key] ?: continue
            if (value.isBlank()) continue
            val status = readStatus()
            val blocked = skipReason(status, key, value)
            if (blocked != null) {
                skipped += PresetSkip(key, value, blocked)
                continue
            }
            if (current(status, key) == value) {
                applied += key
                continue
            }
            try {
                setOne(key, value)
                applied += key
            } catch (error: Exception) {
                val detail = (error.message ?: "The camera rejected that setting.").trimEnd('.')
                skipped += PresetSkip(key, value, "${labels[key] ?: key} $value: $detail.")
            }
        }
        return PresetApplyResult(applied, skipped)
    }

    fun upsert(
        presets: List<CameraPreset>,
        name: String,
        settings: Map<String, String>,
        id: String? = null,
        savedAt: String = "",
    ): List<CameraPreset> {
        val cleaned = normalizeName(name)
        if (cleaned.isBlank()) error("Name this preset.")
        if (settings.isEmpty()) error("The camera is not listing any settings this app can save.")
        val existing = presets.firstOrNull { it.id == id }
            ?: presets.firstOrNull { it.name.equals(cleaned, ignoreCase = true) }
        val next = CameraPreset(
            id = existing?.id ?: id ?: "preset-${System.currentTimeMillis()}",
            name = cleaned,
            savedAt = savedAt.ifBlank { existing?.savedAt.orEmpty() },
            settings = settings,
        )
        return if (existing == null) presets + next else presets.map { if (it.id == existing.id) next else it }
    }

    fun delete(presets: List<CameraPreset>, id: String): List<CameraPreset> = presets.filter { it.id != id }

    private fun setterListed(status: CameraStatus, key: String): Boolean {
        if (status.simulator) return true
        if (status.availableApis.isEmpty()) return true
        val setter = setters[key] ?: return false
        return status.availableApis.contains(setter)
    }

    private fun candidates(status: CameraStatus, key: String): List<String> = when (key) {
        "exposureMode" -> status.exposureModes
        "iso" -> status.isos
        "shutter" -> status.shutters
        "aperture" -> status.apertures
        "whiteBalance" -> status.whiteBalances
        "focusMode" -> status.focusModes
        "selfTimer" -> status.selfTimers
        "flashMode" -> status.flashModes
        "driveMode" -> status.driveModes
        "movieQuality" -> status.movieQualities
        "movieFileFormat" -> status.movieFileFormats
        "wirelessFlash" -> status.wirelessFlashes
        else -> emptyList()
    }

    fun current(status: CameraStatus, key: String): String = when (key) {
        "shootMode" -> status.shootMode
        "exposureMode" -> status.exposureMode
        "iso" -> status.iso
        "shutter" -> status.shutter
        "aperture" -> status.aperture
        "ev" -> status.ev.toString()
        "whiteBalance" -> status.whiteBalance
        "colorTemperature" -> status.colorTemperature?.toString().orEmpty()
        "focusMode" -> status.focusMode
        "selfTimer" -> status.selfTimer.toString()
        "flashMode" -> status.flashMode
        "driveMode" -> status.driveMode
        "movieQuality" -> status.movieQuality
        "movieFileFormat" -> status.movieFileFormat
        "wirelessFlash" -> status.wirelessFlash
        "programShift" -> status.programShift.toString()
        else -> ""
    }
}

object PresetCodec {
    fun encode(presets: List<CameraPreset>): String {
        val body = presets.joinToString("\n") { preset ->
            val pairs = preset.settings.entries.joinToString(";") { "${escape(it.key)}=${escape(it.value)}" }
            listOf(escape(preset.id), escape(preset.name), escape(preset.savedAt), pairs).joinToString("\t")
        }
        return body
    }

    fun decode(raw: String?): List<CameraPreset> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split('\n').mapNotNull { line ->
            val parts = line.split('\t')
            if (parts.size < 4) return@mapNotNull null
            val id = unescape(parts[0])
            val name = Presets.normalizeName(unescape(parts[1]))
            val savedAt = unescape(parts[2])
            val settings = linkedMapOf<String, String>()
            if (parts[3].isNotBlank()) {
                for (pair in parts[3].split(';')) {
                    val idx = pair.indexOf('=')
                    if (idx <= 0) continue
                    val key = unescape(pair.substring(0, idx))
                    val value = unescape(pair.substring(idx + 1))
                    if (key.isNotBlank() && value.isNotBlank()) settings[key] = value
                }
            }
            if (id.isBlank() || name.isBlank() || settings.isEmpty()) null
            else CameraPreset(id, name, savedAt, settings)
        }
    }

    private fun escape(value: String): String =
        value.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace(";", "\\;").replace("=", "\\=")

    private fun unescape(value: String): String {
        val out = StringBuilder()
        var escaping = false
        for (ch in value) {
            when {
                escaping -> {
                    out.append(
                        when (ch) {
                            't' -> '\t'
                            'n' -> '\n'
                            else -> ch
                        },
                    )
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
