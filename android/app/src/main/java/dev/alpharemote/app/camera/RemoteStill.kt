package dev.alpharemote.app.camera

fun remoteStillFileName(id: String): String {
    val stamp = id.replace(Regex("[^0-9A-Za-z]+"), "-").trim('-').ifBlank { "still" }
    return "alpha-remote-$stamp.jpg"
}
