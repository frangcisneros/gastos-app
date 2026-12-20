package com.gastosapp.ui

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import com.gastosapp.ui.settings.FeedbackActionButton
import com.gastosapp.ui.settings.FeedbackDialog
import com.gastosapp.ui.settings.SettingsScreen
import com.gastosapp.ui.settings.SettingsViewModel
import com.gastosapp.ui.settings.feedbackOutcomeMessage
import com.gastosapp.ui.theme.GastosAppTheme
import kotlinx.coroutines.launch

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
    val topBarTitle: String,
    val icon: ImageVector,
) {
    HOME("home", "Inicio", "GastosApp", Icons.Default.Home),
    ANALYTICS("analytics", "Análisis", "Análisis", Icons.Default.Analytics),
    SAVINGS("savings", "Ahorros", "Ahorros unificados", Icons.Default.AccountBalanceWallet),
    SETTINGS("settings", "Ajustes", "Ajustes", Icons.Default.Settings),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GastosAppScaffold(container: AppContainer) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val currentTab = MainTab.entries.firstOrNull { it.route == currentRoute } ?: MainTab.HOME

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
            container.feedbackRepository,
        )
    )

    val settingsState by settingsViewModel.uiState.collectAsStateWithLifecycle()
    var showFeedbackDialog by remember { mutableStateOf(false) }
    var openedFeedbackFromModal by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = currentTab.topBarTitle,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                actions = {
                    FeedbackActionButton(
                        pendingCount = settingsState.pendingFeedback.size,
                        onClick = {
                            openedFeedbackFromModal = false
                            showFeedbackDialog = true
                        },
                        modifier = Modifier.padding(end = 8.dp),
                    )
                },
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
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
                HomeScreen(
                    viewModel = homeViewModel,
                    onOpenFeedback = {
                        openedFeedbackFromModal = true
                        showFeedbackDialog = true
                    },
                )
            }
            composable(MainTab.ANALYTICS.route) {
                AnalyticsScreen(viewModel = analyticsViewModel)
            }
            composable(MainTab.SAVINGS.route) {
                SavingsScreen(viewModel = savingsViewModel)
            }
            composable(MainTab.SETTINGS.route) {
                SettingsScreen(
                    viewModel = settingsViewModel,
                    onOpenFeedback = {
                        openedFeedbackFromModal = false
                        showFeedbackDialog = true
                    },
                )
            }
        }
    }

    if (showFeedbackDialog) {
        FeedbackDialog(
            isConfigured = settingsState.isFeedbackConfigured,
            isSending = settingsState.isSendingFeedback,
            onDismiss = { showFeedbackDialog = false },
            onSubmit = { kind, title, message, contact, includeDeviceInfo ->
                val outcome = settingsViewModel.submitFeedback(
                    kind = kind,
                    title = title,
                    message = message,
                    contact = contact,
                    includeDeviceInfo = includeDeviceInfo,
                )
                feedbackOutcomeMessage(outcome)?.let { msg ->
                    if (openedFeedbackFromModal) {
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    } else {
                        scope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                }
                outcome
            },
        )
    }
}
