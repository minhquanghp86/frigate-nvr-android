package com.minhquanghp86.frigatenvr.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import com.minhquanghp86.frigatenvr.ui.FrigateImage
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.minhquanghp86.frigatenvr.data.MediaSaver
import com.minhquanghp86.frigatenvr.ui.ErrorBox
import com.minhquanghp86.frigatenvr.ui.IOSBlue
import com.minhquanghp86.frigatenvr.ui.IOSCard
import com.minhquanghp86.frigatenvr.ui.IOSGreen
import com.minhquanghp86.frigatenvr.ui.IOSLabel
import com.minhquanghp86.frigatenvr.ui.IOSOrange
import com.minhquanghp86.frigatenvr.ui.IOSRed
import com.minhquanghp86.frigatenvr.ui.IOSSecondaryLabel
import com.minhquanghp86.frigatenvr.ui.IosDropdown
import com.minhquanghp86.frigatenvr.ui.IosGroup
import com.minhquanghp86.frigatenvr.ui.LargeTitleHeader
import com.minhquanghp86.frigatenvr.ui.Pill
import com.minhquanghp86.frigatenvr.ui.SectionTitle
import com.minhquanghp86.frigatenvr.ui.TimelineViewModel
import com.minhquanghp86.frigatenvr.ui.VideoPlayer
import com.minhquanghp86.frigatenvr.ui.rememberRepo
import com.minhquanghp86.frigatenvr.ui.rememberIsTv
import com.minhquanghp86.frigatenvr.ui.tvFocusRing
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dayFmt = DateTimeFormatter.ofPattern("EEEE, dd/MM/yyyy", Locale.getDefault())
private const val HOUR_DP = 88f

@Composable
fun TimelineScreen(
    modifier: Modifier = Modifier,
    initialCamera: String? = null,
    showBack: Boolean = false,
    onBack: () -> Unit = {},
    onFullscreen: (String, Long) -> Unit = { _, _ -> },
) {
    val vm: TimelineViewModel = viewModel()
    val cameras by vm.cameras.collectAsState()
    val camera by vm.camera.collectAsState()
    val days by vm.days.collectAsState()
    val hours by vm.hours.collectAsState()
    val dayEvents by vm.dayEvents.collectAsState()
    val loading by vm.loading.collectAsState()
    val error by vm.error.collectAsState()
    val playing by vm.playing.collectAsState()

    val repo = rememberRepo()
    val isTv = rememberIsTv()
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val stripScroll = rememberScrollState()

    var selectedDay by rememberSaveable { mutableStateOf<String?>(null) }
    var minutes by rememberSaveable { mutableFloatStateOf(12f * 60f) }
    var startPosMs by rememberSaveable { mutableLongStateOf(0L) }
    var autoPlayed by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var previewMinutes by remember { mutableStateOf<Float?>(null) }
    // ---- Mô hình thời gian theo segment ghi hình thật của Frigate ----
    // Playlist HLS của một giờ KHÔNG bắt đầu đúng HH:00:00 (đo thực tế: 08:00:06) và có thể
    // thiếu đoạn (gap), nên không thể tính "giờ = đầu giờ + position". Ta lấy danh sách segment
    // từ /api/{cam}/recordings rồi map offset giây <-> epoch tuyệt đối.
    var playSegs by remember { mutableStateOf<List<Pair<Double, Double>>>(emptyList()) }
    var playHour by remember { mutableIntStateOf(-1) }
    var playGen by remember { mutableIntStateOf(0) }
    var videoRestart by remember { mutableIntStateOf(0) }
    var displayEnabled by remember { mutableStateOf(true) }
    var lastPosMs by remember { mutableLongStateOf(0L) }
    var watchdogArmed by remember { mutableStateOf(false) }
    var playbackHourStart by remember { mutableStateOf(0f) }
    var autoAdvancedHour by remember { mutableStateOf(-1) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(cameras, initialCamera) {
        if (initialCamera != null && cameras.contains(initialCamera) && camera != initialCamera) {
            vm.setCamera(initialCamera)
        }
    }

    LaunchedEffect(days) {
        if (selectedDay == null || selectedDay !in days) selectedDay = days.firstOrNull()
    }

    LaunchedEffect(selectedDay, camera) {
        vm.stop()
        val day = selectedDay ?: return@LaunchedEffect
        vm.loadDayEvents(day)
        minutes = 0f
        autoPlayed = false
        playSegs = emptyList()
        playHour = -1
        autoAdvancedHour = -1
        lastPosMs = 0L
    }

    // Ngày hôm nay chỉ cho phép tới thời điểm hiện tại (chưa có dữ liệu tương lai).
    fun nowMinutes(): Float {
        val now = java.time.LocalTime.now()
        // Lùi 1 phút để chắc chắn nằm trong đoạn bản ghi đã có (giờ hiện tại chưa đóng file).
        return ((now.hour * 60 + now.minute) - 1).coerceAtLeast(0).toFloat()
    }

    fun maxMinutesFor(day: String?): Float =
        if (day != null && day == java.time.LocalDate.now().toString()) nowMinutes() else 1439f

    fun dayEpoch(day: String): Long =
        ZonedDateTime.of(LocalDate.parse(day), LocalTime.MIDNIGHT, ZoneId.systemDefault())
            .toEpochSecond()

    fun playAt(value: Float) {
        val day = selectedDay ?: return
        val cam = camera ?: return
        val clamped = value.coerceIn(0f, maxMinutesFor(day))
        minutes = clamped
        val targetEpoch = dayEpoch(day) + (clamped * 60f).toLong()
        val hour = (clamped.toInt() / 60).coerceIn(0, 23)
        val hourStart = dayEpoch(day) + hour * 3600L
        val gen = ++playGen
        // Tạm khoá cập nhật từ player cũ cho tới khi có segment của giờ mới.
        displayEnabled = false
        scope.launch {
            val segs = runCatching { repo.recordingSegments(cam, hourStart, hourStart + 3600) }
                .getOrDefault(emptyList())
                .filter { it.first >= hourStart.toDouble() && it.first < (hourStart + 3600).toDouble() }
                .sortedBy { it.first }
            if (gen != playGen) return@launch
            playSegs = segs
            playHour = hour
            playbackHourStart = hour * 60f
            val offsetSec = if (segs.isEmpty()) {
                (targetEpoch - hourStart).coerceAtLeast(0L).toDouble()
            } else {
                offsetForEpoch(segs, targetEpoch)
            }
            startPosMs = (offsetSec * 1000.0).toLong()
            // Tạo player mới để seek chắc chắn được áp dụng (seek trong player cũ đôi khi
            // bị bỏ qua khi cùng URL, khiến video đứng ở vị trí cũ trong khi nhãn đã nhảy).
            videoRestart++
            watchdogArmed = true
            // Giữ nhãn ở mốc đích cho tới khi player thực sự seek tới (tránh nháy về đầu giờ).
            vm.play(day, "%02d".format(hour))
        }
    }

    // Phát ngay khi vào tab: hôm nay phát từ THỜI ĐIỂM HIỆN TẠI; ngày cũ phát 00:00
    // (nếu giờ 0 không có bản ghi thì phát khung sớm nhất có dữ liệu).
    LaunchedEffect(selectedDay, camera, hours) {
        if (autoPlayed) return@LaunchedEffect
        val day = selectedDay ?: return@LaunchedEffect
        if (camera == null) return@LaunchedEffect
        val dayHours = hours.firstOrNull { it.day == day }?.hours ?: return@LaunchedEffect
        val minute = if (day == java.time.LocalDate.now().toString()) {
            nowMinutes()
        } else {
            val firstHour = dayHours.mapNotNull { it.hour.toIntOrNull() }.minOrNull() ?: 0
            if (firstHour <= 0) 0f else firstHour * 60f
        }
        autoPlayed = true
        playAt(minute)
    }

    // Watchdog: nếu sau 6 s player vẫn chưa tới mốc seek (seek bị bỏ qua), tạo lại player 1 lần.
    LaunchedEffect(playGen) {
        if (playGen == 0) return@LaunchedEffect
        val gen = playGen
        kotlinx.coroutines.delay(6_000)
        // Đọc lại startPosMs SAU khi coroutine tải segment đã gán (tránh đọc giá trị cũ = 0).
        val target = startPosMs
        if (gen == playGen && watchdogArmed && kotlin.math.abs(lastPosMs - target) > 8_000L) {
            watchdogArmed = false
            videoRestart++
            // Không để nhãn bị "đóng băng" mãi nếu seek vẫn không áp dụng.
            displayEnabled = true
        }
    }

    val notifyPermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { }

    fun ensureNotifyPermission() {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifyPermLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    fun downloadAt(value: Float) {
        val day = selectedDay ?: return
        val cam = camera ?: return
        val hour = value.toInt().coerceIn(0, 1439) / 60
        scope.launch {
            saving = true
            ensureNotifyPermission()
            val start = ZonedDateTime.of(
                LocalDate.parse(day),
                LocalTime.of(hour, 0),
                ZoneId.systemDefault(),
            ).toEpochSecond()
            val end = start + 3600

            message = "Đang tạo export…"
            var downloadUrl: String? = null

            // 1) Export qua job (có tiến trình, file chuẩn của Frigate)
            val exportId = runCatching { repo.createExport(cam, start, end) }.getOrNull()
            if (exportId != null) {
                var finished = false
                for (i in 0 until 90) {
                    val progress = runCatching { repo.exportProgress(exportId) }.getOrNull()
                    if (progress == null) {
                        // job đã xong và bị xoá khỏi bộ nhớ
                        finished = true
                        break
                    }
                    val stepLabel = when (progress.step) {
                        "queued" -> "xếp hàng"
                        "preparing" -> "chuẩn bị"
                        "encoding", "copying" -> "cắt/copy bản ghi"
                        "encoding_retry" -> "thử lại"
                        "finalizing" -> "hoàn tất file"
                        else -> progress.step
                    }
                    message = "Bước 1/2 · Frigate đang tạo file ($stepLabel) " +
                        "${progress.percent.toInt()}%"
                    if (progress.status == "success") {
                        finished = true
                        break
                    }
                    if (progress.status == "failed" || progress.status == "cancelled") {
                        message = "Export lỗi — thử tải trực tiếp"
                        break
                    }
                    kotlinx.coroutines.delay(2_000)
                }
                if (finished) {
                    // chờ dòng export xuất hiện trong DB
                    for (i in 0 until 6) {
                        downloadUrl = runCatching { repo.exportDownloadUrl(exportId) }.getOrNull()
                        if (downloadUrl != null) break
                        kotlinx.coroutines.delay(1_000)
                    }
                }
            }

            if (downloadUrl == null) {
                message = "Tải trực tiếp khung giờ…"
                downloadUrl = repo.clipRange(cam, start, end)
            }

            val saved = MediaSaver.save(
                context = context,
                client = repo.okhttp(),
                url = downloadUrl,
                fileName = "frigate-$cam-$day-$hour.mp4",
                mime = "video/mp4",
                onProgress = { percent ->
                    message = if (percent == null) {
                        "Bước 2/2 · Đang tải về máy…"
                    } else {
                        "Bước 2/2 · Đang tải về máy $percent%"
                    }
                },
            )
            message = saved?.let { "Đã lưu: $it" } ?: "Không tải được khung giờ này"
            saving = false
        }
    }

    /** Tải nhanh: cắt trực tiếp clip.mp4 của khung giờ (không qua export job). */
    fun fastDownloadAt(value: Float) {
        val day = selectedDay ?: return
        val cam = camera ?: return
        val hour = value.toInt().coerceIn(0, 1439) / 60
        scope.launch {
            saving = true
            ensureNotifyPermission()
            val start = ZonedDateTime.of(
                LocalDate.parse(day),
                LocalTime.of(hour, 0),
                ZoneId.systemDefault(),
            ).toEpochSecond()
            message = "Tải nhanh: đang lấy dữ liệu từ Frigate…"
            val saved = MediaSaver.save(
                context = context,
                client = repo.okhttp(),
                url = repo.clipRange(cam, start, start + 3600),
                fileName = "frigate-$cam-$day-$hour.mp4",
                mime = "video/mp4",
                onProgress = { percent ->
                    message = if (percent == null) {
                        "Đang tải nhanh…"
                    } else {
                        "Đang tải nhanh… $percent%"
                    }
                },
            )
            message = saved?.let { "Đã lưu: $it" } ?: "Không tải được khung giờ này"
            saving = false
        }
    }

    Column(modifier.fillMaxSize()) {
        LargeTitleHeader(
            title = "Xem lại",
            subtitle = camera?.let { "Ghi hình · $it" } ?: "Ghi hình",
            trailing = {
                if (showBack) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Outlined.ArrowBack, contentDescription = "Quay lại", tint = IOSLabel)
                    }
                } else {
                    IconButton(onClick = { vm.refresh() }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Tải lại", tint = IOSBlue)
                    }
                }
            },
        )

        if (!showBack && cameras.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(cameras) { name ->
                    Pill(name, name == camera, onClick = { vm.setCamera(name) })
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        when {
            loading && days.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                CircularProgressIndicator()
            }

            error != null && days.isEmpty() -> ErrorBox(error!!, onRetry = { vm.refresh() })

            days.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                Text("Frigate chưa có bản ghi nào.", color = IOSSecondaryLabel)
            }

            else -> {
                SectionTitle("Ngày ghi hình")
                IosGroup {
                    val dayValue = selectedDay?.let {
                        runCatching { LocalDate.parse(it).format(dayFmt) }.getOrDefault(it)
                    } ?: "—"
                    IosDropdown(
                        label = "Ngày",
                        value = dayValue,
                        options = days.map { day ->
                            day to runCatching {
                                LocalDate.parse(day).format(dayFmt)
                            }.getOrDefault(day)
                        },
                        onSelect = { selectedDay = it },
                    )
                }

                Spacer(Modifier.height(10.dp))

                Box(
                    // TV: video co giãn theo phần còn lại để timeline luôn hiện; điện thoại giữ 16:9.
                    if (isTv) {
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .weight(1f)
                            .background(Color.Black)
                    } else {
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .aspectRatio(16f / 9f)
                            .background(Color.Black)
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    val stream = playing
                    if (stream != null) {
                        VideoPlayer(
                            url = stream,
                            startPositionMs = startPosMs,
                            restartToken = videoRestart,
                            onPosition = { pos, dur ->
                                lastPosMs = pos
                                if (!displayEnabled && pos >= startPosMs - 2_000L) {
                                    displayEnabled = true
                                }
                                if (previewMinutes == null && displayEnabled) {
                                    val day = selectedDay
                                    if (day != null && playHour >= 0) {
                                        val base = dayEpoch(day)
                                        val epoch = if (playSegs.isEmpty()) {
                                            base + playHour * 3600L + pos / 1000L
                                        } else {
                                            epochForOffset(playSegs, pos / 1000.0)
                                        }
                                        minutes = (((epoch - base) / 60.0).toFloat())
                                            .coerceIn(0f, maxMinutesFor(day))
                                    }
                                    // Hết đoạn ghi của giờ hiện tại -> tự phát tiếp giờ kế (nếu còn dữ liệu).
                                    if (dur > 0 && pos >= dur - 1_500) {
                                        val nextStart = playbackHourStart + 60f
                                        val maxMin = maxMinutesFor(day)
                                        val nextHour = (nextStart / 60).toInt()
                                        if (nextStart < maxMin && autoAdvancedHour != nextHour) {
                                            autoAdvancedHour = nextHour
                                            playAt(nextStart)
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                            onFullscreen = {
                                // Nhả player nội tuyến trước khi mở player toàn màn hình
                                // (tránh 2 ExoPlayer cùng giải mã làm app bị kill).
                                vm.stop()
                                onFullscreen(stream, startPosMs)
                            },
                        )
                    }
                    if (stream == null) {
                        Text(
                            if (isTv) "Dùng ◀ ▶ chọn thời điểm · OK để phát"
                            else "Chạm vào timeline bên dưới để xem",
                            color = IOSSecondaryLabel,
                            fontSize = 13.sp,
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Khung xem trước LUÔN chiếm chỗ cố định để timeline không bị đẩy lên/xuống khi kéo.
                val preview = previewMinutes
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (preview != null && camera != null && selectedDay != null) {
                        val epoch = java.time.LocalDate.parse(selectedDay!!)
                            .atStartOfDay(java.time.ZoneId.systemDefault())
                            .plusSeconds((preview * 60).toLong())
                            .toEpochSecond()
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(IOSCard)
                                .padding(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FrigateImage(
                                url = repo.recordingSnapshot(camera!!, epoch.toDouble(), height = 144),
                                modifier = Modifier
                                    .width(96.dp)
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(6.dp)),
                                contentScale = ContentScale.Crop,
                                cacheKey = "%d".format(preview.toInt()),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                fmtMinutesOfDay(preview),
                                color = IOSLabel,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))

                // Timeline cuộn kiểu Frigate: vạch giờ, vùng có ghi hình, sự kiện tô màu.
                val day = selectedDay
                val hoursForDay = day?.let { d -> hours.firstOrNull { it.day == d }?.hours.orEmpty() }
                    .orEmpty()
                val eventsForDay = dayEvents
                val dayStartEpoch = day?.let {
                    ZonedDateTime.of(LocalDate.parse(it), LocalTime.MIDNIGHT, ZoneId.systemDefault())
                        .toEpochSecond()
                } ?: 0L
                val textMeasurer = rememberTextMeasurer()

                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .background(IOSCard, RoundedCornerShape(12.dp))
                        .horizontalScroll(stripScroll),
                ) {
                    Canvas(
                        Modifier
                            .width((24 * HOUR_DP).dp)
                            .height(104.dp)
                            .heightIn(min = 40.dp)
                            .then(
                                if (isTv) {
                                    Modifier
                                        .tvFocusRing(RoundedCornerShape(12.dp), width = 2.dp)
                                        .focusable()
                                        .onKeyEvent { e ->
                                            if (e.type != KeyEventType.KeyDown) {
                                                return@onKeyEvent false
                                            }
                                            val max = selectedDay?.let { maxMinutesFor(it) } ?: 1440f
                                            when (e.key) {
                                                Key.DirectionLeft -> {
                                                    minutes = (minutes - 5f)
                                                        .coerceIn(0f, max)
                                                    previewMinutes = minutes
                                                    true
                                                }

                                                Key.DirectionRight -> {
                                                    minutes = (minutes + 5f)
                                                        .coerceIn(0f, max)
                                                    previewMinutes = minutes
                                                    true
                                                }

                                                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                                    playAt(minutes)
                                                    true
                                                }

                                                else -> false
                                            }
                                        }
                                } else {
                                    Modifier
                                },
                            )
                            .pointerInput(day) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val width = size.width.toFloat()
                                    val handleX = (minutes / 1440f) * width
                                    val onHandle =
                                        kotlin.math.abs(down.position.x - handleX) <= 28.dp.toPx()
                                    if (onHandle) {
                                        // Kéo riêng thanh thời gian; dải đứng im (consume sự kiện).
                                        var changed = false
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes
                                                .firstOrNull { it.id == down.id } ?: break
                                            if (!change.pressed) break
                                            val dx = change.position.x - change.previousPosition.x
                                            if (dx != 0f) {
                                                minutes = (minutes + dx / width * 1440f)
                                                    .coerceIn(0f, maxMinutesFor(day))
                                                previewMinutes = minutes
                                                changed = true
                                                change.consume()
                                            }
                                        }
                                        previewMinutes = null
                                        if (changed) playAt(minutes)
                                    } else {
                                        // Không chạm thanh: nếu là tap thì chọn thời điểm,
                                        // nếu là kéo thì nhường cho dải cuộn.
                                        var moved = false
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes
                                                .firstOrNull { it.id == down.id } ?: break
                                            if (!change.pressed) break
                                            if (change.isConsumed) {
                                                moved = true
                                                break
                                            }
                                            if ((change.position - down.position).getDistance() >
                                                viewConfiguration.touchSlop
                                            ) {
                                                moved = true
                                                break
                                            }
                                        }
                                        if (!moved) {
                                            minutes = ((down.position.x / width) * 1440f)
                                                .coerceIn(0f, maxMinutesFor(day))
                                            playAt(minutes)
                                        }
                                    }
                                }
                            },
                    ) {
                        val w = size.width
                        val h = size.height
                        // Lúc xoay màn hình/measure lại, Canvas có thể bị đo 0 -> drawText sẽ
                        // ném "maxHeight(-4) must be >= minHeight(0)". Bỏ qua khi chưa có kích thước.
                        if (w <= 0f || h <= 4f) return@Canvas
                        val pxPerMin = w / 1440f
                        val top = 26f
                        val bottom = h - 12f

                        // vùng có ghi hình
                        for (rec in hoursForDay) {
                            val hour = rec.hour.toIntOrNull() ?: continue
                            val x = hour * 60 * pxPerMin
                            val frac = (rec.duration.toFloat() / 3600f).coerceIn(0.03f, 1f)
                            drawRoundRect(
                                color = IOSGreen.copy(alpha = 0.22f),
                                topLeft = Offset(x, top),
                                size = Size(60 * pxPerMin * frac, bottom - top),
                                cornerRadius = CornerRadius(3f, 3f),
                            )
                        }

                        // vạch giờ + nhãn mỗi 2 giờ
                        for (hour in 0..24) {
                            val x = hour * 60 * pxPerMin
                            drawLine(
                                color = Color(0x22FFFFFF),
                                start = Offset(x, top),
                                end = Offset(x, bottom),
                                strokeWidth = 1f,
                            )
                            if (hour % 2 == 0 && hour < 24 && h > 20f) {
                                drawText(
                                    textMeasurer = textMeasurer,
                                    text = "%02d:00".format(hour),
                                    topLeft = Offset(x + 3f, 4f),
                                    style = TextStyle(color = IOSSecondaryLabel, fontSize = 9.sp),
                                )
                            }
                        }

                        // sự kiện: vạch màu theo nhãn
                        for (e in eventsForDay) {
                            val minuteOfDay = ((e.startTime - dayStartEpoch) / 60.0).toFloat()
                            if (minuteOfDay < 0f || minuteOfDay > 1440f) continue
                            val x = minuteOfDay * pxPerMin
                            val color = when (e.label) {
                                "person" -> IOSBlue
                                "car", "truck", "bus", "motorcycle", "bicycle" -> IOSOrange
                                "dog", "cat", "bird", "horse" -> IOSGreen
                                else -> IOSRed
                            }
                            drawLine(
                                color = color.copy(alpha = 0.85f),
                                start = Offset(x, top + 4f),
                                end = Offset(x, bottom - 4f),
                                strokeWidth = 3f,
                            )
                        }

                        // playhead + bong bóng thời gian
                        val px = minutes * pxPerMin
                        drawLine(
                            color = IOSOrange,
                            start = Offset(px, 0f),
                            end = Offset(px, h),
                            strokeWidth = 2f,
                            pathEffect = androidx.compose.ui.graphics.PathEffect
                                .dashPathEffect(floatArrayOf(8f, 6f), 0f),
                        )
                        val label = fmtMinutesOfDay(minutes)
                        val bubble = textMeasurer.measure(
                            label,
                            style = TextStyle(color = Color.White, fontSize = 11.sp),
                        )
                        val bw = bubble.size.width + 16f
                        val bh = bubble.size.height + 8f
                        val bx = (px - bw / 2).coerceIn(0f, (w - bw).coerceAtLeast(0f))
                        if (h > bh + 12f) {
                            drawRoundRect(
                                color = IOSRed,
                                topLeft = Offset(bx, h - bh - 2f),
                                size = Size(bw, bh),
                                cornerRadius = CornerRadius(bh / 2, bh / 2),
                            )
                            drawText(
                                textMeasurer = textMeasurer,
                                text = label,
                                topLeft = Offset(bx + 8f, h - bh + 2f),
                                style = TextStyle(color = Color.White, fontSize = 11.sp),
                            )
                        }
                        // tay nắm để kéo thanh thời gian
                        drawCircle(
                            color = IOSOrange,
                            radius = 7f,
                            center = Offset(px, top - 8f),
                        )
                    }
                }

                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        fmtMinutesOfDay(minutes),
                        style = MaterialTheme.typography.titleMedium,
                        color = IOSLabel,
                    )
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(onClick = { playAt(minutes) }) { Text("Phát", fontSize = 13.sp) }
                    OutlinedButton(onClick = { downloadAt(minutes) }, enabled = !saving) {
                        if (saving) {
                            CircularProgressIndicator(Modifier.width(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text("Tải", fontSize = 13.sp)
                    }
                    OutlinedButton(onClick = { fastDownloadAt(minutes) }, enabled = !saving) {
                        Text("Tải nhanh", fontSize = 13.sp)
                    }
                }

                message?.let {
                    Text(
                        it,
                        fontSize = 12.sp,
                        color = IOSGreen,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }

                Text(
                    "Chạm vào timeline để chọn thời điểm · vạch xanh = có ghi hình, " +
                        "vạch màu = sự kiện (xanh dương: người, cam: xe, đỏ: khác).",
                    fontSize = 11.sp,
                    color = IOSSecondaryLabel,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
        }
    }
}


/** Định dạng phút-trong-ngày thành HH:mm:ss (dùng cho timeline). */
/** Offset (giây) trong playlist ứng với epoch tuyệt đối. */
private fun offsetForEpoch(segs: List<Pair<Double, Double>>, target: Long): Double {
    var acc = 0.0
    val t = target.toDouble()
    for ((start, end) in segs) {
        if (t <= start) return acc
        if (t < end) return acc + (t - start)
        acc += (end - start)
    }
    return acc
}

/** Epoch tuyệt đối ứng với offset (giây) trong playlist. */
private fun epochForOffset(segs: List<Pair<Double, Double>>, offset: Double): Long {
    var acc = 0.0
    for ((start, end) in segs) {
        val d = end - start
        if (offset < acc + d) return (start + (offset - acc)).toLong()
        acc += d
    }
    return segs.lastOrNull()?.second?.toLong() ?: 0L
}

private fun fmtMinutesOfDay(minutesOfDay: Float): String {
    val total = (minutesOfDay * 60).toInt().coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return "%02d:%02d:%02d".format(h, m, s)
}
