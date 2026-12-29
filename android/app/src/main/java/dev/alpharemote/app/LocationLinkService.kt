package dev.alpharemote.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import dev.alpharemote.app.camera.LocationLinkController
import dev.alpharemote.app.camera.LocationLinkStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class LocationLinkService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var controller: LocationLinkController

    override fun onCreate() {
        super.onCreate()
        controller = LocationLinkController(this)
        active = controller
        scope.launch {
            controller.status.collect { status ->
                shared.value = status
                if (status.enabled) {
                    startInForeground(status)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startInForeground(controller.status.value)
        when (intent?.action) {
            ACTION_SCAN -> controller.startScan()
            ACTION_CONNECT -> {
                val address = intent.getStringExtra(EXTRA_ADDRESS)
                if (address != null) controller.connect(address, intent.getBooleanExtra(EXTRA_PAIR, false))
            }
            ACTION_STOP -> {
                controller.stop()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        controller.release()
        if (active === controller) active = null
        shared.value = LocationLinkStatus()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startInForeground(status: LocationLinkStatus) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Location linkage", NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification: Notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("Sending location to the camera")
            .setContentText(status.message)
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                NOTICE,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION or ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
            )
        } else {
            startForeground(NOTICE, notification)
        }
    }

    companion object {
        private const val CHANNEL = "location-link"
        private const val NOTICE = 7
        const val ACTION_SCAN = "dev.alpharemote.app.LOCATION_SCAN"
        const val ACTION_CONNECT = "dev.alpharemote.app.LOCATION_CONNECT"
        const val ACTION_STOP = "dev.alpharemote.app.LOCATION_STOP"
        const val EXTRA_ADDRESS = "address"
        const val EXTRA_PAIR = "pair"

        private val shared = MutableStateFlow(LocationLinkStatus())
        val status: StateFlow<LocationLinkStatus> = shared
        private var active: LocationLinkController? = null

        fun scan(context: Context) = start(context, Intent(context, LocationLinkService::class.java).setAction(ACTION_SCAN))

        fun connect(context: Context, address: String, pair: Boolean) = start(
            context,
            Intent(context, LocationLinkService::class.java)
                .setAction(ACTION_CONNECT)
                .putExtra(EXTRA_ADDRESS, address)
                .putExtra(EXTRA_PAIR, pair),
        )

        fun stop(context: Context) {
            context.startService(Intent(context, LocationLinkService::class.java).setAction(ACTION_STOP))
        }

        private fun start(context: Context, intent: Intent) {
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
        }
    }
}
