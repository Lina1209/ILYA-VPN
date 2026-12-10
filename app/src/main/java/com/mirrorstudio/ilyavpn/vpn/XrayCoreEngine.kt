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
            // Native messages may contain server details; never forward them to logs.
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
            // Build separately so local validation errors are not mislabeled as native
            // Xray config-load failures.
            val configJson = XrayConfigBuilder.build(config, underlyingInterfaceName)
            val nextController = Libv2ray.newCoreController(callback)

            try {
                nextController.startLoop(configJson, tunFileDescriptor)
                check(nextController.isRunning) { "Xray не подтвердил запуск" }
                controller = nextController
            } catch (failure: Throwable) {
                try {
                    nextController.stopLoop()
                } catch (_: Exception) {
                    // Preserve the original startup error.
                }
                if (failure is CancellationException) throw failure
                throw XrayStartupFailure(
                    XrayFailureClassifier.classify(failure),
                    XrayFailureClassifier.safeDetail(failure),
                    failure
                )
            }
        }
    }

    override suspend fun measureDelay(url: String): Long = lifecycleMutex.withLock {
        require(url.startsWith("https://")) { "Проверочный адрес должен использовать HTTPS" }
        val active = controller ?: error("Xray ещё не запущен")
        withContext(Dispatchers.IO) { active.measureDelay(url) }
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
            Libv2ray.initCoreEnv("", "")
            initialized = true
        }
    }

    private companion object {
        val INIT_LOCK = Any()
        @Volatile var initialized: Boolean = false
    }
}

/**
 * Only fixed, non-sensitive diagnostic labels are exposed to the UI.
 * The native exception remains as a cause but is never logged or displayed.
 */
internal class XrayStartupFailure(
    val safeReason: String,
    val safeDetail: String,
    cause: Throwable
) : Exception(safeReason, cause)

internal object XrayFailureClassifier {
    fun safeDetail(failure: Throwable): String {
        val raw = generateSequence(failure) { it.cause }
            .mapNotNull { it.message }
            .joinToString(" | ")
        if (raw.isBlank()) return "текст нативной ошибки отсутствует"

        // Native config errors can echo profile values. Remove links, identifiers,
        // addresses, hostnames, credentials, and long key-like strings before UI display.
        return raw
            .replace(Regex("(?i)vless://\\\\S+"), "vless://[скрыто]")
            .replace(Regex("(?i)(password|publickey|shortid|servername|address|host|uuid|id)\\\\s*[:=]\\\\s*[^,;\\\\s}]+"), "$1=[скрыто]")
            .replace(Regex("(?i)\\\\b[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}\\\\b"), "[идентификатор скрыт]")
            .replace(Regex("\\\\b(?:[0-9]{1,3}\\\\.){3}[0-9]{1,3}\\\\b"), "[адрес скрыт]")
            .replace(Regex("(?i)\\\\b(?:[a-z0-9-]+\\\\.)+[a-z]{2,}\\\\b"), "[имя узла скрыто]")
            .replace(Regex("\\\\b[A-Za-z0-9_+/=-]{32,}\\\\b"), "[ключ скрыт]")
            .replace(Regex("/data/(?:user|app)/[^\\\\s,;]+"), "[путь скрыт]")
            .replace(Regex("\\\\s+"), " ")
            .trim()
            .take(260)
    }

    fun classify(failure: Throwable): String {
        val messages = generateSequence(failure) { it.cause }
            .mapNotNull { it.message }
            .joinToString(" ")
            .lowercase()

        return when {
            "unknown transport protocol" in messages ||
                "config: unknown transport" in messages ->
                "неподдерживаемый тип транспорта"

            "failed to build reality config" in messages ||
                "reality: empty" in messages ||
                "reality only supports" in messages ||
                ("reality" in messages && listOf("public key", "password", "short id", "shortid", "fingerprint").any { it in messages }) ->
                "ошибка параметров REALITY"

            "vless settings" in messages ||
                "vless vnext" in messages ||
                "vless users" in messages ||
                "failed to build outbound handler for protocol vless" in messages ->
                "ошибка параметров VLESS"

            "inappropriate ioctl for device" in messages ||
                "inappropriate ioctl" in messages ||
                "not a typewriter" in messages ->
                "Android не смог выполнить проверку TUN-интерфейса через ioctl"

            "tungetiff" in messages || "get tun interface name" in messages ->
                "Android не смог прочитать имя TUN-интерфейса"

            ("tun" in messages || "file descriptor" in messages || "fd " in messages ||
                "xray.tun.fd" in messages) &&
                ("bad file descriptor" in messages || "badf" in messages ||
                    "invalid file descriptor" in messages || "invalid xray.tun.fd" in messages) ->
                "Android получил недействительный TUN-дескриптор"

            "invalid argument" in messages && ("tun" in messages || "file descriptor" in messages) ->
                "Android отклонил операцию с TUN-дескриптором (invalid argument)"

            ("autooutboundsinterface" in messages || "outbound interface" in messages || "bindtodevice" in messages) &&
                ("no such device" in messages || "network is down" in messages ||
                    "cannot assign requested address" in messages || "operation not permitted" in messages ||
                    "permission denied" in messages) ->
                "не удалось привязать Xray к Wi-Fi-интерфейсу"

            ("file descriptor" in messages || "tun fd" in messages || "tunfd" in messages || "xray.tun.fd" in messages) &&
                ("operation not permitted" in messages || "permission denied" in messages) ->
                "Android запретил доступ к TUN-дескриптору"

            // AndroidLibXrayLite constructs the Android TUN from the FD while
            // Xray builds the inbound. Some native syscall errors contain only
            // EPERM/EACCES and omit the descriptor name, so classify them only
            // when the nested error explicitly identifies the TUN inbound.
            ("failed to build inbound config" in messages ||
                "failed to build inbound handler for protocol tun" in messages ||
                "failed to load inbound detour config for protocol tun" in messages) &&
                ("operation not permitted" in messages || "permission denied" in messages) ->
                "Android запретил Xray доступ к TUN-дескриптору при создании входа"

            "failed to build inbound config" in messages ||
                "failed to build inbound handler for protocol tun" in messages ->
                "Xray не смог создать TUN-вход; причина не классифицирована"

            ("tun" in messages && listOf("invalid", "unsupported", "not set").any { it in messages }) ->
                "ошибка параметров TUN"

            "failed to build routing configuration" in messages ||
                "invalid field rule" in messages ||
                "neither outboundtag nor balancertag" in messages ->
                "ошибка маршрутизации"

            "failed to build stream settings" in messages ||
                "unknown security" in messages ||
                "failed to build tls config" in messages ->
                "ошибка транспортных настроек"

            "config error:" in messages ||
                "configuration error:" in messages ||
                "config load error:" in messages ||
                "failed to load config" in messages ||
                "failed to parse config" in messages ->
                "Xray отклонил конфигурацию; причина не классифицирована"

            (( "reality" in messages || "vision" in messages) &&
                listOf("public key", "short id", "shortid", "fingerprint", "flow").any { it in messages }) ->
                "ошибка параметров REALITY"

            ( "tun" in messages || "file descriptor" in messages || "fd " in messages) &&
                listOf("inbound", "descriptor", "file", "tun").any { it in messages } ->
                "ошибка TUN-интерфейса"

            "core init failed:" in messages ||
                "core initialization failed:" in messages ||
                "instance creation failed:" in messages ->
                "ошибка инициализации ядра"

            "startup failed:" in messages ->
                "ошибка запуска ядра"

            else -> "неуточнённая ошибка ядра"
        }
    }
}
