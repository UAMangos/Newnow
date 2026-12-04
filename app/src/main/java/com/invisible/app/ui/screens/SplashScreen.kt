package com.invisible.app.ui.screens

import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Path as AndroidPath
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.invisible.app.AppLifecycle
import com.invisible.app.audio.AudioEngine
import com.invisible.app.ui.components.NeonBackground
import com.invisible.app.ui.components.NeonCanvas
import com.invisible.app.ui.theme.neonColor
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint

private const val SPHERE_POINTS = 220
/** Такт музыки заставки: 100 уд/мин (совпадает с SPLASH_BEAT_SEC в AudioEngine). */
private const val BEAT_S = 0.6f
private const val SPLASH_TOTAL_S = 60f
private const val SKIP_AFTER_S = 7f          // полоса заполняется ровно за 7 секунд
private const val SOUND_FADE_MS = 1800L
private const val TWO_PI = (2.0 * PI).toFloat()

/** Линии между соседними точками шара (каркас). */
private const val SHOW_SPHERE_LINES = true

private const val LINE_BINS = 6        // линии каркаса рисуются пакетами по глубине: 6 вызовов вместо ~1300
private const val RING_COUNT = 4       // орбиты «атома» (они прецессируют и покачиваются)
private const val RING_SEGS = 72
private const val TRAIL = 9            // длина хвоста электрона
private const val PAL = 8              // ступени палитры «ядро → оболочка» для точек
private const val DUST = 34            // искры, летящие по орбитам вокруг шара
private const val RAYS = 28            // лучи-корона вокруг обода, вспыхивают на ударах
private const val BOLTS = 4            // молнии из ядра к поверхности на ударах
private const val BOLT_SEG = 7
private const val FLAMES = 14             // нежные неоновые языки пламени по краю шара
private const val PLASMA_FULL_S = 30f     // за сколько секунд шар полностью становится плазменным
private const val PLASMA_ARCS = 14        // сколько плазменных нитей в полностью плазменном шаре
private const val ARC_SEG = 8
private const val ARC_BRANCH = 3

private fun hash01(i: Int): Float {
    val v = sin(i * 12.9898f) * 43758.547f
    return v - floor(v)
}

private fun beat(p: Float, center: Float, width: Float): Float {
    val d = (p - center) / width
    return exp(-d * d)
}

/** Прогресс ударной волны: 0..1 в течение 'life' после удара, иначе -1. */
private fun waveProgress(phase: Float, hit: Float, life: Float): Float {
    val age = ((phase - hit) % 1f + 1f) % 1f
    return if (age < life) age / life else -1f
}

// ============================================================================
//  Графические ресурсы: создаются ОДИН раз (remember), в кадре ничего не аллоцируется
//  кроме одного LinearGradient на кадр. Мягкие свечения — это маски ALPHA_8:
//  рисуются через drawBitmap(Matrix) и красятся цветом Paint, без Brush.radialGradient в циклах.
// ============================================================================

private fun radialMask(size: Int, stops: FloatArray, alphas: FloatArray): Bitmap {
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val cv = AndroidCanvas(bmp)
    val p = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
    val colors = IntArray(alphas.size) { ((alphas[it] * 255f).toInt() shl 24) or 0xFFFFFF }
    p.shader = RadialGradient(size / 2f, size / 2f, size / 2f, colors, stops, Shader.TileMode.CLAMP)
    cv.drawRect(0f, 0f, size.toFloat(), size.toFloat(), p)
    val a8 = bmp.extractAlpha()
    bmp.recycle()
    return a8
}

/** Терминатор: тень нарастает от освещённого верхнего-левого края к нижнему-правому, внутри диска. */
private fun terminatorMask(size: Int): Bitmap {
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val cv = AndroidCanvas(bmp)
    val half = size / 2f
    val clip = AndroidPath().apply { addCircle(half, half, half - 1f, AndroidPath.Direction.CW) }
    cv.clipPath(clip)
    val p = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
    p.shader = RadialGradient(
        size * 0.36f, size * 0.32f, size * 1.0f,
        intArrayOf(0x00FFFFFF, 0x00FFFFFF, 0xB0FFFFFF.toInt(), 0xFFFFFFFF.toInt()),
        floatArrayOf(0f, 0.42f, 0.80f, 1f),
        Shader.TileMode.CLAMP
    )
    cv.drawRect(0f, 0f, size.toFloat(), size.toFloat(), p)
    val a8 = bmp.extractAlpha()
    bmp.recycle()
    return a8
}

private class SplashGfx(private val edgeA: IntArray, private val edgeB: IntArray) {
    // спрайты-маски
    val glow = radialMask(128, floatArrayOf(0f, 0.30f, 0.55f, 0.78f, 1f), floatArrayOf(1f, 0.80f, 0.38f, 0.10f, 0f))
    val dot = radialMask(64, floatArrayOf(0f, 0.55f, 1f), floatArrayOf(1f, 0.95f, 0f))
    // стеклянная оболочка: прозрачная в центре, плотнее к краю (эффект Френеля)
    val body = radialMask(256, floatArrayOf(0f, 0.62f, 0.90f, 0.97f, 1f), floatArrayOf(0.05f, 0.10f, 0.42f, 0.78f, 0f))
    val shade = terminatorMask(256)
    val spec = radialMask(128, floatArrayOf(0f, 0.35f, 1f), floatArrayOf(1f, 0.35f, 0f))

    val bmpPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.FILTER_BITMAP_FLAG)
    val linePaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        style = AndroidPaint.Style.STROKE
        strokeCap = AndroidPaint.Cap.ROUND
    }
    val m = Matrix()

    // точки сферы (спираль Фибоначчи)
    val baseX = FloatArray(SPHERE_POINTS)
    val baseY = FloatArray(SPHERE_POINTS)
    val baseZ = FloatArray(SPHERE_POINTS)
    val px = FloatArray(SPHERE_POINTS)
    val py = FloatArray(SPHERE_POINTS)
    val pd = FloatArray(SPHERE_POINTS)
    val order = IntArray(SPHERE_POINTS) { it }

    // каркас, разложенный по корзинам глубины
    val binBuf = Array(LINE_BINS) { FloatArray(edgeA.size * 4) }
    val binCnt = IntArray(LINE_BINS)

    // орбиты и электроны
    // наклон и поворот колец меняются во времени (прецессия): пересчитываются раз в кадр в project()
    private val rxC = FloatArray(RING_COUNT) { 0.47f }
    private val rxS = FloatArray(RING_COUNT) { 0.88f }
    private val rzC = FloatArray(RING_COUNT) { 1f }
    private val rzS = FloatArray(RING_COUNT) { 0f }
    val backBuf = FloatArray(RING_COUNT * RING_SEGS * 4)
    val frontBuf = FloatArray(RING_COUNT * RING_SEGS * 4)
    var backN = 0
    var frontN = 0
    private val ringX = FloatArray(RING_COUNT * (RING_SEGS + 1))
    private val ringY = FloatArray(RING_COUNT * (RING_SEGS + 1))
    private val ringZ = FloatArray(RING_COUNT * (RING_SEGS + 1))
    val ex = FloatArray(RING_COUNT * TRAIL)
    val ey = FloatArray(RING_COUNT * TRAIL)
    val ez = FloatArray(RING_COUNT * TRAIL)
    private val ringSpeed = floatArrayOf(1.9f, -1.5f, 2.3f, -2.0f)
    private val ringPhase = floatArrayOf(0f, 2.1f, 4.2f, 5.5f)

    // волна на поверхности: угол каждой точки вокруг оси
    private val baseAng = FloatArray(SPHERE_POINTS)

    // искры-«пыль» на наклонных орбитах вокруг шара
    private val dustA = FloatArray(DUST)
    private val dustW = FloatArray(DUST)
    private val dustR = FloatArray(DUST)
    private val dustT = FloatArray(DUST)
    val dustTw = FloatArray(DUST)
    val dustS = FloatArray(DUST)
    val dx = FloatArray(DUST)
    val dy = FloatArray(DUST)
    val dz = FloatArray(DUST)

    // лучи-корона и молнии
    val rayBuf = FloatArray(RAYS * 4)
    val boltBuf = FloatArray(BOLTS * BOLT_SEG * 4)
    val arcBuf = FloatArray(PLASMA_ARCS * (ARC_SEG + ARC_BRANCH) * 4)

    val palette = IntArray(PAL)
    var lineShader: LinearGradient? = null
    var lastT = -1f
    var musicT = -1f
    var musicK = 1f   // 1 = музыка играет, 0 = тишина (шар дышит сам)

    // текущее преобразование
    private var cs = 1f
    private var sn = 0f
    private var ct = 1f
    private var st = 0f
    private var cx = 0f
    private var cy = 0f
    private var ox = 0f
    private var oy = 0f
    private var oz = 0f
    private val tmp = FloatArray(3)

    init {
        for (i in 0 until SPHERE_POINTS) {
            val y = 1f - 2f * (i + 0.5f) / SPHERE_POINTS
            val r = sqrt(1f - y * y)
            val th = i * 2.3999632f
            baseX[i] = cos(th) * r
            baseY[i] = y
            baseZ[i] = sin(th) * r
            baseAng[i] = atan2(baseZ[i], baseX[i])
        }
        val rnd = Random(5)
        for (i in 0 until DUST) {
            dustA[i] = rnd.nextFloat() * TWO_PI
            dustW[i] = (0.25f + rnd.nextFloat() * 0.45f) * (if (rnd.nextBoolean()) 1f else -1f)
            dustR[i] = 1.30f + rnd.nextFloat() * 0.30f
            dustT[i] = (rnd.nextFloat() - 0.5f) * 1.7f
            dustTw[i] = 1.5f + rnd.nextFloat() * 3.5f
            dustS[i] = 1.0f + rnd.nextFloat() * 1.8f
        }
    }

    private fun tf(x: Float, y: Float, z: Float, r: Float) {
        val x1 = x * cs + z * sn
        val z1 = -x * sn + z * cs
        val y2 = y * ct - z1 * st
        val z2 = y * st + z1 * ct
        val persp = 1f / (1.05f - z2 * 0.32f)
        ox = cx + x1 * r * persp
        oy = cy + y2 * r * persp
        oz = z2
    }

    private fun ringPoint(k: Int, phi: Float) {
        val x0 = cos(phi)
        val y0 = sin(phi)
        val y1 = y0 * rxC[k]
        val z1 = y0 * rxS[k]
        tmp[0] = x0 * rzC[k] - y1 * rzS[k]
        tmp[1] = x0 * rzS[k] + y1 * rzC[k]
        tmp[2] = z1
    }

    /** Все расчёты кадра: один раз на кадр, затем используются и слоем свечения, и основным слоем. */
    fun project(
        t: Float, cx0: Float, cy0: Float, radius: Float, spin: Float, tilt: Float, ringR: Float,
        coreC: Int, shellC: Int, intensity: Float
    ) {
        cx = cx0
        cy = cy0
        cs = cos(spin)
        sn = sin(spin)
        ct = cos(tilt)
        st = sin(tilt)

        // палитра «ядро → оболочка» (RGB без альфы)
        val cr = (coreC shr 16) and 0xFF
        val cg = (coreC shr 8) and 0xFF
        val cb = coreC and 0xFF
        val sr = (shellC shr 16) and 0xFF
        val sg = (shellC shr 8) and 0xFF
        val sb = shellC and 0xFF
        for (k in 0 until PAL) {
            val f = k / (PAL - 1f)
            val r = (cr + (sr - cr) * f).toInt()
            val g = (cg + (sg - cg) * f).toInt()
            val b = (cb + (sb - cb) * f).toInt()
            palette[k] = (r shl 16) or (g shl 8) or b
        }
        lineShader = LinearGradient(0f, cy - radius, 0f, cy + radius, coreC, shellC, Shader.TileMode.CLAMP)

        // прецессия орбит: наклон «дышит», плоскости медленно вращаются в разные стороны
        for (k in 0 until RING_COUNT) {
            val tiltK = 1.08f + 0.22f * sin(t * 0.55f + k * 1.7f)
            val rotK = k * PI.toFloat() / RING_COUNT * 1.33f + t * (0.12f + 0.05f * k) * (if (k % 2 == 0) 1f else -1f)
            rxC[k] = cos(tiltK)
            rxS[k] = sin(tiltK)
            rzC[k] = cos(rotK)
            rzS[k] = sin(rotK)
        }

        // точки: по поверхности шара бегут две волны (вдоль оси и вокруг неё), на ударах размах больше
        val waveAmp = 0.030f + 0.055f * intensity
        for (i in 0 until SPHERE_POINTS) {
            val wv = sin(baseY[i] * 5.2f - t * 2.4f) * 0.6f + sin(baseAng[i] * 3f + t * 1.7f + baseY[i] * 2f) * 0.4f
            tf(baseX[i], baseY[i], baseZ[i], radius * (1f + waveAmp * wv))
            px[i] = ox
            py[i] = oy
            pd[i] = (oz + 1f) / 2f
        }
        // сортировка «дальние → ближние»: между кадрами почти отсортировано, вставки дёшевы
        for (i in 1 until SPHERE_POINTS) {
            val k = order[i]
            val v = pd[k]
            var j = i - 1
            while (j >= 0 && pd[order[j]] > v) {
                order[j + 1] = order[j]
                j--
            }
            order[j + 1] = k
        }

        // каркас по корзинам глубины
        java.util.Arrays.fill(binCnt, 0)
        for (e in edgeA.indices) {
            val a = edgeA[e]
            val b = edgeB[e]
            val d = (pd[a] + pd[b]) * 0.5f
            val bi = (d * LINE_BINS).toInt().coerceIn(0, LINE_BINS - 1)
            val arr = binBuf[bi]
            val n = binCnt[bi]
            arr[n] = px[a]
            arr[n + 1] = py[a]
            arr[n + 2] = px[b]
            arr[n + 3] = py[b]
            binCnt[bi] = n + 4
        }

        // орбиты: проекция и разделение на заднюю и переднюю половины
        for (k in 0 until RING_COUNT) {
            for (s in 0..RING_SEGS) {
                ringPoint(k, s * TWO_PI / RING_SEGS)
                tf(tmp[0], tmp[1], tmp[2], ringR)
                val idx = k * (RING_SEGS + 1) + s
                ringX[idx] = ox
                ringY[idx] = oy
                ringZ[idx] = oz
            }
        }
        backN = 0
        frontN = 0
        for (k in 0 until RING_COUNT) {
            for (s in 0 until RING_SEGS) {
                val i0 = k * (RING_SEGS + 1) + s
                val i1 = i0 + 1
                val front = (ringZ[i0] + ringZ[i1]) > 0f
                val arr = if (front) frontBuf else backBuf
                val n = if (front) frontN else backN
                arr[n] = ringX[i0]
                arr[n + 1] = ringY[i0]
                arr[n + 2] = ringX[i1]
                arr[n + 3] = ringY[i1]
                if (front) frontN = n + 4 else backN = n + 4
            }
        }

        // электроны с хвостами
        for (k in 0 until RING_COUNT) {
            for (j in 0 until TRAIL) {
                val dir = if (ringSpeed[k] >= 0f) 1f else -1f
                ringPoint(k, ringSpeed[k] * t + ringPhase[k] - dir * j * 0.13f)
                tf(tmp[0], tmp[1], tmp[2], ringR)
                val idx = k * TRAIL + j
                ex[idx] = ox
                ey[idx] = oy
                ez[idx] = oz
            }
        }

        // искры на наклонных эллиптических орбитах (плоскость слегка качается)
        for (i in 0 until DUST) {
            val a = dustA[i] + t * dustW[i]
            val rr = dustR[i] * (1f + 0.05f * sin(t * 1.3f + i))
            val x0 = cos(a) * rr
            val z0 = sin(a) * rr * 0.55f
            val ti = dustT[i] + 0.15f * sin(t * 0.5f + i)
            val y1 = -z0 * sin(ti)
            val z1 = z0 * cos(ti)
            tf(x0, y1, z1, radius)
            dx[i] = ox
            dy[i] = oy
            dz[i] = oz
        }
    }

    // ---- рисование спрайтов ----

    fun sprite(cv: AndroidCanvas, bmp: Bitmap, x: Float, y: Float, rx: Float, ry: Float, argb: Int) {
        m.setScale(2f * rx / bmp.width, 2f * ry / bmp.height)
        m.postTranslate(x - rx, y - ry)
        bmpPaint.color = argb
        cv.drawBitmap(bmp, m, bmpPaint)
    }

    fun sprite(cv: AndroidCanvas, bmp: Bitmap, x: Float, y: Float, r: Float, argb: Int) =
        sprite(cv, bmp, x, y, r, r, argb)
}

private fun argb(rgb: Int, a: Float): Int =
    ((a.coerceIn(0f, 1f) * 255f).toInt() shl 24) or (rgb and 0xFFFFFF)

private val neonHsv = FloatArray(3)

/** Три цвета шара: розово-пурпурный, фиолетовый и циан; переходы плавные, по кругу. */
private val TRI = arrayOf(Color(0xFFFF2BD6), Color(0xFF8F3DFF), Color(0xFF00CFFF))

private fun triColor(x: Float): Color {
    val v = (x - floor(x)) * 3f
    val i = v.toInt().coerceIn(0, 2)
    val f = v - i
    val sm = f * f * (3f - 2f * f)
    return lerp(TRI[i], TRI[(i + 1) % 3], sm)
}

/**
 * Осветление без белого: цвет становится ярче, но остаётся насыщенным неоновым
 * (насыщенность не опускается ниже ~0.6, поэтому «белых» засветов нет).
 */
private fun mixWhite(rgb: Int, f: Float): Int {
    val k = f.coerceIn(0f, 1f) * 0.6f
    android.graphics.Color.colorToHSV(rgb or (0xFF shl 24), neonHsv)
    neonHsv[1] = (neonHsv[1] * (1f - 0.20f * k)).coerceAtLeast(minOf(neonHsv[1], 0.75f))
    neonHsv[2] = neonHsv[2] + (0.92f - neonHsv[2]).coerceAtLeast(0f) * k
    return android.graphics.Color.HSVToColor(neonHsv) and 0xFFFFFF
}

/**
 * Заставка до 60 секунд. Вращающийся объёмный шар-атом: стеклянная оболочка с эффектом Френеля,
 * терминатор (светотень), блик, каркас из точек и линий, светящееся ядро и три орбиты с электронами.
 * Два удара сердца, дыхание, плавные волны. Внизу тонкая (2.5 dp) неоновая полоса загрузки: заполняется
 * ровно за 7 секунд, затем красиво пульсирует; нажатие в любом месте переводит на главный экран
 * (и запускает его музыку).
 *
 * Оптимизация отрисовки:
 *  - всё статичное (точки, рёбра, спрайты, буферы) создаётся один раз в remember;
 *  - в кадре нет Brush.radialGradient и Path в циклах по точкам: мягкие свечения — это готовые маски ALPHA_8,
 *    рисуемые через drawBitmap(Matrix), а ~1300 линий каркаса уходят в 6 пакетных вызовов drawLines;
 *  - проекция/сортировка/раскладка по корзинам считаются один раз на кадр, хотя слой рисуется дважды (свечение и основа);
 *  - время хранится в mutableFloatStateOf (без боксинга) и читается только на этапе рисования: рекомпозиций нет.
 * Все анимации идут от единого покадрового времени (withFrameNanos), поэтому ход синхронизирован
 * с частотой дисплея (60/90/120 Гц) и не имеет «скачков».
 */
@Composable
fun SplashScreen(idle: Boolean = false, onFinished: () -> Unit) {
    var time by remember { mutableFloatStateOf(0f) }
    var done by remember { mutableStateOf(false) }
    // в режиме «экранной заставки» (после минуты бездействия) нажать можно сразу и полосы загрузки нет
    var canSkip by remember { mutableStateOf(idle) }
    val onFinishedState by rememberUpdatedState(onFinished)

    // защита от двойного вызова (тап + конец таймера)
    val finish: () -> Unit = {
        if (!done) {
            done = true
            AudioEngine.fadeOutSplash(SOUND_FADE_MS)
            if (!idle) AudioEngine.playHomeMusic() // главный экран: тихий джаз (повторный запуск безвреден)
            onFinishedState()
        }
    }

    // Музыка заставки: стартует с экраном и заново запускается, если приложение вернулось из фона
    val resumes = AppLifecycle.resumeCount
    LaunchedEffect(resumes) {
        AudioEngine.setSplashMusicEnabled(true) // музыка запуска всегда включена
        AudioEngine.playSplashMusic()
    }
    DisposableEffect(Unit) { onDispose { AudioEngine.stopSplashMusic() } }

    // единое покадровое время: всё в анимации идёт от него, поэтому ход ровный на любой частоте экрана
    LaunchedEffect(Unit) {
        var start = -1L
        while (!done) {
            var timeUp = false
            withFrameNanos { now ->
                if (start < 0L) start = now
                val t = (now - start) / 1_000_000_000f
                time = t
                if (!canSkip && t >= SKIP_AFTER_S) canSkip = true
                if (!idle && t >= SPLASH_TOTAL_S) timeUp = true
            }
            if (timeUp) finish()
        }
    }

    // Графика создаётся один раз: связи между ближайшими точками считаются заранее
    val gfx = remember {
        val tmpPts = FloatArray(SPHERE_POINTS * 3)
        for (i in 0 until SPHERE_POINTS) {
            val y = 1f - 2f * (i + 0.5f) / SPHERE_POINTS
            val r = sqrt(1f - y * y)
            val th = i * 2.3999632f
            tmpPts[i * 3] = cos(th) * r
            tmpPts[i * 3 + 1] = y
            tmpPts[i * 3 + 2] = sin(th) * r
        }
        val ea = ArrayList<Int>()
        val eb = ArrayList<Int>()
        for (i in 0 until SPHERE_POINTS) {
            for (j in i + 1 until SPHERE_POINTS) {
                val dx = tmpPts[i * 3] - tmpPts[j * 3]
                val dy = tmpPts[i * 3 + 1] - tmpPts[j * 3 + 1]
                val dz = tmpPts[i * 3 + 2] - tmpPts[j * 3 + 2]
                if (dx * dx + dy * dy + dz * dz < 0.165f) {
                    ea.add(i)
                    eb.add(j)
                }
            }
        }
        SplashGfx(ea.toIntArray(), eb.toIntArray())
    }

    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(canSkip) {
                if (canSkip) detectTapGestures { finish() }
            }
    ) {
        NeonBackground(grid = false) // без сетки и горизонта под шаром

        // withGlow = false: без полноэкранного размытия (оно перерисовывалось каждый кадр и давало фризы);
        // свечение рисуют готовые маски-спрайты
        NeonCanvas(Modifier.fillMaxSize(), 20.dp, withGlow = false) { glow ->
            val t = time
            val u = 1.dp.toPx()

            // --- фазы, все непрерывные (синусоиды / пилы без разрывов) ---
            val phase = (t / BEAT_S) % 1f   // 0..1 внутри одной доли музыки
            val spin = (t / 14f % 1f) * TWO_PI + 0.30f * sin(t * 0.6f)   // вращение с «качелями»
            val colorT = (t / 6f) % 1f
            val breath = 0.5f - 0.5f * cos(t / 4.2f * TWO_PI)          // 0..1, плавно туда-обратно
            val breath2 = 0.5f - 0.5f * cos(t / 6.3f * TWO_PI + 1.3f)  // медленная вторая гармоника

            // играет ли музыка: плавный коэффициент 1..0 (удары бьют только под музыку)
            if (gfx.musicT != t) {
                val dtm = if (gfx.musicT < 0f) 1f else (t - gfx.musicT).coerceIn(0f, 0.2f)
                gfx.musicT = t
                val target = if (AudioEngine.isMusicPlaying()) 1f else 0f
                gfx.musicK += (target - gfx.musicK) * (1f - exp(-dtm * 1.6f))
            }
            val mk = gfx.musicK
            val quiet = 1f - mk
            // в тишине шар сам надувается и сдувается, как плазма: две неравные медленные волны
            val pbA = 0.5f - 0.5f * cos(t / 5.2f * TWO_PI)
            val pbB = 0.5f - 0.5f * cos(t / 3.3f * TWO_PI + 0.9f)
            val pb = 0.62f * pbA + 0.38f * pbB

            val b1 = beat(phase, 0.20f, 0.100f) * mk   // бочка на каждую долю
            val b2 = beat(phase, 0.70f, 0.080f) * mk   // мягкий бас на слабой восьмой
            val intensity = maxOf(b1, 0.7f * b2, quiet * (0.20f + 0.25f * pb))
            val scale = 1f + 0.035f * breath + 0.075f * b1 + 0.04f * b2 + quiet * 0.065f * pb

            // шар парит: плавный дрейф по кругу и лёгкая «подпрыгивающая» отдача на ударах
            val c = Offset(
                size.width / 2f + size.width * 0.014f * sin(t * 0.50f),
                size.height * 0.40f + size.height * 0.011f * sin(t * 0.80f + 1f) - size.height * 0.006f * b1
            )
            val radius = size.minDimension * 0.30f * scale
            val ringR = radius * 1.24f
            val tilt = 0.42f + 0.05f * sin(t / 9f * TWO_PI) + 0.07f * sin(t * 0.9f) // покачивание оси

            // степень превращения в плазму: на первой заставке растёт со временем, на заставке после
            // бездействия шар сразу полностью плазменный (он уже «созрел» на первой заставке)
            val plasmaLin = if (idle) 1f else (t / PLASMA_FULL_S).coerceIn(0f, 1f)
            val plasma = plasmaLin * plasmaLin * (3f - 2f * plasmaLin)
            val triT = t / 12f
            val plasmaCore = triColor(triT + 0.05f)
            val plasmaShell = triColor(triT + 0.55f)
            val pcI = plasmaCore.toArgb()
            val psI = plasmaShell.toArgb()
            val core = plasmaCore
            val shell = plasmaShell
            val coreI = core.toArgb()
            val shellI = shell.toArgb()

            // все расчёты кадра: один раз (второй проход слоя пропускает)
            if (gfx.lastT != t) {
                gfx.project(t, c.x, c.y, radius, spin, tilt, ringR, coreI, shellI, intensity)
                gfx.lastT = t
            }

            val cv = drawContext.canvas.nativeCanvas
            val lp = gfx.linePaint

            // --- многослойное свечение: пять мягких слоёв-масок, каждый со своей фазой дыхания ---
            if (!glow) {
                val layers = 3
                for (k in layers - 1 downTo 0) {
                    val f = k / (layers - 1f)
                    val localBreath = (1f - f) * breath + f * breath2
                    val rad = radius * (0.85f + 2.0f * f) * (1f + 0.08f * localBreath * (f + 0.3f))
                    val col = lerp(core, shell, f).toArgb()
                    val a = (((0.30f - 0.18f * f) * (0.65f + 0.55f * localBreath) + 0.22f * intensity * (1f - 0.5f * f)) * 0.78f)
                        .coerceIn(0f, 0.6f)
                    gfx.sprite(cv, gfx.glow, c.x, c.y, rad, argb(col, a))
                }
                // тёмное стекло: центр шара глубокий индиго, свет остаётся на ободе, нитях и языках
                gfx.sprite(cv, gfx.glow, c.x, c.y, radius * 1.06f, argb(0x08031E, 0.88f))
                gfx.sprite(cv, gfx.glow, c.x, c.y, radius * 0.80f, argb(0x08031E, 0.55f))
            }

            // --- орбиты: задняя половина колец и электроны за шаром ---
            lp.shader = null
            lp.color = argb(shellI, if (glow) 0.45f else 0.26f)
            lp.strokeWidth = (if (glow) 4.5f else 1.3f) * u
            if (gfx.backN > 0) cv.drawLines(gfx.backBuf, 0, gfx.backN, lp)
            drawElectrons(cv, gfx, false, glow, u, coreI, shellI, intensity)
            if (!glow) drawDust(cv, gfx, false, u, t, coreI, shellI, intensity)

            // --- ядро атома: светящееся, бьётся вместе с сердцем ---
            val nuc = radius * (0.30f + 0.10f * b1 + 0.06f * b2 + 0.02f * breath + 0.08f * plasma)
            gfx.sprite(cv, gfx.glow, c.x, c.y, nuc * (if (glow) 1.7f else 1.0f), argb(shellI, if (glow) 0.55f else 0.60f))
            if (!glow) {
                gfx.sprite(cv, gfx.dot, c.x, c.y, nuc * (0.22f + 0.14f * plasma), argb(mixWhite(coreI, 0.25f), 0.60f))
            }

            // --- плазма: туманное свечение внутри шара и живые нити от ядра к оболочке ---
            if (!glow && plasma > 0.01f) {
                val pulseP = 0.55f + 0.45f * breath + 0.40f * intensity
                gfx.sprite(cv, gfx.glow, c.x, c.y, radius * 0.98f, argb(pcI, 0.20f * plasma * pulseP))
                gfx.sprite(cv, gfx.glow, c.x, c.y, radius * 0.60f, argb(psI, 0.22f * plasma * pulseP))
                val nArcs = (plasma * PLASMA_ARCS).toInt().coerceIn(1, PLASMA_ARCS)
                val tick = floor(t * 11f).toInt()
                var na = 0
                for (q in 0 until nArcs) {
                    val ang = TWO_PI * hash01(q * 13 + 3) + 0.9f * sin(t * (0.25f + 0.07f * (q % 5)) + q * 1.3f)
                    val ca = cos(ang)
                    val sa = sin(ang)
                    val reach = radius * (0.80f + 0.18f * hash01(q * 5 + tick / 3) + 0.06f * intensity)
                    var x0 = c.x
                    var y0 = c.y
                    var midX = c.x
                    var midY = c.y
                    for (sg in 1..ARC_SEG) {
                        val f = sg / ARC_SEG.toFloat()
                        val jit = (hash01(tick * 31 + q * 17 + sg) - 0.5f) * radius * 0.26f * sin(PI.toFloat() * f)
                        val x1 = c.x + ca * reach * f - sa * jit
                        val y1 = c.y + sa * reach * f + ca * jit
                        gfx.arcBuf[na] = x0
                        gfx.arcBuf[na + 1] = y0
                        gfx.arcBuf[na + 2] = x1
                        gfx.arcBuf[na + 3] = y1
                        na += 4
                        if (sg == ARC_SEG / 2) {
                            midX = x1
                            midY = y1
                        }
                        x0 = x1
                        y0 = y1
                    }
                    // короткое ответвление от середины нити
                    val side = if (hash01(q * 7 + 1) < 0.5f) 1f else -1f
                    val brAng = ang + side * (0.5f + 0.5f * hash01(tick + q))
                    val cb = cos(brAng)
                    val sb = sin(brAng)
                    var u0 = midX
                    var v0 = midY
                    for (sg in 1..ARC_BRANCH) {
                        val f = sg / ARC_BRANCH.toFloat()
                        val len = radius * 0.28f * f
                        val jit = (hash01(tick * 29 + q * 19 + sg + 50) - 0.5f) * radius * 0.12f
                        val u1 = midX + cb * len - sb * jit
                        val v1 = midY + sb * len + cb * jit
                        gfx.arcBuf[na] = u0
                        gfx.arcBuf[na + 1] = v0
                        gfx.arcBuf[na + 2] = u1
                        gfx.arcBuf[na + 3] = v1
                        na += 4
                        u0 = u1
                        v0 = v1
                    }
                }
                val fadeIn = (plasma * 3f).coerceIn(0f, 1f)
                lp.shader = null
                lp.strokeWidth = (4.2f + 2.2f * intensity) * u
                lp.color = argb(psI, 0.22f * fadeIn * pulseP.coerceAtMost(1.2f))
                cv.drawLines(gfx.arcBuf, 0, na, lp)
                lp.strokeWidth = 1.9f * u
                lp.color = argb(pcI, 0.70f * fadeIn)
                cv.drawLines(gfx.arcBuf, 0, na, lp)
                lp.strokeWidth = 0.9f * u
                lp.color = argb(mixWhite(pcI, 0.6f), 0.90f * fadeIn)
                cv.drawLines(gfx.arcBuf, 0, na, lp)
            }

            // --- молнии из ядра к поверхности: вспыхивают на ударах, каждый раз в новых направлениях ---
            if (!glow && b1 > 0.12f) {
                val bi = floor(t / BEAT_S).toInt()
                var nb = 0
                for (q in 0 until BOLTS) {
                    val ang = TWO_PI * hash01(bi * 7 + q)
                    val ca = cos(ang)
                    val sa = sin(ang)
                    var x0 = c.x
                    var y0 = c.y
                    for (sg in 1..BOLT_SEG) {
                        val f = sg / BOLT_SEG.toFloat()
                        val jit = (hash01(bi * 31 + q * 11 + sg) - 0.5f) * radius * 0.30f * sin(PI.toFloat() * f)
                        val x1 = c.x + ca * radius * 0.98f * f - sa * jit
                        val y1 = c.y + sa * radius * 0.98f * f + ca * jit
                        gfx.boltBuf[nb] = x0
                        gfx.boltBuf[nb + 1] = y0
                        gfx.boltBuf[nb + 2] = x1
                        gfx.boltBuf[nb + 3] = y1
                        nb += 4
                        x0 = x1
                        y0 = y1
                    }
                }
                lp.shader = null
                lp.strokeWidth = 3.4f * u
                lp.color = argb(shellI, 0.30f * b1)
                cv.drawLines(gfx.boltBuf, 0, nb, lp)
                lp.strokeWidth = 1.3f * u
                lp.color = argb(mixWhite(shellI, 0.7f), 0.85f * b1)
                cv.drawLines(gfx.boltBuf, 0, nb, lp)
            }

            // --- объём тела шара: стекло с Френелем + светотень (терминатор) ---
            if (!glow) {
                val bodyR = radius * 1.03f
                gfx.sprite(cv, gfx.body, c.x, c.y, bodyR, argb(shellI, 0.62f + 0.30f * intensity))
                gfx.sprite(cv, gfx.shade, c.x, c.y, bodyR, argb(0x000008, 0.42f))
            }

            // --- ударные волны от двух ударов ---
            val w1 = waveProgress(phase, 0.20f, 0.70f).let { if (it < 0f) it else FastOutSlowInEasing.transform(it) }
            val w2 = waveProgress(phase, 0.70f, 0.28f).let { if (it < 0f) it else FastOutSlowInEasing.transform(it) }
            if (w1 >= 0f) {
                drawCircle(
                    core.copy(alpha = (1f - w1) * (1f - w1) * (if (glow) 0.9f else 0.7f)),
                    radius * (1.0f + 1.1f * w1),
                    c,
                    style = Stroke(((if (glow) 9f else 3f) * (1f - w1) + 1f).dp.toPx())
                )
            }
            if (w2 >= 0f) {
                drawCircle(
                    shell.copy(alpha = (1f - w2) * (1f - w2) * (if (glow) 0.8f else 0.55f)),
                    radius * (1.0f + 0.8f * w2),
                    c,
                    style = Stroke(((if (glow) 7f else 2f) * (1f - w2) + 1f).dp.toPx())
                )
            }

            // --- обод шара ---
            drawCircle(
                shell.copy(alpha = if (glow) 0.8f else 0.7f + 0.3f * intensity),
                radius * 1.03f,
                c,
                style = Stroke(if (glow) 8.dp.toPx() else 1.8.dp.toPx())
            )

            // --- нежные языки пламени по краю шара: неоновые, лениво тянутся наружу и переливаются ---
            if (!glow) {
                val flameAmp = 0.55f + 0.45f * plasma + 0.5f * intensity
                for (q in 0 until FLAMES) {
                    val hq = hash01(q * 9 + 4)
                    val a0 = TWO_PI * q / FLAMES + 0.35f * sin(t * (0.20f + 0.05f * (q % 4)) + q * 2.1f) + t * 0.10f
                    val flick = 0.5f + 0.5f * sin(t * (0.9f + 0.5f * hq) + q * 1.7f)
                    val flick2 = 0.5f + 0.5f * sin(t * (1.6f + 0.7f * hq) + q * 0.6f + 1.3f)
                    val len = radius * (0.10f + 0.20f * flick * (0.6f + 0.4f * flick2)) * flameAmp
                    val sway = (0.30f + 0.25f * hq) * sin(t * (0.7f + 0.3f * hq) + q * 1.1f)
                    val fc = lerp(core, shell, 0.5f + 0.5f * sin(t * 0.45f + q * 0.8f)).toArgb()
                    val steps = 5
                    for (st in 0 until steps) {
                        val f = st / (steps - 1f)
                        val ang = a0 + sway * f * f
                        val rr = radius * 1.02f + len * f
                        val fx = c.x + cos(ang) * rr
                        val fy = c.y + sin(ang) * rr
                        val sr = radius * (0.075f - 0.052f * f) * (0.8f + 0.4f * flick)
                        val al = 0.26f * (1f - 0.75f * f) * (0.55f + 0.45f * flick) * flameAmp.coerceAtMost(1.4f)
                        val col = if (st < 2) mixWhite(fc, 0.35f) else fc
                        gfx.sprite(cv, gfx.glow, fx, fy, sr * 2.2f, argb(col, al))
                    }
                }
            }

            // --- корона: лучи расходятся от обода, на ударах вытягиваются и вспыхивают ---
            if (!glow) {
                var nr = 0
                val rot = t * 0.25f
                for (q in 0 until RAYS) {
                    val a = rot + TWO_PI * q / RAYS
                    val flick = 0.5f + 0.5f * sin(t * 3f + q * 1.9f)
                    val r1 = radius * (1.07f + 0.06f * b1)
                    val r2 = r1 + radius * (0.05f + 0.24f * b1 * (0.4f + 0.6f * flick) + 0.04f * breath + 0.10f * plasma * flick)
                    val ca = cos(a)
                    val sa = sin(a)
                    gfx.rayBuf[nr] = c.x + ca * r1
                    gfx.rayBuf[nr + 1] = c.y + sa * r1
                    gfx.rayBuf[nr + 2] = c.x + ca * r2
                    gfx.rayBuf[nr + 3] = c.y + sa * r2
                    nr += 4
                }
                lp.shader = null
                lp.strokeWidth = 1.5f * u
                lp.color = argb(shellI, 0.16f + 0.60f * b1 + 0.15f * plasma)
                cv.drawLines(gfx.rayBuf, 0, nr, lp)
            }

            // --- каркас: 6 пакетных вызовов (по глубине), градиент «ядро → оболочка» по вертикали ---
            if (SHOW_SPHERE_LINES) {
                lp.shader = gfx.lineShader
                for (bi in 0 until LINE_BINS) {
                    val n = gfx.binCnt[bi]
                    if (n == 0) continue
                    val d = (bi + 0.5f) / LINE_BINS
                    val alpha = (0.06f + 0.42f * d * d) * (0.70f + 0.40f * intensity)
                    lp.alpha = (alpha.coerceIn(0f, 1f) * 255f).toInt()
                    lp.strokeWidth = (if (glow) 3f else 0.9f) * u * (0.6f + 0.6f * d)
                    cv.drawLines(gfx.binBuf[bi], 0, n, lp)
                }
                lp.shader = null
            }

            // --- точки со свечением, от дальних к ближним (две маски на точку, без градиентов) ---
            val topY = c.y - radius
            val inv2R = 1f / (2f * radius)
            for (n in 0 until SPHERE_POINTS) {
                val i = gfx.order[n]
                val d = gfx.pd[i]
                val yf = ((gfx.py[i] - topY) * inv2R).coerceIn(0f, 1f)
                val rgb = gfx.palette[(yf * (PAL - 1) + 0.5f).toInt()]
                val r = (1.2f + 2.6f * d) * scale * (1f + 0.25f * plasma)
                if (glow) {
                    gfx.sprite(cv, gfx.glow, gfx.px[i], gfx.py[i], r * 3.2f * u, argb(rgb, 0.25f + 0.30f * d))
                } else {
                    gfx.sprite(cv, gfx.glow, gfx.px[i], gfx.py[i], r * 2.8f * u, argb(rgb, 0.28f + 0.30f * d))
                    gfx.sprite(
                        cv, gfx.dot, gfx.px[i], gfx.py[i], r * 1.15f * u,
                        argb(mixWhite(rgb, 0.55f * d + 0.2f * intensity), 0.90f)
                    )
                }
            }

            // --- орбиты: передняя половина колец и электроны перед шаром ---
            lp.shader = null
            lp.color = argb(shellI, if (glow) 0.85f else 0.80f)
            lp.strokeWidth = (if (glow) 6f else 2.0f) * u
            if (gfx.frontN > 0) cv.drawLines(gfx.frontBuf, 0, gfx.frontN, lp)
            drawElectrons(cv, gfx, true, glow, u, coreI, shellI, intensity)
            if (!glow) drawDust(cv, gfx, true, u, t, coreI, shellI, intensity)

            // --- блик сверху-слева: большой мягкий и яркая точка (объёмное стекло) ---
            if (!glow) {
                gfx.sprite(
                    cv, gfx.spec, c.x - radius * 0.38f, c.y - radius * 0.42f, radius * 0.62f,
                    argb(mixWhite(shellI, 0.5f), 0.16f + 0.10f * intensity)
                )
                gfx.sprite(
                    cv, gfx.spec, c.x - radius * 0.44f, c.y - radius * 0.50f, radius * 0.13f,
                    argb(mixWhite(shellI, 0.65f), 0.50f)
                )
            }

            // --- тонкая неоновая полоса загрузки под шаром (2.5 dp) ---
            val barW = size.width * 0.56f
            val barH = 2.5.dp.toPx()
            val bx = (size.width - barW) / 2f
            val by = max(size.height * 0.93f, c.y + radius * 1.62f)   // полоса у самого низа экрана
            val progress = (t / SKIP_AFTER_S).coerceIn(0f, 1f) // линейно: ровно 7 секунд
            val full = t >= SKIP_AFTER_S
            // после заполнения — плавная пульсация (период 1.6 с, старт с нуля без скачка)
            val pulseRaw = if (full) 0.5f - 0.5f * cos((t - SKIP_AFTER_S) / 1.6f * TWO_PI) else 0f
            val pulse = pulseRaw * pulseRaw * (3f - 2f * pulseRaw)
            val fillAlpha = if (full) 0.55f + 0.45f * pulse else 1f
            val glowBoost = if (full) 0.35f + 0.65f * pulse else 0.55f
            val bh = if (full) barH * (1f + 0.5f * pulse) else barH
            val bTop = by + barH / 2f - bh / 2f
            val corner = CornerRadius(bh / 2f, bh / 2f)

            if (!glow && !idle) {
                // трек
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.08f),
                    topLeft = Offset(bx, by),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(barH / 2f, barH / 2f)
                )
            }

            val fw = barW * progress
            if (!idle && fw > 1f) {
                val brush = Brush.horizontalGradient(
                    colors = listOf(core, shell),
                    startX = bx,
                    endX = bx + barW
                )
                if (glow) {
                    val extra = barH * 4.5f
                    drawRoundRect(
                        brush = brush,
                        topLeft = Offset(bx, by + barH / 2f - extra / 2f),
                        size = Size(fw, extra),
                        cornerRadius = CornerRadius(extra / 2f, extra / 2f),
                        alpha = (glowBoost * fillAlpha).coerceIn(0f, 1f)
                    )
                } else {
                    drawRoundRect(
                        brush = brush,
                        topLeft = Offset(bx, bTop),
                        size = Size(fw, bh),
                        cornerRadius = corner,
                        alpha = fillAlpha.coerceIn(0f, 1f)
                    )
                    // яркая «искра» на переднем крае, пока идёт загрузка (маска, без градиента)
                    if (!full) {
                        gfx.sprite(cv, gfx.glow, bx + fw, by + barH / 2f, barH * 4.2f, argb(mixWhite(shellI, 0.6f), 0.9f))
                    }
                }
            }
        }
    }
}

/** Электроны с хвостами: [front] = true рисует те, что перед шаром, иначе — за шаром. */
private fun drawElectrons(
    cv: AndroidCanvas, g: SplashGfx, front: Boolean, glow: Boolean, u: Float,
    coreI: Int, shellI: Int, intensity: Float
) {
    for (k in 0 until RING_COUNT) {
        // от хвоста к голове: голова рисуется последней
        for (j in TRAIL - 1 downTo 0) {
            val idx = k * TRAIL + j
            val z = g.ez[idx]
            if ((z >= 0f) != front) continue
            val f = 1f - j / TRAIL.toFloat()
            val depth = (z + 1f) / 2f
            val rr = (2.2f + 3.2f * f) * (0.7f + 0.3f * depth) * u
            val rgb = if (k % 2 == 0) shellI else coreI
            if (glow) {
                g.sprite(cv, g.glow, g.ex[idx], g.ey[idx], rr * 2.6f, argb(rgb, 0.55f * f))
            } else {
                g.sprite(cv, g.glow, g.ex[idx], g.ey[idx], rr * 2.4f, argb(rgb, 0.65f * f * f + 0.1f * f))
                if (j == 0) {
                    g.sprite(
                        cv, g.dot, g.ex[idx], g.ey[idx], rr * 0.9f,
                        argb(mixWhite(rgb, 0.8f), 0.95f + 0.05f * intensity)
                    )
                }
            }
        }
    }
}

/** Искры на орбитах: [front] = true рисует те, что перед шаром, иначе — за шаром. Мерцают каждая в своём ритме. */
private fun drawDust(
    cv: AndroidCanvas, g: SplashGfx, front: Boolean, u: Float, t: Float,
    coreI: Int, shellI: Int, intensity: Float
) {
    for (i in 0 until DUST) {
        val z = g.dz[i]
        if ((z >= 0f) != front) continue
        val depth = (z / 1.2f * 0.5f + 0.5f).coerceIn(0f, 1f)
        val tw = 0.5f + 0.5f * sin(t * g.dustTw[i] + i * 1.7f)
        val a = (0.20f + 0.65f * tw) * (0.45f + 0.55f * depth) * (0.85f + 0.35f * intensity)
        val rgb = if (i % 3 == 0) coreI else shellI
        val r = g.dustS[i] * (0.7f + 0.5f * depth) * u
        g.sprite(cv, g.glow, g.dx[i], g.dy[i], r * 3.2f, argb(rgb, a * 0.55f))
        g.sprite(cv, g.dot, g.dx[i], g.dy[i], r, argb(mixWhite(rgb, 0.7f), a))
    }
}
