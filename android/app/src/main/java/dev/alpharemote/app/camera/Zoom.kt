package dev.alpharemote.app.camera

fun zoomControlVisible(
    simulator: Boolean,
    availableApis: List<String>,
    zoomNumberBox: Int?,
    zoomPosition: Int?,
): Boolean {
    if (simulator) return true
    if (!availableApis.contains("actZoom")) return false
    if (zoomNumberBox == null || zoomPosition == null) return false
    return zoomNumberBox >= 1 && zoomPosition >= 0
}
