package com.mirrorstudio.ilyavpn.config

import org.json.JSONArray
import org.json.JSONObject

/**
 * Builds a minimal Xray configuration for one VLESS profile and an Android-owned TUN FD.
 *
 * The Android VpnService creates the interface; Xray consumes its file descriptor.
 * Xray's Android TUN implementation requires an explicit physical interface name
 * for binding its own outbound sockets away from the VPN interface.
 */
object XrayConfigBuilder {
    fun build(profile: VlessLink, underlyingInterfaceName: String): String {
        require(underlyingInterfaceName.isNotBlank()) {
            "Не удалось определить физический сетевой интерфейс"
        }
        require(underlyingInterfaceName.length <= 15 &&
            underlyingInterfaceName.matches(Regex("[A-Za-z0-9_.-]+"))) {
            "Недопустимое имя физического сетевого интерфейса"
        }
        require(profile.security == "tls" || profile.security == "reality") {
            "Для безопасного подключения VLESS требуется TLS или Reality"
        }

        // Xray VLESS outbound expects settings.vnext[] -> users[].
        // The UUID, encryption and optional Vision flow belong to the user entry,
        // not directly to the outbound settings object.
        val user = JSONObject()
            .put("id", profile.id)
            .put("encryption", "none")
        profile.flow?.let { user.put("flow", it) }

        val server = JSONObject()
            .put("address", profile.address)
            .put("port", profile.port)
            .put("users", JSONArray().put(user))

        val outboundSettings = JSONObject()
            .put("vnext", JSONArray().put(server))

        val streamSettings = JSONObject()
            .put("network", when (profile.transport) {
                "tcp" -> "tcp"
                "ws" -> "ws"
                "grpc" -> "grpc"
                else -> throw IllegalArgumentException("Неподдерживаемый транспорт")
            })
            .put("security", profile.security)

        when (profile.security) {
            "tls" -> {
                val tls = JSONObject()
                    .put("serverName", profile.serverName ?: profile.address)
                profile.fingerprint?.let { tls.put("fingerprint", it) }
                if (profile.transport == "grpc") {
                    tls.put("alpn", JSONArray().put("h2"))
                }
                streamSettings.put("tlsSettings", tls)
            }
            "reality" -> {
                val reality = JSONObject()
                    .put("serverName", requireNotNull(profile.serverName))
                    .put("fingerprint", profile.fingerprint ?: "chrome")
                    .put("password", requireNotNull(profile.publicKey))
                    .put("shortId", profile.shortId ?: "")
                    .put("spiderX", "/")
                streamSettings.put("realitySettings", reality)
            }
        }

        when (profile.transport) {
            "ws" -> {
                val ws = JSONObject()
                    .put("path", profile.path ?: "/")
                profile.host?.let { ws.put("host", it) }
                streamSettings.put("wsSettings", ws)
            }
            "grpc" -> {
                val grpc = JSONObject()
                    .put("serviceName", requireNotNull(profile.serviceName))
                profile.authority?.let { grpc.put("authority", it) }
                streamSettings.put("grpcSettings", grpc)
            }
        }

        val tunSettings = JSONObject()
            .put("mtu", 1500)
            .put("autoOutboundsInterface", underlyingInterfaceName)

        val tunInbound = JSONObject()
            .put("tag", "android-tun")
            .put("protocol", "tun")
            .put("settings", tunSettings)

        val vlessOutbound = JSONObject()
            .put("tag", "vless-proxy")
            .put("protocol", "vless")
            .put("settings", outboundSettings)
            .put("streamSettings", streamSettings)

        // Explicitly send every packet received from Android's TUN to VLESS.
        // This avoids relying on Xray's implicit "first outbound" fallback.
        val routingRule = JSONObject()
            .put("type", "field")
            .put("inboundTag", JSONArray().put("android-tun"))
            .put("outboundTag", "vless-proxy")
        val routing = JSONObject()
            .put("rules", JSONArray().put(routingRule))

        return JSONObject()
            .put("log", JSONObject().put("loglevel", "warning"))
            .put("inbounds", JSONArray().put(tunInbound))
            .put("outbounds", JSONArray().put(vlessOutbound))
            .put("routing", routing)
            .toString()
    }
}
