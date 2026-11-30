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
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private fun fmt6(v: Double): String = String.format(Locale.US, "%.6f", v)

/** Длительность одного цикла обмена сигналами = длительность звука AudioEngine.gpsLink(). */
private const val LINK_CYCLE_MS = 3400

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

    // 0 — состояние 1 (спутник просто летает); > 0 — номер попытки запроса координат
    var attempt by remember { mutableIntStateOf(0) }
    var linking by remember { mutableStateOf(false) }
    var revealed by remember { mutableStateOf(false) }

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

    // Обмен сигналами длится минимум один полный цикл (3.4 с) и пока ищутся координаты (максимум 25 с)
    LaunchedEffect(attempt) {
        if (attempt == 0) return@LaunchedEffect
        val t0 = System.currentTimeMillis()
        delay(LINK_CYCLE_MS.toLong())
        while (true) {
            val el = System.currentTimeMillis() - t0
            val l = location
            if (l != null && (l.accuracy <= 50f || el > 12000L)) break
            if (el > 25000L) break
            delay(200)
        }
        linking = false
        revealed = true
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

    // флаг страны: появляется в виджете, когда Geocoder назвал страну
    val flag = countryCode?.takeIf { location != null && it.length == 2 }?.let { WeatherTools.flagEmoji(it) }
    val flagScale by animateFloatAsState(
        targetValue = if (flag != null) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "flagScale"
    )

    // планета занимает почти весь экран, после показа координат плавно уменьшается
    val screenH = LocalConfiguration.current.screenHeightDp
    val earthH by animateDpAsState(
        targetValue = (screenH * if (revealed) 0.34f else 0.60f).dp,
        animationSpec = tween(900),
        label = "earthH"
    )

    SatelliteEarthView(
        linking = linking,
        modifier = Modifier
            .fillMaxWidth()
            .height(earthH),
        onLinkPulse = { AudioEngine.gpsLink() }
    )

    val loc = location
    val failed = revealed && loc == null

    if (!providerOn && attempt > 0) {
        NeonCard(NeonAmber) {
            SectionTitle("Геолокация выключена", NeonAmber)
            HintText("Включите геолокацию в настройках телефона, иначе координаты определить нельзя.")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                VolumeButton("Открыть настройки", NeonAmber) {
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

    // Состояние 2: безрамочный виджет координат
    AnimatedVisibility(
        visible = revealed && loc != null,
        enter = fadeIn(tween(900)) + expandVertically(tween(900))
    ) {
        val l = location
        if (l != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp),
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
                                scaleX = flagScale
                                scaleY = flagScale
                                alpha = flagScale.coerceIn(0f, 1f)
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
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    VolumeButton("Поделиться координатами", NeonGreen) {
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

    if (failed) {
        HintText("Позицию определить не удалось. Выйдите на открытое место и попробуйте ещё раз.")
    }

    // Состояние 1: одна компактная объёмная кнопка (после неудачи — «повторить»)
    if (attempt == 0 || failed) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            VolumeButton(
                text = if (failed) "Повторить" else "Получить ваши координаты",
                color = NeonGreen
            ) {
                location = null
                address = null
                countryCode = null
                addressDone = false
                revealed = false
                linking = true
                attempt += 1
            }
        }
    }
}

// ============================================================================
//  Сцена: неоновая Земля и спутник на орбите
// ============================================================================

/**
 * Земля и спутник на Canvas. Пока linking = false, спутник просто летает по орбите.
 * При linking = true между ним и Землёй идёт обмен сигналами; цикл 3.4 с совпадает
 * со звуком AudioEngine.gpsLink() (в начале каждого цикла звук запускается заново).
 */
@Composable
private fun SatelliteEarthView(
    linking: Boolean,
    modifier: Modifier = Modifier,
    onLinkPulse: () -> Unit
) {
    val inf = rememberInfiniteTransition(label = "space")
    val orbit by inf.animateFloat(
        0f, 1f, infiniteRepeatable(tween(15000, easing = LinearEasing)), label = "orbit"
    )
    val spin by inf.animateFloat(
        0f, 1f, infiniteRepeatable(tween(46000, easing = LinearEasing)), label = "spin"
    )
    val tw by inf.animateFloat(
        0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "twinkle"
    )
    val link = remember { Animatable(0f) }
    val linkOn by animateFloatAsState(if (linking) 1f else 0f, tween(600), label = "linkOn")
    val pulse by rememberUpdatedState(onLinkPulse)

    LaunchedEffect(linking) {
        if (linking) {
            while (true) {
                link.snapTo(0f)
                pulse()
                link.animateTo(1f, tween(LINK_CYCLE_MS, easing = LinearEasing))
            }
        }
    }

    val stars = remember {
        val rnd = Random(11)
        List(90) { floatArrayOf(rnd.nextFloat(), rnd.nextFloat(), 0.5f + rnd.nextFloat() * 1.3f, rnd.nextFloat()) }
    }

    Canvas(modifier = modifier) {
        drawSpace(orbit, spin, tw, link.value, linkOn, stars)
    }
}

private class GP(val o: Offset, val vis: Boolean)

/** Грубые контуры материков (долгота, широта) — для неонового «рельефа». */
private val LandPolys: List<List<Pair<Float, Float>>> = listOf(
    // Америка
    listOf(
        -165f to 66f, -125f to 50f, -120f to 34f, -105f to 22f, -90f to 15f, -80f to 8f, -75f to 10f,
        -60f to 5f, -50f to 0f, -38f to -8f, -40f to -22f, -58f to -38f, -70f to -52f, -75f to -40f,
        -71f to -18f, -80f to -3f, -78f to 8f, -95f to 18f, -82f to 30f, -70f to 43f, -55f to 50f,
        -60f to 60f, -80f to 70f, -110f to 72f, -140f to 70f
    ),
    // Африка
    listOf(
        -17f to 15f, -10f to 35f, 0f to 36f, 10f to 37f, 30f to 31f, 35f to 28f, 43f to 12f, 51f to 11f,
        40f to -5f, 40f to -15f, 33f to -27f, 20f to -35f, 12f to -18f, 9f to 3f, -8f to 5f
    ),
    // Евразия
    listOf(
        -10f to 36f, -9f to 43f, 0f to 50f, 10f to 55f, 25f to 60f, 30f to 70f, 60f to 70f, 100f to 77f,
        140f to 72f, 170f to 66f, 160f to 55f, 140f to 45f, 122f to 30f, 110f to 20f, 105f to 10f,
        98f to 15f, 80f to 8f, 72f to 20f, 58f to 24f, 48f to 30f, 35f to 36f, 27f to 38f, 10f to 44f
    ),
    // Австралия
    listOf(
        114f to -22f, 130f to -12f, 142f to -11f, 153f to -27f, 146f to -39f, 135f to -35f, 115f to -34f
    )
)

private fun DrawScope.drawSpace(
    orbit: Float,
    spin: Float,
    tw: Float,
    link: Float,
    linkOn: Float,
    stars: List<FloatArray>
) {
    val u = 1.dp.toPx()
    val w = size.width
    val h = size.height
    val c = Offset(w / 2f, h / 2f)
    val r = min(w / 2f / 2.15f, h / 2f / 1.5f)
    val cyan = Color(0xFF00E5FF)
    val green = Color(0xFF00FF9D)
    val pi = PI.toFloat()
    val deg = pi / 180f

    // --- космос и звёзды ---
    drawRect(
        Brush.radialGradient(
            listOf(Color(0xFF0A1530), Color(0xFF02040C)),
            center = c,
            radius = max(w, h) * 0.75f
        )
    )
    for (s in stars) {
        val a = 0.30f + 0.70f * abs(sin((tw + s[3]) * 2f * pi))
        drawCircle(Color.White.copy(alpha = 0.75f * a), radius = s[2] * 0.7f * u, center = Offset(s[0] * w, s[1] * h))
    }

    // --- орбита ---
    val tiltDeg = -20f
    val tiltRad = tiltDeg * deg
    val rx = r * 1.8f
    val ry = r * 1.05f
    fun orbitPt(th: Float): Offset {
        val x = rx * cos(th)
        val y = ry * sin(th)
        return Offset(
            c.x + x * cos(tiltRad) - y * sin(tiltRad),
            c.y + x * sin(tiltRad) + y * cos(tiltRad)
        )
    }
    fun orbitPath(from: Float, to: Float): Path {
        val p = Path()
        val n = 56
        for (i in 0..n) {
            val pt = orbitPt(from + (to - from) * i / n)
            if (i == 0) p.moveTo(pt.x, pt.y) else p.lineTo(pt.x, pt.y)
        }
        return p
    }
    val backArc = orbitPath(pi, 2f * pi)
    val frontArc = orbitPath(0f, pi)
    val dash = PathEffect.dashPathEffect(floatArrayOf(6f * u, 6f * u))
    drawPath(backArc, cyan.copy(alpha = 0.06f), style = Stroke(6f * u))
    drawPath(backArc, cyan.copy(alpha = 0.22f), style = Stroke(1.2f * u, pathEffect = dash))

    // --- атмосфера ---
    drawCircle(
        Brush.radialGradient(
            colorStops = arrayOf(
                0f to Color.Transparent,
                0.72f to Color.Transparent,
                0.78f to cyan.copy(alpha = 0.40f + 0.25f * linkOn),
                1f to Color.Transparent
            ),
            center = c,
            radius = r * 1.38f
        ),
        radius = r * 1.38f,
        center = c
    )

    // --- шар ---
    drawCircle(
        Brush.radialGradient(
            listOf(Color(0xFF1E8FD6), Color(0xFF0A4E8C), Color(0xFF041C3D), Color(0xFF01060F)),
            center = c + Offset(-0.35f * r, -0.40f * r),
            radius = r * 1.6f
        ),
        radius = r,
        center = c
    )

    val clip = Path().apply { addOval(Rect(c, r)) }
    clipPath(clip) {
        fun proj(lon: Float, lat: Float): GP {
            val dl = (((lon + spin * 360f + 540f) % 360f) - 180f) * deg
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
            return GP(Offset(c.x + px * r, c.y + py * r), vis)
        }

        // материки
        for (poly in LandPolys) {
            val gps = poly.map { proj(it.first, it.second) }
            if (gps.none { it.vis }) continue
            val p = Path()
            gps.forEachIndexed { i, g -> if (i == 0) p.moveTo(g.o.x, g.o.y) else p.lineTo(g.o.x, g.o.y) }
            p.close()
            drawPath(p, green.copy(alpha = 0.34f))
            drawPath(p, green.copy(alpha = 0.85f), style = Stroke(1f * u))
        }

        // неоновая сетка
        fun strokeLine(pts: List<GP>) {
            val p = Path()
            var pen = false
            for (g in pts) {
                if (g.vis) {
                    if (!pen) {
                        p.moveTo(g.o.x, g.o.y)
                        pen = true
                    } else p.lineTo(g.o.x, g.o.y)
                } else pen = false
            }
            drawPath(p, cyan.copy(alpha = 0.22f), style = Stroke(0.8f * u))
        }
        for (lat in listOf(-60f, -30f, 0f, 30f, 60f)) {
            strokeLine((-180..180 step 10).map { proj(it.toFloat(), lat) })
        }
        for (lon in -180 until 180 step 30) {
            strokeLine((-80..80 step 10).map { proj(lon.toFloat(), it.toFloat()) })
        }

        // тень терминатора
        drawCircle(
            Brush.radialGradient(
                colorStops = arrayOf(
                    0f to Color.Transparent,
                    0.55f to Color.Transparent,
                    1f to Color(0xDD010510)
                ),
                center = c + Offset(-0.45f * r, -0.50f * r),
                radius = r * 1.75f
            ),
            radius = r,
            center = c
        )
        // подсветка у края
        drawCircle(
            Brush.radialGradient(
                colorStops = arrayOf(
                    0f to Color.Transparent,
                    0.82f to Color.Transparent,
                    1f to cyan.copy(alpha = 0.50f)
                ),
                center = c,
                radius = r
            ),
            radius = r,
            center = c
        )
    }
    drawCircle(cyan.copy(alpha = 0.75f), radius = r, center = c, style = Stroke(1.5f * u))

    // --- спутник ---
    val th = orbit * 2f * pi + 0.7f
    val sp = orbitPt(th)
    val depth = sin(th)
    val sc = 1f + 0.20f * depth
    fun satellite() {
        withTransform({
            translate(sp.x, sp.y)
            rotate(tiltDeg, Offset.Zero)
            scale(sc, sc, Offset.Zero)
        }) {
            drawSatellite(r * 0.085f, tw, linkOn)
        }
    }

    if (depth < 0f) satellite()
    drawPath(frontArc, cyan.copy(alpha = 0.08f), style = Stroke(6f * u))
    drawPath(frontArc, cyan.copy(alpha = 0.45f), style = Stroke(1.2f * u, pathEffect = dash))
    if (depth >= 0f) satellite()

    // --- обмен сигналами ---
    if (linkOn > 0.01f) {
        val toSat = sp - c
        val dist = sqrt(toSat.x * toSat.x + toSat.y * toSat.y).coerceAtLeast(1f)
        val dir = Offset(toSat.x / dist, toSat.y / dist)
        val target = c + dir * (r * 0.97f)
        val a0 = linkOn

        // пунктирный луч
        drawLine(
            cyan.copy(alpha = 0.22f * a0), sp, target,
            strokeWidth = 1.2f * u,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f * u, 5f * u))
        )

        fun mix(a: Offset, b: Offset, s: Float) = Offset(a.x + (b.x - a.x) * s, a.y + (b.y - a.y) * s)
        fun packets(from: Offset, to: Offset, p: Float, col: Color) {
            for (k in 0..2) {
                val s = p * 1.45f - k * 0.20f
                if (s in 0f..1f) {
                    val pt = mix(from, to, s)
                    val tail = mix(from, to, (s - 0.10f).coerceAtLeast(0f))
                    val fade = sin(s * pi)
                    drawLine(col.copy(alpha = 0.55f * fade * a0), tail, pt, strokeWidth = 3f * u, cap = StrokeCap.Round)
                    drawCircle(
                        Brush.radialGradient(listOf(col.copy(alpha = 0.8f * fade * a0), Color.Transparent), center = pt, radius = 10f * u),
                        radius = 10f * u,
                        center = pt
                    )
                    drawCircle(Color.White.copy(alpha = fade * a0), radius = 2.2f * u, center = pt)
                }
            }
        }
        if (link < 0.5f) packets(sp, target, link / 0.5f, cyan)
        else packets(target, sp, (link - 0.5f) / 0.5f, green)

        // кольцо на поверхности Земли в момент «долёта»
        val ringT = ((link - 0.40f) / 0.25f)
        if (ringT in 0f..1f) {
            val rr = r * 0.30f * ringT
            val ra = (1f - ringT) * a0
            val angle = atan2(dir.y, dir.x) / deg
            rotate(angle, pivot = target) {
                drawOval(
                    green.copy(alpha = 0.85f * ra),
                    topLeft = Offset(target.x - rr * 0.35f, target.y - rr),
                    size = Size(rr * 0.7f, rr * 2f),
                    style = Stroke(2f * u)
                )
            }
        }
        // кольцо вокруг спутника: отправка и приём
        val sendT = if (link < 0.22f) link / 0.22f else if (link > 0.88f) (link - 0.88f) / 0.12f else -1f
        if (sendT in 0f..1f) {
            val rr = r * 0.30f * sendT
            drawCircle(cyan.copy(alpha = 0.7f * (1f - sendT) * a0), radius = rr, center = sp, style = Stroke(1.8f * u))
        }
        // «наземная станция» — пульсирующая точка
        drawCircle(
            Brush.radialGradient(listOf(green.copy(alpha = 0.7f * a0), Color.Transparent), center = target, radius = 9f * u),
            radius = 9f * u,
            center = target
        )
        drawCircle(Color.White.copy(alpha = a0), radius = 2.4f * u, center = target)
    }
}

/** Детализированный спутник в локальных координатах (центр корпуса — в нуле); S — условная единица. */
private fun DrawScope.drawSatellite(s: Float, tw: Float, linkOn: Float) {
    val u = 1.dp.toPx()
    val pi = PI.toFloat()
    val blink = 0.5f + 0.5f * sin(tw * 2f * pi)

    // солнечные панели
    for (side in intArrayOf(-1, 1)) {
        val x0 = if (side < 0) -5.3f * s else 1.5f * s
        val pw = 3.8f * s
        val ph = 2.3f * s
        val y0 = -1.15f * s
        // рычаг
        drawRect(
            Color(0xFFB0BEC5),
            topLeft = Offset(if (side < 0) -1.5f * s else 1.0f * s, -0.12f * s),
            size = Size(0.5f * s, 0.24f * s)
        )
        drawRect(
            Brush.horizontalGradient(
                listOf(Color(0xFF0B2A66), Color(0xFF1E6FD9), Color(0xFF0B2A66)),
                startX = x0,
                endX = x0 + pw
            ),
            topLeft = Offset(x0, y0),
            size = Size(pw, ph)
        )
        // сетка ячеек
        for (i in 1..3) {
            val x = x0 + pw * i / 4f
            drawLine(Color(0xFF9FD8FF).copy(alpha = 0.55f), Offset(x, y0), Offset(x, y0 + ph), strokeWidth = 0.6f * u)
        }
        drawLine(Color(0xFF9FD8FF).copy(alpha = 0.55f), Offset(x0, 0f), Offset(x0 + pw, 0f), strokeWidth = 0.6f * u)
        // блик
        val gloss = Path().apply {
            moveTo(x0, y0)
            lineTo(x0 + pw * 0.45f, y0)
            lineTo(x0, y0 + ph * 0.7f)
            close()
        }
        drawPath(gloss, Color.White.copy(alpha = 0.14f))
        drawRect(
            Color(0xFFBEE7FF).copy(alpha = 0.85f),
            topLeft = Offset(x0, y0),
            size = Size(pw, ph),
            style = Stroke(0.9f * u)
        )
    }

    // золотой корпус
    drawRoundRect(
        Brush.verticalGradient(
            listOf(Color(0xFFFFE08A), Color(0xFFD4A017), Color(0xFF8A6508)),
            startY = -1.15f * s,
            endY = 1.15f * s
        ),
        topLeft = Offset(-1.0f * s, -1.15f * s),
        size = Size(2.0f * s, 2.3f * s),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(0.18f * s)
    )
    drawRoundRect(
        Color(0xFFFFF1B8).copy(alpha = 0.8f),
        topLeft = Offset(-1.0f * s, -1.15f * s),
        size = Size(2.0f * s, 2.3f * s),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(0.18f * s),
        style = Stroke(0.9f * u)
    )
    drawRect(Color.White.copy(alpha = 0.25f), Offset(-0.88f * s, -1.05f * s), Size(0.26f * s, 2.1f * s))
    for (i in 1..3) {
        val y = -1.15f * s + 2.3f * s * i / 4f
        drawLine(Color(0xFF5E4505).copy(alpha = 0.45f), Offset(-1.0f * s, y), Offset(1.0f * s, y), strokeWidth = 0.7f * u)
    }
    // неоновая полоса и индикаторы
    drawRect(Color(0xFF00E5FF).copy(alpha = 0.75f), Offset(-0.7f * s, -0.06f * s), Size(1.4f * s, 0.12f * s))
    for (i in 0..2) {
        val lx = (-0.5f + 0.5f * i) * s
        val b = 0.35f + 0.65f * abs(sin((tw + i * 0.33f) * pi))
        drawCircle(Color(0xFF00FF9D).copy(alpha = b), radius = 0.12f * s, center = Offset(lx, 0.55f * s))
    }

    // тарелка снизу
    drawLine(Color(0xFFCFD8DC), Offset(0f, 1.15f * s), Offset(0f, 1.7f * s), strokeWidth = 0.18f * s)
    val dish = Path().apply {
        moveTo(-0.9f * s, 1.55f * s)
        quadraticBezierTo(0f, 2.55f * s, 0.9f * s, 1.55f * s)
        close()
    }
    drawPath(
        dish,
        Brush.verticalGradient(listOf(Color(0xFFECEFF1), Color(0xFF78909C)), startY = 1.55f * s, endY = 2.2f * s)
    )
    drawLine(Color.White.copy(alpha = 0.8f), Offset(-0.9f * s, 1.55f * s), Offset(0.9f * s, 1.55f * s), strokeWidth = 0.9f * u)

    // антенна сверху с мигающим маячком
    drawLine(Color(0xFFCFD8DC), Offset(0.4f * s, -1.15f * s), Offset(0.7f * s, -2.1f * s), strokeWidth = 0.10f * s)
    val tip = Offset(0.7f * s, -2.1f * s)
    val glowR = (0.7f + 0.5f * linkOn) * s * (0.8f + 0.5f * blink)
    drawCircle(
        Brush.radialGradient(listOf(Color(0xFFFF5252).copy(alpha = 0.75f), Color.Transparent), center = tip, radius = glowR),
        radius = glowR,
        center = tip
    )
    drawCircle(Color(0xFFFF8A80), radius = 0.12f * s, center = tip)
}
