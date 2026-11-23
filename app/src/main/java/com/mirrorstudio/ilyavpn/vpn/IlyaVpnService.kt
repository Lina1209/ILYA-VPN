package com.mirrorstudio.ilyavpn.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.net.VpnService
import android.content.Intent
import android.os.Build
import android.os.IBinder

/**
 * Integration shell only.
 *
 * This class deliberately does NOT establish a VPN interface or claim a connection.
 * A verified engine and TUN packet-forwarding implementation must be integrated first.
 */
class IlyaVpnService : VpnService() {

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = buildNotification()
        startForeground(NOTIFICATION_ID, notification)
        stopSelf(startId)
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "ILYA VPN",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Уведомления службы ILYA VPN"
            }
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        return builder
            .setContentTitle("ILYA VPN")
            .setContentText("Сетевой движок ещё не подключён")
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setOngoing(false)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "ilya_vpn_status"
        private const val NOTIFICATION_ID = 1001
    }
}
