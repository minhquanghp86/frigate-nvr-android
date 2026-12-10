# FriCam — Ứng dụng Android cho Frigate NVR

**FriCam** là ứng dụng Android **không chính thức** kết nối trực tiếp tới **HTTP API của Frigate NVR**
(thường chạy như add-on trên Home Assistant) để xem camera, theo dõi sự kiện, xem lại bản ghi và quản trị hệ thống.

- Ngôn ngữ: **Kotlin** · Giao diện **Jetpack Compose (Material 3)** theo phong cách iOS
- **Giao diện sáng/tối** (chuyển nhanh trên tab Camera, có lưu lựa chọn)
- `minSdk 23` (Android 6+) · `compileSdk/targetSdk 36` (Android 16 — đáp ứng yêu cầu Google Play từ 31/08/2026)
- Chạy được trên **TV box Android 6+** (có LEANBACK_LAUNCHER; giao diện điện thoại, điều khiển bằng remote ở mức cơ bản)
- Giải mã **FFmpeg phần mềm** (NextLib) cho camera H.265/HEVC; APK ~51,7 MB, AAB ~33,8 MB
- Tự build **APK + AAB** bằng GitHub Actions; mỗi tag `v*` tạo GitHub Release

> Ứng dụng không kèm máy chủ. Bạn cần một máy chủ Frigate của riêng mình.
> Có thể dùng thử ngay bằng nút **“Dùng bản demo”** (`https://demo.frigate.video`, không cần tài khoản).

---

## Trạng thái dự án

**Ổn định — v2.0.9** (10/12/2026). CI build APK + AAB xanh; dùng với Frigate 0.18.4; hỗ trợ Android 6+ và TV box.
Toolchain: AGP 8.10.1 · Gradle 8.11.1 · Kotlin 2.2.10 · Media3 1.11.1 + NextLib FFmpeg · targetSdk 36.
Hướng dẫn bàn giao & lịch sử thay đổi: [`docs/BAN-GIAO.md`](docs/BAN-GIAO.md).

> **Từ v2.0.0 đổi signing key** (key cũ từng bị commit công khai). Bản ≤ v1.2.17 phải **gỡ và cài lại**
> một lần; từ v2.0.0 trở đi cập nhật đè bình thường. Keystore không nằm trong repo — CI ký bằng
> GitHub Secrets (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_PASSWORD`, `KEY_ALIAS`).

## 1. Tính năng

### Camera
- Lưới camera với ảnh mới nhất, nhãn **LIVE/REC**, fps, số sự kiện hôm nay, sự kiện gần nhất.
- Màn live: nút **Live** (về trình phát), **Xem lại** (timeline), icon **Sự kiện** trên toolbar
  để xem danh sách sự kiện của camera.
- Header cố định: logo, trạng thái `N camera · M đang ghi`, chip **Thông báo**, nút **sáng/tối**, tải lại.
- Live 4 chế độ:
  - **MJPEG mặc định** (độ trễ thấp nhất, không có tiếng). Nếu không phát được, app tự chuyển
    theo thứ tự độ trễ: **WebRTC/WHEP → MP4 → HLS**. Chọn tay trong “Luồng” thì không tự đổi.
  - **WebRTC/WHEP** qua proxy có xác thực của Frigate (độ trễ thấp, fps gốc, có tiếng Opus)
  - **MP4** và **HLS** qua go2rtc
  - **MJPEG** (Frigate, chọn fps/độ phân giải, đo fps thực)
- Thanh điều khiển 1 hàng sát đáy: play · **tua ±5s** · thời gian · seekbar · **tắt tiếng** ·
  toàn màn hình, dạng gradient mờ, tự ẩn sau 4 giây.
- Timeline có **khung xem trước cố định** (không đẩy layout) khi kéo playhead.
- Toàn màn hình ngang, Picture-in-Picture, fit/crop, mute, overlay fps/bitrate.
- **Giữ màn hình sáng** khi đang xem live và khi video đang phát/tua.
- **Tự tạm dừng khi app xuống nền** (Home/khoá máy) — không còn phát âm thanh nền; mở lại thì phát tiếp.
- **Tính năng AI**: bật/tắt LPR và nhận diện khuôn mặt (global + từng camera) ngay trong app;
  chi tiết sự kiện xe có **OCR lại biển số**; trang Camera có thẻ **Biển số** ngay dưới thẻ Khuôn mặt
  (hiển thị cả sự kiện `license_plate` của dedicated LPR).
- Thời gian **hh:mm:ss** trên thanh phát và timeline; **đồng hồ thời gian thực** trên khung live.
- Nút **bật/tắt tiếng** ngay trên thanh live (cạnh PiP); mặc định **bật tiếng**. Ở MJPEG (không có tiếng),
  nhấn nút loa sẽ chuyển sang WebRTC để nghe.
- Bottom sheet quản trị nhanh: Camera, Phát hiện, Ghi hình, Chụp ảnh.
- **Cast lên TV/Chromecast**:
  - **Google Cast (LAN)**: Cast SDK + Default Media Receiver, phát HLS go2rtc (cần điện thoại cùng WiFi).
  - **Truyền màn hình qua Home Assistant**: nhập HA URL + token; app thử `media_player.play_media`
    (HLS/MP4) → `webostv.command` (LG) → `androidtv.adb_command` (Android TV).

### Sự kiện
- Lưới thumbnail; lọc **camera / nhãn / vùng / thời gian (1h, 24h, 7 ngày) / chỉ có clip**.
- Tìm kiếm text (`/api/events/search`) và **sự kiện tương tự** (thumbnail search).
- Chi tiết: snapshot có box nhận diện, clip, điểm, vùng, thuộc tính; giữ/xoá, tải clip/ảnh.
- **Sửa thông tin sự kiện**: nhãn phụ, biển số, thuộc tính, đánh dấu false positive.
- **Thêm vào thư viện khuôn mặt**: train bằng `event_id`, hoặc **cắt quanh box nhận diện +20% viền**
  rồi upload (`/api/faces/{name}/register`) — dùng khi Frigate không tự tìm thấy mặt trong ảnh toàn cảnh.

### Xem lại
- Timeline 24h kiểu Frigate: vạch giờ, dải ghi hình, tick sự kiện theo nhãn, playhead kéo độc lập;
  khi phát, giờ hiển thị và playhead **chạy theo vị trí video** và tự nối giờ kế tiếp khi hết đoạn nếu còn dữ liệu;
  kéo tới mốc lẻ (giây) vẫn giữ đúng mốc, không nhảy về phút chẵn. Thời gian được map theo
  **segment ghi hình thật** (`/api/{camera}/recordings`) nên đúng cả khi playlist HLS lệch đầu giờ/có gap.
- Mở tab → phát **tại thời điểm hiện tại** (ngày cũ: 00:00 hoặc khung sớm nhất có dữ liệu).
- Không tua vượt thời điểm hiện tại (tránh vùng chưa ghi hình / lỗi “Không phát được video”).
- Kéo playhead → hiện **ảnh xem trước** trong khung cố định phía trên (timeline không bị dịch chuyển).
- Hai kiểu tải:
  - **Tải**: export job trên Frigate (tiến trình 2 bước) → file MP4 hoàn chỉnh.
  - **Tải nhanh**: cắt trực tiếp `clip.mp4`.
  - Cả hai lưu vào `Downloads/FriCam`, có notification tiến trình trên thanh trạng thái.

### Khuôn mặt
- Thư viện: tạo người, đăng ký ảnh từ thư viện, xoá, **đổi tên**.
- **Huấn luyện từ ảnh nhận diện gần đây** (Recent Recognitions): lưới ảnh crop kèm tên/điểm;
  mỗi ảnh gán cho người đã có (`classify` + `training_file`), tạo người mới, hoặc **nhận diện lại**
  (`/api/faces/reprocess`). Hỗ trợ **chọn nhiều** để gán/xoá hàng loạt với tiến trình.
- Chi tiết từng người: xem **toàn bộ ảnh đã train**, xoá từng ảnh.
- **Sự kiện khuôn mặt** + thẻ theo dõi trên trang chủ (đã biết / chưa rõ theo `sub_label`),
  chạm để mở sự kiện hoặc gán tên (train).
- Phát hiện `face_recognition.enabled = false` → cảnh báo và chặn thao tác liên quan.

### Cảnh báo (Review)
- Lọc **Chưa xem / Alert / Detection / Đã xem / Tất cả**, phát clip, đánh dấu đã xem
  (`POST /api/reviews/viewed`).

### Hệ thống
- **Hero**: phiên bản Frigate, uptime, CPU/RAM (`cpu_usages["frigate.full_system"]`), tốc độ phát hiện.
- **Bộ phát hiện**: 3 biểu đồ (suy luận ms, CPU, RAM), cửa sổ 60 điểm, poll 3 giây.
- **Dung lượng**: bản ghi, ảnh & clip, `/tmp/cache`, `/dev/shm` — thanh tiến trình dày, màu theo ngưỡng.
- **Lưu trữ Camera**: dung lượng + % + băng thông MiB/giờ.
- **Cảnh báo**: xem, **Đã hiểu**, **Ẩn vĩnh viễn** (`acknowledge` / `mute`).
- **Clip đã xuất**: tải hoặc **xoá** (`POST /api/exports/delete`).

### Quản trị khác
- **Cấu hình Camera**: 10 switch (enabled, detect, motion, recordings, snapshots, audio, notifications,
  review_alerts, review_detections, object_descriptions) + **profile cấu hình** (`/api/profiles`).
- **Người dùng**: thêm (mật khẩu ≥ 12 ký tự, chọn role), đổi vai trò, đặt mật khẩu, xoá (trừ `admin`).
- **Biển số (LPR)**: danh sách biển đã nhận diện, chạm để tìm sự kiện.
- **Nhật ký** 3 nguồn (frigate/go2rtc/app) có Copy/Share; **Dung lượng** chi tiết.

### Thông báo
- Foreground service theo dõi sự kiện mới; lọc theo **camera** và **nhãn**.
- Bật/tắt nhanh bằng chip trên tab Camera hoặc trong Cài đặt.
- **Ảnh phát hiện trong thông báo** (BigPicture + large icon, thu nhỏ ≤1080px),
  tiêu đề “Phát hiện người” / “Phát hiện người: \<tên\>”.
- Icon thông báo dùng **logo FriCam** (vector monochrome).
- Chạm thông báo → mở **đúng trang sự kiện** và phát clip của sự kiện đó.

---

## 2. Cài đặt

1. Tải APK mới nhất ở [**Releases**](https://github.com/minhquanghp86/frigate-nvr-android/releases).
2. Cài lên điện thoại (cho phép cài từ nguồn không xác định).
   - APK release được CI ký bằng keystore lưu trong **GitHub Secrets** (không có trong repo).
   - Bản ≤ v1.2.17 dùng key cũ (đã lộ) → cần **gỡ và cài lại** một lần khi lên v2.0.x;
     từ v2.0.0 trở đi các bản cập nhật đè được.
3. Mở app → nhập địa chỉ máy chủ (mặc định `https://192.168.10.2:8971`) và tài khoản Frigate,
   hoặc bấm **“Dùng bản demo”**.

### Kết nối Frigate

| Trường hợp | Ghi chú |
|---|---|
| Port **8971** (khuyến nghị) | Cổng có xác thực + TLS; bật **“Tin chứng chỉ tự ký”** nếu dùng cert tự ký |
| Port **5000** | Cổng nội bộ không xác thực, thường không mở ra LAN |
| Reverse proxy / Nabu Casa | Nhập URL proxy, app không bắt buộc kết nối trực tiếp |
| Auth disabled | App tự dùng phiên ẩn danh |
| Lỗi `Hostname … not verified` sau khi Frigate đổi cert | App **tự cập nhật** khi cert mới vẫn là cert mặc định của Frigate; nếu là cert khác, xác nhận ở hộp thoại khi đăng nhập (hoặc Cài đặt → Kết nối → **Xoá chứng chỉ đã tin** → **Lưu & kết nối**) |

Tài khoản: **Frigate → Settings → Users** (mật khẩu tối thiểu 12 ký tự).

---

## 3. Build & phát hành

```bash
./gradlew assembleDebug        # APK debug (applicationId .debug)
./gradlew assembleRelease      # APK release
./gradlew bundleRelease        # AAB để nộp Google Play
./gradlew testReleaseUnitTest  # unit test hợp đồng JSON với Frigate
```

Yêu cầu: **JDK 17**, **Android SDK 36** + **Build-Tools 36.0.0** (`local.properties` → `sdk.dir`).

### CI — GitHub Actions

`.github/workflows/build-apk.yml` chạy trên `ubuntu-latest`:

- Trigger: push `main`, pull request, tag `v*`, hoặc chạy tay.
- Cài `platforms;android-36` / `build-tools;36.0.0` nếu runner thiếu.
- Build **APK + AAB** và chạy unit test.
- Upload artifact `…-apk` và `…-aab`; tag `v*` tạo **GitHub Release** kèm cả hai tệp.
- `versionName` = tên tag bỏ tiền tố `v`; `versionCode` = `GITHUB_RUN_NUMBER` (luôn tăng).
- Trước khi build, CI khôi phục `keystore/frigate-release.jks` từ secret `KEYSTORE_BASE64`.
  Build release **local** mà thiếu keystore sẽ **fail** (không còn ký debug im lặng).
- Chính sách phiên bản: từ 2026-11-07 dùng **≥ 1.0.0** (mặc định dev hiện tại `2.0.1`).

### Phát hành Google Play (trạng thái)

| Hạng mục | Trạng thái |
|---|---|
| targetSdk 36 / AAB / Play App Signing sẵn sàng | ✅ |
| 16 KB page size (WebRTC `p_align=0x4000`) | ✅ đã kiểm chứng |
| Privacy policy trong app **và** `docs/privacy.md` | ✅ (cần bật GitHub Pages để có URL HTTPS) |
| Demo mode cho reviewer | ✅ nút “Dùng bản demo” |
| Phí đăng ký Play Console | 25 USD **một lần**, dùng cho nhiều app |
| Tài khoản **cá nhân** tạo sau 13/11/2023 | cần **closed test 12 tester / 14 ngày liên tục** + xác minh thiết bị |
| Tài khoản **tổ chức** | không bắt buộc bước 12 tester, cần hồ sơ doanh nghiệp |

---

## 4. Quyền riêng tư

- Không thu thập, không gửi dữ liệu về máy chủ nhà phát triển; **không quảng cáo**, không SDK analytics.
- Dữ liệu lưu cục bộ: URL máy chủ, tài khoản, tuỳ chọn UI, crash log. Mật khẩu, JWT và token Home Assistant được lưu **đã mã hóa** bằng Android Keystore (EncryptedSharedPreferences, AES256-GCM), không còn plaintext trong DataStore. Cert tự ký chỉ được tin khi người dùng bật rõ ràng, và được pin bằng fingerprint SHA-256 (TOFU); HTTP chỉ cho phép với host LAN riêng tư, server công khai bắt buộc HTTPS.
- **Keystore ký APK không còn trong repo** (key cũ đã lộ, xem `keystore/README.md` để xoay key và đưa key mới vào GitHub Secrets).
- Ảnh/clip tải về lưu ở `Downloads/FriCam` (MediaStore).
- Chi tiết: [`docs/privacy.md`](docs/privacy.md) và màn **Cài đặt → Ứng dụng → Chính sách quyền riêng tư**.

---

## 5. Cấu trúc mã

```
app/src/main/java/com/minhquanghp86/frigatenvr/
├── FrigateApp.kt              # Application + container
├── MainActivity.kt            # edge-to-edge, deep link, PiP
├── data/
│   ├── Models.kt              # Event, ReviewItem, Config (đọc lỏng 0.18), Faces, Exports…
│   ├── Session.kt             # ServerSession, trạng thái phiên
│   ├── SecureStorage.kt       # EncryptedSharedPreferences (mật khẩu/JWT/HA token, cert pin)
│   ├── Network.kt             # OkHttp (JWT, TLS tự ký + pin SHA-256), Retrofit FrigateApi
│   ├── FrigateRepository.kt   # login/refresh, DataStore, URL media, export, faces, users
│   ├── MediaSaver.kt          # tải về Downloads + notification tiến trình
│   └── MjpegSource.kt         # giải mã MJPEG → Flow<Bitmap>
├── res/xml/network_security_config.xml
app/src/test/java/.../data/SecurityTest.kt
├── notify/
│   ├── EventWatchService.kt   # foreground service + thông báo có ảnh
│   ├── DeepLinks.kt           # điều hướng từ thông báo
│   └── CrashLog.kt            # ghi crash kèm phiên bản/thiết bị
└── ui/
    ├── Theme.kt               # palette sáng/tối (IOS*) + ThemeState
    ├── Ios.kt                 # IosGroup, IosRow, IosSwitchRow, LargeTitleHeader…
    ├── Common.kt              # FrigateImage (có JWT), VideoPlayer
    ├── AppRoot.kt             # NavHost + tab bar
    ├── ViewModels.kt          # Camera / Events / Timeline / Settings
    └── screens/               # 18 màn: Login, Cameras, Events, Timeline, Faces, Users, System…
```

---

## 6. Khả năng tương thích API

Đã kiểm chứng với **Frigate 0.18.2** và xử lý các khác biệt schema:

- `live.streams` là object (không phải mảng)
- `/api/version` trả **plain text**, không phải JSON
- `reviewed` là **int 0/1**; body `/reviews/viewed` bắt buộc `{ids, reviewed}`
- `start_time` dạng **ISO-8601** hoặc epoch tuỳ endpoint
- `detectors.cpu/mem`, `cpu_usages.*` là **chuỗi số**; CPU/RAM hệ thống nằm ở
  `cpu_usages["frigate.full_system"]`
- Tên feature camera: `recordings` (không phải `record`), `snapshots`, `motion`, `audio`, …
- `/api/faces` trả `{}` khi chưa có ai; các thao tác face trả **400** nếu `face_recognition` tắt

Chi tiết endpoint đã dùng: [`docs/API-FRIGATE.md`](docs/API-FRIGATE.md) ·
Bàn giao & lịch sử thay đổi: [`docs/BAN-GIAO.md`](docs/BAN-GIAO.md) ·
Phân tích API & lộ trình Play: [`docs/PHAN-TICH-2026-10-29.md`](docs/PHAN-TICH-2026-10-29.md)

---

## 7. Xử lý sự cố

| Hiện tượng | Cách xử lý |
|---|---|
| “Không phát được video” ở Xem lại | App tự chuyển sang giải mã **FFmpeg** khi phần cứng từ chối codec (H.265) và tự thử lại lỗi mạng; bấm **Thử lại** nếu vẫn lỗi |


| Hiện tượng | Cách xử lý |
|---|---|
| Không đăng nhập được | Frigate 0.18 chỉ bật **TLS 1.3** (nginx Mozilla modern); app đã kèm Conscrypt cho Android 6/7. Nếu báo lỗi chứng chỉ: bấm Đăng nhập → **“Tin và kết nối”** (hoặc bật “Tin chứng chỉ tự ký”). Kiểm tra port 8971, tài khoản ≥ 12 ký tự |
| Mở app sau ~1 ngày báo “Phiên đăng nhập hết hạn” | Đã sửa từ v2.0.4: app tự đăng nhập lại ngầm rồi chạy lại lệnh. Kiểm tra “Nhớ mật khẩu” đang bật |
| Live tải chậm / đen | Ưu tiên WebRTC; kiểm tra go2rtc URL trong Cài đặt nếu dùng MP4/HLS |
| “Không phát được video” ở Xem lại | Chọn khung giờ có dải ghi hình; app chặn tua vượt thời điểm hiện tại |
| Không có thông báo | Bật chip **Thông báo**, cấp quyền POST_NOTIFICATIONS, kiểm tra bộ lọc camera/nhãn |
| Live không có tiếng | **MJPEG không có tiếng**. WebRTC chỉ nhận **Opus** — nếu camera chỉ có AAC/PCMA, thêm nguồn `ffmpeg:<tên>#audio=opus` trong go2rtc (xem mục “Âm thanh live”). Kiểm tra công tắc **Tắt tiếng** (mặc định BẬT) |
| Đang nhập liệu thì app tự tắt/crash trên TV Android 6/7 | Đã sửa từ v2.0.6 (Compose + accessibility service). Cập nhật APK mới |
| App giật/crash/OOM trên TV box RAM thấp | Đã sửa từ v2.0.7: bỏ gọi `/api/events/summary` (~10 MB) mỗi 8 giây; dùng `/api/events` 500 mục + cache 60 s + `largeHeap` |
| Khuôn mặt trống | Bật `face_recognition.enabled` trong Frigate rồi khởi động lại |
| Nhận diện sai người | Ảnh rõ & đúng người khác → “Thêm/Chuyển sang người khác”; ảnh mờ/người lạ → **Xoá ảnh** khỏi train, bổ sung ảnh tốt. Frigate không có API “không phải người này” |
| Cấu hình Camera báo lỗi | Cần tài khoản **admin** (API trả 400/403) |
| Cast không thấy TV | TV/Chromecast cùng WiFi; go2rtc port 1984 mở, không đặt auth; HLS phải được hỗ trợ |
| Muốn xem log | Cài đặt → Cấu hình Frigate → **Nhật ký** → nguồn `app` (có Copy/Share) |

---

## 7b. Âm thanh live (quan trọng)

- **MJPEG không có âm thanh** — đây là chuỗi ảnh JPEG, không có track audio.
- **WebRTC chỉ nhận Opus.** Nếu camera chỉ trả AAC/PCMA, go2rtc trả `m=audio ... a=inactive`
  → app không có tiếng (app hiện chip “Nguồn không có âm thanh” khi bật tiếng).
  Thêm một nguồn Opus cho stream, giữ nguyên nguồn gốc cho HLS/MP4:

  ```yaml
  go2rtc:
    streams:
      dahua1:
        - rtsp://admin:...@192.168.10.105:554/cam/realmonitor?channel=1&subtype=1
        - ffmpeg:dahua1#audio=opus
  ```

  Khởi động lại Frigate. (Đã kiểm chứng: trước khi thêm, WebRTC nhận video nhưng 0 frame audio;
  sau khi thêm, nhận đủ video + audio Opus 48 kHz.)
- **HLS/MP4** có AAC và chỉ dùng trong LAN (`go2rtc :1984`); âm thanh phát nếu ExoPlayer giải mã được.
- Công tắc **Tắt tiếng** trong sheet live mặc định **BẬT** — phải tắt để nghe.

## 8. Lộ trình

- [x] WebRTC-first live, timeline 24h + ảnh xem trước, export job
- [x] Khuôn mặt (thư viện, train, sự kiện), LPR, cảnh báo/review
- [x] Quản trị: camera features, profile, người dùng, notices, exports
- [x] Giao diện sáng/tối, thông báo có ảnh, Play-ready (SDK 36, AAB)
- [ ] i18n tiếng Anh toàn bộ UI (tách chuỗi sang `strings.xml`)
- [ ] Widget / Quick Settings tile, chia sẻ GIF sự kiện
- [ ] Timeline từ `/api/timeline`, tìm chuyển động (`/search/motion`)
- [ ] Phát hành Google Play (closed test 12 tester → production)

---

## 9. Tham khảo

- [Frigate HTTP API](https://docs.frigate.video/integrations/api/frigate-http-api/)
- [Frigate Authentication](https://docs.frigate.video/configuration/authentication/)
- [Face recognition](https://docs.frigate.video/configuration/face_recognition/)
- OpenAPI gốc: [docs/static/frigate-api.yaml](https://github.com/blakeblackshear/frigate/blob/dev/docs/static/frigate-api.yaml)

## 10. Giấy phép & miễn trừ

Mã nguồn phát hành công khai cho mục đích cá nhân/học tập. FriCam **không chính thức**, không liên kết
với dự án Frigate; tên “Frigate” thuộc về tác giả của nó. Ứng dụng không kèm máy chủ hay dữ liệu camera.
