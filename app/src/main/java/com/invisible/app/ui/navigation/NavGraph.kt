package com.invisible.app.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgs
import com.invisible.app.ui.screens.BluetoothScreen
import com.invisible.app.ui.screens.CellularScreen
import com.invisible.app.ui.screens.DeviceScreen
import com.invisible.app.ui.screens.GpsSonarScreen
import com.invisible.app.ui.screens.HomeScreen
import com.invisible.app.ui.screens.WifiRadarScreen
import com.invisible.app.ui.theme.BgVoid
import com.invisible.app.ui.theme.InvisibleTheme

sealed class Screen(val route: String) {
    object Home : Screen("home")
    object Device : Screen("device")
    object WifiRadar : Screen("wifi_radar")
    object Bluetooth : Screen("bluetooth")
    object GpsSonar : Screen("gps_sonar")
    object Cellular : Screen("cellular")
}

@Composable
fun AppNavGraph() {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = Screen.Home.route
    ) {
        composable(Screen.Home.route) {
            HomeScreen(onNavigate = { route ->
                navController.navigate(route)
            })
        }
        composable(Screen.Device.route) {
            DeviceScreen()
        }
        composable(Screen.WifiRadar.route) {
            WifiRadarScreen()
        }
        composable(Screen.Bluetooth.route) {
            BluetoothScreen()
        }
        composable(Screen.GpsSonar.route) {
            GpsSonarScreen()
        }
        composable(Screen.Cellular.route) {
            CellularScreen()
        }
    }

    BackHandler {
        if (navController.currentBackStackEntry?.destination?.route == Screen.Home.route) {
            // Do nothing on home — back is disabled on home per requirements
        } else {
            navController.popBackStack()
        }
    }
}
