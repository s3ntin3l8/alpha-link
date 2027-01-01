package dev.alpharemote.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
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
import dev.alpharemote.app.camera.SimulatorFrame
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
    var presetsOpen by remember { mutableStateOf(false) }
    var presetName by remember { mutableStateOf("") }
    var openControl by remember { mutableStateOf<String?>(null) }
    var sliderActivity by remember { mutableIntStateOf(0) }
    var rootCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var panelBounds by remember { mutableStateOf<Rect?>(null) }
    val movie = status.shootMode == "movie"
    val locked = status.intervalRunning
    fun noteSliderActivity() {
        sliderActivity += 1
    }
    fun closeControl() {
        openControl = null
    }
    LaunchedEffect(openControl, sliderActivity) {
        if (openControl == null) return@LaunchedEffect
        delay(4_000)
        openControl = null
    }
    BackHandler(enabled = reviewOpen || settingsOpen || presetsOpen || openControl != null) {
        when {
            reviewOpen -> onCloseReview()
            settingsOpen -> settingsOpen = false
            presetsOpen -> {
                presetsOpen = false
                presetName = ""
            }
            else -> openControl = null
        }
    }
    LaunchedEffect(status.shootMode) {
        closeControl()
    }
    // Sheets stay outside the content padding so they still see the window insets.
    // Material3 1.3 sheet content only clears the bottom inset, so the sheet itself
    // asks for the top and sides as well. The sheet surface stays full-bleed.
    val sheetContentInsets = WindowInsets.safeDrawing
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.exclude(WindowInsets.ime))
                .onGloballyPositioned { rootCoordinates = it }
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val down = event.changes.firstOrNull { it.changedToDown() } ?: continue
                            if (openControl == null) continue
                            noteSliderActivity()
                            val root = rootCoordinates
                            val point = if (root != null && root.isAttached) {
                                root.localToRoot(down.position)
                            } else {
                                down.position
                            }
                            val bounds = panelBounds
                            if (bounds != null && bounds.contains(point)) continue
                            // Close after release so Shoot and Photo/Video keep their place
                            // until the press that dismissed the scale has finished.
                            val pointerId = down.id
                            while (true) {
                                val next = awaitPointerEvent(PointerEventPass.Initial)
                                val change = next.changes.firstOrNull { it.id == pointerId } ?: continue
                                if (!change.pressed) {
                                    closeControl()
                                    break
                                }
                            }
                        }
                    }
                },
        ) {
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
                            onHalfPress = onHalfPress,
                            onTouchFocus = onTouchFocus,
                            onZoom = onZoom,
                            onReview = onReview,
                            modifier = paneModifier,
                        )
                    }
                    val controls = @Composable { paneModifier: Modifier ->
                        ShootingControls(
                            status = status,
                            movie = movie,
                            locked = locked,
                            lockDelay = lockDelay,
                            holdHint = holdHint,
                            wide = wide,
                            portrait = !wide && !landscape,
                            openControl = openControl,
                            onOpenControl = { label ->
                                presetsOpen = false
                                openControl = label
                                noteSliderActivity()
                            },
                            onCloseControl = { closeControl() },
                            onPanelBounds = { coordinates ->
                                panelBounds = if (coordinates.isAttached) coordinates.boundsInRoot() else null
                            },
                            onSliderActivity = { noteSliderActivity() },
                            onSetting = { key, value ->
                                if (key == "shootMode") closeControl()
                                onSetting(key, value)
                            },
                            onLockDelay = { lockDelay = it },
                            onHoldHint = { holdHint = it },
                            onCapture = {
                                closeControl()
                                onCapture()
                            },
                            onBulb = { pressed ->
                                closeControl()
                                onBulb(pressed)
                            },
                            onBurst = { pressed ->
                                closeControl()
                                onBurst(pressed)
                            },
                            onRecording = { recording ->
                                closeControl()
                                onRecording(recording)
                            },
                            onStartLock = onStartLock,
                            onStopInterval = onStopInterval,
                            onSettings = {
                                presetsOpen = false
                                settingsOpen = true
                            },
                            onPresets = {
                                closeControl()
                                settingsOpen = false
                                presetsOpen = true
                            },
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
        }
        if (reviewOpen && lastStill != null) {
            StillReview(
                jpeg = lastStill.jpeg,
                name = status.savedStill ?: "Last saved still",
                onClose = onCloseReview,
            )
        }
        if (presetsOpen) {
            ModalBottomSheet(
                onDismissRequest = {
                    presetsOpen = false
                    presetName = ""
                },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = MaterialTheme.colorScheme.surface,
                contentWindowInsets = { sheetContentInsets },
            ) {
                PresetsSheet(
                    presets = presets,
                    presetName = presetName,
                    enabled = !status.busy && !locked,
                    onPresetName = { presetName = it.take(40) },
                    onSavePreset = {
                        onSavePreset(presetName)
                        presetName = ""
                    },
                    onApplyPreset = { preset ->
                        onApplyPreset(preset)
                        presetsOpen = false
                        presetName = ""
                    },
                    onOverwritePreset = onOverwritePreset,
                    onDeletePreset = onDeletePreset,
                    onClose = {
                        presetsOpen = false
                        presetName = ""
                    },
                )
            }
        }
        if (settingsOpen) {
            ModalBottomSheet(
                onDismissRequest = { settingsOpen = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
                containerColor = MaterialTheme.colorScheme.surface,
                contentWindowInsets = { sheetContentInsets },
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
                    onClose = { settingsOpen = false },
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
    }
}

@Composable
private fun ShootingControls(
    status: CameraStatus,
    movie: Boolean,
    locked: Boolean,
    lockDelay: Int,
    holdHint: Boolean,
    wide: Boolean,
    portrait: Boolean,
    openControl: String?,
    onOpenControl: (String) -> Unit,
    onCloseControl: () -> Unit,
    onPanelBounds: (LayoutCoordinates) -> Unit,
    onSliderActivity: () -> Unit,
    onSetting: (String, String) -> Unit,
    onLockDelay: (Int) -> Unit,
    onHoldHint: (Boolean) -> Unit,
    onCapture: () -> Unit,
    onBulb: (Boolean) -> Unit,
    onBurst: (Boolean) -> Unit,
    onRecording: (Boolean) -> Unit,
    onStartLock: (Int) -> Unit,
    onStopInterval: () -> Unit,
    onSettings: () -> Unit,
    onPresets: () -> Unit,
    modifier: Modifier,
) {
    val enabled = !status.busy && !locked
    val tiles = exposureTiles(status, onSetting)
    val openTile = tiles.firstOrNull { it.label == openControl && it.options.size > 1 }
    LaunchedEffect(openControl, openTile == null, enabled) {
        if (openControl != null && (openTile == null || !enabled)) onCloseControl()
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
        if (openTile != null) {
            ExposurePanel(
                tile = openTile,
                enabled = enabled,
                onClose = onCloseControl,
                onPanelBounds = onPanelBounds,
                onSliderActivity = onSliderActivity,
            )
        } else if (portrait || movie) {
            ValueTiles(
                portrait = portrait,
                items = tiles,
                enabled = enabled,
                onOpen = onOpenControl,
            )
        } else {
            tiles.filter { it.options.isNotEmpty() }.forEach { tile ->
                RailChoice(tile, enabled, compact = !wide) { onOpenControl(tile.label) }
            }
        }
        }
        if (!movie && openTile == null) {
            Text(
                when {
                    locked && status.intervalWaitSeconds > 0 -> "Locked · wait ${status.intervalWaitSeconds}s"
                    locked -> "Locked · waited ${lockDelay}s · ${status.intervalTaken} shots · tap Unlock to stop"
                    holdHint -> "Lock interval after delay"
                    portrait -> "Hold Shoot to repeat shots · delay 3 / 5 / 10s"
                    else -> "Hold Shoot to repeat · delay ${lockDelay}s"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (wide || holdHint || locked) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Interval.LOCK_DELAYS.forEach { seconds ->
                        FilterChip(
                            selected = lockDelay == seconds,
                            onClick = {
                                if (!locked && lockDelay != seconds) {
                                    onLockDelay(seconds)
                                }
                            },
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
            onPresets = onPresets,
            stacked = !portrait && !wide,
        )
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
        // Portrait keeps one row of exposure tiles when they fit. A larger font
        // can make a five-wide row too narrow.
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
            .pressClick(enabled = enabled && tile.options.size > 1, onClick = onOpen)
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
            .pressClick(enabled = enabled && tile.options.size > 1, onClick = onOpen)
            .semantics { contentDescription = "${tile.label} ${tile.display}" }
            .padding(horizontal = if (compact) 8.dp else 12.dp, vertical = if (compact) 6.dp else 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(tile.label.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(tile.display, fontFamily = PlexMono)
    }
}

@Composable
private fun ExposurePanel(
    tile: Tile,
    enabled: Boolean,
    onClose: () -> Unit,
    onPanelBounds: (LayoutCoordinates) -> Unit,
    onSliderActivity: () -> Unit,
) {
    val known = tile.options.indexOf(tile.value)
    val selected = known.coerceAtLeast(0)
    var draft by remember(tile.label, tile.value, tile.options) { mutableFloatStateOf(selected.toFloat()) }
    var moved by remember(tile.label) { mutableStateOf(false) }
    var sent by remember(tile.label) { mutableStateOf<String?>(null) }
    val index = draft.roundToInt().coerceIn(0, tile.options.lastIndex)
    val shown = if (!moved && known < 0) tile.value else tile.options.getOrElse(index) { tile.value }
    val shownLabel = if (tile.label == "EV") compensationLabel(shown.toIntOrNull() ?: 0) else shown
    val tick = rememberStepTicker(selected)
    val haptics = LocalView.current
    val reduced = rememberReducedMotion()
    var revealed by remember(tile.label) { mutableStateOf(reduced) }
    LaunchedEffect(tile.label) { revealed = true }
    val reveal by animateFloatAsState(
        targetValue = if (revealed || reduced) 1f else 0f,
        animationSpec = tween(durationMillis = if (reduced) 0 else 180),
        label = "exposure-panel",
    )
    val latestTile = rememberUpdatedState(tile)
    val latestDraft = rememberUpdatedState(draft)
    val latestEnabled = rememberUpdatedState(enabled)
    val latestMoved = rememberUpdatedState(moved)
    val latestSent = rememberUpdatedState(sent)
    DisposableEffect(tile.label) {
        onDispose {
            val current = latestTile.value
            val next = current.options.getOrNull(latestDraft.value.roundToInt().coerceIn(0, current.options.lastIndex))
                ?: return@onDispose
            val commit = exposureScaleCommit(
                ordered = current.ordered,
                enabled = latestEnabled.value,
                moved = latestMoved.value,
                draft = next,
                current = current.value,
                alreadySent = latestSent.value,
            ) ?: return@onDispose
            current.onSelect(commit)
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = reveal }
            .onGloballyPositioned(onPanelBounds)
            .border(BorderStroke(1.dp, MaterialTheme.colorScheme.primary), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .pressClick(onClick = onClose)
                .semantics { contentDescription = "Close ${tile.label}" },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                tile.label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(shownLabel, fontFamily = PlexMono, style = MaterialTheme.typography.titleMedium)
                Text("Done", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
        if (tile.ordered) {
            Slider(
                value = draft.coerceIn(0f, tile.options.lastIndex.coerceAtLeast(1).toFloat()),
                onValueChange = {
                    onSliderActivity()
                    moved = true
                    sent = null
                    val next = it.roundToInt().coerceIn(0, tile.options.lastIndex)
                    tick(next)
                    draft = next.toFloat()
                },
                onValueChangeFinished = {
                    onSliderActivity()
                    val next = tile.options[draft.roundToInt().coerceIn(0, tile.options.lastIndex)]
                    val commit = exposureScaleCommit(
                        ordered = tile.ordered,
                        enabled = enabled,
                        moved = moved,
                        draft = next,
                        current = tile.value,
                        alreadySent = sent,
                    )
                    if (commit != null) {
                        sent = commit
                        tile.onSelect(commit)
                    }
                },
                valueRange = 0f..tile.options.lastIndex.coerceAtLeast(1).toFloat(),
                steps = (tile.options.size - 2).coerceAtLeast(0),
                enabled = enabled && tile.options.size > 1,
                modifier = Modifier.fillMaxWidth().height(48.dp),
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
                            if (enabled && option != tile.value) {
                                haptics.touchTick()
                                tile.onSelect(option)
                            }
                            onClose()
                        },
                        enabled = enabled,
                        label = { Text(option) },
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
    onPresets: () -> Unit,
    stacked: Boolean,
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
    val haptics = LocalView.current
    var shutterPressed by remember { mutableStateOf(false) }
    val shutterScale = rememberPressScale(shutterPressed, pressedScale = 0.92f)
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
    val modes = @Composable {
        Row(
            Modifier
                .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outline), RoundedCornerShape(20.dp))
                .padding(2.dp),
        ) {
            ModeChip("Photo", status.shootMode != "movie") {
                if (status.shootMode == "movie" && !status.busy && !status.recording) {
                    haptics.touchTick()
                    onSetting("shootMode", "still")
                }
            }
            ModeChip("Video", status.shootMode == "movie") {
                if (status.shootMode != "movie" && !status.busy && !locked) {
                    haptics.touchTick()
                    onSetting("shootMode", "movie")
                }
            }
        }
    }
    val shutter = @Composable {
        Box(
            Modifier
                .size(76.dp)
                .graphicsLayer {
                    scaleX = shutterScale
                    scaleY = shutterScale
                }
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
                            shutterPressed = true
                            haptics.touchTick()
                            try {
                                val current = latest.value
                                if (current.intervalRunning) {
                                    tryAwaitRelease()
                                    haptics.confirmTick()
                                    stop.value()
                                    return@detectTapGestures
                                }
                                if (current.shootMode == "movie") {
                                    tryAwaitRelease()
                                    if (!current.busy) {
                                        haptics.confirmTick()
                                        recording.value(!current.recording)
                                    }
                                    return@detectTapGestures
                                }
                                if (current.bulbReady || current.burstReady) {
                                    if (current.bulbReady) bulb.value(true) else burst.value(true)
                                    tryAwaitRelease()
                                    haptics.confirmTick()
                                    if (current.bulbReady) bulb.value(false) else burst.value(false)
                                    return@detectTapGestures
                                }
                                coroutineScope {
                                    var lockStarted = false
                                    hint.value(true)
                                    val lockJob = launch {
                                        delay(550)
                                        lockStarted = true
                                        haptics.lockTick()
                                        startLock.value(delaySeconds.value)
                                    }
                                    tryAwaitRelease()
                                    lockJob.cancel()
                                    hint.value(false)
                                    if (!lockStarted && !latest.value.intervalRunning && !current.busy) {
                                        haptics.confirmTick()
                                        capture.value()
                                    }
                                }
                            } finally {
                                shutterPressed = false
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
    }
    val icons = @Composable {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(Icons.Filled.Bookmarks, "Presets", onPresets)
            RoundIconButton(Icons.Filled.Settings, "Settings", onSettings)
        }
    }
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val narrow = maxWidth < 360.dp || fontScale > 1.2f
        if (stacked || narrow) {
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                modes()
                shutter()
                icons()
            }
        } else {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                modes()
                shutter()
                icons()
            }
        }
    }
}

@Composable
private fun RoundIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outline), CircleShape)
            .pressClick(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun ModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        modifier = Modifier
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface, RoundedCornerShape(18.dp))
            .pressClick(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        style = MaterialTheme.typography.labelLarge,
    )
}

@Composable
private fun PresetsSheet(
    presets: List<CameraPreset>,
    presetName: String,
    enabled: Boolean,
    onPresetName: (String) -> Unit,
    onSavePreset: () -> Unit,
    onApplyPreset: (CameraPreset) -> Unit,
    onOverwritePreset: (String) -> Unit,
    onDeletePreset: (String) -> Unit,
    onClose: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Presets", style = MaterialTheme.typography.titleMedium)
        Text(
            "Save the current camera settings, or recall a set saved on this phone.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = presetName,
            onValueChange = onPresetName,
            label = { Text("Name") },
            placeholder = { Text("Photo or Video") },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        Button(
            onClick = onSavePreset,
            enabled = enabled && presetName.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Save current settings")
        }
        if (presets.isEmpty()) {
            Text(
                "No presets saved yet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        presets.forEach { preset ->
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(preset.name, style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onApplyPreset(preset) }, enabled = enabled, modifier = Modifier.weight(1f)) {
                        Text("Recall")
                    }
                    OutlinedButton(onClick = { onOverwritePreset(preset.id) }, enabled = enabled, modifier = Modifier.weight(1f)) {
                        Text("Overwrite")
                    }
                    OutlinedButton(
                        onClick = { onDeletePreset(preset.id) },
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Delete")
                    }
                }
            }
        }
        OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text("Close")
        }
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
    onClose: () -> Unit,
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
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Settings", style = MaterialTheme.typography.titleMedium)
            OutlinedButton(onClick = onClose) { Text("Close") }
        }
        Text(
            "Shown only when the camera lists the control.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (status.simulator) {
            ChoiceRow("Camera orientation", status.frameOrientation, SimulatorFrame.orientations, enabled) {
                onSetting("frameOrientation", it)
            }
            Text(
                if (status.shootMode == "movie") {
                    "Simulator only. Landscape is 16:9 and portrait is 9:16."
                } else {
                    "Simulator only. Landscape is 3:2 and portrait is 2:3."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ChoiceRow("Exposure mode", status.exposureMode, status.exposureModes, enabled) { onSetting("exposureMode", it) }
        if (status.shootMode == "movie") {
            ChoiceRow("Movie quality", status.movieQuality, status.movieQualities, enabled) { onSetting("movieQuality", it) }
            if (status.showMovieFileFormat) {
                ChoiceRow("Movie file format", status.movieFileFormat, status.movieFileFormats, enabled) {
                    onSetting("movieFileFormat", it)
                }
            }
        }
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
                    onClick = {
                        if (transferSize != value) onTransferSize(value)
                    },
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
