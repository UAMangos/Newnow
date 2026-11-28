package com.invisible.app

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.invisible.app.ui.theme.BgVoid
import com.invisible.app.ui.theme.InvisibleTheme
import com.invisible.app.ui.theme.NeonCyan
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@SuppressLint("CustomSplashScreen")
class SplashActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            InvisibleTheme {
                SplashScreen()
            }
        }

        lifecycleScope.launch {
            // بالضبط 5 ثواني كما هو مطلوب
            delay(5000)
            startActivity(Intent(this@SplashActivity, MainActivity::class.java))
            finish()
        }
    }
}

@Composable
fun SplashScreen() {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.8f,
        targetValue = 1.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgVoid),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val canvasWidth = size.width
            val canvasHeight = size.height
            val center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)

            // Neon rings pulsing
            drawCircle(
                color = NeonCyan,
                radius = 100.dp.toPx() * pulse,
                center = center,
                style = Stroke(width = 2.dp.toPx()),
                alpha = 0.5f
            )

            drawCircle(
                color = NeonCyan,
                radius = 80.dp.toPx() * (pulse * 0.9f),
                center = center,
                style = Stroke(width = 1.dp.toPx()),
                alpha = 0.3f
            )
        }
    }
}
