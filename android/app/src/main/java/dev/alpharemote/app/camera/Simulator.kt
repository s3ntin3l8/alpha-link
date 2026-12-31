package dev.alpharemote.app.camera

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import java.io.ByteArrayOutputStream
import kotlin.math.hypot
import kotlin.math.sin

class Simulator {
    private val iso = listOf("AUTO", "100", "200", "400", "800", "1600", "3200", "6400", "12800", "25600")
    private val shutters = listOf(
        "BULB", "30\"", "15\"", "8\"", "4\"", "2\"", "1\"", "1/2", "1/4", "1/8", "1/15",
        "1/30", "1/60", "1/125", "1/250", "1/500", "1/1000", "1/2000", "1/4000", "1/8000",
    )
    private val startedAt = System.currentTimeMillis()
    private var focusUntil = 0L
    private val captures = mutableListOf<CaptureShot>()
    var status = CameraStatus(
        connected = true,
        simulator = true,
        model = "ILCE-7RM3 (simulator)",
        host = "simulator",
        cameraStatus = "IDLE",
        exposureMode = "Manual",
        batteryPercent = 86,
        availableApis = listOf(
            "actTakePicture", "startLiveview", "startMovieRec", "setSelfTimer", "setFlashMode",
            "setContShootingMode", "setMovieQuality", "setMovieFileFormat", "setWirelessFlashSetting", "setProgramShift",
            "setTouchAFPosition", "startBulbShooting", "startContShooting", "actZoom", "setWhiteBalance",
        ),
        zoomPosition = 42,
        zoomNumberBox = 1,
        exposureModes = listOf("Program Auto", "Aperture", "Shutter", "Manual"),
        isos = iso,
        shutters = shutters,
        apertures = listOf("2.8", "4.0", "5.6", "8.0", "11", "16", "22"),
        whiteBalances = listOf("Auto WB", "Daylight", "Shade", "Cloudy", "Incandescent", "Flash", "Color Temperature"),
        colorTemperature = 5500,
        colorTemperatureMin = 2500,
        colorTemperatureMax = 9900,
        colorTemperatureStep = 100,
        focusModes = listOf("AF-S", "AF-C", "AF-A", "DMF", "MF"),
        selfTimers = listOf("0", "2", "5", "10"),
        flashModes = listOf("off", "auto", "on", "slowSync", "rearSync"),
        driveModes = listOf("Single", "Continuous", "Spd Priority Cont.", "Self-timer"),
        movieQualities = listOf("60p 50M", "30p 50M", "24p 50M", "120p 100M"),
        movieFileFormats = listOf("XAVC S 4K", "XAVC S", "MP4"),
        wirelessFlashes = listOf("off", "on"),
        flashMode = "off",
        driveMode = "Single",
        movieQuality = "30p 50M",
        movieFileFormat = "XAVC S",
        wirelessFlash = "off",
        programShiftMin = -3,
        programShiftMax = 3,
    )
        private set

    private val card = listOf(
        "DSC00041.JPG",
        "DSC00042.JPG",
        "DSC00043.ARW",
        "DSC00044.JPG",
        "DSC00045.JPG",
        "C0006.MP4",
    ).mapIndexed { index, title ->
        CardItem(
            id = "sim-${index + 1}",
            title = title,
            takenAt = "2024-06-12T09:0${index}:00",
            kind = if (title.endsWith(".MP4")) "movie" else "still",
            savedName = title.replace(".ARW", ".JPG"),
            thumbnailUrl = null,
            originalUrl = "simulator://$title",
            thumbnail = null,
            twoMegUrl = "simulator://$title?size=2m",
            vgaUrl = "simulator://$title?size=vga",
        )
    }

    fun cardItems(): List<CardItem> = card.map { item ->
        item.copy(thumbnail = item.thumbnail ?: frame(captured = true))
    }

    fun transferSnapshot(): CameraStatus {
        return status.copy(
            transfer = true,
            cameraStatus = "Transfer",
            cardItems = cardItems(),
            transferNote = "Simulator card. Original, 2M, and VGA here are generated files of different sizes. The real A7R III lists pictures only after Send to Smartphone is open on the body.",
        )
    }

    fun snapshot(): CameraStatus {
        if (status.recording) {
            val seconds = (((System.currentTimeMillis() - startedAt) / 1000) % 3600).toInt()
            status = status.copy(recordingSeconds = seconds)
        }
        if (focusUntil > 0 && System.currentTimeMillis() > focusUntil && status.focusStatus == "Focusing") {
            status = status.copy(focusStatus = "Focused")
        }
        return status.copy(captures = captures.toList())
    }

    fun frame(captured: Boolean = false, width: Int? = null, height: Int? = null): ByteArray {
        val size = if (width != null && height != null) {
            width to height
        } else {
            SimulatorFrame.size(status.frameOrientation, status.shootMode)
        }
        val frameWidth = size.first
        val frameHeight = size.second
        val bitmap = Bitmap.createBitmap(frameWidth, frameHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val t = (System.currentTimeMillis() - startedAt) / 1000f
        paintSimulatorScene(bitmap, t)
        paint.color = if (status.focusStatus == "Focused") Color.rgb(120, 220, 120) else Color.rgb(230, 210, 90)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3f
        val boxW = frameWidth * 56f / 640f
        val boxH = frameHeight * 40f / 360f
        val left = (frameWidth - boxW) / 2f
        val top = (frameHeight - boxH) / 2f
        canvas.drawRect(left, top, left + boxW, top + boxH, paint)
        paint.style = Paint.Style.FILL
        paint.color = Color.rgb(244, 236, 210)
        paint.textSize = 22f
        canvas.drawText("A7R III SIM", 16f, 32f, paint)
        canvas.drawText(
            "${status.exposureMode.take(1)}  ${status.shutter}  F${status.aperture}  ISO ${status.iso}",
            16f,
            frameHeight - 18f,
            paint,
        )
        if (status.recording) {
            paint.color = Color.rgb(240, 70, 70)
            canvas.drawText("REC ${status.recordingSeconds}", 16f, 60f, paint)
        }
        if (captured) {
            paint.color = Color.argb(70, 255, 255, 255)
            canvas.drawRect(0f, 0f, frameWidth.toFloat(), frameHeight.toFloat(), paint)
        }
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 72, out)
        bitmap.recycle()
        return out.toByteArray()
    }

    private fun paintSimulatorScene(bitmap: Bitmap, t: Float) {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        val sunX = width * (470f / 640f) + sin(t * 0.15f) * 18f
        val sunY = height * (78f / 360f)
        val horizon = height * 210f / 360f
        for (y in 0 until height) {
            for (x in 0 until width) {
                val color = if (y < horizon) {
                    val haze = y / horizon
                    var r = 28f + haze * 70f
                    var g = 42f + haze * 48f
                    var b = 78f + haze * 20f
                    val d = hypot(x - sunX, y - sunY)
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
                    val ridge = horizon + sin(x * 0.02f + t * 0.2f) * 10f + sin(x * 0.007f) * 16f
                    if (y < ridge) {
                        Color.rgb(36, 48, 42)
                    } else {
                        val water = sin(x * 0.08f + t * 1.4f + y * 0.04f) * 8f
                        Color.rgb(
                            (18f + water).toInt().coerceIn(0, 255),
                            (46f + water).toInt().coerceIn(0, 255),
                            (58f + water * 0.4f).toInt().coerceIn(0, 255),
                        )
                    }
                }
                pixels[y * width + x] = color
            }
        }
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
    }

    fun set(key: String, value: String) {
        status = when (key) {
            "exposureMode" -> status.copy(exposureMode = value)
            "iso" -> status.copy(iso = value)
            "shutter" -> status.copy(shutter = value)
            "aperture" -> status.copy(aperture = value)
            "whiteBalance" -> status.copy(whiteBalance = value)
            "colorTemperature" -> {
                val range = status.colorTemperatureRange
                if (range == null) {
                    status
                } else {
                    status.copy(
                        whiteBalance = "Color Temperature",
                        colorTemperature = WhiteBalance.clamp(value.toInt(), range),
                    )
                }
            }
            "focusMode" -> status.copy(focusMode = value)
            "selfTimer" -> status.copy(selfTimer = value.toInt())
            "flashMode" -> status.copy(flashMode = value)
            "driveMode" -> status.copy(driveMode = value)
            "movieQuality" -> status.copy(movieQuality = value)
            "movieFileFormat" -> status.copy(movieFileFormat = value)
            "wirelessFlash" -> status.copy(wirelessFlash = value)
            "ev" -> status.copy(ev = value.toInt().coerceIn(status.evMin, status.evMax))
            "programShift" -> status.copy(programShift = value.toInt().coerceIn(status.programShiftMin, status.programShiftMax))
            "shootMode" -> status.copy(
                shootMode = value,
                recording = if (value == "still") false else status.recording,
                cameraStatus = if (value == "still") "IDLE" else status.cameraStatus,
            )
            "frameOrientation" -> status.copy(frameOrientation = SimulatorFrame.normalize(value))
            else -> status
        }
    }

    fun halfPress(active: Boolean) {
        status = if (active) {
            focusUntil = System.currentTimeMillis() + 450
            status.copy(focusStatus = "Focusing")
        } else if (status.focusStatus == "Focusing") {
            status.copy(focusStatus = null)
        } else {
            status
        }
    }

    fun touchFocus() {
        focusUntil = System.currentTimeMillis() + 400
        status = status.copy(focusStatus = "Focusing")
    }

    fun zoom(direction: String, movement: String) {
        if (movement == "stop") return
        val step = if (movement == "1shot") 8 else 4
        val current = status.zoomPosition ?: 42
        val next = (current + if (direction == "in") step else -step).coerceIn(0, 100)
        status = status.copy(zoomPosition = next, zoomNumberBox = 1)
    }

    fun capture(): ByteArray {
        if (status.shootMode != "still") error("Switch to still mode before taking a picture.")
        status = status.copy(cameraStatus = "StillCapturing", focusStatus = "Focused")
        val delay = maxOf(280L, status.selfTimer * 1000L)
        Thread.sleep(delay)
        val jpeg = frame(captured = true)
        val id = System.currentTimeMillis().toString()
        captures.add(0, CaptureShot(id, jpeg))
        while (captures.size > 16) captures.removeAt(captures.lastIndex)
        status = status.copy(
            cameraStatus = "IDLE",
            batteryPercent = ((status.batteryPercent ?: 86) - 1).coerceAtLeast(1),
            captures = captures.toList(),
        )
        return jpeg
    }

    fun startBulb() {
        status = status.copy(cameraStatus = "StillCapturing", focusStatus = "Focused")
    }

    fun stopBulb(): ByteArray {
        val jpeg = frame(captured = true)
        val id = System.currentTimeMillis().toString()
        captures.add(0, CaptureShot(id, jpeg))
        status = status.copy(cameraStatus = "IDLE", captures = captures.toList())
        return jpeg
    }

    fun setRecording(recording: Boolean) {
        status = status.copy(
            shootMode = if (recording) "movie" else status.shootMode,
            recording = recording,
            cameraStatus = if (recording) "MovieRecording" else "IDLE",
            recordingSeconds = 0,
        )
    }
}
