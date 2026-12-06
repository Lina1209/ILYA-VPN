package com.mirrorstudio.ilyavpn.config

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class XrayConfigBuilderTest {
    private val uuid = "123e4567-e89b-12d3-a456-426614174000"

    @Test
    fun buildsPinnedSimplifiedVlessOutboundAndBindsPhysicalInterface() {
        val profile = VlessLink.parse(
            "vless://$uuid@vpn.example.com:443?type=tcp&security=tls&sni=cdn.example.com"
        )

        val config = JSONObject(XrayConfigBuilder.build(profile, "wlan0"))
        val outbound = config.getJSONArray("outbounds").getJSONObject(0)
        val settings = outbound.getJSONObject("settings")
        val tun = config.getJSONArray("inbounds").getJSONObject(0)
            .getJSONObject("settings")

        assertEquals("vless", outbound.getString("protocol"))
        assertEquals("vpn.example.com", settings.getString("address"))
        assertEquals(443, settings.getInt("port"))
        assertEquals(uuid, settings.getString("id"))
        assertEquals("none", settings.getString("encryption"))
        assertFalse(settings.has("vnext"))
        assertEquals("wlan0", tun.getString("autoOutboundsInterface"))
        assertEquals(1500, tun.getInt("mtu"))

        val route = config.getJSONObject("routing").getJSONArray("rules").getJSONObject(0)
        assertEquals("field", route.getString("type"))
        assertEquals("android-tun", route.getJSONArray("inboundTag").getString(0))
        assertEquals("vless-proxy", route.getString("outboundTag"))
    }

    @Test
    fun keepsVisionFlowInPinnedSimplifiedVlessSettings() {
        val profile = VlessLink.parse(
            "vless://$uuid@vpn.example.com:443?type=tcp&security=reality" +
                "&sni=cdn.example.com" +
                "&pbk=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA" +
                "&sid=abcd&fp=chrome&flow=xtls-rprx-vision"
        )

        val config = JSONObject(XrayConfigBuilder.build(profile, "wlan0"))
        val settings = config.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("settings")

        assertEquals("xtls-rprx-vision", settings.getString("flow"))
    }

    @Test
    fun mapsRealityPasswordAndShortId() {
        val profile = VlessLink.parse(
            "vless://$uuid@vpn.example.com:443?type=tcp&security=reality" +
                "&sni=cdn.example.com" +
                "&pbk=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA" +
                "&sid=abcd&fp=chrome"
        )

        val config = JSONObject(XrayConfigBuilder.build(profile, "rmnet_data0"))
        val outbound = config.getJSONArray("outbounds").getJSONObject(0)
        val reality = outbound.getJSONObject("streamSettings")
            .getJSONObject("realitySettings")

        assertEquals("cdn.example.com", reality.getString("serverName"))
        assertEquals("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA", reality.getString("password"))
        assertEquals("abcd", reality.getString("shortId"))
        assertEquals("chrome", reality.getString("fingerprint"))
    }

    @Test
    fun rejectsInsecureProfileWithoutTlsOrReality() {
        val profile = VlessLink.parse(
            "vless://$uuid@vpn.example.com:443?type=tcp&security=none"
        )

        assertThrows(IllegalArgumentException::class.java) {
            XrayConfigBuilder.build(profile, "wlan0")
        }
    }

    @Test
    fun rejectsInvalidPhysicalInterfaceName() {
        val profile = VlessLink.parse(
            "vless://$uuid@vpn.example.com:443?type=tcp&security=tls"
        )

        assertThrows(IllegalArgumentException::class.java) {
            XrayConfigBuilder.build(profile, "wlan0;malicious")
        }
    }

    @Test
    fun mapsWebSocketTransportToXraysExpectedName() {
        val wsProfile = VlessLink.parse(
            "vless://$uuid@vpn.example.com:443?type=ws&security=tls" +
                "&host=cdn.example.com&path=%2Fedge"
        )
        val wsConfig = JSONObject(XrayConfigBuilder.build(wsProfile, "wlan0"))
        val wsOutbound = wsConfig.getJSONArray("outbounds").getJSONObject(0)
        val wsStream = wsOutbound.getJSONObject("streamSettings")

        assertEquals("websocket", wsStream.getString("network"))
        assertEquals("/edge", wsStream.getJSONObject("wsSettings").getString("path"))
        assertEquals("cdn.example.com", wsStream.getJSONObject("wsSettings").getString("host"))
    }

    @Test
    fun includesGrpcTransportSettings() {
        val grpcProfile = VlessLink.parse(
            "vless://$uuid@vpn.example.com:443?type=grpc&security=tls" +
                "&serviceName=tunnel&authority=cdn.example.com"
        )
        val grpcConfig = JSONObject(XrayConfigBuilder.build(grpcProfile, "wlan0"))
        val grpcStream = grpcConfig.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings")

        assertEquals("grpc", grpcStream.getString("network"))
        assertEquals("tunnel", grpcStream.getJSONObject("grpcSettings").getString("serviceName"))
        assertEquals("cdn.example.com", grpcStream.getJSONObject("grpcSettings").getString("authority"))
    }
}
