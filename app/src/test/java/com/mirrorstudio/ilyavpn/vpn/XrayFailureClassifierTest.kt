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
        assertEquals("ошибка конфигурации TUN", XrayFailureClassifier.classify(failure))
    }

    @Test
    fun keepsUnknownNativeFailureGeneric() {
        val failure = IllegalStateException("private server detail")
        assertEquals("неуточнённая ошибка ядра", XrayFailureClassifier.classify(failure))
    }
}
