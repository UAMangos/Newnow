package com.invisible.app.ui.screens

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import com.invisible.app.audio.AudioEngine
import com.invisible.app.ui.components.HintText
import com.invisible.app.ui.components.InfoRow
import com.invisible.app.ui.components.NeonButton
import com.invisible.app.ui.components.NeonCard
import com.invisible.app.ui.components.PermissionGate
import com.invisible.app.ui.components.ScreenScaffold
import com.invisible.app.ui.components.SectionTitle
import com.invisible.app.ui.components.SatelliteView
import com.invisible.app.ui.components.SonarView
import com.invisible.app.data.system.WeatherTools
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.invisible.app.ui.theme.NeonAmber
import com.invisible.app.ui.theme.NeonGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

private fun fmt6(v: Double): String = String.format(Locale.US, "%.6f", v)

/** Адрес и двухбуквенный ISO-код страны (для флага). */
private fun geocode(context: Context, lat: Double, lon: Double): Pair<String?, String?>? {
    if (!Geocoder.isPresent()) return null
    return try {
        @Suppress("DEPRECATION")
        val list = Geocoder(context, Locale.getDefault()).getFromLocation(lat, lon, 1)
        val a = list?.firstOrNull() ?: return null
        val street = listOfNotNull(a.thoroughfare, a.subThoroughfare).joinToString(" ")
        val text = listOfNotNull(
            a.countryName,
            a.locality ?: a.subAdminArea,
            street.ifBlank { null }
        ).joinToString(", ").ifBlank { null }
        Pair(text, a.countryCode)
    } catch (_: Exception) {
        null
    }
}

@Composable
fun GpsSonarScreen(onBack: () -> Unit) {
    ScreenScaffold(
        title = "",
        onBack = onBack,
        accent = NeonGreen,
        header = { SatelliteView(color = NeonGreen) }
    ) {
        PermissionGate(
            permissions = listOf(
                android.Manifest.permission.ACCESS_FINE_LOCATION,
                android.Manifest.permission.ACCESS_COARSE_LOCATION
            ),
            rationale = "Для определения координат нужен доступ к геолокации. Координаты остаются на телефоне.",
            accent = NeonGreen
        ) {
            GpsContent()
        }
    }
}

@SuppressLint("MissingPermission")
@Composable
private fun GpsContent() {
    val context = LocalContext.current
    val lm = remember { context.getSystemService(Context.LOCATION_SERVICE) as LocationManager }

    var location by remember { mutableStateOf<Location?>(null) }
    var address by remember { mutableStateOf<String?>(null) }
    var addressDone by remember { mutableStateOf(false) }
    var countryCode by remember { mutableStateOf<String?>(null) }
    var searching by remember { mutableStateOf(true) }
    var providerOn by remember { mutableStateOf(true) }
    var restartKey by remember { mutableIntStateOf(0) }

    // Проверяем, включена ли геолокация в системе
    LaunchedEffect(Unit) {
        while (true) {
            providerOn = try {
                LocationManagerCompat.isLocationEnabled(lm)
            } catch (_: Exception) {
                true
            }
            delay(2000)
        }
    }

    // Подписка на обновления координат
    DisposableEffect(restartKey) {
        searching = true
        val accept: (Location) -> Unit = { loc ->
            val cur = location
            if (cur == null || loc.accuracy <= cur.accuracy + 5f || loc.time > cur.time + 10000L) {
                location = loc
            }
            if (loc.accuracy <= 50f) searching = false
        }
        val listener = object : LocationListenerCompat {
            override fun onLocationChanged(loc: Location) = accept(loc)
        }
        // основной источник: FusedLocationProviderClient (Google Play services)
        val fused = try {
            LocationServices.getFusedLocationProviderClient(context)
        } catch (_: Throwable) {
            null
        }
        val fusedCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let(accept)
            }
        }
        try {
            val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000L)
                .setMinUpdateIntervalMillis(500L)
                .build()
            fused?.requestLocationUpdates(req, fusedCallback, Looper.getMainLooper())
            fused?.lastLocation?.addOnSuccessListener { l -> if (l != null && location == null) accept(l) }
        } catch (_: Throwable) {
        }
        // запасной путь для телефонов без Google Play services
        try {
            val providers = lm.allProviders
            for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
                if (providers.contains(p)) {
                    lm.requestLocationUpdates(p, 1000L, 0f, listener, Looper.getMainLooper())
                }
            }
            if (location == null) {
                location = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                    ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            }
        } catch (_: Exception) {
        }
        onDispose {
            try {
                lm.removeUpdates(listener)
            } catch (_: Exception) {
            }
            try {
                fused?.removeLocationUpdates(fusedCallback)
            } catch (_: Throwable) {
            }
        }
    }

    // Максимум 25 секунд поиска
    LaunchedEffect(restartKey) {
        delay(25000)
        searching = false
    }

    // Звук сонара, пока определяем позицию
    LaunchedEffect(searching) {
        while (searching) {
            AudioEngine.sonar()
            delay(3200)
        }
    }

    // Адрес через Geocoder (нужен интернет)
    val key = location?.let { String.format(Locale.US, "%.4f,%.4f", it.latitude, it.longitude) }
    LaunchedEffect(key) {
        val loc = location
        if (loc != null) {
            addressDone = false
            val g = withContext(Dispatchers.IO) { geocode(context, loc.latitude, loc.longitude) }
            address = g?.first
            countryCode = g?.second
            addressDone = true
        }
    }

    // флаг страны на сонаре: появляется, когда координаты получены и Geocoder назвал страну
    val flag = countryCode?.takeIf { location != null && it.length == 2 }?.let { WeatherTools.flagEmoji(it) }
    val flagScale by animateFloatAsState(
        targetValue = if (flag != null) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "flagScale"
    )
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        SonarView(active = searching, color = NeonGreen, modifier = Modifier.fillMaxWidth(0.7f))
        if (flag != null) {
            Text(
                text = flag,
                fontSize = 30.sp,
                modifier = Modifier.graphicsLayer {
                    scaleX = flagScale
                    scaleY = flagScale
                    alpha = flagScale.coerceIn(0f, 1f)
                }
            )
        }
    }

    if (!providerOn) {
        NeonCard(NeonAmber) {
            SectionTitle("Геолокация выключена", NeonAmber)
            HintText("Включите геолокацию в настройках телефона, иначе координаты определить нельзя.")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NeonButton("Открыть настройки", NeonAmber) {
                    try {
                        context.startActivity(
                            Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    val loc = location
    NeonCard(NeonGreen) {
        SectionTitle("Координаты", NeonGreen)
        if (loc == null) {
            HintText(if (searching) "Определяю позицию… Лучше выйти на открытое место." else "Позицию определить не удалось. Нажмите «Определить заново».")
        } else {
            InfoRow("Широта", fmt6(loc.latitude))
            InfoRow("Долгота", fmt6(loc.longitude))
            InfoRow("Точность", "±${loc.accuracy.toInt()} м")
            InfoRow("Высота", if (loc.hasAltitude()) "${loc.altitude.toInt()} м" else "недоступно")
            InfoRow(
                "Адрес",
                address ?: if (addressDone) "не определён (нужен интернет)" else "определяю…"
            )
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        NeonButton("Определить заново", NeonGreen) {
            location = null
            address = null
            countryCode = null
            AudioEngine.click()
            restartKey += 1
        }
    }
    if (loc != null) {
        val coords = "${fmt6(loc.latitude)}, ${fmt6(loc.longitude)}"
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NeonButton("Копировать", NeonGreen) {
                try {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("GPS", coords))
                    Toast.makeText(context, "Координаты скопированы", Toast.LENGTH_SHORT).show()
                } catch (_: Exception) {
                }
            }
            NeonButton("Поделиться", NeonGreen) {
                try {
                    val text = coords + "\nhttps://maps.google.com/?q=" +
                        fmt6(loc.latitude) + "," + fmt6(loc.longitude)
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                    context.startActivity(
                        Intent.createChooser(send, "Поделиться координатами").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (_: Exception) {
                }
            }
        }
    }
}
