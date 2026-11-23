package com.mirrorstudio.ilyavpn.vpn

import com.mirrorstudio.ilyavpn.config.VlessLink

/**
 * Contract for a real VPN engine implementation.
 *
 * Implementations must own and correctly close all native resources.
 * They must never log credentials, UUIDs, private keys, or full share links.
 *
 * This interface is not an engine implementation. The app must remain in a
 * non-connected state until a verified adapter is installed and reports success.
 */
interface VpnEngine {
    /**
     * Starts the engine using the already-established Android TUN descriptor.
     *
     * The implementation must validate the descriptor, configure packet
     * forwarding, and throw on any startup failure. Returning normally means
     * the engine has actually started, not merely that a request was queued.
     */
    suspend fun start(
        config: VlessLink,
        tunFileDescriptor: Int
    )

    /**
     * Stops the engine and releases native resources. Must be safe to call
     * after partial startup failure.
     */
    suspend fun stop()
}
