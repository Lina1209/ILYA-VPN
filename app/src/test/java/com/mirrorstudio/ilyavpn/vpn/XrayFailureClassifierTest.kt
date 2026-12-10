package com.mirrorstudio.ilyavpn.vpn

import org.junit.Assert.assertEquals
import org.junit.Test

class XrayFailureClassifierTest {
    @Test
    fun classifiesNativeConfigLoadFailureWithoutExposingMessage() {
        val failure = IllegalStateException("Config error: invalid field secret-value")
        assertEquals(
            "Xray отклонил конфигурацию; причина не классифицирована",
            XrayFailureClassifier.classify(failure)
        )
    }

    @Test
    fun classifiesRealityParameterFailure() {
        val failure = IllegalStateException("REALITY: invalid public key")
        assertEquals("ошибка параметров REALITY", XrayFailureClassifier.classify(failure))
    }

    @Test
    fun classifiesTunDescriptorFailure() {
        val failure = IllegalStateException("tun inbound: invalid file descriptor")
        assertEquals("Android получил недействительный TUN-дескриптор", XrayFailureClassifier.classify(failure))
    }

    @Test
    fun identifiesAndroidTunIoctlFailure() {
        val failure = IllegalStateException("tun inbound: inappropriate ioctl for device")
        assertEquals(
            "Android не смог выполнить проверку TUN-интерфейса через ioctl",
            XrayFailureClassifier.classify(failure)
        )
    }

    @Test
    fun doesNotMislabelGenericTunInboundConstructionFailureAsConfigError() {
        val failure = IllegalStateException("failed to build inbound config for protocol tun")
        assertEquals(
            "Xray не смог создать TUN-вход; причина не классифицирована",
            XrayFailureClassifier.classify(failure)
        )
    }

    @Test
    fun identifiesAndroidTunInterfaceLookupFailure() {
        val failure = IllegalStateException("tun: TUNGETIFF failed: invalid argument")
        assertEquals(
            "Android не смог прочитать имя TUN-интерфейса",
            XrayFailureClassifier.classify(failure)
        )
    }

    @Test
    fun identifiesRejectedTunDescriptor() {
        val failure = IllegalStateException("tun inbound: bad file descriptor")
        assertEquals(
            "Android получил недействительный TUN-дескриптор",
            XrayFailureClassifier.classify(failure)
        )
    }

    @Test
    fun identifiesWifiInterfaceBindingFailure() {
        val failure = IllegalStateException("autoOutboundsInterface: no such device")
        assertEquals(
            "не удалось привязать Xray к Wi-Fi-интерфейсу",
            XrayFailureClassifier.classify(failure)
        )
    }

    /**
     * Regression: an outbound socket binding EPERM may be wrapped in a TUN
     * context, but it must be reported as a physical-interface binding failure.
     */
    @Test
    fun prioritizesWifiBindingPermissionFailureOverTunContext() {
        val failure = IllegalStateException(
            "tun inbound: autoOutboundsInterface bind: operation not permitted"
        )
        assertEquals(
            "не удалось привязать Xray к Wi-Fi-интерфейсу",
            XrayFailureClassifier.classify(failure)
        )
    }

    /**
     * The descriptor-specific label requires an explicit file-descriptor
     * indicator; a generic "tun" context is not sufficient.
     */
    @Test
    fun identifiesExplicitTunDescriptorPermissionFailure() {
        val failure = IllegalStateException("TUN file descriptor: operation not permitted")
        assertEquals(
            "Android запретил доступ к TUN-дескриптору",
            XrayFailureClassifier.classify(failure)
        )
    }

    @Test
    fun identifiesPermissionFailureWhileXrayBuildsAndroidTunInbound() {
        val failure = IllegalStateException(
            "failed to build inbound config with tag android-tun: " +
                "failed to build inbound handler for protocol tun: operation not permitted"
        )
        assertEquals(
            "Android запретил Xray доступ к TUN-дескриптору при создании входа",
            XrayFailureClassifier.classify(failure)
        )
    }


    @Test
    fun safeDetailKeepsNativeReasonButRedactsProfileSecrets() {
        val failure = IllegalStateException(
            "failed to build inbound handler for protocol tun: " +
                "serverName=fi.example.net address=203.0.113.8 " +
                "id=123e4567-e89b-12d3-a456-426614174000"
        )
        val detail = XrayFailureClassifier.safeDetail(failure)
        org.junit.Assert.assertTrue(detail.contains("failed to build inbound handler for protocol tun"))
        org.junit.Assert.assertFalse(detail.contains("fi.example.net"))
        org.junit.Assert.assertFalse(detail.contains("203.0.113.8"))
        org.junit.Assert.assertFalse(detail.contains("123e4567-e89b-12d3-a456-426614174000"))
    }

    @Test
    fun keepsUnknownNativeFailureGeneric() {
        val failure = IllegalStateException("private server detail")
        assertEquals("неуточнённая ошибка ядра", XrayFailureClassifier.classify(failure))
    }
}
