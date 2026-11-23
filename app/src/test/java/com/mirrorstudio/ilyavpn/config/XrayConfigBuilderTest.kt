package com.mirrorstudio.ilyavpn.config

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class XrayConfigBuilderTest {
    @Test
    fun buildsRealityTcpConfigWithPhysicalInterfaceBinding() {
        val profile = VlessLink.parse(
            "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443" +
                "?type=tcp&security=reality&sni=cdn.example.com" +
                "&pbk=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA&sid=0123&fp=chrome"
        )

        val config = JSONObject(XrayConfigBuilder.build(profile, "wlan0"))
        val inbound = config.getJSONArray("inbounds").getJSONObject(0)
        val tun = inbound.getJSONObject("settings")
        val outbound = config.getJSONArray("outbounds").getJSONObject(0)
        val stream = outbound.getJSONObject("streamSettings")
        val reality = stream.getJSONObject("realitySettings")

        assertEquals("tun", inbound.getString("protocol"))
        assertEquals("wlan0", tun.getString("autoOutboundsInterface"))
        assertEquals("reality", stream.getString("security"))
        assertEquals("cdn.example.com", reality.getString("serverName"))
        assertEquals(
            "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
            reality.getString("password")
        )
        assertEquals("vless", outbound.getString("protocol"))
    }

    @Test
    fun rejectsUnencryptedVlessProfile() {
        val profile = VlessLink.parse(
            "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443?type=tcp&security=none"
        )
        assertThrows(IllegalArgumentException::class.java) {
            XrayConfigBuilder.build(profile, "wlan0")
        }
    }

    @Test
    fun rejectsMissingPhysicalInterface() {
        val profile = VlessLink.parse(
            "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443?type=tcp&security=tls"
        )
        assertThrows(IllegalArgumentException::class.java) {
            XrayConfigBuilder.build(profile, "")
        }
    }
}
