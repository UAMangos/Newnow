package com.invisible.app.ui.screens

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.invisible.app.audio.AudioEngine
import com.invisible.app.data.datastore.SettingsRepository
import com.invisible.app.data.system.CellSnapshot
import com.invisible.app.data.system.CellularTools
import com.invisible.app.ui.components.HintText
import com.invisible.app.ui.components.InfoRow
import com.invisible.app.ui.components.NeonCard
import com.invisible.app.ui.components.PermissionGate
import com.invisible.app.ui.components.ScreenScaffold
import com.invisible.app.ui.components.SectionTitle
import com.invisible.app.ui.theme.BodyStyle
import com.invisible.app.ui.theme.NeonAmber
import com.invisible.app.ui.theme.NeonCyan
import com.invisible.app.ui.theme.NeonGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

private val CellAccent = NeonAmber

/** Импульс передачи = длительность звука AudioEngine.dataTransfer() (3 с). */
private const val SOTA_PULSE_MS = 3000

/** Пауза между импульсами передачи сигнала от вышки к телефону. */
private const val SOTA_PAUSE_MS = 3000

/** Полный цикл: импульс + пауза. */
private const val SOTA_PERIOD_MS = SOTA_PULSE_MS + SOTA_PAUSE_MS

/**
 * Момент касания волной телефона (мс от начала импульса). Совпадает с мягким двойным
 * тоном «приём» внутри AudioEngine.dataTransfer() (~1.6 с).
 */
private const val SOTA_RECV_MS = 1600f

/** Ответный импульс телефона стартует через 0.4 с после касания и летит к вышке 2.4 с. */
private const val SOTA_REPLY_MS = 2000f
private const val SOTA_REPLY_DUR = 2400f

@Composable
fun CellularScreen(onBack: () -> Unit) {
    ScreenScaffold(
        title = "",
        onBack = onBack,
        accent = CellAccent,
        titleSize = 20.sp,
        titleGap = 48.dp
    ) {
        PermissionGate(
            permissions = listOf(
                android.Manifest.permission.READ_PHONE_STATE,
                android.Manifest.permission.ACCESS_FINE_LOCATION
            ),
            rationale = "Чтобы прочитать данные сотовой сети, Android требует доступ к состоянию телефона и геолокации. Данные никуда не отправляются.",
            accent = CellAccent
        ) {
            CellularContent()
        }
    }
}

@SuppressLint("MissingPermission")
@Composable
private fun CellularContent() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var snap by remember { mutableStateOf<CellSnapshot?>(null) }
    var savedKey by remember { mutableStateOf("") }
    var keyInput by remember { mutableStateOf("") }
    var towerText by remember { mutableStateOf<String?>(null) }
    var looking by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val k = SettingsRepository.getOpenCellIdKey(context) ?: ""
        savedKey = k
        keyInput = k
    }

    // Обновляем данные вышки каждые 3 секунды
    LaunchedEffect(Unit) {
        while (true) {
            snap = withContext(Dispatchers.Default) { CellularTools.read(context) }
            delay(3000)
        }
    }

    val s = snap
    SotaScene(
        level = s?.level ?: 0,
        operator = s?.operator.orEmpty(),
        color = CellAccent,
        modifier = Modifier.fillMaxWidth(),
        onPulse = { AudioEngine.dataTransfer() },
        onReply = { AudioEngine.playSotaReceive() }
    )

    if (s == null) {
        HintText("Читаю данные сети…")
        return
    }

    if (!s.simReady) {
        HintText("SIM-карта не готова или нет сети. Данные вышки могут быть недоступны.")
    }

    NeonCard(CellAccent) {
        SectionTitle("Сеть", CellAccent)
        InfoRow("Оператор", s.operator)
        InfoRow("Тип сети", s.networkType)
        InfoRow("Технология вышки", s.tech)
        InfoRow("Cell ID", s.cellId)
        InfoRow(if (s.tech.startsWith("LTE") || s.tech.startsWith("5G")) "TAC" else "LAC", s.area)
        InfoRow("PCI", s.pci)
        InfoRow(
            "Сигнал",
            if (s.dbm != null) "${s.dbm} dBm (${s.level} из 4)" else "недоступно"
        )
        s.asu?.let { InfoRow("ASU", it.toString()) }
    }

    val est = CellularTools.estimateDistance(s)
    NeonCard(NeonCyan) {
        SectionTitle("Расстояние до вышки")
        if (est != null) {
            InfoRow("Примерно", CellularTools.formatDistance(est.first), NeonGreen)
            HintText("Метод: ${est.second}. Android не сообщает координаты вышки, поэтому это только оценка.")
        } else {
            HintText("Недостаточно данных для оценки. Попробуйте на открытом месте с сетью.")
        }
        towerText?.let { InfoRow("По базе OpenCellID", it, NeonGreen) }
    }

    // Ключ OpenCellID (необязательно)
    NeonCard(CellAccent) {
        SectionTitle("OpenCellID (необязательно)", CellAccent)
        HintText("Если вы введёте свой API-ключ OpenCellID, приложение запросит координаты вышки из их базы и посчитает реальное расстояние. Без ключа всё работает только на телефоне.")
        val shape = RoundedCornerShape(10.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(Color(0x22FFFFFF))
                .border(1.dp, CellAccent.copy(alpha = 0.6f), shape)
                .padding(12.dp)
        ) {
            BasicTextField(
                value = keyInput,
                onValueChange = { keyInput = it },
                singleLine = true,
                textStyle = BodyStyle.copy(color = Color.White, fontSize = 15.sp),
                cursorBrush = SolidColor(CellAccent),
                modifier = Modifier.fillMaxWidth()
            )
            if (keyInput.isEmpty()) {
                HintText("Вставьте API-ключ")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            VolumeButton("Сохранить ключ", CellAccent) {
                scope.launch {
                    SettingsRepository.saveOpenCellIdKey(context, keyInput)
                    savedKey = keyInput.trim()
                    AudioEngine.click()
                }
            }
            if (savedKey.isNotBlank()) {
                VolumeButton(if (looking) "Ищу…" else "Уточнить по базе", NeonCyan) {
                    if (!looking) {
                        scope.launch {
                            looking = true
                            towerText = null
                            try {
                                val pos = CellularTools.fetchTowerPosition(savedKey, s)
                                if (pos == null) {
                                    towerText = "вышка не найдена в базе (или нет интернета)"
                                } else {
                                    val me = lastKnown(context)
                                    if (me == null) {
                                        towerText = "вышка найдена, но нет координат телефона"
                                    } else {
                                        val out = FloatArray(1)
                                        Location.distanceBetween(
                                            me.latitude, me.longitude, pos.first, pos.second, out
                                        )
                                        towerText = CellularTools.formatDistance(out[0].toDouble())
                                    }
                                }
                            } finally {
                                looking = false
                            }
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("MissingPermission")
private fun lastKnown(context: Context): Location? =
    try {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            ?: lm.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
    } catch (_: Exception) {
        null
    }

// ============================================================================
//  Сцена SOTA: вышка (слева) → радиоволна → смартфон (справа)
// ============================================================================

/**
 * Цикл 6 с: импульс 3 с + пауза 3 с. Излучатель на вышке вращается непрерывно.
 * Импульс: звук dataTransfer() запускается вместе с волной, ~1.6 с — волна касается телефона:
 * телефон дрожит, на экране появляется название оператора (~2 с), затем экран плавно гаснет
 * и остаётся тёмным до следующего приёма.
 */
@Composable
private fun SotaScene(
    level: Int,
    operator: String,
    color: Color,
    modifier: Modifier = Modifier,
    onPulse: () -> Unit,
    onReply: () -> Unit
) {
    val clock = remember { Animatable(0f) }
    val inf = rememberInfiniteTransition(label = "sota")
    val blink by inf.animateFloat(
        0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "blink"
    )
    val pulse by rememberUpdatedState(onPulse)
    val reply by rememberUpdatedState(onReply)
    val measurer = rememberTextMeasurer()

    LaunchedEffect(Unit) {
        while (true) {
            clock.snapTo(0f)
            pulse()
            coroutineScope {
                // мягкий ответный звук телефона совпадает с вылетом ответной волны
                launch {
                    delay(SOTA_REPLY_MS.toLong())
                    reply()
                }
                clock.animateTo(SOTA_PERIOD_MS.toFloat(), tween(SOTA_PERIOD_MS, easing = LinearEasing))
            }
        }
    }

    // кэш телефона (геометрия, кисти, пути, раскладка названия оператора) строится один раз на размер/оператора
    Spacer(
        modifier = modifier
            .height(230.dp)
            .drawWithCache {
                val pc = buildPhoneCache(size.width, size.height, operator, measurer)
                onDrawBehind { drawSota(clock.value, blink, level.coerceIn(0, 4), color, pc) }
            }
    )
}

private fun smooth01(x: Float): Float {
    val t = x.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

// ============================================================================
//  Смартфон SOTA: псевдо-3D (кэш геометрии, кистей, путей и раскладки текста строится один раз)
// ============================================================================

private val SotaGlass = Color(0xFF00E5FF)

/** Локальные координаты телефона: (0,0) — центр корпуса. Ничего из этого не создаётся в кадре. */
private class PhoneCache(
    val u: Float,
    val pw: Float,
    val ph: Float,
    val depth: Float,
    val dirX: Float,
    val dirY: Float,
    val corner: CornerRadius,
    val bezelCorner: CornerRadius,
    val inset: Float,
    val sl: Float,
    val st: Float,
    val sw: Float,
    val sh: Float,
    val scrCorner: CornerRadius,
    val layerColors: Array<Color>,
    val plateBrush: Brush,
    val edgeBrush: Brush,
    val sheen: Brush,
    val screenBrush: Brush,
    val glowBrush: Brush,
    val screenPath: Path,
    val gloss: Path,
    val glint: Path,
    val halo: Brush,
    val shock: Brush,
    val ringWide: Stroke,
    val ringThin: Stroke,
    val edgeStroke: Stroke,
    val iconStroke: Stroke,
    val nameLayout: TextLayoutResult,
    val nameTopLeft: Offset,
    val nameShadow: Shadow
)

private fun Density.buildPhoneCache(w: Float, h: Float, operator: String, measurer: TextMeasurer): PhoneCache {
    val u = 1.dp.toPx()
    val ph = h * 0.60f
    val pw = ph * 0.50f
    val depth = 9f * u
    val n = 7
    // слои толщины корпуса: ближний к лицу — светлый титан, дальний — тёмный (скругление торца)
    val layerColors = Array(n) { i -> lerp(Color(0xFFA3AFBE), Color(0xFF232A34), i / (n - 1f)) }
    val inset = pw * 0.07f
    val sl = -pw / 2f + inset
    val st = -ph / 2f + inset * 1.5f
    val sw = pw - inset * 2f
    val sh = ph - inset * 3f
    val scrCorner = CornerRadius(pw * 0.11f)

    // название оператора: шрифт подгоняется под ширину экрана, раскладка считается один раз
    val name = operator.trim().ifBlank { "Нет сети" }
    val maxW = sw * 0.88f
    var fs = pw * 0.19f
    var layout = measurer.measure(
        text = name,
        style = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = fs.toSp()),
        softWrap = false,
        maxLines = 1
    )
    if (layout.size.width > maxW) {
        fs *= maxW / layout.size.width
        layout = measurer.measure(
            text = name,
            style = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = fs.toSp()),
            softWrap = false,
            maxLines = 1
        )
    }

    return PhoneCache(
        u = u, pw = pw, ph = ph, depth = depth, dirX = 0.80f, dirY = 0.36f,
        corner = CornerRadius(pw * 0.16f),
        bezelCorner = CornerRadius(pw * 0.135f),
        inset = inset, sl = sl, st = st, sw = sw, sh = sh, scrCorner = scrCorner,
        layerColors = layerColors,
        plateBrush = Brush.linearGradient(
            0f to Color(0xFF7B8898),
            0.45f to Color(0xFF28313D),
            1f to Color(0xFF414E5F),
            start = Offset(-pw / 2f, -ph / 2f),
            end = Offset(pw / 2f, ph / 2f)
        ),
        edgeBrush = Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.85f),
            1f to Color.White.copy(alpha = 0.06f),
            startY = -ph / 2f,
            endY = ph / 2f
        ),
        // стеклянный глянец по всей лицевой стороне
        sheen = Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.20f),
            0.38f to Color.Transparent,
            start = Offset(-pw / 2f, -ph / 2f),
            end = Offset(pw / 2f, ph / 2f)
        ),
        screenBrush = Brush.verticalGradient(
            listOf(Color(0xFF07131D), Color(0xFF0B2A3A)),
            startY = st,
            endY = st + sh
        ),
        glowBrush = Brush.radialGradient(
            listOf(SotaGlass.copy(alpha = 0.62f), SotaGlass.copy(alpha = 0.12f)),
            center = Offset(0f, st + sh * 0.45f),
            radius = sh * 0.75f
        ),
        screenPath = Path().apply {
            addRoundRect(RoundRect(sl, st, sl + sw, st + sh, scrCorner))
        },
        gloss = Path().apply {
            moveTo(sl, st + sh * 0.05f)
            lineTo(sl + sw * 0.70f, st)
            lineTo(sl, st + sh * 0.50f)
            close()
        },
        glint = Path(),
        halo = Brush.radialGradient(
            listOf(SotaGlass, Color.Transparent),
            center = Offset.Zero,
            radius = ph * 0.85f
        ),
        // шаровая оболочка волны приёма: прозрачная середина, яркая кромка
        shock = Brush.radialGradient(
            0f to Color.Transparent,
            0.62f to SotaGlass.copy(alpha = 0.04f),
            0.93f to SotaGlass.copy(alpha = 0.38f),
            1f to Color.Transparent,
            center = Offset.Zero,
            radius = ph * 0.8f
        ),
        ringWide = Stroke(6f * u, cap = StrokeCap.Round),
        ringThin = Stroke(1.8f * u, cap = StrokeCap.Round),
        edgeStroke = Stroke(1.4f * u),
        iconStroke = Stroke(2f * u, cap = StrokeCap.Round),
        nameLayout = layout,
        nameTopLeft = Offset(-layout.size.width / 2f, st + sh * 0.56f - layout.size.height / 2f),
        nameShadow = Shadow(SotaGlass.copy(alpha = 0.9f), Offset.Zero, 10f)
    )
}

/**
 * Волны приёма вокруг телефона в 3D: горизонтальные кольца-эллипсы и шаровая оболочка.
 * Задняя дуга ([front] = false) рисуется ДО корпуса, передняя ([front] = true) — ПОСЛЕ, поэтому волна
 * огибает телефон. Начало координат — центр телефона.
 */
private fun DrawScope.drawRecvRings(pc: PhoneCache, t: Float, front: Boolean) {
    val base = t - 0.54f
    if (base < 0f || base > 1.4f) return
    val start = if (front) 0f else 180f
    val mul = if (front) 1f else 0.40f
    for (k in 0..2) {
        val q = (base - k * 0.11f) / 0.62f
        if (q <= 0f || q >= 1f) continue
        val e = q * (2f - q)
        val r = pc.pw * (0.80f + 2.0f * e)
        val ry = r * 0.36f
        val a = sin(q * 3.14159f) * (1f - 0.18f * k) * mul
        val tl = Offset(-r, -ry)
        val sz = Size(r * 2f, ry * 2f)
        drawArc(SotaGlass.copy(alpha = 0.10f * a), start, 180f, false, tl, sz, style = pc.ringWide)
        drawArc(Color(0xFFBFF6FF).copy(alpha = 0.85f * a), start, 180f, false, tl, sz, style = pc.ringThin)
    }
    if (!front) {
        val q = (base / 0.75f).coerceIn(0f, 1f)
        if (q > 0.001f && q < 0.999f) {
            scale(0.45f + 1.0f * q, Offset.Zero) {
                drawCircle(pc.shock, pc.ph * 0.8f, Offset.Zero, alpha = ((1f - q) * 0.9f).coerceIn(0f, 1f))
            }
        }
    }
}

/**
 * Объёмный смартфон: титановый корпус выдавлен слоями (толщина 9dp), боковые кнопки на торце,
 * стеклянная лицевая панель с глянцем и бегущим бликом по экрану. Начало координат — центр телефона.
 */
private fun DrawScope.drawPhone3D(pc: PhoneCache, level: Int, color: Color, ms: Float, scr: Float, rs: Float) {
    val u = pc.u
    val pw = pc.pw
    val ph = pc.ph
    val left = -pw / 2f
    val top = -ph / 2f
    val body = Size(pw, ph)
    val d = pc.depth

    // тень корпуса
    drawRoundRect(
        Color.Black.copy(alpha = 0.35f),
        Offset(left + pc.dirX * d * 1.25f + 2f * u, top + pc.dirY * d * 1.25f + 4f * u),
        body,
        pc.corner
    )
    // толщина титанового корпуса: слои от дальнего к ближнему
    val n = pc.layerColors.size
    for (i in n - 1 downTo 0) {
        val f = (i + 1f) / n
        drawRoundRect(pc.layerColors[i], Offset(left + pc.dirX * d * f, top + pc.dirY * d * f), body, pc.corner)
    }
    // боковые кнопки на правом торце: питание и две клавиши громкости
    val bx = pw / 2f + pc.dirX * d * 0.55f - 1.2f * u
    val by0 = pc.dirY * d * 0.55f
    drawRoundRect(Color(0xFFC9D3DF), Offset(bx, by0 - ph * 0.05f), Size(2.6f * u, ph * 0.15f), CornerRadius(1.3f * u))
    drawRoundRect(Color(0xFF47515E), Offset(bx + 1.6f * u, by0 - ph * 0.05f), Size(1.0f * u, ph * 0.15f), CornerRadius(0.5f * u))
    for (k in 0..1) {
        val y = by0 - ph * (0.32f - 0.11f * k)
        drawRoundRect(Color(0xFFC9D3DF), Offset(bx, y), Size(2.6f * u, ph * 0.085f), CornerRadius(1.3f * u))
        drawRoundRect(Color(0xFF47515E), Offset(bx + 1.6f * u, y), Size(1.0f * u, ph * 0.085f), CornerRadius(0.5f * u))
    }

    // лицевая панель: титановая рамка, глянец, тёмное стекло
    drawRoundRect(pc.plateBrush, Offset(left, top), body, pc.corner)
    drawRoundRect(pc.sheen, Offset(left, top), body, pc.corner)
    drawRoundRect(pc.edgeBrush, Offset(left, top), body, pc.corner, style = pc.edgeStroke)
    drawRoundRect(
        Color(0xFF04070B),
        Offset(left + pc.inset * 0.45f, top + pc.inset * 0.45f),
        Size(pw - pc.inset * 0.9f, ph - pc.inset * 0.9f),
        pc.bezelCorner
    )

    // экран
    val sl = pc.sl
    val st = pc.st
    val sw = pc.sw
    val sh = pc.sh
    drawRoundRect(pc.screenBrush, Offset(sl, st), Size(sw, sh), pc.scrCorner)
    // свечение экрана: зажигается при приёме и плавно гаснет
    if (scr > 0f) {
        drawRoundRect(pc.glowBrush, Offset(sl, st), Size(sw, sh), pc.scrCorner, alpha = scr)
    }
    // вырез камеры
    drawRoundRect(Color.Black, Offset(-pw * 0.12f, st + 4f * u), Size(pw * 0.24f, 5f * u), CornerRadius(3f * u))
    drawCircle(Color(0xFF123A5C), 1.2f * u, Offset(pw * 0.07f, st + 6.5f * u))

    if (scr > 0.01f) {
        // индикатор уровня сигнала (4 полоски) в строке состояния
        val barW = 3.2f * u
        for (i in 0..3) {
            val bh = (4f + 3.2f * i) * u
            val bxx = sl + sw - 6f * u - (3 - i) * (barW + 2f * u) - barW
            val filled = i < level
            drawRect(
                if (filled) color.copy(alpha = scr) else Color.White.copy(alpha = 0.18f * scr),
                topLeft = Offset(bxx, st + 14f * u - bh),
                size = Size(barW, bh)
            )
        }
        // иконка приёма: три дуги зажигаются по очереди
        val icx = 0f
        val icy = st + sh * 0.30f
        for (i in 1..3) {
            val rr = pw * 0.075f * i
            val on = (rs * 4f - (i - 1) * 0.7f).coerceIn(0f, 1f)
            drawArc(
                SotaGlass.copy(alpha = (0.25f + 0.75f * on) * scr),
                -135f, 90f, false,
                Offset(icx - rr, icy - rr), Size(rr * 2f, rr * 2f),
                style = pc.iconStroke
            )
        }
        drawCircle(Color.White.copy(alpha = 0.9f * scr), radius = 2.8f * u, center = Offset(icx, icy + pw * 0.05f))
        // название мобильного оператора (раскладка из кэша)
        drawText(
            pc.nameLayout,
            color = Color.White,
            topLeft = pc.nameTopLeft,
            alpha = scr,
            shadow = pc.nameShadow
        )
        // строки «данных»
        for (i in 0..2) {
            val lw = sw * (0.62f - 0.12f * i)
            drawRoundRect(
                SotaGlass.copy(alpha = 0.30f * scr),
                topLeft = Offset(sl + sw * 0.12f, st + sh * 0.76f + i * 7f * u),
                size = Size(lw, 3f * u),
                cornerRadius = CornerRadius(1.5f * u)
            )
        }
    }

    // стеклянные блики по экрану: статичный угловой + бегущая диагональная полоса (клип по экрану)
    clipPath(pc.screenPath) {
        drawPath(pc.gloss, Color.White.copy(alpha = 0.09f))
        val gp = (ms / 4200f) % 1f
        if (gp < 0.5f) {
            val f = gp / 0.5f
            val skew = sh * 0.45f
            val bw = sw * 0.20f
            val x0 = sl - skew + f * (sw + skew + bw)
            val p = pc.glint
            p.reset()
            p.moveTo(x0, st)
            p.lineTo(x0 + bw, st)
            p.lineTo(x0 + bw - skew, st + sh)
            p.lineTo(x0 - skew, st + sh)
            p.close()
            drawPath(p, Color.White.copy(alpha = 0.16f * sin(f * 3.14159f)))
        }
    }
    drawRoundRect(Color.White.copy(alpha = 0.16f), Offset(sl, st), Size(sw, sh), pc.scrCorner, style = pc.edgeStroke)
    // полоса «домой»
    drawRoundRect(
        Color.White.copy(alpha = 0.55f),
        topLeft = Offset(-pw * 0.14f, top + ph - pc.inset * 0.95f),
        size = Size(pw * 0.28f, 2.6f * u),
        cornerRadius = CornerRadius(1.3f * u)
    )
}

private fun DrawScope.drawSota(
    ms: Float,
    blink: Float,
    level: Int,
    color: Color,
    pc: PhoneCache
) {
    // t: 0..1 — импульс передачи, дальше (до 2) — пауза; волна и вспышка в паузе уже погасли
    val t = ms / SOTA_PULSE_MS
    val u = 1.dp.toPx()
    val w = size.width
    val h = size.height
    val pi = PI.toFloat()
    val glassCyan = Color(0xFF00E5FF)

    // ---- геометрия ----
    val tx = w * 0.20f
    val ground = h * 0.92f
    val topY = h * 0.12f
    val bw = w * 0.085f           // полуширина основания
    val tw = w * 0.012f           // полуширина вверху
    val emitter = Offset(tx, topY)

    val px = w * 0.80f
    val py = h * 0.56f
    val ph = h * 0.60f
    val pw = ph * 0.50f
    val target = Offset(px - pw * 0.52f, py - ph * 0.12f)

    // ---- приём: g — «вспышка» на телефоне ----
    val g = when {
        t < 0.50f -> 0f
        t < 0.58f -> (t - 0.50f) / 0.08f
        else -> exp(-(t - 0.58f) * 5.5f)
    }.coerceIn(0f, 1f)

    // ---- земля ----
    drawOval(
        Brush.radialGradient(listOf(color.copy(alpha = 0.18f), Color.Transparent), center = Offset(tx, ground), radius = w * 0.2f),
        topLeft = Offset(tx - w * 0.2f, ground - h * 0.04f),
        size = Size(w * 0.4f, h * 0.10f)
    )
    drawOval(
        Brush.radialGradient(listOf(glassCyan.copy(alpha = 0.10f + 0.12f * g), Color.Transparent), center = Offset(px, ground), radius = w * 0.2f),
        topLeft = Offset(px - w * 0.2f, ground - h * 0.04f),
        size = Size(w * 0.4f, h * 0.10f)
    )

    // ================= ВЫШКА =================
    fun half(y: Float): Float {
        val f = ((y - topY) / (ground - topY)).coerceIn(0f, 1f)
        return tw + (bw - tw) * f
    }
    val levels = floatArrayOf(0.14f, 0.30f, 0.46f, 0.62f, 0.78f, 0.92f).map { topY + (ground - topY) * it }
    // ---- вращение ВСЕЙ вышки при передаче: разгон, два оборота, мягкая остановка ----
    val spinP = smooth01(ms / (SOTA_PULSE_MS + 600f))
    val towerBase = spinP * 4f * pi
    val twist = sin(spinP * pi) * 1.1f            // верх закручивается относительно основания, как штопор
    val spinGlow = sin(spinP * pi).coerceIn(0f, 1f)
    val ys = ArrayList<Float>(8).apply { add(topY); addAll(levels); add(ground) }
    val nSeg = ys.size - 1

    fun legAng(k: Int, y: Float): Float {
        val f = ((y - topY) / (ground - topY)).coerceIn(0f, 1f)
        return towerBase + pi / 4f + k * pi / 2f + twist * (1f - f)
    }
    fun legPt(k: Int, y: Float): Offset {
        val a = legAng(k, y)
        val r = half(y) * 1.414f
        return Offset(tx + r * sin(a), y + r * cos(a) * 0.22f)
    }
    fun legDepth(k: Int, y: Float): Float = cos(legAng(k, y))

    val gold = Color(0xFFE9C46A)
    val goldDark = Color(0xFFB07A1F)

    // грани: от дальней к ближней
    val faceOrder = (0..3).sortedBy { k -> legDepth(k, (topY + ground) / 2f) + legDepth((k + 1) % 4, (topY + ground) / 2f) }
    for (k in faceOrder) {
        val k2 = (k + 1) % 4
        val ymid = (topY + ground) / 2f
        val vis = (0.5f + 0.25f * (legDepth(k, ymid) + legDepth(k2, ymid))).coerceIn(0.12f, 1f)
        for (i in 0 until nSeg) {
            val ya = ys[i]
            val yb = ys[i + 1]
            val a1 = legPt(k, ya)
            val a2 = legPt(k2, ya)
            val b1 = legPt(k, yb)
            val b2 = legPt(k2, yb)
            val quad = Path().apply {
                moveTo(a1.x, a1.y); lineTo(a2.x, a2.y); lineTo(b2.x, b2.y); lineTo(b1.x, b1.y); close()
            }
            drawPath(quad, color.copy(alpha = 0.03f + 0.09f * vis))
            drawLine(gold.copy(alpha = 0.80f * vis), a1, b2, strokeWidth = 1.3f * u)
            drawLine(goldDark.copy(alpha = 0.90f * vis), a2, b1, strokeWidth = 1.3f * u)
            drawLine(Color(0xFFF4D58D).copy(alpha = 0.90f * vis), a1, a2, strokeWidth = 1.9f * u)
        }
        val g1 = legPt(k, ground)
        val g2 = legPt(k2, ground)
        drawLine(Color(0xFFF4D58D).copy(alpha = 0.90f * vis), g1, g2, strokeWidth = 2.2f * u)
    }

    // кольцевые площадки (видны сквозь решётку)
    for (i in intArrayOf(2, 4)) {
        val y = levels[i]
        val r = half(y) * 1.414f + 4f * u
        drawOval(
            Brush.horizontalGradient(listOf(Color(0xFFFFE9A8), Color(0xFF8A6A2A), Color(0xFFFFE9A8)), startX = tx - r, endX = tx + r),
            topLeft = Offset(tx - r, y - r * 0.22f),
            size = Size(r * 2f, r * 0.44f),
            style = Stroke(2f * u)
        )
    }

    // рёбра: от дальнего к ближнему
    val legOrder = (0..3).sortedBy { legDepth(it, (topY + ground) / 2f) }
    for (k in legOrder) {
        val d = legDepth(k, (topY + ground) / 2f)
        val vis = 0.5f + 0.5f * d
        val wMul = 0.72f + 0.28f * vis
        for (i in 0 until nSeg) {
            val pa = legPt(k, ys[i])
            val pb = legPt(k, ys[i + 1])
            drawLine(Color(0xFF6B4B12).copy(alpha = 0.55f + 0.45f * vis), pa, pb, strokeWidth = 4.2f * u * wMul, cap = StrokeCap.Round)
            drawLine(Color(0xFFFFE9A8).copy(alpha = 0.25f + 0.65f * vis), Offset(pa.x - 0.8f * u, pa.y), Offset(pb.x - 0.8f * u, pb.y), strokeWidth = 1.5f * u * wMul)
        }
    }

    // светящиеся «вихревые» нити вокруг вышки во время закрутки
    if (spinGlow > 0.02f) {
        for (strand in 0..1) {
            var prev = Offset.Zero
            val steps = 36
            for (j in 0..steps) {
                val f = j / steps.toFloat()
                val y = topY + (ground - topY) * f
                val a = towerBase * 1.4f + strand * pi + f * 7.5f
                val r = half(y) * 1.414f * 1.35f + 4f * u
                val p = Offset(tx + r * sin(a), y + r * cos(a) * 0.22f)
                if (j > 0) {
                    val front = 0.35f + 0.65f * (0.5f + 0.5f * cos(a))
                    drawLine(color.copy(alpha = 0.20f * spinGlow * front), prev, p, strokeWidth = 5f * u, cap = StrokeCap.Round)
                    drawLine(Color.White.copy(alpha = 0.70f * spinGlow * front), prev, p, strokeWidth = 1.4f * u, cap = StrokeCap.Round)
                }
                prev = p
            }
        }
    }

    // индикаторы на рёбрах (вращаются вместе с вышкой)
    val ledCols = listOf(Color(0xFFFF5252), Color(0xFF00FF9D), color, glassCyan, Color(0xFFFF5252), Color(0xFF00FF9D))
    for (i in levels.indices) {
        val y = levels[i]
        val k = i % 4
        val lp = legPt(k, y)
        val vis = 0.45f + 0.55f * (0.5f + 0.5f * legDepth(k, y))
        val b = (0.35f + 0.65f * abs(sin((blink + i * 0.17f) * pi))) * vis
        drawCircle(
            Brush.radialGradient(listOf(ledCols[i].copy(alpha = 0.75f * b), Color.Transparent), center = lp, radius = 9f * u),
            radius = 9f * u,
            center = lp
        )
        drawCircle(ledCols[i].copy(alpha = (0.5f + 0.5f * b).coerceAtMost(1f)), radius = 2.3f * u, center = lp)
    }

    // основание
    drawRoundRect(
        Brush.verticalGradient(listOf(Color(0xFF5A4A2E), Color(0xFF1E1810)), startY = ground, endY = ground + 9f * u),
        topLeft = Offset(tx - bw - 8f * u, ground - 1f * u),
        size = Size((bw + 8f * u) * 2f, 9f * u),
        cornerRadius = CornerRadius(2f * u)
    )
    drawLine(color.copy(alpha = 0.7f), Offset(tx - bw - 8f * u, ground - 1f * u), Offset(tx + bw + 8f * u, ground - 1f * u), strokeWidth = 1.2f * u)

    // вращающийся излучатель: три панели идут по кругу вокруг мачты (псевдо-3D), 2 оборота за цикл
    val spin = towerBase * 1.25f + ms / SOTA_PERIOD_MS * pi
    val armY = topY + h * 0.035f
    val ringR = 19f * u
    val mastTop = Offset(tx, topY - h * 0.07f)
    drawOval(
        Color(0xFFB07A1F).copy(alpha = 0.85f),
        topLeft = Offset(tx - ringR, armY - 3f * u),
        size = Size(ringR * 2f, 6f * u),
        style = Stroke(1.6f * u)
    )
    fun drawPanel(k: Int) {
        val ang = spin + k * 2f * pi / 3f
        val cz = cos(ang)
        val ax = tx + ringR * sin(ang)
        val pwid = 9f * u * (0.22f + 0.78f * abs(cz))
        val lit = 0.40f + 0.60f * (cz * 0.5f + 0.5f)
        drawRoundRect(
            Brush.horizontalGradient(
                listOf(
                    Color(0xFFFFF3D0).copy(alpha = lit),
                    Color(0xFFB8B8B8).copy(alpha = lit),
                    Color(0xFF6E6E6E).copy(alpha = lit)
                ),
                startX = ax - pwid / 2f, endX = ax + pwid / 2f
            ),
            topLeft = Offset(ax - pwid / 2f, armY - 3f * u),
            size = Size(pwid, 24f * u),
            cornerRadius = CornerRadius(2f * u)
        )
        drawRoundRect(
            color.copy(alpha = 0.85f * lit),
            topLeft = Offset(ax - pwid / 2f, armY - 3f * u),
            size = Size(pwid, 24f * u),
            cornerRadius = CornerRadius(2f * u),
            style = Stroke(0.8f * u)
        )
        if (cz > 0.2f) {
            // лицевая сторона панели светится — излучатель «смотрит» на нас
            drawRect(
                color.copy(alpha = 0.55f * cz),
                topLeft = Offset(ax - pwid * 0.25f, armY),
                size = Size(pwid * 0.5f, 17f * u)
            )
        }
    }
    val order = (0..2).sortedBy { cos(spin + it * 2f * pi / 3f) }
    for (k in order) if (cos(spin + k * 2f * pi / 3f) < 0f) drawPanel(k)
    drawLine(Color(0xFFE9C46A), Offset(tx, topY), mastTop, strokeWidth = 2.2f * u, cap = StrokeCap.Round)
    drawLine(Color(0xFFB07A1F), Offset(tx - ringR, armY), Offset(tx + ringR, armY), strokeWidth = 2f * u, cap = StrokeCap.Round)
    for (k in order) if (cos(spin + k * 2f * pi / 3f) >= 0f) drawPanel(k)

    // ответ телефона долетает до вышки: маяк коротко вспыхивает
    val rm = (ms - SOTA_REPLY_MS) / SOTA_REPLY_DUR
    val rf = if (rm in 0.72f..1.25f) sin((rm - 0.72f) / 0.53f * pi) else 0f
    // маяк с пульсацией (сильнее в момент отправки)
    val send = (1f - t / 0.25f).coerceAtLeast(0f)
    val beaconPulse = 0.45f + 0.25f * abs(sin(blink * pi)) + 0.5f * send + 0.5f * rf
    val beacon = Offset(tx, topY - h * 0.07f)
    // вращающаяся дуга-развёртка вокруг маяка
    rotate(spin * 180f / pi, pivot = beacon) {
        drawArc(color.copy(alpha = 0.55f), -35f, 70f, false, Offset(beacon.x - 17f * u, beacon.y - 17f * u), Size(34f * u, 34f * u), style = Stroke(2f * u, cap = StrokeCap.Round))
    }
    rotate(-spin * 180f / pi * 1.6f, pivot = beacon) {
        drawArc(glassCyan.copy(alpha = 0.40f), 145f, 50f, false, Offset(beacon.x - 11f * u, beacon.y - 11f * u), Size(22f * u, 22f * u), style = Stroke(1.5f * u, cap = StrokeCap.Round))
    }
    drawCircle(
        Brush.radialGradient(listOf(color.copy(alpha = beaconPulse.coerceAtMost(1f)), Color.Transparent), center = beacon, radius = (14f + 14f * send) * u),
        radius = (14f + 14f * send) * u,
        center = beacon
    )
    drawCircle(
        Brush.radialGradient(listOf(Color.White, color), center = beacon - Offset(1f * u, 1f * u), radius = 5f * u),
        radius = 4.2f * u,
        center = beacon
    )

    // ================= РАДИОВОЛНА =================
    val dx = target.x - emitter.x
    val dy = target.y - emitter.y
    val dist = sqrt(dx * dx + dy * dy)
    val angleDeg = atan2(dy, dx) * 180f / pi

    // круговое кольцо в момент отправки
    if (t < 0.30f) {
        val k = smooth01(t / 0.30f)
        drawCircle(color.copy(alpha = 0.5f * (1f - k)), radius = (6f + 0.30f * dist / u * k) * u, center = beacon, style = Stroke(1.6f * u))
    }

    // фронты: радиус растёт по smoothstep — плавный разгон и торможение у телефона
    for (k in 0..3) {
        val e = smooth01((t - k * 0.045f) / 0.50f)
        if (e <= 0f || e >= 1f) continue
        val r = 8f * u + (dist - 8f * u) * e
        val a = sin(e * pi).let { it * sqrt(it) } * (1f - k * 0.2f)
        val sweep = 62f - 10f * e
        rotate(angleDeg, pivot = emitter) {
            val tl = Offset(emitter.x - r, emitter.y - r)
            val sz = Size(r * 2f, r * 2f)
            drawArc(color.copy(alpha = 0.10f * a), -sweep / 2f, sweep, false, tl, sz, style = Stroke(14f * u, cap = StrokeCap.Round))
            drawArc(color.copy(alpha = 0.22f * a), -sweep / 2f, sweep, false, tl, sz, style = Stroke(6f * u, cap = StrokeCap.Round))
            drawArc(Color.White.copy(alpha = 0.55f * a).compositeOverColor(color, a), -sweep / 2f, sweep, false, tl, sz, style = Stroke(1.8f * u, cap = StrokeCap.Round))
        }
    }

    // светящийся «пакет» с хвостом вдоль луча
    val pe = smooth01(t / 0.52f)
    if (t < 0.56f) {
        for (i in 0..7) {
            val q = (pe - i * 0.022f).coerceAtLeast(0f)
            val p = Offset(emitter.x + dx * q, emitter.y + dy * q)
            val fade = (1f - i / 8f) * sin(pe.coerceIn(0f, 1f) * pi).coerceAtLeast(0.15f)
            drawCircle(color.copy(alpha = 0.6f * fade), radius = (5f - 0.45f * i) * u, center = p)
        }
        val head = Offset(emitter.x + dx * pe, emitter.y + dy * pe)
        drawCircle(
            Brush.radialGradient(listOf(Color.White.copy(alpha = 0.95f), color.copy(alpha = 0.5f), Color.Transparent), center = head, radius = 12f * u),
            radius = 12f * u,
            center = head
        )
    }

    // ================= СМАРТФОН (псевдо-3D) =================
    // секунды с момента касания волной телефона
    val rs = (ms - SOTA_RECV_MS) / 1000f
    // экран: быстро загорается, ~2 с держит название оператора, затем плавно гаснет до следующего приёма
    val scr = when {
        rs < 0f -> 0f
        rs < 0.30f -> smooth01(rs / 0.30f)
        rs < 2.0f -> 1f
        rs < 3.5f -> 1f - smooth01((rs - 2.0f) / 1.5f)
        else -> 0f
    }
    // дрожание: затухающая вибрация сразу после касания (~1 с)
    val shk = if (rs < 0f || rs > 2.0f) 0f else exp(-rs * 1.6f) * (1f - smooth01((rs - 1.6f) / 0.4f))
    val shakeX = (sin(rs * 118f) * 6.5f + sin(rs * 53f) * 2.0f) * u * shk
    val shakeY = cos(rs * 97f) * 4.2f * u * shk
    val wobble = sin(rs * 74f) * 7.5f * shk

    translate(px, py) {
        // ореол
        drawCircle(pc.halo, ph * 0.85f, Offset.Zero, alpha = (0.10f + 0.45f * g).coerceIn(0f, 1f))
        // задние дуги объёмных волн приёма (за корпусом)
        drawRecvRings(pc, t, false)
    }
    // кольцо «приёма» на телефоне
    val rt = ((t - 0.54f) / 0.32f)
    if (rt in 0f..1f) {
        drawCircle(glassCyan.copy(alpha = 0.7f * (1f - rt)), radius = (10f + 0.38f * ph / u * smooth01(rt)) * u, center = target, style = pc.ringThin)
    }
    // «вибро-дуги» по бокам телефона на время дрожания
    if (shk > 0.02f) {
        for (sideIdx in 0..1) {
            val side = if (sideIdx == 0) -1 else 1
            for (i in 1..3) {
                val rr = pw * (0.14f + 0.12f * i)
                val cX = px + side * pw * 0.60f + shakeX
                val cY = py + shakeY
                drawArc(
                    glassCyan.copy(alpha = 0.75f * shk / i),
                    if (side > 0) -38f else 142f, 76f, false,
                    Offset(cX - rr, cY - rr), Size(rr * 2f, rr * 2f),
                    style = pc.ringThin
                )
            }
        }
    }

    translate(px + shakeX, py + shakeY) {
        rotate(-7f + wobble, pivot = Offset.Zero) {
            drawPhone3D(pc, level, color, ms, scr, rs)
        }
    }
    // передние дуги волн приёма (поверх корпуса)
    translate(px, py) { drawRecvRings(pc, t, true) }

    // ================= ОТВЕТНЫЙ ИМПУЛЬС ТЕЛЕФОНА → ЭФИР =================
    if (rm in 0f..1f) {
        val rc = Color(0xFF00FF9D)
        val ro = Offset(px - pw * 0.18f, py - ph * 0.30f)
        val aim = Offset(tx + bw * 1.1f, topY + (ground - topY) * 0.32f)
        val rdx = aim.x - ro.x
        val rdy = aim.y - ro.y
        val rdist = sqrt(rdx * rdx + rdy * rdy)
        val rAng = atan2(rdy, rdx) * 180f / pi
        // вспышка в точке отправки
        val burst = (1f - rm / 0.22f).coerceAtLeast(0f)
        if (burst > 0f) {
            drawCircle(
                Brush.radialGradient(listOf(rc.copy(alpha = 0.75f * burst), Color.Transparent), center = ro, radius = 26f * u),
                radius = 26f * u,
                center = ro
            )
        }
        for (k in 0..3) {
            val e = smooth01((rm - k * 0.10f) / 0.72f)
            if (e <= 0f || e >= 1f) continue
            val r = 8f * u + (rdist * 0.96f - 8f * u) * e
            val a = sin(e * pi).let { it * sqrt(it) } * (1f - k * 0.15f)
            val sweep = 78f - 14f * e
            // полное мягкое кольцо-эхо
            drawCircle(rc.copy(alpha = 0.16f * a), r, ro, style = Stroke(1.2f * u))
            rotate(rAng, pivot = ro) {
                val tl = Offset(ro.x - r, ro.y - r)
                val sz = Size(r * 2f, r * 2f)
                drawArc(rc.copy(alpha = 0.12f * a), -sweep / 2f, sweep, false, tl, sz, style = Stroke(15f * u, cap = StrokeCap.Round))
                drawArc(rc.copy(alpha = 0.30f * a), -sweep / 2f, sweep, false, tl, sz, style = Stroke(6f * u, cap = StrokeCap.Round))
                drawArc(Color.White.copy(alpha = 0.60f * a), -sweep / 2f, sweep, false, tl, sz, style = Stroke(1.8f * u, cap = StrokeCap.Round))
            }
        }
        // светящийся «пакет» с хвостом летит к вышке
        val pe = smooth01(rm / 0.78f)
        if (rm < 0.82f) {
            for (i in 0..6) {
                val q = (pe - i * 0.022f).coerceAtLeast(0f)
                val p = Offset(ro.x + rdx * q, ro.y + rdy * q)
                val fade = (1f - i / 7f) * sin(pe.coerceIn(0f, 1f) * pi).coerceAtLeast(0.15f)
                drawCircle(rc.copy(alpha = 0.55f * fade), radius = (4.5f - 0.45f * i) * u, center = p)
            }
            val head = Offset(ro.x + rdx * pe, ro.y + rdy * pe)
            drawCircle(
                Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f), rc.copy(alpha = 0.45f), Color.Transparent), center = head, radius = 11f * u),
                radius = 11f * u,
                center = head
            )
        }
    }
}

/** Небольшой помощник: подмешивает цвет неона в белый core волны (чтобы край не был «стерильно белым»). */
private fun Color.compositeOverColor(base: Color, a: Float): Color =
    androidx.compose.ui.graphics.lerp(this, base, 0.35f).copy(alpha = (alpha * (0.6f + 0.4f * a)).coerceIn(0f, 1f))
