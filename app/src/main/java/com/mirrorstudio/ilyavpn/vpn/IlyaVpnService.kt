package com.mirrorstudio.ilyavpn.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import com.mirrorstudio.ilyavpn.config.VlessLink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Android VPN lifecycle owner.
 *
 * It owns the original ParcelFileDescriptor; the pinned Xray Android TUN
 * implementation duplicates the descriptor and closes only its duplicate.
 * No connection is reported until CoreController.startLoop returns successfully.
 */
class IlyaVpnService : VpnService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var connectJob: Job? = null
    private var engine: XrayCoreEngine? = null
    private var tunDescriptor: ParcelFileDescriptor? = null
    private var physicalNetwork: Network? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var connectivityManager: ConnectivityManager? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CONNECT -> {
                val rawLink = intent.getStringExtra(EXTRA_VLESS_LINK)
                startForeground(NOTIFICATION_ID, buildNotification("Подготовка защищённого соединения"))
                sendStatus("Подключение…")
                if (rawLink.isNullOrBlank()) {
                    sendStatus("Не указана ссылка VLESS.")
                    stopWithFailure(startId)
                } else if (connectJob?.isActive != true) {
                    connectJob = serviceScope.launch { connect(rawLink, startId) }
                }
            }
            ACTION_DISCONNECT -> {
                serviceScope.launch {
                    // Wait for an in-flight startup to run its cancellation cleanup
                    // before tearing down the shared engine and TUN descriptor.
                    connectJob?.cancelAndJoin()
                    disconnect(startId)
                }
            }
            else -> stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = super.onBind(intent)

    override fun onRevoke() {
        // Revocation can be followed immediately by service destruction. Keep
        // resource teardown alive even if the regular service scope is cancelled.
        serviceScope.launch {
            withContext(NonCancellable) { disconnect() }
        }
        super.onRevoke()
    }

    override fun onDestroy() {
        connectJob?.cancel()
        serviceScope.cancel()

        // A completed connection outlives its connect coroutine. Detach its
        // resources here and stop Xray before closing the Android-owned TUN FD.
        val activeEngine = engine
        val activeTun = tunDescriptor
        engine = null
        tunDescriptor = null

        networkCallback?.let { callback ->
            try {
                connectivityManager?.unregisterNetworkCallback(callback)
            } catch (_: Exception) {
                // The callback may already have been removed by Android.
            }
        }
        networkCallback = null
        physicalNetwork = null
        connectivityManager = null
        try {
            setUnderlyingNetworks(null)
        } catch (_: Exception) {
            // The VPN may already have been revoked by the platform.
        }

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                activeEngine?.stop()
            } catch (_: Exception) {
                // Still close the TUN descriptor when native shutdown fails.
            } finally {
                try {
                    activeTun?.close()
                } catch (_: Exception) {
                    // The platform may already have closed the descriptor.
                }
            }
        }
        super.onDestroy()
    }

    private suspend fun connect(rawLink: String, startId: Int) {
        try {
            disconnectResources()

            val profile = VlessLink.parse(rawLink)
            val connectivity = getSystemService(ConnectivityManager::class.java)
            val network = connectivity.activeNetwork
                ?: error("Нет доступной физической сети")
            val capabilities = connectivity.getNetworkCapabilities(network)
                ?: error("Не удалось определить тип сети")
            check(!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                "Сначала отключите другую VPN"
            }
            val interfaceName = connectivity.getLinkProperties(network)?.interfaceName
                ?.takeIf { it.isNotBlank() }
                ?: error("Не удалось определить физический сетевой интерфейс")

            val establishedTun = Builder()
                .setSession("ILYA VPN")
                .setMtu(TUN_MTU)
                .addAddress("10.111.0.1", 30)
                .addRoute("0.0.0.0", 0)
                .addDnsServer("1.1.1.1")
                .addAddress("fd42:1111:2222::1", 126)
                .addRoute("::", 0)
                .addDnsServer("2606:4700:4700::1111")
                .establish()
                ?: error("Android не разрешил создать VPN-интерфейс")

            tunDescriptor = establishedTun
            physicalNetwork = network
            connectivityManager = connectivity
            check(setUnderlyingNetworks(arrayOf(network))) {
                "Android не принял физическую сеть для VPN"
            }

            // Observe the selected physical network before native startup so
            // a Wi-Fi/mobile loss during start cannot leave a stale-bound tunnel.
            monitorPhysicalNetwork(connectivity, network)

            val activeEngine = XrayCoreEngine(this)
            engine = activeEngine
            activeEngine.start(
                config = profile,
                tunFileDescriptor = establishedTun.fd,
                underlyingInterfaceName = interfaceName
            )

            updateNotification("Защищённый туннель запущен")
            sendStatus("Подключено")
        } catch (failure: CancellationException) {
            withContext(NonCancellable) {
                disconnectResources()
            }
            sendStatus("Подключение отменено")
            throw failure
        } catch (_: Exception) {
            kotlinx.coroutines.withContext(NonCancellable) {
                disconnectResources()
            }
            sendStatus("Не удалось подключиться. Проверьте профиль и сеть.")
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
        }
    }

    /**
     * Fail closed if the physical network carrying Xray disappears.
     *
     * The current pinned adapter binds outbound traffic to the interface selected
     * at startup. We deliberately stop the tunnel on network loss rather than
     * pretending that a Wi-Fi/mobile handover is seamless or risking stale routing.
     */
    private fun monitorPhysicalNetwork(
        connectivity: ConnectivityManager,
        selectedNetwork: Network
    ) {
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .removeTransportType(NetworkCapabilities.TRANSPORT_VPN)
            .build()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onLost(network: Network) {
                if (network == selectedNetwork && physicalNetwork == selectedNetwork) {
                    serviceScope.launch {
                        updateNotification("Физическая сеть потеряна. Безопасное отключение…")
                        // If startup is still in progress, let its cancellation
                        // handler release native/TUN resources before final teardown.
                        connectJob?.cancelAndJoin()
                        disconnect()
                    }
                }
            }
        }
        connectivity.registerNetworkCallback(request, callback)
        networkCallback = callback
    }

    private suspend fun disconnect(startId: Int = 0) {
        disconnectResources()
        sendStatus("Отключено")
        stopForeground(STOP_FOREGROUND_REMOVE)
        if (startId != 0) stopSelf(startId) else stopSelf()
    }

    private fun sendStatus(message: String) {
        sendBroadcast(
            Intent(ACTION_STATUS)
                .setPackage(packageName)
                .putExtra(EXTRA_STATUS, message)
        )
    }

    private suspend fun disconnectResources() {
        val activeEngine = engine
        engine = null
        try {
            activeEngine?.stop()
        } catch (_: Exception) {
            // Continue closing the Android-owned TUN descriptor on stop errors.
        } finally {
            try {
                tunDescriptor?.close()
            } catch (_: Exception) {
                // Descriptor may already have been closed by the platform.
            }
            tunDescriptor = null
            networkCallback?.let { callback ->
                try {
                    connectivityManager?.unregisterNetworkCallback(callback)
                } catch (_: Exception) {
                    // Callback may already have been unregistered by Android.
                }
            }
            networkCallback = null
            physicalNetwork = null
            connectivityManager = null
            setUnderlyingNetworks(null)
        }
    }

    private fun stopWithFailure(startId: Int) {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "ILYA VPN",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Уведомления службы ILYA VPN"
            }
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }
    }

    private fun buildNotification(message: String): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        return builder
            .setContentTitle("ILYA VPN")
            .setContentText(message)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, buildNotification(message))
    }

    companion object {
        const val ACTION_CONNECT = "com.mirrorstudio.ilyavpn.action.CONNECT"
        const val ACTION_DISCONNECT = "com.mirrorstudio.ilyavpn.action.DISCONNECT"
        const val EXTRA_VLESS_LINK = "com.mirrorstudio.ilyavpn.extra.VLESS_LINK"
        const val ACTION_STATUS = "com.mirrorstudio.ilyavpn.action.STATUS"
        const val EXTRA_STATUS = "com.mirrorstudio.ilyavpn.extra.STATUS"

        private const val CHANNEL_ID = "ilya_vpn_status"
        private const val NOTIFICATION_ID = 1001
        private const val TUN_MTU = 1500
    }
}
