package dev.alpharemote.app.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.alpharemote.app.camera.CameraStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransferScreen(
    status: CameraStatus,
    onDisconnect: () -> Unit,
    onRefresh: () -> Unit,
    onDownload: (List<String>, String) -> Unit,
) {
    var selected by remember { mutableStateOf(setOf<String>()) }
    val context = androidx.compose.ui.platform.LocalContext.current
    var size by remember {
        mutableStateOf(
            context.getSharedPreferences("alpha-remote", android.content.Context.MODE_PRIVATE)
                .getString("transfer-size", "original") ?: "original",
        )
    }
    fun chooseSize(next: String) {
        size = next
        context.getSharedPreferences("alpha-remote", android.content.Context.MODE_PRIVATE)
            .edit()
            .putString("transfer-size", next)
            .apply()
    }
    val safeBars = WindowInsets.safeDrawing.exclude(WindowInsets.ime)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = safeBars,
        topBar = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(safeBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)),
            ) {
                TopAppBar(
                    windowInsets = WindowInsets(0, 0, 0, 0),
                    title = {
                        Column {
                            Text(
                                if (status.simulator) "TRANSFER SIMULATOR" else "PICTURE TRANSFER",
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelMedium,
                            )
                            Text(status.model.ifBlank { "ILCE-7RM3" }, style = MaterialTheme.typography.titleMedium)
                        }
                    },
                    actions = {
                        OutlinedButton(onClick = onDisconnect, modifier = Modifier.padding(end = 8.dp)) {
                            Text("Disconnect")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                    ),
                )
                Text(
                    "${status.cardItems.size} on the card",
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
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .padding(horizontal = 16.dp),
        ) {
            Text(
                status.transferNote
                    ?: "Pictures come from Send to Smartphone. RAW files are converted to JPEG by the camera.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 12.dp),
            )
            Text("Transfer size", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("original" to "Original", "2m" to "2M", "vga" to "VGA").forEach { (value, label) ->
                    if (size == value) {
                        Button(onClick = { chooseSize(value) }, modifier = Modifier.weight(1f)) { Text(label) }
                    } else {
                        OutlinedButton(onClick = { chooseSize(value) }, modifier = Modifier.weight(1f)) { Text(label) }
                    }
                }
            }
            Text(
                "Original keeps the largest JPEG the camera lists. 2M is a listed copy of about 2 megapixels. VGA is a listed copy of about 640×480. Movies ignore this choice. The app saves the camera file and does not resize it.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 12.dp),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onDownload(selected.toList(), size) },
                    enabled = !status.busy && selected.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                ) { Text(if (status.busy) "Saving…" else "Save ${selected.size}") }
                OutlinedButton(
                    onClick = { onDownload(status.cardItems.map { it.id }, size) },
                    enabled = !status.busy && status.cardItems.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                ) { Text("Save all") }
            }
            OutlinedButton(
                onClick = onRefresh,
                enabled = !status.busy,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            ) { Text("Refresh card") }

            if (status.busy && status.cardItems.isEmpty()) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(140.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(6) {
                        Column(
                            Modifier
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                                .padding(8.dp),
                        ) {
                            SkeletonBlock(Modifier.fillMaxWidth().aspectRatio(1.5f))
                            SkeletonBlock(Modifier.padding(top = 8.dp).fillMaxWidth().height(16.dp))
                            SkeletonBlock(Modifier.padding(top = 6.dp).fillMaxWidth(0.55f).height(12.dp))
                        }
                    }
                }
            } else if (status.cardItems.isEmpty()) {
                Text(
                    "The camera answered, and this listing is empty. Keep the Send to Smartphone screen open, then refresh.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(140.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(status.cardItems, key = { it.id }) { item ->
                        val on = item.id in selected
                        Column(
                            Modifier
                                .border(
                                    1.dp,
                                    if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                    RoundedCornerShape(12.dp),
                                )
                                .clickable {
                                    selected = if (on) selected - item.id else selected + item.id
                                }
                                .padding(8.dp),
                        ) {
                            val bitmap = remember(item.thumbnail) {
                                item.thumbnail?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
                            }
                            if (bitmap != null) {
                                Image(
                                    bitmap,
                                    contentDescription = item.title,
                                    modifier = Modifier.fillMaxWidth().aspectRatio(1.5f).background(Color.Black),
                                    contentScale = ContentScale.Crop,
                                )
                            } else if (item.thumbnail == null && !item.thumbnailFailed && item.thumbnailUrl != null) {
                                // thumbnailFailed covers a camera fetch that finished without bytes.
                                // Simulator items never get a thumbnail URL and are not marked failed;
                                // without the URL check a missing simulator thumb would pulse forever.
                                SkeletonBlock(
                                    Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1.5f)
                                        .semantics { contentDescription = "Loading ${item.title}" },
                                )
                            } else {
                                Text(
                                    item.kind,
                                    modifier = Modifier.fillMaxWidth().aspectRatio(1.5f).background(Color.Black).padding(12.dp),
                                    color = Color.White,
                                )
                            }
                            Text(item.savedName, modifier = Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                buildString {
                                    append(if (item.kind == "movie") "Movie" else "Still")
                                    if (item.saved) append(" · saved")
                                    if (item.title != item.savedName) append(" · RAW as JPEG")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
