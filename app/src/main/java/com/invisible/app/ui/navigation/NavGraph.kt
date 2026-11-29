package com.invisible.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.invisible.app.ui.screens.BluetoothScreen
import com.invisible.app.ui.screens.CellularScreen
import com.invisible.app.ui.screens.DeviceScreen
import com.invisible.app.ui.screens.GpsSonarScreen
import com.invisible.app.ui.screens.HomeScreen
import com.invisible.app.ui.screens.WifiRadarScreen

@Composable
fun AppNavGraph() {
    val navController = rememberNavController()

    NavHost(navController = navController, startDestination = "home") {
        composable("home") {
            HomeScreen(onNavigate = { route -> navController.navigate(route) })
        }
        composable("device") { DeviceScreen(onBack = { navController.popBackStack() }) }
        composable("wifi") { WifiRadarScreen(onBack = { navController.popBackStack() }) }
        composable("bluetooth") { BluetoothScreen(onBack = { navController.popBackStack() }) }
        composable("gps") { GpsSonarScreen(onBack = { navController.popBackStack() }) }
        composable("cellular") { CellularScreen(onBack = { navController.popBackStack() }) }
    }
}
