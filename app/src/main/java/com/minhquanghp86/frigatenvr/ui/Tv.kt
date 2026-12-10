package com.minhquanghp86.frigatenvr.ui

import android.content.res.Configuration
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Đang chạy trên Android TV / TV box (UI_MODE_TYPE_TELEVISION). */
@Composable
fun rememberIsTv(): Boolean {
    val ctx = LocalContext.current
    return remember(ctx) {
        (ctx.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) ==
            Configuration.UI_MODE_TYPE_TELEVISION
    }
}

/**
 * Viền focus rõ ràng cho thẻ/bề mặt tự vẽ — remote TV không có con trỏ nên nếu không có
 * viền này người dùng không biết đang chọn mục nào.
 */
@Composable
fun Modifier.tvFocusRing(
    shape: Shape = RoundedCornerShape(14.dp),
    color: Color = IOSBlue,
    width: Dp = 3.dp,
): Modifier {
    var focused by remember { mutableStateOf(false) }
    return this
        .onFocusChanged { focused = it.isFocused }
        .then(if (focused) Modifier.border(width, color, shape) else Modifier)
}
