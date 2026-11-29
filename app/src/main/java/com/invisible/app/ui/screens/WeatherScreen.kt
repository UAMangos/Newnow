package com.invisible.app.ui.screens

import android.Manifest
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.invisible.app.audio.AudioEngine
import com.invisible.app.data.system.SceneKind
import com.invisible.app.data.system.WeatherData
import com.invisible.app.data.system.WeatherJokes
import com.invisible.app.data.system.WeatherReport
import com.invisible.app.data.system.WeatherTools
import com.invisible.app.ui.components.HintText
import com.invisible.app.ui.components.RoundNeonButton
import com.invisible.app.ui.components.NeonCard
import com.invisible.app.ui.components.PermissionGate
import com.invisible.app.ui.components.ScreenScaffold
import com.invisible.app.ui.components.SectionTitle
import com.invisible.app.ui.theme.BodyStyle
import com.invisible.app.ui.theme.NeonAmber
import com.invisible.app.ui.theme.NeonCyan
import com.invisible.app.ui.theme.neonColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

private const val REFRESH_MS = 10 * 60 * 1000L
private const val RETRY_MS = 20 * 1000L

private sealed class WState {
    object Loading : WState()
    class Error(val message: String) : WState()
    class Ready(val report: WeatherReport) : WState()
}

@Composable
fun WeatherScreen(onBack: () -> Unit) {
    ScreenScaffold(title = "Погода", onBack = onBack, accent = NeonAmber) {
        PermissionGate(
            permissions = listOf(Manifest.permission.ACCESS_COARSE_LOCATION),
            rationale = "Чтобы показать погоду там, где вы находитесь, нужен доступ к геолокации. " +
                "Координаты уходят только в сервис погоды.",
            accent = NeonAmber
        ) {
            WeatherContent()
        }
    }
}

private fun tempText(v: Double): String {
    val r = Math.round(v).toInt()
    return if (r < 0) "−${-r}°" else "$r°"
}

@Composable
private fun WeatherContent() {
    val context = LocalContext.current
    var state by remember { mutableStateOf<WState>(WState.Loading) }
    var joke by remember { mutableStateOf("") }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val ru = remember { Locale.forLanguageTag("ru-RU") }
    val dateFmt = remember { SimpleDateFormat("d MMMM, EEEE", ru) }
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", ru) }

    val cycle = rememberInfiniteTransition(label = "weatherCycle")
    val phase by cycle.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
        label = "weatherPhase"
    )

    // живые часы
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }

    // автообновление: сразу при открытии экрана, затем каждые 10 минут.
    // Если не вышло, тихо пробуем снова через 20 секунд (прежние данные остаются на экране).
    LaunchedEffect(Unit) {
        while (true) {
            val hadData = state is WState.Ready
            if (!hadData) state = WState.Loading
            try {
                val r = WeatherTools.load(context)
                joke = WeatherJokes.pick(
                    context,
                    r.weather.tempC,
                    WeatherTools.sceneOf(r.weather.code),
                    r.weather.windKmh,
                    joke
                )
                state = WState.Ready(r)
                delay(REFRESH_MS)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!hadData) state = WState.Error(e.message ?: "Не удалось получить погоду.")
                delay(RETRY_MS)
            }
        }
    }

    when (val s = state) {
        is WState.Loading -> {
            NeonCard(NeonAmber) {
                SectionTitle("Определяю местоположение…", NeonAmber)
                HintText("Ищу, где вы находитесь, и спрашиваю у неба, что там сегодня.")
            }
        }

        is WState.Error -> {
            NeonCard(NeonAmber) {
                SectionTitle("Не получилось", NeonAmber)
                HintText(s.message)
                HintText("Попробую снова автоматически через несколько секунд.")
            }
        }

        is WState.Ready -> {
            val report = s.report
            val w = report.weather
            val kind = WeatherTools.sceneOf(w.code)
            val date = Date(now)

            WeatherHero(
                w = w,
                kind = kind,
                dateText = dateFmt.format(date),
                timeText = timeFmt.format(date),
                phase = phase
            )

            NeonCard(NeonAmber) {
                SectionTitle("Где вы сейчас", NeonAmber)
                val p = report.place
                if (p == null) {
                    HintText("Название места не определено (нужен интернет).")
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(text = WeatherTools.flagEmoji(p.countryCode), fontSize = 46.sp)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            if (p.country.isNotBlank()) {
                                Text(
                                    text = p.country,
                                    style = BodyStyle.copy(
                                        color = Color.White,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                            }
                            if (p.city.isNotBlank()) {
                                Text(
                                    text = p.city,
                                    style = BodyStyle.copy(color = Color.White, fontSize = 16.sp)
                                )
                            }
                            if (p.district.isNotBlank()) {
                                Text(
                                    text = p.district,
                                    style = BodyStyle.copy(
                                        color = Color.White.copy(alpha = 0.75f),
                                        fontSize = 14.sp
                                    )
                                )
                            }
                        }
                    }
                }
                if (report.approximate) {
                    HintText("Место определено примерно, по интернет-адресу: геолокация недоступна.")
                }
            }

            val jokeColor = neonColor(phase + 0.35f)
            NeonCard(jokeColor) {
                SectionTitle("Совет синоптика", jokeColor)
                Text(
                    text = joke,
                    style = BodyStyle.copy(color = Color.White, fontSize = 20.sp, lineHeight = 29.sp)
                )
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    RoundNeonButton("нажми", jokeColor) {
                        AudioEngine.click()
                        joke = WeatherJokes.pick(context, w.tempC, kind, w.windKmh, joke)
                    }
                }
            }
        }
    }
}

@Composable
private fun WeatherHero(
    w: WeatherData,
    kind: SceneKind,
    dateText: String,
    timeText: String,
    phase: Float
) {
    val shape = RoundedCornerShape(20.dp)
    val c1 = neonColor(phase)
    val c2 = neonColor(phase + 0.4f)
    // белый текст с тёмной тенью: читается и на ярком, и на тёмном небе
    fun shadowed(size: Int, weight: FontWeight) = TextStyle(
        color = Color.White,
        fontSize = size.sp,
        fontWeight = weight,
        shadow = Shadow(Color.Black.copy(alpha = 0.85f), Offset(0f, 2f), 6f)
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(200.dp)
            .clip(shape)
            .border(2.dp, Brush.linearGradient(listOf(c1, c2, c1)), shape)
    ) {
        WeatherScene(kind, WeatherTools.isHeavy(w.code), w.isDay, Modifier.fillMaxSize())

        // затемнение сверху и снизу, чтобы текст не терялся на фоне неба
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Black.copy(alpha = 0.50f),
                            Color.Black.copy(alpha = 0.12f),
                            Color.Black.copy(alpha = 0.62f)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp)
        ) {
            Text(dateText, style = shadowed(14, FontWeight.SemiBold))
            Text(timeText, style = shadowed(22, FontWeight.Bold))
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(tempText(w.tempC), style = shadowed(52, FontWeight.Bold))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.padding(bottom = 6.dp)) {
                    Text(WeatherTools.describe(w.code), style = shadowed(17, FontWeight.SemiBold))
                    Text(
                        "Ощущается как ${tempText(w.feelsC)}  ·  ветер ${Math.round(w.windKmh)} км/ч",
                        style = shadowed(13, FontWeight.Medium)
                    )
                }
            }
        }
    }
}

// ---------- анимированная сцена ----------

@Composable
private fun WeatherScene(kind: SceneKind, heavy: Boolean, isDay: Boolean, modifier: Modifier) {
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var start = 0L
        while (true) {
            withFrameNanos { n ->
                if (start == 0L) start = n
                time = (n - start) / 1_000_000_000f
            }
        }
    }
    Canvas(modifier) {
        drawWeather(kind, heavy, isDay, time)
    }
}

/** Псевдослучайное число 0..1 из двух целых, одно и то же при каждом кадре. */
private fun rnd(i: Int, s: Int): Float {
    val v = sin(i * 12.9898 + s * 78.233) * 43758.5453
    return (v - floor(v)).toFloat()
}

private fun skyColors(kind: SceneKind, day: Boolean): Pair<Color, Color> = when (kind) {
    SceneKind.Thunder -> Pair(Color(0xFF14102B), Color(0xFF3A2A5C))
    SceneKind.Snow ->
        if (day) Pair(Color(0xFF5B7794), Color(0xFFB8CBDD)) else Pair(Color(0xFF1A2438), Color(0xFF4A5B78))
    SceneKind.Rain ->
        if (day) Pair(Color(0xFF2E3F57), Color(0xFF6A8099)) else Pair(Color(0xFF0F1625), Color(0xFF2A3850))
    SceneKind.Fog ->
        if (day) Pair(Color(0xFF8A97A5), Color(0xFFC9D2DA)) else Pair(Color(0xFF2A3038), Color(0xFF5A6570))
    SceneKind.Cloudy ->
        if (day) Pair(Color(0xFF4F6D90), Color(0xFF9DB4CC)) else Pair(Color(0xFF141C2E), Color(0xFF34435E))
    else ->
        if (day) Pair(Color(0xFF1565D8), Color(0xFF7FD3FF)) else Pair(Color(0xFF070B24), Color(0xFF2B1B5E))
}

private fun cloudColor(kind: SceneKind, day: Boolean): Color = when (kind) {
    SceneKind.Clear, SceneKind.PartlyCloudy ->
        if (day) Color.White.copy(alpha = 0.92f) else Color(0xFFB8C4E0).copy(alpha = 0.35f)
    SceneKind.Cloudy ->
        if (day) Color(0xFFE3EAF2).copy(alpha = 0.88f) else Color(0xFF5B6B8C).copy(alpha = 0.80f)
    SceneKind.Rain, SceneKind.Thunder ->
        if (day) Color(0xFF55657A).copy(alpha = 0.95f) else Color(0xFF28344A).copy(alpha = 0.95f)
    SceneKind.Snow ->
        if (day) Color(0xFFDCE6F0).copy(alpha = 0.90f) else Color(0xFF7686A3).copy(alpha = 0.85f)
    SceneKind.Fog -> Color.White.copy(alpha = 0.35f)
}

private fun DrawScope.drawCloud(cx: Float, cy: Float, s: Float, color: Color) {
    drawCircle(color, s * 0.55f, Offset(cx - s * 0.55f, cy + s * 0.10f))
    drawCircle(color, s * 0.75f, Offset(cx, cy - s * 0.10f))
    drawCircle(color, s * 0.60f, Offset(cx + s * 0.65f, cy + s * 0.12f))
    drawRoundRect(
        color,
        Offset(cx - s * 1.10f, cy + s * 0.12f),
        Size(s * 2.35f, s * 0.58f),
        CornerRadius(s * 0.29f)
    )
}

private fun DrawScope.drawWeather(kind: SceneKind, heavy: Boolean, isDay: Boolean, time: Float) {
    val w = size.width
    val h = size.height
    val m = min(w, h)

    // небо
    val sky = skyColors(kind, isDay)
    drawRect(Brush.verticalGradient(listOf(sky.first, sky.second)), size = size)

    val clearish = kind == SceneKind.Clear || kind == SceneKind.PartlyCloudy

    // звёзды
    if (clearish && !isDay) {
        for (i in 0 until 45) {
            val tw = 0.5f + 0.5f * sin(time * (1f + rnd(i, 3) * 2f) + rnd(i, 4) * 6.28f)
            drawCircle(
                Color.White.copy(alpha = 0.25f + 0.65f * tw),
                (0.6f + rnd(i, 5) * 1.4f).dp.toPx(),
                Offset(rnd(i, 1) * w, rnd(i, 2) * h * 0.6f)
            )
        }
    }

    // солнце
    if (clearish && isDay) {
        val c = Offset(w * 0.74f, h * 0.27f)
        val r = m * 0.11f
        drawCircle(
            Brush.radialGradient(
                listOf(Color(0xFFFFE680).copy(alpha = 0.85f), Color(0xFFFFB300).copy(alpha = 0.35f), Color.Transparent),
                center = c,
                radius = r * 3.6f
            ),
            radius = r * 3.6f,
            center = c
        )
        rotate(time * 15f, c) {
            for (i in 0 until 14) {
                val a = (i * (2.0 * PI / 14.0)).toFloat()
                val len = r * (0.55f + 0.25f * sin(time * 2f + i))
                drawLine(
                    Color(0xFFFFE680).copy(alpha = 0.9f),
                    Offset(c.x + cos(a) * r * 1.25f, c.y + sin(a) * r * 1.25f),
                    Offset(c.x + cos(a) * (r * 1.25f + len), c.y + sin(a) * (r * 1.25f + len)),
                    3.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
        drawCircle(
            Brush.radialGradient(
                listOf(Color.White, Color(0xFFFFE066), Color(0xFFFFB000)),
                center = c,
                radius = r
            ),
            radius = r,
            center = c
        )
    }

    // луна
    if (clearish && !isDay) {
        val c = Offset(w * 0.74f, h * 0.25f)
        val r = m * 0.09f
        drawCircle(
            Brush.radialGradient(
                listOf(Color(0xFFDCE6FF).copy(alpha = 0.55f), Color.Transparent),
                center = c,
                radius = r * 3.2f
            ),
            radius = r * 3.2f,
            center = c
        )
        drawCircle(Color(0xFFF5F3CE), r, c)
        val cover = lerp(sky.first, sky.second, (c.y / h).coerceIn(0f, 1f))
        drawCircle(cover, r * 0.86f, Offset(c.x + r * 0.50f, c.y - r * 0.12f))
    }

    // облака
    val cloudCount = when (kind) {
        SceneKind.Clear -> 1
        SceneKind.PartlyCloudy -> 3
        SceneKind.Cloudy -> 6
        SceneKind.Rain, SceneKind.Thunder -> 6
        SceneKind.Snow -> 5
        SceneKind.Fog -> 2
    }
    val cc = cloudColor(kind, isDay)
    for (i in 0 until cloudCount) {
        val speed = 0.012f + rnd(i, 11) * 0.02f
        val x = ((rnd(i, 10) + time * speed) % 1.3f - 0.15f) * w
        val y = h * (0.08f + rnd(i, 12) * 0.35f)
        val s = m * (0.10f + rnd(i, 13) * 0.08f)
        drawCloud(x, y, s, cc)
    }

    // туман
    if (kind == SceneKind.Fog) {
        for (i in 0 until 5) {
            val off = sin(time * 0.2f + i) * w * 0.1f
            drawRoundRect(
                Color.White.copy(alpha = 0.18f),
                Offset(-w * 0.2f + off, h * (0.25f + i * 0.14f)),
                Size(w * 1.4f, h * 0.09f),
                CornerRadius(h * 0.045f)
            )
        }
    }

    // дождь и гроза
    if (kind == SceneKind.Rain || kind == SceneKind.Thunder) {
        val count = if (heavy) 110 else 60
        for (i in 0 until count) {
            val speed = 1.1f + rnd(i, 21) * 0.6f
            val x0 = rnd(i, 20) * w * 1.3f
            val yy = ((rnd(i, 22) + time * speed) % 1f) * (h * 1.1f) - h * 0.05f
            val len = h * (0.05f + rnd(i, 23) * 0.04f)
            val x = x0 - yy * 0.25f
            drawLine(
                Color(0xFFA8D8FF).copy(alpha = 0.35f + 0.4f * rnd(i, 24)),
                Offset(x, yy),
                Offset(x - len * 0.25f, yy + len),
                1.6.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
        // круги на земле
        for (i in 0 until 12) {
            val p = (time * 0.9f + rnd(i, 25)) % 1f
            val rw = p * 22.dp.toPx()
            val cx = rnd(i, 26) * w
            val cy = h * 0.95f
            drawOval(
                Color(0xFFA8D8FF).copy(alpha = (1f - p) * 0.5f),
                Offset(cx - rw, cy - rw * 0.3f),
                Size(rw * 2f, rw * 0.6f),
                style = Stroke(1.2.dp.toPx())
            )
        }
    }

    // снег
    if (kind == SceneKind.Snow) {
        for (i in 0 until 70) {
            val sp = 0.06f + rnd(i, 31) * 0.10f
            val yy = ((rnd(i, 32) + time * sp) % 1f) * h
            val x = rnd(i, 30) * w +
                sin(time * (0.6f + rnd(i, 33)) + rnd(i, 34) * 6.28f) * 18.dp.toPx()
            drawCircle(
                Color.White.copy(alpha = 0.55f + 0.4f * rnd(i, 35)),
                (1.2f + rnd(i, 36) * 2.8f).dp.toPx(),
                Offset(x, yy)
            )
        }
        drawOval(
            Color.White.copy(alpha = 0.85f),
            Offset(-w * 0.1f, h * 0.93f),
            Size(w * 1.2f, h * 0.30f)
        )
    }

    // молния
    if (kind == SceneKind.Thunder) {
        val cyc = time % 6f
        val idx = (time / 6f).toInt()
        val flash = when {
            cyc < 0.10f -> 0.9f
            cyc in 0.22f..0.32f -> 0.5f
            else -> 0f
        }
        if (flash > 0f) {
            drawRect(Color.White.copy(alpha = flash * 0.45f), size = size)
            val bolt = Path().apply {
                var bx = w * (0.2f + 0.6f * rnd(idx, 40))
                var by = h * 0.18f
                moveTo(bx, by)
                for (k in 0 until 7) {
                    bx += (rnd(idx * 10 + k, 41) - 0.5f) * w * 0.14f
                    by += h * 0.11f
                    lineTo(bx, by)
                }
            }
            drawPath(
                bolt,
                Color(0xFFFFF3B0).copy(alpha = 0.55f),
                style = Stroke(9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(
                bolt,
                Color.White,
                style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}
