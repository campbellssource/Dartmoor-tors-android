package com.dartmoortors.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.dartmoortors.ui.collection.CollectionScreen
import com.dartmoortors.ui.collection.VisitedTorsScreen
import com.dartmoortors.ui.map.MapScreen
import com.dartmoortors.ui.map.MapViewModel
import com.dartmoortors.ui.navigation.Routes
import com.dartmoortors.ui.navigation.Screen
import com.dartmoortors.ui.photos.PhotosScreen
import com.dartmoortors.ui.search.SearchScreen

@Composable
fun DartmoorTorsApp() {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    
    // Shared map ViewModel to maintain state across navigation
    val mapViewModel: MapViewModel = hiltViewModel()

    // Track location only while the app is on screen. Search uses it as well as the map.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapViewModel.startLocationTracking()
                Lifecycle.Event.ON_STOP -> mapViewModel.pauseLocationTracking()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    
    Scaffold(
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                Screen.bottomNavItems.forEach { screen ->
                    val selected = currentDestination?.hierarchy?.any { it.route == screen.route } == true
                    NavigationBarItem(
                        icon = {
                            if (screen.iconRes != null) {
                                Icon(
                                    painter = painterResource(id = screen.iconRes),
                                    contentDescription = screen.title
                                )
                            } else {
                                Icon(
                                    imageVector = if (selected) screen.selectedIcon!! else screen.unselectedIcon!!,
                                    contentDescription = screen.title
                                )
                            }
                        },
                        label = { TabLabel(screen.title) },
                        selected = selected,
                        onClick = {
                            // Coming back from another tab keeps the map where it was.
                            if (screen.route == Screen.Map.route && selected) {
                                mapViewModel.resetToDefaultView()
                            }
                            navController.navigate(screen.route) {
                                // Pop up to the start destination of the graph to
                                // avoid building up a large stack of destinations
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                // Avoid multiple copies of the same destination
                                launchSingleTop = true
                                // Restore state when reselecting a previously selected item
                                restoreState = true
                            }
                        }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Google's map takes a second or two to build, so it stays behind the other tabs.
            val isMapOnScreen = currentDestination?.route == Screen.Map.route
            var isMapOpened by remember { mutableStateOf(false) }
            if (isMapOnScreen) isMapOpened = true
            if (isMapOpened) {
                // Screen readers mustn't find the map while another tab covers it.
                Box(if (isMapOnScreen) Modifier else Modifier.clearAndSetSemantics {}) {
                    MapScreen(
                        viewModel = mapViewModel,
                        isOnScreen = isMapOnScreen,
                        onTorSelected = { torId -> mapViewModel.selectTor(torId) }
                    )
                }
            }

            NavHost(
                navController = navController,
                startDestination = Screen.Map.route,
                modifier = Modifier.fillMaxSize(),
                // A screen on its way out covers the map and catches taps, so don't let it linger.
                enterTransition = { fadeIn(tween(TAB_FADE_MS)) },
                exitTransition = { fadeOut(tween(TAB_FADE_MS)) }
            ) {
                composable(Screen.Map.route) {} // The map shows through from behind.
                
                coveringMap(Screen.Collection.route) {
                    CollectionScreen(
                        onVisitedClick = {
                            navController.navigate(Routes.VISITED_TORS)
                        }
                    )
                }

                coveringMap(Routes.VISITED_TORS) {
                    VisitedTorsScreen(
                        onTorClick = { torId ->
                            mapViewModel.selectTor(torId)
                            navController.navigate(Screen.Map.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onNavigateBack = {
                            navController.popBackStack()
                        }
                    )
                }
                
                coveringMap(Screen.Photos.route) {
                    PhotosScreen()
                }
                
                coveringMap(Screen.Search.route) {
                    SearchScreen(
                        onTorClick = { torId ->
                            mapViewModel.selectTor(torId)
                            navController.navigate(Screen.Map.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    )
                }
            }
        }
    }
}

private const val TAB_FADE_MS = 200

/** A screen with a solid background, which hides the map behind it and keeps taps from reaching it. */
private fun NavGraphBuilder.coveringMap(route: String, content: @Composable () -> Unit) =
    composable(route) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, content = content)
    }

/** Text size stops growing at 1.3, where "Collection" still fits on one line of a small phone. */
@Composable
private fun TabLabel(title: String) {
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.3f))
    ) {
        Text(title, maxLines = 1)
    }
}
