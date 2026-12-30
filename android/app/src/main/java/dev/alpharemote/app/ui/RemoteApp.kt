package dev.alpharemote.app.ui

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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import dev.alpharemote.app.ui.theme.PlexMono
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.alpharemote.app.RemoteViewModel
import dev.alpharemote.app.camera.CameraPreset
import dev.alpharemote.app.camera.CameraStatus
import dev.alpharemote.app.camera.LocationLinkStatus

@Composable
fun RemoteApp(viewModel: RemoteViewModel) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    val frame by viewModel.frame.collectAsStateWithLifecycle()
    val location by viewModel.location.collectAsStateWithLifecycle()
    val linkMessage by viewModel.linkMessage.collectAsStateWithLifecycle()
    val linkError by viewModel.linkError.collectAsStateWithLifecycle()
    val pendingWifi by viewModel.pendingWifi.collectAsStateWithLifecycle()
    val savedCamera by viewModel.savedCamera.collectAsStateWithLifecycle()
    val presets by viewModel.presets.collectAsStateWithLifecycle()
    val pendingHost by viewModel.pendingHost.collectAsStateWithLifecycle()
    var pendingScan by remember { mutableStateOf(false) }
    var gridOn by remember { mutableStateOf(false) }
    var highlightsOn by remember { mutableStateOf(false) }
    var reviewOpen by remember { mutableStateOf(false) }
    var lastSavedStill by remember { mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(status.savedStill, status.intervalRunning) {
        val saved = status.savedStill
        if (saved != null && saved != lastSavedStill && !status.intervalRunning) {
            reviewOpen = true
        }
        lastSavedStill = saved
        if (!status.connected) reviewOpen = false
    }
    var scanningQr by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val nfcAdapter = remember { android.nfc.NfcAdapter.getDefaultAdapter(context) }
    val joinPermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        val blocked = granted.any { (permission, ok) ->
            !ok && permission != Manifest.permission.ACCESS_COARSE_LOCATION
        }
        if (blocked) {
            viewModel.clearPendingWifi()
            viewModel.reportLinkError("Nearby Wi-Fi access is needed to join the camera.")
        } else {
            viewModel.joinPendingWifi(pendingHost)
        }
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) scanningQr = true
        else viewModel.reportLinkError("Camera access is needed to scan the QR code.")
    }
    var pendingDownload by remember { mutableStateOf<Pair<List<String>, String>?>(null) }
    var pendingCapture by remember { mutableStateOf(false) }
    val storagePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val pending = pendingDownload
        val capture = pendingCapture
        pendingDownload = null
        pendingCapture = false
        if (granted && pending != null) viewModel.downloadCardItems(pending.first, pending.second)
        else if (granted && capture) viewModel.capture()
        else if (!granted) viewModel.reportError("Storage access is needed to save pictures on this Android version.")
    }
    val downloadCardItems = { ids: List<String>, size: String ->
        if (ids.isNotEmpty()) {
            if (android.os.Build.VERSION.SDK_INT <= 28) {
                pendingDownload = ids to size
                storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                viewModel.downloadCardItems(ids, size)
            }
        }
    }
    androidx.compose.runtime.LaunchedEffect(pendingWifi) {
        if (pendingWifi == null || status.connected) return@LaunchedEffect
        scanningQr = false
        val needed = wifiJoinPermissions().filter {
            androidx.core.content.ContextCompat.checkSelfPermission(context, it) != android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (needed.isEmpty()) viewModel.joinPendingWifi(pendingHost)
        else joinPermissions.launch(needed.toTypedArray())
    }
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
        if (scanningQr && !status.connected) {
            QrScanner(
                onCode = viewModel::offerQr,
                onCancel = { scanningQr = false },
            )
        } else if (!status.connected) {
            ConnectScreen(
                status = status,
                location = location,
                linkMessage = linkMessage,
                linkError = linkError,
                nfcHint = nfcHint(nfcAdapter),
                savedSsid = savedCamera?.ssid,
                onReconnect = { host -> viewModel.reconnectSaved(host) },
                onForgetCamera = viewModel::forgetSavedCamera,
                onScanQr = {
                    val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.CAMERA,
                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                    if (granted) scanningQr = true else cameraPermission.launch(Manifest.permission.CAMERA)
                },
                onConnect = viewModel::connectCamera,
                onTransfer = viewModel::connectTransfer,
                onSimulator = viewModel::connectSimulator,
                onTransferSimulator = viewModel::connectTransferSimulator,
                onScanLocation = scan,
                onConnectLocation = viewModel::connectLocationCamera,
                onStopLocation = viewModel::stopLocationLink,
            )
        } else if (status.transfer) {
            TransferScreen(
                status = status,
                onDisconnect = viewModel::disconnect,
                onRefresh = viewModel::refreshCard,
                onDownload = downloadCardItems,
            )
        } else {
            RemoteScreen(
                status = status,
                frame = frame,
                location = location,
                presets = presets,
                gridOn = gridOn,
                highlightsOn = highlightsOn,
                reviewOpen = reviewOpen,
                onToggleGrid = { gridOn = !gridOn },
                onToggleHighlights = { highlightsOn = !highlightsOn },
                onReview = { reviewOpen = true },
                onCloseReview = { reviewOpen = false },
                onDisconnect = viewModel::disconnect,
                onSetting = viewModel::setSetting,
                onSavePreset = viewModel::savePreset,
                onApplyPreset = viewModel::applyPreset,
                onOverwritePreset = viewModel::overwritePreset,
                onDeletePreset = viewModel::deletePreset,
                onHalfPress = viewModel::halfPress,
                onTouchFocus = viewModel::touchFocus,
                onZoom = viewModel::zoom,
                onCapture = {
                    if (android.os.Build.VERSION.SDK_INT <= 28 &&
                        androidx.core.content.ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.WRITE_EXTERNAL_STORAGE,
                        ) != android.content.pm.PackageManager.PERMISSION_GRANTED
                    ) {
                        pendingCapture = true
                        storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    } else {
                        viewModel.capture()
                    }
                },
                onBulb = viewModel::setBulb,
                onBurst = viewModel::setBurst,
                onRecording = viewModel::setRecording,
                onStartInterval = viewModel::startInterval,
                onStopInterval = viewModel::stopInterval,
                onScanLocation = scan,
                onConnectLocation = viewModel::connectLocationCamera,
                onStopLocation = viewModel::stopLocationLink,
            )
        }
    }
}

private fun wifiJoinPermissions(): List<String> {
    return if (Build.VERSION.SDK_INT >= 33) {
        listOf(Manifest.permission.NEARBY_WIFI_DEVICES)
    } else {
        listOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }
}

private fun nfcHint(adapter: android.nfc.NfcAdapter?): String {
    return when {
        adapter == null -> "This phone has no NFC. Scan the QR code, or join the camera Wi-Fi and connect."
        !adapter.isEnabled -> "Turn on NFC, then touch the phone to the camera N mark. The camera should be in shooting mode."
        else -> "Or touch the phone to the camera N mark. The camera should be in shooting mode, with Ctrl w/ Smartphone on."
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
    onTransfer: (String) -> Unit = {},
    onSimulator: () -> Unit,
    onTransferSimulator: () -> Unit = {},
    onScanLocation: () -> Unit,
    onConnectLocation: (String, Boolean) -> Unit,
    onStopLocation: () -> Unit,
    linkMessage: String? = null,
    linkError: String? = null,
    nfcHint: String = "Or touch the phone to the camera N mark. The camera should be in shooting mode, with Ctrl w/ Smartphone on.",
    onScanQr: () -> Unit = {},
    savedSsid: String? = null,
    onReconnect: (String) -> Unit = {},
    onForgetCamera: () -> Unit = {},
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
            "On the body: MENU, Network, Ctrl w/ Smartphone, Connection. Scan the QR code, or touch the phone to the N mark. Picture transfer is a separate camera mode: MENU, Network, Send to Smartphone.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            onClick = onScanQr,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text("Scan the QR code")
        }
        if (!savedSsid.isNullOrBlank()) {
            Button(
                onClick = {
                    connecting = true
                    onReconnect(host)
                },
                enabled = !connecting,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Text("Reconnect to $savedSsid")
            }
            OutlinedButton(
                onClick = onForgetCamera,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Text("Forget this camera")
            }
        }
        Text(
            nfcHint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        linkMessage?.let { Text(it, color = MaterialTheme.colorScheme.onSurface) }
        linkError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Text(
            "If the phone is already on the camera Wi-Fi, enter the address shown with the SSID.",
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
            onClick = {
                connecting = true
                onTransfer(host)
            },
            enabled = !connecting,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text("Transfer pictures from the card")
        }
        OutlinedButton(
            onClick = onSimulator,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text("Open the simulator")
        }
        OutlinedButton(
            onClick = onTransferSimulator,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text("Open the transfer simulator")
        }
        Text(
            "The simulators are labeled and do not talk to the camera. Card transfer needs Send to Smartphone, not Ctrl w/ Smartphone.",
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
    presets: List<CameraPreset> = emptyList(),
    gridOn: Boolean = false,
    highlightsOn: Boolean = false,
    reviewOpen: Boolean = false,
    onToggleGrid: () -> Unit = {},
    onToggleHighlights: () -> Unit = {},
    onReview: () -> Unit = {},
    onCloseReview: () -> Unit = {},
    onSavePreset: (String) -> Unit = {},
    onApplyPreset: (CameraPreset) -> Unit = {},
    onOverwritePreset: (String) -> Unit = {},
    onDeletePreset: (String) -> Unit = {},
    onHalfPress: (Boolean) -> Unit,
    onTouchFocus: (Float, Float) -> Unit,
    onZoom: (String, String) -> Unit,
    onCapture: () -> Unit,
    onBulb: (Boolean) -> Unit,
    onBurst: (Boolean) -> Unit,
    onRecording: (Boolean) -> Unit,
    onStartInterval: (Int, Int) -> Unit,
    onStopInterval: () -> Unit,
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
                status.savedStill?.let {
                    Text(
                        "Saved $it to Pictures/Alpha Remote.",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
    ) { padding ->
        val lastStill = status.captures.firstOrNull()
        Box(Modifier.padding(padding).fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 720.dp
            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1.2f).fillMaxHeight()) {
                        LivePane(status, frame, gridOn, highlightsOn, onTouchFocus, Modifier.weight(1f).fillMaxWidth())
                        LiveHistogramPanel(frame)
                        LiveAidBar(
                            gridOn = gridOn,
                            highlightsOn = highlightsOn,
                            canReview = lastStill != null,
                            onToggleGrid = onToggleGrid,
                            onToggleHighlights = onToggleHighlights,
                            onReview = onReview,
                        )
                        ShutterBar(status, onSetting, onHalfPress, onCapture, onBulb, onBurst, onRecording, onZoom)
                    }
                    ControlPane(status, location, presets, onSetting, onSavePreset, onApplyPreset, onOverwritePreset, onDeletePreset, onStartInterval, onStopInterval, onScanLocation, onConnectLocation, onStopLocation, Modifier.width(340.dp).fillMaxHeight())
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    LivePane(status, frame, gridOn, highlightsOn, onTouchFocus, Modifier.fillMaxWidth().height(240.dp))
                    LiveHistogramPanel(frame)
                    LiveAidBar(
                        gridOn = gridOn,
                        highlightsOn = highlightsOn,
                        canReview = lastStill != null,
                        onToggleGrid = onToggleGrid,
                        onToggleHighlights = onToggleHighlights,
                        onReview = onReview,
                    )
                    ShutterBar(status, onSetting, onHalfPress, onCapture, onBulb, onBurst, onRecording, onZoom)
                    ControlPane(status, location, presets, onSetting, onSavePreset, onApplyPreset, onOverwritePreset, onDeletePreset, onStartInterval, onStopInterval, onScanLocation, onConnectLocation, onStopLocation, Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
        if (reviewOpen && lastStill != null) {
            StillReview(
                jpeg = lastStill.jpeg,
                name = status.savedStill ?: "Last saved still",
                onClose = onCloseReview,
            )
        }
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
    onZoom: (String, String) -> Unit,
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
                            } else if (!current.busy && !current.intervalRunning) {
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
    if (status.canZoom) {
        val zoom = rememberUpdatedState(onZoom)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ZoomHold("Zoom out", "out", zoom.value)
            Text(
                status.zoomPosition?.takeIf { it >= 0 }?.let { "$it%" } ?: "Zoom",
                fontFamily = PlexMono,
                style = MaterialTheme.typography.bodyMedium,
            )
            ZoomHold("Zoom in", "in", zoom.value)
        }
    }
}

@Composable
private fun ZoomHold(label: String, direction: String, onZoom: (String, String) -> Unit) {
    Box(
        Modifier
            .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outline), RoundedCornerShape(20.dp))
            .semantics {
                role = Role.Button
                contentDescription = label
            }
            .pointerInput(direction) {
                detectTapGestures(
                    onPress = {
                        onZoom(direction, "start")
                        tryAwaitRelease()
                        onZoom(direction, "stop")
                    },
                )
            }
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun ControlPane(
    status: CameraStatus,
    location: LocationLinkStatus,
    presets: List<CameraPreset>,
    onSetting: (String, String) -> Unit,
    onSavePreset: (String) -> Unit,
    onApplyPreset: (CameraPreset) -> Unit,
    onOverwritePreset: (String) -> Unit,
    onDeletePreset: (String) -> Unit,
    onStartInterval: (Int, Int) -> Unit,
    onStopInterval: () -> Unit,
    onScanLocation: () -> Unit,
    onConnectLocation: (String, Boolean) -> Unit,
    onStopLocation: () -> Unit,
    modifier: Modifier,
) {
    val enabled = !status.busy && !status.intervalRunning
    var intervalSeconds by remember { mutableStateOf("5") }
    var intervalCount by remember { mutableStateOf("4") }
    var presetName by remember { mutableStateOf("") }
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
        Text("Presets", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            "Save the listed camera settings under a name such as Photo or Video, then apply the set with one tap. Presets stay on this phone.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = presetName,
            onValueChange = { presetName = it.take(40) },
            label = { Text("Name") },
            placeholder = { Text("Photo or Video") },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            singleLine = true,
        )
        Button(
            onClick = {
                onSavePreset(presetName)
                presetName = ""
            },
            enabled = enabled,
            modifier = Modifier.padding(top = 8.dp).fillMaxWidth(),
        ) { Text("Save current settings") }
        if (presets.isEmpty()) {
            Text(
                "No presets saved yet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp, bottom = 8.dp),
            )
        } else {
            presets.forEach { preset ->
                Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text(preset.name, style = MaterialTheme.typography.titleSmall)
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onApplyPreset(preset) },
                            enabled = enabled,
                            modifier = Modifier.weight(1f),
                        ) { Text("Apply") }
                        OutlinedButton(
                            onClick = { onOverwritePreset(preset.id) },
                            enabled = enabled,
                            modifier = Modifier.weight(1f),
                        ) { Text("Overwrite") }
                        OutlinedButton(
                            onClick = { onDeletePreset(preset.id) },
                            enabled = enabled,
                            modifier = Modifier.weight(1f),
                        ) { Text("Delete") }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        if (status.showInterval) {
            Text("Interval", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                if (status.intervalRunning) {
                    if (status.intervalWaitSeconds > 0) "Next shot in ${status.intervalWaitSeconds}s"
                    else "Shot ${status.intervalTaken + if (status.intervalRemaining > 0) 1 else 0} of ${status.intervalTaken + status.intervalRemaining}"
                } else {
                    "Repeats the shutter while this remote session stays up."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = intervalSeconds,
                    onValueChange = { intervalSeconds = it.filter(Char::isDigit).take(3) },
                    label = { Text("Seconds") },
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = intervalCount,
                    onValueChange = { intervalCount = it.filter(Char::isDigit).take(3) },
                    label = { Text("Shots") },
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                )
            }
            if (status.intervalRunning) {
                OutlinedButton(onClick = onStopInterval, modifier = Modifier.padding(top = 8.dp).fillMaxWidth()) {
                    Text("Stop interval")
                }
            } else {
                Button(
                    onClick = {
                        onStartInterval(intervalSeconds.toIntOrNull() ?: 0, intervalCount.toIntOrNull() ?: 0)
                    },
                    enabled = enabled,
                    modifier = Modifier.padding(top = 8.dp).fillMaxWidth(),
                ) { Text("Start interval") }
            }
            Spacer(Modifier.height(8.dp))
        }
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
        if (status.showColorTemperature) {
            KelvinSlider(
                value = status.colorTemperature ?: status.colorTemperatureMin,
                min = status.colorTemperatureMin,
                max = status.colorTemperatureMax,
                step = status.colorTemperatureStep,
                enabled = enabled,
            ) { onSetting("colorTemperature", it.toString()) }
        }
        ChoiceRow("Focus mode", status.focusMode, status.focusModes, enabled) { onSetting("focusMode", it) }
        ChoiceRow("Drive mode", status.driveMode, status.driveModes, enabled) { onSetting("driveMode", it) }
        SteppedSlider("Self-timer", status.selfTimer.toString(), status.selfTimers, enabled) { onSetting("selfTimer", it) }
        ChoiceRow("Flash", status.flashMode, status.flashModes, enabled) { onSetting("flashMode", it) }
        ChoiceRow("Wireless flash", status.wirelessFlash, status.wirelessFlashes, enabled) { onSetting("wirelessFlash", it) }
        SteppedSlider("Movie quality", status.movieQuality, status.movieQualities, enabled) { onSetting("movieQuality", it) }
        if (status.showMovieFileFormat) {
            ChoiceRow("Movie file format", status.movieFileFormat, status.movieFileFormats, enabled) { onSetting("movieFileFormat", it) }
        }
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
        Text(value, fontFamily = PlexMono, style = MaterialTheme.typography.bodyMedium)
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
