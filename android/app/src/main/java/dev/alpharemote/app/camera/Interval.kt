package dev.alpharemote.app.camera

data class IntervalRequest(
    val seconds: Int,
    val count: Int,
)

object Interval {
    const val SECONDS_MIN = 2
    const val SECONDS_MAX = 300
    const val COUNT_MIN = 1
    const val COUNT_MAX = 200

    fun parse(seconds: Int, count: Int): IntervalRequest {
        if (seconds < SECONDS_MIN || seconds > SECONDS_MAX) {
            error("Interval must be a whole number of seconds from $SECONDS_MIN to $SECONDS_MAX.")
        }
        if (count < COUNT_MIN || count > COUNT_MAX) {
            error("Shot count must be a whole number from $COUNT_MIN to $COUNT_MAX.")
        }
        return IntervalRequest(seconds, count)
    }

    fun visible(simulator: Boolean, shootMode: String, availableApis: List<String>): Boolean {
        if (shootMode == "movie") return false
        if (simulator) return true
        if (availableApis.isEmpty()) return true
        return availableApis.contains("actTakePicture")
    }

    val LOCK_DELAYS = listOf(3, 5, 10)
    const val LOCK_GAP_MS = 400L

    fun parseLockDelay(delay: Int): Int {
        if (delay != 3 && delay != 5 && delay != 10) {
            error("Lock delay must be 3, 5, or 10 seconds.")
        }
        return delay
    }
}
