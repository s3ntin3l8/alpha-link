package dev.alpharemote.app.camera

import android.media.ExifInterface
import java.io.ByteArrayInputStream

fun focalLengthLabel(jpeg: ByteArray?): String? {
    if (jpeg == null || jpeg.size < 4) return null
    return try {
        val raw = ExifInterface(ByteArrayInputStream(jpeg)).getAttribute(ExifInterface.TAG_FOCAL_LENGTH)
        focalLengthMm(raw)
    } catch (_: Throwable) {
        null
    }
}

fun focalLengthMm(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    val parts = raw.split("/")
    val mm = if (parts.size == 2) {
        val numerator = parts[0].toDoubleOrNull() ?: return null
        val denominator = parts[1].toDoubleOrNull() ?: return null
        if (denominator == 0.0) return null
        numerator / denominator
    } else {
        raw.toDoubleOrNull() ?: return null
    }
    if (mm <= 0.0) return null
    val rounded = kotlin.math.round(mm).toInt()
    return if (rounded > 0) "${rounded}mm" else null
}
