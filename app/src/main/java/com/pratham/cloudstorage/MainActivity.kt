package com.pratham.cloudstorage

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.pratham.cloudstorage.ui.components.ESCBottomNavigation
import com.pratham.cloudstorage.ui.components.NavigationItem
import com.pratham.cloudstorage.ui.screens.BrowserScreen
import com.pratham.cloudstorage.ui.screens.DashboardScreen
import com.pratham.cloudstorage.ui.screens.SettingsScreen
import com.pratham.cloudstorage.ui.screens.TransferScreen
import com.pratham.cloudstorage.ui.theme.CloudStorageTheme
import com.pratham.cloudstorage.viewmodels.BrowserViewModel
import com.pratham.cloudstorage.viewmodels.NodeViewModel
import com.pratham.cloudstorage.viewmodels.TransferViewModel

class MainActivity : ComponentActivity() {

    private val requestPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Request Permissions on Startup
        val requiredPermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.POST_NOTIFICATIONS
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        requestPermissionLauncher.launch(requiredPermissions)

        setContent {
            CloudStorageTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = androidx.compose.material3.MaterialTheme.colorScheme.background
                ) {
                    val navController = rememberNavController()
                    val navBackStackEntry = navController.currentBackStackEntryAsState()
                    val currentRoute = navBackStackEntry.value?.destination?.route

                    val nodeViewModel: NodeViewModel = viewModel()
                    val browserViewModel: BrowserViewModel = viewModel()
                    val transferViewModel: TransferViewModel = viewModel()

                    val navItems = listOf(
                        NavigationItem("dashboard", Icons.Default.Dashboard, "Home"),
                        NavigationItem("browser", Icons.Default.Folder, "Files"),
                        NavigationItem("transfers", Icons.Default.Sync, "Transfers")
                    )

                    Scaffold(
                        bottomBar = {
                            if (currentRoute in navItems.map { it.route }) {
                                ESCBottomNavigation(navController = navController, items = navItems)
                            }
                        },
                        containerColor = androidx.compose.material3.MaterialTheme.colorScheme.background
                    ) { innerPadding ->
                        NavHost(navController = navController, startDestination = "dashboard", modifier = Modifier.padding(innerPadding)) {
                            composable("dashboard") {
                                DashboardScreen(
                                    viewModel = nodeViewModel,
                                    onNavigateToBrowser = { navController.navigate("browser") },
                                    onNavigateToSettings = { navController.navigate("settings") }
                                )
                            }
                            composable("browser") {
                                BrowserScreen(viewModel = browserViewModel)
                            }
                            composable("transfers") {
                                TransferScreen(viewModel = transferViewModel)
                            }
                            composable("settings") {
                                SettingsScreen(
                                    viewModel = nodeViewModel,
                                    onNavigateBack = { navController.popBackStack() }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
