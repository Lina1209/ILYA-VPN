package com.mirrorstudio.ilyavpn

import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.net.VpnService
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.mirrorstudio.ilyavpn.config.VlessLink
import com.mirrorstudio.ilyavpn.config.VlessParseException
import com.mirrorstudio.ilyavpn.vpn.IlyaVpnService
import com.mirrorstudio.ilyavpn.vpn.VpnProfileStore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                IlyaVpnHome()
            }
        }
    }
}

@Composable
private fun IlyaVpnHome() {
    val context = LocalContext.current
    var vlessLink by remember(context) {
        mutableStateOf(VpnProfileStore.load(context).orEmpty())
    }
    var pendingLink by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Ожидание подключения") }

    fun startVpnService() {
        val serviceIntent = Intent(context, IlyaVpnService::class.java).apply {
            action = IlyaVpnService.ACTION_CONNECT
            putExtra(IlyaVpnService.EXTRA_VLESS_LINK, pendingLink)
        }
        ContextCompat.startForegroundService(context, serviceIntent)
        status = "Подключение…"
    }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: android.content.Context?, intent: Intent?) {
                if (intent?.action == IlyaVpnService.ACTION_STATUS) {
                    status = intent.getStringExtra(IlyaVpnService.EXTRA_STATUS)
                        ?: "Состояние изменилось"
                }
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(IlyaVpnService.ACTION_STATUS),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        // Ask the service for its authoritative state after the receiver is
        // ready. A restarted/absent service reports "Отключено".
        context.startService(
            Intent(context, IlyaVpnService::class.java).apply {
                action = IlyaVpnService.ACTION_QUERY_STATUS
            }
        )
        onDispose { context.unregisterReceiver(receiver) }
    }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            startVpnService()
        } else {
            status = "Разрешение Android на создание VPN не предоставлено."
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "ILYA VPN",
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Lina1209 Mirror Studio",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.height(28.dp))
            Text(
                text = "VPN-подключение",
                style = MaterialTheme.typography.titleLarge
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Вставьте ссылку конфигурации VLESS. Последний профиль сохраняется на устройстве в зашифрованном виде и подставляется при следующем запуске.",
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(modifier = Modifier.height(16.dp))
            OutlinedTextField(
                value = vlessLink,
                onValueChange = { vlessLink = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Ссылка VLESS") },
                placeholder = { Text("vless://…") },
                minLines = 3,
                maxLines = 5,
                singleLine = false
            )
            Spacer(modifier = Modifier.height(16.dp))
            if (vlessLink.isNotBlank()) {
                Text(
                    text = "Профиль сохранён на этом устройстве",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
            Button(
                onClick = {
                    try {
                        VlessLink.parse(vlessLink).also { pendingLink = vlessLink.trim() }
                        val permissionIntent = VpnService.prepare(context)
                        if (permissionIntent == null) {
                            startVpnService()
                        } else {
                            vpnPermissionLauncher.launch(permissionIntent)
                        }
                    } catch (failure: VlessParseException) {
                        status = failure.message ?: "Не удалось прочитать ссылку VLESS."
                    } catch (_: Exception) {
                        status = "Не удалось подготовить подключение. Проверьте ссылку и попробуйте снова."
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = vlessLink.isNotBlank()
            ) {
                Text("Подключиться")
            }
            TextButton(
                onClick = {
                    val stopIntent = Intent(context, IlyaVpnService::class.java).apply {
                        action = IlyaVpnService.ACTION_DISCONNECT
                    }
                    context.startService(stopIntent)
                    status = "Отключение…"
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Отключить")
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Статус: $status",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.secondary
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Статус «Туннель запущен» означает, что ядро Xray запустилось и приняло TUN-интерфейс. Доступность VLESS-сервера и фактическая передача трафика требуют отдельной проверки.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
