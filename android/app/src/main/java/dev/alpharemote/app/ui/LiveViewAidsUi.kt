package dev.alpharemote.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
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
import dev.alpharemote.app.ui.theme.Amber
import dev.alpharemote.app.ui.theme.Cream
import dev.alpharemote.app.ui.theme.Ink
import kotlin.math.min

@Composable
fun LivePane(
    status: CameraStatus,
    frame: ByteArray?,
    gridOn: Boolean,
    highlightsOn: Boolean,
    onTouchFocus: (Float, Float) -> Unit,
    modifier: Modifier,
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val bitmap = remember(frame) {
        frame?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
    }
    val highlightMask = remember(bitmap, highlightsOn) {
        if (!highlightsOn || bitmap == null) null else highlightBitmap(bitmap)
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
            Image(
                bitmap.asImageBitmap(),
                contentDescription = "Camera live view",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        } else {
            Text("Waiting for live view", color = Color.White)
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
            if (gridOn && bitmap != null) {
                val fitted = fitRect(this.size, bitmap.width.toFloat(), bitmap.height.toFloat())
                val color = Cream.copy(alpha = 0.55f)
                for (fraction in LiveViewAids.gridFractions()) {
                    val x = fitted.left + fitted.width * fraction
                    val y = fitted.top + fitted.height * fraction
                    drawLine(color, Offset(x, fitted.top), Offset(x, fitted.top + fitted.height), strokeWidth = 2f)
                    drawLine(color, Offset(fitted.left, y), Offset(fitted.left + fitted.width, y), strokeWidth = 2f)
                }
            }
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
fun LiveHistogramPanel(frame: ByteArray?) {
    val counts = remember(frame) {
        val bitmap = frame?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        val values = bitmap?.let { LiveViewAids.histogramFromBitmap(it) } ?: IntArray(LiveViewAids.HISTOGRAM_BINS)
        bitmap?.recycle()
        values
    }
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .semantics { contentDescription = "Live view histogram" },
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("LUMINANCE HISTOGRAM", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("SHADOWS TO HIGHLIGHTS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HistogramChart(
            counts = counts,
            modifier = Modifier
                .padding(top = 6.dp)
                .fillMaxWidth()
                .height(72.dp),
        )
    }
}

@Composable
fun LiveAidBar(
    gridOn: Boolean,
    highlightsOn: Boolean,
    canReview: Boolean,
    onToggleGrid: () -> Unit,
    onToggleHighlights: () -> Unit,
    onReview: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChip(
            selected = gridOn,
            onClick = onToggleGrid,
            label = { Text(if (gridOn) "Grid on" else "Grid off") },
        )
        FilterChip(
            selected = highlightsOn,
            onClick = onToggleHighlights,
            label = { Text(if (highlightsOn) "Highlights on" else "Highlights off") },
        )
        if (canReview) {
            OutlinedButton(onClick = onReview) { Text("Review last still") }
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
    Column(
        Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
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

private fun fitRect(box: Size, imageWidth: Float, imageHeight: Float): FittedRect {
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
