package com.minhquanghp86.frigatenvr.ui.screens

import com.minhquanghp86.frigatenvr.ui.tvFocusRing
import com.minhquanghp86.frigatenvr.ui.rememberIsTv
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.key
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.graphics.Brush
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import com.minhquanghp86.frigatenvr.ui.IOSBlue
import com.minhquanghp86.frigatenvr.ui.IOSOrange
import com.minhquanghp86.frigatenvr.ui.SectionTitle
import com.minhquanghp86.frigatenvr.ui.IosGroup
import com.minhquanghp86.frigatenvr.ui.IosDivider
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Article
import androidx.compose.material.icons.outlined.Cast
import androidx.compose.material.icons.outlined.Article
import androidx.compose.material.icons.outlined.CastConnected
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.foundation.background
import androidx.compose.ui.platform.LocalContext
import com.minhquanghp86.frigatenvr.ui.IOSCardHigh
import com.minhquanghp86.frigatenvr.ui.fmtDateTime
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.ui.platform.LocalView
import com.minhquanghp86.frigatenvr.ui.IOSGreen
import com.minhquanghp86.frigatenvr.ui.IOSGroupedBackground
import com.minhquanghp86.frigatenvr.ui.IOSLabel
import com.minhquanghp86.frigatenvr.ui.IOSTertiaryLabel
import com.minhquanghp86.frigatenvr.ui.Pill
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.minhquanghp86.frigatenvr.data.FrigateConfig
import com.minhquanghp86.frigatenvr.data.FrigateEvent
import com.minhquanghp86.frigatenvr.ui.relTime
import com.minhquanghp86.frigatenvr.ui.IOSSecondaryLabel
import com.minhquanghp86.frigatenvr.data.MjpegSource
import com.minhquanghp86.frigatenvr.ui.IOSCard
import com.minhquanghp86.frigatenvr.ui.CamerasViewModel
import com.minhquanghp86.frigatenvr.ui.CenteredMessage
import com.minhquanghp86.frigatenvr.ui.ErrorBox
import com.minhquanghp86.frigatenvr.ui.FrigateImage
import com.minhquanghp86.frigatenvr.ui.LoadingBox
import com.minhquanghp86.frigatenvr.ui.ScreenHeader
import com.minhquanghp86.frigatenvr.ui.UiState
import com.minhquanghp86.frigatenvr.ui.rememberRepo
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import okhttp3.Request

private val FPS_OPTIONS = listOf(1, 2, 3, 5, 8, 10, 15)
private val HEIGHT_OPTIONS = listOf(240, 360, 480, 720, 1080)

@Composable
fun CamerasScreen(
    modifier: Modifier = Modifier,
    onOpenCamera: (String) -> Unit,
    onOpenEvent: (String) -> Unit = {},
    onOpenFaceEvents: () -> Unit = {},
    onOpenPlates: () -> Unit = {},
) {
    val vm: CamerasViewModel = viewModel()
    val state by vm.state.collectAsState()
    val latest by vm.latest.collectAsState()
    val repo = rememberRepo()
    val scope = rememberCoroutineScope()

    var stats by remember { mutableStateOf<kotlinx.serialization.json.JsonObject?>(null) }
    var todayCounts by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var faceToday by remember { mutableStateOf<List<FrigateEvent>>(emptyList()) }
    var plateToday by remember { mutableStateOf<List<FrigateEvent>>(emptyList()) }
    var tick by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    val notifyEnabled by repo.notifyEnabled.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current

    val notifyPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            ContextCompat.startForegroundService(
                context,
                android.content.Intent(context, com.minhquanghp86.frigatenvr.notify.EventWatchService::class.java),
            )
            scope.launch { repo.setNotifyEnabled(true) }
        } else {
            scope.launch { repo.setNotifyEnabled(false) }
        }
    }

    fun toggleNotifications(on: Boolean) {
        if (!on) {
            context.stopService(
                android.content.Intent(context, com.minhquanghp86.frigatenvr.notify.EventWatchService::class.java),
            )
            scope.launch { repo.setNotifyEnabled(false) }
            return
        }
        val needPermission = android.os.Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        if (needPermission) {
            notifyPermLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        } else {
            ContextCompat.startForegroundService(
                context,
                android.content.Intent(context, com.minhquanghp86.frigatenvr.notify.EventWatchService::class.java),
            )
            scope.launch { repo.setNotifyEnabled(true) }
        }
    }

    LaunchedEffect(Unit) {
        var loop = 0
        while (true) {
            stats = runCatching { repo.statsJson() }.getOrNull()
            // Dữ liệu nặng (sự kiện hôm nay, khuôn mặt, biển số) chỉ làm mới mỗi 64 s
            // để giảm tải RAM/CPU trên TV box; stats nhẹ vẫn 8 s.
            if (loop % 8 == 0) {
                todayCounts = runCatching { repo.eventsToday() }.getOrDefault(emptyMap())
                val startOfDay = java.time.LocalDate.now()
                    .atStartOfDay(java.time.ZoneId.systemDefault())
                    .toEpochSecond()
                faceToday = runCatching { repo.faceEvents(after = startOfDay, limit = 60) }
                    .getOrDefault(emptyList())
                plateToday = runCatching { repo.plateEvents(after = startOfDay, limit = 120) }
                    .getOrDefault(emptyList())
            }
            tick++
            loop++
            delay(8_000)
        }
    }

    when (val s = state) {
        UiState.Loading -> Box(modifier.fillMaxSize()) { LoadingBox() }
        is UiState.Error -> Box(modifier.fillMaxSize()) {
            ErrorBox(s.message, onRetry = { vm.refresh() })
        }

        is UiState.Ok -> {
            val config = s.data
            val cameras = config.enabledCameras
            if (cameras.isEmpty()) {
                Box(modifier.fillMaxSize()) {
                    CenteredMessage("Không có camera nào được bật trong cấu hình Frigate.")
                }
                return
            }

            val recordingCount = cameras.count { config.cameras[it]?.recording == true }
            val totalToday = cameras.sumOf { todayCounts[it] ?: 0 }
            val storagePct = run {
                val storage = (stats?.get("service") as? kotlinx.serialization.json.JsonObject)
                    ?.get("storage") as? kotlinx.serialization.json.JsonObject
                val entry = storage?.entries
                    ?.mapNotNull { it.value as? kotlinx.serialization.json.JsonObject }
                    ?.maxByOrNull { jsonNum(it, "total") ?: 0.0 }
                val used = entry?.let { jsonNum(it, "used") } ?: 0.0
                val total = entry?.let { jsonNum(it, "total") } ?: 0.0
                if (total > 0) used / total * 100 else 0.0
            }

            Column(modifier.fillMaxSize()) {
                // Header cố định: brand + tiêu đề + chip thông báo không cuộn theo lưới camera.
                Column(Modifier.padding(horizontal = 16.dp)) {
                    BrandBar()
                    HomeHeader(
                        cameraCount = cameras.size,
                        recordingCount = recordingCount,
                        lightTheme = com.minhquanghp86.frigatenvr.ui.ThemeState.isLight,
                        onToggleTheme = {
                            com.minhquanghp86.frigatenvr.ui.ThemeState.toggle(context)
                        },
                        notifyEnabled = notifyEnabled,
                        onToggleNotifications = { toggleNotifications(!notifyEnabled) },
                        refreshing = refreshing,
                        onRefresh = {
                            refreshing = true
                            vm.refresh()
                            scope.launch { delay(600); refreshing = false }
                        },
                    )
                }

                LazyVerticalGrid(
                    columns = if (rememberIsTv()) {
                        GridCells.Fixed(3)
                    } else {
                        GridCells.Adaptive(minSize = 158.dp)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        bottom = 24.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        QuickStats(
                            eventsToday = totalToday,
                            recording = "${recordingCount}/${cameras.size}",
                            storagePercent = storagePct,
                        )
                    }

                    item(span = { GridItemSpan(maxLineSpan) }) {
                        FaceWatchCard(
                            events = faceToday,
                            onOpenAll = onOpenFaceEvents,
                            onOpenEvent = onOpenEvent,
                        )
                    }

                    item(span = { GridItemSpan(maxLineSpan) }) {
                        PlateWatchCard(
                            events = plateToday,
                            onOpenAll = onOpenPlates,
                            onOpenEvent = onOpenEvent,
                        )
                    }

                    items(cameras, key = { it }) { name ->
                        CameraCard(
                            name = name,
                            config = config.cameras[name],
                            fps = cameraFps(stats, name),
                            eventsToday = todayCounts[name] ?: 0,
                            latest = latest[name],
                            tick = tick,
                            onClick = {
                                runCatching { repo.warmStream(name) }
                                onOpenCamera(name)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BrandBar() {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.minhquanghp86.frigatenvr.ui.FriCamLogo(size = 28.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            "FriCam",
            color = IOSLabel,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            "Frigate NVR",
            color = IOSTertiaryLabel,
            fontSize = 11.sp,
        )
        Spacer(Modifier.weight(1f))
        Text(
            com.minhquanghp86.frigatenvr.ui.appVersionLabel,
            color = IOSTertiaryLabel,
            fontSize = 10.sp,
        )
    }
}

@Composable
private fun HomeHeader(
    cameraCount: Int,
    recordingCount: Int,
    lightTheme: Boolean,
    onToggleTheme: () -> Unit,
    notifyEnabled: Boolean,
    onToggleNotifications: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 18.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                "Camera",
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
                color = IOSLabel,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(7.dp)
                        .background(IOSGreen, RoundedCornerShape(99.dp)),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    "$cameraCount camera · $recordingCount đang ghi",
                    fontSize = 13.sp,
                    color = IOSSecondaryLabel,
                )
            }
        }
        IconButton(onClick = onToggleTheme) {
            Icon(
                if (lightTheme) Icons.Outlined.DarkMode else Icons.Outlined.LightMode,
                contentDescription = if (lightTheme) {
                    "Chuyển giao diện tối"
                } else {
                    "Chuyển giao diện sáng"
                },
                tint = IOSSecondaryLabel,
            )
        }
        Row(
            Modifier
                .clip(RoundedCornerShape(99.dp))
                .background(
                    if (notifyEnabled) IOSBlue.copy(alpha = 0.18f) else IOSCardHigh,
                )
                .clickable(onClick = onToggleNotifications)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (notifyEnabled) Icons.Outlined.NotificationsActive else Icons.Outlined.NotificationsOff,
                contentDescription = if (notifyEnabled) "Tắt thông báo" else "Bật thông báo",
                tint = if (notifyEnabled) IOSBlue else IOSSecondaryLabel,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                if (notifyEnabled) "Thông báo" else "Đã tắt",
                fontSize = 11.sp,
                color = if (notifyEnabled) IOSBlue else IOSSecondaryLabel,
                fontWeight = FontWeight.Medium,
            )
        }
        Spacer(Modifier.width(2.dp))
        IconButton(onClick = onRefresh) {
            if (refreshing) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Outlined.Refresh, contentDescription = "Tải lại", tint = IOSLabel)
            }
        }
    }
}

@Composable
private fun QuickStats(
    eventsToday: Int,
    recording: String,
    storagePercent: Double,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        StatTile(
            label = "Hôm nay",
            value = eventsToday.toString(),
            caption = "sự kiện",
            tint = IOSBlue,
            modifier = Modifier.weight(1f),
        )
        StatTile(
            label = "Đang ghi",
            value = recording,
            caption = "camera",
            tint = IOSGreen,
            modifier = Modifier.weight(1f),
        )
        StatTile(
            label = "Lưu trữ",
            value = "%.0f%%".format(storagePercent),
            caption = "đã dùng",
            tint = IOSOrange,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    caption: String,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(IOSCard)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(6.dp)
                    .background(tint, RoundedCornerShape(99.dp)),
            )
            Spacer(Modifier.width(5.dp))
            Text(label, fontSize = 11.sp, color = IOSSecondaryLabel)
        }
        Spacer(Modifier.height(4.dp))
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = IOSLabel)
        Text(caption, fontSize = 10.sp, color = IOSTertiaryLabel)
    }
}

@Composable
private fun CameraCard(
    name: String,
    config: com.minhquanghp86.frigatenvr.data.FrigateCameraConfig?,
    fps: Double?,
    eventsToday: Int,
    latest: FrigateEvent?,
    tick: Int,
    onClick: () -> Unit,
) {
    val repo = rememberRepo()
    Column(
        Modifier
            .tvFocusRing(RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .background(IOSCard)
            .clickable(onClick = onClick),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(Color.Black),
        ) {
            FrigateImage(
                url = repo.cameraLatest(name),
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                cacheKey = tick.toString(),
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0x44000000), Color(0x00000000), Color(0x33000000)),
                        ),
                    ),
            )
            Row(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    Modifier
                        .background(Color(0x99000000), RoundedCornerShape(99.dp))
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(5.dp)
                            .background(Color(0xFFFF453A), RoundedCornerShape(99.dp)),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("LIVE", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                }
                if (config?.recording == true) {
                    Text(
                        "REC",
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .background(Color(0x99000000), RoundedCornerShape(99.dp))
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                    )
                }
            }
            if (fps != null) {
                Text(
                    "%.1f fps".format(fps),
                    color = Color.White,
                    fontSize = 9.sp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .background(Color(0x99000000), RoundedCornerShape(99.dp))
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                )
            }
        }
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    name,
                    color = IOSLabel,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (config?.hasAudio == true) {
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        Icons.Outlined.MusicNote,
                        contentDescription = "Có audio",
                        modifier = Modifier.size(12.dp),
                        tint = IOSSecondaryLabel,
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                latest?.let { "${it.label} · ${relTime(it.startTime)}" } ?: "Chưa có sự kiện",
                color = IOSSecondaryLabel,
                fontSize = 11.sp,
                maxLines = 1,
            )
            Text(
                "$eventsToday sự kiện hôm nay",
                color = IOSTertiaryLabel,
                fontSize = 10.sp,
                maxLines = 1,
            )
        }
    }
}

private fun jsonNum(obj: kotlinx.serialization.json.JsonObject, key: String): Double? =
    (obj[key] as? kotlinx.serialization.json.JsonPrimitive)?.doubleOrNull

private fun cameraFps(
    stats: kotlinx.serialization.json.JsonObject?,
    camera: String,
): Double? {
    val cameras = stats?.get("cameras") as? kotlinx.serialization.json.JsonObject
    val cam = cameras?.get(camera) as? kotlinx.serialization.json.JsonObject
    return cam?.let { jsonNum(it, "camera_fps") }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraLiveScreen(
    modifier: Modifier = Modifier,
    camera: String,
    onBack: () -> Unit,
    onOpenEvent: (String) -> Unit = {},
    onOpenTimeline: (String) -> Unit = {},
    initialPanel: Int = 0,
) {
    val repo = rememberRepo()
    val context = LocalContext.current
    val activity = context as? android.app.Activity
    val rootView = LocalView.current
    val scope = rememberCoroutineScope()
    val isPip by com.minhquanghp86.frigatenvr.PipState.visible.collectAsState()
    val notifySet by repo.notifyCameras.collectAsState()
    val dataVersion by repo.dataVersion.collectAsState()

    var modeName by rememberSaveable { mutableStateOf(LiveMode.MJPEG.name) }
    var fps by rememberSaveable { mutableIntStateOf(8) }
    var height by rememberSaveable { mutableIntStateOf(480) }
    var fit by rememberSaveable { mutableStateOf(true) }
    var muted by rememberSaveable { mutableStateOf(false) }
    var showStats by rememberSaveable { mutableStateOf(false) }
    var chromeVisible by rememberSaveable { mutableStateOf(true) }
    var immersive by rememberSaveable { mutableStateOf(false) }
    var panel by rememberSaveable(camera, initialPanel) { mutableIntStateOf(initialPanel) }
    // Đồng hồ thời gian thực hiển thị trên khung live.
    var clockText by remember { mutableStateOf("") }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        val fmt = java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss")
        while (true) {
            clockText = java.time.LocalTime.now().format(fmt)
            delay(1_000)
        }
    }
    // Xem live: giữ màn hình sáng cho tới khi rời màn.
    com.minhquanghp86.frigatenvr.ui.KeepScreenOn()
    var showSettings by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var streamName by remember(camera) { mutableStateOf(camera) }
    var showCastDialog by remember { mutableStateOf(false) }
    // Frigate API không có endpoint cast -> cast HLS của go2rtc tới Chromecast/Android TV.
    val integrations by repo.integrations.collectAsState()
    val cast = com.minhquanghp86.frigatenvr.ui.cast.rememberCastSession(
        context = context,
        streamUrl = { runCatching { repo.go2rtcHls(streamName) }.getOrNull() },
        title = { "Camera $camera" },
    )
    androidx.compose.runtime.LaunchedEffect(cast.error) {
        cast.error?.let {
            android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_LONG).show()
            cast.clearError()
        }
    }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var bitmapSize by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var measuredFps by remember { mutableDoubleStateOf(0.0) }
    var webrtcReady by remember(camera) { mutableStateOf(false) }
    var playerReady by remember(camera) { mutableStateOf(false) }
    var playerError by remember(camera) { mutableStateOf<String?>(null) }
    var manualMode by remember(camera) { mutableStateOf(false) }
    var fallbackStage by remember(camera) { mutableIntStateOf(0) }
    var events by remember(camera) { mutableStateOf<List<FrigateEvent>>(emptyList()) }
    var onEnabled by remember(camera) { mutableStateOf(true) }
    var onDetect by remember(camera) { mutableStateOf(true) }
    var onRecord by remember(camera) { mutableStateOf(false) }
    var onSnapshot by remember(camera) { mutableStateOf(false) }
    var featureError by remember { mutableStateOf<String?>(null) }
    var eventsLoading by remember { mutableStateOf(false) }
    var allCameras by remember { mutableStateOf<List<String>>(emptyList()) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val mode = runCatching { LiveMode.valueOf(modeName) }.getOrDefault(LiveMode.AUTO)
    val notifyOnForCamera = notifySet.isEmpty() || camera in notifySet

    // HLS/MP4 đi qua go2rtc :1984 — server công khai (vd demo) không có.
    val lanModesAvailable = remember(camera) { runCatching { repo.go2rtcBase() }.isSuccess }
    LaunchedEffect(lanModesAvailable) {
        if (!lanModesAvailable &&
            (modeName == LiveMode.HLS.name || modeName == LiveMode.MP4.name)
        ) {
            modeName = LiveMode.AUTO.name
        }
    }
    LaunchedEffect(modeName, reloadKey) {
        playerReady = false
        playerError = null
    }
    // Ưu tiên độ trễ thấp: MJPEG → WebRTC → MP4 → HLS. Chọn tay trong dropdown thì không tự đổi.
    LaunchedEffect(
        camera, modeName, fallbackStage, manualMode, lanModesAvailable,
        error, webrtcReady, playerReady, playerError,
    ) {
        if (manualMode || fallbackStage >= 4) return@LaunchedEffect
        when (modeName) {
            LiveMode.MJPEG.name -> {
                if (error != null) {
                    fallbackStage = 1
                    modeName = LiveMode.WEBRTC.name
                    return@LaunchedEffect
                }
                delay(6_000)
                if (bitmap == null && error == null) {
                    fallbackStage = 1
                    modeName = LiveMode.WEBRTC.name
                }
            }

            LiveMode.WEBRTC.name -> {
                delay(10_000)
                if (!webrtcReady) {
                    if (lanModesAvailable) {
                        fallbackStage = 2
                        modeName = LiveMode.MP4.name
                    } else {
                        fallbackStage = 4
                        modeName = LiveMode.MJPEG.name
                    }
                }
            }

            LiveMode.MP4.name -> {
                if (playerError != null) {
                    fallbackStage = 3
                    modeName = LiveMode.HLS.name
                    return@LaunchedEffect
                }
                delay(10_000)
                if (!playerReady) {
                    fallbackStage = 3
                    modeName = if (lanModesAvailable) LiveMode.HLS.name else LiveMode.MJPEG.name
                }
            }

            LiveMode.HLS.name -> {
                if (playerError != null) {
                    fallbackStage = 4
                    modeName = LiveMode.MJPEG.name
                    return@LaunchedEffect
                }
                delay(10_000)
                if (!playerReady) {
                    fallbackStage = 4
                    modeName = LiveMode.MJPEG.name
                }
            }
        }
    }

    fun applyFullscreen(on: Boolean) {
        immersive = on
        chromeVisible = true
        panel = if (on) 0 else panel
        val act = activity ?: return
        rootView.post {
            runCatching {
                act.requestedOrientation = if (on) {
                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                } else {
                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
            }
            if (rootView.isAttachedToWindow) {
                runCatching {
                    val controller =
                        androidx.core.view.WindowCompat.getInsetsController(act.window, rootView)
                    if (on) {
                        controller.systemBarsBehavior =
                            androidx.core.view.WindowInsetsControllerCompat
                                .BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        controller.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                    } else {
                        controller.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                    }
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            activity?.requestedOrientation =
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    androidx.activity.compose.BackHandler(enabled = immersive) { applyFullscreen(false) }

    val notifyPermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            scope.launch {
                androidx.core.content.ContextCompat.startForegroundService(
                    context,
                    android.content.Intent(
                        context,
                        com.minhquanghp86.frigatenvr.notify.EventWatchService::class.java,
                    ),
                )
                repo.setNotifyEnabled(true)
            }
        }
    }

    fun setCameraNotify(on: Boolean) {
        scope.launch {
            val newSet: Set<String> = when {
                on -> if (notifySet.isEmpty()) emptySet() else notifySet + camera
                else -> if (notifySet.isEmpty()) allCameras.toSet() - camera else notifySet - camera
            }
            repo.setNotifyCameras(newSet)
            if (on) {
                val needPerm = android.os.Build.VERSION.SDK_INT >= 33 &&
                    androidx.core.content.ContextCompat.checkSelfPermission(
                        context,
                        android.Manifest.permission.POST_NOTIFICATIONS,
                    ) != android.content.pm.PackageManager.PERMISSION_GRANTED
                if (needPerm) {
                    notifyPermLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    androidx.core.content.ContextCompat.startForegroundService(
                        context,
                        android.content.Intent(
                            context,
                            com.minhquanghp86.frigatenvr.notify.EventWatchService::class.java,
                        ),
                    )
                    repo.setNotifyEnabled(true)
                }
            }
        }
    }

    LaunchedEffect(camera) {
        runCatching { repo.warmStream(camera) }
        val cfg = runCatching { repo.configCached() }.getOrNull()
        val cam = cfg?.cameras?.get(camera)
        streamName = cam?.liveStreamNames?.firstOrNull() ?: camera
        allCameras = cfg?.enabledCameras.orEmpty()
        onEnabled = cam?.enabled ?: true
        onDetect = cam?.detectOn ?: true
        onRecord = cam?.recording ?: false
        onSnapshot = cam?.snapshotsOn ?: false
    }

    LaunchedEffect(panel, camera, dataVersion) {
        if (panel != 1) return@LaunchedEffect
        eventsLoading = true
        events = runCatching {
            repo.call {
                events(
                    mapOf(
                        "cameras" to camera,
                        "limit" to "30",
                        "include_thumbnails" to "0",
                    ),
                )
            }
        }.getOrDefault(emptyList())
        eventsLoading = false
    }

    LaunchedEffect(camera, mode, fps, height, reloadKey, webrtcReady) {
        bitmap = null
        error = null
        measuredFps = 0.0
        if (mode != LiveMode.MJPEG && mode != LiveMode.AUTO) return@LaunchedEffect
        if (mode == LiveMode.AUTO && webrtcReady) return@LaunchedEffect

        val source = MjpegSource(repo.okhttp(), repo.cameraMjpeg(camera, fps, height))
        var windowStart = System.currentTimeMillis()
        var frames = 0
        try {
            source.frames().collect { frame ->
                bitmap = frame
                if (bitmapSize.isEmpty()) bitmapSize = "${frame.width}x${frame.height}"
                frames++
                val now = System.currentTimeMillis()
                if (now - windowStart >= 1000) {
                    measuredFps = frames * 1000.0 / (now - windowStart)
                    frames = 0
                    windowStart = now
                }
            }
            if (error == null && mode == LiveMode.MJPEG) error = "Luồng MJPEG đã đóng."
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (mode == LiveMode.MJPEG) error = e.message ?: "Không mở được luồng MJPEG."
        }
    }

    fun toggleFeature(feature: String, value: Boolean, revert: () -> Unit) {
        scope.launch {
            try {
                repo.setCameraFeature(camera, feature, value)
                featureError = null
            } catch (e: Exception) {
                revert()
                featureError = e.message ?: "Không đổi được $feature"
            }
        }
    }

    // HLS/MP4 đi qua go2rtc (:1984) — chỉ dùng được trong LAN. Với server công khai
    // (vd demo.frigate.video) hàm này ném lỗi; bắt lại để không crash lúc compose.
    val streamUrl = remember(mode, streamName) {
        runCatching {
            when (mode) {
                LiveMode.HLS -> repo.go2rtcHls(streamName)
                LiveMode.MP4 -> repo.go2rtcMp4(streamName)
                else -> null
            }
        }.getOrNull()
    }
    val streamError = if (streamUrl == null && (mode == LiveMode.HLS || mode == LiveMode.MP4)) {
        "Chế độ HLS/MP4 cần go2rtc trong LAN (:1984). Với server công khai hãy chọn WebRTC hoặc MJPEG."
    } else {
        null
    }

    Column(modifier.fillMaxSize().background(Color.Black)) {
        Box(
            Modifier
                .then(if (panel == 1) Modifier.weight(0.45f) else Modifier.weight(1f))
                .fillMaxWidth(),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        // Ở chế độ ngang, chạm chỉ ẩn/hiện nút; thoát bằng nút Toàn màn hình.
                        chromeVisible = !chromeVisible
                    },
                contentAlignment = Alignment.Center,
            ) {
                when {
                    mode == LiveMode.AUTO -> key(reloadKey) {
                        Box(Modifier.fillMaxSize()) {
                            if (!webrtcReady) {
                                val current = bitmap
                                if (current != null) {
                                    Image(
                                        bitmap = current.asImageBitmap(),
                                        contentDescription = "Camera $camera",
                                        contentScale = if (fit) ContentScale.Fit else ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    FrigateImage(
                                        url = repo.cameraLatest(camera),
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = if (fit) ContentScale.Fit else ContentScale.Crop,
                                    )
                                }
                            }
                            com.minhquanghp86.frigatenvr.ui.WebRtcLiveView(
                                endpoint = repo.webRtcEndpoint(camera),
                                modifier = if (webrtcReady) Modifier.fillMaxSize() else Modifier.size(1.dp),
                                fit = fit,
                                muted = muted,
                                showStats = showStats,
                                onFirstFrame = { webrtcReady = true },
                            )
                        }
                    }

                    mode == LiveMode.WEBRTC -> key(reloadKey) {
                        com.minhquanghp86.frigatenvr.ui.WebRtcLiveView(
                            endpoint = repo.webRtcEndpoint(camera),
                            modifier = Modifier.fillMaxSize(),
                            fit = fit,
                            muted = muted,
                            showStats = showStats,
                        )
                    }

                    streamUrl != null -> key(reloadKey) {
                        com.minhquanghp86.frigatenvr.ui.VideoPlayer(
                            url = streamUrl,
                            modifier = Modifier.fillMaxSize(),
                            fit = fit,
                            muted = muted,
                            onMutedChange = { muted = it },
                            onFirstFrame = { playerReady = true },
                            onPlayerError = { playerError = it },
                        )
                    }

                    else -> {
                        val current = bitmap
                        if (current != null) {
                            Image(
                                bitmap = current.asImageBitmap(),
                                contentDescription = "Camera $camera",
                                contentScale = if (fit) ContentScale.Fit else ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else if (error == null) {
                            FrigateImage(
                                url = repo.cameraLatest(camera),
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit,
                            )
                        }
                    }
                }

                if (streamError != null) {
                    Text(
                        streamError,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.padding(24.dp),
                    )
                }

                if (error != null && mode == LiveMode.MJPEG) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(16.dp),
                    ) {
                        Text(
                            error ?: "",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { modeName = LiveMode.WEBRTC.name }) {
                            Text("Thử WebRTC")
                        }
                    }
                }

                if (clockText.isNotEmpty()) {
                    Text(
                        clockText,
                        color = Color.White,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 56.dp, end = 8.dp)
                            .background(Color(0x88000000), RoundedCornerShape(6.dp))
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }

                if (mode == LiveMode.MJPEG && !muted) {
                    Text(
                        "MJPEG không có âm thanh · nhấn loa để nghe",
                        color = Color.White,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                            .background(Color(0xAA111111), RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }

                if (showStats && bitmap != null && (mode == LiveMode.MJPEG || mode == LiveMode.AUTO)) {
                    Text(
                        buildString {
                            append(String.format(Locale.getDefault(), "%.1f fps", measuredFps))
                            if (bitmapSize.isNotEmpty()) append(" · $bitmapSize")
                        },
                        color = Color.White,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                            .background(Color(0xAA111111), RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                    )
                }
            }

            if (chromeVisible && !isPip) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LiveIconButton(Icons.Outlined.ArrowBack, "Quay lại", onBack)
                    Spacer(Modifier.weight(1f))
                    LiveIconButton(Icons.Outlined.Article, "Sự kiện của camera") { panel = 1 }
                    LiveIconButton(
                        if (cast.connected) Icons.Outlined.CastConnected else Icons.Outlined.Cast,
                        if (cast.connected) "Đang phát lên TV" else "Phát lên TV",
                    ) {
                        if (!cast.available) {
                            android.widget.Toast.makeText(
                                context,
                                "Máy không có Google Play Services hoặc Cast chưa sẵn sàng.",
                                android.widget.Toast.LENGTH_LONG,
                            ).show()
                        } else {
                            showCastDialog = true
                        }
                    }
                    LiveIconButton(
                        if (muted) Icons.Outlined.VolumeOff else Icons.Outlined.VolumeUp,
                        if (muted) "Bật tiếng" else "Tắt tiếng",
                    ) {
                        if (mode == LiveMode.MJPEG) {
                            // MJPEG không có âm thanh: chuyển WebRTC (độ trễ thấp tiếp theo) để nghe.
                            muted = false
                            fallbackStage = 1
                            modeName = LiveMode.WEBRTC.name
                        } else {
                            muted = !muted
                        }
                    }
                    LiveIconButton(Icons.Outlined.PictureInPictureAlt, "Hình trong hình") {
                        if (android.os.Build.VERSION.SDK_INT >= 26 && activity != null) {
                            runCatching {
                                activity.enterPictureInPictureMode(
                                    android.app.PictureInPictureParams.Builder()
                                        .setAspectRatio(android.util.Rational(16, 9))
                                        .build(),
                                )
                            }
                        }
                    }
                    LiveIconButton(
                        if (immersive) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen,
                        "Toàn màn hình",
                    ) { applyFullscreen(!immersive) }
                    LiveIconButton(Icons.Outlined.Settings, "Cài đặt") { showSettings = true }
                }
            }
        }

        if (!isPip && !immersive) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Pill("Live", panel == 0, onClick = { panel = 0 })
                    Pill("Xem lại", false, onClick = { onOpenTimeline(camera) })
                }
                Text(
                    "Thông báo",
                    style = MaterialTheme.typography.labelMedium,
                    fontSize = 11.sp,
                    color = IOSSecondaryLabel,
                )
                Switch(
                    checked = notifyOnForCamera,
                    onCheckedChange = { setCameraNotify(it) },
                    colors = androidx.compose.material3.SwitchDefaults.colors(
                        checkedTrackColor = IOSGreen,
                        checkedThumbColor = Color.White,
                        uncheckedTrackColor = IOSCardHigh,
                        uncheckedThumbColor = Color.White,
                    ),
                )
            }
        }

        if (panel == 1 && !isPip && !immersive) {
            if (eventsLoading && events.isEmpty()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(0.55f),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator() }
            } else if (events.isEmpty()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(0.55f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Chưa có sự kiện cho camera này.", color = IOSSecondaryLabel)
                }
            } else {
                LazyColumn(
                    Modifier
                        .fillMaxWidth()
                        .weight(0.55f)
                        .background(IOSGroupedBackground),
                ) {
                    items(events, key = { it.id }) { e ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onOpenEvent(e.id) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .size(width = 96.dp, height = 54.dp)
                                    .background(Color(0xFF000000), RoundedCornerShape(6.dp)),
                            ) {
                                if (e.hasSnapshot) {
                                    FrigateImage(
                                        url = repo.eventThumbnail(e.id),
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop,
                                        fallbackUrl = repo.bestSnapshot(e.camera, e.label),
                                    )
                                } else if (e.camera.isNotBlank() && e.label.isNotBlank()) {
                                    FrigateImage(
                                        url = repo.bestSnapshot(e.camera, e.label),
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop,
                                    )
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    e.displayLabel + (e.subLabelDisplay?.let { " · $it" } ?: ""),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = IOSLabel,
                                    maxLines = 1,
                                )
                                Text(
                                    "${relTime(e.startTime)} · ${fmtDateTime(e.startTime)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = IOSSecondaryLabel,
                                )
                            }
                            Icon(
                                Icons.Outlined.ChevronRight,
                                contentDescription = null,
                                tint = IOSTertiaryLabel,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCastDialog) {
        com.minhquanghp86.frigatenvr.ui.cast.CastDeviceDialog(
            onDismiss = { showCastDialog = false },
            onStop = if (cast.connected) cast.stop else null,
            haConfigured = integrations.haUrl.isNotBlank() && integrations.haToken.isNotBlank(),
            onLoadHaPlayers = { repo.haMediaPlayers() },
            onCastHa = { entityId ->
                repo.haCast(
                    entityId = entityId,
                    hlsUrl = repo.go2rtcHls(streamName),
                    mp4Url = repo.go2rtcMp4(streamName),
                )
            },
        )
    }

    if (showSettings) {
        ModalBottomSheet(
            onDismissRequest = { showSettings = false },
            sheetState = sheetState,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Camera $camera", style = MaterialTheme.typography.titleMedium)

                ToggleRow("Camera", onEnabled) { v ->
                    onEnabled = v
                    toggleFeature("enabled", v) { onEnabled = !v }
                }
                ToggleRow("Phát hiện đối tượng", onDetect) { v ->
                    onDetect = v
                    toggleFeature("detect", v) { onDetect = !v }
                }
                ToggleRow("Ghi hình", onRecord) { v ->
                    onRecord = v
                    toggleFeature("recordings", v) { onRecord = !v }
                }
                ToggleRow("Ảnh chụp", onSnapshot) { v ->
                    onSnapshot = v
                    toggleFeature("snapshots", v) { onSnapshot = !v }
                }
                featureError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                }
                androidx.compose.material3.HorizontalDivider()

                DropdownField(
                    label = "Luồng",
                    value = mode.label,
                    options = LiveMode.values()
                        .filter {
                            lanModesAvailable || (it != LiveMode.HLS && it != LiveMode.MP4)
                        }
                        .map { it.name to it.label },
                    onSelect = {
                        manualMode = true
                        fallbackStage = 0
                        modeName = it
                    },
                )
                if (mode == LiveMode.MJPEG) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DropdownField(
                            label = "FPS",
                            value = "$fps",
                            options = FPS_OPTIONS.map { it.toString() to "$it fps" },
                            onSelect = { fps = it.toIntOrNull() ?: fps },
                        )
                        DropdownField(
                            label = "Chất lượng",
                            value = "${height}p",
                            options = HEIGHT_OPTIONS.map { it.toString() to "${it}p" },
                            onSelect = { height = it.toIntOrNull() ?: height },
                        )
                    }
                }
                ToggleRow("Hiện thống kê", showStats) { showStats = it }
                if (mode == LiveMode.WEBRTC || mode == LiveMode.AUTO) {
                    ToggleRow("Tắt tiếng", muted) { muted = it }
                }
                ToggleRow("Vừa khung (fit)", fit) { fit = it }

                OutlinedButton(
                    onClick = {
                        reloadKey++
                        showSettings = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Kết nối lại")
                }
            }
        }
    }
}

@Composable
private fun LiveIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .tvFocusRing(RoundedCornerShape(10.dp), width = 2.dp)
            .size(40.dp)
            .background(Color(0x99202429), RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center,
    ) {
        IconButton(onClick = onClick) {
            Icon(icon, contentDescription = label, tint = Color.White)
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private enum class LiveMode(val label: String) {
    AUTO("Tự động (ảnh → WebRTC)"),
    WEBRTC("WebRTC (Frigate)"),
    MP4("MP4 (go2rtc)"),
    HLS("HLS (go2rtc)"),
    MJPEG("MJPEG (Frigate)"),
}

@Composable
private fun DropdownField(
    label: String,
    value: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        AssistChip(
            onClick = { open = true },
            label = { Text("$label: $value", fontSize = 12.sp) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (key, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = {
                        open = false
                        onSelect(key)
                    },
                )
            }
        }
    }
}
