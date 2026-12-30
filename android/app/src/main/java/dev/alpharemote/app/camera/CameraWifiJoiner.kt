package dev.alpharemote.app.camera

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay

class CameraWifiJoiner(context: Context) {
    private val app = context.applicationContext
    private val connectivity = app.getSystemService(ConnectivityManager::class.java)
    private var callback: ConnectivityManager.NetworkCallback? = null

    fun currentSsid(): String? {
        val wifi = app.getSystemService(WifiManager::class.java) ?: return null
        @Suppress("DEPRECATION")
        val raw = wifi.connectionInfo?.ssid ?: return null
        val ssid = raw.trim('"')
        if (ssid.isBlank() || ssid == "<unknown ssid>" || ssid == "0x") return null
        return ssid
    }

    suspend fun join(credentials: CameraWifi): Network? {
        release()
        if (currentSsid() == credentials.ssid) return currentWifiNetwork()
        return if (Build.VERSION.SDK_INT >= 29) joinWithSpecifier(credentials) else joinWithLegacyWifi(credentials)
    }

    fun release() {
        val active = callback ?: return
        callback = null
        runCatching { connectivity.unregisterNetworkCallback(active) }
    }

    private fun currentWifiNetwork(): Network? {
        @Suppress("DEPRECATION")
        return connectivity.allNetworks.firstOrNull { network ->
            connectivity.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
    }

    private suspend fun joinWithSpecifier(credentials: CameraWifi): Network? {
        if (Build.VERSION.SDK_INT < 29) return null
        val specifier = WifiNetworkSpecifier.Builder()
            .setSsid(credentials.ssid)
            .setWpa2Passphrase(credentials.password)
            .build()
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .setNetworkSpecifier(specifier)
            .build()
        val result = CompletableDeferred<Network?>()
        val next = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                result.complete(network)
            }

            override fun onUnavailable() {
                result.complete(null)
            }
        }
        callback = next
        connectivity.requestNetwork(request, next, 30_000)
        val network = result.await()
        if (network == null) release()
        return network
    }

    @Suppress("DEPRECATION")
    private suspend fun joinWithLegacyWifi(credentials: CameraWifi): Network? {
        val wifi = app.getSystemService(WifiManager::class.java) ?: return null
        if (!wifi.isWifiEnabled) wifi.isWifiEnabled = true
        val config = WifiConfiguration().apply {
            SSID = "\"${credentials.ssid}\""
            preSharedKey = "\"${credentials.password}\""
            allowedKeyManagement.set(WifiConfiguration.KeyMgmt.WPA_PSK)
        }
        val id = wifi.addNetwork(config)
        if (id < 0) return null
        wifi.disconnect()
        if (!wifi.enableNetwork(id, true)) return null
        wifi.reconnect()
        repeat(30) {
            if (currentSsid() == credentials.ssid) return currentWifiNetwork()
            delay(500)
        }
        return null
    }
}
