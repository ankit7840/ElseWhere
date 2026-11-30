package com.example.elsewhere.ui.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.elsewhere.background.ChatScreenTracker
import com.example.elsewhere.ui.beacon.LiveBeaconScreen
import com.example.elsewhere.ui.beacon.OwnerChatScreen
import com.example.elsewhere.ui.create.CreateScreen
import com.example.elsewhere.ui.echo.SpotEchoesScreen
import com.example.elsewhere.ui.footprint.FootprintScreen
import com.example.elsewhere.ui.map.MapScreen
import com.example.elsewhere.ui.nearby.NearbyScreen
import com.example.elsewhere.ui.nearby.ReplyChatScreen
import com.example.elsewhere.ui.splash.SplashScreen
import com.example.elsewhere.ui.theme.EchoAmber
import com.example.elsewhere.ui.theme.Ground
import com.example.elsewhere.ui.theme.MutedText
import com.example.elsewhere.ui.theme.Surface
import com.example.elsewhere.ui.welcome.WelcomeScreen
import com.example.elsewhere.ui.components.Starfield
import com.example.elsewhere.ui.theme.BeaconTeal

private data class TopLevelTab(val route: Any, val label: String, val icon: ImageVector)

private val topLevelTabs = listOf(
    TopLevelTab(MapRoute, "Map", Icons.Outlined.Map),
    TopLevelTab(NearbyRoute, "Nearby", Icons.Outlined.WifiTethering),
    TopLevelTab(CreateRoute, "Create", Icons.Outlined.AddCircleOutline),
    TopLevelTab(FootprintRoute, "Footprint", Icons.Outlined.Bookmarks),
)

@Composable
fun ElsewhereNavHost(
    openRequest: String? = null,
    onOpened: () -> Unit = {},
    navController: NavHostController = rememberNavController(),
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val showTabs = topLevelTabs.any { currentDestination.isOn(it.route) }

    Scaffold(
        containerColor = Ground,
        bottomBar = {
            if (showTabs) {
                NavigationBar(containerColor = Ground) {
                    topLevelTabs.forEach { tab ->
                        NavigationBarItem(
                            selected = currentDestination.isOn(tab.route),
                            onClick = { navController.navigateToTab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Ground,
                                selectedTextColor = BeaconTeal,
                                indicatorColor = BeaconTeal,
                                unselectedIconColor = MutedText,
                                unselectedTextColor = MutedText,
                            ),
                        )
                    }
                }
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            Starfield(modifier = Modifier.fillMaxSize())
            NavHost(
                navController = navController,
                startDestination = SplashRoute,
                modifier = Modifier.fillMaxSize(),
            ) {
            composable<SplashRoute> {
                SplashScreen(
                    onFinished = {
                        navController.navigate(NearbyRoute) {
                            popUpTo(SplashRoute) { inclusive = true }
                        }
                    },
                )
            }
            composable<WelcomeRoute> {
                WelcomeScreen(
                    onSendCode = {
                        navController.navigate(MapRoute) {
                            popUpTo(WelcomeRoute) { inclusive = true }
                        }
                    },
                )
            }
            composable<MapRoute> {
                MapScreen(
                    onReadEchoes = { spotId -> navController.navigate(SpotEchoesRoute(spotId)) },
                    onOpenNearby = { navController.navigateToTab(NearbyRoute) },
                )
            }
            composable<SpotEchoesRoute> {
                SpotEchoesScreen(onBack = navController::popBackStack)
            }
            composable<NearbyRoute> {
                NearbyScreen(onReply = { beaconId -> navController.navigate(ReplyChatRoute(beaconId)) })
            }
            composable<ReplyChatRoute> {
                ReplyChatScreen(onBack = navController::popBackStack)
            }
            composable<CreateRoute> {
                CreateScreen(
                    onEchoPosted = { navController.navigateToTab(FootprintRoute) },
                    onBeaconLive = { navController.navigate(LiveBeaconRoute) },
                    onOpenLiveBeacon = { navController.navigate(LiveBeaconRoute) },
                )
            }
            composable<LiveBeaconRoute> {
                LiveBeaconScreen(
                    onBack = navController::popBackStack,
                    onOpenChat = { guestId -> navController.navigate(OwnerChatRoute(guestId)) },
                )
            }
            composable<OwnerChatRoute> {
                OwnerChatScreen(onBack = navController::popBackStack)
            }
            composable<FootprintRoute> {
                FootprintScreen()
            }
        }

        // A tapped notification: open the chat or live Beacon it is about.
        LaunchedEffect(openRequest) {
            val request = openRequest ?: return@LaunchedEffect
            val route: Any? = when {
                request == ChatScreenTracker.LIVE_BEACON -> LiveBeaconRoute
                else -> ChatScreenTracker.guestIdOf(request)?.let(::OwnerChatRoute)
                    ?: ChatScreenTracker.beaconIdOf(request)?.let(::ReplyChatRoute)
            }
            if (route != null) {
                // A cold start lands on Welcome; skip past it as "Send code" does.
                if (navController.currentDestination.isOn(WelcomeRoute)) {
                    navController.navigate(MapRoute) { popUpTo(WelcomeRoute) { inclusive = true } }
                }
                navController.navigate(route) { launchSingleTop = true }
            }
            onOpened()
        }
        }
    }
}

private fun NavDestination?.isOn(route: Any): Boolean =
    this?.hierarchy?.any { it.hasRoute(route::class) } == true

private fun NavHostController.navigateToTab(route: Any) {
    navigate(route) {
        popUpTo(MapRoute) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
