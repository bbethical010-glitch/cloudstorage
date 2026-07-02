package com.pratham.cloudstorage.ui.navigation

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.ui.theme.VaultdropColors
import com.pratham.cloudstorage.ui.theme.InterFamily
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.pratham.cloudstorage.ui.dashboard.DashboardScreen
import com.pratham.cloudstorage.ui.filebrowser.FileBrowserScreen
import com.pratham.cloudstorage.ui.nodes.NodeStatusScreen
import com.pratham.cloudstorage.ui.onboarding.PermissionScreen
import com.pratham.cloudstorage.ui.onboarding.RelaySetupScreen
import com.pratham.cloudstorage.ui.onboarding.StorageSelectionScreen
import com.pratham.cloudstorage.ui.onboarding.WelcomeScreen
import com.pratham.cloudstorage.ui.settings.SettingsScreen
import com.pratham.cloudstorage.ui.sharing.ShareDashboardScreen
import com.pratham.cloudstorage.ui.transfercenter.TransferCenterScreen

/**
 * Main navigation graph for the application.
 */
@Composable
fun AppNavigation(
    modifier: Modifier = Modifier
) {
    val navController = rememberNavController()
    NavHost(
        navController = navController,
        startDestination = "welcome",
        modifier = modifier
    ) {
        // Onboarding flow
        composable("welcome") { WelcomeScreen(onNavigateTo = { navController.navigate("storage_selection") }) }
        composable("storage_selection") { StorageSelectionScreen(onStorageSelected = { navController.navigate("permissions") }) }
        composable("permissions") { 
            val context = androidx.compose.ui.platform.LocalContext.current
            val prefs = context.getSharedPreferences("app_config", android.content.Context.MODE_PRIVATE)
            PermissionScreen(
                onPermissionsGranted = { navController.navigate("relay_setup") },
                onSkip = {
                    prefs.edit().putBoolean("permissions_skipped", true).apply()
                    navController.navigate("relay_setup") {
                        popUpTo("permissions") { inclusive = true }
                    }
                }
            ) 
        }
        composable("relay_setup") { RelaySetupScreen(onSetupComplete = { navController.navigate("main") }) }

        // Main app (after onboarding is complete)
        composable("main") {
            MainAppNavigation(navController = rememberNavController())
        }
    }
}

/**
 * Navigation for the main app after onboarding is complete.
 * Uses bottom navigation for mobile and navigation rail for tablets.
 */
@Composable
fun MainAppNavigation(
    navController: NavHostController
) {
    Scaffold(
        bottomBar = {
            BottomNavigationBar(navController = navController)
        },
        content = { padding ->
            MainContent(
                navController = navController,
                padding = padding
            )
        }
    )
}

@Composable
fun BottomNavigationBar(
    navController: NavHostController
) {
    val items = listOf(
        BottomNavigationItem("Dashboard", Icons.Default.Home, "dashboard"),
        BottomNavigationItem("Vault", Icons.Default.Folder, "vault"),
        BottomNavigationItem("Transfers", Icons.Default.Sync, "transfers"),
        BottomNavigationItem("Sharing", Icons.Default.Link, "sharing"),
        BottomNavigationItem("Settings", Icons.Default.Settings, "settings"),
        BottomNavigationItem("Nodes", Icons.Default.People, "nodes")
    )

    NavigationBar(
        containerColor = VaultdropColors.FrostWhite,
        contentColor   = VaultdropColors.CharcoalInk,
        modifier = Modifier.border(
            width = 1.dp,
            color = VaultdropColors.CharcoalInk,
            shape = RectangleShape  // Top border only via custom modifier
        )
    ) {
        val navBackStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = navBackStackEntry?.destination?.route
        items.forEach { item ->
            NavigationBarItem(
                selected = currentRoute == item.route,
                onClick = {
                    navController.navigate(item.route) {
                        // Avoid duplicating destinations
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                icon = {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = item.label
                    )
                },
                label = {
                    Text(text = item.label, fontFamily = InterFamily, fontSize = 11.sp)
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor       = VaultdropColors.CharcoalInk,
                    selectedTextColor       = VaultdropColors.CharcoalInk,
                    indicatorColor          = VaultdropColors.CanaryBanner,  // Yellow active indicator
                    unselectedIconColor     = VaultdropColors.PencilGray,
                    unselectedTextColor     = VaultdropColors.PencilGray,
                )
            )
        }
    }
}

@Composable
fun MainContent(
    navController: NavHostController,
    padding: PaddingValues
) {
    // We'll use a NavHost for the main app destinations
    NavHost(
        navController = navController,
        startDestination = "dashboard",
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
    ) {
        composable("dashboard") { DashboardScreen(onNavigateToTransferCenter = { navController.navigate("transfers") }) }
        composable("vault") { FileBrowserScreen() }
        composable("transfers") { TransferCenterScreen() }
        composable("sharing") { ShareDashboardScreen() }
        composable("settings") { SettingsScreen() }
        composable("nodes") { NodeStatusScreen() }
        // We'll add the share dialog as a dialog destination if needed, but we're showing it as a popup
    }
}

private data class BottomNavigationItem(
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val route: String
)