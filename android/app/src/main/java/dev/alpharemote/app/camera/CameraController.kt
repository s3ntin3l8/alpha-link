package dev.alpharemote.app.camera

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class CameraController(private val context: Context) {
    private val scope = CoroutineScope(Dispatchers.IO)
    private val _status = MutableStateFlow(CameraStatus())
    val status: StateFlow<CameraStatus> = _status
    private val _frame = MutableStateFlow<ByteArray?>(null)
    val frame: StateFlow<ByteArray?> = _frame

    private var client: SonyClient? = null
    private var simulator: Simulator? = null
    private var transferClient: TransferClient? = null
    private var transferSession: TransferSession? = null
    private var liveJob: Job? = null
    private var pollJob: Job? = null
    private var intervalJob: Job? = null
    private val mutations = Mutex()
    private var cameraNetwork: Network? = null
    private var http = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    fun useNetwork(network: Network?) {
        cameraNetwork = network
    }

    fun reportError(message: String) {
        _status.value = _status.value.copy(error = message)
    }

    suspend fun connectSimulator() = withContext(Dispatchers.IO) {
        disconnect()
        val sim = Simulator()
        simulator = sim
        _status.value = sim.snapshot()
        startSimulatorLoop(sim)
    }

    suspend fun connectTransferSimulator() = withContext(Dispatchers.IO) {
        disconnect()
        val sim = Simulator()
        simulator = sim
        _status.value = sim.transferSnapshot()
    }

    suspend fun connectTransfer(host: String) = withContext(Dispatchers.IO) {
        try {
            openTransfer(host)
        } catch (error: Exception) {
            disconnect()
            _status.value = CameraStatus(error = error.message ?: "Could not open picture transfer.")
        }
    }

    suspend fun connectCamera(host: String) = withContext(Dispatchers.IO) {
        try {
            openCamera(host)
        } catch (error: Exception) {
            disconnect()
            _status.value = CameraStatus(error = error.message ?: "Could not connect.")
        }
    }

    suspend fun connectCameraWhenReady(host: String) = withContext(Dispatchers.IO) {
        var last: Exception? = null
        repeat(15) { attempt ->
            try {
                val network = cameraNetwork
                bindCameraNetwork()
                val transferReady = TransferClient(http).available(host)
                cameraNetwork = network
                if (transferReady) openTransfer(host) else openCamera(host)
                return@withContext
            } catch (error: Exception) {
                last = error
                if (attempt < 14) delay(1000)
            }
        }
        disconnect()
        _status.value = CameraStatus(error = last?.message ?: "Could not connect.")
    }

    private suspend fun openTransfer(host: String) {
        val network = cameraNetwork
        disconnect()
        cameraNetwork = network
        bindCameraNetwork()
        val client = TransferClient(http)
        val session = client.open(host)
        val items = session.items.map { loadThumb(client, session, it) }
        session.items = items
        transferClient = client
        transferSession = session
        _status.value = CameraStatus(
            connected = true,
            transfer = true,
            model = "ILCE-7RM3",
            host = session.host,
            cameraStatus = "Transfer",
            cardItems = items,
            transferNote = TransferClient.TRANSFER_NOTE,
        )
    }

    private fun loadThumb(client: TransferClient, session: TransferSession, item: CardItem): CardItem {
        val url = item.thumbnailUrl ?: return item.copy(thumbnailFailed = true)
        return try {
            val (bytes, _) = client.fetch(session, url)
            item.copy(thumbnail = bytes, thumbnailFailed = false)
        } catch (_: Exception) {
            item.copy(thumbnail = null, thumbnailFailed = true)
        }
    }

    private suspend fun openCamera(host: String) {
        val network = cameraNetwork
        disconnect()
        cameraNetwork = network
        bindCameraNetwork()
        val found = SonyClient.discover(host, http)
        client = found
        try {
            found.call("startRecMode")
        } catch (_: Exception) {
        }
        var next = CameraStatus(
            connected = true,
            model = "ILCE-7RM3",
            host = found.host,
            cameraStatus = "IDLE",
        )
        next = readIdentity(found, next)
        next = refresh(found, next)
        _status.value = next
        startLiveview(found)
        startPolling(found)
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        intervalJob?.cancel()
        intervalJob = null
        liveJob?.cancel()
        pollJob?.cancel()
        liveJob = null
        pollJob = null
        client?.let {
            runCatching { it.call("stopLiveview") }
            runCatching { it.call("stopRecMode") }
        }
        transferSession?.let { session -> transferClient?.end(session) }
        client = null
        simulator = null
        transferClient = null
        transferSession = null
        cameraNetwork = null
        _frame.value = null
        _status.value = CameraStatus()
        unbindNetwork()
    }

    suspend fun refreshCard() = mutate(showBusy = true) {
        simulator?.takeIf { _status.value.transfer }?.let { return@mutate it.transferSnapshot() }
        val session = transferSession ?: error("Connect to picture transfer first.")
        val client = transferClient ?: error("Connect to picture transfer first.")
        val items = client.refresh(session).map { loadThumb(client, session, it) }
        session.items = items
        _status.value.copy(cardItems = items, error = null)
    }

    suspend fun downloadCardItems(ids: List<String>, size: String = "original") = mutate(showBusy = true) {
        val wanted = ids.toSet()
        simulator?.takeIf { _status.value.transfer }?.let { sim ->
            val items = sim.cardItems().map { item ->
                if (item.id !in wanted) item
                else {
                    val bytes = if (item.kind == "movie") {
                        item.thumbnail ?: sim.frame(captured = true)
                    } else {
                        when (size) {
                            "2m" -> sim.frame(captured = true, width = 1732, height = 1155)
                            "vga" -> sim.frame(captured = true, width = 640, height = 427)
                            else -> sim.frame(captured = true, width = 2400, height = 1600)
                        }
                    }
                    TransferStore.save(context, item.savedName, if (item.kind == "movie") "video/mp4" else "image/jpeg", bytes)
                    item.copy(saved = true)
                }
            }
            return@mutate sim.transferSnapshot().copy(cardItems = items)
        }
        val session = transferSession ?: error("Connect to picture transfer first.")
        val client = transferClient ?: error("Connect to picture transfer first.")
        val items = session.items.map { item ->
            if (item.id !in wanted) item
            else {
                val url = item.urlFor(size)
                    ?: error("The camera did not list a ${if (size == "2m") "2M" else if (size == "vga") "VGA" else "Original"} copy of ${item.savedName}. This transfer service cannot ask the camera to make that size.")
                val (bytes, type) = client.fetch(session, url)
                TransferStore.save(context, item.savedName, type, bytes)
                session.saved += 1
                item.copy(saved = true)
            }
        }
        session.items = items
        _status.value.copy(cardItems = items)
    }

    suspend fun setSetting(key: String, value: String) = mutate(showBusy = false) {
        writeSetting(key, value)
    }

    suspend fun applyPreset(name: String, settings: Map<String, String>) {
        var message: String? = null
        mutate(showBusy = true) {
            val current = _status.value
            if (!current.connected || current.transfer) error("Connect to the camera first.")
            if (current.intervalRunning) error("Stop the interval timer first.")
            if (settings.isEmpty()) error("That preset has no camera settings to apply.")
            val result = Presets.apply(settings, { liveStatus() }) { key, value ->
                _status.value = writeSetting(key, value)
            }
            message = Presets.skipMessage(name, result.skipped)
            liveStatus().copy(error = message)
        }
        if (message != null) {
            _status.value = _status.value.copy(error = message)
        }
    }

    private fun liveStatus(): CameraStatus = simulator?.snapshot() ?: _status.value

    private suspend fun writeSetting(key: String, value: String): CameraStatus {
        simulator?.let {
            it.set(key, value)
            return it.snapshot()
        }
        val camera = client ?: error("Connect to the camera first.")
        when (key) {
            "shootMode" -> camera.call("setShootMode", JSONArray().put(value))
            "exposureMode" -> camera.call("setExposureMode", JSONArray().put(value))
            "iso" -> camera.call("setIsoSpeedRate", JSONArray().put(value))
            "shutter" -> camera.call("setShutterSpeed", JSONArray().put(value))
            "aperture" -> camera.call("setFNumber", JSONArray().put(value))
            "ev" -> camera.call("setExposureCompensation", JSONArray().put(value.toInt()))
            "whiteBalance" -> camera.call("setWhiteBalance", JSONArray().put(value).put(false).put(0))
            "colorTemperature" -> {
                val range = _status.value.colorTemperatureRange
                    ?: error("This camera does not list color temperature.")
                if (!_status.value.showColorTemperature) {
                    error("This camera does not list color temperature.")
                }
                val kelvin = WhiteBalance.clamp(value.toInt(), range)
                camera.call(
                    "setWhiteBalance",
                    JSONArray().put("Color Temperature").put(true).put(kelvin),
                )
            }
            "focusMode" -> camera.call("setFocusMode", JSONArray().put(value))
            "selfTimer" -> camera.call("setSelfTimer", JSONArray().put(value.toInt()))
            "flashMode" -> camera.call("setFlashMode", JSONArray().put(value))
            "driveMode" -> camera.call(
                "setContShootingMode",
                JSONArray().put(JSONObject().put("contShootingMode", value)),
            )
            "movieQuality" -> camera.call("setMovieQuality", JSONArray().put(value))
            "movieFileFormat" -> {
                if (!_status.value.availableApis.contains("setMovieFileFormat")) {
                    error("This camera does not list movie file format.")
                }
                camera.call("setMovieFileFormat", JSONArray().put(JSONObject().put("movieFileFormat", value)))
            }
            "wirelessFlash" -> camera.call("setWirelessFlashSetting", JSONArray().put(value))
            "programShift" -> camera.call("setProgramShift", JSONArray().put(value.toInt()))
        }
        var next = refresh(camera, _status.value)
        if (key == "programShift") next = next.copy(programShift = value.toInt())
        return next
    }

    suspend fun halfPress(active: Boolean) = mutate {
        simulator?.let {
            it.halfPress(active)
            return@mutate it.snapshot()
        }
        val camera = client ?: error("Connect to the camera first.")
        camera.call(if (active) "actHalfPressShutter" else "cancelHalfPressShutter")
        _status.value
    }

    suspend fun zoom(direction: String, movement: String) = mutate(showBusy = false) {
        simulator?.let {
            it.zoom(direction, movement)
            return@mutate it.snapshot()
        }
        val camera = client ?: error("Connect to the camera first.")
        if (!_status.value.availableApis.contains("actZoom")) error("This camera does not list zoom.")
        camera.call("actZoom", JSONArray().put(direction).put(movement))
        _status.value
    }

    suspend fun touchFocus(x: Float, y: Float) = mutate {
        simulator?.let {
            it.touchFocus()
            return@mutate it.snapshot()
        }
        val camera = client ?: error("Connect to the camera first.")
        camera.call("setTouchAFPosition", JSONArray().put(x.toDouble()).put(y.toDouble()), timeoutMs = 15000)
        _status.value.copy(focusStatus = "Focused")
    }

    fun startInterval(seconds: Int, count: Int) {
        val request = try {
            Interval.parse(seconds, count)
        } catch (error: Exception) {
            _status.value = _status.value.copy(error = error.message)
            return
        }
        val current = _status.value
        if (!current.connected || current.transfer) {
            _status.value = current.copy(error = "Connect to the camera first.")
            return
        }
        if (current.intervalRunning) {
            _status.value = current.copy(error = "The interval timer is already running.")
            return
        }
        if (!current.showInterval) {
            _status.value = current.copy(error = "This camera does not list remote still capture.")
            return
        }
        intervalJob?.cancel()
        _status.value = current.copy(
            intervalRunning = true,
            intervalTaken = 0,
            intervalRemaining = request.count,
            intervalWaitSeconds = 0,
            error = null,
        )
        intervalJob = scope.launch {
            try {
                repeat(request.count) { index ->
                    if (!isActive || !_status.value.connected) return@launch
                    capture()
                    if (_status.value.error != null) return@launch
                    _status.value = _status.value.copy(
                        intervalTaken = index + 1,
                        intervalRemaining = request.count - index - 1,
                    )
                    if (index + 1 >= request.count) return@repeat
                    for (left in request.seconds downTo 1) {
                        if (!isActive) return@launch
                        _status.value = _status.value.copy(intervalWaitSeconds = left)
                        delay(1000)
                    }
                    _status.value = _status.value.copy(intervalWaitSeconds = 0)
                }
            } finally {
                _status.value = _status.value.copy(
                    intervalRunning = false,
                    intervalWaitSeconds = 0,
                )
            }
        }
    }

    fun startShutterLock(delay: Int) {
        val seconds = try {
            Interval.parseLockDelay(delay)
        } catch (error: Exception) {
            _status.value = _status.value.copy(error = error.message)
            return
        }
        val current = _status.value
        if (!current.connected || current.transfer) {
            _status.value = current.copy(error = "Connect to the camera first.")
            return
        }
        if (current.intervalRunning) {
            _status.value = current.copy(error = "The interval timer is already running.")
            return
        }
        if (!current.showInterval) {
            _status.value = current.copy(error = "This camera does not list remote still capture.")
            return
        }
        intervalJob?.cancel()
        _status.value = current.copy(
            intervalRunning = true,
            intervalTaken = 0,
            intervalRemaining = 0,
            intervalWaitSeconds = seconds,
            error = null,
        )
        intervalJob = scope.launch {
            try {
                for (left in seconds downTo 1) {
                    if (!isActive || !_status.value.connected) return@launch
                    _status.value = _status.value.copy(intervalWaitSeconds = left)
                    delay(1000)
                }
                _status.value = _status.value.copy(intervalWaitSeconds = 0)
                var taken = 0
                while (isActive && _status.value.connected) {
                    capture()
                    if (_status.value.error != null) return@launch
                    taken += 1
                    _status.value = _status.value.copy(intervalTaken = taken, intervalRemaining = 0)
                    delay(Interval.LOCK_GAP_MS)
                }
            } finally {
                _status.value = _status.value.copy(
                    intervalRunning = false,
                    intervalWaitSeconds = 0,
                )
            }
        }
    }

    fun stopInterval() {
        intervalJob?.cancel()
        intervalJob = null
        _status.value = _status.value.copy(intervalRunning = false, intervalWaitSeconds = 0)
    }

    suspend fun capture() = mutate(showCountdown = true) {
        if (_status.value.intervalRunning && intervalJob?.isActive != true) {
            error("Stop the interval timer first.")
        }
        simulator?.let {
            val jpeg = it.capture()
            _frame.value = jpeg
            val saved = saveRemoteStill(jpeg)
            return@mutate it.snapshot().copy(savedStill = saved)
        }
        val camera = client ?: error("Connect to the camera first.")
        if (_status.value.shootMode != "still") {
            camera.call("setShootMode", JSONArray().put("still"))
        }
        preferOriginalPostview(camera)
        runCatching { camera.call("actHalfPressShutter") }
        delay(350)
        val timeout = 45000L + _status.value.selfTimer * 1000L
        val result = try {
            camera.call("actTakePicture", timeoutMs = timeout)
        } catch (error: SonyCameraException) {
            if (error.code == 40403) camera.call("awaitTakePicture", timeoutMs = timeout) else throw error
        }
        runCatching { camera.call("cancelHalfPressShutter") }
        val saved = storePostview(camera, result, persist = true)
        refresh(camera, _status.value).copy(savedStill = saved)
    }

    suspend fun setBulb(active: Boolean) = mutate {
        simulator?.let {
            if (active) it.startBulb() else {
                _frame.value = it.stopBulb()
            }
            return@mutate it.snapshot()
        }
        val camera = client ?: error("Connect to the camera first.")
        if (active) {
            camera.call("startBulbShooting", timeoutMs = 15000)
            _status.value.copy(cameraStatus = "StillCapturing")
        } else {
            val result = camera.call("stopBulbShooting", timeoutMs = 45000)
            storePostview(camera, result)
            _status.value.copy(cameraStatus = "IDLE")
        }
    }

    suspend fun setBurst(active: Boolean) = mutate {
        simulator?.let {
            if (!active) {
                _frame.value = it.capture()
            }
            return@mutate it.snapshot()
        }
        val camera = client ?: error("Connect to the camera first.")
        if (active) {
            camera.call("startContShooting", timeoutMs = 15000)
            _status.value.copy(cameraStatus = "StillCapturing")
        } else {
            val result = camera.call("stopContShooting", timeoutMs = 45000)
            storePostview(camera, result)
            _status.value.copy(cameraStatus = "IDLE")
        }
    }

    suspend fun setRecording(recording: Boolean) = mutate {
        simulator?.let {
            it.setRecording(recording)
            return@mutate it.snapshot()
        }
        val camera = client ?: error("Connect to the camera first.")
        if (recording) {
            if (_status.value.shootMode != "movie") camera.call("setShootMode", JSONArray().put("movie"))
            camera.call("startMovieRec")
            _status.value.copy(shootMode = "movie", recording = true, cameraStatus = "MovieRecording")
        } else {
            camera.call("stopMovieRec")
            _status.value.copy(recording = false, cameraStatus = "IDLE")
        }
    }

    private suspend fun mutate(
        showCountdown: Boolean = false,
        showBusy: Boolean = true,
        block: suspend () -> CameraStatus,
    ) {
        mutations.withLock {
            if (showBusy) {
                _status.value = _status.value.copy(
                    busy = true,
                    error = null,
                    countdown = if (showCountdown && _status.value.selfTimer > 0) _status.value.selfTimer else null,
                )
            } else {
                _status.value = _status.value.copy(error = null)
            }
            val ticker = if (showCountdown && _status.value.selfTimer > 0) {
                scope.launch {
                    var left = _status.value.selfTimer
                    while (left > 0 && isActive) {
                        _status.value = _status.value.copy(countdown = left)
                        delay(1000)
                        left -= 1
                    }
                }
            } else {
                null
            }
            try {
                val next = withContext(Dispatchers.IO) { block() }
                val interval = _status.value
                _status.value = next.copy(
                    busy = false,
                    countdown = null,
                    error = null,
                    intervalRunning = interval.intervalRunning,
                    intervalTaken = interval.intervalTaken,
                    intervalRemaining = interval.intervalRemaining,
                    intervalWaitSeconds = interval.intervalWaitSeconds,
                )
            } catch (error: Exception) {
                _status.value = _status.value.copy(
                    busy = false,
                    countdown = null,
                    error = error.message ?: "The camera request failed.",
                )
            } finally {
                ticker?.cancel()
            }
        }
    }

    private fun startSimulatorLoop(sim: Simulator) {
        liveJob = scope.launch {
            while (isActive) {
                _frame.value = sim.frame()
                _status.value = sim.snapshot().copy(busy = _status.value.busy, countdown = _status.value.countdown, error = _status.value.error)
                delay(140)
            }
        }
    }

    private fun startLiveview(camera: SonyClient) {
        liveJob = scope.launch {
            try {
                val result = camera.call("startLiveview")
                val url = (result as? JSONArray)?.optString(0).orEmpty()
                if (url.isBlank()) throw SonyCameraException("The camera did not return a live view address.")
                camera.openLiveview(url).use { response ->
                    val input = response.body!!.byteStream()
                    var buffer = ByteArray(0)
                    val chunk = ByteArray(16 * 1024)
                    while (isActive) {
                        val read = input.read(chunk)
                        if (read <= 0) break
                        buffer += chunk.copyOf(read)
                        val (packets, rest) = LiveviewParser.takePackets(buffer)
                        buffer = rest
                        packets.lastOrNull { it.jpeg != null }?.jpeg?.let { _frame.value = it }
                        if (buffer.size > 2_000_000) buffer = ByteArray(0)
                    }
                }
            } catch (error: Exception) {
                if (isActive) {
                    _status.value = _status.value.copy(error = error.message ?: "Live view stopped.")
                }
            }
        }
    }

    private fun startPolling(camera: SonyClient) {
        pollJob = scope.launch {
            while (isActive) {
                runCatching {
                    val event = try {
                        camera.call("getEvent", JSONArray().put(false), version = "1.2", timeoutMs = 4000)
                    } catch (_: Exception) {
                        camera.call("getEvent", JSONArray().put(false), version = "1.0", timeoutMs = 4000)
                    }
                    _status.update { current ->
                        applyEvent(current, event).copy(
                            busy = current.busy,
                            countdown = current.countdown,
                            error = current.error,
                            captures = current.captures,
                        )
                    }
                }
                delay(700)
            }
        }
    }

    private fun readIdentity(camera: SonyClient, status: CameraStatus): CameraStatus {
        return try {
            val info = camera.call("getApplicationInfo") as? JSONArray
            status.copy(
                model = info?.optString(0).orEmpty().ifBlank { status.model },
            )
        } catch (_: Exception) {
            status
        }
    }

    private fun refresh(camera: SonyClient, status: CameraStatus): CameraStatus {
        var next = status
        next = readPair(camera, "getAvailableShootMode", next) { s, current, _ -> s.copy(shootMode = current.ifBlank { s.shootMode }) }
        next = readPair(camera, "getAvailableExposureMode", next) { s, current, options -> s.copy(exposureMode = current, exposureModes = options) }
        next = readPair(camera, "getAvailableIsoSpeedRate", next) { s, current, options -> s.copy(iso = current, isos = options) }
        next = readPair(camera, "getAvailableShutterSpeed", next) { s, current, options -> s.copy(shutter = current, shutters = options) }
        next = readPair(camera, "getAvailableFNumber", next) { s, current, options -> s.copy(aperture = current, apertures = options) }
        next = readWhiteBalance(camera, next)
        next = readPair(camera, "getAvailableFocusMode", next) { s, current, options -> s.copy(focusMode = current, focusModes = options) }
        next = readSelfTimer(camera, next)
        next = readPair(camera, "getAvailableFlashMode", next) { s, current, options -> s.copy(flashMode = current, flashModes = options) }
        next = readDrive(camera, next)
        next = readMovieFileFormat(camera, next)
        next = readPair(camera, "getAvailableMovieQuality", next) { s, current, options -> s.copy(movieQuality = current, movieQualities = options) }
        next = readPair(camera, "getAvailableWirelessFlashSetting", next) { s, current, options -> s.copy(wirelessFlash = current, wirelessFlashes = options) }
        next = readEv(camera, next)
        next = readProgramShift(camera, next)
        next = readApis(camera, next)
        return next
    }

    private fun readPair(
        camera: SonyClient,
        method: String,
        status: CameraStatus,
        apply: (CameraStatus, String, List<String>) -> CameraStatus,
    ): CameraStatus {
        return try {
            val result = camera.call(method) as? JSONArray ?: return status
            val current = result.optString(0)
            val options = jsonStrings(result.optJSONArray(1))
            if (current.isBlank() && options.isEmpty()) status else apply(status, current.ifBlank { statusValue(status, method) }, options)
        } catch (_: Exception) {
            status
        }
    }

    private fun statusValue(status: CameraStatus, method: String): String = when (method) {
        "getAvailableExposureMode" -> status.exposureMode
        "getAvailableIsoSpeedRate" -> status.iso
        "getAvailableShutterSpeed" -> status.shutter
        "getAvailableFNumber" -> status.aperture
        "getAvailableFocusMode" -> status.focusMode
        "getAvailableFlashMode" -> status.flashMode
        "getAvailableMovieQuality" -> status.movieQuality
        "getAvailableWirelessFlashSetting" -> status.wirelessFlash
        else -> ""
    }

    private fun readWhiteBalance(camera: SonyClient, status: CameraStatus): CameraStatus {
        return try {
            val result = camera.call("getAvailableWhiteBalance") as? JSONArray ?: return status
            val currentObject = result.optJSONObject(0)
            val current = currentObject?.optString("whiteBalanceMode").orEmpty()
            val kelvin = WhiteBalance.kelvinOrNull(currentObject?.optInt("colorTemperature", -1) ?: -1)
            val options = mutableListOf<String>()
            var range: ColorTemperatureRange? = null
            val array = result.optJSONArray(1)
            if (array != null) {
                for (i in 0 until array.length()) {
                    val row = array.optJSONObject(i) ?: continue
                    val mode = row.optString("whiteBalanceMode")
                    if (mode.isNotBlank()) options += mode
                    if (mode == "Color Temperature") {
                        val temperatures = row.optJSONArray("colorTemperatureRange")
                        if (temperatures != null && temperatures.length() >= 3) {
                            range = WhiteBalance.parseRange(
                                temperatures.optInt(0),
                                temperatures.optInt(1),
                                temperatures.optInt(2),
                            )
                        }
                    }
                }
            }
            status.copy(
                whiteBalance = current.ifBlank { status.whiteBalance },
                whiteBalances = options.ifEmpty { status.whiteBalances },
                colorTemperature = kelvin ?: status.colorTemperature,
                colorTemperatureMin = range?.min ?: 0,
                colorTemperatureMax = range?.max ?: 0,
                colorTemperatureStep = range?.step ?: status.colorTemperatureStep,
            )
        } catch (_: Exception) {
            status
        }
    }

    private fun readSelfTimer(camera: SonyClient, status: CameraStatus): CameraStatus {
        return try {
            val result = camera.call("getAvailableSelfTimer") as? JSONArray ?: return status
            val options = mutableListOf<String>()
            val array = result.optJSONArray(1)
            if (array != null) {
                for (i in 0 until array.length()) options += array.optInt(i).toString()
            }
            status.copy(selfTimer = result.optInt(0, status.selfTimer), selfTimers = options)
        } catch (_: Exception) {
            status
        }
    }

    private fun readMovieFileFormat(camera: SonyClient, status: CameraStatus): CameraStatus {
        try {
            val parsed = movieFileFormatsFromResult(camera.call("getAvailableMovieFileFormat"))
            if (parsed.second.isNotEmpty() || parsed.first.isNotBlank()) {
                return status.copy(
                    movieFileFormat = parsed.first.ifBlank { status.movieFileFormat },
                    movieFileFormats = parsed.second.ifEmpty { status.movieFileFormats },
                )
            }
        } catch (_: Exception) {
            // Fall through to the supported-format reads when the body skips the available list.
        }
        return try {
            val supported = movieFileFormatsFromResult(camera.call("getSupportedMovieFileFormat"))
            val current = movieFileFormatsFromResult(camera.call("getMovieFileFormat"))
            status.copy(
                movieFileFormat = current.first.ifBlank { status.movieFileFormat },
                movieFileFormats = supported.second.ifEmpty { status.movieFileFormats },
            )
        } catch (_: Exception) {
            status
        }
    }

    private fun readDrive(camera: SonyClient, status: CameraStatus): CameraStatus {
        return try {
            val result = camera.call("getAvailableContShootingMode") as? JSONArray ?: return status
            val row = result.optJSONObject(0) ?: return status
            status.copy(
                driveMode = row.optString("contShootingMode", status.driveMode),
                driveModes = jsonStrings(row.optJSONArray("candidate")),
            )
        } catch (_: Exception) {
            status
        }
    }

    private fun readEv(camera: SonyClient, status: CameraStatus): CameraStatus {
        return try {
            val result = camera.call("getAvailableExposureCompensation") as? JSONArray ?: return status
            status.copy(
                ev = result.optInt(0, status.ev),
                evMax = result.optInt(1, status.evMax),
                evMin = result.optInt(2, status.evMin),
                evStep = result.optInt(3, status.evStep).coerceAtLeast(1),
            )
        } catch (_: Exception) {
            status
        }
    }

    private fun readProgramShift(camera: SonyClient, status: CameraStatus): CameraStatus {
        return try {
            val result = camera.call("getSupportedProgramShift") as? JSONArray ?: return status
            status.copy(programShiftMax = result.optInt(0), programShiftMin = result.optInt(1))
        } catch (_: Exception) {
            status
        }
    }

    private fun readApis(camera: SonyClient, status: CameraStatus): CameraStatus {
        return try {
            val result = camera.call("getAvailableApiList") as? JSONArray ?: return status
            status.copy(availableApis = jsonStrings(result.optJSONArray(0)))
        } catch (_: Exception) {
            status
        }
    }

    private fun applyEvent(status: CameraStatus, event: Any?): CameraStatus {
        val array = event as? JSONArray ?: return status
        var next = status
        for (i in 0 until array.length()) {
            val row = array.optJSONObject(i) ?: continue
            when (row.optString("type")) {
                "availableApiList" -> {
                    val names = jsonStrings(row.optJSONArray("names")).ifEmpty {
                        jsonStrings(row.optJSONArray("availableApiList"))
                    }
                    if (names.isNotEmpty()) next = next.copy(availableApis = names)
                }
                "cameraStatus" -> {
                    val value = row.optString("cameraStatus")
                    next = next.copy(cameraStatus = value, recording = value == "MovieRecording")
                }
                "shootMode" -> next = next.copy(shootMode = row.optString("currentShootMode", next.shootMode))
                "exposureMode" -> next = next.copy(
                    exposureMode = row.optString("currentExposureMode", next.exposureMode),
                    exposureModes = jsonStrings(row.optJSONArray("exposureModeCandidates")).ifEmpty { next.exposureModes },
                )
                "isoSpeedRate" -> next = next.copy(
                    iso = row.optString("currentIsoSpeedRate", next.iso),
                    isos = jsonStrings(row.optJSONArray("isoSpeedRateCandidates")).ifEmpty { next.isos },
                )
                "shutterSpeed" -> next = next.copy(
                    shutter = row.optString("currentShutterSpeed", next.shutter),
                    shutters = jsonStrings(row.optJSONArray("shutterSpeedCandidates")).ifEmpty { next.shutters },
                )
                "fNumber" -> next = next.copy(
                    aperture = row.optString("currentFNumber", next.aperture),
                    apertures = jsonStrings(row.optJSONArray("fNumberCandidates")).ifEmpty { next.apertures },
                )
                "exposureCompensation" -> next = next.copy(
                    ev = row.optInt("currentExposureCompensation", next.ev),
                    evMin = row.optInt("minExposureCompensation", next.evMin),
                    evMax = row.optInt("maxExposureCompensation", next.evMax),
                    evStep = row.optInt("stepIndexOfExposureCompensation", next.evStep).coerceAtLeast(1),
                )
                "whiteBalance" -> next = next.copy(
                    whiteBalance = row.optString("currentWhiteBalanceMode", next.whiteBalance),
                    colorTemperature = WhiteBalance.kelvinOrNull(row.optInt("currentColorTemperature", -1))
                        ?: next.colorTemperature,
                )
                "focusMode" -> next = next.copy(
                    focusMode = row.optString("currentFocusMode", next.focusMode),
                    focusModes = jsonStrings(row.optJSONArray("focusModeCandidates")).ifEmpty { next.focusModes },
                )
                "selfTimer" -> next = next.copy(selfTimer = row.optInt("currentSelfTimer", next.selfTimer))
                "flashMode" -> next = next.copy(
                    flashMode = row.optString("currentFlashMode", next.flashMode),
                    flashModes = jsonStrings(row.optJSONArray("flashModeCandidates")).ifEmpty { next.flashModes },
                )
                "contShootingMode" -> next = next.copy(
                    driveMode = row.optString("currentContShootingMode", next.driveMode),
                    driveModes = jsonStrings(row.optJSONArray("contShootingModeCandidates")).ifEmpty { next.driveModes },
                )
                "movieQuality" -> next = next.copy(
                    movieQuality = row.optString("currentMovieQuality", next.movieQuality),
                    movieQualities = jsonStrings(row.optJSONArray("movieQualityCandidates")).ifEmpty { next.movieQualities },
                )
                "movieFileFormat" -> next = next.copy(
                    movieFileFormat = row.optString("movieFileFormat", row.optString("currentMovieFileFormat", next.movieFileFormat)),
                    movieFileFormats = jsonStrings(row.optJSONArray("candidate")).ifEmpty { next.movieFileFormats },
                )
                "focusStatus" -> next = next.copy(focusStatus = row.optString("focusStatus"))
                "recordingTime" -> {
                    val seconds = row.optInt("recordingTime", -1)
                    if (seconds >= 0) next = next.copy(recordingSeconds = seconds)
                }
                "batteryInfo" -> {
                    val info = row.optJSONArray("batteryInfo")?.optJSONObject(0) ?: row
                    val numer = info.optInt("levelNumer", -1)
                    val denom = info.optInt("levelDenom", -1)
                    if (numer >= 0 && denom > 0) next = next.copy(batteryPercent = (numer * 100) / denom)
                }
                "zoomInformation" -> next = next.copy(
                    zoomPosition = if (row.has("zoomPosition")) row.optInt("zoomPosition") else next.zoomPosition,
                    zoomNumberBox = if (row.has("zoomNumberBox")) row.optInt("zoomNumberBox") else next.zoomNumberBox,
                )
            }
        }
        return next
    }

    private fun storePostview(camera: SonyClient, result: Any?, persist: Boolean = false): String? {
        val urls = mutableListOf<String>()
        val array = result as? JSONArray
        val first = array?.opt(0)
        when (first) {
            is String -> urls += first
            is JSONArray -> for (i in 0 until first.length()) urls += first.optString(i)
        }
        val url = urls.firstOrNull { it.isNotBlank() } ?: return null
        val jpeg = camera.fetch(url)
        _frame.value = jpeg
        val shot = CaptureShot(System.currentTimeMillis().toString(), jpeg)
        _status.value = _status.value.copy(captures = listOf(shot) + _status.value.captures.take(15))
        return if (persist) saveRemoteStill(jpeg) else null
    }

    private fun preferOriginalPostview(camera: SonyClient) {
        if (!_status.value.availableApis.contains("setPostviewImageSize")) return
        try {
            var wanted = "Original"
            if (_status.value.availableApis.contains("getAvailablePostviewImageSize")) {
                val result = camera.call("getAvailablePostviewImageSize") as? JSONArray
                val listed = mutableListOf<String>()
                val candidates = result?.optJSONArray(1)
                if (candidates != null) {
                    for (i in 0 until candidates.length()) listed += candidates.optString(i)
                }
                wanted = when {
                    listed.contains("Original") -> "Original"
                    listed.contains("2M") -> "2M"
                    listed.isNotEmpty() -> listed[0]
                    else -> wanted
                }
            }
            camera.call("setPostviewImageSize", JSONArray().put(wanted))
        } catch (_: Exception) {
            // Keep the camera's current postview size if that command is refused.
        }
    }

    private fun saveRemoteStill(jpeg: ByteArray): String {
        val name = remoteStillFileName(System.currentTimeMillis().toString())
        TransferStore.save(context, name, "image/jpeg", jpeg)
        return name
    }

    private fun bindCameraNetwork() {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return
        @Suppress("DEPRECATION")
        val wifi = cameraNetwork ?: manager.allNetworks.firstOrNull { network ->
            val caps = manager.getNetworkCapabilities(network)
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        } ?: return
        manager.bindProcessToNetwork(wifi)
        http = http.newBuilder().socketFactory(wifi.socketFactory).build()
    }

    private fun unbindNetwork() {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return
        manager.bindProcessToNetwork(null as Network?)
        http = OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    private fun jsonStrings(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val value = array.optString(i)
                if (value.isNotBlank()) add(value)
            }
        }
    }
}
