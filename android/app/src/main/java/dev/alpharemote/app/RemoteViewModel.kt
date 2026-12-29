package dev.alpharemote.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.alpharemote.app.camera.CameraController
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class RemoteViewModel(application: Application) : AndroidViewModel(application) {
    private val controller = CameraController(application)
    val status = controller.status.stateIn(viewModelScope, SharingStarted.Eagerly, controller.status.value)
    val frame = controller.frame.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val location = LocationLinkService.status.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        LocationLinkService.status.value,
    )

    fun connectCamera(host: String) = launch { controller.connectCamera(host) }
    fun connectSimulator() = launch { controller.connectSimulator() }
    fun disconnect() = launch { controller.disconnect() }
    fun setSetting(key: String, value: String) = launch { controller.setSetting(key, value) }
    fun halfPress(active: Boolean) = launch { controller.halfPress(active) }
    fun touchFocus(x: Float, y: Float) = launch { controller.touchFocus(x, y) }
    fun capture() = launch { controller.capture() }
    fun setBulb(active: Boolean) = launch { controller.setBulb(active) }
    fun setBurst(active: Boolean) = launch { controller.setBurst(active) }
    fun setRecording(recording: Boolean) = launch { controller.setRecording(recording) }
    fun scanForLocationCamera() = LocationLinkService.scan(getApplication())
    fun connectLocationCamera(address: String, pair: Boolean) =
        LocationLinkService.connect(getApplication(), address, pair)
    fun stopLocationLink() = LocationLinkService.stop(getApplication())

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
