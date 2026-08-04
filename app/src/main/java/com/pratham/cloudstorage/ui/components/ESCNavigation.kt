package com.pratham.cloudstorage.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.pratham.cloudstorage.ui.theme.GlassBackgroundLight
import com.pratham.cloudstorage.ui.theme.GlassBorderLight
import com.pratham.cloudstorage.ui.theme.PremiumGold
import com.pratham.cloudstorage.ui.theme.FrostWhite
import com.pratham.cloudstorage.ui.theme.FrostWhiteMuted

data class NavigationItem(
    val route: String,
    val icon: ImageVector,
    val label: String
)

@Composable
fun ESCBottomNavigation(
    navController: NavController,
    items: List<NavigationItem>,
    modifier: Modifier = Modifier
) {
    val navBackStackEntry = navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry.value?.destination?.route

    // Floating Glass Pill
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp)
            .clip(RoundedCornerShape(32.dp))
            .background(GlassBackgroundLight)
            .border(1.dp, GlassBorderLight, RoundedCornerShape(32.dp))
    ) {
        NavigationBar(
            modifier = Modifier.height(72.dp),
            containerColor = Color.Transparent,
            contentColor = FrostWhite,
            tonalElevation = 0.dp
        ) {
            items.forEach { item ->
                NavigationBarItem(
                    selected = currentRoute == item.route,
                    onClick = {
                        if (currentRoute != item.route) {
                            navController.navigate(item.route) {
                                popUpTo(navController.graph.startDestinationId) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    },
                    icon = { Icon(item.icon, contentDescription = item.label) },
                    label = { Text(item.label) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = PremiumGold,
                        unselectedIconColor = FrostWhiteMuted,
                        selectedTextColor = PremiumGold,
                        unselectedTextColor = FrostWhiteMuted,
                        indicatorColor = Color.Transparent
                    )
                )
            }
        }
    }
}
