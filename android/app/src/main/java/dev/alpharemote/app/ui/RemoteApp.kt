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
    val contextForPrefs = androidx.compose.ui.platform.LocalContext.current
    var transferSize by remember {
        mutableStateOf(
            contextForPrefs.getSharedPreferences("alpha-remote", android.content.Context.MODE_PRIVATE)
                .getString("transfer-size", "original") ?: "original",
        )
    }
    var pendingScan by remember { mutableStateOf(false) }
    var histogramOn by remember { mutableStateOf(true) }
    var gridOn by remember { mutableStateOf(false) }
    var highlightsOn by remember { mutableStateOf(false) }
    var reviewOpen by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(status.connected) {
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
                histogramOn = histogramOn,
                gridOn = gridOn,
                highlightsOn = highlightsOn,
                reviewOpen = reviewOpen,
                transferSize = transferSize,
                onToggleHistogram = { histogramOn = !histogramOn },
                onToggleGrid = { gridOn = !gridOn },
                onToggleHighlights = { highlightsOn = !highlightsOn },
                onTransferSize = { size ->
                    transferSize = size
                    context.getSharedPreferences("alpha-remote", android.content.Context.MODE_PRIVATE)
                        .edit()
                        .putString("transfer-size", size)
                        .apply()
                },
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
                onStartLock = viewModel::startShutterLock,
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
