package dev.alpharemote.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import dev.alpharemote.app.camera.CameraStatus
import dev.alpharemote.app.camera.LiveViewAids
import dev.alpharemote.app.camera.focalLengthLabel
import dev.alpharemote.app.ui.theme.Amber
import dev.alpharemote.app.ui.theme.Cream
import dev.alpharemote.app.ui.theme.Ink
import dev.alpharemote.app.ui.theme.PlexMono
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// The top row pads the 48.dp chip targets by 10.dp. Histogram and REC sit 6.dp below those chips.
private val LiveStageTopPadding = 10.dp
private val LiveAidChipTouchTarget = 48.dp
private val LiveAidOverlayGap = 6.dp
private val LiveAidOverlayTop = LiveStageTopPadding + LiveAidChipTouchTarget + LiveAidOverlayGap

@Composable
fun LiveStage(
    status: CameraStatus,
    frame: ByteArray?,
    lastJpeg: ByteArray?,
    histogramOn: Boolean,
    gridOn: Boolean,
    highlightsOn: Boolean,
    onToggleHistogram: () -> Unit,
    onToggleGrid: () -> Unit,
    onToggleHighlights: () -> Unit,
    onHalfPress: (Boolean) -> Unit,
    onTouchFocus: (Float, Float) -> Unit,
    onZoom: (String, String) -> Unit,
    onReview: () -> Unit,
    modifier: Modifier,
) {
    val shotFlash = rememberShotFlash(lastJpeg)
    Box(
        modifier.background(Ink),
    ) {
        LivePane(status, frame, gridOn, highlightsOn, onHalfPress, onTouchFocus, Modifier.fillMaxSize(), shotFlash)
        Row(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(LiveStageTopPadding),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                listOfNotNull(
                    status.model.ifBlank { "Camera" }.replace(" (simulator)", ""),
                    status.batteryPercent?.let { "$it%" },
                    if (status.simulator) "Simulator" else null,
                ).joinToString(" · "),
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                color = Cream,
                style = MaterialTheme.typography.labelSmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AidChip("Hist", "Histogram overlay", histogramOn, onToggleHistogram)
                AidChip("Grid", "Grid overlay", gridOn, onToggleGrid)
                AidChip("High", "Highlight overlay", highlightsOn, onToggleHighlights)
            }
        }
        if (histogramOn) {
            CompactHistogram(
                frame = frame,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = LiveStageTopPadding, top = LiveAidOverlayTop),
            )
        }
        if (status.recording) {
            Text(
                "REC ${formatRecording(status.recordingSeconds)}",
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = LiveAidOverlayTop, end = LiveStageTopPadding)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.error)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
            )
        }
        if (status.canZoom) {
            val zoom = rememberUpdatedState(onZoom)
            Column(
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ZoomDot("+", "Zoom in", "in", zoom.value)
                val zoomLabel = status.zoomPosition?.takeIf { it >= 0 }?.let { "$it%" }
                if (zoomLabel != null) {
                    Text(
                        zoomLabel,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.6f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        color = Cream,
                        fontFamily = PlexMono,
                        style = MaterialTheme.typography.labelSmall,
                    )
                } else {
                    SkeletonBlock(
                        Modifier
                            .width(36.dp)
                            .height(18.dp)
                            .semantics { contentDescription = "Loading zoom" },
                        shape = RoundedCornerShape(12.dp),
                    )
                }
                ZoomDot("−", "Zoom out", "out", zoom.value)
            }
        } else {
            var focal by remember { mutableStateOf<String?>(null) }
            var focalProbed by remember { mutableStateOf(false) }
            val latestFrame = rememberUpdatedState(frame)
            LaunchedEffect(Unit) {
                while (true) {
                    val jpeg = latestFrame.value
                    focal = if (jpeg == null) {
                        null
                    } else {
                        withContext(Dispatchers.Default) { focalLengthLabel(jpeg) }
                    }
                    if (jpeg != null) focalProbed = true
                    delay(400)
                }
            }
            val focalLabel = focal
            if (focalLabel != null) {
                Text(
                    focalLabel,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 10.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.6f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .semantics { contentDescription = "Focal length $focalLabel" },
                    color = Cream,
                    fontFamily = PlexMono,
                    style = MaterialTheme.typography.labelSmall,
                )
            } else if (frame != null && !focalProbed) {
                SkeletonBlock(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 10.dp)
                        .width(52.dp)
                        .height(22.dp)
                        .semantics { contentDescription = "Loading focal length" },
                    shape = RoundedCornerShape(12.dp),
                )
            }
        }
        if (lastJpeg != null) {
            val thumb = remember(lastJpeg) { BitmapFactory.decodeByteArray(lastJpeg, 0, lastJpeg.size) }
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
                    .size(56.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .border(1.dp, Cream, RoundedCornerShape(8.dp))
                    .pressClick(onClick = onReview)
                    .semantics { contentDescription = "Review last still" },
            ) {
                if (thumb != null) {
                    Image(
                        thumb.asImageBitmap(),
                        contentDescription = "Last shot",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    SkeletonBlock(Modifier.fillMaxSize(), shape = RoundedCornerShape(8.dp))
                }
            }
        }
        val ev = if (status.ev > 0) "+${status.ev}" else status.ev.toString()
        val mode = status.exposureMode.take(1).ifBlank { "M" }
        Text(
            if (status.shootMode == "movie") {
                "$mode  ${status.shutter}  F${status.aperture}  ISO ${status.iso}"
            } else {
                "$mode  ${status.shutter}  F${status.aperture}  ISO ${status.iso}  $ev"
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 10.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color.Black.copy(alpha = 0.6f))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            color = Cream,
            fontFamily = PlexMono,
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

@Composable
private fun AidChip(label: String, description: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .heightIn(min = LiveAidChipTouchTarget)
            .widthIn(min = LiveAidChipTouchTarget)
            .pressClick(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label.uppercase(),
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(if (selected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 10.dp, vertical = 5.dp)
                .clearAndSetSemantics { },
            color = if (selected) MaterialTheme.colorScheme.onPrimary else Cream,
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

@Composable
private fun ZoomDot(mark: String, description: String, direction: String, onZoom: (String, String) -> Unit) {
    var pressed by remember { mutableStateOf(false) }
    val scale = rememberPressScale(pressed)
    Box(
        Modifier
            .size(48.dp)
            .semantics { contentDescription = description }
            .pointerInput(direction) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        onZoom(direction, "start")
                        try {
                            tryAwaitRelease()
                        } finally {
                            pressed = false
                            onZoom(direction, "stop")
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(36.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.6f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(mark, color = Cream, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun CompactHistogram(frame: ByteArray?, modifier: Modifier) {
    val counts = remember(frame) {
        val bitmap = frame?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        val values = bitmap?.let { LiveViewAids.histogramFromBitmap(it) } ?: IntArray(LiveViewAids.HISTOGRAM_BINS)
        bitmap?.recycle()
        values
    }
    val chartModifier = modifier
        .size(width = 148.dp, height = 52.dp)
        .clip(RoundedCornerShape(8.dp))
        .semantics { contentDescription = if (frame == null) "Loading live view histogram" else "Live view histogram" }
    if (frame == null) {
        HistogramSkeleton(chartModifier.background(Ink))
    } else {
        HistogramChart(
            counts = counts,
            modifier = chartModifier,
        )
    }
}

@Composable
fun LivePane(
    status: CameraStatus,
    frame: ByteArray?,
    gridOn: Boolean,
    highlightsOn: Boolean,
    onHalfPress: (Boolean) -> Unit,
    onTouchFocus: (Float, Float) -> Unit,
    modifier: Modifier,
    shotFlash: Float = 0f,
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val bitmap = remember(frame) {
        frame?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
    }
    val highlightMask = remember(bitmap, highlightsOn) {
        if (!highlightsOn || bitmap == null) null else highlightBitmap(bitmap)
    }
    val half = rememberUpdatedState(onHalfPress)
    val touch = rememberUpdatedState(onTouchFocus)
    val touchAf = rememberUpdatedState(status.canTouchAf)
    val busy = rememberUpdatedState(status.busy)
    val latestBitmap = rememberUpdatedState(bitmap)
    Box(
        modifier
            .background(Ink)
            .onSizeChanged { size = it }
            .semantics { contentDescription = "Camera live view. Touch the picture to focus." }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = { offset ->
                        if (busy.value || size.width == 0 || size.height == 0) return@detectTapGestures
                        val image = latestBitmap.value
                        val x: Float
                        val y: Float
                        if (image == null) {
                            x = offset.x / size.width * 100f
                            y = offset.y / size.height * 100f
                        } else {
                            val fitted = frameRect(
                                Size(size.width.toFloat(), size.height.toFloat()),
                                image.width.toFloat(),
                                image.height.toFloat(),
                            )
                            x = (offset.x - fitted.left) / fitted.width * 100f
                            y = (offset.y - fitted.top) / fitted.height * 100f
                            if (x < 0f || y < 0f || x > 100f || y > 100f) return@detectTapGestures
                        }
                        if (touchAf.value) {
                            touch.value(x, y)
                            tryAwaitRelease()
                            return@detectTapGestures
                        }
                        half.value(true)
                        try {
                            tryAwaitRelease()
                        } finally {
                            half.value(false)
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        } else {
            LiveViewSkeleton(
                Modifier
                    .fillMaxSize()
                    .semantics { contentDescription = "Waiting for live view" },
            )
        }
        if (highlightMask != null) {
            Image(
                highlightMask.asImageBitmap(),
                contentDescription = "Highlight warning",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        }
        Canvas(Modifier.fillMaxSize()) {
            if (bitmap == null) return@Canvas
            val fitted = frameRect(this.size, bitmap.width.toFloat(), bitmap.height.toFloat())
            if (gridOn) {
                val color = Cream.copy(alpha = 0.55f)
                for (fraction in LiveViewAids.gridFractions()) {
                    val x = fitted.left + fitted.width * fraction
                    val y = fitted.top + fitted.height * fraction
                    drawLine(color, Offset(x, fitted.top), Offset(x, fitted.top + fitted.height), strokeWidth = 2f)
                    drawLine(color, Offset(fitted.left, y), Offset(fitted.left + fitted.width, y), strokeWidth = 2f)
                }
            }
            if (shotFlash > 0.01f && fitted.width > 0f && fitted.height > 0f) {
                val stroke = 4.dp.toPx()
                drawRect(
                    color = Cream.copy(alpha = shotFlash),
                    topLeft = Offset(fitted.left + stroke / 2f, fitted.top + stroke / 2f),
                    size = Size(
                        (fitted.width - stroke).coerceAtLeast(0f),
                        (fitted.height - stroke).coerceAtLeast(0f),
                    ),
                    style = Stroke(width = stroke),
                )
            }
        }
    }
}

@Composable
fun StillReview(
    jpeg: ByteArray,
    name: String,
    onClose: () -> Unit,
) {
    val bitmap = remember(jpeg) { BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) }
    val close = rememberUpdatedState(onClose)
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("SAVED STILL", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text(name, style = MaterialTheme.typography.bodyMedium)
                }
                Button(onClick = { close.value() }) { Text("Close review") }
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (bitmap != null) {
                    Image(
                        bitmap.asImageBitmap(),
                        contentDescription = "Last saved remote still",
                        modifier = Modifier.fillMaxSize().padding(12.dp),
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    Text("The saved still could not be opened.", color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun HistogramChart(counts: IntArray, modifier: Modifier) {
    val peak = LiveViewAids.histogramPeak(counts)
    Canvas(
        modifier.background(Ink),
    ) {
        val chartBottom = size.height - 4f
        val chartHeight = (chartBottom - 4f).coerceAtLeast(1f)
        val barWidth = size.width / counts.size.coerceAtLeast(1)
        counts.forEachIndexed { index, count ->
            if (count <= 0) return@forEachIndexed
            val barHeight = ((count.toFloat() / peak) * chartHeight).coerceAtLeast(2f)
            drawRect(
                color = Amber,
                topLeft = Offset(index * barWidth + 0.5f, chartBottom - barHeight),
                size = Size((barWidth - 1f).coerceAtLeast(1.5f), barHeight),
            )
        }
        drawLine(Cream, Offset(0f, chartBottom), Offset(size.width, chartBottom), strokeWidth = 2f)
    }
}

private data class FittedRect(val left: Float, val top: Float, val width: Float, val height: Float)

private fun frameRect(box: Size, imageWidth: Float, imageHeight: Float): FittedRect {
    if (box.width <= 0f || box.height <= 0f || imageWidth <= 0f || imageHeight <= 0f) {
        return FittedRect(0f, 0f, box.width, box.height)
    }
    val scale = min(box.width / imageWidth, box.height / imageHeight)
    val width = imageWidth * scale
    val height = imageHeight * scale
    return FittedRect((box.width - width) / 2f, (box.height - height) / 2f, width, height)
}

private fun highlightBitmap(source: Bitmap): Bitmap {
    val width = source.width
    val height = source.height
    val pixels = IntArray(width * height)
    source.getPixels(pixels, 0, width, 0, 0, width, height)
    val overlay = IntArray(pixels.size)
    val mark = android.graphics.Color.argb(210, 196, 71, 58)
    for (i in pixels.indices) {
        val color = pixels[i]
        if (LiveViewAids.isHighlight(color shr 16 and 0xFF, color shr 8 and 0xFF, color and 0xFF)) {
            overlay[i] = mark
        }
    }
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    bitmap.setPixels(overlay, 0, width, 0, 0, width, height)
    return bitmap
}

private fun formatRecording(seconds: Int): String {
    val mins = seconds / 60
    val rest = seconds % 60
    return "%02d:%02d".format(mins, rest)
}
