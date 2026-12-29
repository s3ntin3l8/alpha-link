package dev.alpharemote.app.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.alpharemote.app.RemoteViewModel
import dev.alpharemote.app.camera.CameraStatus
import dev.alpharemote.app.camera.LocationLinkStatus

@Composable
fun RemoteApp(viewModel: RemoteViewModel) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    val frame by viewModel.frame.collectAsStateWithLifecycle()
    val location by viewModel.location.collectAsStateWithLifecycle()
    var pendingScan by remember { mutableStateOf(false) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        val blocked = granted.any { (permission, ok) ->
            !ok && permission != Manifest.permission.POST_NOTIFICATIONS
        }
        if (pendingScan && !blocked) viewModel.scanForLocationCamera()
        pendingScan = false
    }
    val scan = {
        pendingScan = true
        permissions.launch(locationPermissions())
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        if (!status.connected) {
            ConnectScreen(
                status = status,
                location = location,
                onConnect = viewModel::connectCamera,
                onSimulator = viewModel::connectSimulator,
                onScanLocation = scan,
                onConnectLocation = viewModel::connectLocationCamera,
                onStopLocation = viewModel::stopLocationLink,
            )
        } else {
            RemoteScreen(
                status = status,
                frame = frame,
                location = location,
                onDisconnect = viewModel::disconnect,
                onSetting = viewModel::setSetting,
                onHalfPress = viewModel::halfPress,
                onTouchFocus = viewModel::touchFocus,
                onCapture = viewModel::capture,
                onBulb = viewModel::setBulb,
                onBurst = viewModel::setBurst,
                onRecording = viewModel::setRecording,
                onScanLocation = scan,
                onConnectLocation = viewModel::connectLocationCamera,
                onStopLocation = viewModel::stopLocationLink,
            )
        }
    }
}

private fun locationPermissions(): Array<String> {
    val permissions = mutableListOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    )
    if (Build.VERSION.SDK_INT >= 31) {
        permissions += Manifest.permission.BLUETOOTH_SCAN
        permissions += Manifest.permission.BLUETOOTH_CONNECT
    }
    if (Build.VERSION.SDK_INT >= 33) {
        permissions += Manifest.permission.POST_NOTIFICATIONS
    }
    return permissions.toTypedArray()
}

@Composable
internal fun ConnectScreen(
    status: CameraStatus,
    location: LocationLinkStatus,
    onConnect: (String) -> Unit,
    onSimulator: () -> Unit,
    onScanLocation: () -> Unit,
    onConnectLocation: (String, Boolean) -> Unit,
    onStopLocation: () -> Unit,
) {
    var host by remember { mutableStateOf("192.168.122.1") }
    var connecting by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(status.error, status.connected) {
        if (status.error != null || status.connected) connecting = false
    }
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(28.dp))
        Text("A7R III REMOTE", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Text("Frame and shoot from the phone.", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Join the camera Wi-Fi first. On the body: MENU, Network, Ctrl w/ Smartphone, Connection. Then enter the address shown with the SSID.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = host,
            onValueChange = { host = it },
            label = { Text("Camera address") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        status.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            onClick = {
                connecting = true
                onConnect(host)
            },
            enabled = !connecting,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            if (connecting) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else Text("Connect to camera")
        }
        OutlinedButton(
            onClick = onSimulator,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text("Open the simulator")
        }
        Text(
            "The simulator is labeled on the live view and does not fire a real shutter.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LocationPanel(
            status = location,
            onScan = onScanLocation,
            onConnect = onConnectLocation,
            onStop = onStopLocation,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RemoteScreen(
    status: CameraStatus,
    frame: ByteArray?,
    location: LocationLinkStatus,
    onDisconnect: () -> Unit,
    onSetting: (String, String) -> Unit,
    onHalfPress: (Boolean) -> Unit,
    onTouchFocus: (Float, Float) -> Unit,
    onCapture: () -> Unit,
    onBulb: (Boolean) -> Unit,
    onBurst: (Boolean) -> Unit,
    onRecording: (Boolean) -> Unit,
    onScanLocation: () -> Unit,
    onConnectLocation: (String, Boolean) -> Unit,
    onStopLocation: () -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                if (status.simulator) "SIMULATOR" else "REMOTE",
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelMedium,
                            )
                            Text(status.model, style = MaterialTheme.typography.titleMedium)
                        }
                    },
                    actions = {
                        OutlinedButton(onClick = onDisconnect, modifier = Modifier.padding(end = 8.dp)) { Text("Disconnect") }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                    ),
                )
                Text(
                    listOfNotNull(
                        statusLabel(status.cameraStatus),
                        status.batteryPercent?.let { "$it%" },
                        status.focusStatus,
                        if (status.recording) "REC ${status.recordingSeconds}s" else null,
                    ).joinToString("  ·  "),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                status.error?.let {
                    Text(
                        it,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
    ) { padding ->
        BoxWithConstraints(Modifier.padding(padding).fillMaxSize()) {
            val wide = maxWidth >= 720.dp
            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1.2f).fillMaxHeight()) {
                        LivePane(status, frame, onTouchFocus, Modifier.weight(1f).fillMaxWidth())
                        ShutterBar(status, onSetting, onHalfPress, onCapture, onBulb, onBurst, onRecording)
                    }
                    ControlPane(status, location, onSetting, onScanLocation, onConnectLocation, onStopLocation, Modifier.width(340.dp).fillMaxHeight())
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    LivePane(status, frame, onTouchFocus, Modifier.fillMaxWidth().height(240.dp))
                    ShutterBar(status, onSetting, onHalfPress, onCapture, onBulb, onBurst, onRecording)
                    ControlPane(status, location, onSetting, onScanLocation, onConnectLocation, onStopLocation, Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun LivePane(
    status: CameraStatus,
    frame: ByteArray?,
    onTouchFocus: (Float, Float) -> Unit,
    modifier: Modifier,
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val bitmap = remember(frame) {
        frame?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
    }
    Box(
        modifier
            .background(Color.Black)
            .onSizeChanged { size = it }
            .pointerInput(status.canTouchAf) {
                detectTapGestures { offset ->
                    if (!status.canTouchAf || size.width == 0 || size.height == 0) return@detectTapGestures
                    onTouchFocus(offset.x / size.width * 100f, offset.y / size.height * 100f)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(bitmap, contentDescription = "Camera live view", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        } else {
            Text("Waiting for live view", color = Color.White)
        }
        if (status.canTouchAf) {
            Text(
                "Tap to focus",
                modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp),
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

@Composable
private fun ShutterBar(
    status: CameraStatus,
    onSetting: (String, String) -> Unit,
    onHalfPress: (Boolean) -> Unit,
    onCapture: () -> Unit,
    onBulb: (Boolean) -> Unit,
    onBurst: (Boolean) -> Unit,
    onRecording: (Boolean) -> Unit,
) {
    val hold = status.bulbReady || status.burstReady
    val latest = rememberUpdatedState(status)
    val halfPress = rememberUpdatedState(onHalfPress)
    val capture = rememberUpdatedState(onCapture)
    val bulb = rememberUpdatedState(onBulb)
    val burst = rememberUpdatedState(onBurst)
    val recording = rememberUpdatedState(onRecording)
    Row(
        Modifier.fillMaxWidth().padding(12.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outline), RoundedCornerShape(20.dp))
                .semantics {
                    role = Role.Button
                    contentDescription = "Hold to focus"
                }
                .pointerInput(status.busy) {
                    detectTapGestures(
                        onPress = {
                            if (!latest.value.busy) {
                                halfPress.value(true)
                                tryAwaitRelease()
                                halfPress.value(false)
                            }
                        },
                    )
                }
                .padding(horizontal = 18.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "Focus",
                color = if (status.busy) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                else MaterialTheme.colorScheme.primary,
            )
        }
        val label = when {
            status.countdown != null -> status.countdown.toString()
            status.shootMode == "movie" && status.recording -> "Stop"
            status.shootMode == "movie" -> "Rec"
            hold && status.cameraStatus == "StillCapturing" -> "Release"
            hold && status.bulbReady -> "Hold"
            hold -> "Burst"
            status.selfTimer > 0 -> "${status.selfTimer}s"
            else -> "Shoot"
        }
        Box(
            Modifier
                .size(84.dp)
                .background(MaterialTheme.colorScheme.primary, CircleShape)
                .semantics {
                    role = Role.Button
                    contentDescription = label
                }
                .pointerInput(status.shootMode, hold, status.busy, status.recording) {
                    detectTapGestures(
                        onPress = {
                            val current = latest.value
                            val holding = current.bulbReady || current.burstReady
                            if (holding) {
                                if (current.bulbReady) bulb.value(true) else burst.value(true)
                                tryAwaitRelease()
                                if (current.bulbReady) bulb.value(false) else burst.value(false)
                            } else if (!current.busy) {
                                if (current.shootMode == "movie") recording.value(!current.recording)
                                else capture.value()
                            }
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(label, color = MaterialTheme.colorScheme.onPrimary)
        }
        OutlinedButton(
            onClick = { onSetting("shootMode", if (status.shootMode == "movie") "still" else "movie") },
            enabled = !status.busy,
        ) { Text(if (status.shootMode == "movie") "Still" else "Movie") }
    }
}

@Composable
private fun ControlPane(
    status: CameraStatus,
    location: LocationLinkStatus,
    onSetting: (String, String) -> Unit,
    onScanLocation: () -> Unit,
    onConnectLocation: (String, Boolean) -> Unit,
    onStopLocation: () -> Unit,
    modifier: Modifier,
) {
    val enabled = !status.busy
    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Readout("Mode", status.exposureMode)
            Readout("Shutter", status.shutter)
            Readout("Lens", "f/${status.aperture}")
            Readout("ISO", status.iso)
        }
        Spacer(Modifier.height(8.dp))
        ChoiceRow("Exposure mode", status.exposureMode, status.exposureModes, enabled) { onSetting("exposureMode", it) }
        SteppedSlider("Shutter speed", status.shutter, status.shutters, enabled) { onSetting("shutter", it) }
        SteppedSlider("Aperture", status.aperture, status.apertures, enabled) { onSetting("aperture", it) }
        SteppedSlider("ISO", status.iso, status.isos, enabled) { onSetting("iso", it) }
        IntSlider(
            label = "Compensation",
            value = status.ev,
            min = status.evMin,
            max = status.evMax,
            enabled = enabled,
            valueLabel = compensationLabel(status.ev),
        ) { onSetting("ev", it.toString()) }
        ChoiceRow("White balance", status.whiteBalance, status.whiteBalances, enabled) { onSetting("whiteBalance", it) }
        ChoiceRow("Focus mode", status.focusMode, status.focusModes, enabled) { onSetting("focusMode", it) }
        ChoiceRow("Drive mode", status.driveMode, status.driveModes, enabled) { onSetting("driveMode", it) }
        SteppedSlider("Self-timer", status.selfTimer.toString(), status.selfTimers, enabled) { onSetting("selfTimer", it) }
        ChoiceRow("Flash", status.flashMode, status.flashModes, enabled) { onSetting("flashMode", it) }
        ChoiceRow("Wireless flash", status.wirelessFlash, status.wirelessFlashes, enabled) { onSetting("wirelessFlash", it) }
        SteppedSlider("Movie quality", status.movieQuality, status.movieQualities, enabled) { onSetting("movieQuality", it) }
        if (status.showProgramShift) {
            IntSlider(
                label = "Program shift",
                value = status.programShift,
                min = status.programShiftMin,
                max = status.programShiftMax,
                enabled = enabled,
                valueLabel = signed(status.programShift),
            ) { onSetting("programShift", it.toString()) }
        }
        LocationPanel(
            status = location,
            onScan = onScanLocation,
            onConnect = onConnectLocation,
            onStop = onStopLocation,
        )
        Text(
            "Sliders step through the values the camera currently allows. A control stays hidden until the body lists it.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 12.dp),
        )
    }
}

@Composable
private fun Readout(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun compensationLabel(index: Int): String = signed(index)

private fun signed(value: Int): String = if (value > 0) "+$value" else value.toString()

private fun statusLabel(status: String): String = when (status) {
    "StillCapturing" -> "Capturing"
    "StillSaving" -> "Saving"
    "MovieRecording" -> "Recording"
    "IDLE" -> "Ready"
    else -> status
}
