package com.invisible.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.invisible.app.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(onNavigate: (String) -> Unit) {
    var soundEnabled by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgVoid)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = "INVISIBLE", style = DisplayStyle)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(BgSurface)
                    .border(1.dp, BorderNeon, RoundedCornerShape(8.dp))
                    .clickable { soundEnabled = !soundEnabled }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = if (soundEnabled) "Звук: ВКЛ" else "Звук: ВЫКЛ",
                    style = CaptionStyle
                )
            }
        }

        // 5 Interactive Neon Tiles
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            NeonTile(title = "Мой телефон", color = NeonCyan) { onNavigate("device") }
            NeonTile(title = "Wi-Fi Радар", color = NeonMagenta) { onNavigate("wifi_radar") }
            NeonTile(title = "Bluetooth", color = NeonElectricBlue) { onNavigate("bluetooth") }
            NeonTile(title = "GPS Сонар", color = NeonGreen) { onNavigate("gps_sonar") }
            NeonTile(title = "Сотовая вышка", color = NeonAmber) { onNavigate("cellular") }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
fun NeonTile(title: String, color: Color, onClick: () -> Unit) {
    var isClicked by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val borderColor by animateColorAsState(
        targetValue = if (isClicked) NeonGreen else color,
        animationSpec = tween(durationMillis = 300),
        label = "tileBorder"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(BgSurface)
            .border(2.dp, borderColor, RoundedCornerShape(12.dp))
            .clickable {
                isClicked = true
                scope.launch {
                    delay(200)
                    isClicked = false
                    onClick()
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = title,
            style = TitleStyle,
            modifier = Modifier.padding(horizontal = 20.dp)
        )
    }
}
