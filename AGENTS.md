# AGENTS.md — FriCam (Frigate NVR Android)

Hướng dẫn nhanh cho phiên làm việc tiếp theo. Đọc thêm `README.md` và `docs/BAN-GIAO.md`
(mục 4ax–4az là các thay đổi gần nhất).

## 1. Build / test

- **Không build Gradle nặng trên LXC `.126`** — ngày 10/12/2026 Gradle + Kotlin daemon làm bão hoà
  I/O/RAM khiến LXC solar `.4` và Smart Fan `.124` treo phải restart.
- Ưu tiên **GitHub Actions**: push `main` → artifact APK/AAB; tag `v*` → GitHub Release.
- Nếu buộc phải build local:
  ```bash
  nice -n 19 ionice -c3 ./gradlew --no-daemon --max-workers=2 assembleDebug
  ```
- CI chạy `assembleRelease bundleRelease testReleaseUnitTest --no-daemon`.
- Release ký bằng GitHub Secrets (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_PASSWORD`, `KEY_ALIAS`);
  keystore **không** nằm trong repo.

## 2. Ghi chú tương thích quan trọng

- **Frigate 0.18 chỉ bật TLS 1.3** (nginx Mozilla modern). Android 6/7 không có TLS 1.3 →
  app kèm **Conscrypt** (`org.conscrypt:conscrypt-android`) và chèn provider khi `SDK_INT < 29`.
  Đừng bỏ dependency này nếu còn hỗ trợ Android 6/7.
- **Compose + accessibility trên Android 6/7**: event text-change bị recycle 2 lần → crash
  `IllegalStateException: Already in the pool!` khi có accessibility service. `MainActivity`
  chặn `requestSendAccessibilityEvent` trên `SDK_INT < 26`.
- **WebRTC audio cần Opus**: go2rtc phải có nguồn `ffmpeg:<stream>#audio=opus`; nếu chỉ AAC/PCMA,
  go2rtc trả `m=audio inactive` (app hiện chip “Nguồn không có âm thanh”). HLS/MP4 dùng AAC trong LAN.

## 3. Quy ước code

- Kotlin + Jetpack Compose (Material 3), `minSdk 23`, `compileSdk/targetSdk 36`.
- UI tiếng Việt, chuỗi nằm trực tiếp trong code (chưa tách `strings.xml`).
- Bí mật (mật khẩu, JWT, token HA) chỉ lưu trong `EncryptedSharedPreferences` (`data/SecureStorage.kt`).
- Không commit keystore, token, mật khẩu, file `.env`.
- Live: **WebRTC** (độ trễ thấp) → **MJPEG** (fallback) → HLS/MP4 chỉ dùng trong LAN qua go2rtc `:1984`.
- Frigate chỉ gia hạn JWT khi token đi qua cookie; app dùng Bearer nên token hết hạn sau 24 giờ →
  `FrigateRepository.call()` tự đăng nhập lại ngầm (single-flight) và **chạy lại lệnh**.
- Sau khi sửa: cập nhật `README.md` + `docs/BAN-GIAO.md` + bump `versionName` + commit/push;
  phát hành thì tạo tag `vX.Y.Z`.

## 4. File quan trọng

| File | Vai trò |
|---|---|
| `data/FrigateRepository.kt` | Phiên đăng nhập, 401/re-login/retry, toàn bộ lệnh API |
| `data/Network.kt` | OkHttp/Retrofit, TLS pin self-signed, ISRG Root X1 cho Android 6/7 |
| `ui/WebRtcLiveView.kt` | WHEP, audio playout, phát hiện nguồn không có Opus |
| `ui/screens/CamerasScreen.kt` | Live (AUTO/WebRTC/MJPEG/HLS/MP4), sheet cài đặt camera |
| `ui/screens/EventsScreen.kt`, `TimelineScreen.kt` | Sự kiện, xem lại |
| `notify/EventWatchService.kt` | Foreground service báo sự kiện mới |

## 5. Kiểm thử nhanh trên TV box

- Box: `192.168.10.218:5555` (TX5, Android 6.0.1), ADB: `/opt/android-sdk/platform-tools/adb`.
- Cài: `adb -s 192.168.10.218:5555 install -r app-debug.apk`.
- Chụp màn hình: `adb exec-out screencap -p > /tmp/s.png`; log: `adb logcat -d | grep -E "FATAL|okhttp"`.
- Demo không cần tài khoản: nút **Dùng bản demo** (`https://demo.frigate.video`).
