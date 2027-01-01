package dev.alpharemote.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import dev.alpharemote.app.camera.CameraStatus
import dev.alpharemote.app.camera.CaptureShot
import dev.alpharemote.app.camera.CardItem
import dev.alpharemote.app.camera.LocationLinkStatus
import dev.alpharemote.app.ui.theme.AlphaRemoteTheme
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayOutputStream
import kotlin.math.hypot
import kotlin.math.sin

class RemoteScreenSnapshotTest {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_6,
        theme = "Theme.AlphaRemote",
    )

    @Test
    fun connectScreen() {
        paparazzi.snapshot {
            AlphaRemoteTheme {
                ConnectScreen(
                    status = CameraStatus(),
                    location = LocationLinkStatus(),
                    onConnect = {},
                    onSimulator = {},
                    onScanLocation = {},
                    onConnectLocation = { _, _ -> },
                    onStopLocation = {},
                    nfcHint = "Or touch the phone to the camera N mark. The camera should be in shooting mode, with Ctrl w/ Smartphone on.",
                )
            }
        }
    }

    @Test
    fun transferScreenShowsCard() {
        paparazzi.snapshot {
            AlphaRemoteTheme {
                TransferScreen(
                    status = previewStatus().copy(
                        transfer = true,
                        cameraStatus = "Transfer",
                        transferNote = "Simulator card. Original, 2M, and VGA here are generated files of different sizes. The real A7R III lists pictures only after Send to Smartphone is open on the body.",
                        cardItems = listOf(
                            CardItem("sim-1", "DSC00041.JPG", "2024-06-12T09:00:00", "still", "DSC00041.JPG", null, "simulator://DSC00041.JPG", previewFrame()),
                            CardItem("sim-2", "DSC00043.ARW", "2024-06-12T09:02:00", "still", "DSC00043.JPG", null, "simulator://DSC00043.ARW", previewFrame()),
                            CardItem("sim-3", "C0006.MP4", "2024-06-12T09:05:00", "movie", "C0006.MP4", null, "simulator://C0006.MP4", previewFrame()),
                        ),
                    ),
                    onDisconnect = {},
                    onRefresh = {},
                    onDownload = { _, _ -> },
                )
            }
        }
    }

    @Test
    fun remoteScreenShowsSliders() {
        snapshotRemote()
    }

    @Test
    fun remoteScreenWaitsForLiveView() {
        paparazzi.snapshot {
            AlphaRemoteTheme {
                RemoteScreen(
                    status = previewStatus(),
                    frame = null,
                    histogramOn = true,
                    location = LocationLinkStatus(),
                    onDisconnect = {},
                    onSetting = { _, _ -> },
                    onHalfPress = {},
                    onTouchFocus = { _, _ -> },
                    onZoom = { _, _ -> },
                    onCapture = {},
                    onBulb = {},
                    onBurst = {},
                    onRecording = {},
                    onStartInterval = { _, _ -> },
                    onStopInterval = {},
                    onScanLocation = {},
                    onConnectLocation = { _, _ -> },
                    onStopLocation = {},
                )
            }
        }
    }

    @Test
    fun remoteScreenWideLayout() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.NEXUS_10)
        snapshotRemote()
    }

    @Test
    fun remoteScreenShowsGridAndHighlights() {
        snapshotRemote(gridOn = true, highlightsOn = true)
    }

    @Test
    fun remoteScreenShowsMovieTiles() {
        paparazzi.snapshot {
            AlphaRemoteTheme {
                RemoteScreen(
                    status = previewStatus().copy(shootMode = "movie"),
                    frame = previewFrame(),
                    histogramOn = true,
                    location = LocationLinkStatus(),
                    onDisconnect = {},
                    onSetting = { _, _ -> },
                    onHalfPress = {},
                    onTouchFocus = { _, _ -> },
                    onZoom = { _, _ -> },
                    onCapture = {},
                    onBulb = {},
                    onBurst = {},
                    onRecording = {},
                    onStartInterval = { _, _ -> },
                    onStopInterval = {},
                    onScanLocation = {},
                    onConnectLocation = { _, _ -> },
                    onStopLocation = {},
                )
            }
        }
    }

    @Test
    fun remoteScreenReviewsLastStill() {
        val frame = previewFrame()
        paparazzi.snapshot {
            AlphaRemoteTheme {
                RemoteScreen(
                    status = previewStatus().copy(
                        captures = listOf(CaptureShot("still-1", frame)),
                        savedStill = "alpha-remote-still-1.jpg",
                    ),
                    frame = frame,
                    location = LocationLinkStatus(),
                    reviewOpen = true,
                    onDisconnect = {},
                    onSetting = { _, _ -> },
                    onHalfPress = {},
                    onTouchFocus = { _, _ -> },
                    onZoom = { _, _ -> },
                    onCapture = {},
                    onBulb = {},
                    onBurst = {},
                    onRecording = {},
                    onStartInterval = { _, _ -> },
                    onStopInterval = {},
                    onScanLocation = {},
                    onConnectLocation = { _, _ -> },
                    onStopLocation = {},
                )
            }
        }
    }

    private fun snapshotRemote(gridOn: Boolean = false, highlightsOn: Boolean = false) {
        paparazzi.snapshot {
            AlphaRemoteTheme {
                RemoteScreen(
                    status = previewStatus(),
                    frame = previewFrame(),
                    histogramOn = true,
                    gridOn = gridOn,
                    highlightsOn = highlightsOn,
                    location = LocationLinkStatus(),
                    onDisconnect = {},
                    onSetting = { _, _ -> },
                    onHalfPress = {},
                    onTouchFocus = { _, _ -> },
                    onZoom = { _, _ -> },
                    onCapture = {},
                    onBulb = {},
                    onBurst = {},
                    onRecording = {},
                    onStartInterval = { _, _ -> },
                    onStopInterval = {},
                    onScanLocation = {},
                    onConnectLocation = { _, _ -> },
                    onStopLocation = {},
                )
            }
        }
    }

    private fun previewStatus() = CameraStatus(
        connected = true,
        simulator = true,
        model = "ILCE-7RM3 (simulator)",
        cameraStatus = "IDLE",
        exposureMode = "Manual",
        iso = "400",
        shutter = "1/125",
        aperture = "5.6",
        ev = 0,
        whiteBalance = "Auto WB",
        focusMode = "AF-S",
        selfTimer = 0,
        flashMode = "off",
        driveMode = "Single",
        movieQuality = "30p 50M",
        movieFileFormat = "XAVC S",
        wirelessFlash = "off",
        batteryPercent = 86,
        focusStatus = "Focused",
        exposureModes = listOf("Program Auto", "Aperture", "Shutter", "Manual"),
        isos = listOf("AUTO", "100", "200", "400", "800", "1600", "3200"),
        shutters = listOf("BULB", "1/30", "1/60", "1/125", "1/250", "1/500"),
        apertures = listOf("2.8", "4.0", "5.6", "8.0", "11"),
        whiteBalances = listOf("Auto WB", "Daylight", "Shade", "Cloudy"),
        focusModes = listOf("AF-S", "AF-C", "MF"),
        selfTimers = listOf("0", "2", "5", "10"),
        flashModes = listOf("off", "auto", "on"),
        driveModes = listOf("Single", "Continuous"),
        movieQualities = listOf("60p 50M", "30p 50M", "24p 50M"),
        movieFileFormats = listOf("XAVC S 4K", "XAVC S", "MP4"),
        wirelessFlashes = listOf("off", "on"),
        zoomPosition = 42,
        zoomNumberBox = 1,
        availableApis = listOf("setTouchAFPosition", "startBulbShooting", "startContShooting", "setMovieFileFormat", "actZoom"),
    )

    private fun previewFrame(): ByteArray {
        val bitmap = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val pixels = IntArray(640 * 360)
        for (y in 0 until 360) {
            for (x in 0 until 640) {
                pixels[y * 640 + x] = if (y < 210) {
                    val haze = y / 210f
                    var r = 28f + haze * 70f
                    var g = 42f + haze * 48f
                    var b = 78f + haze * 20f
                    val d = hypot(x - 470f, y - 78f)
                    if (d < 28f) {
                        r = 255f
                        g = 255f
                        b = 250f
                    } else if (d < 70f) {
                        val glow = 1f - (d - 28f) / 42f
                        r += glow * 90f
                        g += glow * 50f
                        b += glow * 10f
                    }
                    Color.rgb(r.toInt().coerceIn(0, 255), g.toInt().coerceIn(0, 255), b.toInt().coerceIn(0, 255))
                } else {
                    val ridge = 210f + sin(x * 0.02f) * 10f + sin(x * 0.007f) * 16f
                    if (y < ridge) {
                        Color.rgb(36, 48, 42)
                    } else {
                        val water = sin(x * 0.08f + y * 0.04f) * 8f
                        Color.rgb(
                            (18f + water).toInt().coerceIn(0, 255),
                            (46f + water).toInt().coerceIn(0, 255),
                            (58f + water * 0.4f).toInt().coerceIn(0, 255),
                        )
                    }
                }
            }
        }
        bitmap.setPixels(pixels, 0, 640, 0, 0, 640, 360)
        paint.color = Color.rgb(244, 236, 210)
        paint.textSize = 28f
        canvas.drawText("A7R III SIM", 20f, 40f, paint)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
        bitmap.recycle()
        return out.toByteArray()
    }
}
