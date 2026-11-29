package com.invisible.app.ui.screens

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.invisible.app.audio.AudioEngine
import com.invisible.app.ui.components.HintText
import com.invisible.app.ui.components.InfoRow
import com.invisible.app.ui.components.NeonButton
import com.invisible.app.ui.components.NeonCard
import com.invisible.app.ui.components.PermissionGate
import com.invisible.app.ui.components.ScreenScaffold
import com.invisible.app.ui.components.SectionTitle
import com.invisible.app.ui.components.WavesView
import com.invisible.app.ui.theme.NeonCyan
import com.invisible.app.ui.theme.NeonElectricBlue
import com.invisible.app.ui.theme.NeonGreen
import kotlinx.coroutines.delay

private data class BtDev(val name: String?, val address: String, val rssi: Int, val kind: String)

private fun btPermissions(): List<String> {
    val list = mutableListOf(android.Manifest.permission.ACCESS_FINE_LOCATION)
    if (Build.VERSION.SDK_INT >= 31) {
        list.add("android.permission.BLUETOOTH_SCAN")
        list.add("android.permission.BLUETOOTH_CONNECT")
    }
    return list
}

@SuppressLint("MissingPermission")
private fun safeName(d: BluetoothDevice): String? =
    try {
        d.name
    } catch (_: SecurityException) {
        null
    }

@Composable
fun BluetoothScreen(onBack: () -> Unit) {
    ScreenScaffold(title = "Bluetooth", onBack = onBack, accent = NeonElectricBlue) {
        PermissionGate(
            permissions = btPermissions(),
            rationale = "Для поиска устройств рядом Android требует разрешения Bluetooth и геолокации. Данные никуда не отправляются.",
            accent = NeonElectricBlue
        ) {
            BluetoothContent()
        }
    }
}

@SuppressLint("MissingPermission")
@Composable
private fun BluetoothContent() {
    val context = LocalContext.current
    val adapter: BluetoothAdapter? = remember {
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? android.bluetooth.BluetoothManager)?.adapter
    }
    var enabled by remember { mutableStateOf(adapter?.isEnabled == true) }
    var scanning by remember { mutableStateOf(false) }
    val devices = remember { mutableStateMapOf<String, BtDev>() }

    val enableLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        enabled = adapter?.isEnabled == true
    }

    // Ограничиваем поиск 12 секундами
    LaunchedEffect(scanning) {
        if (scanning) {
            delay(12000)
            scanning = false
        }
    }

    // Запуск и остановка поиска (классический Bluetooth и BLE)
    DisposableEffect(scanning) {
        if (!scanning || adapter == null) {
            onDispose { }
        } else {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) {
                    if (intent.action == BluetoothDevice.ACTION_FOUND) {
                        val d = IntentCompat.getParcelableExtra(
                            intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java
                        ) ?: return
                        val rssiRaw = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE)
                        val rssi = if (rssiRaw == Short.MIN_VALUE) 0 else rssiRaw.toInt()
                        val prev = devices[d.address]
                        devices[d.address] = BtDev(
                            name = safeName(d) ?: prev?.name,
                            address = d.address,
                            rssi = if (rssi != 0) rssi else (prev?.rssi ?: 0),
                            kind = if (prev?.kind == "BLE") "BLE + классический" else "Классический"
                        )
                    }
                }
            }
            val bleCallback = object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult) {
                    val d = result.device
                    val prev = devices[d.address]
                    devices[d.address] = BtDev(
                        name = safeName(d) ?: result.scanRecord?.deviceName ?: prev?.name,
                        address = d.address,
                        rssi = result.rssi,
                        kind = if (prev?.kind == "Классический") "BLE + классический" else "BLE"
                    )
                }
            }
            try {
                ContextCompat.registerReceiver(
                    context, receiver, IntentFilter(BluetoothDevice.ACTION_FOUND),
                    ContextCompat.RECEIVER_EXPORTED
                )
            } catch (_: Exception) {
            }
            try {
                adapter.bluetoothLeScanner?.startScan(bleCallback)
            } catch (_: Exception) {
            }
            try {
                adapter.startDiscovery()
            } catch (_: Exception) {
            }
            onDispose {
                try {
                    adapter.bluetoothLeScanner?.stopScan(bleCallback)
                } catch (_: Exception) {
                }
                try {
                    adapter.cancelDiscovery()
                } catch (_: Exception) {
                }
                try {
                    context.unregisterReceiver(receiver)
                } catch (_: Exception) {
                }
            }
        }
    }

    if (adapter == null) {
        NeonCard(NeonElectricBlue) {
            SectionTitle("Bluetooth недоступен", NeonElectricBlue)
            HintText("На этом устройстве нет Bluetooth.")
        }
        return
    }

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        WavesView(active = scanning, color = NeonElectricBlue, modifier = Modifier.fillMaxWidth(0.7f))
    }

    if (!enabled) {
        NeonCard(NeonElectricBlue) {
            SectionTitle("Bluetooth выключен", NeonElectricBlue)
            HintText("Включите Bluetooth, чтобы искать устройства рядом.")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NeonButton("Включить Bluetooth", NeonElectricBlue) {
                    try {
                        enableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                    } catch (_: Exception) {
                    }
                }
            }
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NeonButton(if (scanning) "Остановить поиск" else "Искать устройства", NeonElectricBlue) {
                if (scanning) {
                    scanning = false
                } else {
                    devices.clear()
                    AudioEngine.click()
                    scanning = true
                }
            }
        }
        if (scanning) HintText("Поиск устройств рядом… (около 12 секунд)")

        val list = devices.values.sortedByDescending { it.rssi }
        if (list.isNotEmpty()) {
            SectionTitle("Найдено устройств: ${list.size}", NeonCyan)
            list.forEach { d ->
                NeonCard(NeonElectricBlue) {
                    InfoRow("Название", d.name ?: "Неизвестное устройство", NeonGreen)
                    InfoRow("MAC-адрес", d.address)
                    InfoRow("Сигнал RSSI", if (d.rssi != 0) "${d.rssi} dBm" else "—")
                    InfoRow("Тип", d.kind)
                }
            }
        } else if (!scanning) {
            HintText("Нажмите «Искать устройства». Названия некоторых устройств Android скрывает, тогда они подписаны как «Неизвестное устройство».")
        }
    }
}
