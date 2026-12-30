package dev.alpharemote.app.camera

data class CaptureShot(
    val id: String,
    val jpeg: ByteArray,
)

data class CameraStatus(
    val connected: Boolean = false,
    val simulator: Boolean = false,
    val transfer: Boolean = false,
    val model: String = "",
    val host: String = "",
    val cameraStatus: String = "NotReady",
    val shootMode: String = "still",
    val exposureMode: String = "Manual",
    val iso: String = "100",
    val shutter: String = "1/125",
    val aperture: String = "5.6",
    val ev: Int = 0,
    val evMin: Int = -9,
    val evMax: Int = 9,
    val evStep: Int = 1,
    val whiteBalance: String = "Auto WB",
    val colorTemperature: Int? = null,
    val colorTemperatureMin: Int = 0,
    val colorTemperatureMax: Int = 0,
    val colorTemperatureStep: Int = 100,
    val focusMode: String = "AF-S",
    val selfTimer: Int = 0,
    val flashMode: String = "",
    val driveMode: String = "",
    val movieQuality: String = "",
    val movieFileFormat: String = "",
    val wirelessFlash: String = "",
    val programShift: Int = 0,
    val programShiftMin: Int = 0,
    val programShiftMax: Int = 0,
    val focusStatus: String? = null,
    val batteryPercent: Int? = null,
    val recording: Boolean = false,
    val recordingSeconds: Int = 0,
    val zoomPosition: Int? = null,
    val zoomNumberBox: Int? = null,
    val busy: Boolean = false,
    val countdown: Int? = null,
    val intervalRunning: Boolean = false,
    val intervalTaken: Int = 0,
    val intervalRemaining: Int = 0,
    val intervalWaitSeconds: Int = 0,
    val error: String? = null,
    val availableApis: List<String> = emptyList(),
    val exposureModes: List<String> = emptyList(),
    val isos: List<String> = emptyList(),
    val shutters: List<String> = emptyList(),
    val apertures: List<String> = emptyList(),
    val whiteBalances: List<String> = emptyList(),
    val focusModes: List<String> = emptyList(),
    val selfTimers: List<String> = emptyList(),
    val flashModes: List<String> = emptyList(),
    val driveModes: List<String> = emptyList(),
    val movieQualities: List<String> = emptyList(),
    val movieFileFormats: List<String> = emptyList(),
    val wirelessFlashes: List<String> = emptyList(),
    val captures: List<CaptureShot> = emptyList(),
    val savedStill: String? = null,
    val cardItems: List<CardItem> = emptyList(),
    val transferNote: String? = null,
) {
    val bulbReady: Boolean
        get() = shutter.equals("BULB", ignoreCase = true) &&
            (simulator || availableApis.contains("startBulbShooting"))

    val burstReady: Boolean
        get() = driveMode.contains("cont", ignoreCase = true) &&
            (simulator || availableApis.contains("startContShooting"))

    val canTouchAf: Boolean
        get() = simulator || availableApis.contains("setTouchAFPosition")

    val canZoom: Boolean
        get() = simulator || (
            availableApis.contains("actZoom") &&
                (zoomNumberBox ?: -1) >= 1 &&
                (zoomPosition ?: -1) >= 0
            )

    val showProgramShift: Boolean
        get() = exposureMode.contains("program", ignoreCase = true) && programShiftMax > programShiftMin

    val showMovieFileFormat: Boolean
        get() = movieFileFormats.isNotEmpty() && (simulator || availableApis.contains("setMovieFileFormat"))

    val colorTemperatureRange: ColorTemperatureRange?
        get() = WhiteBalance.parseRange(colorTemperatureMax, colorTemperatureMin, colorTemperatureStep)

    val showColorTemperature: Boolean
        get() = WhiteBalance.visible(
            whiteBalance = whiteBalance,
            candidates = whiteBalances,
            range = colorTemperatureRange,
            simulator = simulator,
            availableApis = availableApis,
        )

    val showInterval: Boolean
        get() = Interval.visible(simulator, shootMode, availableApis)
}
