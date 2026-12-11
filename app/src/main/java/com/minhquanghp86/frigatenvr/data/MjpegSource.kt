package com.minhquanghp86.frigatenvr.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * Đọc luồng MJPEG của Frigate (GET /api/{camera}?fps=&height=) -> Flow<Bitmap>.
 * Mỗi khung là một ảnh JPEG nối tiếp nhau, tách bằng marker SOI/EOI.
 *
 * Quan trọng cho độ trễ: luồng MJPEG có thể tới nhanh hơn tốc độ giải mã của máy
 * (nhất là TV box CPU yếu). Ta **không** giải mã mọi khung. Tầng đọc chỉ tách JPEG
 * và `conflate()` để giữ khung mới nhất; khung cũ bị bỏ **trước khi** giải mã.
 * Nhờ vậy không có backlog tích luỹ và độ trễ không tăng dần.
 */
class MjpegSource(
    private val client: OkHttpClient,
    private val url: String,
) {

    fun frames(): Flow<Bitmap> = jpegFrames()
        .conflate()
        .map { bytes -> decode(bytes) }
        .filterNotNull()
        // Giải mã JPEG (nặng) chạy trên Default, không chặn main thread.
        .flowOn(Dispatchers.Default)

    /** Luồng JPEG thô, chỉ tách khung — rất nhẹ, dùng nội bộ/cho test. */
    fun jpegFrames(): Flow<ByteArray> = callbackFlow {
        val request = Request.Builder().url(url).build()
        val call = client.newCall(request)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                close(e)
            }

            override fun onResponse(call: Call, response: Response) {
                val body = response.body
                if (!response.isSuccessful || body == null) {
                    close(IOException("MJPEG trả HTTP ${response.code}"))
                    response.close()
                    return
                }
                try {
                    parseJpegs(body.byteStream()) { jpeg -> trySend(jpeg) }
                    close()
                } catch (e: Exception) {
                    close(e)
                } finally {
                    runCatching { body.close() }
                }
            }
        })
        awaitClose { call.cancel() }
    }

    private fun decode(bytes: ByteArray): Bitmap? = runCatching {
        val options = BitmapFactory.Options().apply {
            // RGB_565: giảm một nửa băng thông bộ nhớ khi giải mã/hiển thị live.
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }.getOrNull()

    /**
     * Quét marker FF D8 ... FF D9 trên buffer lớn, không ghi từng byte.
     * Khi gặp khung hoàn chỉnh thì copy một lần rồi phát; phần dư của khung kế tiếp
     * được dồn về đầu buffer.
     */
    private fun parseJpegs(input: InputStream, emit: (ByteArray) -> Unit) {
        var buf = ByteArray(256 * 1024)
        var len = 0
        var start = -1

        while (!Thread.currentThread().isInterrupted) {
            if (len == buf.size) {
                val bigger = ByteArray(minOf(buf.size * 2, MAX_FRAME_BYTES + 2))
                System.arraycopy(buf, 0, bigger, 0, len)
                buf = bigger
            }
            val read = input.read(buf, len, buf.size - len)
            if (read < 0) break
            val end = len + read
            var i = if (len > 0) len - 1 else 0 // quét lại byte cuối để không lỡ marker bị cắt
            while (i < end) {
                val b = buf[i].toInt() and 0xFF
                if (start < 0) {
                    if (i > 0 && (buf[i - 1].toInt() and 0xFF) == 0xFF && b == 0xD8) {
                        start = i - 1
                    }
                } else if (i > 0 && (buf[i - 1].toInt() and 0xFF) == 0xFF && b == 0xD9) {
                    emit(buf.copyOfRange(start, i + 1))
                    start = -1
                }
                i++
            }

            if (start >= 0) {
                val partial = end - start
                if (partial > MAX_FRAME_BYTES) {
                    // Khung hỏng/quá lớn: bỏ, chờ marker kế tiếp.
                    start = -1
                    len = 0
                } else {
                    System.arraycopy(buf, start, buf, 0, partial)
                    len = partial
                    start = 0
                }
            } else {
                len = 0
            }
        }
    }

    companion object {
        private const val MAX_FRAME_BYTES = 8 * 1024 * 1024
    }
}
