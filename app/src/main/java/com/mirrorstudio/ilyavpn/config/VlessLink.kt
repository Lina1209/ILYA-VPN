package com.mirrorstudio.ilyavpn.config

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * Parses a VLESS share URI into validated, protocol-neutral connection data.
 *
 * This parser does not create an Xray configuration, start a tunnel, or connect
 * to a server. Engine-specific mapping must be implemented and reviewed separately.
 */
data class VlessLink(
    val id: String,
    val address: String,
    val port: Int,
    val transport: String,
    val security: String,
    val name: String,
    val serverName: String?,
    val publicKey: String?,
    val shortId: String?,
    val fingerprint: String?,
    val path: String?,
    val serviceName: String?,
    val host: String?,
    val authority: String?,
    val flow: String?
) {
    companion object {
        private val UUID_PATTERN =
            Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
        private val SHORT_ID_PATTERN = Regex("^[0-9a-fA-F]{0,16}$")
        private val FINGERPRINTS = setOf("chrome", "firefox", "safari", "ios", "android", "edge", "360", "qq", "random")

        fun parse(value: String): VlessLink {
            val input = value.trim()
            if (input.isEmpty()) fail("Ссылка пуста")
            if (input.length > 8192) fail("Ссылка слишком длинная")

            val uri = try {
                URI(input)
            } catch (_: Exception) {
                fail("Неверный формат ссылки")
            }

            if (!uri.scheme.equals("vless", ignoreCase = true)) {
                fail("Поддерживаются только ссылки VLESS")
            }

            val userInfo = uri.rawUserInfo?.let(::decode)
                ?: fail("В ссылке отсутствует UUID")
            if (!UUID_PATTERN.matches(userInfo)) fail("UUID имеет неверный формат")
            try {
                UUID.fromString(userInfo)
            } catch (_: IllegalArgumentException) {
                fail("UUID имеет неверный формат")
            }

            val host = uri.host?.takeIf { it.isNotBlank() }
                ?: fail("Не удалось определить адрес сервера")
            if (host.any { it.isWhitespace() }) fail("Адрес сервера содержит недопустимые символы")
            val port = uri.port
            if (port !in 1..65535) fail("Порт должен быть от 1 до 65535")

            val query = parseQuery(uri.rawQuery)
            val encryption = query["encryption"] ?: "none"
            if (encryption != "none") fail("Для VLESS поддерживается encryption=none")

            val transport = (query["type"] ?: "tcp").lowercase()
            if (transport !in setOf("tcp", "ws", "grpc")) {
                fail("Пока поддерживаются транспорты TCP, WS и gRPC")
            }

            val security = (query["security"] ?: "none").lowercase()
            if (security !in setOf("none", "tls", "reality")) {
                fail("Поддерживаются режимы безопасности none, tls и reality")
            }

            val serverName = query["sni"]?.takeIf { it.isNotBlank() }
                ?: query["servername"]?.takeIf { it.isNotBlank() }
                ?: if (security == "tls") host else null
            val publicKey = query["pbk"]?.takeIf { it.isNotBlank() }
            val shortId = query["sid"]
            val fingerprint = query["fp"]?.lowercase()
            val flow = query["flow"]?.takeIf { it.isNotBlank() }

            if (security == "reality") {
                if (transport == "ws") fail("Reality в этой версии Xray не поддерживает WebSocket")
                if (publicKey == null) fail("Для Reality отсутствует публичный ключ pbk")
                val decodedKey = try {
                    java.util.Base64.getUrlDecoder().decode(publicKey)
                } catch (_: IllegalArgumentException) {
                    fail("Публичный ключ Reality имеет неверный формат")
                }
                if (decodedKey.size != 32) fail("Публичный ключ Reality должен содержать 32 байта")
                if (serverName == null) fail("Для Reality отсутствует имя сервера sni")
                if (shortId != null && (!SHORT_ID_PATTERN.matches(shortId) || shortId.length % 2 != 0)) {
                    fail("Short ID должен содержать до 16 шестнадцатеричных символов с чётной длиной")
                }
            }
            if (fingerprint != null && fingerprint !in FINGERPRINTS) {
                fail("Неизвестный TLS fingerprint")
            }
            if (flow != null && flow != "xtls-rprx-vision") {
                fail("Неподдерживаемый параметр flow")
            }
            if (flow != null && (security != "reality" || transport != "tcp")) {
                fail("Flow xtls-rprx-vision допустим только для Reality с TCP")
            }

            val path = query["path"]?.takeIf { it.isNotBlank() }
            val serviceName = query["serviceName"]?.takeIf { it.isNotBlank() }
            val hostHeader = query["host"]?.takeIf { it.isNotBlank() }
            val authority = query["authority"]?.takeIf { it.isNotBlank() }
            if (transport == "grpc" && serviceName == null) {
                fail("Для gRPC необходимо указать serviceName")
            }

            val name = uri.rawFragment?.let(::decode)?.takeIf { it.isNotBlank() }
                ?: "$host:$port"

            return VlessLink(
                id = userInfo,
                address = host,
                port = port,
                transport = transport,
                security = security,
                name = name,
                serverName = serverName,
                publicKey = publicKey,
                shortId = shortId,
                fingerprint = fingerprint,
                path = path,
                serviceName = serviceName,
                host = hostHeader,
                authority = authority,
                flow = flow
            )
        }

        private fun parseQuery(rawQuery: String?): Map<String, String> {
            if (rawQuery.isNullOrBlank()) return emptyMap()
            val result = linkedMapOf<String, String>()
            rawQuery.split("&").forEach { item ->
                if (item.isEmpty()) return@forEach
                val parts = item.split("=", limit = 2)
                val key = decode(parts[0])
                val value = if (parts.size == 2) decode(parts[1]) else ""
                if (key.isBlank()) fail("Обнаружен пустой параметр")
                if (result.containsKey(key)) fail("Параметр $key указан несколько раз")
                result[key] = value
            }
            return result
        }

        private fun decode(value: String): String = try {
            // In a URI query, '+' is a literal plus unless encoded as form data.
            // Protect it before URLDecoder so SNI, paths and labels round-trip.
            URLDecoder.decode(
                value.replace("+", "%2B"),
                StandardCharsets.UTF_8.name()
            )
        } catch (_: IllegalArgumentException) {
            fail("Некорректное кодирование ссылки")
        }

        private fun fail(message: String): Nothing = throw VlessParseException(message)
    }
}

class VlessParseException(message: String) : IllegalArgumentException(message)
