package com.invisible.app.ui.screens

import android.content.Context
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp as colorLerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.location.LocationManagerCompat
import com.invisible.app.audio.AudioEngine
import com.invisible.app.data.system.WifiState
import com.invisible.app.data.system.WifiTools
import com.invisible.app.ui.components.HintText
import com.invisible.app.ui.components.InfoRow
import com.invisible.app.ui.components.NeonCard
import com.invisible.app.ui.components.PermissionGate
import com.invisible.app.ui.components.ScreenScaffold
import com.invisible.app.ui.components.SectionTitle
import com.invisible.app.ui.components.SignalBars
import com.invisible.app.ui.components.WifiWavesView
import com.invisible.app.ui.components.signalColor
import com.invisible.app.ui.theme.BodyStyle
import com.invisible.app.ui.theme.CaptionStyle
import com.invisible.app.ui.theme.NeonCyan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/** Голубой неон — сканирование эфира. */
private val ScanColor = Color(0xFF00E5FF)

/** Изумрудный неон — проверка локальной сети. */
private val LanColor = Color(0xFF00FF9D)

/** Главный экран Wi-Fi: подробности текущего подключения и переходы на два вложенных экрана. */
@Composable
fun WifiRadarScreen(onBack: () -> Unit, onScan: () -> Unit, onLan: () -> Unit) {
    ScreenScaffold(title = "Wi-Fi", onBack = onBack, accent = NeonCyan) {
        PermissionGate(
            permissions = WifiTools.requiredPermissions(),
            rationale = "Чтобы показать имя и параметры сети, Android требует разрешение на геолокацию (и «Устройства поблизости» на Android 13+). Данные никуда не отправляются.",
            accent = NeonCyan
        ) {
            WifiMain(onScan, onLan)
        }
    }
}

@Composable
private fun WifiMain(onScan: () -> Unit, onLan: () -> Unit) {
    val context = LocalContext.current
    var state by remember { mutableStateOf<WifiState?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var locationOn by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        while (true) {
            state = withContext(Dispatchers.IO) { WifiTools.current(context) }
            loaded = true
            locationOn = try {
                val lm = context.getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
                LocationManagerCompat.isLocationEnabled(lm)
            } catch (_: Exception) {
                true
            }
            delay(2000)
        }
    }

    val s = state

    // центральная анимация: от значка Wi-Fi неторопливо расходятся мягкие голубые волны
    WifiWavesView(color = NeonCyan)

    NeonCard(NeonCyan) {
        SectionTitle("Текущее подключение", NeonCyan)
        if (!loaded) {
            HintText("Читаю данные сети…")
        } else if (s == null || !s.connected) {
            HintText("Wi-Fi выключен или нет подключения к сети.")
        } else {
            InfoRow("Название (SSID)", s.ssid ?: "скрыто")
            SignalRow(s.rssi)
            InfoRow(
                "Частота",
                if (s.frequencyMhz > 0) "${s.band} (${s.frequencyMhz} МГц)" else "—"
            )
            InfoRow("Канал", s.channel?.toString() ?: "—")
            InfoRow("Скорость линка", if (s.speedMbps > 0) "${s.speedMbps} Мбит/с" else "—")
            InfoRow("Локальный IP", s.ip ?: "—")
            InfoRow("Шлюз", s.gateway ?: "—")
            InfoRow("Маска подсети", s.mask ?: "—")
            InfoRow("Шифрование", s.security)
            if (s.ssid == null) {
                HintText(
                    if (!locationOn) "Название сети скрыто: Android отдаёт его только при включённой геолокации. Включите «Локация» в шторке телефона."
                    else "Название сети скрыто: Android отдаёт его только при выданном разрешении на геолокацию."
                )
            }
        }
    }

    // компактные объёмные кнопки разного цвета
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        VolumeButton("Сканировать сети Wi-Fi", ScanColor) {
            AudioEngine.softScan()
            onScan()
        }
        VolumeButton("Кто в моей сети", LanColor) {
            AudioEngine.softScan()
            onLan()
        }
    }
}

/** Строка «Сигнал»: значение в dBm и цветные полоски (зелёный / оранжевый / красный). */
@Composable
private fun SignalRow(rssi: Int) {
    val color = signalColor(rssi)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Уровень сигнала",
            style = CaptionStyle.copy(fontSize = 14.sp),
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "$rssi dBm",
            style = BodyStyle.copy(color = color, fontWeight = FontWeight.SemiBold),
            textAlign = TextAlign.End
        )
        Spacer(Modifier.width(10.dp))
        SignalBars(rssi)
    }
}

// ============================================================================
//  Общие элементы (используются также в GpsSonarScreen.kt и вложенном экране сканирования)
// ============================================================================

internal fun lightenColor(c: Color, f: Float): Color = colorLerp(c, Color.White, f)
internal fun darkenColor(c: Color, f: Float): Color = colorLerp(c, Color.Black, f)

/**
 * Компактная объёмная кнопка: блик сверху, цветная «боковина» и тень снизу.
 * При нажатии лицевая грань продавливается вниз.
 */
@Composable
internal fun VolumeButton(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val depth = 6.dp
    val sink by animateDpAsState(if (pressed) depth - 1.dp else 0.dp, tween(60), label = "btnSink")
    val shape = RoundedCornerShape(14.dp)
    val base = if (enabled) color else color.copy(alpha = 0.35f)

    Box(
        modifier = modifier.clickable(
            interactionSource = source,
            indication = null,
            enabled = enabled,
            onClick = onClick
        )
    ) {
        // нижняя грань + цветная тень
        Box(
            Modifier
                .matchParentSize()
                .padding(top = depth)
                .shadow(10.dp, shape, ambientColor = base, spotColor = base)
                .background(darkenColor(base, 0.55f), shape)
        )
        // лицевая грань
        Box(
            modifier = Modifier
                .padding(bottom = depth)
                .offset(y = sink)
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        listOf(lightenColor(base, 0.45f), base, darkenColor(base, 0.28f))
                    ),
                    shape
                )
                .border(
                    1.dp,
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.9f), Color.White.copy(alpha = 0.08f))),
                    shape
                )
                .drawBehind {
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.38f), Color.Transparent),
                            endY = size.height * 0.55f
                        ),
                        size = Size(size.width, size.height * 0.55f),
                        cornerRadius = CornerRadius(14.dp.toPx())
                    )
                }
                .padding(horizontal = 20.dp, vertical = 11.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                maxLines = 1,
                style = BodyStyle.copy(
                    color = Color(0xFF021018),
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            )
        }
    }
}

/**
 * Объёмный роутер на Canvas. При scanning = true антенны плавно выдвигаются вверх,
 * слегка покачиваются и посылают широкие мягкие неоновые волны.
 * Волны идут циклом 2.8 с — как звук AudioEngine.softScan().
 */
@Composable
internal fun RouterScanView(
    scanning: Boolean,
    modifier: Modifier = Modifier,
    color: Color = ScanColor
) {
    val ext by animateFloatAsState(
        targetValue = if (scanning) 1f else 0f,
        animationSpec = tween(1100, easing = FastOutSlowInEasing),
        label = "antennas"
    )
    val inf = rememberInfiniteTransition(label = "router")
    val wave by inf.animateFloat(
        0f, 1f, infiniteRepeatable(tween(2800, easing = LinearEasing)), label = "wave"
    )
    val wig by inf.animateFloat(
        0f, 1f, infiniteRepeatable(tween(1900, easing = LinearEasing)), label = "wiggle"
    )
    val blink by inf.animateFloat(
        0f, 1f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "leds"
    )
    Canvas(modifier = modifier.fillMaxWidth().height(230.dp)) {
        drawRouter(ext, wave, wig, blink, color)
    }
}

private fun DrawScope.drawRouter(ext: Float, wave: Float, wig: Float, blink: Float, color: Color) {
    val u = 1.dp.toPx()
    val w = size.width
    val h = size.height
    val cx = w / 2f
    val fw = w * 0.52f
    val fh = h * 0.19f
    val dx = w * 0.075f
    val dy = h * 0.10f
    val fl = cx - fw / 2f - dx / 2f
    val ft = h * 0.70f
    val twoPi = (2.0 * PI).toFloat()

    // --- широкие мягкие волны ---
    val ox = cx
    val oy = ft - dy / 2f
    val waveOn = ((ext - 0.35f) / 0.65f).coerceIn(0f, 1f)
    val rMax = min(w * 0.48f, oy * 0.96f)
    if (waveOn > 0f) {
        for (k in 0..2) {
            val t = (wave + k / 3f) % 1f
            val r = rMax * (0.22f + 0.78f * t)
            val a = waveOn * (1f - t) * (1f - t) * (t * 7f).coerceAtMost(1f)
            if (a > 0.01f) {
                val tl = Offset(ox - r, oy - r)
                val sz = Size(r * 2f, r * 2f)
                drawArc(color.copy(alpha = 0.10f * a), -150f, 120f, false, tl, sz, style = Stroke(16f * u, cap = StrokeCap.Round))
                drawArc(color.copy(alpha = 0.20f * a), -150f, 120f, false, tl, sz, style = Stroke(8f * u, cap = StrokeCap.Round))
                drawArc(color.copy(alpha = 0.75f * a), -150f, 120f, false, tl, sz, style = Stroke(2.2f * u, cap = StrokeCap.Round))
            }
        }
    }

    // --- свечение под роутером ---
    drawOval(
        brush = Brush.radialGradient(
            listOf(color.copy(alpha = 0.30f), Color.Transparent),
            center = Offset(cx, ft + fh + dy * 0.2f),
            radius = fw * 0.75f
        ),
        topLeft = Offset(cx - fw * 0.8f, ft + fh - dy * 0.35f),
        size = Size(fw * 1.6f, dy * 1.5f)
    )

    // --- корпус: правая грань, лицевая, верхняя ---
    val right = Path().apply {
        moveTo(fl + fw, ft)
        lineTo(fl + fw + dx, ft - dy)
        lineTo(fl + fw + dx, ft - dy + fh)
        lineTo(fl + fw, ft + fh)
        close()
    }
    drawPath(
        right,
        Brush.horizontalGradient(listOf(Color(0xFF0C1622), Color(0xFF05090F)), startX = fl + fw, endX = fl + fw + dx)
    )
    drawRect(
        brush = Brush.verticalGradient(listOf(Color(0xFF263B52), Color(0xFF0D1824)), startY = ft, endY = ft + fh),
        topLeft = Offset(fl, ft),
        size = Size(fw, fh)
    )
    val top = Path().apply {
        moveTo(fl, ft)
        lineTo(fl + fw, ft)
        lineTo(fl + fw + dx, ft - dy)
        lineTo(fl + dx, ft - dy)
        close()
    }
    drawPath(top, Brush.verticalGradient(listOf(Color(0xFF6D8CAA), Color(0xFF30465C)), startY = ft - dy, endY = ft))
    // вентиляционные прорези на крышке
    for (i in 1..3) {
        val f = i / 4f
        val y = ft - dy * f
        drawLine(
            Color.Black.copy(alpha = 0.35f),
            Offset(fl + dx * f + fw * 0.62f, y),
            Offset(fl + dx * f + fw * 0.92f, y),
            strokeWidth = 1.4f * u
        )
    }
    // кромки: блик сверху и неоновая подсветка снизу
    drawLine(Color.White.copy(alpha = 0.55f), Offset(fl, ft), Offset(fl + fw, ft), strokeWidth = 1.5f * u)
    drawLine(Color.White.copy(alpha = 0.30f), Offset(fl + dx, ft - dy), Offset(fl + fw + dx, ft - dy), strokeWidth = 1f * u)
    drawLine(color.copy(alpha = 0.65f), Offset(fl, ft + fh), Offset(fl + fw, ft + fh), strokeWidth = 1.5f * u)
    drawLine(color.copy(alpha = 0.35f), Offset(fl + fw, ft), Offset(fl + fw, ft + fh), strokeWidth = 1f * u)

    // светодиоды: при сканировании «бегут», иначе тускло горят
    val ledY = ft + fh * 0.5f
    val ledCols = listOf(color, color, Color(0xFF00FF9D), Color(0xFFFFB300))
    for (i in 0..3) {
        val lx = fl + fw * (0.09f + 0.075f * i)
        val b = if (ext > 0.5f) {
            val ph = ((blink * 4f - i) % 4f + 4f) % 4f
            (1f - (ph / 2f)).coerceIn(0.15f, 1f)
        } else 0.22f
        drawCircle(
            Brush.radialGradient(listOf(ledCols[i].copy(alpha = 0.6f * b), Color.Transparent), center = Offset(lx, ledY), radius = 8f * u),
            radius = 8f * u,
            center = Offset(lx, ledY)
        )
        drawCircle(ledCols[i].copy(alpha = 0.35f + 0.65f * b), radius = 2.4f * u, center = Offset(lx, ledY))
    }
    // порты справа на лицевой грани
    for (i in 0..2) {
        val px = fl + fw * (0.62f + 0.12f * i)
        drawRoundRect(
            Color(0xFF05090E),
            topLeft = Offset(px, ledY - 5f * u),
            size = Size(fw * 0.09f, 10f * u),
            cornerRadius = CornerRadius(2f * u)
        )
        drawRoundRect(
            Color.White.copy(alpha = 0.25f),
            topLeft = Offset(px, ledY - 5f * u),
            size = Size(fw * 0.09f, 10f * u),
            cornerRadius = CornerRadius(2f * u),
            style = Stroke(0.8f * u)
        )
    }

    // --- антенны ---
    val roots = floatArrayOf(0.16f, 0.50f, 0.84f)
    val baseAng = floatArrayOf(-20f, 0f, 20f)
    val lens = floatArrayOf(0.36f, 0.42f, 0.36f)
    for (i in 0..2) {
        val rx = fl + dx / 2f + fw * roots[i]
        val ry = ft - dy / 2f
        val ang = baseAng[i] + sin(wig * twoPi + i * 1.7f) * 4f * ext
        val len = h * lens[i] * ext
        // шарнир
        drawCircle(
            Brush.radialGradient(listOf(Color(0xFFB7CBDD), Color(0xFF2A3C4F)), center = Offset(rx - 1.5f * u, ry - 1.5f * u), radius = 7f * u),
            radius = 6f * u,
            center = Offset(rx, ry)
        )
        if (len > 2f * u) {
            rotate(ang, pivot = Offset(rx, ry)) {
                val sw = 6f * u
                drawRoundRect(
                    Brush.horizontalGradient(
                        listOf(Color(0xFF16222F), Color(0xFF86A9C6), Color(0xFF16222F)),
                        startX = rx - sw / 2f,
                        endX = rx + sw / 2f
                    ),
                    topLeft = Offset(rx - sw / 2f, ry - len),
                    size = Size(sw, len),
                    cornerRadius = CornerRadius(sw / 2f)
                )
                // сегменты телескопической антенны
                for (s in 1..3) {
                    val y = ry - len * s / 4f
                    drawLine(Color.Black.copy(alpha = 0.35f), Offset(rx - sw / 2f, y), Offset(rx + sw / 2f, y), strokeWidth = 1f * u)
                }
                val tip = Offset(rx, ry - len)
                drawCircle(
                    Brush.radialGradient(listOf(color.copy(alpha = 0.9f * waveOn), Color.Transparent), center = tip, radius = 16f * u),
                    radius = 16f * u,
                    center = tip
                )
                drawCircle(Color.White.copy(alpha = 0.4f + 0.6f * waveOn), radius = 3f * u, center = tip)
            }
        }
    }
}
