package dev.alpharemote.app.camera

import org.json.JSONArray
import org.json.JSONObject

fun movieFileFormatVisible(
    simulator: Boolean,
    availableApis: List<String>,
    candidates: List<String>,
): Boolean {
    if (candidates.isEmpty()) return false
    if (simulator) return true
    return availableApis.contains("setMovieFileFormat")
}

fun movieFileFormatsFromResult(result: Any?): Pair<String, List<String>> {
    val array = result as? JSONArray ?: return "" to emptyList()
    val first = array.opt(0)
    if (first is String) {
        return first to jsonMovieFormats(array.optJSONArray(1))
    }
    if (first is JSONObject) {
        return first.optString("movieFileFormat") to jsonMovieFormats(first.optJSONArray("candidate"))
    }
    return "" to emptyList()
}

private fun jsonMovieFormats(array: JSONArray?): List<String> {
    if (array == null) return emptyList()
    return buildList {
        for (i in 0 until array.length()) {
            val value = array.optString(i)
            if (value.isNotBlank()) add(value)
        }
    }
}
