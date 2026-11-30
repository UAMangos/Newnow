package com.invisible.app.ui.screens

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as colorLerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.invisible.app.audio.AudioEngine
import com.invisible.app.data.system.WeatherTools
import com.invisible.app.ui.components.HintText
import com.invisible.app.ui.components.InfoRow
import com.invisible.app.ui.components.NeonCard
import com.invisible.app.ui.components.PermissionGate
import com.invisible.app.ui.components.ScreenScaffold
import com.invisible.app.ui.components.SectionTitle
import com.invisible.app.ui.theme.NeonAmber
import com.invisible.app.ui.theme.NeonGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private fun fmt6(v: Double): String = String.format(Locale.US, "%.6f", v)

/** Первый обмен сигналами = длительность AudioEngine.playGpsExchange1() (ровно 4 с). */
private const val LINK1_MS = 4000

/** «Повторить сигнал на землю»: взлёт двух спутников и хаотичный полёт всех трёх ровно 7 секунд. */
private const val CHAOS_MS = 7000L

/** Окно с координатами висит ровно 8 секунд и затем плавно исчезает само. */
private const val PANEL_MS = 8000L

/** Сценарий экрана: стартовая кнопка → сигнал 4 с → окно 8 с → кнопка повтора → полёт 7 с → окно 8 с → ... */
private enum class GpsPhase { START, LINKING, REVEAL, PANEL, REPEAT, FAILED }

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
        title = "GPS",
        onBack = onBack,
        accent = NeonGreen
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
    var providerOn by remember { mutableStateOf(true) }

    // 0 — стартовый экран (Земля и один спутник без сигналов); > 0 — номер запуска анимации
    var attempt by remember { mutableIntStateOf(0) }
    // 1 — первый обмен сигналами (4 с), 2 — взлёт двух спутников и полёт всех трёх (7 с)
    var linkMode by remember { mutableIntStateOf(1) }
    var phase by remember { mutableStateOf(GpsPhase.START) }
    var revealCount by remember { mutableIntStateOf(0) }
    // точка с флагом на Земле и окно с координатами
    var markerOn by remember { mutableStateOf(false) }
    var panelVisible by remember { mutableStateOf(false) }
    val linking = phase == GpsPhase.LINKING

    // 0 — Земля свободно вращается; 1 — повёрнута так, что точка координат смотрит на нас
    val lockT = remember { Animatable(0f) }

    fun startLink(mode: Int, keepLocation: Boolean) {
        if (!keepLocation) {
            location = null
            address = null
            countryCode = null
            addressDone = false
        }
        panelVisible = false
        markerOn = false
        linkMode = mode
        phase = GpsPhase.LINKING
        attempt += 1
    }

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

    // Подписка на обновления координат — только после нажатия кнопки
    DisposableEffect(attempt) {
        if (attempt == 0) return@DisposableEffect onDispose { }
        val accept: (Location) -> Unit = { loc ->
            val cur = location
            if (cur == null || loc.accuracy <= cur.accuracy + 5f || loc.time > cur.time + 10000L) {
                location = loc
            }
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

    // Анимация + звук из AudioEngine.
    // Режим 1: ровно 4 с (playGpsExchange1), затем ждём координаты, если их ещё нет.
    // Режим 2: ровно 7 с: взлёт под gpsLink() (3.4 с), с 2-й секунды playGpsExchange2() (ровно 5 с) — всё заканчивается на 7-й секунде.
    LaunchedEffect(attempt) {
        if (attempt == 0) return@LaunchedEffect
        val mode = linkMode
        val t0 = System.currentTimeMillis()
        if (mode == 2) {
            AudioEngine.gpsLink()
            delay(2000L)
            AudioEngine.playGpsExchange2()
            delay(CHAOS_MS - 2000L)
        } else {
            AudioEngine.playGpsExchange1()
            delay(LINK1_MS.toLong())
            var nextPulse = LINK1_MS.toLong()
            while (true) {
                val el = System.currentTimeMillis() - t0
                val l = location
                if (l != null && (l.accuracy <= 50f || el > 12000L)) break
                if (el > 25000L) break
                // координат ещё нет — сигнал продолжает идти, звук повторяется каждые 4 с
                if (el >= nextPulse) {
                    AudioEngine.playGpsExchange1()
                    nextPulse += LINK1_MS
                }
                delay(200)
            }
        }
        revealCount += 1
    }

    // Координаты получены: Земля поворачивается к точке, ставится метка с флагом, окно на ровно 8 секунд
    LaunchedEffect(revealCount) {
        if (revealCount == 0) return@LaunchedEffect
        if (location == null) {
            phase = GpsPhase.FAILED
            return@LaunchedEffect
        }
        phase = GpsPhase.REVEAL
        lockT.animateTo(1f, tween(1100, easing = FastOutSlowInEasing))
        markerOn = true
        delay(700)
        panelVisible = true
        phase = GpsPhase.PANEL
        delay(PANEL_MS)
        // окно плавно исчезает само, остаётся единственная кнопка «повторить сигнал на землю»
        panelVisible = false
        delay(500)
        phase = GpsPhase.REPEAT
        lockT.animateTo(0f, tween(900))
    }

    // Новый запуск анимации — Земля снова свободно вращается
    LaunchedEffect(linking) {
        if (linking) lockT.animateTo(0f, tween(600))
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

    // флаг страны: появляется, когда Geocoder назвал страну
    val flag = countryCode?.takeIf { location != null && it.length == 2 }?.let { WeatherTools.flagEmoji(it) }
    val flagScaleState = animateFloatAsState(
        targetValue = if (flag != null) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "flagScale"
    )
    val markerState = animateFloatAsState(
        targetValue = if (markerOn) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "marker"
    )
    // пока открыто окно, Земля уезжает вверх и немного уменьшается
    val shiftState = animateFloatAsState(
        targetValue = if (panelVisible) 1f else 0f,
        animationSpec = tween(900),
        label = "shift"
    )

    val loc = location
    val failed = phase == GpsPhase.FAILED
    val mark = loc?.let { Pair(it.longitude.toFloat(), it.latitude.toFloat()) }
    val cfgH = LocalConfiguration.current.screenHeightDp.dp

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // сцена занимает весь доступный экран
        val boxH = if (constraints.hasBoundedHeight) maxHeight else (cfgH - 96.dp).coerceAtLeast(360.dp)

        Box(
            Modifier
                .fillMaxWidth()
                .height(boxH)
        ) {
            SatelliteEarthView(
                linking = linking,
                linkMode = linkMode,
                runId = attempt,
                shift = { shiftState.value },
                lockT = { lockT.value },
                mark = mark,
                markerT = { markerState.value },
                flag = flag,
                flagScale = { flagScaleState.value },
                modifier = Modifier.fillMaxSize()
            )

            if (!providerOn && attempt > 0) {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(8.dp)
                ) {
                    NeonCard(NeonAmber) {
                        SectionTitle("Геолокация выключена", NeonAmber)
                        HintText("Включите геолокацию в настройках телефона, иначе координаты определить нельзя.")
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            VolumeButton("Открыть настройки", NeonAmber) {
                                try {
                                    context.startActivity(
                                        Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                } catch (_: Exception) {
                                }
                            }
                        }
                    }
                }
            }

            // Всплывающее окно с координатами (ровно 8 секунд, затем плавно исчезает)
            AnimatedVisibility(
                visible = panelVisible && loc != null,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = fadeIn(tween(600)) + slideInVertically(tween(700)) { it },
                exit = fadeOut(tween(450)) + slideOutVertically(tween(450)) { it / 3 }
            ) {
                val l = location
                if (l != null) {
                    val shape = RoundedCornerShape(22.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                            .background(Color(0xE6070D1C), shape)
                            .border(1.dp, NeonGreen.copy(alpha = 0.45f), shape)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { SectionTitle("Координаты", NeonGreen) }
                            if (flag != null) {
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = flag,
                                    fontSize = 28.sp,
                                    modifier = Modifier.graphicsLayer {
                                        val s = flagScaleState.value
                                        scaleX = s
                                        scaleY = s
                                        alpha = s.coerceIn(0f, 1f)
                                    }
                                )
                            }
                        }
                        InfoRow("Широта", fmt6(l.latitude))
                        InfoRow("Долгота", fmt6(l.longitude))
                        InfoRow("Точность", "±${l.accuracy.toInt()} м")
                        InfoRow("Высота", if (l.hasAltitude()) "${l.altitude.toInt()} м" else "недоступно")
                        InfoRow(
                            "Адрес",
                            address ?: if (addressDone) "не определён (нужен интернет)" else "определяю…"
                        )
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            VolumeButton("поделиться координатами", NeonGreen) {
                                AudioEngine.shareChime()
                                try {
                                    val text = "${fmt6(l.latitude)}, ${fmt6(l.longitude)}" +
                                        "\nhttps://maps.google.com/?q=" + fmt6(l.latitude) + "," + fmt6(l.longitude)
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, text)
                                    }
                                    context.startActivity(
                                        Intent.createChooser(send, "Поделиться координатами")
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                } catch (_: Exception) {
                                }
                            }
                        }
                    }
                }
            }

            // Нижняя кнопка: на старте «получить Ваши координаты», после окна — единственная «повторить сигнал на землю»
            val showBottom = phase == GpsPhase.START || phase == GpsPhase.FAILED || phase == GpsPhase.REPEAT
            AnimatedVisibility(
                visible = showBottom,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = fadeIn(tween(500)),
                exit = fadeOut(tween(250))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (failed) {
                        HintText("Позицию определить не удалось. Выйдите на открытое место и попробуйте ещё раз.")
                    }
                    if (phase == GpsPhase.REPEAT) {
                        VolumeButton(
                            text = "повторить сигнал на землю",
                            color = NeonGreen
                        ) {
                            // с Земли взлетают ещё 2 спутника, все три хаотично летают 7 секунд
                            startLink(mode = 2, keepLocation = true)
                        }
                    } else {
                        VolumeButton(
                            text = "получить Ваши координаты",
                            color = NeonGreen
                        ) {
                            startLink(mode = 1, keepLocation = false)
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
//  Сцена: объёмная Земля и спутники на орбите (без фоновой подложки)
// ============================================================================

/**
 * Земля и спутники на Canvas.
 *  - стартовый экран: Земля вращается, вокруг неё спокойно летит ОДИН спутник, сигналов нет;
 *  - linkMode 1 (4 с): спутник быстрее облетает Землю и обменивается сигналами с поверхностью;
 *  - linkMode 2 (7 с): с Земли взлетают ещё 2 спутника, все три хаотично летают вокруг планеты,
 *    затем лишние два возвращаются на Землю, остаётся один.
 * После ответа точка координат с флагом страны ставится на поверхность Земли.
 */
@Composable
private fun SatelliteEarthView(
    linking: Boolean,
    linkMode: Int,
    runId: Int,
    shift: () -> Float,
    lockT: () -> Float,
    mark: Pair<Float, Float>?,
    markerT: () -> Float,
    flag: String?,
    flagScale: () -> Float,
    modifier: Modifier = Modifier
) {
    // единые «часы» сцены: скорость орбиты меняется плавно, фаза не прыгает
    val clock = remember { mutableFloatStateOf(0f) }
    val orbit = remember { mutableFloatStateOf(0f) }
    val spin = remember { mutableFloatStateOf(0f) }
    val tw = remember { mutableFloatStateOf(0f) }
    // моменты начала и конца хаотичного полёта (в секундах часов сцены)
    val chaosStart = remember { mutableFloatStateOf(-1000f) }
    val chaosEnd = remember { mutableFloatStateOf(-1000f) }

    val chaosNow = linking && linkMode == 2
    val beamNow = linking && linkMode == 1

    val orbitSpeed by animateFloatAsState(if (linking) 0.26f else 1f / 15f, tween(700), label = "orbitSpeed")
    val speedNow by rememberUpdatedState(orbitSpeed)
    val glowOn by animateFloatAsState(if (linking) 1f else 0f, tween(500), label = "glowOn")
    val beamOn by animateFloatAsState(if (beamNow) 1f else 0f, tween(500), label = "beamOn")
    val link = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { t ->
                if (last != 0L) {
                    val dt = ((t - last) / 1_000_000_000f).coerceAtMost(0.1f)
                    clock.floatValue += dt
                    orbit.floatValue = (orbit.floatValue + dt * speedNow) % 1f
                    spin.floatValue = (spin.floatValue + dt / 42f) % 1f
                    tw.floatValue = (tw.floatValue + dt / 2.4f) % 1f
                }
                last = t
            }
        }
    }

    // начало хаотичного полёта: 2 спутника взлетают; конец: лишние возвращаются на Землю
    LaunchedEffect(chaosNow, runId) {
        if (chaosNow) {
            chaosStart.floatValue = clock.floatValue
            chaosEnd.floatValue = 1e9f
        } else if (chaosEnd.floatValue > 1e8f) {
            chaosEnd.floatValue = clock.floatValue
        }
    }

    // один «цикл» link = 4 секунды обмена сигналами
    LaunchedEffect(beamNow, runId) {
        if (beamNow) {
            while (true) {
                link.snapTo(0f)
                link.animateTo(1f, tween(LINK1_MS, easing = LinearEasing))
            }
        }
    }

    val stars = remember {
        val rnd = Random(11)
        List(150) {
            floatArrayOf(rnd.nextFloat(), rnd.nextFloat(), 0.4f + rnd.nextFloat() * 1.3f, rnd.nextFloat(), rnd.nextFloat())
        }
    }
    val flagPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = android.graphics.Paint.Align.CENTER
        }
    }

    Canvas(modifier = modifier) {
        drawSpace(
            orbit = orbit.floatValue,
            spinDeg = spin.floatValue * 360f,
            tw = tw.floatValue,
            clock = clock.floatValue,
            chaosStart = chaosStart.floatValue,
            chaosEnd = chaosEnd.floatValue,
            link = link.value,
            beamOn = beamOn,
            glowOn = glowOn,
            shift = shift(),
            lockT = lockT(),
            mark = mark,
            markerT = markerT(),
            flag = flag,
            flagScale = flagScale(),
            flagPaint = flagPaint,
            stars = stars
        )
    }
}

// ---------------------------------------------------------------- сцена: звёзды, Земля, спутники, сигналы

private val GPS_DEG = (PI / 180.0).toFloat()

private fun gpsLerp(a: Offset, b: Offset, t: Float): Offset =
    Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

/** Спокойная наклонная орбита главного спутника (в радиусах Земли); orbit — доля оборота 0..1. */
private fun gpsOrbitPos(orbit: Float): GpsV3 {
    val a = orbit * 2f * PI.toFloat()
    val ro = 1.5f
    val x0 = ro * cos(a)
    val z0 = ro * sin(a)
    val y0 = z0 * 0.42f
    val zz = z0 * 0.91f
    val phi = -0.30f
    val x = x0 * cos(phi) - y0 * sin(phi)
    val y = x0 * sin(phi) + y0 * cos(phi)
    return GpsV3(x, y, zz)
}

/** Хаотичная траектория вокруг планеты (не заходит внутрь Земли). */
private fun gpsChaosPos(i: Int, t: Float): GpsV3 {
    val k = i * 1.7f
    val dx = sin(t * 1.30f + k * 1.9f)
    val dy = 0.8f * sin(t * 1.70f + k * 2.3f + 1f)
    val dz = cos(t * 1.10f + k * 1.3f)
    val l = max(sqrt(dx * dx + dy * dy + dz * dz), 0.001f)
    val rad = 1.45f + 0.40f * sin(t * 0.90f + k)
    return GpsV3(dx / l * rad, dy / l * rad, dz / l * rad)
}

/** Точки на Земле, откуда взлетают 2-й и 3-й спутники. */
private fun gpsLaunchPoint(i: Int): GpsV3 =
    if (i == 1) gpsGround(-0.38f, 0.18f) else gpsGround(0.42f, -0.22f)

private fun gpsSatRaw(i: Int, orbit: Float, clock: Float, cs: Float, ce: Float): GpsSat {
    val up = gpsSmooth((clock - cs) / 1.3f)
    val down = gpsSmooth((clock - ce) / 1.5f)
    val chaos = gpsChaosPos(i, clock)
    val w = up * (1f - down)
    val v: GpsV3
    var sc: Float
    if (i == 0) {
        v = gpsBlend2(gpsOrbitPos(orbit), chaos, w, w)
        sc = 1f
    } else {
        val ground = gpsLaunchPoint(i)
        val fly = gpsBlend2(ground, chaos, up, up)
        v = gpsBlend2(fly, ground, down, down)
        sc = 0.55f + 0.45f * w
    }
    val zn = v.z / max(gpsLen(v), 0.001f)
    sc *= 0.72f + 0.38f * (zn * 0.5f + 0.5f)
    val vis = !(v.z < 0f && v.x * v.x + v.y * v.y < 1f)
    return GpsSat(v, vis, sc, 0f, w, up)
}

private fun gpsSatAt(i: Int, orbit: Float, clock: Float, cs: Float, ce: Float): GpsSat {
    val a = gpsSatRaw(i, orbit, clock, cs, ce)
    val b = gpsSatRaw(i, orbit + 0.004f, clock + 0.04f, cs, ce)
    val dx = b.v.x - a.v.x
    val dy = b.v.y - a.v.y
    val roll = if (abs(dx) + abs(dy) < 1e-5f) 0f else atan2(dy, dx) / GPS_DEG
    return GpsSat(a.v, a.vis, a.sc, roll, a.wgt, a.up)
}

private fun DrawScope.drawGpsSatellite(p: Offset, sz: Float, rollDeg: Float, glow: Float, tw: Float) {
    val u = 1.dp.toPx()
    val gold = Color(0xFFFFC857)
    val cyan = Color(0xFF5CE0E8)
    drawCircle(
        Brush.radialGradient(
            listOf(cyan.copy(alpha = 0.18f + 0.35f * glow), Color.Transparent),
            center = p,
            radius = sz * 2.6f
        ),
        radius = sz * 2.6f,
        center = p
    )
    rotate(rollDeg, pivot = p) {
        val pw = sz * 1.15f
        val ph = sz * 0.62f
        val gap = sz * 0.55f
        for (s in intArrayOf(-1, 1)) {
            val left = if (s < 0) p.x - gap - pw else p.x + gap
            drawRoundRect(
                color = Color(0xFF1B4F9C),
                topLeft = Offset(left, p.y - ph / 2f),
                size = Size(pw, ph),
                cornerRadius = CornerRadius(1.5f * u)
            )
            drawRoundRect(
                color = cyan.copy(alpha = 0.8f),
                topLeft = Offset(left, p.y - ph / 2f),
                size = Size(pw, ph),
                cornerRadius = CornerRadius(1.5f * u),
                style = Stroke(0.8f * u)
            )
            drawLine(
                cyan.copy(alpha = 0.5f),
                Offset(left + pw / 2f, p.y - ph / 2f),
                Offset(left + pw / 2f, p.y + ph / 2f),
                0.7f * u
            )
        }
        drawLine(Color(0xFFB8C4D4), Offset(p.x - gap, p.y), Offset(p.x + gap, p.y), 1.4f * u)
        drawRoundRect(
            color = Color(0xFFD9E2EC),
            topLeft = Offset(p.x - sz * 0.5f, p.y - sz * 0.5f),
            size = Size(sz, sz),
            cornerRadius = CornerRadius(2f * u)
        )
        drawRoundRect(
            color = gold.copy(alpha = 0.9f),
            topLeft = Offset(p.x - sz * 0.5f, p.y - sz * 0.5f),
            size = Size(sz, sz),
            cornerRadius = CornerRadius(2f * u),
            style = Stroke(1f * u)
        )
    }
    val blink = 0.5f + 0.5f * sin(tw * 4f * PI.toFloat())
    drawCircle(Color(0xFFFF5A5A).copy(alpha = 0.4f + 0.6f * blink), 1.6f * u, p + Offset(0f, -sz * 0.8f))
}

/** Вся сцена: звёзды, Земля (вращается или повёрнута к точке координат), спутники, сигналы и маркер. */
private fun DrawScope.drawSpace(
    orbit: Float,
    spinDeg: Float,
    tw: Float,
    clock: Float,
    chaosStart: Float,
    chaosEnd: Float,
    link: Float,
    beamOn: Float,
    glowOn: Float,
    shift: Float,
    lockT: Float,
    mark: Pair<Float, Float>?,
    markerT: Float,
    flag: String?,
    flagScale: Float,
    flagPaint: android.graphics.Paint,
    stars: List<FloatArray>
) {
    val u = 1.dp.toPx()
    val w = size.width
    val h = size.height
    val twoPi = 2f * PI.toFloat()

    // звёзды
    for (s in stars) {
        val k = if (s[4] < 0.5f) 1f else 2f
        val t = 0.5f + 0.5f * sin(twoPi * (tw * k + s[3]))
        val a = (0.25f + 0.75f * t).coerceIn(0f, 1f)
        val col = when {
            s[3] < 0.2f -> Color(0xFFBFE8FF)
            s[3] > 0.85f -> Color(0xFFFFE9B8)
            else -> Color.White
        }
        drawCircle(col.copy(alpha = a), s[2] * 0.7f * u, Offset(s[0] * w, s[1] * h))
    }

    // Земля: пока открыто окно с координатами, уезжает вверх и уменьшается
    val r = min(w * 0.33f, h * 0.29f) * (1f - 0.20f * shift)
    val c = Offset(w / 2f, h * (0.46f - 0.20f * shift))
    val target = if (mark != null) -mark.first else spinDeg
    val diff = fm360(target - spinDeg + 180f) - 180f
    val rot = spinDeg + diff * lockT
    val earth = GpsEarth(c, r, rot)

    // спутники
    val sats = List(3) { gpsSatAt(it, orbit, clock, chaosStart, chaosEnd) }
    val alive = sats.withIndex().filter { (i, s) -> i == 0 || s.wgt > 0.004f }
    val sat0 = sats[0]

    fun screen(v: GpsV3): Offset = Offset(c.x + v.x * r, c.y + v.y * r)

    // орбитальное кольцо главного спутника (слабое, пропадает в хаосе)
    fun drawRing(front: Boolean) {
        val n = 72
        val ringA = 0.16f * (1f - sat0.wgt)
        if (ringA < 0.01f) return
        var prev: Offset? = null
        for (j in 0..n) {
            val v = gpsOrbitPos(j.toFloat() / n)
            val isFront = v.z >= 0f
            val vis = !(v.z < 0f && v.x * v.x + v.y * v.y < 1f)
            val p = screen(v)
            if (prev != null && isFront == front && vis) {
                drawLine(Color(0xFF5CE0E8).copy(alpha = ringA), prev, p, 1f * u)
            }
            prev = p
        }
    }

    drawRing(front = false)
    for ((i, s) in alive) {
        if (s.v.z < 0f && s.vis) {
            drawGpsSatellite(screen(s.v), r * 0.085f * s.sc, s.roll, glowOn, tw + i * 0.31f)
        }
    }

    drawGpsEarth(earth, clock * 3f, glowOn)
    drawRing(front = true)

    // обмен сигналами главного спутника с поверхностью
    if (beamOn > 0.01f && sat0.vis) {
        val sp = screen(sat0.v)
        val dir = Offset(sat0.v.x, sat0.v.y)
        val l = dir.getDistance()
        val gp = Offset(c.x + dir.x * r * (if (l < 0.97f) 1f else 0.97f / l), c.y + dir.y * r * (if (l < 0.97f) 1f else 0.97f / l))
        val cyan = Color(0xFF5CE0E8)
        val green = Color(0xFF00FF9D)
        drawLine(
            cyan.copy(alpha = 0.18f * beamOn), sp, gp,
            strokeWidth = 1.2f * u,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f * u, 6f * u), clock * 20f * u)
        )
        for (k in 0..2) {
            val s = (link * 2f + k / 3f) % 1f
            if (s < 0.5f) {
                val t = s * 2f
                val p = gpsLerp(sp, gp, t)
                drawCircle(cyan.copy(alpha = 0.35f * beamOn), 7f * u, p)
                drawCircle(Color.White.copy(alpha = beamOn), 2.2f * u, p)
            } else {
                val t = (s - 0.5f) * 2f
                val p = gpsLerp(gp, sp, t)
                drawCircle(green.copy(alpha = 0.35f * beamOn), 7f * u, p)
                drawCircle(Color.White.copy(alpha = beamOn), 2.2f * u, p)
                val rr = (4f + 18f * t) * u
                drawCircle(green.copy(alpha = (0.7f * (1f - t) * beamOn).coerceIn(0f, 1f)), rr, gp, style = Stroke(1.4f * u))
            }
        }
    }

    // точка координат и флаг страны
    drawGpsMarker(earth, mark, markerT, tw, flag, flagScale, flagPaint)

    // спутники перед Землёй
    for ((i, s) in alive) {
        if (s.v.z >= 0f) {
            drawGpsSatellite(screen(s.v), r * 0.085f * s.sc, s.roll, glowOn, tw + i * 0.31f)
        }
    }
}

private class GP(val o: Offset, val vis: Boolean, val z: Float)

private class GpsV3(val x: Float, val y: Float, val z: Float)

/** Состояние одного спутника в момент времени: положение (в радиусах Земли), масштаб, крен, вес «хаоса», прогресс взлёта. */
private class GpsSat(
    val v: GpsV3,
    val vis: Boolean,
    val sc: Float,
    val roll: Float,
    val wgt: Float,
    val up: Float
)

private fun gpsLen(a: GpsV3): Float = sqrt(a.x * a.x + a.y * a.y + a.z * a.z)

private fun gpsSmooth(x: Float): Float {
    val c = x.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

private fun gpsHash(i: Int, s: Int): Float {
    val v = sin(i * 12.9898f + s * 78.233f) * 43758.547f
    return v - floor(v)
}

private fun gpsGround(x: Float, y: Float): GpsV3 = GpsV3(x, y, sqrt(max(0f, 1f - x * x - y * y)))

/**
 * Плавный переход между двумя положениями «вокруг центра Земли»: направление и расстояние смешиваются
 * отдельно, поэтому спутник не проваливается сквозь планету, а поднимается и разворачивается над ней.
 */
private fun gpsBlend2(a: GpsV3, b: GpsV3, dirK: Float, radK: Float): GpsV3 {
    val la = max(gpsLen(a), 0.001f)
    val lb = max(gpsLen(b), 0.001f)
    val ax = a.x / la
    val ay = a.y / la
    val az = a.z / la
    val bx = b.x / lb
    val by = b.y / lb
    val bz = b.z / lb
    val mx = ax + (bx - ax) * dirK
    val my = ay + (by - ay) * dirK
    val mz = az + (bz - az) * dirK
    val lm = sqrt(mx * mx + my * my + mz * mz)
    val rad = la + (lb - la) * radK
    return if (lm < 0.12f) GpsV3(bx * rad, by * rad, bz * rad)
    else GpsV3(mx / lm * rad, my / lm * rad, mz / lm * rad)
}

private fun fm360(x: Float): Float = ((x % 360f) + 360f) % 360f

/** Земля: центр, радиус и угол вращения; проекция точки (долгота, широта) на видимую сторону сферы. */
private class GpsEarth(val c: Offset, val r: Float, val rot: Float) {
    fun proj(lon: Float, lat: Float, rotDeg: Float = rot): GP {
        val deg = (PI / 180.0).toFloat()
        val dl = (fm360(lon + rotDeg + 180f) - 180f) * deg
        val la = lat * deg
        var px = cos(la) * sin(dl)
        var py = -sin(la)
        val z = cos(la) * cos(dl)
        val vis = z > 0f
        if (!vis) {
            val n = sqrt(px * px + py * py)
            if (n > 0.001f) {
                px /= n
                py /= n
            } else {
                px = 1f
                py = 0f
            }
        }
        return GP(Offset(c.x + px * r, c.y + py * r), vis, z)
    }
}

// ---------------------------------------------------------------- география

/** Контуры материков и островов (долгота, широта); береговая линия потом «рваная» за счёт gpsCoast. */
private val GpsLandPolys: List<List<Pair<Float, Float>>> = listOf(
    // Северная Америка
    listOf(
        -168f to 66f, -162f to 70f, -156f to 71f, -141f to 70f, -128f to 70f, -115f to 68f, -95f to 72f,
        -85f to 69f, -82f to 63f, -93f to 59f, -94f to 56f, -86f to 55f, -80f to 52f, -79f to 57f,
        -77f to 62f, -70f to 61f, -65f to 60f, -62f to 56f, -56f to 52f, -60f to 47f, -66f to 44f,
        -70f to 42f, -74f to 40f, -76f to 35f, -81f to 31f, -80f to 26f, -83f to 29f, -90f to 30f,
        -97f to 27f, -97f to 22f, -94f to 18f, -90f to 21f, -87f to 21f, -88f to 16f, -84f to 15f,
        -83f to 10f, -79f to 9f, -77f to 8f, -80f to 7f, -85f to 10f, -87f to 13f, -92f to 15f,
        -96f to 16f, -105f to 20f, -110f to 24f, -114f to 31f, -117f to 32f, -121f to 35f,
        -124f to 40f, -124f to 46f, -127f to 51f, -133f to 56f, -140f to 60f, -148f to 60f,
        -153f to 57f, -160f to 56f, -165f to 60f, -166f to 64f
    ),
    // Южная Америка
    listOf(
        -77f to 8f, -72f to 12f, -65f to 10f, -60f to 8f, -52f to 5f, -50f to 0f, -44f to -2f,
        -35f to -6f, -35f to -9f, -39f to -14f, -41f to -22f, -48f to -26f, -53f to -33f,
        -58f to -35f, -57f to -38f, -62f to -39f, -65f to -42f, -66f to -47f, -69f to -51f,
        -68f to -54f, -72f to -53f, -74f to -47f, -73f to -40f, -71f to -30f, -70f to -18f,
        -76f to -14f, -81f to -6f, -80f to -2f, -78f to 2f
    ),
    // Африка
    listOf(
        -17f to 21f, -13f to 28f, -9f to 32f, -6f to 36f, 1f to 36f, 10f to 37f, 11f to 33f, 20f to 32f,
        25f to 32f, 32f to 31f, 34f to 28f, 38f to 22f, 43f to 12f, 51f to 12f, 49f to 6f, 41f to -2f,
        40f to -10f, 40f to -16f, 35f to -24f, 33f to -27f, 27f to -34f, 20f to -35f, 17f to -30f,
        12f to -17f, 14f to -10f, 13f to -5f, 9f to 0f, 9f to 4f, 5f to 6f, -4f to 5f, -8f to 4f,
        -13f to 8f, -17f to 13f
    ),
    // Евразия
    listOf(
        -9f to 37f, -9f to 43f, -2f to 44f, -4f to 48f, 2f to 51f, 8f to 54f, 10f to 57f, 5f to 59f,
        5f to 62f, 14f to 67f, 20f to 70f, 30f to 71f, 41f to 67f, 44f to 68f, 60f to 69f, 70f to 73f,
        80f to 73f, 100f to 77f, 112f to 74f, 130f to 72f, 142f to 72f, 160f to 70f, 170f to 66f,
        180f to 65f, 172f to 61f, 163f to 60f, 160f to 54f, 156f to 51f, 155f to 58f, 143f to 59f,
        137f to 54f, 141f to 48f, 135f to 43f, 130f to 42f, 129f to 36f, 126f to 35f, 126f to 38f,
        122f to 40f, 121f to 37f, 118f to 38f, 122f to 31f, 120f to 26f, 113f to 22f, 108f to 21f,
        106f to 18f, 109f to 12f, 105f to 9f, 101f to 13f, 100f to 8f, 103f to 2f, 98f to 8f,
        98f to 16f, 94f to 16f, 90f to 22f, 87f to 21f, 80f to 15f, 80f to 10f, 77f to 8f, 73f to 17f,
        72f to 21f, 67f to 25f, 61f to 25f, 57f to 26f, 52f to 27f, 49f to 30f, 48f to 28f, 50f to 24f,
        56f to 26f, 57f to 22f, 52f to 17f, 45f to 13f, 43f to 15f, 39f to 21f, 35f to 28f, 34f to 31f,
        36f to 36f, 30f to 36f, 27f to 37f, 26f to 40f, 23f to 40f, 23f to 37f, 20f to 40f, 19f to 42f,
        15f to 45f, 12f to 44f, 16f to 41f, 18f to 40f, 16f to 38f, 12f to 42f, 9f to 44f, 3f to 43f,
        -1f to 38f, -5f to 36f
    ),
    // Австралия
    listOf(
        114f to -22f, 114f to -26f, 115f to -34f, 121f to -34f, 131f to -32f, 138f to -35f, 141f to -38f,
        147f to -38f, 151f to -34f, 153f to -28f, 153f to -25f, 146f to -19f, 142f to -11f, 141f to -17f,
        136f to -12f, 130f to -12f, 126f to -14f, 122f to -17f
    ),
    // Гренландия
    listOf(
        -73f to 78f, -60f to 82f, -30f to 83f, -18f to 80f, -20f to 72f, -22f to 70f, -40f to 65f,
        -44f to 60f, -50f to 63f, -54f to 68f, -58f to 75f
    ),
    // Британия и Ирландия
    listOf(-5f to 50f, 1f to 51f, 2f to 53f, -2f to 56f, -3f to 58f, -6f to 58f, -5f to 55f, -3f to 54f, -5f to 52f),
    listOf(-10f to 52f, -6f to 52f, -6f to 55f, -8f to 55f),
    // Япония
    listOf(130f to 31f, 135f to 34f, 140f to 35f, 142f to 40f, 142f to 44f, 145f to 44f, 141f to 45f, 140f to 41f, 136f to 37f, 131f to 34f),
    // Индонезия и Новая Гвинея
    listOf(95f to 5f, 98f to 4f, 104f to -2f, 106f to -6f, 102f to -4f, 97f to 1f),
    listOf(109f to 1f, 113f to 4f, 118f to 6f, 119f to 1f, 116f to -4f, 111f to -3f),
    listOf(105f to -7f, 114f to -8f, 114f to -7f, 106f to -6f),
    listOf(131f to -1f, 141f to -3f, 150f to -10f, 142f to -9f, 138f to -8f, 134f to -4f),
    // Мадагаскар и Новая Зеландия
    listOf(44f to -25f, 47f to -25f, 50f to -15f, 49f to -12f, 44f to -17f),
    listOf(173f to -35f, 178f to -38f, 175f to -41f, 173f to -39f),
    listOf(172f to -41f, 174f to -42f, 171f to -46f, 167f to -46f)
)

/** Из контура получаем «живую» береговую линию: промежуточные точки с лёгким детерминированным шумом. */
private fun gpsCoast(poly: List<Pair<Float, Float>>, seed: Int): List<Pair<Float, Float>> {
    val out = ArrayList<Pair<Float, Float>>()
    var idx = seed * 101
    for (i in poly.indices) {
        val a = poly[i]
        val b = poly[(i + 1) % poly.size]
        val d = max(abs(b.first - a.first), abs(b.second - a.second))
        val steps = max(1, (d / 3.5f).toInt())
        for (s in 0 until steps) {
            val t = s / steps.toFloat()
            val amp = if (s == 0) 0f else 0.9f
            val jx = (gpsHash(idx, 1) - 0.5f) * 2f * amp
            val jy = (gpsHash(idx, 2) - 0.5f) * 2f * amp
            out.add((a.first + (b.first - a.first) * t + jx) to (a.second + (b.second - a.second) * t + jy))
            idx++
        }
    }
    return out
}

private fun gpsDensify(poly: List<Pair<Float, Float>>, step: Float): List<Pair<Float, Float>> {
    val out = ArrayList<Pair<Float, Float>>()
    for (i in poly.indices) {
        val a = poly[i]
        val b = poly[(i + 1) % poly.size]
        val steps = max(1, (max(abs(b.first - a.first), abs(b.second - a.second)) / step).toInt())
        for (s in 0 until steps) {
            val t = s / steps.toFloat()
            out.add((a.first + (b.first - a.first) * t) to (a.second + (b.second - a.second) * t))
        }
    }
    return out
}

private val GpsLandDense: List<List<Pair<Float, Float>>> = GpsLandPolys.mapIndexed { i, p -> gpsCoast(p, i + 1) }

/** Антарктида и арктический лёд: шапки у полюсов. */
private val GpsIceDense: List<List<Pair<Float, Float>>> = run {
    val south = ArrayList<Pair<Float, Float>>()
    val north = ArrayList<Pair<Float, Float>>()
    for (lon in -180..180 step 20) {
        south.add(lon.toFloat() to (-71f - 2.5f * sin(lon * 0.05f)))
        north.add(lon.toFloat() to (81f + 2f * sin(lon * 0.08f)))
    }
    south.add(180f to -90f)
    south.add(-180f to -90f)
    north.add(180f to 90f)
    north.add(-180f to 90f)
    listOf(gpsDensify(south, 8f), gpsDensify(north, 8f))
}

/** Облачные «клочья»: долгота, широта, размер (доли радиуса), прозрачность. */
private val GpsClouds: List<FloatArray> = run {
    val rnd = Random(5)
    val out = ArrayList<FloatArray>()
    repeat(24) {
        val lon = rnd.nextFloat() * 360f - 180f
        val lat = (rnd.nextFloat() - 0.5f) * 130f
        repeat(3) {
            out.add(
                floatArrayOf(
                    lon + (rnd.nextFloat() - 0.5f) * 14f,
                    lat + (rnd.nextFloat() - 0.5f) * 7f,
                    0.05f + rnd.nextFloat() * 0.06f,
                    0.35f + rnd.nextFloat() * 0.35f
                )
            )
        }
    }
    out
}

/** Крупные города (долгота, широта) для огней на ночной стороне. */
private val GpsCities = floatArrayOf(
    -74f, 40.7f, -118f, 34f, -87.6f, 41.9f, -99f, 19.4f, -46.6f, -23.5f, -58.4f, -34.6f, -77f, -12f,
    -0.1f, 51.5f, 2.3f, 48.9f, 13.4f, 52.5f, 12.5f, 41.9f, 37.6f, 55.7f, 30.5f, 50.4f, 31.2f, 30f,
    3.4f, 6.5f, 28f, -26f, 36.8f, -1.3f, 46.7f, 24.7f, 51.4f, 35.7f, 77.2f, 28.6f, 72.9f, 19f,
    88.4f, 22.6f, 100.5f, 13.8f, 106.8f, -6.2f, 121.5f, 31.2f, 116.4f, 39.9f, 139.7f, 35.7f,
    126.9f, 37.6f, 114.2f, 22.3f, 151.2f, -33.9f, 174.8f, -36.8f, -123f, 49f, -79.4f, 43.7f,
    28.9f, 41f, 24.9f, 60.2f, 18f, 59.3f, 30.3f, 59.9f
)

// ---------------------------------------------------------------- Земля

private fun DrawScope.drawGpsEarth(e: GpsEarth, cloudRot: Float, glow: Float) {
    val u = 1.dp.toPx()
    val c = e.c
    val r = e.r
    val sky = Color(0xFF6EC8FF)

    // атмосфера снаружи: тонкое голубое свечение вокруг шара
    val halo = r * 1.20f
    drawCircle(
        Brush.radialGradient(
            0f to Color.Transparent,
            0.82f to Color.Transparent,
            0.845f to sky.copy(alpha = 0.50f + 0.20f * glow),
            0.92f to sky.copy(alpha = 0.14f),
            1f to Color.Transparent,
            center = c,
            radius = halo
        ),
        radius = halo,
        center = c
    )

    // океан: светлее у «солнца», глубокий синий к краю
    drawCircle(
        Brush.radialGradient(
            0f to Color(0xFF4DB3F0),
            0.40f to Color(0xFF1B6BC0),
            0.78f to Color(0xFF0B3A78),
            1f to Color(0xFF041A3A),
            center = c + Offset(-0.30f * r, -0.34f * r),
            radius = r * 1.5f
        ),
        radius = r,
        center = c
    )

    fun polyPath(pts: List<Pair<Float, Float>>): Path? {
        val gps = pts.map { e.proj(it.first, it.second) }
        if (gps.none { it.vis }) return null
        val p = Path()
        gps.forEachIndexed { i, g -> if (i == 0) p.moveTo(g.o.x, g.o.y) else p.lineTo(g.o.x, g.o.y) }
        p.close()
        return p
    }

    // биомы по широте: тундра, леса, пустыни, саванна, экваториальные леса
    val landBrush = Brush.verticalGradient(
        0f to Color(0xFFEFF5F8),
        0.05f to Color(0xFFC9D6CC),
        0.13f to Color(0xFF4C8A44),
        0.24f to Color(0xFF5E9A45),
        0.30f to Color(0xFFC5A765),
        0.37f to Color(0xFF6FA043),
        0.50f to Color(0xFF2F7A34),
        0.63f to Color(0xFF6FA043),
        0.70f to Color(0xFFC9AA68),
        0.80f to Color(0xFF58923F),
        0.92f to Color(0xFFC9D6CC),
        1f to Color(0xFFEFF5F8),
        startY = c.y - r,
        endY = c.y + r
    )

    val clip = Path().apply { addOval(Rect(c, r)) }
    clipPath(clip) {
        // полярные шапки
        for (poly in GpsIceDense) {
            val p = polyPath(poly) ?: continue
            drawPath(p, Color(0xFFEAF4FA).copy(alpha = 0.96f))
        }
        // материки: мелководье, заливка по биомам, тонкая береговая линия
        for (poly in GpsLandDense) {
            val p = polyPath(poly) ?: continue
            drawPath(p, Color(0xFF5CE0E8).copy(alpha = 0.22f), style = Stroke(5f * u))
            drawPath(p, landBrush)
            drawPath(p, Color(0xFF1F4A2A).copy(alpha = 0.55f), style = Stroke(0.8f * u))
        }

        // облака: дрейфуют чуть быстрее поверхности
        for (cl in GpsClouds) {
            val g = e.proj(cl[0], cl[1], e.rot + cloudRot)
            if (!g.vis || g.z < 0.05f) continue
            val rad = cl[2] * r * (0.55f + 0.55f * g.z)
            val a = cl[3] * (0.30f + 0.70f * g.z)
            drawCircle(
                Brush.radialGradient(listOf(Color.White.copy(alpha = a), Color.Transparent), center = g.o, radius = rad),
                radius = rad,
                center = g.o
            )
        }

        // тень терминатора: «солнце» слева-сверху
        val lc = c + Offset(-0.52f * r, -0.58f * r)
        val lr = 1.9f * r
        val night = Color(0xFF01030A)
        drawCircle(
            Brush.radialGradient(
                0f to Color.Transparent,
                0.58f to Color.Transparent,
                0.74f to night.copy(alpha = 0.40f),
                0.88f to night.copy(alpha = 0.80f),
                1f to night.copy(alpha = 0.95f),
                center = lc,
                radius = lr
            ),
            radius = r,
            center = c
        )

        // огни городов на ночной стороне
        var i = 0
        while (i < GpsCities.size) {
            val g = e.proj(GpsCities[i], GpsCities[i + 1])
            i += 2
            if (!g.vis || g.z < 0.06f) continue
            val dx = g.o.x - lc.x
            val dy = g.o.y - lc.y
            val frac = sqrt(dx * dx + dy * dy) / lr
            val nt = gpsSmooth((frac - 0.70f) / 0.18f)
            if (nt < 0.02f) continue
            drawCircle(Color(0xFFFFC857).copy(alpha = 0.35f * nt), 4f * u, g.o)
            drawCircle(Color(0xFFFFF1B8).copy(alpha = 0.95f * nt), 1.3f * u, g.o)
        }

        // блик океана
        drawCircle(
            Brush.radialGradient(
                listOf(Color.White.copy(alpha = 0.20f), Color.Transparent),
                center = c + Offset(-0.36f * r, -0.40f * r),
                radius = r * 0.42f
            ),
            radius = r,
            center = c
        )
        // атмосфера на краю диска (эффект Френеля)
        drawCircle(
            Brush.radialGradient(
                0f to Color.Transparent,
                0.80f to Color.Transparent,
                0.93f to sky.copy(alpha = 0.30f + 0.15f * glow),
                1f to Color(0xFFBFE8FF).copy(alpha = 0.75f),
                center = c,
                radius = r
            ),
            radius = r,
            center = c
        )
    }
    // тонкий светлый лимб со стороны солнца
    drawArc(
        Color(0xFFD6F0FF).copy(alpha = 0.55f), 195f, 70f, false,
        Offset(c.x - r, c.y - r), Size(2f * r, 2f * r),
        style = Stroke(1.6f * u, cap = StrokeCap.Round)
    )
}

/** Светящаяся точка в координатах пользователя и флаг страны. */
private fun DrawScope.drawGpsMarker(
    e: GpsEarth,
    mark: Pair<Float, Float>?,
    markerT: Float,
    tw: Float,
    flag: String?,
    flagScale: Float,
    flagPaint: android.graphics.Paint
) {
    if (mark == null || markerT <= 0.01f) return
    val u = 1.dp.toPx()
    val deg = PI.toFloat() / 180f
    val green = Color(0xFF00FF9D)
    val c = e.c
    val g = e.proj(mark.first, mark.second)
    if (!(g.vis && g.z > 0.03f)) return
    val m = markerT
    val p = g.o
    val ang = atan2(p.y - c.y, p.x - c.x) / deg
    val zf = 0.25f + 0.75f * g.z
    drawCircle(
        Brush.radialGradient(listOf(green.copy(alpha = 0.9f * m), Color.Transparent), center = p, radius = 26f * u * m),
        radius = 26f * u * m,
        center = p
    )
    // расходящиеся кольца по поверхности
    for (k in 0..1) {
        val t = (tw + k * 0.5f) % 1f
        val rr = (5f + 22f * t) * u * m
        rotate(ang, pivot = p) {
            drawOval(
                green.copy(alpha = (0.8f * (1f - t) * m).coerceIn(0f, 1f)),
                topLeft = Offset(p.x - rr * zf, p.y - rr),
                size = Size(rr * 2f * zf, rr * 2f),
                style = Stroke(1.6f * u)
            )
        }
    }
    drawCircle(Color.White.copy(alpha = m.coerceIn(0f, 1f)), radius = 3.6f * u * m, center = p)
    drawCircle(green, radius = 2.2f * u * m, center = p)

    if (flag != null && flagScale > 0.01f) {
        val fs = m * flagScale
        val top = Offset(p.x, p.y - 36f * u * fs)
        val fc = Offset(top.x, top.y - 8f * u * fs)
        drawLine(
            Color.White.copy(alpha = (0.85f * fs).coerceIn(0f, 1f)), p, top,
            strokeWidth = 1.4f * u, cap = StrokeCap.Round
        )
        drawCircle(Color(0xCC02060F), radius = 17f * u * fs, center = fc)
        drawCircle(
            green.copy(alpha = (0.8f * fs).coerceIn(0f, 1f)),
            radius = 17f * u * fs, center = fc, style = Stroke(1.2f * u)
        )
        flagPaint.textSize = 24f * u * fs
        drawContext.canvas.nativeCanvas.drawText(flag, fc.x, fc.y + 8.5f * u * fs, flagPaint)
    }
}
