package com.example.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.domain.model.SportType
import com.example.domain.model.TrackingStatus
import com.example.domain.util.Formatters
import com.example.ui.screens.ActivityDetailScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MapsScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.ProgressScreen
import com.example.ui.screens.RecordScreen
import com.example.ui.viewmodel.MainViewModel

object DhadakRoutes {
    const val HOME = "home"
    const val MAPS = "maps"
    const val RECORD = "record"
    const val PROGRESS = "progress"
    const val PROFILE = "profile"
    const val ACTIVITY_DETAIL = "activity_detail/{activityId}"

    fun activityDetail(activityId: Long): String = "activity_detail/$activityId"
}

private data class BottomNavTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val primaryTabs = listOf(
    BottomNavTab(DhadakRoutes.HOME, "Home", Icons.Filled.Home, Icons.Outlined.Home),
    BottomNavTab(DhadakRoutes.MAPS, "Maps", Icons.Filled.Map, Icons.Outlined.Map),
    BottomNavTab(DhadakRoutes.RECORD, "Record", Icons.Filled.RadioButtonChecked, Icons.Outlined.RadioButtonChecked),
    BottomNavTab(DhadakRoutes.PROGRESS, "Progress", Icons.Filled.BarChart, Icons.Outlined.BarChart),
    BottomNavTab(DhadakRoutes.PROFILE, "Profile", Icons.Filled.Person, Icons.Outlined.Person)
)

private val primaryTabRoutes = primaryTabs.map { it.route }.toSet()

@Composable
fun DhadakApp(viewModel: MainViewModel) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val liveState by viewModel.liveTrackingState.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val recoverableWorkout by viewModel.recoverableWorkout.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var mapsInitialTab by remember { mutableIntStateOf(0) }
    var mapsTabRequestNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        viewModel.uiMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val isTopLevel = currentRoute in primaryTabRoutes
    val isLiveRecordingView = currentRoute == DhadakRoutes.RECORD && liveState.status != TrackingStatus.IDLE
    val showNavChrome = isTopLevel && !isLiveRecordingView

    fun navigateToTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                AnimatedVisibility(
                    visible = showNavChrome && !useRail,
                    enter = if (currentRoute == DhadakRoutes.RECORD) {
                        EnterTransition.None
                    } else {
                        slideInVertically(
                            initialOffsetY = { it },
                            animationSpec = tween(170, easing = FastOutSlowInEasing)
                        ) + fadeIn(tween(140, easing = FastOutSlowInEasing))
                    },
                    exit = if (currentRoute == DhadakRoutes.RECORD) {
                        ExitTransition.None
                    } else {
                        slideOutVertically(
                            targetOffsetY = { it },
                            animationSpec = tween(130, easing = FastOutSlowInEasing)
                        ) + fadeOut(tween(110))
                    }
                ) {
                    NavigationBar {
                        primaryTabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            val isRecordTab = tab.route == DhadakRoutes.RECORD
                            val isRecordingLive = isRecordTab && liveState.status != TrackingStatus.IDLE
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                modifier = Modifier.testTag("nav_${tab.route}"),
                                icon = {
                                    if (isRecordTab) {
                                        Surface(
                                            shape = CircleShape,
                                            color = if (selected || isRecordingLive) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.primaryContainer
                                        ) {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = tab.label,
                                                tint = if (selected || isRecordingLive) MaterialTheme.colorScheme.onPrimary
                                                else MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier
                                                    .padding(6.dp)
                                                    .size(22.dp)
                                            )
                                        }
                                    } else {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    }
                                },
                                label = { Text(if (isRecordingLive) "Live" else tab.label, maxLines = 1) }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showNavChrome && useRail) {
                    NavigationRail {
                        primaryTabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) }
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = DhadakRoutes.HOME,
                        enterTransition = { fadeIn(animationSpec = tween(140, easing = FastOutSlowInEasing)) },
                        exitTransition = { ExitTransition.None },
                        popEnterTransition = { fadeIn(animationSpec = tween(140, easing = FastOutSlowInEasing)) },
                        popExitTransition = { ExitTransition.None }
                    ) {
                        composable(DhadakRoutes.HOME) {
                            HomeScreen(
                                viewModel = viewModel,
                                onOpenActivity = { id -> navController.navigate(DhadakRoutes.activityDetail(id)) },
                                onStartRecord = { navigateToTab(DhadakRoutes.RECORD) },
                                onOpenOfflineMaps = {
                                    mapsInitialTab = 1
                                    mapsTabRequestNonce++
                                    navigateToTab(DhadakRoutes.MAPS)
                                }
                            )
                        }
                        composable(DhadakRoutes.MAPS) {
                            MapsScreen(
                                viewModel = viewModel,
                                initialTab = mapsInitialTab,
                                initialTabNonce = mapsTabRequestNonce,
                                onInitialTabConsumed = { mapsInitialTab = 0 },
                                onFollowRoute = { route ->
                                    viewModel.selectFollowRoute(route)
                                    navigateToTab(DhadakRoutes.RECORD)
                                }
                            )
                        }
                        composable(DhadakRoutes.RECORD) {
                            RecordScreen(
                                viewModel = viewModel,
                                onActivitySaved = { savedId ->
                                    navController.navigate(DhadakRoutes.activityDetail(savedId))
                                },
                                onMinimizeToHome = { navigateToTab(DhadakRoutes.HOME) }
                            )
                        }
                        composable(DhadakRoutes.PROGRESS) {
                            ProgressScreen(
                                viewModel = viewModel,
                                onOpenActivity = { id -> navController.navigate(DhadakRoutes.activityDetail(id)) }
                            )
                        }
                        composable(DhadakRoutes.PROFILE) {
                            ProfileScreen(
                                viewModel = viewModel,
                                onOpenOfflineMaps = {
                                    mapsInitialTab = 1
                                    mapsTabRequestNonce++
                                    navigateToTab(DhadakRoutes.MAPS)
                                }
                            )
                        }
                        composable(
                            route = DhadakRoutes.ACTIVITY_DETAIL,
                            arguments = listOf(navArgument("activityId") { type = NavType.LongType }),
                            enterTransition = {
                                slideInHorizontally(
                                    initialOffsetX = { it / 14 },
                                    animationSpec = tween(200, easing = FastOutSlowInEasing)
                                ) + fadeIn(animationSpec = tween(170, easing = FastOutSlowInEasing))
                            },
                            exitTransition = { ExitTransition.None },
                            popEnterTransition = { fadeIn(animationSpec = tween(140, easing = FastOutSlowInEasing)) },
                            popExitTransition = { ExitTransition.None }
                        ) { entry ->
                            val id = entry.arguments?.getLong("activityId") ?: 0L
                            ActivityDetailScreen(
                                activityId = id,
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }
        }
    }

    val pendingRecovery = recoverableWorkout
    if (pendingRecovery != null && liveState.status == TrackingStatus.IDLE) {
        val s = pendingRecovery.session
        val sport = SportType.fromCode(s.sportCode)
        val distanceText = Formatters.formatDistance(s.distanceMeters, prefs.unitSystem)
        val durationText = Formatters.formatDuration(s.elapsedMillis)
        val dateText = Formatters.formatShortDate(s.startTimeMs)
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.recover_workout_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.recover_workout_message,
                        sport.label.lowercase(),
                        dateText,
                        distanceText,
                        durationText,
                        pendingRecovery.points.size
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.recoverUnfinishedWorkout { savedId ->
                            navController.navigate(DhadakRoutes.activityDetail(savedId))
                        }
                    },
                    modifier = Modifier.testTag("recover_workout_button")
                ) {
                    Text(stringResource(R.string.recover_workout_action))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.discardUnfinishedWorkout() },
                    modifier = Modifier.testTag("discard_unfinished_workout_button")
                ) {
                    Text(stringResource(R.string.discard_workout_action))
                }
            }
        )
    }
}
