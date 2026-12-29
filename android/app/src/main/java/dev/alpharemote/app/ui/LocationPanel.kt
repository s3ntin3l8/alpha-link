package dev.alpharemote.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.alpharemote.app.camera.LocationLinkStatus

@Composable
fun LocationPanel(
    status: LocationLinkStatus,
    onScan: () -> Unit,
    onConnect: (String, Boolean) -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Location linkage", style = MaterialTheme.typography.titleMedium)
        Text(
            "The camera records the phone location over Bluetooth, including while you shoot on the body. Wi-Fi remote control can stay connected at the same time.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "On the camera: Bluetooth Function On, Bluetooth Rmt Ctrl Off, and Loc. Info. Link Set. On. For the first pairing, open Bluetooth Settings, Pairing, and leave that screen up.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(status.message, style = MaterialTheme.typography.bodyMedium)
        status.cameraName?.let {
            Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        }
        status.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onScan, enabled = !status.scanning && !status.linked) {
                Text(if (status.scanning) "Scanning" else "Find camera")
            }
            if (status.enabled || status.linked) {
                OutlinedButton(onClick = onStop) { Text("Stop location") }
            }
        }
        status.cameras.forEach { camera ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(camera.name)
                    Text(
                        if (camera.pairing) "Pairing screen is open" else if (camera.locationEnabled) "Location link is on" else "Ready to connect",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = { onConnect(camera.address, camera.pairing) }) {
                    Text(if (camera.pairing) "Pair" else "Send location")
                }
            }
        }
    }
}
