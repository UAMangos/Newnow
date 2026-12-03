package com.invisible.app.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.invisible.app.ui.screens.BluetoothScreen
import com.invisible.app.ui.screens.CellularScreen
import com.invisible.app.ui.screens.DeviceScreen
import com.invisible.app.ui.screens.GpsSonarScreen
import com.invisible.app.ui.screens.HomeScreen
import com.invisible.app.ui.screens.MailScreen
import com.invisible.app.ui.screens.SettingsScreen
import com.invisible.app.ui.screens.WeatherScreen
import com.invisible.app.ui.screens.WifiLanScreen
import com.invisible.app.ui.screens.WifiRadarScreen
import com.invisible.app.ui.screens.WifiScanScreen

@Composable
fun AppNavGraph() {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = "home",
        enterTransition = { fadeIn(tween(380)) + scaleIn(tween(380), initialScale = 0.88f) },
        exitTransition = { fadeOut(tween(280)) + scaleOut(tween(280), targetScale = 1.10f) },
        popEnterTransition = { fadeIn(tween(380)) + scaleIn(tween(380), initialScale = 1.10f) },
        popExitTransition = { fadeOut(tween(280)) + scaleOut(tween(280), targetScale = 0.88f) }
    ) {
        composable("home") {
            HomeScreen(onNavigate = { route -> navController.navigate(route) })
        }
        composable("device") { DeviceScreen(onBack = { navController.popBackStack() }) }
        composable("wifi") {
            WifiRadarScreen(
                onBack = { navController.popBackStack() },
                onScan = { navController.navigate("wifi_scan") },
                onLan = { navController.navigate("wifi_lan") }
            )
        }
        composable("wifi_scan") { WifiScanScreen(onBack = { navController.popBackStack() }) }
        composable("wifi_lan") { WifiLanScreen(onBack = { navController.popBackStack() }) }
        composable("bluetooth") { BluetoothScreen(onBack = { navController.popBackStack() }) }
        composable("gps") { GpsSonarScreen(onBack = { navController.popBackStack() }) }
        composable("cellular") { CellularScreen(onBack = { navController.popBackStack() }) }
        composable("weather") { WeatherScreen(onBack = { navController.popBackStack() }) }
        composable("settings") { SettingsScreen(onBack = { navController.popBackStack() }) }
        composable("mail") {
            MailScreen(
                onBack = { navController.popBackStack() },
                onSent = { navController.popBackStack() }
            )
        }
    }
}
