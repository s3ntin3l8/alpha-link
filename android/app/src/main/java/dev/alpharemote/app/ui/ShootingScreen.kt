package dev.alpharemote.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.alpharemote.app.camera.CameraPreset
import dev.alpharemote.app.camera.CameraStatus
import dev.alpharemote.app.camera.Interval
import dev.alpharemote.app.camera.LocationLinkStatus
import dev.alpharemote.app.ui.theme.PlexMono
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RemoteScreen(
    status: CameraStatus,
    frame: ByteArray?,
    location: LocationLinkStatus,
    onDisconnect: () -> Unit,
    onSetting: (String, String) -> Unit,
    presets: List<CameraPreset> = emptyList(),
    histogramOn: Boolean = true,
    gridOn: Boolean = false,
    highlightsOn: Boolean = false,
    reviewOpen: Boolean = false,
    transferSize: String = "original",
    onToggleHistogram: () -> Unit = {},
    onToggleGrid: () -> Unit = {},
    onToggleHighlights: () -> Unit = {},
    onReview: () -> Unit = {},
    onCloseReview: () -> Unit = {},
    onSavePreset: (String) -> Unit = {},
    onApplyPreset: (CameraPreset) -> Unit = {},
    onOverwritePreset: (String) -> Unit = {},
    onDeletePreset: (String) -> Unit = {},
    onTransferSize: (String) -> Unit = {},
    onHalfPress: (Boolean) -> Unit,
    onTouchFocus: (Float, Float) -> Unit,
    onZoom: (String, String) -> Unit,
    onCapture: () -> Unit,
    onBulb: (Boolean) -> Unit,
    onBurst: (Boolean) -> Unit,
    onRecording: (Boolean) -> Unit,
    onStartInterval: (Int, Int) -> Unit,
    onStartLock: (Int) -> Unit = {},
    onStopInterval: () -> Unit,
    onScanLocation: () -> Unit,
    onConnectLocation: (String, Boolean) -> Unit,
    onStopLocation: () -> Unit,
) {
    val lastStill = status.captures.firstOrNull()
    var settingsOpen by remember { mutableStateOf(false) }
    var lockDelay by remember { mutableIntStateOf(5) }
    var holdHint by remember { mutableStateOf(false) }
    var saveOpen by remember { mutableStateOf(false) }
    var presetName by remember { mutableStateOf("") }
    val movie = status.shootMode == "movie"
    val locked = status.intervalRunning
    Box(Modifier.fillMaxSize().navigationBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            status.error?.let {
                Text(
                    it,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val wide = maxWidth >= 700.dp && maxHeight >= 600.dp
                val landscape = !wide && maxWidth > maxHeight
                val live = @Composable { paneModifier: Modifier ->
                    LiveStage(
                        status = status,
                        frame = frame,
                        lastJpeg = lastStill?.jpeg,
                        histogramOn = histogramOn,
                        gridOn = gridOn,
                        highlightsOn = highlightsOn,
                        onToggleHistogram = onToggleHistogram,
                        onToggleGrid = onToggleGrid,
                        onToggleHighlights = onToggleHighlights,
                        onTouchFocus = onTouchFocus,
                        onZoom = onZoom,
                        onReview = onReview,
                        modifier = paneModifier,
                    )
                }
                val controls = @Composable { paneModifier: Modifier ->
                    ShootingControls(
                        status = status,
                        presets = presets,
                        movie = movie,
                        locked = locked,
                        lockDelay = lockDelay,
                        holdHint = holdHint,
                        wide = wide,
                        portrait = !wide && !landscape,
                        saveOpen = saveOpen,
                        presetName = presetName,
                        onPresetName = { presetName = it.take(40) },
                        onToggleSave = { saveOpen = !saveOpen },
                        onSavePreset = {
                            onSavePreset(presetName)
                            presetName = ""
                            saveOpen = false
                        },
                        onApplyPreset = onApplyPreset,
                        onSetting = onSetting,
                        onLockDelay = { lockDelay = it },
                        onHoldHint = { holdHint = it },
                        onHalfPress = onHalfPress,
                        onCapture = onCapture,
                        onBulb = onBulb,
                        onBurst = onBurst,
                        onRecording = onRecording,
                        onStartLock = onStartLock,
                        onStopInterval = onStopInterval,
                        onSettings = { settingsOpen = true },
                        modifier = paneModifier,
                    )
                }
                when {
                    wide -> Row(Modifier.fillMaxSize()) {
                        live(Modifier.weight(1.15f).fillMaxHeight())
                        controls(Modifier.weight(0.85f).fillMaxHeight())
                    }
                    landscape -> Row(Modifier.fillMaxSize()) {
                        live(Modifier.weight(1f).fillMaxHeight())
                        controls(Modifier.width(200.dp).fillMaxHeight())
                    }
                    else -> Column(Modifier.fillMaxSize()) {
                        live(Modifier.weight(1f).fillMaxWidth())
                        controls(Modifier.fillMaxWidth())
                    }
                }
            }
        }
        if (settingsOpen) {
            ModalBottomSheet(
                onDismissRequest = { settingsOpen = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = MaterialTheme.colorScheme.surface,
            ) {
                SettingsSheet(
                    status = status,
                    location = location,
                    presets = presets,
                    transferSize = transferSize,
                    onSetting = onSetting,
                    onTransferSize = onTransferSize,
                    onApplyPreset = onApplyPreset,
                    onOverwritePreset = onOverwritePreset,
                    onDeletePreset = onDeletePreset,
                    onDisconnect = {
                        settingsOpen = false
                        onDisconnect()
                    },
                    onScanLocation = onScanLocation,
                    onConnectLocation = onConnectLocation,
                    onStopLocation = onStopLocation,
                    onStartInterval = onStartInterval,
                    onStopInterval = onStopInterval,
                )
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

@Composable
private fun ShootingControls(
    status: CameraStatus,
    presets: List<CameraPreset>,
    movie: Boolean,
    locked: Boolean,
    lockDelay: Int,
    holdHint: Boolean,
    wide: Boolean,
    portrait: Boolean,
    saveOpen: Boolean,
    presetName: String,
    onPresetName: (String) -> Unit,
    onToggleSave: () -> Unit,
    onSavePreset: () -> Unit,
    onApplyPreset: (CameraPreset) -> Unit,
    onSetting: (String, String) -> Unit,
    onLockDelay: (Int) -> Unit,
    onHoldHint: (Boolean) -> Unit,
    onHalfPress: (Boolean) -> Unit,
    onCapture: () -> Unit,
    onBulb: (Boolean) -> Unit,
    onBurst: (Boolean) -> Unit,
    onRecording: (Boolean) -> Unit,
    onStartLock: (Int) -> Unit,
    onStopInterval: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier,
) {
    val enabled = !status.busy && !locked
    var openLabel by remember { mutableStateOf<String?>(null) }
    val tiles = exposureTiles(status, movie, onSetting)
    val openTile = tiles.firstOrNull { it.label == openLabel && it.options.size > 1 }
    LaunchedEffect(openLabel, openTile == null, enabled) {
        if (openLabel != null && (openTile == null || !enabled)) openLabel = null
    }
    Column(
        modifier.then(if (portrait) Modifier else Modifier.fillMaxHeight()).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            Modifier.weight(1f, fill = !portrait).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
        if (wide) {
            Text(
                if (movie) "VIDEO CONTROLS" else "PHOTO CONTROLS",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            presets.forEach { preset ->
                FilterChip(
                    selected = false,
                    onClick = { if (enabled) onApplyPreset(preset) },
                    enabled = enabled,
                    label = { Text(preset.name) },
                )
            }
            FilterChip(selected = saveOpen, onClick = onToggleSave, enabled = enabled, label = { Text("Save") })
        }
        if (saveOpen) {
            OutlinedTextField(
                value = presetName,
                onValueChange = onPresetName,
                label = { Text("Name") },
                placeholder = { Text("Photo or Video") },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Button(onClick = onSavePreset, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                Text("Save current settings")
            }
        }
        if (openTile != null) {
            ExposurePanel(
                tile = openTile,
                enabled = enabled,
                onClose = { openLabel = null },
            )
        } else if (portrait || movie) {
            ValueTiles(
                portrait = portrait,
                items = tiles,
                enabled = enabled,
                onOpen = { openLabel = it },
            )
        } else {
            tiles.filter { it.options.isNotEmpty() }.forEach { tile ->
                RailChoice(tile, enabled, compact = !wide) { openLabel = tile.label }
            }
        }
        }
        if (!movie && openTile == null) {
            Text(
                when {
                    locked && status.intervalWaitSeconds > 0 -> "Locked · wait ${status.intervalWaitSeconds}s"
                    locked -> "Locked · waited ${lockDelay}s · ${status.intervalTaken} shots · tap Unlock to stop"
                    holdHint -> "Lock interval after delay"
                    portrait -> "Hold shutter to lock interval · delay 3 / 5 / 10s"
                    else -> "Hold to lock · delay ${lockDelay}s"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (wide || holdHint || locked) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Interval.LOCK_DELAYS.forEach { seconds ->
                        FilterChip(
                            selected = lockDelay == seconds,
                            onClick = { if (!locked) onLockDelay(seconds) },
                            enabled = !locked,
                            label = { Text("${seconds}s") },
                        )
                    }
                }
            }
        }
        ShutterRow(
            status = status,
            locked = locked,
            holdHint = holdHint,
            lockDelay = lockDelay,
            onHoldHint = onHoldHint,
            onSetting = onSetting,
            onCapture = onCapture,
            onBulb = onBulb,
            onBurst = onBurst,
            onRecording = onRecording,
            onStartLock = onStartLock,
            onStopInterval = onStopInterval,
            onSettings = onSettings,
        )
        if (portrait || wide) HoldFocus(status.busy, onHalfPress)
    }
}

private data class Tile(
    val label: String,
    val value: String,
    val display: String,
    val options: List<String>,
    val ordered: Boolean,
    val onSelect: (String) -> Unit,
)

private fun exposureTiles(
    status: CameraStatus,
    movie: Boolean,
    onSetting: (String, String) -> Unit,
): List<Tile> = buildList {
    add(Tile("ISO", status.iso, status.iso, status.isos, ordered = true) { onSetting("iso", it) })
    add(Tile("Shutter", status.shutter, status.shutter, status.shutters, ordered = true) { onSetting("shutter", it) })
    add(Tile("Aperture", status.aperture, status.aperture, status.apertures, ordered = true) { onSetting("aperture", it) })
    add(
        Tile("EV", status.ev.toString(), compensationLabel(status.ev), evChoices(status), ordered = true) {
            onSetting("ev", it)
        },
    )
    add(Tile("Focus", status.focusMode, status.focusMode, status.focusModes, ordered = false) { onSetting("focusMode", it) })
    if (movie && status.movieQualities.isNotEmpty()) {
        add(Tile("Quality", status.movieQuality, status.movieQuality, status.movieQualities, ordered = false) { onSetting("movieQuality", it) })
    }
    if (movie && status.showMovieFileFormat) {
        add(
            Tile("Format", status.movieFileFormat, status.movieFileFormat, status.movieFileFormats, ordered = false) {
                onSetting("movieFileFormat", it)
            },
        )
    }
}

@Composable
private fun ValueTiles(portrait: Boolean, items: List<Tile>, enabled: Boolean, onOpen: (String) -> Unit) {
    val visible = items.filter { it.options.isNotEmpty() }
    if (visible.isEmpty()) return
    val labelStyle = MaterialTheme.typography.labelSmall
    val valueStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = PlexMono)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 6.dp
        val needed = with(density) {
            visible.maxOf { tile ->
                maxOf(
                    measurer.measure(tile.label.uppercase(), labelStyle, maxLines = 1).size.width,
                    measurer.measure(tile.display, valueStyle, maxLines = 1).size.width,
                )
            }.toDp()
        } + 12.dp
        // Portrait keeps one row of exposure tiles when they fit. Video adds
        // Quality and Format, and a larger font can make a five-wide row too narrow.
        val maxColumns = if (portrait) visible.size.coerceAtMost(5) else 2
        val fit = ((maxWidth + gap) / (needed + gap)).toInt().coerceAtLeast(1)
        val columns = fit.coerceAtMost(maxColumns).coerceAtLeast(1)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            visible.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { tile -> CompactTile(tile, enabled, Modifier.weight(1f)) { onOpen(tile.label) } }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun CompactTile(tile: Tile, enabled: Boolean, modifier: Modifier, onOpen: () -> Unit) {
    Column(
        modifier
            .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outline), RoundedCornerShape(12.dp))
            .clickable(enabled = enabled && tile.options.size > 1, onClick = onOpen)
            .semantics { contentDescription = "${tile.label} ${tile.display}" }
            .padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            tile.label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            tile.display,
            fontFamily = PlexMono,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RailChoice(
    tile: Tile,
    enabled: Boolean,
    compact: Boolean = false,
    onOpen: () -> Unit,
) {
    if (tile.options.isEmpty()) return
    Row(
        Modifier
            .fillMaxWidth()
            .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outline), RoundedCornerShape(12.dp))
            .clickable(enabled = enabled && tile.options.size > 1, onClick = onOpen)
            .semantics { contentDescription = "${tile.label} ${tile.display}" }
            .padding(horizontal = if (compact) 8.dp else 12.dp, vertical = if (compact) 6.dp else 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(tile.label.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(tile.display, fontFamily = PlexMono)
    }
}

@Composable
private fun ExposurePanel(tile: Tile, enabled: Boolean, onClose: () -> Unit) {
    val selected = tile.options.indexOf(tile.value).coerceAtLeast(0)
    var draft by remember(tile.label, tile.value, tile.options) { mutableFloatStateOf(selected.toFloat()) }
    val index = draft.roundToInt().coerceIn(0, tile.options.lastIndex)
    val shown = tile.options.getOrElse(index) { tile.value }
    val shownLabel = if (tile.label == "EV") compensationLabel(shown.toIntOrNull() ?: 0) else shown
    Column(
        Modifier
            .fillMaxWidth()
            .border(BorderStroke(1.dp, MaterialTheme.colorScheme.primary), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClose)
                .semantics { contentDescription = "Close ${tile.label}" },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                tile.label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(shownLabel, fontFamily = PlexMono, style = MaterialTheme.typography.titleMedium)
        }
        if (tile.ordered) {
            Slider(
                value = draft.coerceIn(0f, tile.options.lastIndex.coerceAtLeast(1).toFloat()),
                onValueChange = { draft = it.roundToInt().toFloat() },
                onValueChangeFinished = {
                    val next = tile.options[draft.roundToInt().coerceIn(0, tile.options.lastIndex)]
                    if (enabled && next != tile.value) tile.onSelect(next)
                },
                valueRange = 0f..tile.options.lastIndex.coerceAtLeast(1).toFloat(),
                steps = (tile.options.size - 2).coerceAtLeast(0),
                enabled = enabled && tile.options.size > 1,
                modifier = Modifier.fillMaxWidth().height(36.dp),
            )
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                tile.options.forEach { option ->
                    FilterChip(
                        selected = option == tile.value,
                        onClick = {
                            if (enabled && option != tile.value) tile.onSelect(option)
                            onClose()
                        },
                        enabled = enabled,
                        label = { Text(option) },
                        modifier = Modifier.height(32.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ShutterRow(
    status: CameraStatus,
    locked: Boolean,
    holdHint: Boolean,
    lockDelay: Int,
    onHoldHint: (Boolean) -> Unit,
    onSetting: (String, String) -> Unit,
    onCapture: () -> Unit,
    onBulb: (Boolean) -> Unit,
    onBurst: (Boolean) -> Unit,
    onRecording: (Boolean) -> Unit,
    onStartLock: (Int) -> Unit,
    onStopInterval: () -> Unit,
    onSettings: () -> Unit,
) {
    val latest = rememberUpdatedState(status)
    val capture = rememberUpdatedState(onCapture)
    val bulb = rememberUpdatedState(onBulb)
    val burst = rememberUpdatedState(onBurst)
    val recording = rememberUpdatedState(onRecording)
    val startLock = rememberUpdatedState(onStartLock)
    val stop = rememberUpdatedState(onStopInterval)
    val delaySeconds = rememberUpdatedState(lockDelay)
    val hint = rememberUpdatedState(onHoldHint)
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outline), RoundedCornerShape(20.dp))
                .padding(2.dp),
        ) {
            ModeChip("Photo", status.shootMode != "movie") {
                if (status.shootMode == "movie" && !status.busy && !status.recording) onSetting("shootMode", "still")
            }
            ModeChip("Video", status.shootMode == "movie") {
                if (status.shootMode != "movie" && !status.busy && !locked) onSetting("shootMode", "movie")
            }
        }
        val label = when {
            locked -> "Unlock"
            status.countdown != null -> status.countdown.toString()
            status.shootMode == "movie" && status.recording -> "Stop"
            status.shootMode == "movie" -> "Rec"
            holdHint -> "Hold"
            status.bulbReady -> "Hold"
            status.burstReady -> "Burst"
            status.selfTimer > 0 -> "${status.selfTimer}s"
            else -> "Shoot"
        }
        Box(
            Modifier
                .size(76.dp)
                .background(
                    if (status.shootMode == "movie") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    CircleShape,
                )
                .semantics {
                    role = Role.Button
                    contentDescription = label
                }
                .pointerInput(status.shootMode, status.bulbReady, status.burstReady, status.busy, status.recording, locked, lockDelay) {
                    detectTapGestures(
                        onPress = {
                            val current = latest.value
                            if (current.intervalRunning) {
                                tryAwaitRelease()
                                stop.value()
                                return@detectTapGestures
                            }
                            if (current.shootMode == "movie") {
                                tryAwaitRelease()
                                if (!current.busy) recording.value(!current.recording)
                                return@detectTapGestures
                            }
                            if (current.bulbReady || current.burstReady) {
                                if (current.bulbReady) bulb.value(true) else burst.value(true)
                                tryAwaitRelease()
                                if (current.bulbReady) bulb.value(false) else burst.value(false)
                                return@detectTapGestures
                            }
                            coroutineScope {
                                var lockStarted = false
                                hint.value(true)
                                val lockJob = launch {
                                    delay(550)
                                    lockStarted = true
                                    startLock.value(delaySeconds.value)
                                }
                                tryAwaitRelease()
                                lockJob.cancel()
                                hint.value(false)
                                if (!lockStarted && !latest.value.intervalRunning && !current.busy) capture.value()
                            }
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                color = if (status.shootMode == "movie") MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary,
            )
        }
        Box(
            Modifier
                .size(44.dp)
                .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outline), CircleShape)
                .clickable(onClick = onSettings)
                .semantics {
                    role = Role.Button
                    contentDescription = "Settings"
                },
            contentAlignment = Alignment.Center,
        ) {
            Text("⚙", color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun ModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        modifier = Modifier
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        style = MaterialTheme.typography.labelLarge,
    )
}

@Composable
private fun HoldFocus(busy: Boolean, onHalfPress: (Boolean) -> Unit) {
    val half = rememberUpdatedState(onHalfPress)
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .semantics { contentDescription = "Hold to focus" }
            .pointerInput(busy) {
                detectTapGestures(
                    onPress = {
                        if (!busy) {
                            half.value(true)
                            tryAwaitRelease()
                            half.value(false)
                        }
                    },
                )
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            "Hold to focus",
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun SettingsSheet(
    status: CameraStatus,
    location: LocationLinkStatus,
    presets: List<CameraPreset>,
    transferSize: String,
    onSetting: (String, String) -> Unit,
    onTransferSize: (String) -> Unit,
    onApplyPreset: (CameraPreset) -> Unit,
    onOverwritePreset: (String) -> Unit,
    onDeletePreset: (String) -> Unit,
    onDisconnect: () -> Unit,
    onScanLocation: () -> Unit,
    onConnectLocation: (String, Boolean) -> Unit,
    onStopLocation: () -> Unit,
    onStartInterval: (Int, Int) -> Unit,
    onStopInterval: () -> Unit,
) {
    val enabled = !status.busy && !status.intervalRunning
    var intervalSeconds by remember { mutableStateOf("5") }
    var intervalCount by remember { mutableStateOf("4") }
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.titleMedium)
        Text(
            "Shown only when the camera lists the control.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ChoiceRow("Exposure mode", status.exposureMode, status.exposureModes, enabled) { onSetting("exposureMode", it) }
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
        ChoiceRow("Drive", status.driveMode, status.driveModes, enabled) { onSetting("driveMode", it) }
        ChoiceRow("Self-timer", status.selfTimer.toString(), status.selfTimers, enabled) { onSetting("selfTimer", it) }
        ChoiceRow("Flash", status.flashMode, status.flashModes, enabled) { onSetting("flashMode", it) }
        ChoiceRow("Wireless flash", status.wirelessFlash, status.wirelessFlashes, enabled) { onSetting("wirelessFlash", it) }
        Text("Picture transfer", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("original" to "Original", "2m" to "2M", "vga" to "VGA").forEach { (value, label) ->
                FilterChip(
                    selected = transferSize == value,
                    onClick = { onTransferSize(value) },
                    label = { Text(label) },
                )
            }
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
        if (status.showInterval) {
            Text("Interval", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                OutlinedButton(onClick = onStopInterval, modifier = Modifier.fillMaxWidth()) { Text("Stop interval") }
            } else {
                Button(
                    onClick = { onStartInterval(intervalSeconds.toIntOrNull() ?: 0, intervalCount.toIntOrNull() ?: 0) },
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Start interval") }
            }
        }
        presets.forEach { preset ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(preset.name, modifier = Modifier.weight(1f))
                Button(onClick = { onApplyPreset(preset) }, enabled = enabled) { Text("Apply") }
                OutlinedButton(onClick = { onOverwritePreset(preset.id) }, enabled = enabled) { Text("Overwrite") }
                OutlinedButton(onClick = { onDeletePreset(preset.id) }, enabled = enabled) { Text("Delete") }
            }
        }
        LocationPanel(status = location, onScan = onScanLocation, onConnect = onConnectLocation, onStop = onStopLocation)
        OutlinedButton(onClick = onDisconnect, modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text("Disconnect")
        }
    }
}

private fun evChoices(status: CameraStatus): List<String> {
    val step = status.evStep.coerceAtLeast(1)
    val values = mutableListOf<String>()
    var current = status.evMin
    while (current <= status.evMax) {
        values += current.toString()
        current += step
    }
    return values
}

private fun compensationLabel(index: Int): String = signed(index)

private fun signed(value: Int): String = if (value > 0) "+$value" else value.toString()
