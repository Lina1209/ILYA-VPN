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
import android.util.Log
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    private val resourceCleanupMutex = Mutex()
    private var connectJob: Job? = null
    private var engine: XrayCoreEngine? = null
    private var tunDescriptor: ParcelFileDescriptor? = null
    private var physicalNetwork: Network? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var connectivityManager: ConnectivityManager? = null
    @Volatile
    private var currentStatus: String = "Отключено"
    private val networkFailureStarted = java.util.concurrent.atomic.AtomicBoolean(false)
    private val connectionGeneration = java.util.concurrent.atomic.AtomicLong(0)

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CONNECT -> {
                val rawLink = intent.getStringExtra(EXTRA_VLESS_LINK)
                startForeground(NOTIFICATION_ID, buildNotification("Подготовка VPN-туннеля"))
                runCatching { VpnProfileStore.save(this, rawLink.orEmpty()) }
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
            ACTION_QUERY_STATUS -> {
                sendStatus(currentStatus)
                // A status query may instantiate a stopped service. Do not leave
                // an idle service running, but never stop an active tunnel/startup.
                if (engine == null && connectJob?.isActive != true) {
                    stopSelf(startId)
                }
            }
            null -> {
                // START_STICKY may restart this service with a null Intent after
                // process reclamation. Restore only a previously saved profile;
                // never invent a connected state without rebuilding the tunnel.
                val savedLink = VpnProfileStore.load(this)
                if (!savedLink.isNullOrBlank() && engine == null && connectJob?.isActive != true) {
                    startForeground(
                        NOTIFICATION_ID,
                        buildNotification("Восстанавливаем VPN-подключение")
                    )
                    sendStatus("Восстанавливаем VPN-подключение…")
                    connectJob = serviceScope.launch { connect(savedLink, startId) }
                } else if (engine == null && connectJob?.isActive != true) {
                    stopSelf(startId)
                }
            }
            else -> stopSelf(startId)
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = super.onBind(intent)

    override fun onRevoke() {
        // Android has revoked VPN permission. Cancel startup, then serialize
        // teardown so native Xray shutdown completes before the TUN FD closes.
        val pendingConnect = connectJob
        pendingConnect?.cancel()
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            pendingConnect?.join()
            withContext(NonCancellable) { disconnectResources() }
            stopSelf()
        }
        super.onRevoke()
    }

    override fun onDestroy() {
        // Do not detach/close shared resources while startup cancellation is
        // still running its NonCancellable cleanup. A separate scope survives
        // serviceScope cancellation and performs ordered teardown.
        val pendingConnect = connectJob
        pendingConnect?.cancel()
        serviceScope.cancel()

        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            pendingConnect?.join()
            withContext(NonCancellable) {
                disconnectResources()
            }
        }
        super.onDestroy()
    }

    private suspend fun connect(rawLink: String, startId: Int) {
        var diagnosticStage = "подготовка"
        try {
            disconnectResources()
            // The cleanup above invalidates callbacks from the previous run.
            // Each callback captures this generation to reject delayed events.
            val generation = connectionGeneration.get()
            networkFailureStarted.set(false)

            diagnosticStage = "разбор профиля"
            val profile = VlessLink.parse(rawLink)
            diagnosticStage = "проверка сети"
            val connectivity = getSystemService(ConnectivityManager::class.java)
            val network = connectivity.activeNetwork
                ?: error("Нет доступной физической сети")
            val capabilities = connectivity.getNetworkCapabilities(network)
                ?: error("Не удалось определить тип сети")
            check(!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                "Сначала отключите другую VPN"
            }
            check(capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                "Выбранная сеть не имеет доступа к интернету"
            }
            check(capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) {
                "Выбранная сеть не является физической сетью"
            }
            val interfaceName = connectivity.getLinkProperties(network)?.interfaceName
                ?.takeIf { it.isNotBlank() }
                ?: error("Не удалось определить физический сетевой интерфейс")

            // Publish the selected physical network before registering the
            // callback so even an early loss during TUN creation is observed.
            physicalNetwork = network
            connectivityManager = connectivity
            // Register before creating the VPN interface: after establishment,
            // Android may report a virtual VPN as the app's default network.
            monitorPhysicalNetwork(connectivity, network, generation)

            diagnosticStage = "создание TUN-интерфейса Android"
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
            // Xray binds its outbound sockets to the selected interface name
            // (autoOutboundsInterface). It does not bind them through Android's
            // Network.bindSocket API, so VpnService.setUnderlyingNetworks()
            // would report a binding mode this engine does not actually use.

            diagnosticStage = "инициализация ядра Xray"
            val activeEngine = XrayCoreEngine(this)
            engine = activeEngine
            diagnosticStage = "запуск ядра Xray"
            activeEngine.start(
                config = profile,
                tunFileDescriptor = establishedTun.fd,
                underlyingInterfaceName = interfaceName
            )

            diagnosticStage = "проверка соединения через Xray"
            updateNotification("Туннель запущен; проверяем связь…")
            sendStatus("Туннель запущен; проверяем связь…")

            // This probe is executed by Xray's own Dial path, not Android's
            // app-default HTTP stack, so it measures reachability through the
            // configured proxy outbound. A failed probe does not tear down the
            // tunnel; it reports an unverified/failed internet check instead.
            try {
                val latencyMs = activeEngine.measureDelay(CONNECTIVITY_TEST_URL)
                if (latencyMs >= 0) {
                    val verified = "Соединение через VPN проверено: ${latencyMs} мс"
                    updateNotification(verified)
                    sendStatus(verified)
                } else {
                    val notVerified = "Туннель запущен; проверка интернета не пройдена"
                    updateNotification(notVerified)
                    sendStatus(notVerified)
                }
            } catch (_: Exception) {
                val notVerified = "Туннель запущен; проверка интернета не пройдена"
                updateNotification(notVerified)
                sendStatus(notVerified)
            }
        } catch (failure: CancellationException) {
            withContext(NonCancellable) {
                disconnectResources()
            }
            sendStatus("Подключение отменено")
            throw failure
        } catch (failure: Exception) {
            // Only fixed diagnostic labels are exposed; native messages may contain server data.
            val startupFailure = failure as? XrayStartupFailure
            val safeFailure = startupFailure?.safeReason ?: failure.javaClass.simpleName
            val safeDetail = startupFailure?.safeDetail ?: "детали недоступны"
            Log.e(TAG, "VPN startup failed at stage=$diagnosticStage; reason=$safeFailure")
            withContext(NonCancellable) {
                disconnectResources()
            }
            sendStatus("Не удалось запустить туннель. Этап: $diagnosticStage ($safeFailure). Диагностика: $safeDetail.")
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
        }
    }

    /**
     * Monitor the selected physical internet network, not the app's default
     * network. The latter can become the VPN overlay itself after TUN setup.
     *
     * This request observes non-VPN networks with internet capability. Only
     * loss/degradation of the exact selected upstream stops the tunnel; the
     * appearance of an unrelated second network does not. Seamless handover is
     * intentionally not attempted.
     */
    private fun monitorPhysicalNetwork(
        connectivity: ConnectivityManager,
        selectedNetwork: Network,
        generation: Long
    ) {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(
                network: Network,
                capabilities: NetworkCapabilities
            ) {
                if (
                    network == selectedNetwork &&
                    (
                        !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
                        !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                    )
                ) {
                    failClosedForNetworkChange(selectedNetwork, generation)
                }
            }

            override fun onLost(network: Network) {
                if (network == selectedNetwork) {
                    failClosedForNetworkChange(selectedNetwork, generation)
                }
            }
        }
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        connectivity.registerNetworkCallback(request, callback)
        networkCallback = callback

        // Close the small race between selecting the upstream and registering
        // the callback: if it stopped matching while registration was pending,
        // do not proceed to establish a tunnel over a stale network.
        val currentCapabilities = connectivity.getNetworkCapabilities(selectedNetwork)
        check(
            currentCapabilities != null &&
                currentCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                currentCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        ) {
            "Физическая сеть изменилась до запуска VPN"
        }
    }

    private fun failClosedForNetworkChange(selectedNetwork: Network, generation: Long) {
        // Ignore callbacks already queued by a previous connection generation.
        if (connectionGeneration.get() != generation) return
        if (physicalNetwork != selectedNetwork) return
        if (!networkFailureStarted.compareAndSet(false, true)) return
        serviceScope.launch {
            updateNotification("Физическая сеть изменилась. Безопасное отключение…")
            sendStatus("Сеть изменилась. VPN безопасно отключается…")
            // If startup is still in progress, let its cancellation handler
            // release native/TUN resources before final teardown.
            connectJob?.cancelAndJoin()
            disconnect()
        }
    }

    private suspend fun disconnect(startId: Int = 0) {
        disconnectResources()
        sendStatus("Отключено")
        stopForeground(STOP_FOREGROUND_REMOVE)
        if (startId != 0) stopSelf(startId) else stopSelf()
    }

    private fun sendStatus(message: String) {
        currentStatus = message
        sendBroadcast(
            Intent(ACTION_STATUS)
                .setPackage(packageName)
                .putExtra(EXTRA_STATUS, message)
        )
    }

    private suspend fun disconnectResources() {
        // Invalidate callback events immediately, even if resource teardown must
        // wait for another coroutine holding the cleanup mutex.
        connectionGeneration.incrementAndGet()
        resourceCleanupMutex.withLock {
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
            }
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
        const val ACTION_QUERY_STATUS = "com.mirrorstudio.ilyavpn.action.QUERY_STATUS"
        const val EXTRA_VLESS_LINK = "com.mirrorstudio.ilyavpn.extra.VLESS_LINK"
        const val ACTION_STATUS = "com.mirrorstudio.ilyavpn.action.STATUS"
        const val EXTRA_STATUS = "com.mirrorstudio.ilyavpn.extra.STATUS"

        private const val TAG = "IlyaVpnService"
        private const val CHANNEL_ID = "ilya_vpn_status"
        private const val NOTIFICATION_ID = 1001
        private const val TUN_MTU = 1500
        private const val CONNECTIVITY_TEST_URL = "https://cp.cloudflare.com/generate_204"
    }
}
