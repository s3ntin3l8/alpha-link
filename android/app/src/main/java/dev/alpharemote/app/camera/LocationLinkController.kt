package dev.alpharemote.app.camera

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.util.UUID

@SuppressLint("MissingPermission")
class LocationLinkController(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _status = MutableStateFlow(LocationLinkStatus())
    val status: StateFlow<LocationLinkStatus> = _status

    private val bluetooth = context.getSystemService(BluetoothManager::class.java)
    private val locations = context.getSystemService(LocationManager::class.java)
    private val prefs = context.getSharedPreferences("location-link", Context.MODE_PRIVATE)
    private val found = linkedMapOf<String, NearbyCamera>()

    private var scanJob: Job? = null
    private var linkJob: Job? = null
    private var gatt: BluetoothGatt? = null
    private var pending: CompletableDeferred<GattEvent>? = null
    private val gattLock = Mutex()
    private var latestFix: LocationFix? = null
    private var includeTimezone = true
    private var locked = false
    private var enabledUpdates = false

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val advertised = SonyAdvertisementParser.parse(
                result.scanRecord?.getManufacturerSpecificData(SonyAdvertisementParser.COMPANY_ID),
            ) ?: return
            val name = result.scanRecord?.deviceName ?: result.device.name ?: "Sony camera"
            found[result.device.address] = NearbyCamera(
                address = result.device.address,
                name = name,
                pairing = advertised.pairingEnabled,
                locationEnabled = advertised.locationEnabled,
            )
            publish(cameras = found.values.toList())
        }
    }

    private val locationListener = LocationListener { location ->
        latestFix = location.toFix()
    }

    private val bondReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != BluetoothDevice.ACTION_BOND_STATE_CHANGED) return
            val state = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR)
            if (state == BluetoothDevice.BOND_BONDED || state == BluetoothDevice.BOND_NONE) {
                pending?.complete(GattEvent.Bond(state == BluetoothDevice.BOND_BONDED))
            }
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, statusCode: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && statusCode == BluetoothGatt.GATT_SUCCESS) {
                pending?.complete(GattEvent.Connected)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                pending?.complete(GattEvent.Failed("The camera Bluetooth connection closed."))
                if (_status.value.linked) {
                    publish(linked = false, message = "Bluetooth disconnected. Start location linkage again.")
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, statusCode: Int) {
            pending?.complete(
                if (statusCode == BluetoothGatt.GATT_SUCCESS) GattEvent.Services
                else GattEvent.Failed("Could not read the camera Bluetooth services."),
            )
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, statusCode: Int) {
            pending?.complete(GattEvent.Mtu)
        }

        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            statusCode: Int,
        ) {
            pending?.complete(
                if (statusCode == BluetoothGatt.GATT_SUCCESS) GattEvent.Read(value)
                else GattEvent.Failed("Could not read the camera location setting."),
            )
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            statusCode: Int,
        ) {
            if (Build.VERSION.SDK_INT >= 33) return
            onCharacteristicRead(gatt, characteristic, characteristic.value ?: ByteArray(0), statusCode)
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            statusCode: Int,
        ) {
            pending?.complete(
                if (statusCode == BluetoothGatt.GATT_SUCCESS) GattEvent.Wrote
                else GattEvent.Failed("The camera rejected a Bluetooth write."),
            )
        }
    }

    init {
        val filter = IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(bondReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(bondReceiver, filter)
        }
    }

    fun startScan() {
        val adapter = bluetooth?.adapter
        if (adapter == null || !adapter.isEnabled) {
            publish(error = "Turn on Bluetooth, then scan again.")
            return
        }
        stopScan()
        found.clear()
        publish(enabled = true, scanning = true, cameras = emptyList(), error = null, message = "Looking for the camera.")
        val filter = ScanFilter.Builder()
            .setManufacturerData(SonyAdvertisementParser.COMPANY_ID, byteArrayOf(0x03, 0x00))
            .build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        adapter.bluetoothLeScanner?.startScan(listOf(filter), settings, scanCallback)
        scanJob = scope.launch {
            delay(8_000)
            stopScan()
            if (found.isEmpty()) {
                publish(message = "No camera answered. Turn Bluetooth on in the camera menu, then scan again.")
            } else {
                publish(message = "Choose the camera. For a new pairing, leave the camera on the pairing screen.")
            }
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        runCatching { bluetooth?.adapter?.bluetoothLeScanner?.stopScan(scanCallback) }
        if (_status.value.scanning) publish(scanning = false)
    }

    fun connect(address: String, pair: Boolean) {
        stopScan()
        linkJob?.cancel()
        linkJob = scope.launch {
            try {
                open(address, pair)
            } catch (error: Exception) {
                closeGatt()
                publish(
                    linked = false,
                    enabled = false,
                    error = error.message ?: "Could not link location.",
                    message = "Location was not sent.",
                )
            }
        }
    }

    fun stop() {
        linkJob?.cancel()
        linkJob = null
        scope.launch {
            runCatching { releaseCamera() }
            closeGatt()
            stopLocationUpdates()
            publish(
                enabled = false,
                linked = false,
                lastSentAt = null,
                message = "Location stays off until you send it.",
                error = null,
            )
        }
    }

    fun release() {
        stopScan()
        stop()
        runCatching { context.unregisterReceiver(bondReceiver) }
    }

    private suspend fun open(address: String, pair: Boolean) {
        val adapter = bluetooth?.adapter ?: error("This phone has no Bluetooth.")
        if (!adapter.isEnabled) error("Turn on Bluetooth, then try again.")
        publish(enabled = true, error = null, message = "Connecting over Bluetooth.")
        closeGatt()
        val device = adapter.getRemoteDevice(address)
        awaitEvent {
            gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        }.also { if (it !is GattEvent.Connected) error(it.failMessage()) }
        val connected = gatt ?: error("The camera Bluetooth connection did not open.")
        awaitEvent {
            if (!connected.requestMtu(158)) pending?.complete(GattEvent.Mtu)
        }
        awaitEvent {
            if (!connected.discoverServices()) error("Could not start Bluetooth service discovery.")
        }.also { if (it !is GattEvent.Services) error(it.failMessage()) }

        if (pair || device.bondState != BluetoothDevice.BOND_BONDED) {
            pairDevice(connected, device)
        }

        val locationService = connected.getService(LOCATION_SERVICE)
            ?: error("This camera did not offer location linkage. Turn Location Info. Link on, and turn Bluetooth Rmt Ctrl off.")
        val configCharacteristic = locationService.getCharacteristic(CONFIG)
            ?: error("The camera did not expose its location setting.")
        val config = awaitRead(connected, configCharacteristic)
        if (config.size < 5) error("The camera location setting could not be read.")
        includeTimezone = LocationPacket.requiresTimezone(config)

        val lock = locationService.getCharacteristic(LOCK)
        val enable = locationService.getCharacteristic(ENABLE)
        if (lock != null && enable != null) {
            awaitWrite(connected, lock, byteArrayOf(0x01))
            locked = true
            awaitWrite(connected, enable, byteArrayOf(0x01))
            enabledUpdates = true
        }
        val writer = locationService.getCharacteristic(DATA)
            ?: error("The camera did not expose a location write.")

        prefs.edit().putString("camera", address).apply()
        startLocationUpdates()
        publish(
            linked = true,
            cameraName = found[address]?.name ?: device.name ?: "Sony camera",
            message = "Waiting for a phone location fix.",
        )
        while (true) {
            val fix = latestFix
            if (fix != null) {
                awaitWrite(connected, writer, LocationPacket.encode(fix, includeTimezone))
                publish(lastSentAt = System.currentTimeMillis(), message = "Location sent to the camera.", error = null)
            }
            delay(5_000)
        }
    }

    private suspend fun pairDevice(gatt: BluetoothGatt, device: BluetoothDevice) {
        publish(message = "Pairing. Confirm the request on the camera if it asks.")
        val pairing = gatt.getService(PAIRING_SERVICE)?.getCharacteristic(PAIRING_INIT)
        if (pairing != null) {
            runCatching { awaitWrite(gatt, pairing, PAIRING_PAYLOAD) }
        }
        if (device.bondState != BluetoothDevice.BOND_BONDED) {
            val bonded = awaitEvent {
                if (!device.createBond()) error("The phone could not start pairing.")
            }
            if (bonded !is GattEvent.Bond || !bonded.success) {
                error("Pairing did not finish. Put the camera on the pairing screen and try again.")
            }
        }
    }

    private fun startLocationUpdates() {
        val manager = locations ?: error("This phone has no location service.")
        latestFix = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
            .maxByOrNull { it.time }
            ?.toFix()
        for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            if (manager.isProviderEnabled(provider)) {
                manager.requestLocationUpdates(provider, 4_000L, 0f, locationListener, Looper.getMainLooper())
            }
        }
    }

    private fun stopLocationUpdates() {
        locations?.removeUpdates(locationListener)
        latestFix = null
    }

    private suspend fun releaseCamera() {
        val connected = gatt ?: return
        val service = connected.getService(LOCATION_SERVICE) ?: return
        if (enabledUpdates) {
            service.getCharacteristic(ENABLE)?.let { runCatching { awaitWrite(connected, it, byteArrayOf(0x00)) } }
            enabledUpdates = false
        }
        if (locked) {
            service.getCharacteristic(LOCK)?.let { runCatching { awaitWrite(connected, it, byteArrayOf(0x00)) } }
            locked = false
        }
    }

    private suspend fun awaitRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic): ByteArray {
        val event = awaitEvent {
            if (!gatt.readCharacteristic(characteristic)) error("Could not read the camera location setting.")
        }
        return (event as? GattEvent.Read)?.value ?: error(event.failMessage())
    }

    private suspend fun awaitWrite(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray,
    ) {
        val event = awaitEvent {
            val started = if (Build.VERSION.SDK_INT >= 33) {
                gatt.writeCharacteristic(characteristic, value, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) ==
                    BluetoothGatt.GATT_SUCCESS
            } else {
                @Suppress("DEPRECATION")
                characteristic.value = value
                @Suppress("DEPRECATION")
                gatt.writeCharacteristic(characteristic)
            }
            if (!started) error("Could not write to the camera.")
        }
        if (event !is GattEvent.Wrote) error(event.failMessage())
    }

    private suspend fun awaitEvent(start: () -> Unit): GattEvent = gattLock.withLock {
        val done = CompletableDeferred<GattEvent>()
        pending = done
        start()
        try {
            withTimeout(12_000) { done.await() }
        } finally {
            if (pending === done) pending = null
        }
    }

    private fun closeGatt() {
        locked = false
        enabledUpdates = false
        gatt?.disconnect()
        gatt?.close()
        gatt = null
    }

    private fun publish(
        enabled: Boolean = _status.value.enabled,
        scanning: Boolean = _status.value.scanning,
        cameras: List<NearbyCamera> = _status.value.cameras,
        cameraName: String? = _status.value.cameraName,
        linked: Boolean = _status.value.linked,
        lastSentAt: Long? = _status.value.lastSentAt,
        message: String = _status.value.message,
        error: String? = _status.value.error,
    ) {
        _status.value = LocationLinkStatus(enabled, scanning, cameras, cameraName, linked, lastSentAt, message, error)
    }

    private fun Location.toFix() = LocationFix(latitude, longitude, if (time > 0) time else System.currentTimeMillis())

    private sealed class GattEvent {
        data object Connected : GattEvent()
        data object Services : GattEvent()
        data object Mtu : GattEvent()
        data object Wrote : GattEvent()
        data class Read(val value: ByteArray) : GattEvent()
        data class Bond(val success: Boolean) : GattEvent()
        data class Failed(val message: String) : GattEvent()

        fun failMessage(): String = (this as? Failed)?.message ?: "The camera Bluetooth request failed."
    }

    companion object {
        val PAIRING_PAYLOAD = byteArrayOf(0x06, 0x08, 0x01, 0x00, 0x00, 0x00, 0x00)
        private val LOCATION_SERVICE = UUID.fromString("8000dd00-dd00-ffff-ffff-ffffffffffff")
        private val PAIRING_SERVICE = UUID.fromString("8000ee00-ee00-ffff-ffff-ffffffffffff")
        private val DATA = UUID.fromString("0000dd11-0000-1000-8000-00805f9b34fb")
        private val CONFIG = UUID.fromString("0000dd21-0000-1000-8000-00805f9b34fb")
        private val LOCK = UUID.fromString("0000dd30-0000-1000-8000-00805f9b34fb")
        private val ENABLE = UUID.fromString("0000dd31-0000-1000-8000-00805f9b34fb")
        private val PAIRING_INIT = UUID.fromString("0000ee01-0000-1000-8000-00805f9b34fb")
    }
}
