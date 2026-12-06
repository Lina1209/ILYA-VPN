package com.mirrorstudio.ilyavpn.vpn

import android.content.Context
import go.Seq
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import com.mirrorstudio.ilyavpn.config.VlessLink
import com.mirrorstudio.ilyavpn.config.XrayConfigBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Lifecycle adapter for the pinned AndroidLibXrayLite AAR.
 *
 * This class starts the Xray core against an already-established Android TUN FD.
 * The owning VpnService remains responsible for creating/closing the TUN interface,
 * selecting the active physical network, and stopping this engine before closing it.
 */
class XrayCoreEngine(context: Context) : VpnEngine {
    private val appContext = context.applicationContext
    private val lifecycleMutex = Mutex()

    @Volatile
    private var controller: CoreController? = null

    private val callback = object : CoreCallbackHandler {
        override fun startup(): Long = 0L

        override fun shutdown(): Long = 0L

        override fun onEmitStatus(status: Long, message: String): Long {
            // Do not forward native messages to user-visible logs: they may contain
            // server details. The service observes successful start/stop by return.
            return 0L
        }
    }

    override suspend fun start(
        config: VlessLink,
        tunFileDescriptor: Int,
        underlyingInterfaceName: String
    ) = lifecycleMutex.withLock {
        require(tunFileDescriptor > 0) { "Некорректный дескриптор VPN-интерфейса" }
        check(controller == null) { "Xray уже запущен" }

        withContext(Dispatchers.IO) {
            initializeCoreEnvironment()
            val configJson = XrayConfigBuilder.build(config, underlyingInterfaceName)
            val nextController = Libv2ray.newCoreController(callback)

            try {
                nextController.startLoop(configJson, tunFileDescriptor)
                check(nextController.isRunning) {
                    "Xray не подтвердил запуск"
                }
                controller = nextController
            } catch (failure: Throwable) {
                try {
                    nextController.stopLoop()
                } catch (_: Exception) {
                    // Preserve the original startup error.
                }
                if (failure is CancellationException) throw failure
                throw XrayStartupFailure(classifyStartupFailure(failure), failure)
            }
        }
    }

    override suspend fun measureDelay(url: String): Long = lifecycleMutex.withLock {
        require(url.startsWith("https://")) { "Проверочный адрес должен использовать HTTPS" }
        val active = controller ?: error("Xray ещё не запущен")
        withContext(Dispatchers.IO) {
            active.measureDelay(url)
        }
    }

    override suspend fun stop() = lifecycleMutex.withLock {
        withContext(Dispatchers.IO) {
            val active = controller ?: return@withContext
            try {
                active.stopLoop()
            } finally {
                controller = null
            }
        }
    }

    private fun initializeCoreEnvironment() {
        synchronized(INIT_LOCK) {
            if (initialized) return
            Seq.setContext(appContext)
            // Empty paths use the Android asset fallback bundled in the verified AAR.
            // No XUDP key is generated or hardcoded.
            Libv2ray.initCoreEnv("", "")
            initialized = true
        }
    }

    private companion object {
        val INIT_LOCK = Any()

        @Volatile
        var initialized: Boolean = false
    }
}


/**
 * Contains only a fixed, non-sensitive diagnostic label. The native exception
 * is retained as a cause for internal debugging but is never shown or logged.
 */
internal class XrayStartupFailure(
    val safeReason: String,
    cause: Throwable
) : Exception(safeReason, cause)

private fun classifyStartupFailure(failure: Throwable): String {
    val nativeMessages = generateSequence(failure) { it.cause }
        .mapNotNull { it.message }
        .joinToString(" ")
        .lowercase()

    return when {
        "config error:" in nativeMessages ||
            "configuration error:" in nativeMessages ||
            "config load error:" in nativeMessages ->
            "ошибка чтения конфигурации"
        "core init failed:" in nativeMessages ||
            "core initialization failed:" in nativeMessages ||
            "instance creation failed:" in nativeMessages ->
            "ошибка инициализации ядра"
        "startup failed:" in nativeMessages ->
            "ошибка запуска ядра"
        else -> "неуточнённая ошибка ядра"
    }
}
