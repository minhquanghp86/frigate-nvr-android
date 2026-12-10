package com.minhquanghp86.frigatenvr

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import com.minhquanghp86.frigatenvr.notify.DeepLinks
import com.minhquanghp86.frigatenvr.notify.Notify
import com.minhquanghp86.frigatenvr.ui.AppRoot
import com.minhquanghp86.frigatenvr.ui.FrigateTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Trạng thái Picture-in-Picture để UI ẩn thanh công cụ khi cửa sổ thu nhỏ. */
object PipState {
    private val _visible = MutableStateFlow(false)
    val visible: StateFlow<Boolean> = _visible

    fun set(value: Boolean) {
        _visible.value = value
    }
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        // Giao diện app luôn nền tối: ép icon thanh hệ thống màu sáng để không mất icon
        // khi điện thoại đang ở chế độ sáng (bắt buộc từ targetSdk 35+).
        com.minhquanghp86.frigatenvr.ui.ThemeState.load(this)
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        Notify.ensureChannels(this)
        handleIntent(intent)
        val content = androidx.compose.ui.platform.ComposeView(this).apply {
            setContent {
                FrigateTheme {
                    AppRoot()
                }
            }
        }
        if (android.os.Build.VERSION.SDK_INT < 26) {
            // Android 6/7 + Compose 1.7: khi có dịch vụ trợ năng đang bật, event
            // TYPE_VIEW_TEXT_CHANGED bị recycle 2 lần -> IllegalStateException
            // "Already in the pool!" ngay khi nhập liệu. Chặn event a11y của app
            // trên máy cũ (TV box) để không crash; app không cần trợ năng.
            val root = object : android.widget.FrameLayout(this) {
                override fun requestSendAccessibilityEvent(
                    child: android.view.View,
                    event: android.view.accessibility.AccessibilityEvent,
                ): Boolean = true
            }
            root.addView(
                content,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setContentView(root)
        } else {
            setContentView(content)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        PipState.set(isInPictureInPictureMode)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        // Thông báo: mở đúng trang sự kiện và phát clip của sự kiện đó.
        val eventId = intent.getStringExtra(EXTRA_EVENT_ID)
        if (eventId != null) {
            DeepLinks.openEvent(eventId, intent.getStringExtra(EXTRA_CAMERA))
            intent.removeExtra(EXTRA_EVENT_ID)
            intent.removeExtra(EXTRA_CAMERA)
            intent.removeExtra(EXTRA_OPEN_EVENTS)
            return
        }
        val camera = intent.getStringExtra(EXTRA_CAMERA) ?: return
        DeepLinks.openCamera(camera, intent.getBooleanExtra(EXTRA_OPEN_EVENTS, false))
        intent.removeExtra(EXTRA_CAMERA)
        intent.removeExtra(EXTRA_OPEN_EVENTS)
    }

    companion object {
        const val EXTRA_EVENT_ID = "frigate_event_id"
        const val EXTRA_CAMERA = "frigate_camera"
        const val EXTRA_OPEN_EVENTS = "frigate_open_events"
    }
}
