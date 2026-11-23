package com.mirrorstudio.ilyavpn.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class VlessLinkTest {
    @Test
    fun parsesBasicTcpLink() {
        val parsed = VlessLink.parse(
            "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443?type=tcp&security=none#Home"
        )
        assertEquals("example.com", parsed.address)
        assertEquals(443, parsed.port)
        assertEquals("tcp", parsed.transport)
        assertEquals("Home", parsed.name)
        assertNull(parsed.publicKey)
    }

    @Test
    fun parsesRealityAndAllowsEmptyShortId() {
        val parsed = VlessLink.parse(
            "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443?security=reality&type=tcp&sni=cdn.example.com&pbk=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA&sid=&fp=chrome"
        )
        assertEquals("reality", parsed.security)
        assertEquals("cdn.example.com", parsed.serverName)
        assertEquals("", parsed.shortId)
    }

    @Test
    fun rejectsInvalidPort() {
        assertThrows(VlessParseException::class.java) {
            VlessLink.parse("vless://123e4567-e89b-12d3-a456-426614174000@example.com:70000")
        }
    }

    @Test
    fun rejectsUnsupportedTransport() {
        assertThrows(VlessParseException::class.java) {
            VlessLink.parse(
                "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443?type=kcp"
            )
        }
    }

    @Test
    fun rejectsRealityWithoutPublicKey() {
        assertThrows(VlessParseException::class.java) {
            VlessLink.parse(
                "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443?security=reality&sni=example.com"
            )
        }
    }
    @Test
    fun rejectsRealityPublicKeyWithWrongLength() {
        assertThrows(VlessParseException::class.java) {
            VlessLink.parse(
                "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443?security=reality&sni=example.com&pbk=abc"
            )
        }
    }

    @Test
    fun preservesLiteralPlusInUriQueryValues() {
        val parsed = VlessLink.parse(
            "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443" +
                "?type=ws&security=tls&host=cdn+edge.example.com&path=%2Fedge%2Bsecure"
        )
        assertEquals("cdn+edge.example.com", parsed.host)
        assertEquals("/edge+secure", parsed.path)
    }

    @Test
    fun parsesWebSocketHostHeader() {
        val parsed = VlessLink.parse(
            "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443?type=ws&security=tls&host=cdn.example.com&path=%2Fedge"
        )
        assertEquals("cdn.example.com", parsed.host)
        assertEquals("/edge", parsed.path)
    }

    @Test
    fun rejectsRealityOverWebSocketForPinnedCore() {
        assertThrows(VlessParseException::class.java) {
            VlessLink.parse(
                "vless://123e4567-e89b-12d3-a456-426614174000@example.com:443" +
                    "?type=ws&security=reality&sni=cdn.example.com" +
                    "&pbk=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
            )
        }
    }

}
