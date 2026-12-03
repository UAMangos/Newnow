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

/** «Повторить сигнал на землю»: большая анимация ровно 15 секунд (длительность AudioEngine.playGpsExchange2()). */
private const val CHAOS_MS = 15000L

/** Окно с координатами висит ровно 8 секунд и затем плавно исчезает само. */
private const val PANEL_MS = 8000L

/** Сценарий экрана: стартовая кнопка → сигнал 7 с → поворот и зум к флагу → окно 8 с → кнопка повтора → шоу 15 с → ... */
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
    // 1 — первый обмен сигналами (7 с), 2 — большое шоу пяти спутников (15 с)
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
    // Режим 2: ровно 15 с (playGpsExchange2): взлёт четырёх спутников, танец, вихри, связь, возвращение.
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

/** Сколько спутников в большом шоу и их размер (доля радиуса Земли). */
private const val GPS_SAT_N = 5
private const val GPS_SAT_SZ = 0.22f

/**
 * Земля и спутники на Canvas.
 *  - стартовый экран: Земля вращается, вокруг неё спокойно летит ОДИН спутник;
 *  - linkMode 1 (7 с): спутник обменивается сигналами с поверхностью: конус света, спиральные лучи, волны;
 *  - linkMode 2 (15 с): с Земли взлетают ещё 4 спутника и ТАНЦУЮТ (вальс → «восьмёрки» → разгон по спирали),
 *    палец ведёт танец (спутники тянутся к нему светящимися лучами, за пальцем летят искры), затем пятёрка
 *    СТАЛКИВАЕТСЯ (вспышка, ударные волны, обломки, тряска экрана), из плазмы собирается один большой спутник,
 *    он целится в вашу точку, бьёт лазером, и на точке вырастает флаг страны;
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

    // интерактив шоу: палец ведёт танец спутников, за пальцем летят искры
    val showOn = rememberUpdatedState(linking && linkMode == 2)
    val touchRaw = remember { mutableStateOf<Offset?>(null) }
    val touchSm = remember { mutableStateOf(Offset.Zero) }
    val touchW = remember { mutableFloatStateOf(0f) }
    val sparks = remember { ArrayList<FloatArray>() }
    val dens = LocalContext.current.resources.displayMetrics.density

    val orbitSpeed by animateFloatAsState(
        if (linking && linkMode == 1) 0.20f else 1f / 15f, tween(700), label = "orbitSpeed"
    )
    val speedNow by rememberUpdatedState(orbitSpeed)
    val glowOn by animateFloatAsState(if (linking) 1f else 0f, tween(500), label = "glowOn")
    val sigOn by animateFloatAsState(if (linking) 1f else 0f, tween(600), label = "sigOn")

    LaunchedEffect(Unit) {
        var last = 0L
        var wasDown = false
        while (true) {
            withFrameNanos { t ->
                if (last != 0L) {
                    val dt = ((t - last) / 1_000_000_000f).coerceAtMost(0.1f)
                    // --- палец: плавное следование, вес влияния, искры
                    val tr = if (showOn.value) touchRaw.value else null
                    if (tr != null) {
                        if (!wasDown) {
                            touchSm.value = tr
                            // «тап»: взрыв разноцветных искр
                            for (q in 0 until 18) {
                                val a = Random.nextFloat() * 2f * PI.toFloat()
                                val sp = (120f + 260f * Random.nextFloat()) * dens
                                sparks.add(floatArrayOf(tr.x, tr.y, cos(a) * sp, sin(a) * sp, 1f, Random.nextInt(GPS_SAT_N).toFloat(), 2f + 2f * Random.nextFloat()))
                            }
                        } else {
                            val k = 1f - exp(-dt * 9f)
                            val cur = touchSm.value
                            touchSm.value = Offset(cur.x + (tr.x - cur.x) * k, cur.y + (tr.y - cur.y) * k)
                        }
                        // шлейф искр за пальцем
                        for (q in 0 until 2) {
                            val a = Random.nextFloat() * 2f * PI.toFloat()
                            val sp = (30f + 110f * Random.nextFloat()) * dens
                            sparks.add(floatArrayOf(tr.x, tr.y, cos(a) * sp, sin(a) * sp, 1f, Random.nextInt(GPS_SAT_N).toFloat(), 1.6f + 1.8f * Random.nextFloat()))
                        }
                        if (sparks.size > 260) sparks.subList(0, sparks.size - 260).clear()
                    }
                    wasDown = tr != null
                    touchW.floatValue += ((if (tr != null) 1f else 0f) - touchW.floatValue) * (1f - exp(-dt * 6f))
                    var j = sparks.size - 1
                    while (j >= 0) {
                        val sp = sparks[j]
                        sp[4] -= dt / 0.9f
                        if (sp[4] <= 0f) {
                            sparks.removeAt(j)
                        } else {
                            sp[0] += sp[2] * dt
                            sp[1] += sp[3] * dt
                            val damp = (1f - 2.4f * dt).coerceAtLeast(0f)
                            sp[2] *= damp
                            sp[3] *= damp
                        }
                        j--
                    }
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

    Canvas(
        modifier = modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val ev = awaitPointerEvent()
                    val ch = ev.changes.firstOrNull { it.pressed }
                    if (ch != null && showOn.value) {
                        touchRaw.value = ch.position
                        ev.changes.forEach { it.consume() }
                    } else {
                        touchRaw.value = null
                    }
                }
            }
        }
    ) {
        // тряска экрана в момент столкновения
        val tShow = clock.floatValue - runStart.floatValue
        var shX = 0f
        var shY = 0f
        if (linkMode == 2 && tShow >= GPS_HIT_T && tShow < GPS_HIT_T + 0.8f) {
            val kq = 1f - (tShow - GPS_HIT_T) / 0.8f
            val amp = 9.dp.toPx() * kq * kq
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
            geo = geo,
            touch = if (touchW.floatValue > 0.01f) touchSm.value else null,
            touchW = touchW.floatValue,
            sparks = sparks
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

/** Точка, где пятёрка собирается в один большой спутник (над Землёй, чуть к зрителю). */
private val GPS_MERGE = GpsV3(0f, -0.95f, 0.5f)

/** Секунда шоу, на которой пятёрка спутников сталкивается (совпадает с «бумом» в playGpsExchange2). */
private const val GPS_HIT_T = 6.0f

/** Момент появления спутника 2–5 в шоу (вспышка-«телепорт» на своей орбите). */
private fun gpsAppearT(i: Int): Float = 0.15f + 0.4f * (i - 1)

/**
 * Спутник i на секунде t шоу (t < 0 — шоу нет, летит только главный по спокойной орбите).
 * fx, fy — смещение центра танца за пальцем (в радиусах Земли).
 *
 * Шоу (15 с):
 *  0–2 с — спутники 2–5 по очереди вспыхивают на своих орбитах;
 *  2–3.2 с — «вальс»: пятёрка уходит с орбит на кольцо над Землёй и кружится, дыша радиусом;
 *  3.2–4.7 с — «восьмёрки»: каждый рисует лемнискату со своим сдвигом, спутники проходят друг перед другом;
 *  4.7–6 с — разгон: по сужающейся спирали с нарастающей скоростью все летят в одну точку;
 *  6 с — СТОЛКНОВЕНИЕ (вспышка, ударные волны, обломки), 6–6.75 с — плазменное ядро;
 *  6.75–8 с — из плазмы собирается один большой спутник; 7–9 с зарядка; 9–11 с лазер до точки на Земле и флаг;
 *  11.4–14.8 с — большой спутник уменьшается и возвращается на спокойную орбиту.
 */
private fun gpsSatRaw(i: Int, orbit: Float, t: Float, fx: Float, fy: Float): GpsSat {
    val o = gpsOrbitOf(i, orbit)
    var v = o
    var wgt = 0f
    var sc = 1f
    var up = 0f
    if (t >= 0f) {
        val m = GPS_MERGE
        val twoPi = 2f * PI.toFloat()
        val wc = gpsSmooth((t - 2.0f) / 1.2f)
        val wz = gpsSmooth((t - 2.0f) / 1.0f)
        val ph = twoPi * i / 5f
        // угол: ровный вальс, затем разгон перед столкновением
        val acc = max(0f, t - 4.4f)
        val th = ph + 1.5f * (t - 2.0f) + 2.2f * acc * acc
        // форма: круг -> «восьмёрка» -> сужающаяся спираль
        val mor = gpsSmooth((t - 3.2f) / 0.8f) * (1f - gpsSmooth((t - 4.7f) / 0.7f))
        val inP = ((t - 4.7f) / 1.3f).coerceIn(0f, 1f)
        val rho = (0.80f + 0.10f * sin(2.6f * t)) * (1f - inP * inP)
        val rx = rho * (cos(th) + (1.15f * sin(th) - cos(th)) * mor)
        val ry = rho * 0.85f * (sin(th) + (1.15f * sin(th) * cos(th) - sin(th)) * mor)
        val rz = 0.45f * sin(th) * min(1f, rho / 0.8f)
        // палец ведёт центр танца (только во время танца)
        val fk = gpsSmooth((t - 2.2f) / 0.6f) * (1f - gpsSmooth((t - 4.9f) / 0.6f))
        val tx = m.x + fx * fk + rx
        val ty = m.y + fy * fk + ry
        val tz = m.z + rz
        var vx = o.x + (tx - o.x) * wc
        var vy = o.y + (ty - o.y) * wc
        var vz = o.z + (tz - o.z) * wz
        // перед ударом спутники чуть раздуваются, после удара всё сбрасывается
        val pre = 1f + 0.3f * inP * inP * (1f - gpsSmooth((t - (GPS_HIT_T - 0.02f)) / 0.04f))
        if (i == 0) {
            val wb = gpsSmooth((t - 11.4f) / 3.4f)
            // лёгкое парение большого спутника, пока он стоит над Землёй
            vy += 0.03f * sin(2.1f * t) * wc * (1f - wb)
            vx += (o.x - vx) * wb
            vy += (o.y - vy) * wb
            vz += (o.z - vz) * wb
            val grow = gpsSmooth((t - 6.6f) / 1.0f) * (1f - gpsSmooth((t - 11.6f) / 3.0f))
            sc = pre * (1f + 1.3f * grow)
            wgt = gpsSmooth((t - 0.3f) / 0.8f) * (1f - gpsSmooth((t - 13.4f) / 1.6f))
            up = 1f
        } else {
            val ap = gpsSmooth((t - gpsAppearT(i)) / 0.7f)
            // в момент удара спутники 2–5 «входят» в точку столкновения и исчезают под вспышкой
            val gone = gpsSmooth((t - (GPS_HIT_T - 0.03f)) / 0.08f)
            up = ap
            wgt = ap * (1f - gone)
            sc = pre * (0.3f + 0.7f * ap) * (1f - 0.75f * gone)
        }
        v = GpsV3(vx, vy, vz)
    }
    val zn = v.z / max(gpsLen(v), 0.001f)
    sc *= 0.80f + 0.30f * (zn * 0.5f + 0.5f)
    val vis = !(v.z < 0f && v.x * v.x + v.y * v.y < 1f)
    return GpsSat(v, vis, sc, 0f, wgt, up)
}

private fun gpsSatAt(i: Int, orbit: Float, t: Float, fx: Float, fy: Float): GpsSat {
    val a = gpsSatRaw(i, orbit, t, fx, fy)
    val b = gpsSatRaw(i, orbit + 0.004f, if (t < 0f) t else t + 0.04f, fx, fy)
    val dx = b.v.x - a.v.x
    val dy = b.v.y - a.v.y
    val roll = if (abs(dx) + abs(dy) < 1e-5f) 0f else atan2(dy, dx) / GPS_DEG
    return GpsSat(a.v, a.vis, a.sc, roll, a.wgt, a.up)
}

// ---------------------------------------------------------------- спутник

/**
 * Большой «объёмный» спутник: золотой корпус с фольгой и бликом, две панели солнечных батарей
 * с перспективой, сеткой и бегущим бликом, тарелка антенны, светящееся ядро и звёздный блеск.
 */
private fun DrawScope.drawGpsSatellite(
    p: Offset, sz: Float, rollDeg: Float, glow: Float, tw: Float, accent: Color, build: Float = 1f
) {
    if (build < 0.01f) return
    val u = 1.dp.toPx()
    // сборка: корпус вырастает, затем раскладываются панели солнечных батарей
    val bk = gpsSmooth(build)
    val gs = 0.4f + 0.6f * gpsSmooth(build / 0.6f)
    val pb = gpsSmooth((build - 0.3f) / 0.7f)
    val gold = Color(0xFFFFC857)
    val pulse = 0.5f + 0.5f * sin(tw * 2f * PI.toFloat())
    // объёмное свечение вокруг
    drawCircle(
        Brush.radialGradient(
            listOf(accent.copy(alpha = (0.20f + 0.38f * glow) * bk), Color.Transparent),
            center = p,
            radius = sz * 3.6f
        ),
        radius = sz * 3.6f,
        center = p
    )
    // тонкое пульсирующее кольцо-аура
    drawCircle(
        accent.copy(alpha = (0.10f + 0.30f * glow) * (0.6f + 0.4f * pulse) * bk),
        sz * (1.9f + 0.25f * pulse),
        p,
        style = Stroke(1.2f * u)
    )
    withTransform({ scale(gs, gs, p) }) {
    rotate(rollDeg, pivot = p) {
        val pw = sz * 1.45f * pb
        val ph = sz * 1.0f
        val gap = sz * 0.62f
        // стойки панелей
        drawLine(Color(0xFFB8C4D4), Offset(p.x - gap - 1f * u, p.y), Offset(p.x + gap + 1f * u, p.y), 2.2f * u)
        for (s in intArrayOf(-1, 1)) {
            if (pb < 0.03f) continue
            val x0 = if (s < 0) p.x - gap - pw else p.x + gap
            val outerH = ph * 0.80f
            // перспективная трапеция: внешний край ниже и короче
            val path = Path().apply {
                if (s < 0) {
                    moveTo(x0, p.y - outerH / 2f)
                    lineTo(x0 + pw, p.y - ph / 2f)
                    lineTo(x0 + pw, p.y + ph / 2f)
                    lineTo(x0, p.y + outerH / 2f)
                } else {
                    moveTo(x0, p.y - ph / 2f)
                    lineTo(x0 + pw, p.y - outerH / 2f)
                    lineTo(x0 + pw, p.y + outerH / 2f)
                    lineTo(x0, p.y + ph / 2f)
                }
                close()
            }
            translate(left = sz * 0.05f, top = sz * 0.08f) {
                drawPath(path, Color(0xFF04102B))
            }
            drawPath(
                path,
                Brush.linearGradient(
                    listOf(Color(0xFF0B2A62), Color(0xFF2E80DA), Color(0xFF0B2A62)),
                    start = Offset(x0, p.y - ph / 2f),
                    end = Offset(x0 + pw, p.y + ph / 2f)
                )
            )
            // сетка элементов
            for (k in 1..3) {
                val f = k / 4f
                val x = x0 + pw * f
                val hh = if (s < 0) outerH + (ph - outerH) * f else ph - (ph - outerH) * f
                drawLine(accent.copy(alpha = 0.45f), Offset(x, p.y - hh / 2f), Offset(x, p.y + hh / 2f), 0.8f * u)
            }
            drawLine(accent.copy(alpha = 0.35f), Offset(x0, p.y), Offset(x0 + pw, p.y), 0.8f * u)
            drawLine(accent.copy(alpha = 0.22f), Offset(x0, p.y - ph * 0.25f), Offset(x0 + pw, p.y - ph * 0.25f * 0.8f), 0.7f * u)
            drawLine(accent.copy(alpha = 0.22f), Offset(x0, p.y + ph * 0.25f), Offset(x0 + pw, p.y + ph * 0.25f * 0.8f), 0.7f * u)
            // шарнир у корпуса
            val hx = if (s < 0) x0 + pw else x0
            drawRoundRect(Color(0xFFB8C4D4), Offset(hx - 1.6f * u, p.y - 3f * u), Size(3.2f * u, 6f * u), CornerRadius(1.2f * u))
            // бегущий блик
            val f = (tw * 2f + (if (s < 0) 0f else 0.37f)) % 1f
            val bx = x0 + pw * f
            drawLine(Color.White.copy(alpha = 0.40f), Offset(bx, p.y - ph * 0.42f), Offset(bx - pw * 0.10f, p.y + ph * 0.42f), 1.6f * u)
            drawPath(path, accent.copy(alpha = 0.9f), style = Stroke(1.1f * u))
        }
        // корпус: золотая фольга
        val bw = sz * 1.15f
        val bh = sz * 1.15f
        val tl = Offset(p.x - bw / 2f, p.y - bh / 2f)
        drawRoundRect(
            brush = Brush.verticalGradient(
                listOf(Color(0xFFFFE9A6), gold, Color(0xFFB8751B)),
                startY = tl.y,
                endY = tl.y + bh
            ),
            topLeft = tl,
            size = Size(bw, bh),
            cornerRadius = CornerRadius(3f * u)
        )
        drawRoundRect(
            color = Color(0xFF7A4A10).copy(alpha = 0.8f),
            topLeft = tl,
            size = Size(bw, bh),
            cornerRadius = CornerRadius(3f * u),
            style = Stroke(1.1f * u)
        )
        // объём: боковая светотень и верхняя грань
        drawRoundRect(
            brush = Brush.horizontalGradient(
                listOf(Color(0x80000000), Color.Transparent, Color(0x66FFFFFF), Color.Transparent, Color(0x99000000)),
                startX = tl.x,
                endX = tl.x + bw
            ),
            topLeft = tl,
            size = Size(bw, bh),
            cornerRadius = CornerRadius(3f * u)
        )
        val topFace = Path().apply {
            moveTo(tl.x + 1f * u, tl.y)
            lineTo(tl.x + bw - 1f * u, tl.y)
            lineTo(tl.x + bw - sz * 0.13f, tl.y - sz * 0.17f)
            lineTo(tl.x + sz * 0.13f, tl.y - sz * 0.17f)
            close()
        }
        drawPath(topFace, Brush.verticalGradient(listOf(Color(0xFFFFF6D0), Color(0xFFE8B55A)), startY = tl.y - sz * 0.17f, endY = tl.y))
        drawPath(topFace, Color(0xFF7A4A10).copy(alpha = 0.7f), style = Stroke(0.9f * u))
        // тёмная полоса и заклёпки
        drawRect(
            Color(0xFF7A4A10).copy(alpha = 0.35f),
            Offset(tl.x, tl.y + bh * 0.62f),
            Size(bw, bh * 0.10f)
        )
        drawCircle(Color(0xFF5A3508).copy(alpha = 0.8f), 1.0f * u, Offset(tl.x + bw * 0.12f, tl.y + bh * 0.88f))
        drawCircle(Color(0xFF5A3508).copy(alpha = 0.8f), 1.0f * u, Offset(tl.x + bw * 0.88f, tl.y + bh * 0.88f))
        // огоньки двигателей по бокам корпуса
        val thr = 0.45f + 0.55f * pulse
        drawCircle(accent.copy(alpha = 0.55f * thr), 2.6f * u, Offset(tl.x - 1f * u, tl.y + bh * 0.80f))
        drawCircle(accent.copy(alpha = 0.55f * thr), 2.6f * u, Offset(tl.x + bw + 1f * u, tl.y + bh * 0.80f))
        drawCircle(Color.White.copy(alpha = 0.8f * thr), 1.0f * u, Offset(tl.x - 1f * u, tl.y + bh * 0.80f))
        drawCircle(Color.White.copy(alpha = 0.8f * thr), 1.0f * u, Offset(tl.x + bw + 1f * u, tl.y + bh * 0.80f))
        // блик на фольге
        drawRoundRect(
            color = Color.White.copy(alpha = 0.40f),
            topLeft = Offset(tl.x + bw * 0.12f, tl.y + bh * 0.10f),
            size = Size(bw * 0.34f, bh * 0.16f),
            cornerRadius = CornerRadius(2f * u)
        )
        // светящееся ядро
        val core = Offset(p.x, p.y + bh * 0.08f)
        drawCircle(
            Brush.radialGradient(
                listOf(Color.White, accent.copy(alpha = 0.85f), Color.Transparent),
                center = core,
                radius = sz * (0.34f + 0.10f * pulse)
            ),
            radius = sz * (0.34f + 0.10f * pulse),
            center = core
        )
        // тарелка антенны
        val dish = Offset(p.x, p.y - bh * 0.95f)
        drawLine(Color(0xFFB8C4D4), Offset(p.x, p.y - bh / 2f), dish, 1.6f * u)
        drawOval(
            Brush.verticalGradient(
                listOf(Color(0xFFF2F6FA), Color(0xFF8A98AC)),
                startY = dish.y - sz * 0.18f,
                endY = dish.y + sz * 0.18f
            ),
            topLeft = Offset(dish.x - sz * (0.50f + 0.05f * pulse), dish.y - sz * 0.17f),
            size = Size(sz * (1.0f + 0.10f * pulse), sz * 0.34f)
        )
        // дуги сигнала над тарелкой
        for (k in 0..1) {
            val ph = (tw * 2f + k * 0.5f) % 1f
            val rr = sz * (0.35f + 0.65f * ph)
            drawArc(
                accent.copy(alpha = (1f - ph) * 0.8f * (0.4f + 0.6f * glow)),
                -140f, 100f, false,
                Offset(dish.x - rr, dish.y - sz * 0.20f - rr),
                Size(rr * 2f, rr * 2f),
                style = Stroke(1.2f * u, cap = StrokeCap.Round)
            )
        }
        drawCircle(accent.copy(alpha = 0.9f), 1.5f * u, dish + Offset(0f, -sz * 0.20f))
        // нижняя антенна с красным огоньком
        val tip = Offset(p.x, p.y + bh * 0.95f)
        drawLine(Color(0xFFB8C4D4), Offset(p.x, p.y + bh / 2f), tip, 1.3f * u)
        val blink = 0.5f + 0.5f * sin(tw * 4f * PI.toFloat())
        drawCircle(Color(0xFFFF5A5A).copy(alpha = 0.35f + 0.65f * blink), 1.8f * u, tip)
    }
    }
    // звёздный блеск на корпусе
    val sp = Offset(p.x - sz * 0.25f, p.y - sz * 0.25f)
    val sl = sz * (0.7f + 0.5f * pulse)
    drawLine(Color.White.copy(alpha = 0.30f + 0.40f * pulse), Offset(sp.x - sl, sp.y), Offset(sp.x + sl, sp.y), 1f * u)
    drawLine(Color.White.copy(alpha = 0.30f + 0.40f * pulse), Offset(sp.x, sp.y - sl), Offset(sp.x, sp.y + sl), 1f * u)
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
 * Столкновение пятёрки спутников в точке [cc] и рождение одного большого.
 *  t в [HIT-1.6, HIT): накопление — сходящиеся кольца и растущее свечение;
 *  HIT: ослепляющая вспышка, пять ударных волн, град обломков (панели, куски корпуса, искры);
 *  HIT+0..0.75: плазменное ядро — пять цветов закручиваются, бьют молнии;
 *  HIT+0.75..: ядро схлопывается в точку, вспыхивает крест, детали-лучи слетаются к центру,
 *  и спутник «собирается» (его корпус и панели рисует drawGpsSatellite с параметром build).
 * [k] — общая яркость (0..1).
 */
private fun DrawScope.drawCollision(cc: Offset, r0: Float, t: Float, clock: Float, k: Float) {
    if (k < 0.01f) return
    val u = 1.dp.toPx()
    val twoPi = 2f * PI.toFloat()
    val hit = GPS_HIT_T

    // 1. накопление энергии перед ударом
    val pre = (t - (hit - 1.6f)) / 1.6f
    if (pre in 0f..1f) {
        val e = gpsSmooth(pre)
        for (j in 0..3) {
            val ph = (pre * 1.6f + j / 4f) % 1f
            val rr = r0 * (1.1f * (1f - ph) + 0.08f)
            drawCircle(GPS_SAT_COLORS[j % GPS_SAT_N].copy(alpha = ((0.15f + 0.6f * ph) * e * k).coerceIn(0f, 1f)), rr, cc, style = Stroke(1.6f * u))
        }
        val gr = r0 * (0.12f + 0.45f * e)
        drawCircle(
            Brush.radialGradient(
                listOf(Color.White.copy(alpha = 0.55f * e * k), GPS_VIOLET.copy(alpha = 0.35f * e * k), Color.Transparent),
                center = cc, radius = gr
            ),
            radius = gr, center = cc
        )
    }

    val tc = t - hit
    if (tc < 0f || tc > 2.6f) return

    // 2. вспышка и ударные волны
    val fl = (1f - tc / 0.35f).coerceIn(0f, 1f)
    if (fl > 0f) {
        drawRect(
            Color.White.copy(alpha = 0.50f * fl * fl * k),
            Offset(-40f * u, -40f * u),
            Size(size.width + 80f * u, size.height + 80f * u)
        )
    }
    if (tc < 0.8f) {
        val g = 1f - tc / 0.8f
        val flr = r0 * (0.5f + 1.4f * (tc / 0.6f).coerceIn(0f, 1f))
        drawCircle(
            Brush.radialGradient(
                listOf(Color.White.copy(alpha = 0.95f * g * k), GPS_CYAN.copy(alpha = 0.45f * g * k), Color.Transparent),
                center = cc, radius = flr
            ),
            radius = flr, center = cc
        )
    }
    for (j in 0 until GPS_SAT_N) {
        val d = tc - 0.06f * j
        if (d < 0f || d > 1.1f) continue
        val p = d / 1.1f
        val e = 1f - (1f - p) * (1f - p)
        val a = (1f - p) * (1f - p)
        val rr = r0 * (0.1f + 1.7f * e)
        drawCircle(GPS_SAT_COLORS[j].copy(alpha = 0.25f * a * k), rr, cc, style = Stroke((10f * (1f - p) + 2f) * u))
        drawCircle(GPS_SAT_COLORS[j].copy(alpha = 0.95f * a * k), rr, cc, style = Stroke((2.4f * (1f - p) + 0.6f) * u))
    }

    // 3. обломки: куски панелей и корпуса + искры разлетаются, быстро тормозят и чуть падают
    if (tc < 1.6f) {
        val life = 1f - tc / 1.6f
        for (j in 0 until 34) {
            val ang = gpsHash(j, 3) * twoPi
            val spd = 0.55f + 1.5f * gpsHash(j, 7)
            val dist = r0 * spd * (1f - exp(-3f * tc)) / 3f * 2.2f
            val px = cc.x + cos(ang) * dist
            val py = cc.y + sin(ang) * dist + r0 * 0.25f * tc * tc
            val col = GPS_SAT_COLORS[j % GPS_SAT_N]
            drawLine(
                col.copy(alpha = 0.5f * life * k),
                Offset(px, py),
                Offset(px - cos(ang) * dist * 0.22f, py - sin(ang) * dist * 0.22f),
                1.6f * u
            )
            val rot = gpsHash(j, 11) * 360f + tc * (200f + 300f * gpsHash(j, 5)) * (if (j % 2 == 0) 1f else -1f)
            val sz = (2.0f + 3.2f * gpsHash(j, 13)) * u
            val pc = Offset(px, py)
            when (j % 3) {
                0 -> rotate(rot, pivot = pc) {
                    drawRect(Color(0xFF2E80DA).copy(alpha = life * k), Offset(px - sz, py - sz * 0.6f), Size(sz * 2f, sz * 1.2f))
                    drawRect(Color.White.copy(alpha = 0.6f * life * k), Offset(px - sz, py - sz * 0.6f), Size(sz * 2f, sz * 1.2f), style = Stroke(0.8f * u))
                }
                1 -> rotate(rot, pivot = pc) {
                    drawRect(Color(0xFFFFC857).copy(alpha = life * k), Offset(px - sz * 0.8f, py - sz * 0.8f), Size(sz * 1.6f, sz * 1.6f))
                }
                else -> {
                    drawCircle(col.copy(alpha = 0.35f * life * k), sz * 1.8f, pc)
                    drawCircle(Color.White.copy(alpha = 0.9f * life * k), sz * 0.6f, pc)
                }
            }
        }
        for (j in 34 until 90) {
            val ang = gpsHash(j, 3) * twoPi
            val spd = 0.9f + 2.2f * gpsHash(j, 7)
            val dist = r0 * spd * (1f - exp(-4f * tc)) / 4f * 2.2f
            val pc = Offset(cc.x + cos(ang) * dist, cc.y + sin(ang) * dist)
            val a = (1f - tc / 1.0f).coerceIn(0f, 1f)
            if (a > 0f) {
                drawCircle(GPS_SAT_COLORS[j % GPS_SAT_N].copy(alpha = 0.35f * a * k), 3f * u, pc)
                drawCircle(Color.White.copy(alpha = 0.9f * a * k), 1.1f * u, pc)
            }
        }
    }

    // 4. плазменное ядро: пять цветов закручиваются, бьют молнии
    val coreK = gpsSmooth(tc / 0.12f) * (1f - gpsSmooth((tc - 0.75f) / 0.25f))
    if (coreK > 0.01f) {
        val pul = 0.5f + 0.5f * sin(clock * 22f)
        val cr = r0 * (0.16f + 0.05f * pul) * (1f - 0.35f * gpsSmooth((tc - 0.5f) / 0.25f))
        drawCircle(
            Brush.radialGradient(
                listOf(Color.White.copy(alpha = k * coreK), GPS_VIOLET.copy(alpha = 0.8f * coreK * k), Color.Transparent),
                center = cc, radius = cr * 2.6f
            ),
            radius = cr * 2.6f, center = cc
        )
        for (j in 0 until GPS_SAT_N) {
            val ang = twoPi * j / GPS_SAT_N + clock * 9f
            val rr = cr * (1.6f + 0.5f * sin(clock * 5f + j))
            val q = Offset(cc.x + cos(ang) * rr, cc.y + sin(ang) * rr * 0.8f)
            drawCircle(GPS_SAT_COLORS[j].copy(alpha = 0.35f * coreK * k), 7f * u, q)
            drawCircle(GPS_SAT_COLORS[j].copy(alpha = 0.95f * coreK * k), 3f * u, q)
        }
        val seed = floor(clock * 18f).toInt()
        for (j in 0 until 6) {
            val ang = twoPi * gpsHash(j, seed)
            val len = r0 * (0.55f + 0.5f * gpsHash(j + 10, seed))
            var prev = cc
            val segs = 6
            for (sg in 1..segs) {
                val f = sg / segs.toFloat()
                val off = (gpsHash(j * 7 + sg, seed) - 0.5f) * r0 * 0.28f * f
                val bx = cc.x + cos(ang) * len * f
                val by = cc.y + sin(ang) * len * f
                val q = Offset(bx - sin(ang) * off, by + cos(ang) * off)
                drawLine(GPS_CYAN.copy(alpha = 0.35f * coreK * k), prev, q, 5f * u)
                drawLine(Color.White.copy(alpha = 0.9f * coreK * k * (1f - 0.5f * f)), prev, q, 1.5f * u)
                prev = q
            }
        }
    }

    // 5. превращение: схлопывание в точку, вспышка-крест, детали слетаются, золотое кольцо рождения
    val bt = (tc - 0.75f) / 0.5f
    if (bt in 0f..1f) {
        val e = sin(PI.toFloat() * bt)
        val cl = r0 * 0.7f * e
        drawLine(Color.White.copy(alpha = 0.9f * e * k), Offset(cc.x - cl, cc.y), Offset(cc.x + cl, cc.y), 2f * u)
        drawLine(Color.White.copy(alpha = 0.9f * e * k), Offset(cc.x, cc.y - cl), Offset(cc.x, cc.y + cl), 2f * u)
        drawCircle(Color.White.copy(alpha = 0.9f * e * k), r0 * 0.08f * (1f + e), cc)
    }
    val at = (tc - 0.75f) / 1.2f
    if (at in 0f..1f) {
        for (j in 0 until 14) {
            val ang = twoPi * j / 14f + gpsHash(j, 21)
            val pj = (at * 1.4f - gpsHash(j, 2) * 0.4f).coerceIn(0f, 1f)
            val rr = r0 * (1.1f * (1f - pj) + 0.05f)
            val a = sin(PI.toFloat() * pj) * k
            val col = GPS_SAT_COLORS[j % GPS_SAT_N]
            val q = Offset(cc.x + cos(ang) * rr, cc.y + sin(ang) * rr)
            val q2 = Offset(cc.x + cos(ang) * (rr + r0 * 0.12f), cc.y + sin(ang) * (rr + r0 * 0.12f))
            drawLine(col.copy(alpha = 0.8f * a), q, q2, 2f * u)
            drawCircle(Color.White.copy(alpha = a), 1.6f * u, q)
        }
    }
    val rt = (tc - 1.7f) / 0.8f
    if (rt in 0f..1f) {
        val a = (1f - rt) * k
        drawCircle(GPS_GOLD.copy(alpha = 0.9f * a), r0 * (0.2f + 0.9f * rt), cc, style = Stroke(2.4f * u * (1f - rt) + 0.7f * u))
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
    geo: GpsGeoData?,
    touch: Offset?,
    touchW: Float,
    sparks: List<FloatArray>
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
    val showLock = if (mode == 2 && t >= 0f && t <= 15.3f) gpsSmooth((t - 2.5f) / 3.5f) else 0f
    val lockEff = max(lockT, showLock)
    val rot = spinDeg + diff * lockEff
    val tilt = (tgtLat ?: 0f) * lockEff
    val earth = GpsEarth(c0, r, rot, tilt)

    // спутники (в системе координат базовой Земли)
    val showT = if (mode == 2) t else -1f
    // палец ведёт танец: центр танца смещается к пальцу (не дальше радиуса Земли от точки сбора)
    var fOx = 0f
    var fOy = 0f
    if (mode == 2 && touch != null && touchW > 0.01f) {
        var dx = (touch.x - c0.x) / r0 - GPS_MERGE.x
        var dy = (touch.y - c0.y) / r0 - GPS_MERGE.y
        val dl = sqrt(dx * dx + dy * dy)
        if (dl > 1f) {
            dx /= dl
            dy /= dl
        }
        fOx = dx * touchW
        fOy = dy * touchW
    }
    val sats = List(GPS_SAT_N) { gpsSatAt(it, orbit, showT, fOx, fOy) }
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

    // орбитальные кольца: главная орбита и окружности танца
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
        if (mode == 2 && sigOn > 0.01f) {
            val ra = 0.50f * gpsSmooth((t - 0.5f) / 1f) * (1f - gpsSmooth((t - 3.4f) / 1.2f)) * sigOn * satK
            for (i in 0 until GPS_SAT_N) {
                ringLine(
                    { gpsOrbitShape(i, it * 2f * PI.toFloat()) },
                    GPS_SAT_COLORS[i],
                    ra * 0.7f
                )
            }
        }
    }

    // вихревые шлейфы спутников в шоу: прямая светящаяся нить и две закрученные спиралью пряди
    if (mode == 2 && satK > 0.05f && t > 0f && t < 15.6f) {
        // после удара шлейфы гаснут, к возвращению на орбиту — снова появляются
        val trailK = ((1f - gpsSmooth((t - GPS_HIT_T) / 0.3f)) + gpsSmooth((t - 11.6f) / 1.2f)).coerceIn(0f, 1f)
        for ((i, s) in alive) {
            val wt = s.wgt * trailK
            if (wt < 0.03f) continue
            val col = GPS_SAT_COLORS[i]
            val col2 = GPS_SAT_COLORS[(i + 2) % GPS_SAT_N]
            val n = 24
            val pts = ArrayList<Offset>(n + 1)
            val oks = BooleanArray(n + 1)
            pts.add(screen(s.v))
            oks[0] = s.vis
            for (k in 1..n) {
                val q = gpsSatRaw(i, orbit, t - k * 0.05f, fOx, fOy)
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

    // интерактив: от пальца к близким спутникам тянутся светящиеся спиральные лучи
    if (mode == 2 && touch != null && touchW > 0.02f && satK > 0.05f && t > 1.0f && t < 5.8f) {
        val range = r0 * 1.5f
        for ((i, s) in alive) {
            if (s.wgt < 0.3f || !s.vis) continue
            val sp = screen(s.v)
            val d = hypot(sp.x - touch.x, sp.y - touch.y)
            if (d < range) {
                val a = (1f - d / range) * touchW
                drawHelixBeam(touch, sp, clock + i, 4f * u, GPS_SAT_COLORS[i], Color.White, 0.85f * a)
            }
        }
        drawCircle(GPS_CYAN.copy(alpha = 0.25f * touchW), 22f * u, touch, style = Stroke(5f * u))
        drawCircle(Color.White.copy(alpha = 0.55f * touchW), 14f * u, touch, style = Stroke(1.4f * u))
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
            val beamW = gpsSmooth((t - 1.6f) / 1f) * (1f - gpsSmooth((t - 3.8f) / 0.8f)) * sg
            val linkW = gpsSmooth((t - 2.2f) / 1f) * (1f - gpsSmooth((t - 5.7f) / 0.5f)) * sg
            val pos = sats.map { screen(it.v) }
            // лучи спутников вниз и волны вокруг
            for ((i, s) in alive) {
                if (s.wgt < 0.3f || !s.vis) continue
                val col = GPS_SAT_COLORS[i]
                val satSz = r0 * GPS_SAT_SZ * s.sc
                drawWaveRings(pos[i], clock + i * 0.45f, satSz * 0.9f, satSz * 3.8f, col, 2, 0.5f * linkW, 1.3f)
                val dirV = if (i % 2 == 0) 1f else -1f
                drawVortex(pos[i], satSz * 0.9f, satSz * 3.4f, clock + i * 0.9f, col, Color.White, 3, dirV, 0.75f * linkW)
                drawVortex(pos[i], satSz * 1.1f, satSz * 2.3f, clock * 1.4f + i, GPS_SAT_COLORS[(i + 1) % GPS_SAT_N], col, 2, -dirV, 0.45f * linkW)
                val g = gpsGroundInfo(c0, r0, s.v)
                if (g.front && beamW > 0.01f) {
                    drawCone(pos[i], g.p, 16f * u, col, 0.30f * beamW)
                    drawHelixBeam(pos[i], g.p, clock + i, 4.5f * u, col, Color.White, 0.9f * beamW)
                    val ph = (t * 0.6f + i / 3f) % 1f
                    drawPacket(gpsLerp(g.p, pos[i], ph), g.p, col, beamW)
                    drawGroundRipple(g, clock + i * 0.3f, col, beamW)
                    drawGroundVortex(g, clock + i * 0.5f, col, beamW)
                }
            }
            // связь между спутниками: пятиугольник из спиральных лучей и мерцающая звезда диагоналей
            for (pi in 0 until GPS_SAT_N) {
                val ai = pi
                val bi = (pi + 1) % GPS_SAT_N
                val a = sats[ai]
                val b = sats[bi]
                if (a.wgt < 0.3f || b.wgt < 0.3f || !a.vis || !b.vis) continue
                val cross = if ((a.v.z >= 0f) != (b.v.z >= 0f)) 0.55f else 1f
                drawHelixBeam(pos[ai], pos[bi], clock + pi, 5f * u, GPS_SAT_COLORS[ai], GPS_SAT_COLORS[bi], 0.85f * linkW * cross)
                for (k in 0..1) {
                    val ph = (t * 0.7f + pi * 0.31f + k * 0.5f) % 1f
                    drawPacket(gpsLerp(pos[ai], pos[bi], ph), pos[ai], Color.White, linkW * cross)
                }
            }
            for (pi in 0 until GPS_SAT_N) {
                val ai = pi
                val bi = (pi + 2) % GPS_SAT_N
                val a = sats[ai]
                val b = sats[bi]
                if (a.wgt < 0.3f || b.wgt < 0.3f || !a.vis || !b.vis) continue
                val blink = 0.5f + 0.5f * sin(clock * 3f + pi * 1.26f)
                drawLine(GPS_SAT_COLORS[ai].copy(alpha = 0.22f * linkW * (0.3f + 0.7f * blink)), pos[ai], pos[bi], 1.1f * u)
                val ph = (t * 0.9f + pi * 0.2f) % 1f
                drawPacket(gpsLerp(pos[ai], pos[bi], ph), pos[ai], GPS_SAT_COLORS[ai], linkW * (0.3f + 0.6f * blink))
            }
            // связь с городами на Земле
            val upW = gpsSmooth((t - 2.0f) / 1f) * (1f - gpsSmooth((t - 4.8f) / 0.8f)) * sg
            if (upW > 0.01f) {
                val nCities = GpsCities.size / 2
                val seed = floor(t / 1.4f).toInt()
                for (k in 0..9) {
                    val ci = ((k * 7 + seed * 3) % nCities + nCities) % nCities
                    val g = earth.proj(GpsCities[ci * 2], GpsCities[ci * 2 + 1])
                    if (!g.vis || g.z < 0.15f) continue
                    val si = k % GPS_SAT_N
                    val s = sats[si]
                    if (s.wgt < 0.3f || s.v.z < 0f) continue
                    val col = GPS_SAT_COLORS[si]
                    drawLine(col.copy(alpha = 0.30f * upW), g.o, pos[si], 1f * u)
                    drawCircle(col.copy(alpha = 0.55f * upW), 3.5f * u, g.o)
                    val ph = (t * 0.8f + k * 0.17f) % 1f
                    drawPacket(gpsLerp(g.o, pos[si], ph), g.o, col, 0.8f * upW)
                }
            }
            // ---- столкновение пятёрки и рождение одного большого спутника
            val cc = pos[0]
            val bigSz = r0 * GPS_SAT_SZ * 2.3f
            drawCollision(cc, r0, t, clock, sg)

            // ---- зарядка: кольца стягиваются к излучателю большого спутника
            val emit = Offset(cc.x, cc.y + bigSz * 1.15f)
            val chg = gpsSmooth((t - 7.0f) / 1.8f) * (1f - gpsSmooth((t - 10.6f) / 0.6f)) * sg
            if (chg > 0.01f) {
                for (k in 0..2) {
                    val ph = (clock * 1.1f + k / 3f) % 1f
                    val rr = bigSz * (1.7f * (1f - ph) + 0.12f)
                    drawCircle(GPS_CYAN.copy(alpha = chg * ph * 0.9f), rr, emit, style = Stroke(1.8f * u))
                }
                val gr = bigSz * (0.25f + 0.55f * chg)
                drawCircle(
                    Brush.radialGradient(listOf(Color.White.copy(alpha = 0.95f * chg), GPS_CYAN.copy(alpha = 0.6f * chg), Color.Transparent), center = emit, radius = gr),
                    radius = gr, center = emit
                )
            }

            // ---- лазер-волна до точки пользователя, вспышка, флаг
            val tgtGeo = flagPos ?: user
            val tgtP = tgtGeo?.let { earth.proj(it.first, it.second) }
            val tp = tgtP?.o ?: c0
            val prog = gpsSmooth((t - 9.0f) / 0.7f)
            val beamA = gpsSmooth((t - 8.95f) / 0.15f) * (1f - gpsSmooth((t - 10.9f) / 0.7f)) * sg
            // прицел: золотые скобки сходятся на вашей точке, затем бьёт лазер
            val rtT = (t - 8.2f) / 1.5f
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
            }
            if (beamA > 0.01f) drawLaser(emit, tp, prog, clock, beamA)
            val ia = gpsSmooth((t - 9.6f) / 0.25f) * (1f - gpsSmooth((t - 11.8f) / 1.2f)) * sg
            if (ia > 0.01f) {
                val gi = GroundInfo(tp, atan2(tp.y - c0.y, tp.x - c0.x) / GPS_DEG, (tgtP?.z ?: 1f).coerceIn(0f, 1f), true)
                drawGroundRipple(gi, clock, GPS_CYAN, ia)
                drawGroundRipple(gi, clock + 0.5f, Color.White, ia * 0.7f)
                drawFlare(tp, r0 * (0.20f + 0.08f * sin(clock * 9f)), Color.White, 0.8f * ia)
                val sw = ((t - 9.6f) / 1.6f).coerceIn(0f, 1f)
                drawCircle(GPS_CYAN.copy(alpha = (1f - sw) * 0.8f * ia), r0 * 0.8f * sw, tp, style = Stroke(2.4f * u * (1f - sw) + 0.7f * u))
            }

            // ---- вспышка рождения нового спутника на орбите (появление 2–5)
            for ((i, s2) in alive) {
                if (i == 0) continue
                val ta = (t - gpsAppearT(i)) / 0.9f
                if (ta in 0f..1f) {
                    val q = screen(s2.v)
                    val fa2 = 1f - ta
                    drawCircle(GPS_SAT_COLORS[i].copy(alpha = 0.8f * fa2), r0 * (0.10f + 0.45f * ta), q, style = Stroke(2.4f * u * fa2 + 0.6f * u))
                    drawCircle(Color.White.copy(alpha = 0.6f * fa2 * fa2), r0 * 0.22f * (1f - 0.5f * ta), q)
                }
            }
            // финал: ударная волна планеты
            val ft = (t - 13.2f) / 1.6f
            if (ft in 0f..1f && sigOn > 0.05f) {
                val fl = sin(PI.toFloat() * ft)
                drawCircle(GPS_CYAN.copy(alpha = 0.5f * (1f - ft)), r0 * (0.95f + 0.7f * ft), c0, style = Stroke(2.4f * u * (1f - ft) + 0.8f * u))
                drawVortex(c0, r0 * 0.95f, r0 * 1.5f, clock * 1.6f, GPS_VIOLET, GPS_PINK, 4, 1f, 0.6f * fl)
            }
        }
    }

    // точка пользователя и флаг на столице
    val mT = if (mode == 2 && t >= 0f) max(markerT, gpsSmooth((t - 10.15f) / 0.45f)) else markerT
    drawGpsMarkers(earth, if (flagPos == user) null else user, flagPos, mT, tw, flag, flagScale, flagPaint, zoomT)

    // спутники поверх: сначала дальние, затем ближние
    if (satK > 0.05f) {
        for ((i, s) in alive.sortedBy { it.value.v.z }) {
            // пока на месте спутника бушует плазма, самого спутника не видно; затем он собирается
            if (mode == 2 && i == 0 && showT >= GPS_HIT_T - 0.02f && showT < GPS_HIT_T + 0.75f) continue
            val build = if (mode == 2 && i == 0 && showT >= GPS_HIT_T - 0.02f && showT < GPS_HIT_T + 2.0f)
                gpsSmooth((showT - (GPS_HIT_T + 0.75f)) / 1.2f) else 1f
            val hidden = !s.vis && s.v.z < 0f
            val szS = r0 * GPS_SAT_SZ * s.sc * satK * (if (hidden) 0.85f else 1f)
            if (hidden) {
                // за Землёй спутник не исчезает: он просвечивает приглушённо
                val layerPaint = androidx.compose.ui.graphics.Paint().apply { alpha = 0.42f }
                drawContext.canvas.saveLayer(Rect(0f, 0f, size.width, size.height), layerPaint)
                drawGpsSatellite(screen(s.v), szS, s.roll * 0.2f, glowOn, tw + i * 0.31f, GPS_SAT_COLORS[i], build)
                drawContext.canvas.restore()
            } else {
                drawGpsSatellite(screen(s.v), szS, s.roll * 0.2f, glowOn, tw + i * 0.31f, GPS_SAT_COLORS[i], build)
            }
        }
    }

    // искры от пальца
    for (sp in sparks) {
        val life = sp[4].coerceIn(0f, 1f)
        val col = GPS_SAT_COLORS[sp[5].toInt().coerceIn(0, GPS_SAT_N - 1)]
        val rad = sp[6] * u * (0.5f + 0.5f * life)
        val pc = Offset(sp[0], sp[1])
        drawCircle(col.copy(alpha = 0.35f * life), rad * 2.6f, pc)
        drawCircle(Color.White.copy(alpha = 0.9f * life), rad * 0.7f, pc)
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
