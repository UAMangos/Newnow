package com.invisible.app

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.invisible.app.ui.theme.BgVoid
import com.invisible.app.ui.theme.BodyStyle
import com.invisible.app.ui.theme.InvisibleTheme
import com.invisible.app.ui.theme.NeonCyan
import com.invisible.app.ui.theme.NeonMagenta
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

@SuppressLint("CustomSplashScreen")
class SplashActivity : ComponentActivity() {

    private val fading = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            InvisibleTheme {
                SplashScreen(fading = fading.value)
            }
        }

        lifecycleScope.launch {
            delay(4400)          // 4.4 с заставка
            fading.value = true  // 0.6 с плавное затухание
            delay(600)
            startActivity(Intent(this@SplashActivity, MainActivity::class.java))
            finish()
        }
    }
}

/** Гауссов импульс: 1 в точке center, быстро спадает. */
private fun beat(p: Float, center: Float, width: Float): Float {
    val d = (p - center) / width
    return exp(-d * d)
}

@Composable
fun SplashScreen(fading: Boolean) {
    // Сердцебиение: два быстрых удара и пауза, цикл 1.4 с
    val t = rememberInfiniteTransition(label = "heart")
    val phase by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
        label = "heartPhase"
    )
    val spin by t.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(16000, easing = LinearEasing), RepeatMode.Restart),
        label = "spin"
    )
    val screenAlpha by animateFloatAsState(
        targetValue = if (fading) 0f else 1f,
        animationSpec = tween(600),
        label = "fade"
    )

    // Точки равномерно по кругу (спираль Фибоначчи) и линии между соседями
    val pointCount = 110
    val points = remember {
        List(pointCount) { i ->
            val r = sqrt((i + 0.5f) / pointCount)
            val a = i * 2.3999632f
            Offset(r * cos(a), r * sin(a))
        }
    }
    val edges = remember {
        val list = ArrayList<Pair<Int, Int>>()
        for (i in 0 until pointCount) {
            for (j in i + 1 until pointCount) {
                val dx = points[i].x - points[j].x
                val dy = points[i].y - points[j].y
                if (dx * dx + dy * dy < 0.0841f) list.add(Pair(i, j)) // расстояние < 0.29
            }
        }
        list
    }

    val b1 = beat(phase, 0.10f, 0.045f)
    val b2 = beat(phase, 0.27f, 0.045f)
    val intensity = maxOf(b1, 0.8f * b2)
    val scale = 1f + 0.13f * b1 + 0.09f * b2

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgVoid)
            .alpha(screenAlpha),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height * 0.45f)
            val radius = size.minDimension * 0.34f * scale
            val cs = cos(spin)
            val sn = sin(spin)

            fun pos(i: Int): Offset {
                val p = points[i]
                val x = p.x * cs - p.y * sn
                val y = p.x * sn + p.y * cs
                return Offset(c.x + x * radius, c.y + y * radius)
            }

            // свечение шара
            drawCircle(NeonCyan.copy(alpha = 0.05f + 0.10f * intensity), radius * 1.25f, c)
            drawCircle(NeonCyan.copy(alpha = 0.10f + 0.20f * intensity), radius * 1.02f, c, style = Stroke(10.dp.toPx()))
            drawCircle(NeonCyan.copy(alpha = 0.55f + 0.40f * intensity), radius * 1.02f, c, style = Stroke(2.dp.toPx()))

            // линии
            for ((i, j) in edges) {
                drawLine(
                    color = NeonMagenta.copy(alpha = 0.30f + 0.45f * intensity),
                    start = pos(i),
                    end = pos(j),
                    strokeWidth = 1.2.dp.toPx()
                )
            }
            // точки со свечением
            for (i in 0 until pointCount) {
                val p = pos(i)
                drawCircle(NeonCyan.copy(alpha = 0.18f + 0.25f * intensity), 6.dp.toPx() * scale, p)
                drawCircle(NeonCyan, 2.4.dp.toPx() * scale, p)
            }
        }
        Text(
            text = "INVISIBLE",
            style = BodyStyle.copy(color = NeonCyan, fontSize = 22.sp, letterSpacing = 8.sp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 64.dp)
        )
    }
}
