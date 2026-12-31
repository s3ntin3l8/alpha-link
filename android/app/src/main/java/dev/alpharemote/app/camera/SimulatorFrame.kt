package dev.alpharemote.app.camera

object SimulatorFrame {
    val orientations = listOf("Landscape", "Portrait")

    fun normalize(value: String): String {
        return if (value.equals("Portrait", ignoreCase = true)) "Portrait" else "Landscape"
    }

    fun size(orientation: String, shootMode: String): Pair<Int, Int> {
        val landscape = if (shootMode == "movie") 640 to 360 else 640 to 427
        return if (normalize(orientation) == "Portrait") landscape.second to landscape.first else landscape
    }
}
