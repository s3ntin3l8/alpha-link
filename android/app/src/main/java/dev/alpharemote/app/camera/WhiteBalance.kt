package dev.alpharemote.app.camera

data class ColorTemperatureRange(
    val min: Int,
    val max: Int,
    val step: Int,
)

object WhiteBalance {
    fun parseRange(max: Int, min: Int, step: Int): ColorTemperatureRange? {
        if (min <= 0 || max <= min || step <= 0) return null
        return ColorTemperatureRange(min, max, step)
    }

    fun visible(
        whiteBalance: String,
        candidates: List<String>,
        range: ColorTemperatureRange?,
        simulator: Boolean,
        availableApis: List<String>,
    ): Boolean {
        if (range == null) return false
        val listed = whiteBalance == "Color Temperature" || candidates.contains("Color Temperature")
        if (!listed) return false
        if (simulator) return true
        if (availableApis.isEmpty()) return true
        return availableApis.contains("setWhiteBalance")
    }

    fun clamp(value: Int, range: ColorTemperatureRange): Int {
        val steps = kotlin.math.round((value - range.min).toDouble() / range.step).toInt()
        return (steps * range.step + range.min).coerceIn(range.min, range.max)
    }

    fun kelvinOrNull(value: Int): Int? = if (value > 0) value else null
}
