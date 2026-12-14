package com.gastosapp.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.gastosapp.GastosApplication
import com.gastosapp.data.AppContainer
import com.gastosapp.ui.analytics.AnalyticsScreen
import com.gastosapp.ui.analytics.AnalyticsViewModel
import com.gastosapp.ui.home.HomeScreen
import com.gastosapp.ui.home.HomeViewModel
import com.gastosapp.ui.savings.SavingsScreen
import com.gastosapp.ui.savings.SavingsViewModel
import com.gastosapp.ui.settings.SettingsScreen
import com.gastosapp.ui.settings.SettingsViewModel
import com.gastosapp.ui.theme.GastosAppTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as GastosApplication).container

        setContent {
            GastosAppTheme {
                GastosAppScaffold(container = container)
            }
        }
    }
}

private enum class MainTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
) {
    HOME("home", "Inicio", Icons.Default.Home),
    ANALYTICS("analytics", "Análisis", Icons.Default.Analytics),
    SAVINGS("savings", "Ahorros", Icons.Default.AccountBalanceWallet),
    SETTINGS("settings", "Ajustes", Icons.Default.Settings),
}

@Composable
private fun GastosAppScaffold(container: AppContainer) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val homeViewModel: HomeViewModel = viewModel(
        factory = HomeViewModel.Factory(container.repository, container.preferences)
    )
    val analyticsViewModel: AnalyticsViewModel = viewModel(
        factory = AnalyticsViewModel.Factory(container.repository, container.preferences)
    )
    val savingsViewModel: SavingsViewModel = viewModel(
        factory = SavingsViewModel.Factory(container.repository, container.preferences)
    )
    val settingsViewModel: SettingsViewModel = viewModel(
        factory = SettingsViewModel.Factory(
            container.repository,
            container.preferences,
            container.backupManager,
        )
    )

    Scaffold(
        bottomBar = {
            NavigationBar {
                MainTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = currentRoute == tab.route,
                        onClick = {
                            navController.navigate(tab.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = MainTab.HOME.route,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable(MainTab.HOME.route) {
                HomeScreen(viewModel = homeViewModel)
            }
            composable(MainTab.ANALYTICS.route) {
                AnalyticsScreen(viewModel = analyticsViewModel)
            }
            composable(MainTab.SAVINGS.route) {
                SavingsScreen(viewModel = savingsViewModel)
            }
            composable(MainTab.SETTINGS.route) {
                SettingsScreen(viewModel = settingsViewModel)
            }
        }
    }
}
