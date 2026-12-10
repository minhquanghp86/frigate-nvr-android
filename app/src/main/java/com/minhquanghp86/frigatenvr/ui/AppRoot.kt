package com.minhquanghp86.frigatenvr.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.minhquanghp86.frigatenvr.FrigateApp
import com.minhquanghp86.frigatenvr.data.FrigateRepository
import com.minhquanghp86.frigatenvr.data.SessionState
import com.minhquanghp86.frigatenvr.ui.screens.CameraLiveScreen
import com.minhquanghp86.frigatenvr.ui.screens.CamerasScreen
import com.minhquanghp86.frigatenvr.ui.screens.AlertsScreen
import com.minhquanghp86.frigatenvr.ui.screens.CameraConfigScreen
import com.minhquanghp86.frigatenvr.ui.screens.FaceEventsScreen
import com.minhquanghp86.frigatenvr.ui.screens.FacePersonScreen
import com.minhquanghp86.frigatenvr.ui.screens.FaceTrainScreen
import com.minhquanghp86.frigatenvr.ui.screens.FacesScreen
import com.minhquanghp86.frigatenvr.ui.screens.LicensePlateScreen
import com.minhquanghp86.frigatenvr.ui.screens.UsersScreen
import com.minhquanghp86.frigatenvr.ui.screens.EventDetailScreen
import com.minhquanghp86.frigatenvr.ui.screens.EventsScreen
import com.minhquanghp86.frigatenvr.ui.screens.LoginScreen
import com.minhquanghp86.frigatenvr.ui.screens.SettingsScreen
import com.minhquanghp86.frigatenvr.ui.screens.TimelineScreen

private data class Tab(val route: String, val label: String)

private val tabs = listOf(
    Tab("cameras", "Camera"),
    Tab("events", "Sự kiện"),
    Tab("timeline", "Xem lại"),
    Tab("settings", "Cài đặt"),
)

@Composable
fun AppRoot() {
    val app = LocalContext.current.applicationContext as FrigateApp
    val repo = app.container.repository
    val state by repo.state.collectAsState()
    val notice by repo.notice.collectAsState()
    // TV: chữ to hơn cho khoảng cách xem xa; điện thoại giữ nguyên.
    val isTv = com.minhquanghp86.frigatenvr.ui.rememberIsTv()
    val baseDensity = LocalDensity.current
    val tvDensity = remember(baseDensity, isTv) {
        if (isTv) Density(baseDensity.density, baseDensity.fontScale * 1.15f) else baseDensity
    }
    val notifyEnabled by repo.notifyEnabled.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    // Giữ foreground service theo cài đặt (khởi động lại sau khi app bị kill).
    LaunchedEffect(notifyEnabled, state) {
        val ctx = app.applicationContext
        val ready = state is SessionState.Ready
        val intent = android.content.Intent(
            ctx,
            com.minhquanghp86.frigatenvr.notify.EventWatchService::class.java,
        )
        if (notifyEnabled && ready) {
            androidx.core.content.ContextCompat.startForegroundService(ctx, intent)
        } else if (!notifyEnabled) {
            ctx.stopService(intent)
        }
    }

    CompositionLocalProvider(LocalDensity provides tvDensity) {
    Box(Modifier.fillMaxSize()) {
        when (val s = state) {
            SessionState.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                CircularProgressIndicator()
            }

            SessionState.Anonymous -> LoginScreen(repo)

            is SessionState.Ready -> MainScaffold(repo, s)
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
    }

    LaunchedEffect(notice) {
        notice?.let {
            snackbarHostState.showSnackbar(it)
            repo.noticeShown()
        }
    }
}

@Composable
private fun MainScaffold(repo: FrigateRepository, state: SessionState.Ready) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val onDetail = route != null && route !in tabs.map { it.route }

    // Điều hướng từ thông báo / deep link (mở đúng sự kiện).
    val pendingRoute by com.minhquanghp86.frigatenvr.notify.DeepLinks.route.collectAsState()
    LaunchedEffect(pendingRoute) {
        pendingRoute?.let { target ->
            navController.navigate(target) { launchSingleTop = true }
            com.minhquanghp86.frigatenvr.notify.DeepLinks.clear()
        }
    }

    Scaffold(
        containerColor = IOSBackground,
        bottomBar = {
            if (!onDetail) {
                NavigationBar(
                    containerColor = IOSCard,
                    tonalElevation = 0.dp,
                ) {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = route == tab.route,
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = IOSBlue,
                                selectedTextColor = IOSBlue,
                                unselectedIconColor = IOSGray,
                                unselectedTextColor = IOSGray,
                                indicatorColor = Color.Transparent,
                            ),
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = when (tab.route) {
                                        "cameras" -> Icons.Outlined.Videocam
                                        "events" -> Icons.Outlined.Notifications
                                        "timeline" -> Icons.Outlined.History
                                        else -> Icons.Outlined.Settings
                                    },
                                    contentDescription = tab.label,
                                    modifier = Modifier.size(22.dp),
                                )
                            },
                            label = { Text(tab.label, fontSize = 10.sp) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = "cameras",
            modifier = Modifier
                .padding(padding)
                .background(IOSGroupedBackground),
        ) {
            composable("cameras") {
                CamerasScreen(
                    onOpenEvent = { id -> navController.navigate("event/$id") },
                    onOpenFaceEvents = { navController.navigate("faceEvents") },
                    onOpenPlates = { navController.navigate("lpr") },
                    modifier = Modifier,
                    onOpenCamera = { navController.navigate("camera/$it") },
                )
            }
            composable(
                "camera/{name}?panel={panel}",
                arguments = listOf(
                    navArgument("name") { type = NavType.StringType },
                    navArgument("panel") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                ),
            ) { entry ->
                CameraLiveScreen(
                    modifier = Modifier,
                    camera = entry.arguments?.getString("name").orEmpty(),
                    initialPanel = if (entry.arguments?.getString("panel") == "events") 1 else 0,
                    onBack = { navController.popBackStack() },
                    onOpenEvent = { navController.navigate("event/$it") },
                    onOpenTimeline = { cam -> navController.navigate("timeline/$cam") },
                )
            }
            composable("events") {
                EventsScreen(
                    modifier = Modifier,
                    onOpenEvent = { navController.navigate("event/$it") },
                )
            }
            composable(
                "event/{id}?camera={camera}",
                arguments = listOf(
                    navArgument("id") { type = NavType.StringType },
                    navArgument("camera") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                ),
            ) { entry ->
                EventDetailScreen(
                    modifier = Modifier,
                    eventId = entry.arguments?.getString("id").orEmpty(),
                    cameraHint = entry.arguments?.getString("camera"),
                    onBack = { navController.popBackStack() },
                    onOpenCamera = { cam -> navController.navigate("camera/$cam") },
                    onOpenEvent = { id -> navController.navigate("event/$id") },
                    onFullscreen = { url, pos ->
                        com.minhquanghp86.frigatenvr.ui.PlayerStore.open(url, pos)
                        navController.navigate("player")
                    },
                )
            }
            composable("timeline") {
                TimelineScreen(
                    modifier = Modifier,
                    onFullscreen = { url, pos ->
                        com.minhquanghp86.frigatenvr.ui.PlayerStore.open(url, pos)
                        navController.navigate("player")
                    },
                )
            }
            composable(
                "timeline/{camera}",
                arguments = listOf(navArgument("camera") { type = NavType.StringType }),
            ) { entry ->
                TimelineScreen(
                    modifier = Modifier,
                    initialCamera = entry.arguments?.getString("camera"),
                    showBack = true,
                    onBack = { navController.popBackStack() },
                    onFullscreen = { url, pos ->
                        com.minhquanghp86.frigatenvr.ui.PlayerStore.open(url, pos)
                        navController.navigate("player")
                    },
                )
            }
            composable("settings") {
                SettingsScreen(
                    modifier = Modifier,
                    session = state.session,
                    onOpenLogs = { navController.navigate("logs") },
                    onOpenStorage = { navController.navigate("storage") },
                    onOpenOverview = { navController.navigate("overview") },
                    onOpenPlates = { navController.navigate("lpr") },
                    onOpenAi = { navController.navigate("ai") },
                    onOpenFaces = { navController.navigate("faces") },
                    onOpenUsers = { navController.navigate("users") },
                    onOpenCameraConfig = { navController.navigate("cameraConfig") },
                    onOpenAlerts = { navController.navigate("alerts") },
                    onOpenPrivacy = { navController.navigate("privacy") },
                )
            }
            composable("faceEvents") {
                FaceEventsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenEvent = { id -> navController.navigate("event/$id") },
                )
            }
            composable("users") {
                UsersScreen(
                    currentUsername = state.session.username,
                    onBack = { navController.popBackStack() },
                )
            }
            composable("cameraConfig") {
                CameraConfigScreen(onBack = { navController.popBackStack() })
            }
            composable("faces") {
                FacesScreen(
                    onBack = { navController.popBackStack() },
                    onOpenPerson = { name ->
                        navController.navigate("face/" + android.net.Uri.encode(name))
                    },
                    onOpenTrain = { navController.navigate("faceTrain") },
                )
            }
            composable("faceTrain") {
                FaceTrainScreen(onBack = { navController.popBackStack() })
            }
            composable(
                "face/{name}",
                arguments = listOf(navArgument("name") { type = NavType.StringType }),
            ) { entry ->
                FacePersonScreen(
                    name = entry.arguments?.getString("name").orEmpty(),
                    onBack = { navController.popBackStack() },
                )
            }
            composable("ai") {
                com.minhquanghp86.frigatenvr.ui.screens.AiFeaturesScreen(
                    onBack = { navController.popBackStack() },
                )
            }
            composable("lpr") {
                LicensePlateScreen(
                    onBack = { navController.popBackStack() },
                    onSearch = { query ->
                        com.minhquanghp86.frigatenvr.ui.SearchStore.request(query)
                        navController.navigate("events") {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }
            composable("privacy") {
                com.minhquanghp86.frigatenvr.ui.screens.PrivacyScreen(
                    onBack = { navController.popBackStack() },
                )
            }
            composable("alerts") {
                AlertsScreen(
                    onBack = { navController.popBackStack() },
                    onPlayClip = { url, _ ->
                        com.minhquanghp86.frigatenvr.ui.PlayerStore.open(url, 0L)
                        navController.navigate("player")
                    },
                )
            }
            composable("overview") {
                com.minhquanghp86.frigatenvr.ui.screens.OverviewScreen(
                    onBack = { navController.popBackStack() },
                    onOpenLogs = { navController.navigate("logs") },
                    onOpenStorage = { navController.navigate("storage") },
                )
            }
            composable("player") {
                com.minhquanghp86.frigatenvr.ui.screens.FullscreenPlayerScreen(
                    onExit = { navController.popBackStack() },
                )
            }
            composable("logs") {
                com.minhquanghp86.frigatenvr.ui.screens.LogsScreen(
                    onBack = { navController.popBackStack() },
                )
            }
            composable("storage") {
                com.minhquanghp86.frigatenvr.ui.screens.StorageScreen(
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }
}
