package dev.alpharemote.app

import android.app.Application
import android.nfc.NdefMessage
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.alpharemote.app.camera.CameraController
import dev.alpharemote.app.camera.CameraCredentials
import dev.alpharemote.app.camera.CameraWifi
import dev.alpharemote.app.camera.CameraWifiJoiner
import dev.alpharemote.app.camera.CameraPreset
import dev.alpharemote.app.camera.PresetStore
import dev.alpharemote.app.camera.Presets
import dev.alpharemote.app.camera.SavedCamera
import dev.alpharemote.app.camera.SavedCameraStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RemoteViewModel(application: Application) : AndroidViewModel(application) {
    private val controller = CameraController(application)
    private val wifi = CameraWifiJoiner(application)
    private val savedStore = SavedCameraStore(application)
    private val presetStore = PresetStore(application)
    val status = controller.status.stateIn(viewModelScope, SharingStarted.Eagerly, controller.status.value)
    val frame = controller.frame.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val location = LocationLinkService.status.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        LocationLinkService.status.value,
    )
    val linkMessage = MutableStateFlow<String?>(null)
    val pendingWifi = MutableStateFlow<CameraWifi?>(null)
    val linkError = MutableStateFlow<String?>(null)
    val savedCamera = MutableStateFlow(savedStore.load())
    val presets = MutableStateFlow(presetStore.load())
    val pendingHost = MutableStateFlow("192.168.122.1")
    private var joining = false

    fun connectCamera(host: String) = launch { controller.connectCamera(host) }
    fun connectTransfer(host: String) = launch { controller.connectTransfer(host) }
    fun connectSimulator() = launch { controller.connectSimulator() }
    fun connectTransferSimulator() = launch { controller.connectTransferSimulator() }
    fun refreshCard() = launch { controller.refreshCard() }
    fun downloadCardItems(ids: List<String>, size: String = "original") = launch { controller.downloadCardItems(ids, size) }
    fun disconnect() = launch {
        wifi.release()
        controller.useNetwork(null)
        controller.disconnect()
        linkMessage.value = null
    }
    fun setSetting(key: String, value: String) = launch { controller.setSetting(key, value) }
    fun savePreset(name: String) {
        try {
            val next = Presets.upsert(presets.value, name, Presets.capture(controller.status.value))
            presetStore.save(next)
            presets.value = next
        } catch (error: Exception) {
            reportError(error.message ?: "Could not save that preset.")
        }
    }
    fun overwritePreset(id: String) {
        val existing = presets.value.firstOrNull { it.id == id } ?: return
        try {
            val next = Presets.upsert(
                presets.value,
                existing.name,
                Presets.capture(controller.status.value),
                id = existing.id,
            )
            presetStore.save(next)
            presets.value = next
        } catch (error: Exception) {
            reportError(error.message ?: "Could not overwrite that preset.")
        }
    }
    fun deletePreset(id: String) {
        val next = Presets.delete(presets.value, id)
        presetStore.save(next)
        presets.value = next
    }
    fun applyPreset(preset: CameraPreset) = launch { controller.applyPreset(preset.name, preset.settings) }
    fun halfPress(active: Boolean) = launch { controller.halfPress(active) }
    fun touchFocus(x: Float, y: Float) = launch { controller.touchFocus(x, y) }
    fun zoom(direction: String, movement: String) = launch { controller.zoom(direction, movement) }
    fun capture() = launch { controller.capture() }
    fun startInterval(seconds: Int, count: Int) = controller.startInterval(seconds, count)
    fun startShutterLock(delay: Int) = controller.startShutterLock(delay)
    fun stopInterval() = controller.stopInterval()
    fun setBulb(active: Boolean) = launch { controller.setBulb(active) }
    fun setBurst(active: Boolean) = launch { controller.setBurst(active) }
    fun setRecording(recording: Boolean) = launch { controller.setRecording(recording) }
    fun scanForLocationCamera() = LocationLinkService.scan(getApplication())
    fun connectLocationCamera(address: String, pair: Boolean) =
        LocationLinkService.connect(getApplication(), address, pair)
    fun stopLocationLink() = LocationLinkService.stop(getApplication())

    fun offerQr(raw: String) {
        if (controller.status.value.connected || joining) return
        val credentials = CameraCredentials.fromQr(raw)
        if (credentials == null) {
            linkError.value = "That QR code is not an A7R III connection code."
            return
        }
        linkError.value = null
        pendingHost.value = "192.168.122.1"
        pendingWifi.value = credentials
    }

    fun offerNfc(tag: Tag) {
        if (controller.status.value.connected || joining) return
        viewModelScope.launch {
            val credentials = withContext(Dispatchers.IO) { readTag(tag) }
            if (controller.status.value.connected || joining) return@launch
            if (credentials == null) {
                linkError.value = "The camera NFC tag did not include Wi-Fi details."
            } else {
                linkError.value = null
                pendingHost.value = "192.168.122.1"
                pendingWifi.value = credentials
            }
        }
    }

    fun offerNfcMessages(messages: Array<NdefMessage>) {
        if (controller.status.value.connected || joining) return
        val credentials = messages.firstNotNullOfOrNull { message ->
            message.records.firstNotNullOfOrNull { record ->
                CameraCredentials.fromNdef(String(record.type, Charsets.US_ASCII), record.payload)
            }
        }
        if (credentials == null) {
            linkError.value = "The camera NFC tag did not include Wi-Fi details."
        } else {
            linkError.value = null
            pendingHost.value = "192.168.122.1"
            pendingWifi.value = credentials
        }
    }

    fun joinPendingWifi(host: String) {
        val credentials = pendingWifi.value ?: return
        if (joining) return
        pendingWifi.value = null
        joining = true
        viewModelScope.launch {
            try {
                joinAndConnect(credentials, host)
            } finally {
                joining = false
            }
        }
    }

    private suspend fun joinAndConnect(credentials: CameraWifi, host: String) {
        linkError.value = null
        linkMessage.value = "Approve the connection to ${credentials.ssid}."
        val network = try {
            wifi.join(credentials)
        } catch (_: Exception) {
            null
        }
        if (network == null && wifi.currentSsid() != credentials.ssid) {
            linkMessage.value = null
            linkError.value = "The phone did not join ${credentials.ssid}."
            return
        }
        controller.useNetwork(network)
        linkMessage.value = "Connecting to the camera."
        controller.connectCameraWhenReady(host)
        if (controller.status.value.connected) {
            val saved = SavedCamera(credentials.ssid, credentials.password, host, credentials.model)
            savedStore.save(saved)
            savedCamera.value = saved
        }
        linkMessage.value = null
    }

    fun reconnectSaved(host: String? = null) {
        val saved = savedCamera.value ?: return
        if (controller.status.value.connected || joining) return
        pendingHost.value = host?.ifBlank { null } ?: saved.host
        pendingWifi.value = saved.wifi()
    }

    fun forgetSavedCamera() {
        savedStore.clear()
        savedCamera.value = null
    }

    fun clearPendingWifi() {
        pendingWifi.value = null
    }

    fun reportLinkError(message: String) {
        linkError.value = message
    }

    fun reportError(message: String) {
        controller.reportError(message)
        linkError.value = message
    }

    private fun readTag(tag: Tag): CameraWifi? {
        val ndef = Ndef.get(tag) ?: return null
        return try {
            ndef.connect()
            val message = ndef.ndefMessage ?: return null
            message.records.firstNotNullOfOrNull { record ->
                CameraCredentials.fromNdef(String(record.type, Charsets.US_ASCII), record.payload)
            }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { ndef.close() }
        }
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (_: Exception) {
                // CameraController records the error on its status flow.
            }
        }
    }
}
