package com.mirrorstudio.ilyavpn.vpn

import com.mirrorstudio.ilyavpn.config.VlessLink

/**
 * Contract for an engine that consumes an Android-established TUN descriptor.
 *
 * Implementations must own native resources and must never log credentials,
 * UUIDs, public keys, or full share links.
 */
interface VpnEngine {
    suspend fun start(
        config: VlessLink,
        tunFileDescriptor: Int,
        underlyingInterfaceName: String
    )

    /** Measures HTTP reachability through the active Xray core; returns latency in ms. */
    suspend fun measureDelay(url: String): Long

    /** Safe after partial startup failure; releases the native engine. */
    suspend fun stop()
}
