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
import androidx.compose.ui.input.pointer.pointerInput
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
import kotlin.math.tanh
import kotlin.random.Random
import androidx.compose.ui.graphics.drawscope.translate
import com.invisible.app.data.system.GeoCountry
import com.invisible.app.data.system.GeoPoly
import com.invisible.app.data.system.GeoSet
import com.invisible.app.data.system.GpsGeo
import com.invisible.app.data.system.GpsGeoData
import kotlinx.coroutines.launch
import kotlin.math.acos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.asin

private fun fmt6(v: Double): String = String.format(Locale.US, "%.6f", v)

/** Широта/долгота для показа: 50.450100° N, 30.523400° E. */
private fun fmtLat(v: Double): String = String.format(Locale.US, "%.6f° %s", kotlin.math.abs(v), if (v >= 0) "N" else "S")

private fun fmtLon(v: Double): String = String.format(Locale.US, "%.6f° %s", kotlin.math.abs(v), if (v >= 0) "E" else "W")

/** «Получить Ваши координаты»: анимация сигналов ровно 7 секунд (длительность AudioEngine.playGpsExchange1()). */
private const val LINK1_MS = 7000

/** «Повторить сигнал на землю»: большая анимация ровно 25 секунд (длительность AudioEngine.playGpsExchange2()). */
private const val CHAOS_MS = 25000L

/** Окно с координатами висит ровно 8 секунд и затем плавно исчезает само. */
private const val PANEL_MS = 8000L

/** Сценарий экрана: стартовая кнопка → сигнал 7 с → поворот и зум к флагу → окно 8 с → кнопка повтора → шоу 25 с → ... */
private enum class GpsPhase { START, LINKING, REVEAL, PANEL, REPEAT, FAILED }

/** Адрес и двухбуквенный ISO-код страны. */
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

    // границы стран и столицы (assets), читаются в фоне
    var geo by remember { mutableStateOf<GpsGeoData?>(null) }
    // страна, в которой стоит пользователь (определяется по своим же контурам, без интернета)
    var ownIso by remember { mutableStateOf<String?>(null) }

    // 0 — стартовый экран; > 0 — номер запуска анимации
    var attempt by remember { mutableIntStateOf(0) }
    // 1 — первый обмен сигналами (7 с), 2 — большое шоу «триангуляция» (25 с)
    var linkMode by remember { mutableIntStateOf(1) }
    var phase by remember { mutableStateOf(GpsPhase.START) }
    var revealCount by remember { mutableIntStateOf(0) }
    var markerOn by remember { mutableStateOf(false) }
    var panelVisible by remember { mutableStateOf(false) }
    val linking = phase == GpsPhase.LINKING

    // 0 — Земля свободно вращается; 1 — столица страны смотрит на нас
    val lockT = remember { Animatable(0f) }
    // 0 — вся планета; 1 — приближение до границ государства
    val zoomT = remember { Animatable(0f) }

    fun startLink(mode: Int, keepLocation: Boolean) {
        if (!keepLocation) {
            location = null
            address = null
            countryCode = null
            ownIso = null
            addressDone = false
        }
        panelVisible = false
        markerOn = false
        linkMode = mode
        phase = GpsPhase.LINKING
        attempt += 1
    }

    LaunchedEffect(Unit) {
        geo = withContext(Dispatchers.Default) { GpsGeo.load(context) }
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
            val ageMs = (android.os.SystemClock.elapsedRealtimeNanos() - loc.elapsedRealtimeNanos) / 1_000_000L
            // устаревшая «последняя известная» позиция (минуты и часы назад) не показывается как ваши координаты
            if (ageMs <= 90_000L) {
                // общая точка для экрана «Погода»: только достаточно точные позиции (не грубая сеть)
                if (loc.accuracy <= 150f) com.invisible.app.data.system.GpsFixStore.publish(loc)
                val cur = location
                val curAge = if (cur == null) Long.MAX_VALUE
                else (android.os.SystemClock.elapsedRealtimeNanos() - cur.elapsedRealtimeNanos) / 1_000_000L
                // точнее — заменяем; хуже — только если прежняя позиция уже устарела (человек мог переместиться)
                if (cur == null || loc.accuracy <= cur.accuracy + 5f || (curAge > 20_000L && loc.accuracy <= maxOf(cur.accuracy * 3f, 60f))) {
                    location = loc
                }
            }
        }
        val listener = object : LocationListenerCompat {
            override fun onLocationChanged(loc: Location) = accept(loc)
        }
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
        try {
            val providers = lm.allProviders
            for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
                if (providers.contains(p)) {
                    lm.requestLocationUpdates(p, 1000L, 0f, listener, Looper.getMainLooper())
                }
            }
            if (location == null) {
                (lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                    ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER))?.let(accept)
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

    // Анимация + звук.
    // Режим 1: ровно 7 с (playGpsExchange1); если координат ещё нет, сигнал продолжает идти.
    // Режим 2: ровно 25 с (playGpsExchange2): зов главного спутника, прилёт четырёх, круги сигналов, точка, лазер, флаг.
    LaunchedEffect(attempt) {
        if (attempt == 0) return@LaunchedEffect
        val mode = linkMode
        val t0 = System.currentTimeMillis()
        if (mode == 2) {
            AudioEngine.playGpsExchange2()
            delay(CHAOS_MS)
            // Земля уже смотрит на точку пользователя: закрепляем, чтобы после шоу не было рывка
            lockT.snapTo(1f)
        } else {
            AudioEngine.playGpsExchange1()
            delay(LINK1_MS.toLong())
            var nextPulse = LINK1_MS.toLong()
            while (true) {
                val el = System.currentTimeMillis() - t0
                val l = location
                if (l != null && (l.accuracy <= 50f || el > 14000L)) break
                if (el > 27000L) break
                if (el >= nextPulse) {
                    AudioEngine.playGpsExchange1()
                    nextPulse += LINK1_MS
                }
                delay(200)
            }
        }
        revealCount += 1
    }

    // Страна пользователя по собственным контурам (работает без интернета)
    val key = location?.let { String.format(Locale.US, "%.4f,%.4f", it.latitude, it.longitude) }
    LaunchedEffect(key, geo) {
        val loc = location
        val g = geo
        if (loc != null && g != null) {
            ownIso = withContext(Dispatchers.Default) {
                g.fine.countryNear(loc.longitude.toFloat(), loc.latitude.toFloat(), 1.0f)?.iso
            }
        }
    }

    // Адрес через Geocoder (нужен интернет)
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

    // Страна флага: сначала собственные контуры, затем код от Geocoder
    val iso: String? = (ownIso ?: countryCode)?.uppercase(Locale.US)?.takeIf { location != null && it.length == 2 && it != "--" }
    val country: GeoCountry? = iso?.let { geo?.fine?.byIso?.get(it) }
    val flag = iso?.let { WeatherTools.flagEmoji(it) }

    // Координаты получены: Земля поворачивается к столице, приближается до границ страны, ставится флаг, окно на 8 секунд
    LaunchedEffect(revealCount) {
        if (revealCount == 0) return@LaunchedEffect
        if (location == null) {
            phase = GpsPhase.FAILED
            return@LaunchedEffect
        }
        phase = GpsPhase.REVEAL
        // даём шансу определиться стране (контуры и Geocoder), но не дольше 1.2 с
        var waited = 0
        while (waited < 1200 && geo != null && ownIso == null && countryCode == null && addressDone.not()) {
            delay(100)
            waited += 100
        }
        val j1 = launch { lockT.animateTo(1f, tween(1800, easing = FastOutSlowInEasing)) }
        val j2 = launch {
            delay(600)
            zoomT.animateTo(1f, tween(2600, easing = FastOutSlowInEasing))
        }
        j1.join()
        j2.join()
        markerOn = true
        delay(900)
        panelVisible = true
        phase = GpsPhase.PANEL
        delay(PANEL_MS)
        panelVisible = false
        delay(500)
        phase = GpsPhase.REPEAT
        val j3 = launch { zoomT.animateTo(0f, tween(1600, easing = FastOutSlowInEasing)) }
        val j4 = launch { lockT.animateTo(0f, tween(1900, easing = FastOutSlowInEasing)) }
        j3.join()
        j4.join()
    }

    // Новый запуск анимации — Земля снова целиком и свободно вращается
    LaunchedEffect(linking) {
        if (linking) {
            val a = launch { zoomT.animateTo(0f, tween(700)) }
            lockT.animateTo(0f, tween(700))
            a.join()
        }
    }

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
    val shiftState = animateFloatAsState(
        targetValue = if (panelVisible) 1f else 0f,
        animationSpec = tween(900),
        label = "shift"
    )

    val loc = location
    val failed = phase == GpsPhase.FAILED
    val userPos = loc?.let { Pair(it.longitude.toFloat(), it.latitude.toFloat()) }
    // флаг стоит строго на ваших координатах (раньше он ставился на столицу страны)
    val flagPos: Pair<Float, Float>? = userPos
    val zoomAlpha = country?.halfExtent ?: 0.09f
    val cfgH = LocalConfiguration.current.screenHeightDp.dp

    BoxWithConstraints(Modifier.fillMaxWidth()) {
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
                zoomT = { zoomT.value },
                zoomAlpha = zoomAlpha,
                user = userPos,
                flagPos = flagPos,
                countryIso = iso,
                markerT = { markerState.value },
                flag = flag,
                flagScale = { flagScaleState.value },
                geo = geo,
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
                        InfoRow("Широта", fmtLat(l.latitude))
                        InfoRow("Долгота", fmtLon(l.longitude))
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

            // Нижняя кнопка: на старте «получить Ваши координаты», после окна — «повторить сигнал на землю»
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
//  Сцена: объёмная Земля, большие спутники, живые сигналы
// ============================================================================

private val GPS_CYAN = Color(0xFF5CE0E8)
private val GPS_VIOLET = Color(0xFFC77DFF)
private val GPS_GOLD = Color(0xFFFFC857)
private val GPS_GREEN = Color(0xFF00FF9D)
private val GPS_PINK = Color(0xFFFF6BD6)
private val GPS_SAT_COLORS = listOf(GPS_CYAN, GPS_VIOLET, GPS_GOLD, GPS_GREEN, GPS_PINK)

/** Сколько спутников в большом шоу (главный и четыре помощника) и их размер (доля радиуса Земли). */
private const val GPS_SAT_N = 5
private const val GPS_SAT_SZ = 0.20f

/**
 * Земля и спутники на Canvas.
 *  - стартовый экран: Земля вращается, вокруг неё спокойно летит ОДИН спутник;
 *  - linkMode 1 (7 с): спутник обменивается сигналами с поверхностью: конус света, спиральные лучи, волны;
 *  - linkMode 2 (25 с, «триангуляция»): главный спутник обращается волной в космос и зовёт остальных, прилетают ещё 4;
 *    четыре спутника расходятся к разным краям Земли, каждый рисует на поверхности светящийся круг, круги растут
 *    и сходятся в одной точке (ваша позиция, как в настоящем GPS); в точке вспыхивает прицел, главный спутник бьёт
 *    лазером, на точке вырастает флаг страны; помощники улетают в космос, главный остаётся на орбите;
 *  - после ответа Земля поворачивается столицей к нам и приближается до границ страны, на столице стоит флаг.
 */
@Composable
private fun SatelliteEarthView(
    linking: Boolean,
    linkMode: Int,
    runId: Int,
    shift: () -> Float,
    lockT: () -> Float,
    zoomT: () -> Float,
    zoomAlpha: Float,
    user: Pair<Float, Float>?,
    flagPos: Pair<Float, Float>?,
    countryIso: String?,
    markerT: () -> Float,
    flag: String?,
    flagScale: () -> Float,
    geo: GpsGeoData?,
    modifier: Modifier = Modifier
) {
    val clock = remember { mutableFloatStateOf(0f) }
    val orbit = remember { mutableFloatStateOf(0f) }
    val spin = remember { mutableFloatStateOf(0f) }
    val tw = remember { mutableFloatStateOf(0f) }
    val runStart = remember { mutableFloatStateOf(0f) }

    val orbitSpeed by animateFloatAsState(
        if (linking && linkMode == 1) 0.20f else 1f / 15f, tween(700), label = "orbitSpeed"
    )
    val speedNow by rememberUpdatedState(orbitSpeed)
    val glowOn by animateFloatAsState(if (linking) 1f else 0f, tween(500), label = "glowOn")
    val sigOn by animateFloatAsState(if (linking) 1f else 0f, tween(600), label = "sigOn")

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

    // начало каждого запуска: «секундомер» шоу обнуляется
    LaunchedEffect(runId) {
        runStart.floatValue = clock.floatValue
    }

    val stars = remember {
        val rnd = Random(11)
        List(170) {
            floatArrayOf(rnd.nextFloat(), rnd.nextFloat(), 0.4f + rnd.nextFloat() * 1.3f, rnd.nextFloat(), rnd.nextFloat())
        }
    }
    val flagPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = android.graphics.Paint.Align.CENTER
        }
    }

    Canvas(modifier = modifier) {
        // лёгкая тряска экрана в момент попадания лазера
        val tShow = clock.floatValue - runStart.floatValue
        var shX = 0f
        var shY = 0f
        if (linkMode == 2 && tShow >= GPS_HIT_T && tShow < GPS_HIT_T + 0.8f) {
            val kq = 1f - (tShow - GPS_HIT_T) / 0.8f
            val amp = 4.dp.toPx() * kq * kq
            shX = amp * sin(tShow * 83f)
            shY = amp * cos(tShow * 71f)
        }
        translate(shX, shY) {
            drawSpace(
                orbit = orbit.floatValue,
                spinDeg = spin.floatValue * 360f,
                tw = tw.floatValue,
                clock = clock.floatValue,
                t = clock.floatValue - runStart.floatValue,
                mode = linkMode,
                sigOn = sigOn,
                glowOn = glowOn,
                shift = shift(),
                lockT = lockT(),
                zoomT = zoomT(),
                zoomAlpha = zoomAlpha,
                user = user,
                flagPos = flagPos,
                countryIso = countryIso,
                markerT = markerT(),
                flag = flag,
                flagScale = flagScale(),
                flagPaint = flagPaint,
                stars = stars,
                geo = geo
            )
        }
    }
}

// ---------------------------------------------------------------- траектории спутников

private val GPS_DEG = (PI / 180.0).toFloat()

private fun gpsLerp(a: Offset, b: Offset, t: Float): Offset =
    Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

/**
 * Орбиты пяти спутников. Каждая орбита чуть отличается шириной и наклоном, но все пять спутников
 * идут с одинаковой скоростью и сдвинуты по фазе на пятую часть круга, поэтому не пересекаются.
 * Дальняя дуга орбиты проходит ВЫШЕ диска Земли, ближняя — перед нижней частью планеты:
 * спутник никогда не уходит за Землю и всегда виден (координаты в радиусах Земли).
 */
private val GPS_ORB_A = floatArrayOf(1.172f, 1.187f, 1.149f, 1.179f, 1.188f)
private val GPS_ORB_PHI = floatArrayOf(-0.043f, 0.032f, 0.097f, 0.052f, -0.052f)

private fun gpsOrbitShape(i: Int, a: Float): GpsV3 {
    val s = sin(a)
    val g = 1f / (1f + exp(8f * s))
    val x = GPS_ORB_A[i] * cos(a)
    val y = s * (0.84f + 0.40f * g)
    val p = GPS_ORB_PHI[i]
    return GpsV3(x * cos(p) - y * sin(p), x * sin(p) + y * cos(p), s)
}

/** Орбита главного спутника; orbit — доля оборота 0..1. */
private fun gpsOrbitPos(orbit: Float): GpsV3 = gpsOrbitShape(0, orbit * 2f * PI.toFloat())

/** Положение спутника i на своей орбите. */
private fun gpsOrbitOf(i: Int, orbit: Float): GpsV3 = gpsOrbitShape(i, (orbit + i / 5f) * 2f * PI.toFloat())

/** Длина шоу, секунд (совпадает с CHAOS_MS и с длиной музыки playGpsExchange2). */
private const val GPS_SHOW_S = 25f

/** Секунда, когда лазер главного спутника попадает в вашу точку. */
private const val GPS_HIT_T = 19.1f

/** Сколько помощников прилетает на зов главного спутника. */
private const val GPS_HELPERS = 4

/**
 * Станции четырёх помощников: азимут (от оси +x к +y экрана, градусы) и угловое расстояние до вашей точки.
 * Когда Земля повёрнута к нам вашей точкой, она в центре диска, поэтому спутник стоит над точкой
 * на поверхности в этом направлении и на этом расстоянии, а его круг сигнала в конце имеет
 * радиус ровно в это расстояние и проходит через вашу точку.
 */
private val GPS_ST_AZ = floatArrayOf(215f, 325f, 40f, 140f)
private val GPS_ST_D = floatArrayOf(66f, 72f, 62f, 70f)

/** Единичный вектор (в системе экрана) точки на Земле под станцией k. */
private fun gpsStationUnit(k: Int): GpsV3 {
    val az = GPS_ST_AZ[k] * GPS_DEG
    val d = GPS_ST_D[k] * GPS_DEG
    return GpsV3(sin(d) * cos(az), sin(d) * sin(az), cos(d))
}

/** Строй, в который помощники слетаются возле главного спутника, и точки, откуда они прилетают. */
private val GPS_CL = arrayOf(
    GpsV3(-0.98f, -1.02f, 0.5f), GpsV3(-0.34f, -1.20f, 0.55f),
    GpsV3(0.34f, -1.20f, 0.55f), GpsV3(0.98f, -1.02f, 0.5f)
)
private val GPS_FAR = arrayOf(
    GpsV3(-3.6f, -1.6f, 0.3f), GpsV3(-2.4f, -3.2f, 0.3f),
    GpsV3(2.4f, -3.2f, 0.3f), GpsV3(3.6f, -1.6f, 0.3f)
)

private const val GPS_ARRIVE_D = 1.9f
private const val GPS_SPREAD_D = 2.6f
private const val GPS_LEAVE_D = 2.8f

private fun gpsArriveT(k: Int): Float = 3.0f + 0.45f * k
private fun gpsSpreadT(k: Int): Float = 7.2f + 0.15f * k
private fun gpsLeaveT(k: Int): Float = 21.6f + 0.2f * k

/** Начало и конец роста круга спутника k. */
private fun gpsCapStart(k: Int): Float = 9.6f + 0.55f * k
private fun gpsCapEnd(k: Int): Float = 16.0f + 0.35f * k

/**
 * Спутник i на секунде t шоу (t < 0 — шоу нет, летит только главный по спокойной орбите).
 *
 * Шоу (25 с):
 *  0–3.2 с — главный спутник (i = 0) зовёт волной в космос; он всё шоу летит по своей орбите;
 *  3–6.5 с — помощники 1–4 по очереди прилетают из дальних углов к главному;
 *  7.2–10 с — расходятся к четырём краям Земли (станции);
 *  9.6–17 с — на поверхности растут круги, в 17 с сходятся в вашей точке;
 *  17–19 с — прицел, 18.3–19.1 с лазер главного спутника, 19.45 с флаг;
 *  21.6–25 с — помощники улетают в космос, главный остаётся на орбите.
 */
private fun gpsSatRaw(i: Int, orbit: Float, t: Float): GpsSat {
    val o = gpsOrbitOf(i, orbit)
    var v = o
    var wgt = 0f
    var sc = 1f
    var up = 0f
    if (t >= 0f) {
        if (i == 0) {
            // во время зова главный спутник «раздувается» и пульсирует
            val call = gpsSmooth(t / 0.5f) * (1f - gpsSmooth((t - 3.0f) / 0.7f))
            sc = 1f + 0.30f * call * (0.75f + 0.25f * sin(7f * t))
            up = 1f
        } else {
            val k = i - 1
            val st = gpsStationUnit(k)
            val stV = GpsV3(st.x * 1.24f, st.y * 1.24f, st.z * 1.24f)
            val cl = GPS_CL[k]
            val far = GPS_FAR[k]
            val ta = gpsArriveT(k)
            val ts = gpsSpreadT(k)
            val tl = gpsLeaveT(k)
            val ph = k * 1.7f
            var s = 0.72f
            if (t < ta) {
                v = far
                s = 0.25f
            } else if (t < ta + GPS_ARRIVE_D) {
                val x = (t - ta) / GPS_ARRIVE_D
                val e = 1f - (1f - x) * (1f - x) * (1f - x)
                v = GpsV3(
                    far.x + (cl.x - far.x) * e,
                    far.y + (cl.y - far.y) * e - 0.30f * sin(PI.toFloat() * x),
                    far.z + (cl.z - far.z) * e
                )
                s = 0.25f + 0.47f * gpsSmooth(x * 1.4f)
            } else if (t < ts) {
                v = GpsV3(cl.x + 0.02f * sin(2.3f * t + ph), cl.y + 0.025f * cos(1.9f * t + ph), cl.z)
            } else if (t < ts + GPS_SPREAD_D) {
                val x = (t - ts) / GPS_SPREAD_D
                val e = gpsSmooth(x)
                v = GpsV3(
                    cl.x + (stV.x - cl.x) * e,
                    cl.y + (stV.y - cl.y) * e - 0.18f * sin(PI.toFloat() * x),
                    cl.z + (stV.z - cl.z) * e
                )
                s = 0.72f + 0.28f * e
            } else if (t < tl) {
                v = GpsV3(stV.x + 0.012f * sin(2.1f * t + ph), stV.y + 0.015f * cos(1.7f * t + ph), stV.z)
                s = 1f
            } else {
                val x = ((t - tl) / GPS_LEAVE_D).coerceIn(0f, 1f)
                val e = x * x
                val ax = stV.x * 2.9f
                val ay = stV.y * 2.9f
                val az = stV.z + 0.8f
                v = GpsV3(stV.x + (ax - stV.x) * e, stV.y + (ay - stV.y) * e, stV.z + (az - stV.z) * e)
                s = 1f - 0.88f * e
            }
            val ap = gpsSmooth((t - ta) / 0.5f)
            val gone = gpsSmooth((t - (tl + GPS_LEAVE_D - 0.5f)) / 0.5f)
            up = ap
            wgt = ap * (1f - gone)
            sc = s * (0.4f + 0.6f * ap)
        }
    }
    val zn = v.z / max(gpsLen(v), 0.001f)
    sc *= 0.80f + 0.30f * (zn * 0.5f + 0.5f)
    val vis = !(v.z < 0f && v.x * v.x + v.y * v.y < 1f)
    return GpsSat(v, vis, sc, 0f, wgt, up)
}

/** То же плюс крен: спутник слегка наклоняется по направлению полёта (всегда «вверх ногами» не бывает). */
private fun gpsSatAt(i: Int, orbit: Float, t: Float): GpsSat {
    val a = gpsSatRaw(i, orbit, t)
    val b = gpsSatRaw(i, orbit + 0.004f, if (t < 0f) t else t + 0.04f)
    val dx = b.v.x - a.v.x
    val dy = b.v.y - a.v.y
    val spd = abs(dx) + abs(dy)
    var roll = 0f
    if (spd > 1e-5f) {
        var ang = atan2(dy, dx) / GPS_DEG
        if (ang > 90f) ang -= 180f else if (ang < -90f) ang += 180f
        roll = ang * gpsSmooth((spd - 0.004f) / 0.008f)
    }
    return GpsSat(a.v, a.vis, a.sc, roll, a.wgt, a.up)
}

// ---------------------------------------------------------------- спутник

private fun Path.pm(o: Offset) {
    moveTo(o.x, o.y)
}

private fun Path.pl(o: Offset) {
    lineTo(o.x, o.y)
}

private fun Path.pc(a: Offset, b: Offset, c: Offset) {
    cubicTo(a.x, a.y, b.x, b.y, c.x, c.y)
}

/**
 * Спутник «как в фантастическом фильме»: вытянутый стальной корпус-веретено с неоновой жилой и
 * сенсорной линзой, светящееся кольцо-гало вокруг корпуса, две угловые трёхсекционные панели с сеткой
 * и бегущим бликом, мачта с антенной-тарелкой и дугами сигнала, сопло с живым факелом и навигационные огни.
 * Все детали плоские (заливки и градиенты), без размытия и слоёв, чтобы пять спутников шли плавно
 * и на слабых телефонах. sz — масштаб (половина высоты корпуса), build — «сборка» 0..1.
 */
private fun DrawScope.drawGpsSatellite(
    p: Offset, sz: Float, rollDeg: Float, glow: Float, tw: Float, accent: Color, build: Float = 1f
) {
    if (build < 0.01f) return
    val u = 1.dp.toPx()
    val bk = gpsSmooth(build)
    val twoPi = 2f * PI.toFloat()
    val pulse = 0.5f + 0.5f * sin(tw * twoPi)
    val fast = 0.5f + 0.5f * sin(tw * 3f * twoPi)
    fun q(x: Float, y: Float) = Offset(p.x + x * sz, p.y + y * sz)
    val steelHi = Color(0xFFEAF2FA)
    val steelMid = Color(0xFF8E9DB5)
    val steelLo = Color(0xFF263044)
    val outline = Color(0xFF0C1322)
    val panelDark = Color(0xFF071A3F)
    val panelLit = Color(0xFF1F6FD0)
    val red = Color(0xFFFF4D4D)
    val green = Color(0xFF3DFF9A)

    // мягкое объёмное свечение: один градиент
    val gr = sz * 3.3f
    drawCircle(
        Brush.radialGradient(
            listOf(accent.copy(alpha = (0.16f + 0.30f * glow) * bk), Color.Transparent),
            center = p,
            radius = gr
        ),
        radius = gr,
        center = p
    )

    val gs = 0.5f + 0.5f * bk
    withTransform({ scale(gs, gs, p) }) {
        rotate(rollDeg, pivot = p) {
            // кольцо-гало: задняя половина (позади корпуса)
            val rTL = q(-0.82f, -0.08f)
            val rSz = Size(1.64f * sz, 0.36f * sz)
            drawArc(
                color = accent.copy(alpha = 0.35f), startAngle = 180f, sweepAngle = 180f, useCenter = false,
                topLeft = rTL, size = rSz, style = Stroke(1.4f * u)
            )

            // панели: с каждой стороны три угловые секции, внешние чуть короче и приподняты
            for (sd in intArrayOf(-1, 1)) {
                val s = sd.toFloat()
                drawLine(steelMid, q(s * 0.28f, 0f), q(s * 0.44f, 0f), 2.4f * u)
                var x0 = 0.44f
                for (i in 0..2) {
                    val wdt = 0.46f
                    val hin = 0.58f - 0.06f * i
                    val hout = hin - 0.07f
                    val sw = 0.10f
                    val xa = s * x0
                    val xb = s * (x0 + wdt)
                    val path = Path().apply {
                        pm(q(xa, -hin))
                        pl(q(xb, -hout - sw))
                        pl(q(xb, hout - sw))
                        pl(q(xa, hin))
                        close()
                    }
                    drawPath(
                        path,
                        Brush.linearGradient(
                            listOf(panelDark, panelLit, panelDark),
                            start = q(xa, -hin),
                            end = q(xb, hin)
                        )
                    )
                    // сетка элементов
                    drawLine(accent.copy(alpha = 0.30f), q(xa, -hin * 0.34f), q(xb, -hout * 0.34f - sw), 0.8f * u)
                    drawLine(accent.copy(alpha = 0.30f), q(xa, hin * 0.34f), q(xb, hout * 0.34f - sw), 0.8f * u)
                    val xm = (xa + xb) / 2f
                    drawLine(
                        accent.copy(alpha = 0.30f),
                        q(xm, -(hin + hout) / 2f - sw / 2f), q(xm, (hin + hout) / 2f - sw / 2f), 0.8f * u
                    )
                    // бегущий блик
                    val f = (tw * 2f + i * 0.31f + (if (sd < 0) 0f else 0.5f)) % 1f
                    val bx = xa + (xb - xa) * f
                    drawLine(Color.White.copy(alpha = 0.32f), q(bx, -hin * 0.8f), q(bx - s * 0.09f, hin * 0.8f), 1.3f * u)
                    // неоновая кромка
                    drawPath(path, accent.copy(alpha = 0.85f), style = Stroke(1.0f * u))
                    drawLine(
                        Color.White.copy(alpha = 0.55f + 0.35f * fast),
                        q(xa, -hin), q(xb, -hout - sw), 1.5f * u
                    )
                    x0 += wdt + 0.05f
                }
                // навигационный огонёк на конце крыла
                drawCircle(
                    (if (sd < 0) red else green).copy(alpha = 0.35f + 0.65f * fast),
                    1.8f * u,
                    q(s * 1.92f, -0.10f)
                )
            }

            // корпус-веретено
            val hull = Path().apply {
                pm(q(0f, -1.0f))
                pc(q(0.30f, -0.80f), q(0.35f, -0.40f), q(0.31f, 0.55f))
                pl(q(0.22f, 0.86f))
                pl(q(-0.22f, 0.86f))
                pl(q(-0.31f, 0.55f))
                pc(q(-0.35f, -0.40f), q(-0.30f, -0.80f), q(0f, -1.0f))
                close()
            }
            drawPath(
                hull,
                Brush.horizontalGradient(
                    listOf(steelLo, steelMid, steelHi, steelMid, steelLo),
                    startX = p.x - 0.35f * sz,
                    endX = p.x + 0.35f * sz
                )
            )
            drawPath(hull, outline.copy(alpha = 0.85f), style = Stroke(1.1f * u))
            // панельные швы
            drawLine(steelLo.copy(alpha = 0.7f), q(-0.33f, -0.30f), q(0.33f, -0.30f), 1f * u)
            drawLine(steelLo.copy(alpha = 0.7f), q(-0.33f, 0.45f), q(0.33f, 0.45f), 1f * u)
            // неоновая жила по центру
            drawLine(accent.copy(alpha = 0.30f + 0.25f * pulse), q(0f, -0.62f), q(0f, 0.78f), 3.4f * u)
            drawLine(accent.copy(alpha = 0.9f), q(0f, -0.62f), q(0f, 0.78f), 1.0f * u)
            // сенсорная линза у носа
            val lens = q(0f, -0.50f)
            val lr = sz * (0.15f + 0.03f * pulse)
            drawCircle(
                Brush.radialGradient(
                    listOf(Color.White, accent.copy(alpha = 0.9f), Color.Transparent),
                    center = lens,
                    radius = lr
                ),
                radius = lr,
                center = lens
            )

            // кольцо-гало: передняя половина (перед корпусом), неоновая
            drawArc(
                color = accent.copy(alpha = 0.30f), startAngle = 0f, sweepAngle = 180f, useCenter = false,
                topLeft = rTL, size = rSz, style = Stroke(5f * u)
            )
            drawArc(
                color = accent.copy(alpha = 0.95f), startAngle = 0f, sweepAngle = 180f, useCenter = false,
                topLeft = rTL, size = rSz, style = Stroke(1.6f * u)
            )
            drawArc(
                color = Color.White.copy(alpha = 0.55f), startAngle = 0f, sweepAngle = 180f, useCenter = false,
                topLeft = rTL, size = rSz, style = Stroke(0.6f * u)
            )

            // сопло и живой факел двигателя
            val bell = Path().apply {
                pm(q(-0.22f, 0.86f))
                pl(q(0.22f, 0.86f))
                pl(q(0.32f, 1.10f))
                pl(q(-0.32f, 1.10f))
                close()
            }
            drawPath(bell, Brush.verticalGradient(listOf(steelMid, steelLo), startY = q(0f, 0.86f).y, endY = q(0f, 1.10f).y))
            drawPath(bell, outline.copy(alpha = 0.85f), style = Stroke(0.9f * u))
            val flU = 0.55f + 0.40f * pulse
            val flame = Path().apply {
                pm(q(-0.20f, 1.10f))
                pl(q(0f, 1.10f + flU))
                pl(q(0.20f, 1.10f))
                close()
            }
            drawPath(
                flame,
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.95f), accent.copy(alpha = 0.8f), Color.Transparent),
                    startY = q(0f, 1.10f).y,
                    endY = q(0f, 1.10f + flU).y
                )
            )
            val ng = q(0f, 1.10f)
            drawCircle(
                Brush.radialGradient(
                    listOf(Color.White.copy(alpha = 0.9f), accent.copy(alpha = 0.55f), Color.Transparent),
                    center = ng,
                    radius = sz * 0.34f
                ),
                radius = sz * 0.34f,
                center = ng
            )

            // мачта, тарелка и дуги сигнала
            drawLine(steelMid, q(0f, -1.0f), q(0f, -1.34f), 1.6f * u)
            val dTL = q(-0.40f, -1.62f)
            val dSz = Size(0.80f * sz, 0.30f * sz)
            drawArc(
                color = steelHi.copy(alpha = 0.95f), startAngle = 15f, sweepAngle = 150f, useCenter = true,
                topLeft = dTL, size = dSz
            )
            drawArc(
                color = accent.copy(alpha = 0.9f), startAngle = 15f, sweepAngle = 150f, useCenter = false,
                topLeft = dTL, size = dSz, style = Stroke(1.2f * u)
            )
            val fp = q(0f, -1.74f)
            drawLine(steelMid, q(0f, -1.47f), fp, 1.2f * u)
            drawCircle(accent.copy(alpha = 0.95f), 1.7f * u, fp)
            for (k in 0..1) {
                val ph = (tw * 2f + k * 0.5f) % 1f
                val rr = sz * (0.30f + 0.70f * ph)
                drawArc(
                    color = accent.copy(alpha = (1f - ph) * 0.8f * (0.4f + 0.6f * glow)),
                    startAngle = -140f, sweepAngle = 100f, useCenter = false,
                    topLeft = Offset(fp.x - rr, fp.y - rr), size = Size(rr * 2f, rr * 2f),
                    style = Stroke(1.2f * u, cap = StrokeCap.Round)
                )
            }

            // звёздный блеск на корпусе
            val sp0 = q(-0.16f, -0.66f)
            val sl = sz * (0.35f + 0.25f * pulse)
            drawLine(Color.White.copy(alpha = 0.30f + 0.40f * pulse), Offset(sp0.x - sl, sp0.y), Offset(sp0.x + sl, sp0.y), 1f * u)
            drawLine(Color.White.copy(alpha = 0.30f + 0.40f * pulse), Offset(sp0.x, sp0.y - sl), Offset(sp0.x, sp0.y + sl), 1f * u)
        }
    }
}

// ---------------------------------------------------------------- сигналы

private class GroundInfo(val p: Offset, val ang: Float, val zf: Float, val front: Boolean)

private fun gpsGroundInfo(c: Offset, r: Float, v: GpsV3): GroundInfo {
    val l = max(gpsLen(v), 0.001f)
    val nx = v.x / l
    val ny = v.y / l
    val nz = v.z / l
    return GroundInfo(Offset(c.x + nx * r, c.y + ny * r), atan2(ny, nx) / GPS_DEG, max(nz, 0f), nz > 0.03f)
}

/** Расходящиеся круговые волны вокруг точки. */
private fun DrawScope.drawWaveRings(
    center: Offset, clock: Float, minR: Float, maxR: Float, col: Color, count: Int, alpha: Float, period: Float
) {
    if (alpha < 0.01f) return
    val u = 1.dp.toPx()
    for (k in 0 until count) {
        val ph = ((clock / period) + k.toFloat() / count) % 1f
        val rr = minR + (maxR - minR) * ph
        val a = (alpha * (1f - ph) * gpsSmooth(ph * 6f)).coerceIn(0f, 1f)
        drawCircle(col.copy(alpha = a * 0.30f), rr, center, style = Stroke(5f * u * (1f - ph) + 1f * u))
        drawCircle(col.copy(alpha = a), rr, center, style = Stroke(1.5f * u * (1f - ph) + 0.6f * u))
    }
}

/** Световой конус от спутника к поверхности. */
private fun DrawScope.drawCone(sp: Offset, gp: Offset, halfWidth: Float, col: Color, alpha: Float) {
    if (alpha < 0.01f) return
    val dx = gp.x - sp.x
    val dy = gp.y - sp.y
    val len = hypot(dx, dy)
    if (len < 4f) return
    val nx = -dy / len
    val ny = dx / len
    val path = Path().apply {
        moveTo(sp.x, sp.y)
        lineTo(gp.x + nx * halfWidth, gp.y + ny * halfWidth)
        lineTo(gp.x - nx * halfWidth, gp.y - ny * halfWidth)
        close()
    }
    drawPath(
        path,
        Brush.linearGradient(
            listOf(col.copy(alpha = alpha), col.copy(alpha = alpha * 0.12f)),
            start = sp,
            end = gp
        )
    )
}

/** Двойная спираль из двух светящихся нитей вдоль луча. */
private fun DrawScope.drawHelixBeam(a: Offset, b: Offset, clock: Float, amp: Float, c1: Color, c2: Color, alpha: Float) {
    if (alpha < 0.01f) return
    val u = 1.dp.toPx()
    val dx = b.x - a.x
    val dy = b.y - a.y
    val len = hypot(dx, dy)
    if (len < 6f) return
    val nx = -dy / len
    val ny = dx / len
    val n = (len / (9f * u)).toInt().coerceIn(10, 46)
    var p1 = a
    var p2 = a
    val twoPi = 2f * PI.toFloat()
    for (j in 1..n) {
        val s = j / n.toFloat()
        val env = sin(PI.toFloat() * s)
        val ph = s * len / (26f * u) * twoPi - clock * 5f
        val o = amp * env * sin(ph)
        val bx = a.x + dx * s
        val by = a.y + dy * s
        val q1 = Offset(bx + nx * o, by + ny * o)
        val q2 = Offset(bx - nx * o, by - ny * o)
        drawLine(c1.copy(alpha = alpha * 0.25f), p1, q1, 4.5f * u)
        drawLine(c1.copy(alpha = alpha * 0.95f), p1, q1, 1.5f * u)
        drawLine(c2.copy(alpha = alpha * 0.25f), p2, q2, 4.5f * u)
        drawLine(c2.copy(alpha = alpha * 0.95f), p2, q2, 1.5f * u)
        p1 = q1
        p2 = q2
    }
    drawLine(Color.White.copy(alpha = alpha * 0.45f), a, b, 1f * u)
}

/** Светящийся пакет данных с хвостом-кометой. */
private fun DrawScope.drawPacket(p: Offset, from: Offset, col: Color, alpha: Float) {
    if (alpha < 0.01f) return
    val u = 1.dp.toPx()
    val dx = from.x - p.x
    val dy = from.y - p.y
    val l = max(hypot(dx, dy), 0.001f)
    val ux = dx / l
    val uy = dy / l
    for (k in 5 downTo 1) {
        val q = Offset(p.x + ux * k * 5f * u, p.y + uy * k * 5f * u)
        drawCircle(col.copy(alpha = alpha * (1f - k / 6f) * 0.7f), (4.4f - k * 0.55f) * u, q)
    }
    drawCircle(col.copy(alpha = alpha * 0.35f), 10f * u, p)
    drawCircle(Color.White.copy(alpha = alpha), 2.6f * u, p)
}

/**
 * Вихрь вокруг точки: спиральные рукава из светящихся точек вращаются и «стекают» наружу,
 * в начале и в конце пути точки гаснут. [dir] = 1 или -1 — направление закрутки.
 */
private fun DrawScope.drawVortex(
    center: Offset, rIn: Float, rOut: Float, clock: Float, col: Color, col2: Color,
    arms: Int, dir: Float, alpha: Float
) {
    if (alpha < 0.01f) return
    val u = 1.dp.toPx()
    val twoPi = 2f * PI.toFloat()
    val dots = 12
    for (a in 0 until arms) {
        val base = twoPi * a / arms + clock * 2.4f * dir
        for (j in 0 until dots) {
            val f = (j / dots.toFloat() + clock * 0.32f) % 1f
            val rr = rIn + (rOut - rIn) * f
            val ang = base + dir * f * 2.8f
            val pos = Offset(center.x + cos(ang) * rr, center.y + sin(ang) * rr)
            val fade = sin(PI.toFloat() * f)
            val c = if (j % 3 == 0) col2 else col
            drawCircle(c.copy(alpha = (alpha * 0.22f * fade).coerceIn(0f, 1f)), (4.4f * (1f - 0.5f * f) + 1f) * u, pos)
            drawCircle(c.copy(alpha = (alpha * 0.9f * fade).coerceIn(0f, 1f)), (2.0f * (1f - 0.6f * f) + 0.5f) * u, pos)
        }
    }
}

/** Вихрь на поверхности Земли в точке касания луча (сплюснут перспективой). */
private fun DrawScope.drawGroundVortex(g: GroundInfo, clock: Float, col: Color, alpha: Float) {
    if (alpha < 0.01f || !g.front) return
    val u = 1.dp.toPx()
    val zf = 0.25f + 0.75f * g.zf
    val twoPi = 2f * PI.toFloat()
    rotate(g.ang, pivot = g.p) {
        for (a in 0 until 2) {
            val base = twoPi * a / 2f + clock * 3f
            for (j in 0 until 10) {
                val f = (j / 10f + clock * 0.4f) % 1f
                val rr = (3f + 30f * f) * u
                val ang = base + f * 3.2f
                val pos = Offset(g.p.x + cos(ang) * rr * zf, g.p.y + sin(ang) * rr)
                val fade = sin(PI.toFloat() * f)
                drawCircle(col.copy(alpha = (alpha * 0.85f * fade).coerceIn(0f, 1f)), (1.9f * (1f - 0.5f * f) + 0.5f) * u, pos)
            }
        }
    }
}

/** Круги по поверхности Земли в точке касания луча (сплюснуты перспективой). */
private fun DrawScope.drawGroundRipple(g: GroundInfo, clock: Float, col: Color, alpha: Float) {
    if (alpha < 0.01f || !g.front) return
    val u = 1.dp.toPx()
    val zf = 0.25f + 0.75f * g.zf
    drawCircle(
        Brush.radialGradient(listOf(col.copy(alpha = 0.85f * alpha), Color.Transparent), center = g.p, radius = 24f * u),
        radius = 24f * u,
        center = g.p
    )
    for (k in 0..2) {
        val ph = (clock * 0.8f + k / 3f) % 1f
        val rr = (4f + 34f * ph) * u
        rotate(g.ang, pivot = g.p) {
            drawOval(
                col.copy(alpha = (0.85f * (1f - ph) * alpha).coerceIn(0f, 1f)),
                topLeft = Offset(g.p.x - rr * zf, g.p.y - rr),
                size = Size(rr * 2f * zf, rr * 2f),
                style = Stroke(1.7f * u)
            )
        }
    }
    drawCircle(Color.White.copy(alpha = alpha), 2.8f * u, g.p)
}

/** Звёздный блеск (4 луча) вокруг точки. */
/**
 * Лазер-волна от излучателя [a] к точке [b]: яркая жила, неоновое свечение, бегущая синусоидальная волна
 * и кольца, летящие к цели. prog — длина луча (0..1), alpha — общая яркость.
 */
private fun DrawScope.drawLaser(a: Offset, b: Offset, prog: Float, clock: Float, alpha: Float) {
    if (alpha < 0.01f || prog < 0.01f) return
    val u = 1.dp.toPx()
    val head = gpsLerp(a, b, prog)
    val dx = head.x - a.x
    val dy = head.y - a.y
    val len = max(hypot(dx, dy), 1f)
    val nx = -dy / len
    val ny = dx / len
    drawLine(GPS_CYAN.copy(alpha = 0.16f * alpha), a, head, 22f * u, cap = StrokeCap.Round)
    drawLine(GPS_CYAN.copy(alpha = 0.34f * alpha), a, head, 10f * u, cap = StrokeCap.Round)
    drawLine(Color.White.copy(alpha = 0.95f * alpha), a, head, 2.6f * u, cap = StrokeCap.Round)
    // бегущая волна вокруг луча
    val n = 28
    var prev1 = a
    var prev2 = a
    for (k in 1..n) {
        val f = k / n.toFloat()
        val p = gpsLerp(a, head, f)
        val env = sin(PI.toFloat() * f)
        val o = 11f * u * env * sin(f * 22f - clock * 16f)
        val q1 = Offset(p.x + nx * o, p.y + ny * o)
        val q2 = Offset(p.x - nx * o, p.y - ny * o)
        drawLine(GPS_PINK.copy(alpha = 0.85f * alpha), prev1, q1, 1.8f * u)
        drawLine(GPS_VIOLET.copy(alpha = 0.7f * alpha), prev2, q2, 1.5f * u)
        prev1 = q1
        prev2 = q2
    }
    // кольца-импульсы, летящие вдоль луча к цели
    val ang = atan2(dy, dx) / GPS_DEG
    for (j in 0..4) {
        val ph = (clock * 1.7f + j / 5f) % 1f
        val p = gpsLerp(a, head, ph)
        val rr = (4f + 9f * ph) * u
        rotate(ang, pivot = p) {
            drawOval(
                Color.White.copy(alpha = (1f - ph) * 0.9f * alpha),
                topLeft = Offset(p.x - rr * 0.35f, p.y - rr),
                size = Size(rr * 0.7f, rr * 2f),
                style = Stroke(1.6f * u)
            )
        }
    }
    drawCircle(Color.White.copy(alpha = 0.95f * alpha), 5f * u, head)
    drawCircle(GPS_CYAN.copy(alpha = 0.5f * alpha), 12f * u, head)
}

private fun DrawScope.drawFlare(p: Offset, size: Float, col: Color, alpha: Float) {
    if (alpha < 0.01f) return
    val u = 1.dp.toPx()
    drawLine(col.copy(alpha = alpha), Offset(p.x - size, p.y), Offset(p.x + size, p.y), 1.4f * u)
    drawLine(col.copy(alpha = alpha), Offset(p.x, p.y - size), Offset(p.x, p.y + size), 1.4f * u)
    drawLine(col.copy(alpha = alpha * 0.5f), Offset(p.x - size * 0.6f, p.y - size * 0.6f), Offset(p.x + size * 0.6f, p.y + size * 0.6f), 1f * u)
    drawLine(col.copy(alpha = alpha * 0.5f), Offset(p.x - size * 0.6f, p.y + size * 0.6f), Offset(p.x + size * 0.6f, p.y - size * 0.6f), 1f * u)
    drawCircle(Color.White.copy(alpha = alpha), 2.2f * u, p)
}

/**
 * Круг сигнала на поверхности Земли: все точки на угловом расстоянии [rho] от точки под спутником [s]
 * (единичный вектор в системе экрана: x вправо, y вниз, z к зрителю). Рисуется только видимая половина,
 * по кольцу бежит яркая искра.
 */
private fun DrawScope.drawGpsCap(
    c: Offset, r: Float, s: GpsV3, rho: Float, col: Color, alpha: Float, clock: Float
) {
    if (alpha < 0.01f || rho < 0.01f) return
    val u = 1.dp.toPx()
    val twoPi = 2f * PI.toFloat()
    // базис e1, e2 в плоскости, перпендикулярной направлению на спутник
    val nearPole = abs(s.z) >= 0.9f
    val hx = if (nearPole) 1f else 0f
    val hz = if (nearPole) 0f else 1f
    var e1x = -hz * s.y
    var e1y = hz * s.x - hx * s.z
    var e1z = hx * s.y
    val l1 = max(sqrt(e1x * e1x + e1y * e1y + e1z * e1z), 0.0001f)
    e1x /= l1
    e1y /= l1
    e1z /= l1
    val e2x = s.y * e1z - s.z * e1y
    val e2y = s.z * e1x - s.x * e1z
    val e2z = s.x * e1y - s.y * e1x
    val cr = cos(rho)
    val sr = sin(rho)
    val n = 72
    var prev = Offset.Zero
    var prevOk = false
    for (j in 0..n) {
        val ph = twoPi * j / n
        val cp = cos(ph)
        val sn = sin(ph)
        val px = cr * s.x + sr * (cp * e1x + sn * e2x)
        val py = cr * s.y + sr * (cp * e1y + sn * e2y)
        val pz = cr * s.z + sr * (cp * e1z + sn * e2z)
        val ok = pz > 0.02f
        val o = Offset(c.x + px * r, c.y + py * r)
        if (ok && prevOk) {
            drawLine(col.copy(alpha = 0.22f * alpha), prev, o, 7f * u, cap = StrokeCap.Round)
            drawLine(col.copy(alpha = 0.95f * alpha), prev, o, 1.8f * u)
        }
        prev = o
        prevOk = ok
    }
    // бегущая по кольцу искра
    val sa = clock * 1.6f
    val cp = cos(sa)
    val sn = sin(sa)
    val qx = cr * s.x + sr * (cp * e1x + sn * e2x)
    val qy = cr * s.y + sr * (cp * e1y + sn * e2y)
    val qz = cr * s.z + sr * (cp * e1z + sn * e2z)
    if (qz > 0.05f) {
        val o = Offset(c.x + qx * r, c.y + qy * r)
        drawCircle(col.copy(alpha = 0.35f * alpha), 6f * u, o)
        drawCircle(Color.White.copy(alpha = 0.95f * alpha), 2.4f * u, o)
    }
}

// ---------------------------------------------------------------- вся сцена

private fun DrawScope.drawSpace(
    orbit: Float,
    spinDeg: Float,
    tw: Float,
    clock: Float,
    t: Float,
    mode: Int,
    sigOn: Float,
    glowOn: Float,
    shift: Float,
    lockT: Float,
    zoomT: Float,
    zoomAlpha: Float,
    user: Pair<Float, Float>?,
    flagPos: Pair<Float, Float>?,
    countryIso: String?,
    markerT: Float,
    flag: String?,
    flagScale: Float,
    flagPaint: android.graphics.Paint,
    stars: List<FloatArray>,
    geo: GpsGeoData?
) {
    val u = 1.dp.toPx()
    val w = size.width
    val h = size.height
    val twoPi = 2f * PI.toFloat()

    // туманности и звёзды
    val n1 = Offset(w * 0.18f, h * 0.22f)
    drawCircle(
        Brush.radialGradient(listOf(Color(0x3A5B2AA8), Color.Transparent), center = n1, radius = w * 0.75f),
        radius = w * 0.75f, center = n1
    )
    val n2 = Offset(w * 0.86f, h * 0.74f)
    drawCircle(
        Brush.radialGradient(listOf(Color(0x2E0E8FA0), Color.Transparent), center = n2, radius = w * 0.8f),
        radius = w * 0.8f, center = n2
    )
    for (s in stars) {
        val k = if (s[4] < 0.5f) 1f else 2f
        val tt = 0.5f + 0.5f * sin(twoPi * (tw * k + s[3]))
        val a = (0.25f + 0.75f * tt).coerceIn(0f, 1f)
        val col = when {
            s[3] < 0.2f -> Color(0xFFBFE8FF)
            s[3] > 0.85f -> Color(0xFFFFE9B8)
            else -> Color.White
        }
        drawCircle(col.copy(alpha = a), s[2] * 0.7f * u, Offset(s[0] * w, s[1] * h))
    }
    // геометрия Земли: базовая (вся планета) и приближенная
    val r0 = min(w * 0.28f, h * 0.27f) * (1f - 0.20f * shift)
    val c0 = Offset(w / 2f, h * (0.46f - 0.20f * shift))
    val bigK = (0.42f * min(w, h * 0.85f) / (r0 * max(zoomAlpha, 0.012f))).coerceIn(1.6f, 26f)
    val zoomScale = exp(ln(bigK) * zoomT)
    val r = r0 * zoomScale

    val tgtLon = flagPos?.first ?: user?.first
    val tgtLat = flagPos?.second ?: user?.second
    val target = if (tgtLon != null) -tgtLon else spinDeg
    val diff = fm360(target - spinDeg + 180f) - 180f
    // в шоу (mode 2) Земля сама поворачивается точкой пользователя к нам, чтобы лазер попал именно в неё
    val showLock = if (mode == 2 && t >= 0f && t <= GPS_SHOW_S + 0.3f) gpsSmooth((t - 1.5f) / 4.5f) else 0f
    val lockEff = max(lockT, showLock)
    val rot = spinDeg + diff * lockEff
    val tilt = (tgtLat ?: 0f) * lockEff
    val earth = GpsEarth(c0, r, rot, tilt)

    // спутники (в системе координат базовой Земли)
    val showT = if (mode == 2) t else -1f
    val sats = List(GPS_SAT_N) { gpsSatAt(it, orbit, showT) }
    val satK = 1f - gpsSmooth(zoomT * 3f)
    val alive = sats.withIndex().filter { (i, s) -> (i == 0 || s.wgt > 0.004f) }
    // мягкое «ограничение» траекторий: спутники всегда остаются внутри экрана и не уходят за край
    val limX = ((w / 2f) / r0 - 0.55f).coerceAtLeast(0.9f)
    val limY = (min(c0.y, h - c0.y) / r0 - 0.55f).coerceAtLeast(0.9f)
    fun soft(v: Float, lim: Float): Float {
        val a = abs(v)
        val k = lim * 0.6f
        if (a <= k) return v
        val m = k + (lim - k) * tanh((a - k) / (lim - k))
        return if (v < 0f) -m else m
    }
    fun screen(v: GpsV3): Offset = Offset(c0.x + soft(v.x, limX) * r0, c0.y + soft(v.y, limY) * r0)
    val sat0 = sats[0]

    drawGpsEarth(earth, clock * 3f, glowOn, geo, zoomScale, if (zoomT > 0.02f) countryIso else null, gpsSmooth(zoomT * 2f), tw)

    // орбитальное кольцо главного спутника
    if (satK > 0.05f) {
        fun ringLine(pointAt: (Float) -> GpsV3, col: Color, alpha: Float) {
            if (alpha < 0.01f) return
            val n = 72
            var prev: Offset? = null
            var prevVis = false
            for (j in 0..n) {
                val v = pointAt(j.toFloat() / n)
                val vis = !(v.z < 0f && v.x * v.x + v.y * v.y < 1f)
                val p = screen(v)
                if (prev != null && vis && prevVis) {
                    drawLine(col.copy(alpha = alpha * 0.28f), prev, p, 4f * u)
                    drawLine(col.copy(alpha = alpha), prev, p, 1.1f * u)
                }
                prev = p
                prevVis = vis
            }
        }
        ringLine({ gpsOrbitPos(it) }, GPS_CYAN, 0.16f * (1f - sat0.wgt) * satK)
    }

    // вихревые шлейфы спутников в шоу: прямая светящаяся нить и две закрученные спиралью пряди
    if (mode == 2 && satK > 0.05f && t > 0f && t < GPS_SHOW_S + 0.4f) {
        // шлейфы тянутся за прилетающими и улетающими помощниками (у главного спутника шлейфа нет)
        for ((i, s) in alive) {
            if (i == 0) continue
            val wt = s.wgt
            if (wt < 0.03f) continue
            val col = GPS_SAT_COLORS[i]
            val col2 = GPS_SAT_COLORS[(i + 2) % GPS_SAT_N]
            val n = 24
            val pts = ArrayList<Offset>(n + 1)
            val oks = BooleanArray(n + 1)
            pts.add(screen(s.v))
            oks[0] = s.vis
            for (k in 1..n) {
                val q = gpsSatRaw(i, orbit, t - k * 0.05f)
                pts.add(screen(q.v))
                oks[k] = q.vis
            }
            var h1 = pts[0]
            var h2 = pts[0]
            for (k in 1..n) {
                val a0 = pts[k - 1]
                val b0 = pts[k]
                val f = 1f - k / (n + 1f)
                if (!(oks[k] && oks[k - 1])) {
                    h1 = b0
                    h2 = b0
                    continue
                }
                val dx = b0.x - a0.x
                val dy = b0.y - a0.y
                val l = max(hypot(dx, dy), 0.001f)
                val nx = -dy / l
                val ny = dx / l
                // прямая нить
                drawLine(col.copy(alpha = 0.22f * f * wt), a0, b0, 6f * u * f * satK)
                drawLine(Color.White.copy(alpha = 0.55f * f * wt), a0, b0, 1.6f * u * f * satK)
                // спираль: амплитуда растёт от спутника и гаснет к хвосту
                val amp = 11f * u * sin(PI.toFloat() * k / (n + 1f)) * satK * (0.6f + 0.4f * wt)
                val o = amp * sin(k * 0.80f - clock * 9f + i * 1.7f)
                val q1 = Offset(b0.x + nx * o, b0.y + ny * o)
                val q2 = Offset(b0.x - nx * o, b0.y - ny * o)
                if (k > 1) {
                    drawLine(col.copy(alpha = 0.85f * f * wt), h1, q1, 2.0f * u * f * satK)
                    drawLine(col2.copy(alpha = 0.75f * f * wt), h2, q2, 1.6f * u * f * satK)
                }
                h1 = q1
                h2 = q2
            }
        }
    }

    // сигналы
    if (sigOn > 0.01f && satK > 0.05f) {
        val sg = sigOn * satK
        if (mode == 1) {
            if (sat0.vis) {
                val sp = screen(sat0.v)
                val satSz = r0 * GPS_SAT_SZ * sat0.sc
                val g = gpsGroundInfo(c0, r0, sat0.v)
                val ramp = gpsSmooth(t / 0.9f) * sg
                val lockK = gpsSmooth((t - 4.2f) / 2f)
                val col = colorLerp(GPS_CYAN, GPS_GREEN, lockK)
                drawWaveRings(sp, clock, satSz * 0.9f, satSz * 4.8f, col, 3, 0.65f * ramp, 1.4f)
                drawWaveRings(sp, clock + 0.7f, satSz * 0.9f, satSz * 3.2f, GPS_GOLD, 2, 0.35f * ramp * lockK, 1.1f)
                drawVortex(sp, satSz * 0.9f, satSz * 3.6f, clock, col, GPS_GOLD, 3, 1f, 0.80f * ramp)
                drawVortex(sp, satSz * 1.2f, satSz * 2.6f, clock + 3f, Color.White, col, 2, -1f, 0.45f * ramp)
                if (g.front) {
                    drawCone(sp, g.p, (22f + 10f * lockK) * u, col, 0.42f * ramp)
                    drawHelixBeam(sp, g.p, clock, (6f + 3f * lockK) * u, col, GPS_GOLD, ramp)
                    for (k in 0..2) {
                        val ph = (t * 0.5f + k / 3f) % 1f
                        if (ph < 0.5f) drawPacket(gpsLerp(g.p, sp, ph * 2f), g.p, GPS_CYAN, ramp)
                        else drawPacket(gpsLerp(sp, g.p, (ph - 0.5f) * 2f), sp, GPS_GREEN, ramp)
                    }
                    drawGroundRipple(g, clock, col, ramp)
                    drawGroundVortex(g, clock, col, ramp)
                }
                drawFlare(sp + Offset(0f, -satSz * 1.4f), satSz * (1.4f + 0.5f * sin(clock * 6f)), Color.White, 0.35f * ramp)
            }
        } else if (mode == 2) {
            val pos = sats.map { screen(it.v) }
            val sat0P = pos[0]
            val sz0 = r0 * GPS_SAT_SZ * sat0.sc

            // ---- 0–3.6 с: ЗОВ. Главный спутник обращается волной и посылает её в космос
            val callK = gpsSmooth(t / 0.4f) * (1f - gpsSmooth((t - 3.0f) / 0.7f)) * sg
            if (callK > 0.01f && sat0.vis) {
                for (q in 0..3) {
                    val ph = (t - 0.35f - 0.60f * q) / 2.1f
                    if (ph in 0f..1f) {
                        val rr = sz0 * 0.8f + ph * r0 * 3.4f
                        val a = (1f - ph) * (1f - ph) * callK
                        drawCircle(GPS_CYAN.copy(alpha = 0.22f * a), rr, sat0P, style = Stroke(8f * u * (1f - ph) + 1.5f * u))
                        drawCircle(Color.White.copy(alpha = 0.85f * a), rr, sat0P, style = Stroke(1.5f * u * (1f - ph) + 0.6f * u))
                    }
                }
                drawWaveRings(sat0P, clock, sz0 * 0.9f, sz0 * 4.2f, GPS_CYAN, 3, 0.7f * callK, 1.2f)
                drawVortex(sat0P, sz0 * 0.9f, sz0 * 3.8f, clock, GPS_CYAN, GPS_VIOLET, 3, 1f, 0.8f * callK)
                drawFlare(sat0P, sz0 * (1.7f + 0.5f * sin(clock * 7f)), Color.White, 0.45f * callK)
            }

            // ---- 3–7 с: помощники прилетают на зов; вспышка у края экрана и тонкая нить связи с главным
            for (k in 0 until GPS_HELPERS) {
                val col = GPS_SAT_COLORS[k + 1]
                val q = pos[k + 1]
                val fa = (t - gpsArriveT(k)) / 0.9f
                if (fa in 0f..1f) {
                    val fb = 1f - fa
                    drawCircle(col.copy(alpha = 0.8f * fb), r0 * (0.10f + 0.45f * fa), q, style = Stroke(2.4f * u * fb + 0.6f * u))
                    drawCircle(Color.White.copy(alpha = 0.6f * fb * fb), r0 * 0.22f * (1f - 0.5f * fa), q)
                }
                val linkA = gpsSmooth((t - gpsArriveT(k)) / 0.4f) * (1f - gpsSmooth((t - gpsSpreadT(k)) / 0.6f)) * sg
                if (linkA > 0.01f && sat0.vis && sats[k + 1].vis && sats[k + 1].wgt > 0.3f) {
                    drawLine(col.copy(alpha = 0.24f * linkA), q, sat0P, 1.1f * u)
                    drawPacket(gpsLerp(q, sat0P, (t * 0.7f + k * 0.25f) % 1f), q, col, linkA)
                }
            }

            // ---- спутники над поверхностью: от каждого световой конус к точке на Земле под ним
            val gW = gpsSmooth((t - 9.4f) / 0.8f) * (1f - gpsSmooth((t - 20.6f) / 0.8f)) * sg
            if (gW > 0.01f) {
                for (k in 0 until GPS_HELPERS) {
                    val s = sats[k + 1]
                    if (s.wgt < 0.5f || !s.vis) continue
                    val col = GPS_SAT_COLORS[k + 1]
                    val g = gpsGroundInfo(c0, r0, gpsStationUnit(k))
                    drawCone(pos[k + 1], g.p, 15f * u, col, 0.28f * gW)
                    drawPacket(gpsLerp(g.p, pos[k + 1], (t * 0.6f + k / 4f) % 1f), g.p, col, gW)
                    drawGroundRipple(g, clock + k * 0.3f, col, gW)
                }
            }

            // ---- 9.6–17 с: на поверхности растут светящиеся круги. Радиус каждого в конце равен
            // расстоянию от его спутника до вас, поэтому все четыре проходят через вашу точку.
            // Сначала круги чуть «завышены» (ошибка часов приёмника), к 17 с поправка уходит и круги сходятся в точку.
            val capA = gpsSmooth((t - 9.3f) / 0.5f) * (1f - gpsSmooth((t - 19.0f) / 1.6f)) * sg
            if (capA > 0.01f) {
                val bias = 0.16f * (1f - gpsSmooth((t - 14.6f) / 2.4f))
                for (k in 0 until GPS_HELPERS) {
                    val x = ((t - gpsCapStart(k)) / (gpsCapEnd(k) - gpsCapStart(k))).coerceIn(0f, 1f)
                    val pk = 1f - (1f - x) * (1f - x)
                    if (pk < 0.003f) continue
                    val rho = (GPS_ST_D[k] * GPS_DEG + bias) * pk
                    drawGpsCap(earth.c, earth.r, gpsStationUnit(k), rho, GPS_SAT_COLORS[k + 1], capA, clock + k)
                }
            }

            // ---- точка пересечения: светится, прицел сходится на ней и вспыхивает
            val tgtGeo = flagPos ?: user
            val tgtP = tgtGeo?.let { earth.proj(it.first, it.second) }
            val tp = tgtP?.o ?: c0
            val uA = gpsSmooth((t - 16.6f) / 0.7f) * (1f - gpsSmooth((t - 21.6f) / 1.0f)) * sg
            if (uA > 0.01f) {
                val ur = r0 * (0.14f + 0.03f * sin(clock * 8f))
                drawCircle(
                    Brush.radialGradient(
                        listOf(Color.White.copy(alpha = 0.95f * uA), GPS_GOLD.copy(alpha = 0.55f * uA), Color.Transparent),
                        center = tp,
                        radius = ur
                    ),
                    radius = ur,
                    center = tp
                )
            }
            val rtT = (t - 17.0f) / 1.6f
            if (rtT in 0f..1f && tgtP != null) {
                val ra = sin(PI.toFloat() * rtT) * sg
                val rr = r0 * (0.55f * (1f - gpsSmooth(rtT)) + 0.10f)
                drawCircle(GPS_GOLD.copy(alpha = 0.9f * ra), rr, tp, style = Stroke(1.6f * u))
                for (q in 0 until 4) {
                    val a = twoPi * q / 4f + rtT * 3f
                    drawLine(
                        GPS_GOLD.copy(alpha = 0.9f * ra),
                        Offset(tp.x + cos(a) * rr * 0.7f, tp.y + sin(a) * rr * 0.7f),
                        Offset(tp.x + cos(a) * rr * 1.3f, tp.y + sin(a) * rr * 1.3f),
                        1.8f * u
                    )
                }
                val fl = 1f - gpsSmooth(rtT / 0.25f)
                if (fl > 0.01f) {
                    drawFlare(tp, r0 * (0.12f + 0.30f * (1f - fl)), Color.White, 0.9f * fl * sg)
                }
            }

            // ---- 17.3–18.3 с: главный спутник заряжает излучатель, 18.3–19.1 с лазер до вашей точки
            val dlx = tp.x - sat0P.x
            val dly = tp.y - sat0P.y
            val dll = max(hypot(dlx, dly), 1f)
            val emit = Offset(sat0P.x + dlx / dll * sz0, sat0P.y + dly / dll * sz0)
            val chg = gpsSmooth((t - 17.3f) / 1.0f) * (1f - gpsSmooth((t - 19.4f) / 0.5f)) * sg
            if (chg > 0.01f && sat0.vis) {
                val bigSz = sz0 * 1.2f
                for (k in 0..2) {
                    val ph = (clock * 1.1f + k / 3f) % 1f
                    val rr = bigSz * (1.7f * (1f - ph) + 0.12f)
                    drawCircle(GPS_CYAN.copy(alpha = chg * ph * 0.9f), rr, emit, style = Stroke(1.8f * u))
                }
                val gr = bigSz * (0.25f + 0.55f * chg)
                drawCircle(
                    Brush.radialGradient(
                        listOf(Color.White.copy(alpha = 0.95f * chg), GPS_CYAN.copy(alpha = 0.6f * chg), Color.Transparent),
                        center = emit,
                        radius = gr
                    ),
                    radius = gr,
                    center = emit
                )
            }
            val prog = gpsSmooth((t - 18.3f) / 0.8f)
            val beamA = gpsSmooth((t - 18.25f) / 0.15f) * (1f - gpsSmooth((t - 20.4f) / 0.7f)) * sg
            if (beamA > 0.01f && sat0.vis) drawLaser(emit, tp, prog, clock, beamA)

            // ---- попадание: рябь на поверхности, вспышка, ударная волна, затем вырастает флаг
            val ia = gpsSmooth((t - GPS_HIT_T) / 0.25f) * (1f - gpsSmooth((t - 21.5f) / 1.2f)) * sg
            if (ia > 0.01f) {
                val gi = GroundInfo(tp, atan2(tp.y - c0.y, tp.x - c0.x) / GPS_DEG, (tgtP?.z ?: 1f).coerceIn(0f, 1f), true)
                drawGroundRipple(gi, clock, GPS_CYAN, ia)
                drawGroundRipple(gi, clock + 0.5f, Color.White, ia * 0.7f)
                drawFlare(tp, r0 * (0.20f + 0.08f * sin(clock * 9f)), Color.White, 0.8f * ia)
                val sw = ((t - GPS_HIT_T) / 1.6f).coerceIn(0f, 1f)
                drawCircle(GPS_CYAN.copy(alpha = (1f - sw) * 0.8f * ia), r0 * 0.8f * sw, tp, style = Stroke(2.4f * u * (1f - sw) + 0.7f * u))
            }

            // ---- финал: помощники улетели, по планете проходит мягкая ударная волна
            val ft = (t - 22.8f) / 2.0f
            if (ft in 0f..1f && sigOn > 0.05f) {
                val fl = sin(PI.toFloat() * ft)
                drawCircle(GPS_CYAN.copy(alpha = 0.5f * (1f - ft)), r0 * (0.95f + 0.7f * ft), c0, style = Stroke(2.4f * u * (1f - ft) + 0.8f * u))
                drawVortex(c0, r0 * 0.95f, r0 * 1.5f, clock * 1.6f, GPS_VIOLET, GPS_PINK, 4, 1f, 0.6f * fl)
            }
        }
    }

    // точка пользователя и флаг на столице
    val mT = if (mode == 2 && t >= 0f) max(markerT, gpsSmooth((t - 19.45f) / 0.45f)) else markerT
    drawGpsMarkers(earth, if (flagPos == user) null else user, flagPos, mT, tw, flag, flagScale, flagPaint, zoomT)

    // спутники поверх: сначала дальние, затем ближние
    if (satK > 0.05f) {
        for ((i, s) in alive.sortedBy { it.value.v.z }) {
            val hidden = !s.vis && s.v.z < 0f
            val szS = r0 * GPS_SAT_SZ * s.sc * satK * (if (hidden) 0.85f else 1f)
            if (hidden) {
                // за Землёй спутник не исчезает: он просвечивает приглушённо
                val layerPaint = androidx.compose.ui.graphics.Paint().apply { alpha = 0.42f }
                drawContext.canvas.saveLayer(Rect(0f, 0f, size.width, size.height), layerPaint)
                drawGpsSatellite(screen(s.v), szS, s.roll * 0.3f, glowOn, tw + i * 0.31f, GPS_SAT_COLORS[i])
                drawContext.canvas.restore()
            } else {
                drawGpsSatellite(screen(s.v), szS, s.roll * 0.3f, glowOn, tw + i * 0.31f, GPS_SAT_COLORS[i])
            }
        }
    }
}

// ---------------------------------------------------------------- вспомогательные типы и математика

private class GP(val o: Offset, val vis: Boolean, val z: Float)

private class GpsV3(val x: Float, val y: Float, val z: Float)

/** Состояние одного спутника: положение (в радиусах Земли), масштаб, крен, вес «шоу», прогресс взлёта. */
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

/**
 * Земля: центр, радиус, угол вращения вокруг оси и наклон (tilt — широта точки, которую нужно
 * вывести в центр экрана). Проекция ортографическая, невидимая сторона прижимается к лимбу.
 */
private class GpsEarth(val c: Offset, val r: Float, val rot: Float, val tilt: Float) {
    private val ct = cos(tilt * GPS_DEG)
    private val st = sin(tilt * GPS_DEG)

    /** Проецирует точку без выделения памяти: пишет экранные x, y в out и возвращает глубину z (>0 — видимая сторона). */
    fun projInto(lon: Float, lat: Float, rotDeg: Float, out: FloatArray): Float {
        val dl = (fm360(lon + rotDeg + 180f) - 180f) * GPS_DEG
        val la = lat * GPS_DEG
        val x = cos(la) * sin(dl)
        val y0 = -sin(la)
        val z0 = cos(la) * cos(dl)
        val y = y0 * ct + z0 * st
        val z = -y0 * st + z0 * ct
        var px = x
        var py = y
        if (z <= 0f) {
            val n = sqrt(px * px + py * py)
            if (n > 0.001f) {
                px /= n
                py /= n
            } else {
                px = 1f
                py = 0f
            }
        }
        out[0] = c.x + px * r
        out[1] = c.y + py * r
        return z
    }

    fun proj(lon: Float, lat: Float, rotDeg: Float = rot): GP {
        val out = FloatArray(2)
        val z = projInto(lon, lat, rotDeg, out)
        return GP(Offset(out[0], out[1]), z > 0f, z)
    }
}

// ---------------------------------------------------------------- география (лёд, облака, огни городов)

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

/** Цвета биомов по широте: тундра, леса, пустыни, саванна, экваториальные леса. */
private val GpsBiomes: List<Pair<Float, Color>> = listOf(
    90f to Color(0xFFEFF5F8),
    81f to Color(0xFFC9D6CC),
    66.6f to Color(0xFF4C8A44),
    46.8f to Color(0xFF5E9A45),
    36f to Color(0xFFC5A765),
    23.4f to Color(0xFF6FA043),
    0f to Color(0xFF2F7A34),
    -23.4f to Color(0xFF6FA043),
    -36f to Color(0xFFC9AA68),
    -54f to Color(0xFF58923F),
    -75.6f to Color(0xFFC9D6CC),
    -90f to Color(0xFFEFF5F8)
)

private fun gpsBiomeAt(lat: Float): Color {
    for (k in 0 until GpsBiomes.size - 1) {
        val a = GpsBiomes[k]
        val b = GpsBiomes[k + 1]
        if (lat <= a.first && lat >= b.first) {
            val f = if (a.first == b.first) 0f else (a.first - lat) / (a.first - b.first)
            return colorLerp(a.second, b.second, f)
        }
    }
    return if (lat > 0f) GpsBiomes.first().second else GpsBiomes.last().second
}

private fun DrawScope.drawGpsEarth(
    e: GpsEarth,
    cloudRot: Float,
    glow: Float,
    geo: GpsGeoData?,
    zoomScale: Float,
    hiIso: String?,
    hiT: Float,
    tw: Float
) {
    val u = 1.dp.toPx()
    val c = e.c
    val r = e.r
    val sky = Color(0xFF6EC8FF)
    val zoomT = ((zoomScale - 1f) / 3f).coerceIn(0f, 1f)
    val far = zoomScale > 4f

    // атмосфера снаружи (при сильном приближении за кадром)
    if (zoomScale < 3f) {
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
    }

    // океан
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

    val out = FloatArray(2)

    fun ringPath(pts: FloatArray): Path? {
        var any = false
        val p = Path()
        var i = 0
        while (i < pts.size) {
            val z = e.projInto(pts[i], pts[i + 1], e.rot, out)
            if (z > 0f) any = true
            if (i == 0) p.moveTo(out[0], out[1]) else p.lineTo(out[0], out[1])
            i += 2
        }
        if (!any) return null
        p.close()
        return p
    }

    fun pairPath(pts: List<Pair<Float, Float>>): Path? {
        var any = false
        val p = Path()
        for ((i, pt) in pts.withIndex()) {
            val z = e.projInto(pt.first, pt.second, e.rot, out)
            if (z > 0f) any = true
            if (i == 0) p.moveTo(out[0], out[1]) else p.lineTo(out[0], out[1])
        }
        if (!any) return null
        p.close()
        return p
    }

    // биомы по широте с учётом наклона Земли
    val tl = e.tilt
    val topLat = min(90f, 90f + tl)
    val botLat = max(-90f, tl - 90f)
    fun yAt(lat: Float): Float = c.y - r * sin((lat - tl) * GPS_DEG)
    val stops = ArrayList<Pair<Float, Color>>()
    val y0 = yAt(topLat)
    val y1 = yAt(botLat)
    stops.add(0f to gpsBiomeAt(topLat))
    for ((lat, col) in GpsBiomes) {
        if (lat < topLat - 0.5f && lat > botLat + 0.5f) {
            val f = (yAt(lat) - y0) / (y1 - y0)
            if (f > stops.last().first + 0.002f && f < 0.998f) stops.add(f to col)
        }
    }
    stops.add(1f to gpsBiomeAt(botLat))
    val landBrush: Brush = if (abs(y1 - y0) > 1f && stops.size >= 2) {
        Brush.verticalGradient(*stops.toTypedArray(), startY = y0, endY = y1)
    } else {
        Brush.verticalGradient(listOf(Color(0xFF4C8A44), Color(0xFF4C8A44)))
    }

    val clip = Path().apply { addOval(Rect(c, r)) }
    clipPath(clip) {
        // арктический лёд — только на общем плане
        if (zoomScale < 2f) {
            for (poly in GpsIceDense) {
                val p = pairPath(poly) ?: continue
                drawPath(p, Color(0xFFEAF4FA).copy(alpha = 0.96f))
            }
        }

        // страны: на общем плане грубые контуры, при приближении точные границы
        if (geo != null) {
            val useFine = zoomScale > 2.2f
            val set = if (useFine) geo.fine else geo.coarse
            val vLon = (fm360(-e.rot + 180f) - 180f) * GPS_DEG
            val vLat = e.tilt * GPS_DEG
            val reach = hypot(size.width / 2f, max(c.y, size.height - c.y))
            val dr = reach / r
            val viewHalf = if (dr >= 0.98f) 1.75f else (asin(dr) + 0.12f)
            val sv = sin(vLat)
            val cv = cos(vLat)
            val borderCol = colorLerp(Color(0xFF1F4A2A).copy(alpha = 0.55f), Color(0xFFFFF3C4).copy(alpha = 0.85f), zoomT)
            val borderW = (0.7f + 1.1f * zoomT) * u
            for (cty in set.countries) {
                for (poly in cty.polys) {
                    val cosD = sv * sin(poly.cLat) + cv * cos(poly.cLat) * cos(vLon - poly.cLon)
                    val d = acos(cosD.coerceIn(-1f, 1f))
                    if (d - poly.radius > viewHalf) continue
                    val p = ringPath(poly.pts) ?: continue
                    if (!useFine) drawPath(p, Color(0xFF5CE0E8).copy(alpha = 0.18f), style = Stroke(5f * u))
                    drawPath(p, landBrush)
                    drawPath(p, borderCol, style = Stroke(borderW))
                }
            }

            // подсветка страны, где стоит флаг
            if (hiIso != null && hiT > 0.01f) {
                val target = geo.fine.byIso[hiIso]
                if (target != null) {
                    val pulse = 0.85f + 0.15f * sin(tw * 4f * PI.toFloat())
                    for (poly in target.polys) {
                        val p = ringPath(poly.pts) ?: continue
                        drawPath(p, GPS_GREEN.copy(alpha = 0.20f * hiT * pulse))
                        drawPath(p, GPS_GREEN.copy(alpha = 0.30f * hiT), style = Stroke(5f * u))
                        drawPath(p, Color.White.copy(alpha = 0.90f * hiT), style = Stroke(1.4f * u))
                    }
                }
            }
        }

        // облака: дрейфуют чуть быстрее поверхности
        if (!far) {
            for (cl in GpsClouds) {
                val g = e.proj(cl[0], cl[1], e.rot + cloudRot)
                if (!g.vis || g.z < 0.05f) continue
                val rad = cl[2] * r * (0.55f + 0.55f * g.z)
                val a = cl[3] * (0.30f + 0.70f * g.z) * (1f - 0.7f * zoomT)
                drawCircle(
                    Brush.radialGradient(listOf(Color.White.copy(alpha = a), Color.Transparent), center = g.o, radius = rad),
                    radius = rad,
                    center = g.o
                )
            }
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
        if (!far) {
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
        }

        // блик океана
        drawCircle(
            Brush.radialGradient(
                listOf(Color.White.copy(alpha = 0.20f * (1f - zoomT)), Color.Transparent),
                center = c + Offset(-0.36f * r, -0.40f * r),
                radius = r * 0.42f
            ),
            radius = r,
            center = c
        )
        // атмосфера на краю диска (эффект Френеля)
        if (zoomScale < 3f) {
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
    }
    if (zoomScale < 3f) {
        drawArc(
            Color(0xFFD6F0FF).copy(alpha = 0.55f), 195f, 70f, false,
            Offset(c.x - r, c.y - r), Size(2f * r, 2f * r),
            style = Stroke(1.6f * u, cap = StrokeCap.Round)
        )
    }
}

/** Точка пользователя и флаг страны на её столице. */
private fun DrawScope.drawGpsMarkers(
    e: GpsEarth,
    user: Pair<Float, Float>?,
    flagPos: Pair<Float, Float>?,
    markerT: Float,
    tw: Float,
    flag: String?,
    flagScale: Float,
    flagPaint: android.graphics.Paint,
    zoomT: Float
) {
    if (markerT <= 0.01f) return
    val u = 1.dp.toPx()
    val deg = PI.toFloat() / 180f
    val green = GPS_GREEN
    val c = e.c
    val m = markerT
    val ms = 1f + 0.9f * zoomT

    fun ripple(p: Offset, ang: Float, zf: Float, scale: Float, col: Color) {
        for (k in 0..1) {
            val t = (tw + k * 0.5f) % 1f
            val rr = (5f + 22f * t) * u * m * scale
            rotate(ang, pivot = p) {
                drawOval(
                    col.copy(alpha = (0.8f * (1f - t) * m).coerceIn(0f, 1f)),
                    topLeft = Offset(p.x - rr * zf, p.y - rr),
                    size = Size(rr * 2f * zf, rr * 2f),
                    style = Stroke(1.6f * u)
                )
            }
        }
    }

    // точка, где пользователь на самом деле
    if (user != null) {
        val g = e.proj(user.first, user.second)
        if (g.vis && g.z > 0.03f) {
            val p = g.o
            val ang = atan2(p.y - c.y, p.x - c.x) / deg
            val zf = 0.25f + 0.75f * g.z
            val sc = 0.7f * ms
            drawCircle(
                Brush.radialGradient(listOf(GPS_CYAN.copy(alpha = 0.8f * m), Color.Transparent), center = p, radius = 22f * u * m * sc),
                radius = 22f * u * m * sc,
                center = p
            )
            ripple(p, ang, zf, sc, GPS_CYAN)
            drawCircle(Color.White.copy(alpha = m.coerceIn(0f, 1f)), radius = 3.2f * u * m * sc, center = p)
            drawCircle(GPS_CYAN, radius = 1.9f * u * m * sc, center = p)
        }
    }

    // флаг на столице
    if (flagPos != null) {
        val g = e.proj(flagPos.first, flagPos.second)
        if (!(g.vis && g.z > 0.03f)) return
        val p = g.o
        val ang = atan2(p.y - c.y, p.x - c.x) / deg
        val zf = 0.25f + 0.75f * g.z
        drawCircle(
            Brush.radialGradient(listOf(green.copy(alpha = 0.9f * m), Color.Transparent), center = p, radius = 26f * u * m * ms),
            radius = 26f * u * m * ms,
            center = p
        )
        ripple(p, ang, zf, ms, green)
        drawCircle(Color.White.copy(alpha = m.coerceIn(0f, 1f)), radius = 3.6f * u * m, center = p)
        drawCircle(green, radius = 2.2f * u * m, center = p)

        if (flag != null && flagScale > 0.01f) {
            val fs = m * flagScale
            val top = Offset(p.x, p.y - 58f * u * fs)
            val fc = Offset(top.x, top.y - 14f * u * fs)
            drawLine(
                Color.White.copy(alpha = (0.9f * fs).coerceIn(0f, 1f)), p, top,
                strokeWidth = 1.8f * u, cap = StrokeCap.Round
            )
            drawCircle(Color(0xCC02060F), radius = 24f * u * fs, center = fc)
            drawCircle(
                green.copy(alpha = (0.85f * fs).coerceIn(0f, 1f)),
                radius = 24f * u * fs, center = fc, style = Stroke(1.5f * u)
            )
            flagPaint.textSize = 32f * u * fs
            drawContext.canvas.nativeCanvas.drawText(flag, fc.x, fc.y + 11.5f * u * fs, flagPaint)
        }
    }
}
