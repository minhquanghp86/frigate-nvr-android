# Bàn giao — FriCam (Frigate NVR Android)

Ngày tạo: **28/10/2026**. Tài liệu này để phiên làm việc sau đọc là hiểu ngay trạng thái dự án.

## 1. Tóm tắt

App Android (Kotlin + Jetpack Compose) điều khiển/xem **Frigate NVR** qua HTTP API chính thức. Repo: [minhquanghp86/frigate-nvr-android](https://github.com/minhquanghp86/frigate-nvr-android) (public → CI dùng runner GitHub miễn phí).

- APK tự build bởi GitHub Actions: xem tab **Actions** → run mới nhất → **Artifacts**, hoặc **Releases** nếu push tag `v*`.
- Ứng dụng không lưu/bake sẵn địa chỉ server hay tài khoản — người dùng nhập ở màn đăng nhập, lưu trong DataStore của app.

## 2. Đã hoàn thành (GĐ1 + GĐ2)

| Màn hình | Chức năng | Endpoint |
|---|---|---|
| Đăng nhập | JWT từ `Set-Cookie: frigate_token`, tự login lại khi 401, chế độ ẩn danh khi `auth.enabled=false`, tuỳ chọn tin TLS self-signed | `POST /api/login`, `GET /api/profile` |
| Camera | Lưới `latest.jpg` refresh 5s; live **MJPEG** chọn fps/height, đo fps thực, fallback ảnh tĩnh 2s | `GET /api/config`, `GET /api/{cam}`, `GET /api/{cam}/latest.jpg` |
| Sự kiện | Lưới thumbnail, lọc camera/nhãn/chỉ-có-clip, phân trang bằng `before`, chi tiết snapshot+clip | `GET /api/events`, `/events/{id}`, `thumbnail.jpg`, `snapshot.jpg?bbox=1`, `clip.mp4` |
| Cần xem | Danh sách review chưa/đã xem, phát clip, đánh dấu đã xem | `GET /api/review`, `POST /api/reviews/viewed`, `GET /api/review/{id}/clip.mp4` |
| Xem lại | Ngày có ghi hình → khung giờ → phát HLS | `GET /api/recordings/summary`, `/api/{cam}/recordings/summary`, HLS `/api/vod/{yyyy-mm}/{dd}/{hh}/{cam}` |
| Cài đặt | Sửa server/tài khoản/mật khẩu/tin cert, phiên bản + sức khỏe, đăng xuất có xác nhận | `GET /api/version`, `GET /api/stats`, `GET /api/logout` |

Chi tiết API: [API-FRIGATE.md](API-FRIGATE.md).

## 3. Đã kiểm chứng

- **Build local** (JDK 17, Android SDK 34): `./gradlew assembleDebug assembleRelease` → xanh; `app-debug.apk` ≈ 21 MB, `app-release.apk` ≈ 15 MB (ký debug key).
- **Frigate thật của người dùng**: `https://<ip-lan>:8971` — TLS self-signed, auth bật. `POST /api/login` trả 401 JSON khi sai mật khẩu (đúng hành vi), `/api/version` 401 khi không có token (nginx `auth_request`), `/api/login` được miễn auth. Port 5000 không mở ra LAN → app phải dùng 8971 + bật "tin chứng chỉ tự ký" (mặc định bật).
- **CI**: chạy trên `ubuntu-latest` của GitHub, artifact `frigate-nvr-android-<version>` (≈ 14 MB) — run đầu tiên xanh ngày 28/10/2026.

### Ghi chú sự cố CI đã gặp (đừng lặp lại)

1. Repo **private** trên gói free → job không được cấp runner (fail sau ~3 s, 0 step) vì hết phút Actions. Đã chuyển repo sang **public** → dùng runner GitHub miễn phí.
2. `android-actions/setup-android@v3` **đang hỏng**: nó gọi `sdkmanager tools`, package `tools` không còn trong SDK repo → `Failed to find package 'tools'`. Đã bỏ step này, chỉ ghi `sdk.dir` từ `ANDROID_SDK_ROOT` (runner ubuntu-latest có sẵn SDK + licenses, AGP tự tải package thiếu).

## 3b. Cập nhật 28/10/2026 — sửa lỗi tương thích Frigate 0.18

Người dùng cài bản v0.1.0 và 4 tab đỏ. Nguyên nhân (đối chiếu source `v0.18.2`):

| Lỗi hiển thị | Nguyên nhân | Sửa |
|---|---|---|
| `Unexpected JSON token ... $.cameras['x'].live.streams` | 0.18 đổi `live.streams` từ **mảng** sang **object** | `/api/config` đọc lỏng: `FrigateCameraConfig` giữ `record/audio/detect/live/ffmpeg` là `JsonObject`, UI dùng `recording`/`hasAudio` |
| `Unexpected JSON token at offset 0 ... had '0'` (tab Cài đặt) | `GET /api/version` là `PlainTextResponse` (`0.18.2-cfa08c5`) | `version()` trả `ResponseBody`; `parseVersion()` nhận cả chuỗi và JSON |
| `Server trả lỗi HTTP 422` (tab Cần xem) | 0.18 đổi `reviewed` thành **int 0/1** và body `/reviews/viewed` bắt buộc `{ids, reviewed}` | gửi `reviewed=0/1`, `IdsBody` thêm `reviewed: Boolean = true` |
| (ẩn) mốc thời gian review hiện "—" | `ReviewSegmentResponse.start_time` là **datetime ISO**, không phải epoch | `asEpoch()` parse ISO có/không offset |

Đã thêm `ModelsTest` (5 test) khoá các shape này và CI chạy `testReleaseUnitTest` cùng lúc build.



## 3c. Cập nhật 28/10/2026 (lần 2) — live nhiều luồng + sửa HLS

- **Xem lại lỗi `ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED`**: app gọi `/api/vod/...` (endpoint này trả JSON mapping cho nginx-vod, không phải playlist). Chuyển sang `/vod/{yyyy-mm}/{dd}/{hh}/{cam}/{tz}/master.m3u8`.
- **Live có 3 luồng** (dropdown): MJPEG (Frigate, fps + độ phân giải chọn được) · HLS(go2rtc) · MP4(go2rtc).
  MJPEG lấy từ luồng *detect* nên thường chỉ ~5 fps; HLS/MP4 đi thẳng go2rtc (port 1984) nên giữ fps gốc của camera.
- Thêm ô **go2rtc URL** trong Cài đặt (mặc định tự suy ra `http://<ip-frigate>:1984`).
- fps chọn được: 1/2/3/5/8/10/15; độ phân giải: 240/360/480/720/1080.

## 3d. Cập nhật 28/10/2026 (lần 3) — WebRTC qua Frigate

- Thêm chế độ live **WebRTC** (mặc định): `WebRtcLiveView` gửi SDP offer tới
  `POST /api/go2rtc/webrtc?src=<stream>` (Bearer JWT, Content-Type: application/sdp),
  chờ ICE gathering (non-trickle, tối đa 3s) rồi nhận SDP answer.
  Không cần mở port 1984, giữ fps gốc, độ trễ thấp.
- Thư viện: `io.github.webrtc-sdk:android:137.7151.05`; `abiFilters` chỉ arm64-v8a + armeabi-v7a
  → APK ~32 MB.
- Vẫn giữ MP4/HLS (go2rtc 1984) và MJPEG (Frigate) để so sánh/fallback.
- Lưu ý bảo mật: go2rtc 1984 đang mở, `/api/streams` lộ URL RTSP kèm user/mật khẩu camera.

## 3e. Cập nhật 28/10/2026 (lần 4) — ký cố định + sửa khung hình live

- **Không cập nhật được APK (xung đột gói)**: release trước ký bằng *debug key*, mà runner CI
  tạo debug keystore mới mỗi lần → chữ ký khác nhau. Thêm `keystore/frigate-release.jks`
  (alias `frigate`) và `signingConfigs.release`; bản v0.1.5 phải gỡ cài lại 1 lần, sau đó cập nhật đè được.
- **Live bị phóng/cắt viền**: `SurfaceViewRenderer` để mặc định FILL; đổi sang
  `SCALE_ASPECT_FIT` + tắt hardware scaler. ExoPlayer (MP4/HLS/clip) đặt `RESIZE_MODE_FIT`.
- Chặn port go2rtc 1984: thêm vào `go2rtc:` của Frigate config
  `api: {listen: "127.0.0.1:1984"}` (nginx vẫn nối 127.0.0.1, LAN bị chặn) —
  khi đó MP4/HLS trong app ngừng dùng được, WebRTC/MJPEG vẫn chạy.

## 3f. Cập nhật 28/10/2026 (lần 5) — ép tỉ lệ khung live + hiện version app

- WebRTC: đọc `VideoFrame.rotatedWidth/Height` từ frame đầu để biết tỉ lệ thật, ép `Modifier.aspectRatio`
  cho SurfaceViewRenderer (không còn phụ thuộc chế độ scale của renderer) + vẫn để `SCALE_ASPECT_FIT`.
- Cài đặt hiện thêm `app v<versionName>` (BuildConfig.VERSION_NAME) để xác nhận bản đang cài.

## 3g. Cập nhật 28/10/2026 (lần 6) — giao diện player kiểu Frigate

- Thanh công cụ nổi: quay lại, kết nối lại, fit/crop, tắt/bật tiếng (WebRTC), toàn màn hình, cài đặt.
- Sheet cài đặt kiểu Frigate: chọn Luồng, FPS + Chất lượng (MJPEG), công tắc Hiện thống kê / Tắt tiếng /
  Vừa khung, nút Kết nối lại.
- WebRTC: thêm audio (transceiver RECV_ONLY + `setAudioPlayout`), `getStats` 1s/lần để hiện
  fps · độ phân giải · kbps; chip thống kê góc dưới-trái, không đè nút.
- VideoPlayer (MP4/HLS): thêm tham số `fit` (RESIZE_MODE_FIT/ZOOM), cập nhật qua `AndroidView.update`.

## 3h. Cập nhật 28/10/2026 (lần 7) — công tắc camera (admin)

- Thêm `PUT /api/camera/{cam}/set/{feature}` body `{"value":"ON"|"OFF"}` cho 4 tính năng:
  `enabled` (Camera), `detect`, `recordings`, `snapshots`. UI: sheet cài đặt của màn live.
- API này yêu cầu role **admin**. Tài khoản `Minhquang` trong Frigate đã là admin;
  nếu app hiển thị viewer thì đăng xuất/đăng nhập lại (role nằm trong JWT lúc login).
- Mật khẩu admin của Frigate có thể reset bằng `auth: reset_admin_password: true` + restart
  (in ra trong log add-on), sau đó nhớ đặt lại `false`.

## 3i. Cập nhật 28/10/2026 (lần 8) — iOS UI, live nhanh, thông báo, hành động sự kiện

**Live mở nhanh hơn**
- Hiện ảnh `latest.jpg` (poster) ngay khi vào camera, video WebRTC phủ lên khi có frame đầu.
- Chờ ICE gathering giảm 3000ms → **700ms**; endpoint WebRTC dùng luôn tên camera (không chờ /api/config).
- `configCached()` (TTL 60s) cho màn live/camera/events; `refreshProfile()` đồng bộ role khi mở app.

**Giao diện iOS** (`ui/Theme.kt`, `ui/Ios.kt`): palette iOS dark, typography (large title 34), shape 14-18dp,
`IosGroup/IosRow/IosSwitchRow/SectionTitle/Pill/SegmentedControl`; tab bar trong mờ; Cài đặt dạng inset-grouped.

**Chức năng mới**
- Thông báo sự kiện: `notify/EventWatchService` (foreground service, poll `/api/events?after=…` 10s/lần,
  dedupe theo id, POST_NOTIFICATIONS, kênh HIGH; tự chạy lại khi app mở nếu đang bật).
  Không dùng Web Push/VAPID của Frigate vì cần FCM/Google services, không hợp môi trường LAN.
- Sự kiện: giữ/bỏ giữ (retain), xoá (có xác nhận), tải clip về `Downloads/Frigate` (OkHttp + MediaStore,
  giữ được JWT + TLS self-signed — DownloadManager hệ thống sẽ fail với cert tự ký).
- Nhật ký: `/api/logs/{frigate|go2rtc}` (tự cập nhật 3s).
- Lưu trữ: `/api/recordings/storage` (admin) — thanh % theo camera.
- Bộ lọc label lấy động từ `/api/labels`.

## 3j. Cập nhật 28/10/2026 (lần 9) — deep link thông báo + tiện ích

- **Thông báo mở đúng sự kiện**: notification mang `EXTRA_EVENT_ID`, MainActivity (`singleTop`)
  đẩy vào `notify/DeepLinks`, `MainScaffold` điều hướng `event/{id}` (kể cả khi app cold-start
  hoặc đang ở màn đăng nhập -> điều hướng sau khi login).
- **Camera**: thẻ camera hiện sự kiện mới nhất (label + thời gian tương đối) lấy từ `/api/events?cameras=X&limit=1`.
- **Sự kiện**: thêm nút **Lưu ảnh** (snapshot) cạnh Lưu clip/Xoá/Giữ.
- **Xem lại**: nút **Tải** tải trọn 1 khung giờ ghi hình (`/api/{cam}/start/{s}/end/{e}/clip.mp4`,
  mốc giờ tính theo timezone máy) về `Downloads/Frigate`.

## 3k. Cập nhật 28/10/2026 (lần 10) — tìm hiểu app tham khảo + live "tức thì"

**App tham khảo (sp-engineering/frigate-viewer) phát live thế nào?**
- KHÔNG phát video cho live. `views/camera-preview/LivePreview.tsx` chỉ là `<Image>` trỏ tới
  `/api/{camera}/latest.jpg?bbox=1&ts=…` và refresh theo `refreshFrequency` (mặc định **10 giây**).
- Thư viện `@lunarr/vlc-player` (libVLC) chỉ dùng ở `views/camera-event-clip` để phát **clip**.
- Vì vậy nó "hiện ngay" vì đó là một ảnh JPEG (~12ms), không phải luồng video.

**Cách của app ta (tốt hơn cả hai)**
- Thêm chế độ **AUTO (mặc định)**: MJPEG của Frigate hiện ngay (~0.2s, ảnh động ~5fps theo luồng detect),
  đồng thời WebRTC nối song song; **khi WebRTC có frame đầu** thì phủ lên toàn màn (không có khoảng đen,
  nhờ mount WebRTC ở 1dp trong lúc chờ). Poster `latest.jpg` vẫn hiện trước frame MJPEG đầu tiên.
- Warm producer go2rtc khi chạm camera (giữ consumer ~6s) → WebRTC vào nhanh hơn.
- Bỏ chữ "Đang trao đổi SDP…", chỉ còn chip nhỏ ở đáy.
- Lý do MP4 chậm: `api/stream.mp4` TTFB ~4.2s (chờ keyframe), sau warm còn ~2.5s.

**Khác**
- Gộp tab: "Sự kiện" + "Cần xem" → một tab **Sự kiện** với segmented control (còn 4 tab).
- Tìm kiếm sự kiện bằng AI: `GET /api/events/search?query=…` (ô tìm kiếm trong tab Sự kiện).
- Lọc thông báo theo camera (Cài đặt → Thông báo → Camera nhận thông báo).

## 3l. Cập nhật 28/10/2026 (lần 11) — toàn màn hình, PiP, khung nhận diện

- **Toàn màn hình thật**: nút vuông giờ ẩn system bars (`WindowInsetsControllerCompat`) + thanh công cụ;
  bấm lại / chạm video để thoát.
- **Picture-in-Picture**: nút cạnh thay cho nút fit (fit vẫn còn trong sheet cài đặt).
  Manifest `supportsPictureInPicture`, `configChanges` thêm screenLayout/smallestScreenSize;
  `PipState` (StateFlow) để UI ẩn thanh công cụ khi ở cửa sổ nhỏ.
- **Khung nhận diện**: Frigate vẽ box phía server trong **MJPEG** (`/api/{camera}?bbox=1`) và snapshot —
  WebRTC/MP4/HLS là luồng gốc nên KHÔNG có box. Công tắc "Khung nhận diện" trong sheet (mặc định bật);
  ở chế độ Tự động, bật box sẽ giữ MJPEG thay vì nâng lên WebRTC.

## 3m. Cập nhật 28/10/2026 (lần 12) — live theo ý người dùng

- **Bỏ khung nhận diện** trên live (ưu tiên fps): xoá công tắc box; MJPEG chỉ còn là lớp ảnh
  tức thời lúc mở (AUTO), sau đó WebRTC phủ lên.
- **Toàn màn hình đúng nghĩa**: xoay ngang (`SCREEN_ORIENTATION_SENSOR_LANDSCAPE`), ẩn system bars,
  video phủ kín; thoát bằng nút/chạm/Back, khôi phục orientation khi rời màn.
- **Live mỗi camera**: bỏ nút refresh; thêm hàng điều khiển **Sự kiện** (mở panel danh sách sự kiện
  ngay dưới video, chạm để mở chi tiết), **Xem lại** (mở timeline đúng camera qua `timeline?camera=`),
  và **switch thông báo** cho riêng camera đó (lưu trong `notifyCameras`; tập rỗng = tất cả).
- **Bấm thông báo → mở live camera** (không mở chi tiết sự kiện) — `EXTRA_CAMERA` + `DeepLinks.openCamera`.
- **Tab Sự kiện**: bỏ mục "Cần xem" (xoá `ReviewScreen`), chỉ còn ô tìm kiếm + bộ lọc + lưới sự kiện.
- **Sửa nút Xoá bị cắt**: hàng nút hành động đổi sang `FlowRow` (tự xuống dòng).
- **Danh sách tự làm mới sau khi xoá**: `FrigateRepository.dataVersion` tăng khi xoá sự kiện;
  `EventsViewModel` và panel sự kiện trong live theo dõi để refresh (hết cảnh 404 khi bấm ảnh cũ).

## 3n. Cập nhật 28/10/2026 (lần 13) — xem lại kiểu mới, fullscreen, tải có tiến trình

- **Xem lại**: bấm "Xem lại" trong live mở **route riêng `timeline/{camera}`** (có nút back, ẩn tab bar)
  thay vì nhảy sang tab.
- **Thiết kế lại trình xem lại**: chọn **ngày bằng dropdown**; **slider 0–1439 phút** chọn thời điểm
  (thả tay -> phát đúng giờ, tua tới đúng phút); nút Phát / Tải khung giờ; hiện số khung giờ có ghi.
- **Sửa lỗi đổi khung giờ bị dừng**: `VideoPlayer` gán player trong `AndroidView.update`
  (trước chỉ gán 1 lần ở factory nên đổi URL vẫn trỏ player đã release). Thêm `startPositionMs` để seek.
- **Tải media có tiến trình**: `MediaSaver` hiện notification "Đang tải…" (%), rồi "Đã lưu" (kèm đường dẫn)
  hoặc "Không tải được"; kênh `frigate_downloads`.
- **Fullscreen**: giữ đủ thanh công cụ ở chế độ ngang; chạm màn hình chỉ ẩn/hiện nút, **không thoát** fullscreen;
  thoát bằng nút Toàn màn hình (quay về dọc).
- **Trả lại 4 switch tính năng camera** trong sheet bánh răng của live (Camera/Phát hiện/Ghi hình/Ảnh chụp).
- **Nút hành động sự kiện**: 1 hàng 4 nút gọn (Giữ · Clip · Ảnh · Xoá) thay vì xuống dòng.

## 3o. Cập nhật 28/10/2026 (lần 14) — toàn màn hình cho mọi trình phát

- Thêm `PlayerStore` + route `player`: mọi `VideoPlayer` (clip sự kiện, khung giờ xem lại) có nút
  toàn màn hình ở góc phải; bấm sẽ mở màn hình player riêng, **xoay ngang**, ẩn system bars,
  thoát bằng nút hoặc Back (khôi phục dọc).
- `VideoPlayer` nhận thêm `onFullscreen` (vẽ nút khi có) và `startPositionMs` (giữ đúng vị trí đang xem).
- Live vẫn dùng cơ chế riêng (giữ thanh công cụ khi ngang).

## 3p. Cập nhật 28/10/2026 (lần 15) — điều khiển tự viết, timeline kiểu Frigate

- **Bỏ nút fullscreen nổi**: `VideoPlayer` dùng thanh điều khiển tự viết (play/pause, seekbar, thời gian,
  fullscreen) hiện/ẩn cùng nhau, tự ẩn sau 4s khi đang phát; chạm video để hiện lại. Thay cho controller
  mặc định của Media3 (nguyên nhân bị cắt hai đầu trên máy hẹp).
- **Responsive**: hàng nút sự kiện dùng `BoxWithConstraints` + `FlowRow` (máy < 340dp → 2 nút/hàng,
  rộng hơn → 1 hàng 4 nút); hàng bộ lọc và hàng điều khiển live cuộn ngang nên không bị chèn.
- **Timeline kiểu Frigate**: thay slider bằng dải thời gian **cuộn ngang 24h** vẽ bằng Canvas:
  vạch giờ, vùng có ghi hình (xanh), **vạch sự kiện tô màu theo nhãn** (người xanh dương, xe cam, khác đỏ),
  playhead nét đứt + bong bóng giờ:phút. Chạm vào dải để chọn thời điểm và phát; nút Phát/Tải giữ nguyên.
  Dữ liệu sự kiện trong ngày lấy từ `/api/events?after=…&before=…` (TimelineViewModel.loadDayEvents).

## 3q. Cập nhật 28/10/2026 (lần 16) — kéo playhead, icon tab, tiến trình tải

- **Timeline 2 thao tác**: chạm thanh thời gian (playhead, có tay nắm tròn) → kéo riêng, dải đứng im
  (sự kiện bị consume); chạm/kéo **ngoài** tay nắm → dải cuộn như cũ, tap (không di chuyển) → chọn giờ.
  Dùng `awaitEachGesture` + `awaitFirstDown` + kiểm tra `isConsumed`/`touchSlop`.
- **Icon tab**: "Xem lại" dùng icon `History` (trước bị nhầm thành bánh răng của Cài đặt).
- **Tiến trình tải**: thêm `onProgress` cho MediaSaver; app hiện "Đang tải… x%" ngay trong màn hình,
  xin quyền POST_NOTIFICATIONS khi bấm Tải; kênh `frigate_downloads` nâng lên IMPORTANCE_DEFAULT,
  thêm CATEGORY_PROGRESS, cập nhật mỗi 250ms; gọi `Notify.ensureChannels` trước khi đăng ký.

## 3r. Cập nhật 28/10/2026 (lần 17) — đổi tên FriCam + logo mới

- Đổi tên hiển thị: **FriCam** (bỏ chữ "NVR" gây hiểu nhầm là đầu ghi/server); applicationId giữ nguyên
  `com.minhquanghp86.frigatenvr` để app vẫn cập nhật đè được (đổi id = app mới).
- Logo mới: chim biển cách điệu (silhouette, cánh thuôn + đuôi chẻ) trên nền xanh đậm gradient,
  có `monochrome` cho themed icon Android 13. Xem trước: `docs/icon.png`.
- Ghi chú: repo vẫn tên `frigate-nvr-android` (GitHub sẽ redirect nếu đổi tên sau này).

## 3s. Cập nhật 28/10/2026 (lần 18) — log chọn/copy được

- Khung log bọc `SelectionContainer` nên nhấn giữ chọn/copy từng đoạn như văn bản thường.
- Thêm nút **Copy** (clipboard), **Chia sẻ** (ACTION_SEND), và **Xoá log** (chỉ ở nguồn "Ứng dụng").
- Xem log "Ứng dụng" tự tắt chế độ tự cập nhật để không phá vùng bôi đen.

## 3t. Cập nhật 29/10/2026 — sửa crash Canvas Timeline (từ crash log)

Log người dùng gửi: `IllegalArgumentException: maxHeight(-4) must be >= than minHeight(0)` tại
`TimelineScreen.kt:383` (drawText). Nguyên nhân: khi xoay màn hình/measure lại, Canvas bị đo cao 0
nhưng vẫn vẽ nhãn giờ ở y=4 -> `maxHeight = 0 - 4 = -4`. Đã sửa:
- `if (w <= 0f || h <= 4f) return@Canvas`
- chỉ vẽ nhãn giờ khi `h > 20f`; bong bóng thời gian khi `h > bh + 12f`
- thêm `heightIn(min = 40.dp)` cho Canvas
(Đây chính là crash khi bấm Toàn màn hình ở trình xem lại — xoay ngang làm Canvas measure lại.)

## 3u. Cập nhật 29/10/2026 — bấm thông báo mở live camera + panel sự kiện

- Notification mang `EXTRA_CAMERA` + `EXTRA_OPEN_EVENTS`; `MainActivity` gọi
  `DeepLinks.openCamera(camera, openEvents = true)`.
- Route `camera/{name}?panel=events` -> `CameraLiveScreen(initialPanel = 1)`: mở **live của camera
  đang báo** kèm **panel sự kiện của camera đó** bên dưới (không mở trình xem sự kiện).
- Deep link `event/{id}` vẫn giữ cho các luồng khác (ví dụ từ panel sự kiện).

## 3v. Cập nhật 29/10/2026 — hoàn tất các việc còn treo

- **Màn Tổng quan** (`overview`, mở từ Cài đặt → Hệ thống): phiên bản, uptime/CPU/RAM, detection fps,
  cảnh báo (`/api/notices`), fps từng camera, dung lượng theo camera, và **danh sách clip đã xuất**
  (`/api/exports`) có nút tải; lối tắt tới Nhật ký/Dung lượng.
- **Export có theo dõi job**: nút Tải ở Xem lại tạo `POST /api/export/{cam}/start/{s}/end/{e}`,
  poll `GET /api/jobs/export/{id}` (dùng `current_step` + `progress_percent`) rồi tải file qua
  `/exports/<tên>`; nếu job lỗi/không có thì **fallback** cắt trực tiếp `clip.mp4`.
- **Lọc sự kiện nâng cao**: thêm pill **thời gian** (Mọi lúc/1 giờ/24 giờ/7 ngày → `after`)
  và **vùng** (`zones` lấy từ config camera → `zones=`).
- **Thông báo theo nhãn**: Cài đặt → Thông báo → "Nhãn nhận thông báo" (DataStore + service lọc `e.label`).
- **Sự kiện 404**: nếu sự kiện đã bị xoá, màn chi tiết hiện nút "Mở live camera <cam>"
  (deep link thông báo giờ mang kèm camera).

## 3w. Cập nhật 29/10/2026 — màn Hệ thống kiểu Frigate (biểu đồ + dung lượng)

- Poll `/api/stats` mỗi 5s, giữ 160 mẫu cho bộ phát hiện đầu tiên:
  `detectors.<name>.inference_speed` (ms), `.cpu` (%), `.mem` (%) → **3 biểu đồ cột**
  (cột xanh, cam khi gần đỉnh), kèm giá trị hiện tại — giống trang System của Frigate.
- **Dung lượng**: `service.storage` (Bản ghi, /tmp/cache, /dev/shm) với used/total + % + thanh tiến trình;
  thêm "Bản ghi sớm nhất" lấy từ key nhỏ nhất của `/api/recordings/summary`.
- **Bảng Lưu trữ Camera**: từ `/api/recordings/storage` — camera, dung lượng, %, **băng thông MiB/giờ**
  (field `bandwidth`).
- Giữ nguyên các mục cũ: hệ thống/uptime/CPU/RAM, camera fps, cảnh báo, clip đã xuất (tải được).

## 3x. Cập nhật 29/10/2026 — tự phát Xem lại + tìm tương tự + LPR/Faces

- **Tab Xem lại tự phát khi mở**: vào tab (hoặc đổi camera/ngày) là phát ngay **00:00** của camera;
  nếu khung 00h không có bản ghi thì phát **khung sớm nhất có dữ liệu** (tránh màn hình lỗi 404).
  Chỉ tự phát một lần cho mỗi cặp (ngày, camera) — không giành quyền điều khiển khi người dùng đã chọn giờ.
- **Tìm sự kiện tương tự**: nút trong trang sự kiện gọi `/api/events/search?event_id=...&search_type=thumbnail`,
  hiện dải thumbnail bên dưới; bấm để mở sự kiện đó.
- **Biển số xe (LPR)**: Cài đặt → Biển số đã nhận diện → `/api/recognized_license_plates?split_joined=1`;
  bấm một biển số sẽ nhảy sang tab Sự kiện với truy vấn đã điền (`SearchStore`).
- **Khuôn mặt**: Cài đặt → Khuôn mặt đã đăng ký → `/api/faces` + ảnh `/clips/faces/<tên>/<file>`
  (dùng OkHttp có Bearer nên ảnh qua được auth).

## 3y. Cập nhật 29/10/2026 — thiết kế lại tab Camera (trang chủ)

- **Header**: tiêu đề lớn "Camera" + dòng trạng thái "N camera · M đang ghi" (chấm xanh) + nút tải lại.
- **Carousel camera nổi bật**: thẻ 16:9 rộng 84% màn hình (lộ mép thẻ kế tiếp để vuốt), ảnh `latest.jpg`
  làm nền + gradient tối, nhãn **LIVE** (đỏ), **REC**, chip **fps** (từ `/api/stats`), tên camera
  và sự kiện gần nhất ("person · 5 phút trước"), nút chevron tròn. Chạm để mở live (kèm warmStream).
- **3 thẻ số liệu nhanh**: sự kiện **hôm nay** (tổng `/api/events/summary` hôm nay), **đang ghi** x/y camera,
  **lưu trữ %** (used/total lớn nhất trong `service.storage`).
- **Danh sách "Tất cả camera"** (inset-grouped iOS): thumbnail, tên, chấm REC, fps, số sự kiện hôm nay,
  icon audio nếu có, sự kiện gần nhất, chevron.
- Dữ liệu tự làm mới mỗi 8 giây (stats + events summary + ảnh), tải lại thủ công bằng nút ở header.

## 3z. Cập nhật 29/10/2026 — nút bật/tắt thông báo nhanh trên tab Camera

- Chip cạnh nút tải lại ở header tab Camera: **"Thông báo"** (xanh dương khi bật) / **"Đã tắt"** (xám).
- Chạm để bật: xin quyền POST_NOTIFICATIONS (Android 13+) rồi start `EventWatchService` + `setNotifyEnabled(true)`;
  tắt: `stopService` + `setNotifyEnabled(false)`. Dùng chung logic với Cài đặt nên trạng thái luôn đồng bộ.

## 3za. Cập nhật 29/10/2026 — tab Camera dạng lưới gọn

- Bỏ carousel vuốt ngang (thẻ quá to) và bỏ mục "Tất cả camera" ở dưới.
- Toàn bộ tab là **lưới thẻ 16:9** (`LazyVerticalGrid`, `Adaptive(158dp)`), header và 3 thẻ số liệu
  chiếm toàn chiều ngang (`GridItemSpan(maxLineSpan)`).
- Mỗi thẻ: ảnh latest + LIVE/REC + chip fps + tên + sự kiện gần nhất + số sự kiện hôm nay
  (+ icon audio nếu có) — đủ thông tin nên không cần danh sách riêng.

## 3zb. Cập nhật 29/10/2026 — header thương hiệu trên tab Camera

- Thêm hàng brand trên cùng tab Camera: icon app (bo góc 7dp) + **FriCam** (đậm) + "Frigate NVR" (mờ)
  và phiên bản `v<versionName>` bên phải; nằm trên tiêu đề lớn "Camera".

## 3zc. Cập nhật 29/10/2026 — thiết kế lại trang Cài đặt

Bố cục mới theo nhóm chức năng:
1. **Tài khoản**: người dùng hiện tại, vai trò, "Danh sách người dùng" (`/api/users`, chỉ admin thấy dữ liệu),
   Đăng xuất (có hộp thoại xác nhận).
2. **Kết nối** (thu gọn mặc định, chạm để mở): địa chỉ server, tài khoản, mật khẩu, go2rtc URL,
   ghi nhớ mật khẩu, tin chứng chỉ tự ký, nút "Lưu & kết nối". Header hiển thị host hiện tại.
3. **Cấu hình Frigate** (nhóm mới, đặt tên theo chức năng): Tổng quan hệ thống, **Cấu hình Camera**
   (màn mới: bật/tắt Phát hiện / Ghi hình / Chụp ảnh / Âm thanh cho từng camera qua
   `PUT /api/camera/{cam}/set/{feature}`, cập nhật lạc quan + hoàn tác khi lỗi), **Thư viện khuôn mặt**,
   Biển số đã nhận diện, Nhật ký, Dung lượng ghi hình, Phiên bản Frigate.
4. **Thông báo**: bật/tắt, lọc theo camera, lọc theo nhãn.
5. **Ứng dụng**: phiên bản FriCam (versionCode), mở giao diện web Frigate.

## 3zd. Hotfix 29/10/2026 — crash tab Camera sau ~2 giây

- Nguyên nhân: header brand dùng `painterResource(R.mipmap.ic_launcher)` — đây là **adaptive icon**
  (`mipmap-anydpi-v26/ic_launcher.xml`), Compose không vẽ được trực tiếp nên ném lỗi khi header
  được compose (header chỉ render sau khi `/api/config` xong, tức ~2 giây sau khi mở app).
- Sửa: thay bằng logo vẽ trực tiếp (Box 26dp, gradient xanh `IOSBlue → #5E5CE6`, icon Videocam trắng).
  Không còn phụ thuộc resource mipmap.

## 3ze. Cập nhật 29/10/2026 — quản lý người dùng & khuôn mặt ngay trong app

### Người dùng (cần admin)
- `GET /api/users` để liệt kê; **thêm** `POST /api/users` (username/password ≥ 12 ký tự/role),
  **đổi vai trò** `PUT /api/users/{u}/role`, **đặt mật khẩu** `PUT /api/users/{u}/password`,
  **xoá** `DELETE /api/users/{u}` (không xoá được `admin` mặc định).
- UI: nút + trên header, chạm một dòng để mở hộp thoại hành động; lỗi server hiển thị nguyên văn
  (đã bổ sung đọc `message`/`detail` trong JSON lỗi, thêm nhánh 400).

### Khuôn mặt (Face Recognition)
- **Tạo người**: `POST /api/faces/{name}/create`.
- **Đăng ký ảnh**: `POST /api/faces/{name}/register` (multipart field `file`, chọn ảnh từ thư viện).
- **Xoá người**: `POST /api/faces/{name}/delete` với toàn bộ `ids` trong thư mục.
- **Train từ sự kiện**: trong trang sự kiện → "Gán khuôn mặt cho sự kiện" →
  `POST /api/faces/train/{name}/classify` body `{event_id}` (Frigate tự cắt khuôn mặt từ ảnh sự kiện).
- `/api/faces` và `/api/recognized_license_plates` giờ **ném lỗi ra UI** thay vì trả rỗng im lặng,
  nên nếu Frigate báo "Face recognition is not enabled" bạn sẽ thấy đúng thông báo.
- LPR: Frigate 0.18 **không có API thư viện biển số** để thêm/sửa; biển số sinh ra từ sự kiện
  (`event.data.recognized_license_plate`), chỉ có `POST /api/lpr/reprocess` để xử lý lại. App giữ
  màn danh sách + bấm để tìm sự kiện; muốn sửa dữ liệu biển phải qua Frigate/DB.

## 3zf. Cập nhật 29/10/2026 — theo dõi sự kiện khuôn mặt

Dữ liệu: Frigate gắn `sub_label` cho sự kiện `person` — tên đã đăng ký, hoặc chuỗi `"unknown"`
khi không khớp (ngưỡng `unknown_score`). Vì vậy app phân loại trực tiếp từ sub_label.

- **Thẻ "Khuôn mặt" trên trang chủ Camera** (nằm dưới 3 thẻ số liệu):
  - Hai chip đếm **Đã biết N** (xanh) / **Chưa rõ M** (cam), chạm để lọc dải ảnh, chạm lần nữa để bỏ lọc.
  - Dải thumbnail ngang (64dp) của khuôn mặt hôm nay; mỗi ảnh có nhãn tên (xanh) hoặc "Chưa rõ" (cam).
  - "Xem tất cả" → màn Sự kiện khuôn mặt; chạm ảnh → mở sự kiện.
- **Màn "Sự kiện khuôn mặt"**: lọc Tất cả / Đã biết / Chưa rõ, lưới ảnh 1:1 có nhãn tên,
  chạm một ảnh → hộp thoại "Mở sự kiện" hoặc **gán tên** (train từ ảnh sự kiện bằng
  `POST /api/faces/train/{name}/classify` với `event_id`), danh sách tên có sẵn hiển thị để chọn nhanh.
- Dữ liệu lấy qua `/api/events?label=person&has_snapshot=1` rồi lọc client-side theo sub_label.

## 3zg. Cập nhật 29/10/2026 — sửa nhãn phiên bản bị "vv0.13.0"

- Nguyên nhân: CI đặt `APP_VERSION_NAME` = tên tag (`v0.13.0`) nên `BuildConfig.VERSION_NAME` đã có "v",
  trong khi UI lại ghép thêm `"v..."` -> "vv0.13.0".
- Thêm `ui/appVersionLabel`: bỏ tiền tố v/V rồi ghép đúng một chữ **V** (vd. `V0.13.0`);
  dùng ở header Cài đặt, hàng "Phiên bản FriCam" và header brand tab Camera; bỏ hậu tố `(build code)`.

## 3zh. Cập nhật 29/10/2026 — sửa tiêu đề hàng cài đặt bị xuống dòng

- Bỏ giá trị dài "phát hiện · ghi hình · âm thanh" ở hàng **Cấu hình Camera**.
- `IosRow`: tiêu đề `maxLines = 1` + ellipsis, subtitle tối đa 2 dòng, giá trị bên phải giới hạn
  `widthIn(max = 200.dp)` + ellipsis — không còn cảnh tiêu đề bị bóp thành 4 dòng.

## 4a. Cập nhật 29/10/2026 — GĐ A (Play-ready) + GĐ B (P0)

### GĐ A — sẵn sàng Google Play
- **targetSdk/compileSdk 36** (bắt buộc với app mới/cập nhật từ 31/08/2026), AGP **8.10.1**, Gradle **8.11.1**.
- Edge-to-edge: `enableEdgeToEdge` với `SystemBarStyle.dark` (icon thanh hệ thống luôn sáng cho nền tối).
- CI: cài `platforms;android-36` + `build-tools;36.0.0` nếu thiếu, build **APK + AAB** (`bundleRelease`),
  upload cả hai artifact, tag `v*` đính cả APK và AAB; `APP_VERSION_NAME` bỏ tiền tố `v` (semver số).
- **Demo mode**: nút “Dùng bản demo” ở màn đăng nhập → `https://demo.frigate.video` (Frigate 0.18.2 công khai,
  `auth.enabled=false`); `signIn` cho phép tài khoản trống và dùng phiên ẩn danh.
- **Privacy policy** `docs/privacy.md` (vi + en) + hàng “Chính sách quyền riêng tư” và “Mã nguồn / Báo lỗi”
  trong Cài đặt → Ứng dụng. Cần bật GitHub Pages (Settings → Pages → main /docs) để có URL HTTPS.
- 16 KB page size: đã kiểm tra AAR WebRTC 137.7151.05 (`p_align = 0x4000`) → đạt.

### GĐ B — tính năng P0
- **Cấu hình Camera mở rộng**: enabled, detect, motion, recordings, snapshots, audio, notifications,
  review_alerts, review_detections, object_descriptions + **profile cấu hình** (`GET /api/profiles`,
  `PUT /api/camera/*/set/profile`). Sửa lỗi tên feature: `record` → **`recordings`**.
- **Sửa dữ liệu sự kiện**: nhãn phụ (`/events/{id}/sub_label`), biển số
  (`/events/{id}/recognized_license_plate`), thuộc tính (`/events/{id}/attributes`),
  false positive (`/events/{id}/false_positive`).
- **Đổi tên khuôn mặt**: `POST /api/faces/{old_name}/rename`.
- **Cảnh báo**: chạm vào cảnh báo trong Hệ thống để **Đã hiểu** (`/notices/{id}/acknowledge`)
  hoặc **Ẩn vĩnh viễn** (`/notices/{id}/mute`).

### Việc còn lại cho Play
1. Bật GitHub Pages (Settings → Pages → Deploy from a branch → `main` / `/docs`) để có URL privacy.
2. Tạo tài khoản Play Console (25 USD, xác minh danh tính) → tạo app → upload AAB.
3. App content: privacy URL, ads = Không, **Sign-in details** = hướng dẫn “Dùng bản demo”
   (hoặc URL `https://demo.frigate.video`, không cần tài khoản), target audience 18+, content rating, Data safety.
4. Closed test 12 tester / 14 ngày liên tục → apply production.
5. Store assets: icon 512, feature graphic 1024x500, screenshot điện thoại.

## 4b. Cập nhật 29/10/2026 — GĐ C + sửa icon/ảnh thông báo

- **Icon thông báo**: thay `android.R.drawable.ic_menu_camera` (icon hệ thống cũ) bằng vector
  `drawable/ic_stat_fricam.xml` (logo chim trắng của app); áp dụng cho cả thông báo sự kiện,
  foreground service và thông báo tải media.
- **Ảnh phát hiện trong thông báo**: tải `snapshot.jpg` của sự kiện bằng OkHttp có Bearer,
  downsample ≤1080px, hiển thị bằng `BigPictureStyle` (ảnh lớn) + `setLargeIcon` (avatar tròn).
  Tiêu đề đổi thành “Phát hiện người”/“Phát hiện người: <tên>” khi label = person.
- **Màn Cảnh báo (Review)**: `GET /api/review` với bộ lọc Chưa xem / Alert / Detection / Đã xem / Tất cả;
  thumbnail lấy từ sự kiện đầu tiên trong `data.detections` (fallback `latest.jpg`); bấm để phát
  `/api/review/{id}/clip.mp4` trong player toàn màn hình; nút ✓ gọi `POST /api/reviews/viewed`.
  Vào từ Cài đặt → Cấu hình Frigate → “Cảnh báo (review)”.
- **Xem trước khi tua timeline**: khi kéo playhead, hiện ảnh `GET /api/{cam}/recordings/{epoch}/snapshot.jpg?height=144`
  kèm giờ tương ứng; thả tay thì phát đúng thời điểm như trước.
- **Tài sản store**: `docs/store/icon-512.png`, `docs/store/feature-graphic-1024x500.png`,
  `docs/store/listing.md` (mô tả VI/EN, App content, Data safety, ghi chú i18n).

## 4c. Cập nhật 29/10/2026 — chính sách riêng tư trong app

- Thêm `PrivacyScreen` (VI + EN) đọc offline ngay trong app: **Cài đặt → Ứng dụng → Chính sách quyền riêng tư**;
  trong màn có nút “Bản web” (GitHub Pages) để đối chiếu.
- Bỏ hàng **“Mã nguồn / Báo lỗi”** (không bắt buộc với Google Play).
- Lưu ý: Play **vẫn yêu cầu URL privacy policy** trong store listing → vẫn cần bật GitHub Pages.

## 4d. Cập nhật 29/10/2026 — thêm ảnh sự kiện vào thư viện khuôn mặt

- Trang sự kiện: nút **“Thêm vào thư viện khuôn mặt”** mở hộp thoại chọn/tạo tên, có 2 cách:
  1. **Train** (`POST /api/faces/train/{name}/classify` với `event_id` — Frigate tự cắt mặt).
  2. **Thêm ảnh này vào thư viện** — app tải snapshot gốc (`/api/events/{id}/snapshot.jpg`), **cắt quanh
     box nhận diện + 20% viền**, nén JPEG rồi `POST /api/faces/{name}/register` (multipart).
     Cách này dùng khi Frigate không tự tìm thấy mặt trong ảnh toàn cảnh.
- Lỗi từ Frigate (vd. "No face detected") hiển thị nguyên văn ngay dưới nút.

## 4e. Cập nhật 29/10/2026 — thêm lại nút khuôn mặt + nhận biết face_recognition tắt

- Sửa hồi quy: các item/hộp thoại **“Thêm vào thư viện khuôn mặt”** và **“Sửa thông tin sự kiện”**
  từng bị mất khỏi `EventsScreen.kt` (chỉ còn state) — đã thêm lại đúng vị trí dưới nút sự kiện tương tự.
- Hộp thoại khuôn mặt có 2 cách: **Train** (`/api/faces/train/{name}/classify` với event_id) và
  **Thêm ảnh này** (tải snapshot gốc, cắt box +20% viền, nén JPEG, `POST /api/faces/{name}/register`).
- `FrigateConfig` đọc thêm `face_recognition.enabled`:
  - Trang sự kiện: nếu tắt, nút vẫn hiện kèm ghi chú đỏ; hộp thoại chỉ giải thích, không cho thao tác.
  - Thư viện khuôn mặt: banner “đang TẮT trong Frigate”, ẩn nút thêm người.
- Hành vi khi Frigate không bật face recognition: `/api/faces` trả `{}` (không lỗi), mọi thao tác
  create/register/train/rename/delete trả **400 `Face recognition is not enabled.`**; person events
  không có `sub_label` nên thẻ Khuôn mặt/Sự kiện khuôn mặt trống.

## 4f. Cập nhật 29/10/2026 — xem toàn bộ ảnh của một người

- Chạm một người trong **Thư viện khuôn mặt** → màn `FacePersonScreen` (`face/{name}`):
  lưới **tất cả ảnh đã train** của người đó (ảnh lấy từ `/clips/faces/<tên>/<file>`).
- Mỗi ảnh có nút ✕ để xoá riêng (`POST /api/faces/{name}/delete` với `ids=[file]`).
- Hàng nút: **Thêm ảnh** (thư viện, multipart `register`), **Đổi tên** (`/faces/{old}/rename`),
  **Xoá người** (xoá toàn bộ ảnh).
- Danh sách người vẫn hiển thị ảnh đại diện + số ảnh; hộp thoại cũ đã bỏ để tránh trùng chức năng.

## 4g. Cập nhật 29/10/2026 — logo mới ở header + header cố định

- Brand bar dùng **đúng logo mới**: nền gradient navy `#0A1526 → #12375E` (như `ic_launcher_background`)
  + ảnh vector `ic_launcher_foreground` (chim trắng-xanh); thay cho ô xanh + icon videocam tạm.
- Tab Camera: **header cố định** (BrandBar + tiêu đề “Camera” + chip thông báo/nút tải lại) nằm ngoài
  `LazyVerticalGrid`; chỉ phần thẻ số liệu, thẻ khuôn mặt và lưới camera cuộn.

## 4h. Cập nhật 29/10/2026 — Xem lại: phát tại thời điểm hiện tại, chặn tua quá giờ

- Mở tab Xem lại (ngày hôm nay) → tự phát ở **thời điểm hiện tại − 1 phút** thay vì 00:00
  (ngày cũ vẫn phát 00:00 / khung sớm nhất có dữ liệu).
- Giới hạn `maxMinutes` theo ngày: hôm nay = hiện tại − 1 phút; ngày khác = 23:59.
  Kéo playhead hoặc chạm dải quá mốc này sẽ **tự kẹp về mốc hiện tại**, không còn rơi vào
  vùng chưa ghi hình và hiện “Không phát được video”.

## 4i. Cập nhật 29/10/2026 — làm rõ tiến trình tải ở Xem lại

- Nút **Tải** chạy 2 bước và giờ ghi rõ:
  1. `Bước 1/2 · Frigate đang tạo file (<bước>) xx%` — server tạo export bằng
     `POST /api/export/{cam}/start/{s}/end/{e}`, poll `/api/jobs/export/{id}`
     (`current_step` = queued/preparing/encoding|copying/encoding_retry/finalizing, `progress_percent`).
  2. `Bước 2/2 · Đang tải về máy xx%` — tải `/exports/<file>` qua MediaSaver, có notification tiến trình.
- Vì sao khác bản cũ: trước đây tải trực tiếp `clip.mp4` (cắt khi phát, không biết tiến trình, dễ lỗi với
  khoảng dài). Export job tạo file MP4 hoàn chỉnh trên Frigate rồi mới tải — chậm hơn nhưng có tiến trình
  và ổn định; nếu job lỗi/không dùng được thì tự fallback về `clip.mp4`.

## 4j. Cập nhật 29/10/2026 — thêm nút “Tải nhanh” ở Xem lại

- Cạnh “Tải” (export job có tiến trình 2 bước) có thêm **“Tải nhanh”**:
  gọi trực tiếp `/{cam}/start/{s}/end/{e}/clip.mp4`, tải ngay không chờ Frigate tạo file;
  tiến trình hiển thị “Đang tải nhanh… x%”, vẫn có notification trên thanh trạng thái.
- Phù hợp khi cần lấy nhanh một khung giờ; “Tải” vẫn dành cho file MP4 hoàn chỉnh/ổn định hơn.

## 4k. Cập nhật 29/10/2026 — thiết kế lại màn Hệ thống + xoá clip đã xuất

- **Hero card** gradient navy ở đầu: phiên bản Frigate + thời gian chạy + 3 ô CPU / RAM / tốc độ phát hiện
  (gộp các dòng rời rạc trước đây; nhóm "Hệ thống" giờ chỉ còn lối tắt Nhật ký/Dung lượng).
- **Dung lượng**: thẻ bo 18dp, % lớn bên phải, **thanh tiến trình dày 14dp (gấp đôi bản cũ 7dp)**,
  màu theo ngưỡng (xanh <70%, cam ≥70%, đỏ ≥90%), ghi chú “Bản ghi sớm nhất”.
- **Bộ phát hiện**: 3 biểu đồ gọn hơn (64dp), giá trị hiện tại in đậm.
- **Clip đã xuất**: mỗi dòng có 2 nút — **Tải** và **Xoá** (có hộp thoại xác nhận);
  xoá gọi `POST /api/exports/delete` body `{ids:[...]}` rồi tải lại danh sách + dung lượng.

## 4l. Cập nhật 29/10/2026 — sửa màu trang đăng nhập

- Tiêu đề “FriCam” và nhãn checkbox trước đây dùng màu mặc định của theme (đen trên nền đen) →
  đặt rõ `IOSLabel`.
- `Checkbox` dùng `CheckboxDefaults.colors(checkedColor=IOSBlue, uncheckedColor=IOSSecondaryLabel,
  checkmarkColor=White)`; ô nhập dùng `OutlinedTextFieldDefaults` (chữ trắng, label xám, viền xanh).

## 4m. Cập nhật 29/10/2026 — giao diện sáng/tối

- `ThemeState` (SharedPreferences `fricam_theme`) giữ lựa chọn; `IOS*` đổi thành **getter đọc state**
  nên cả app recompose khi đổi theme; `FrigateTheme` chọn colorScheme sáng/tối + đổi màu icon thanh
  hệ thống và nền cửa sổ theo theme.
- Nút **mặt trời/mặt trăng** trên header tab Camera (cạnh chip Thông báo) để chuyển nhanh.
- Palette sáng: nền `#F2F2F7`, card trắng, chữ đen, xám `#3C3C43`; đã thay các màu tối hardcode
  trong Events/Faces/FacePerson/Cameras và bottom navigation bằng biến palette.

## 4n. Cập nhật 29/10/2026 — login mặc định + sửa CPU/RAM & biểu đồ Hệ thống

- Trang đăng nhập: địa chỉ mặc định **https://192.168.10.2:8971** (chốt lại: 8971, không phải 8071).
- CPU/RAM trong hero trước đây đọc `service.cpu_usage|mem_usage` — **không tồn tại ở Frigate 0.18**.
  Nay đọc `cpu_usages["frigate.full_system"] = {cpu, mem}` (chuỗi %), có fallback field cũ.
- `JsonObject.d()` đọc được cả số và **chuỗi số** (0.18 trả `detectors.cpu = "15.1"`).
- Biểu đồ detector: cửa sổ cố định **60 cột vẽ từ phải sang**, cột mảnh; hiện “Đang thu thập mẫu… (n/60)”
  khi <3 mẫu; chỉ tô cam khi ≥8 mẫu (trước đây 1 mẫu = 1 thanh cam khổng lồ) và poll 3 giây/lần.
- Dung lượng: bỏ thẻ trùng khi recordings và clips cùng ổ (`total|used` giống nhau), nhãn rõ
  “Bản ghi” / “Ảnh & clip”.

## 4o. Cập nhật 29/10/2026 — Cast lên TV/Chromecast

- **Frigate API KHÔNG có endpoint cast/DLNA/Chromecast** (đã grep toàn bộ 181 endpoint). Vì vậy cast làm
  phía app bằng **Google Cast SDK** (`play-services-cast-framework:21.4.0`), dùng **Default Media Receiver**.
- Nguồn phát: **HLS của go2rtc** `…:1984/api/stream.m3u8?src=<camera>` — TV tự tải được, không cần JWT
  (endpoint `/api/go2rtc/...` của Frigate có xác thực nên Chromecast không dùng được).
- UI: nút **Cast/CastConnected** trên toolbar live → hộp thoại liệt kê thiết bị (MediaRouter discovery,
  12 giây/lần mở), chọn thiết bị → tải media vào phiên; nút **Ngắt cast**; lỗi hiện Toast.
- Điều kiện: TV/Chromecast cùng LAN với go2rtc, port 1984 mở và không đặt auth; HLS được hỗ trợ.
- `CastOptionsProvider` đăng ký qua meta-data trong manifest; `MediaMetadata` 21.4.0 không có Builder
  nên dùng constructor + `putString`.

## 4p. Hotfix 29/10/2026 — nút Cast không phản hồi

- Nguyên nhân: khối `if (showCastDialog) { CastDeviceDialog(...) }` **chưa được chèn** vào
  `CameraLiveScreen` (patch trước trượt anchor) nên bấm nút chỉ đổi state mà không có UI.
- Đã chèn dialog đúng vị trí (trước bottom sheet cài đặt) + Toast cảnh báo khi
  `CastContext` không khả dụng (máy không có Google Play Services).

## 4q. Cập nhật 29/10/2026 — cast không tìm thấy thiết bị

- Dùng **`CastContext.mergedSelector`** thay selector tự dựng; thêm **multicast lock** khi mở hộp thoại
  (`CHANGE_WIFI_MULTICAST_STATE`) — một số router/OEM chặn mDNS nếu app không giữ lock.
- Hộp thoại chẩn đoán: báo điện thoại có đang ở **WiFi** hay 4G/VPN (cast không dò được qua 4G/VPN
  hoặc khác VLAN), và nút **“Sao chép URL luồng HLS”** để kiểm tra URL trên TV.
- Lưu ý: HA Advanced Camera cast chạy trên **máy chủ HA trong LAN** (pychromecast), còn app dò trực tiếp
  từ điện thoại — nếu điện thoại dùng 4G/VPN/Tailscale thì không thấy thiết bị dù HA thấy.
  Hướng bổ sung (chưa làm): cast qua HA REST (`media_player.play_media`) với URL HLS go2rtc.

## 4r. Cập nhật 29/10/2026 — cast qua HA + cast lên panel Darboard

- **Home Assistant** (không phụ thuộc WiFi của điện thoại): Cài đặt → “Phát lên màn hình khác”
  nhập **HA URL + long-lived token**. Hộp thoại Cast có mục **“Qua Home Assistant”**:
  `GET /api/states` lọc `media_player.*` → chọn → `POST /api/services/media_player/play_media`
  với `media_content_id = <go2rtc HLS>`, `media_content_type = video`. HA (trong LAN) điều khiển TV,
  nên điện thoại ở 4G/VPN vẫn cast được nếu tới được HA.
- **Panel Darboard** (dự án remote webview): server có API sẵn
  `GET /screens/list` (id/tên/online) và `POST /screens/act {id, act:"url", url}`.
  App mở `http://<darboard>:18080/cam.html?src=<camera>` trên panel — trang này do server proxy go2rtc,
  nên không cần quyền truy cập go2rtc trực tiếp từ panel.
- Cấu hình lưu DataStore (`darboard_url`, `ha_url`, `ha_token`), có nút “Lưu cấu hình cast”.
- Không có endpoint cast trong Frigate API: cả 2 hướng đều là điều phối từ server (HA/Darboard) tới thiết bị.

## 4s. Cập nhật 29/10/2026 — chẩn đoán cast (3 hướng)

- Thêm nút **“Kiểm tra kết nối cast”** trong Cài đặt: gọi `GET /screens/list` (Darboard) và
  `GET /api/states` (HA), hiện kết quả từng dòng kèm URL + HTTP + số thiết bị, hoặc lỗi cụ thể.
- Hộp thoại Cast luôn hiện gợi ý khi chưa cấu hình Darboard/HA (trước đây ẩn hẳn mục nên dễ tưởng “không có thiết bị”).

## 4t. Cập nhật 29/10/2026 — Darboard trên điện thoại không gọi được 18080

- Đo từ host 192.168.10.126: `http://192.168.10.2:18080/screens/list` → **HTTP 200**, trả panel
  (`esp32-80f1b2d35fb5`, ip 192.168.10.200…). HA `:8123` từ host trả 401 (chưa auth) như app vẫn OK
  nghĩa là app gọi HA đúng.
- Vì vậy lỗi “Lỗi không xác định” là phía **đường mạng của điện thoại** tới 18080. Đã đổi sang client
  cast riêng (timeout 6/10/15s) và in rõ `ExceptionClass: message` + URL, kèm gợi ý
  (ConnectException = cổng đóng/firewall, SocketTimeout = VPN chặn, UnknownHost = DNS).
- Cách vòng qua: dùng **URL ingress** của add-on làm “Darboard server”
  (`http://192.168.10.2:8123/api/hassio_ingress/<token>`) — app gọi HA (đã OK) rồi HA proxy vào add-on.
- HA cast: 4 media_player đã thấy (TX5-ATV6, Guition…, LG webOS), dùng
  `media_player.play_media` + HLS go2rtc.

## 4u. Cập nhật 29/10/2026 — cast giống Advanced Camera (qua HA), bỏ Darboard

- **Bỏ hoàn toàn Darboard** (settings, dialog, repo).
- Cài đặt → “Phát lên màn hình khác”: **HA URL**, **HA token**, **Dashboard cast** + **View cast** (tuỳ chọn).
- `haCast(entityId, hls, mp4)` thử lần lượt, trả về cách thành công:
  1. **`cast.show_lovelace_view`** (dashboard_path/view_path) — đúng cách Advanced Camera
     “Dashboard casting”, độ trễ thấp vì TV mở view Lovelace chứa card camera.
  2. `media_player.play_media` với HLS (`media_content_type: video`).
  3. `media_player.play_media` với MP4 (`video/mp4`).
  4. Nếu entity là **webOS**: `webostv.command` → `ssap://media.viewer/open` (HLS), fallback mở browser.
  5. Nếu entity là **Android TV**: `androidtv.adb_command` → `am start -a VIEW -d <mp4> -t video/*`.
- Hộp thoại Cast hiển thị “Đã cast tới <tên> · <cách>”, lỗi cuối cùng gộp mô tả từng bước.
- Ghi chú: dashboard casting cần **Google Cast device** (Chromecast/Android TV có cast). LG webOS
  dùng nhánh webostv; nếu TV không nhận `media.viewer.open` thì fallback mở trình duyệt.

## 4v. Cập nhật 29/10/2026 — xác nhận crash log là entry cũ + logo vẽ bằng Canvas

- Log người dùng gửi có header `app vv0.11.0 (67) · 10:06` — **trước bản v0.11.1**, đúng lỗi
  `painterResource(R.mipmap.ic_launcher)` (adaptive icon). Bản hiện tại không còn đường code này.
- Để chắc chắn không tái diễn: thay `painterResource(R.drawable.ic_launcher_foreground)` trong `BrandBar`
  bằng **`FriCamLogo`** (`ui/BrandLogo.kt`) vẽ chim + nền navy **trực tiếp bằng Canvas/Path**, không nạp resource.
- Crash log header đã có phiên bản từ v0.11.1, nên entry mới sẽ ghi `V0.19.1` — dễ phân biệt entry cũ.

## 4w. Cập nhật 29/10/2026 — dọn mục truyền màn hình

- Đổi tên nhóm cài đặt **“Phát lên màn hình khác” → “Truyền màn hình”**; hộp thoại cũng đổi tiêu đề
  thành “Truyền màn hình”.
- Bỏ **Dashboard cast** và **View cast** (và toàn bộ field/lưu trữ liên quan). Chỉ còn:
  HA URL + token; cast thử `media_player.play_media` (HLS/MP4) → `webostv.command` (LG) →
  `androidtv.adb_command` (Android TV).
- Ghi chú: logo header đã vẽ bằng Canvas từ v0.19.1; crash log `vv0.11.0` là entry cũ.

## 4. Việc còn lại

1. **Test thật trên điện thoại**: cài APK, đăng nhập, kiểm tra 3 luồng nặng nhất — MJPEG live, phát clip sự kiện, HLS "Xem lại" (HLS cần server bật record).
2. **GĐ3** (chưa làm): thông báo Web Push/VAPID, điều khiển PTZ `/api/camera/{name}/set/{feature}`, tìm kiếm nâng cao (`/api/events/search`, motion search), export (`/api/exports`), nhiều server, live WebRTC qua go2rtc.
3. Nếu muốn build không tốn phút Actions khi repo chuyển private: thêm self-hosted runner (`runs-on: [self-hosted, linux, x64]`) — nay repo public nên không cần.

## 5. Ghi chú kỹ thuật quan trọng

- Frigate trả JWT **chỉ trong `Set-Cookie`** (body rỗng) → `FrigateRepository.signIn()` đọc header, không đọc body.
- nginx của Frigate dùng `auth_request` và **forward `Authorization`** → dùng `Bearer` cho mọi request là đủ, kể cả `/vod/` (HLS) và ảnh; app vẫn dùng chung `OkHttpClient` cho Coil và ExoPlayer.
- `ReviewSegment.start_time` có thể là số epoch **hoặc** chuỗi ISO tuỳ version → model dùng `JsonElement` + hàm chuyển đổi.
- `/api/stats` đổi schema theo version → đọc bằng `JsonObject` và `doubleOrNull`, không hardcode.
- Ảnh Coil cần `ImageLoader` có `OkHttpClient` của app (interceptor gắn Bearer + TLS tự ký).
- `usesCleartextTraffic="true"` để dùng được `http://` trong LAN.

## 6. Cách làm việc tiếp

```bash
cd /root/work/frigate-android
./gradlew assembleDebug          # build thử
git push origin main             # CI tự build APK
git tag v0.2.0 && git push --tags  # tạo Release kèm APK
```

Repo local dùng remote SSH `github-frigate` (deploy key riêng, quyền ghi) — xem `~/.ssh/config`.


## 4x. Cập nhật 31/10/2026 — thông báo mở đúng sự kiện + nút Live

- **Thông báo sự kiện** giờ mở **trang sự kiện** và phát clip của đúng sự kiện đó
  (`DeepLinks.openEvent(eventId, camera)`; MainActivity ưu tiên `EXTRA_EVENT_ID`).
  Trước đó mở live kèm panel sự kiện.
- Màn live: nút **“Sự kiện” đổi thành “Live”** (bấm về trình phát live, panel = 0);
  xem danh sách sự kiện của camera bằng **icon Sự kiện trên toolbar** (panel = 1).
  “Xem lại” giữ nguyên (mở timeline của camera).

## 4y. Cập nhật 31/10/2026 — sửa lỗi phát lại (DECODER_INIT_FAILED, lỗi rải rác)

- Nguyên nhân: HLS bản ghi có camera dùng **H.265/HEVC**; phần cứng điện thoại có thể từ chối
  khởi tạo decoder (đặc biệt khi nhiều player/luồng cùng dùng decoder) → ExoPlayer báo
  `ERROR_CODE_DECODER_INIT_FAILED`; lỗi "thỉnh thoảng" ở camera khác do tranh chấp decoder hoặc IO mạng.
- Sửa:
  1. Nâng **Media3 1.4.1 → 1.11.1**, thêm **nextlib FFmpeg** (`nextlib-media3ext:1.11.1-0.17.0`,
     Kotlin 2.2.10) → giải mã phần mềm H.264/HEVC/VP8/VP9/AV1 khi phần cứng không nhận.
  2. Renderer mặc định `ON` (phần cứng trước); khi gặp lỗi decoder → tự chuyển `PREFER` (FFmpeg)
     và tạo lại player; lỗi IO/timeout → tự thử lại 1 lần sau 0,9 s.
  3. UI lỗi có nút **“Thử lại”**, hiển thị lý do thân thiện thay vì mã lỗi trần.
- Lưu ý: APK tăng kích thước do thư viện FFmpeg (AAB vẫn chia theo ABI khi phát hành Play).

## 4z. Cập nhật 31/10/2026 — thu gọn thanh điều khiển player

- Gộp **play · thời gian hiện tại · seekbar · tổng thời lượng · toàn màn hình** vào **một hàng duy nhất**
  sát mép dưới khung (trước đây 2 hàng, thanh đen cao ~95dp).
- Bỏ nền đen đặc, thay bằng **gradient mờ** (transparent → #88000000) cao ~48dp → che khung hình ít nhất;
  icon 20dp trong nút 34dp, nhãn 10sp.
- Hành vi giữ nguyên: chạm để hiện/ẩn, tự ẩn sau 4s khi đang phát, kéo seekbar để tua.

## 4ac. Cập nhật 31/10/2026 — xử lý nhận diện SAI (nhãn phụ không đúng)

**Frigate xử lý thế nào?** (theo docs `face_recognition.md` và API):
- Frigate **chỉ học danh tính đúng** (“who someone is”), **không có API “người này KHÔNG phải A”**.
  Nhãn phụ trên sự kiện là kết quả suy luận; ảnh trong `faces/train` là **gợi ý của từng lần nhận diện**,
  không phải người thật.
- Nếu ảnh **rõ** và đúng là người B → **gán cho B** (classify `training_file` hoặc `reclassify`),
  ảnh được thêm vào bộ train của B.
- Nếu ảnh **mờ/xa/sai rõ ràng** → **xoá ảnh khỏi train**, không gán vào A; thay bằng ảnh chất lượng tốt
  của A. Gán ảnh mờ vào A sẽ làm giảm độ chính xác của cả A.
- Nhãn của **sự kiện** (bản ghi) sửa bằng `POST /api/events/{id}/sub_label` — chỉ sửa dữ liệu sự kiện,
  **không** thay đổi bộ train.
- Không tạo hồ sơ cho người lạ bị nhận nhầm; giữ `unknown` và cải thiện ảnh train của người bị nhầm.

**App đã bổ sung**:
- Màn Huấn luyện → hộp thoại ảnh có thêm **“Xoá ảnh”** (`/api/faces/train/delete`) để bỏ ảnh xấu.
- Chi tiết người (ảnh đã train) → chạm ảnh: **Xoá ảnh** hoặc **Chuyển sang người khác**
  (`/api/faces/{name}/reclassify {id,new_name}`), kèm cảnh báo chỉ chuyển khi ảnh rõ/đúng người.
- Trang sự kiện: “Sửa thông tin sự kiện” → đổi **Nhãn phụ** (`/events/{id}/sub_label`).

## 4ab. Cập nhật 31/10/2026 — Huấn luyện khuôn mặt từ ảnh nhận diện gần đây

- Làm rõ dữ liệu: `GET /api/faces` trả **mọi thư mục** trong `clips/faces`, gồm key **“train”** —
  đây là **ảnh nhận diện gần đây** với tên file `<event_id>-<timestamp>-<tên_đoán>-<điểm>.webp`
  (do `face_recognition.save_attempts` lưu). App trước đây hiển thị “train” như một người → đã lọc bỏ.
- Thêm màn **“Huấn luyện khuôn mặt”** (Thư viện khuôn mặt → “Ảnh nhận diện gần đây”):
  lưới ảnh crop gần đây, nhãn tên/`chưa rõ` + % điểm; mỗi ảnh có nút **Thêm**:
  - Chọn người đã đăng ký → `POST /api/faces/train/{name}/classify {training_file}` (Frigate chuyển ảnh
    từ `faces/train` sang thư mục người đó và huấn luyện).
  - Nhập tên mới → gọi `POST /api/faces/{name}/create` rồi classify.
  - Nút phụ **“Nhận diện lại”** → `POST /api/faces/reprocess {training_file}` (Frigate nhận diện lại,
    đổi tên file theo tên/điểm mới).
- Thư viện khuôn mặt bỏ key “train” khỏi danh sách người; thêm dòng “Ảnh nhận diện gần đây (N ảnh)”.

## 4aa. Cập nhật 31/10/2026 — thêm tua ±5s, tắt tiếng; cố định khung xem trước timeline

- Player (dùng chung mọi trình phát): thêm **tua lùi 5s**, **tua tiến 5s** ngay sau nút play/phát,
  và **tắt/bật tiếng** cạnh nút toàn màn hình (icon VolumeOff/VolumeUp, áp dụng qua `player.volume`).
  Hàng điều khiển vẫn 1 hàng sát đáy (nút 30–34dp, icon 19–20dp).
- Timeline 24h: **khung xem trước luôn chiếm chỗ cố định 64dp** phía trên dải timeline; khi kéo playhead
  mới hiện ảnh + giờ bên trong khung đó → timeline không còn bị đẩy xuống/lên khi thao tác.

## 4ad. Cập nhật 31/10/2026 — chọn nhiều ảnh khi huấn luyện

- Màn **Huấn luyện khuôn mặt** có chế độ **Chọn**: nút “Chọn/Xong” trên header, “Chọn tất cả / Bỏ chọn hết”,
  chạm ảnh để tick (viền xanh + dấu ✓), hiển thị “Đã chọn N/M”.
- Thanh thao tác dưới cùng khi có ảnh chọn:
  - **Gán cho…** → chọn người/tên mới, gán hàng loạt bằng `train/{name}/classify {training_file}`,
    có tiến trình “Đang gán i/N…” và báo “Đã gán x/N (y lỗi)”.
  - **Xoá** → xoá hàng loạt khỏi `faces/train` (`/api/faces/train/delete {ids}`) sau khi xác nhận.
- Chạm ảnh khi **không** ở chế độ chọn vẫn mở hộp thoại từng ảnh (Huấn luyện / Nhận diện lại / Xoá ảnh).

## 4ae. Cập nhật 31/10/2026 — giữ màn hình sáng khi xem live/playback

- Thêm `KeepScreenOn(enabled)` (Compose): bật/tắt `view.keepScreenOn` (FLAG_KEEP_SCREEN_ON) và khôi phục
  trạng thái cũ khi rời màn.
- **Live**: bật liên tục trong `CameraLiveScreen` (mọi chế độ MJPEG/WebRTC/HLS/MP4, kể cả khi ẩn chrome).
- **Video** (sự kiện, xem lại, toàn màn hình): bật khi `isPlaying` hoặc đang kéo seekbar → tạm dừng lâu
  vẫn cho phép màn hình tắt như bình thường.

## 4af. Cập nhật 02/11/2026 — thời gian hh:mm:ss + đồng hồ trên live

- Trình phát (mọi nơi): `formatClock` luôn **hh:mm:ss** (trước chỉ mm:ss khi dưới 1 giờ) — áp dụng cho
  thời gian hiện tại/tổng thời lượng trên thanh seekbar.
- Xem lại: giờ đã chọn (dưới timeline), bubble playhead và nhãn ảnh xem trước đổi sang **HH:mm:ss**
  (`fmtMinutesOfDay`).
- Live: thêm **đồng hồ thời gian thực HH:mm:ss** (cập nhật mỗi giây) ở góc trên-phải khung hình
  (cách toolbar 56dp), nền mờ — hiển thị cả khi thanh điều khiển đã ẩn.

## 4ag. Cập nhật 02/11/2026 — thời gian/playhead Xem lại chạy theo video

- `VideoPlayer` có thêm callback `onPosition(positionMs, durationMs)` (báo mỗi 350 ms khi không kéo seekbar).
- `TimelineScreen`: lưu `playbackHourStart` (phút đầu giờ của lần phát); khi đang phát và **không kéo playhead**,
  `minutes = playbackHourStart + pos/60000` → **giờ đã chọn và bubble/playhead chạy theo vị trí thực**.
  Kéo playhead vẫn tạm dừng cập nhật (previewMinutes != null).
- Hết đoạn ghi của giờ hiện tại (pos ≥ duration−1,5 s) → tự phát **giờ kế tiếp** nếu còn dữ liệu
  (guard `autoAdvancedHour`, không vượt thời điểm hiện tại).

## 4ah. Cập nhật 02/11/2026 — kéo timeline không còn nhảy về phút chẵn

- Nguyên nhân: `playAt` cắt `minutes.toInt()` (mất giây) và callback vị trí cập nhật lúc player còn ở
  0 giây (trước khi seek) → giờ hiển thị/playhead bị kéo về đầu giờ.
- Sửa: `playAt` tính **theo giây** (`totalSeconds`), `startPosMs` giữ phần giây; thêm `pendingSeekMs`
  chặn cập nhật vị trí cho tới khi player đã seek tới mốc (pos ≥ mốc − 1 s), sau đó mới chạy theo video.
  Kéo 07:01:05 → nhả tay phát và giữ đúng 07:01:05.

## 4ai. Cập nhật 02/11/2026 — thiết kế lại thời gian Xem lại theo segment thật

Đo trên server (ezviz, giờ 08 ngày 02/11) chứng minh công thức cũ sai:
- Playlist HLS của giờ dài **3495,1 s** (thiếu ~105 s so với 3600 s) và bắt đầu tại segment đầu tiên
  **08:00:06**, không phải 08:00:00.
- Với mốc 08:41:05, offset đúng theo segment là **2378,2 s**, còn "đầu giờ + phút" cho ra 2465 s
  → lệch **87 s** (có gap). Cộng dồn nhiều gap có thể lệch hàng phút.
- Kiểm chứng đồng hồ camera: frame từ file `41.12.mp4` (ghi lúc 08:41:12) có OSD **08:41:10**
  ⇒ OSD camera đúng, lỗi nằm ở app (seek + map thời gian), không phải lệch giờ camera.

Thiết kế mới (`TimelineScreen`):
- Gọi `GET /api/{camera}/recordings?after=<hourStart>&before=<hourStart+3600>`, lọc segment có
  `start_time` nằm trong giờ (khớp cách Frigate chia thư mục giờ), sắp xếp.
- `offsetForEpoch(segs, epoch)` khi seek; `epochForOffset(segs, position)` khi hiển thị
  ⇒ giờ hiển thị/playhead = **thời gian thật của frame đang phát**, xử lý cả playlist lệch đầu giờ và gap.
- Mỗi lần chọn mốc: tạo lại player (`videoRestart`) để **seek chắc chắn được áp dụng** (trước đây seek
  trong player cũ cùng URL đôi khi bị bỏ qua → video đứng ở vị trí cũ, nhãn bị `pendingSeek` giữ nguyên).
- Nhãn giữ ở mốc đích đến khi position tới gần mốc (≤2 s), có **watchdog 6 s**: nếu vẫn lệch >8 s thì
  tạo lại player và mở khoá hiển thị ⇒ không còn "đứng im" vĩnh viễn.
- Hour gửi lên VOD dạng `%02d`; đã kiểm tra cả `8` và `08` đều 200.

## 4aj. Cập nhật 02/11/2026 — sửa "kéo 10:32 nhưng phát lại từ 10:00:00"

- Nguyên nhân: player mới được tạo với `setMediaSource(source)` rồi mới `seekTo()` sau `STATE_READY`;
  với HLS VOD của Frigate (fMP4 + `EXT-X-MAP`), `seekTo` sau READY đôi khi **bị bỏ qua** → phát từ 0
  (đầu giờ). Watchdog 6 s lại mở khoá hiển thị nên nhãn hiển thị đúng vị trí thực = HH:00:00.
- Sửa: dùng API chuẩn `setMediaSource(mediaSource, startPositionMs)` ngay khi nạp media; `seekTo`
  sau READY chỉ còn là đường dự phòng khi cùng player mà mốc đổi (`createdWithPos`).
- Giữ nguyên: map thời gian theo segment thật, tạo lại player mỗi lần chọn mốc, watchdog.

## 4ak. Cập nhật 02/11/2026 — sửa lệch ~2 phút do cắt lẻ giây segment

- Debug trên máy (v1.2.10): `t=11:48:47 off=2704 pos=2706 segs=335 s0=11:00:00` nhưng video ở OSD
  11:45:51 → seek đúng vị trí app yêu cầu, nhưng **offset bị hụt ~170 s**.
- Đo server cùng giờ: API `n=343 sum=3368.4s`, offset đúng cho 11:48:47 = **2874,7 s**.
- Nguyên nhân: app parse `start_time/end_time` rồi `.toLong()` → **mỗi segment mất phần lẻ (tới ~1 s,
  trung bình ~0,5 s)**; 300–340 segment/giờ ⇒ hụt ~170 s. Vì cả seek lẫn hiển thị dùng chung danh sách
  nên nhãn vẫn "khớp" với offset sai, còn video thì lệch thời gian thực.
- Sửa: `recordingSegments` trả `Pair<Double, Double>`; `offsetForEpoch`/`epochForOffset` tính bằng giây
  thực (Double); `startPosMs` quy đổi từ Double. Debug overlay giữ lại ở v1.2.11 để đối chiếu
  (`off` phải ≈ 2874 với mốc 11:48:47), sau đó bỏ.

## 4al. Cập nhật 02/11/2026 — bỏ debug, chốt bản sạch

- Đã xác nhận trên thiết bị: `off` khớp server (≈2874 cho mốc 11:48:47); video đúng mốc, chỉ còn
  lệch **vài giây** do nginx gộp segment/rounding EXTINF — chấp nhận được.
- Bỏ overlay debug, state `lastTargetEpoch`, helper `fmtEpochSeconds`; dọn ảnh/file tạm trên HA
  (`/addon_configs/.../f41.png`, `chk_*.png`, `offchk.png`, `init.mp4`, `seg.m4s`, `join.mp4`).

## 4am. Cập nhật 02/11/2026 — HTTP 500 khi train khuôn mặt từ sự kiện

- Tái hiện: `POST /api/faces/train/Bà nội/classify {"event_id": "1793584310.038385-hfr1k2"}` → 500.
  Traceback: `/opt/frigate/frigate/api/classification.py:216` — `event.data["attributes"][0]["box"]`
  → **IndexError: list index out of range**.
- Nguyên nhân: Frigate 0.18.2 giả định event luôn có `data.attributes[0].box`; thực tế **cả 4 event có
  sub_label hôm nay đều `attributes: []`** (kể cả event Kem 08:51). Ngoài ra `faces/train` **không có**
  file crop nào của các event đó → không thể fallback bằng `training_file`.
- Fix app (`trainFaceFromEvent`): thử `event_id` trước; nếu lỗi thì tải snapshot sạch
  (`/api/events/{id}/snapshot.jpg`) và `POST /api/faces/{name}/register` để Frigate tự detect & cắt mặt.
  Đã test server-side: register từ snapshot trả 200, tạo `faces/Bà nội/Bà nội_<ts>.webp` (32×56 px).
- Lưu ý: train chỉ bổ sung ảnh vào thư viện; **không** đổi `sub_label` của event. Muốn sửa nhãn hiển thị
  thì dùng "Nhãn phụ" trong chi tiết sự kiện (POST /api/events/{id}/sub_label).

## 4an. Cập nhật 02/11/2026 — bật LPR (license plate recognition)

- Global:
  `lpr: enabled: true, device: CPU, model_size: small, detection_threshold: 0.7,
   recognition_threshold: 0.9, min_plate_length: 4, min_area: 1000, debug_save_plates: true`.
- Chỉ bật ở **dahua1** (main stream mới `dahua1_main` 2304×1296, subtype=0, chỉ dùng cho detect/LPR;
  ghi hình vẫn subtype=1 640×360): `lpr: {enabled: true, min_area: 700}`, `detect: 1280×720@5`,
  `motion` bật (threshold 30, contour_area 60, improve_contrast false) + mask timestamp/logo,
  `objects.track: [car, motorcycle]`, snapshots bật.
- **Tắt LPR ở ezviz** (nhìn qua song sắt, biển xa/bị che → OCR không đáng tin, tốn CPU); ezviz giữ
  `track: [person]` như cũ. Các camera còn lại không track xe nên LPR không chạy.
- Model đã tải: `paddleocr-onnx/detection_v5-small.onnx`, `recognition_v4.onnx`, `ppocr_keys_v1.txt`,
  `yolov9_license_plate/yolov9-256-license-plates.onnx`.
- Lỗi đã gặp khi cấu hình: (1) `motion.mask` phải là **dict** `{tên: {coordinates: ...}}` (0.18);
  (2) toạ độ chuẩn hoá **không được dùng 1.00** — code so sánh chuỗi `> "1.0"` nên hiểu nhầm là toạ độ
  pixel và gọi `int("0.70")` → dùng `0.999`.
- Đo sau khi bật: healthy, không lỗi validate/ffmpeg, `dahua1` 5 fps (detect ~4), reconnects 0,
  `frigate.full_system` ~24%, RAM 9,7 GB dùng 7,3 GB.
- Còn lại: `debug_save_plates` đang bật để kiểm tra crop (`/media/frigate/clips/lpr/<camera>/<event>`);
  tắt sau khi xác nhận. Muốn đặt tên biển quen (sub_label) thì thêm `lpr.known_plates`.

## 4ao. Cập nhật 02/11/2026 — Tính năng AI, OCR lại biển số, best.jpg, stats history

- Màn mới **Tính năng AI** (Cài đặt → Tính năng AI): switch global + theo từng camera cho
  `lpr` và `face_recognition`, gọi `PUT /api/config/set`
  (`update_topic: config/cameras/{cam}/{feature}` hoặc `config/{feature}`, `requires_restart: 0`).
  Tắt global sẽ tự tắt ở mọi camera trước (Frigate bắt buộc thứ tự này).
- Chi tiết sự kiện xe (car/motorcycle/truck/bus) có nút **OCR lại biển số** →
  `PUT /api/lpr/reprocess?event_id=…`.
- Ảnh sự kiện: fallback sang `GET /api/{camera}/{label}/best.jpg` khi thiếu/hỏng thumbnail
  (FrigateImage có thêm `fallbackUrl`).
- Trang Hệ thống: biểu đồ nạp sẵn từ `GET /api/stats/history` (thay vì chờ đủ 60 mẫu).
- Lưu ý API: `PUT /api/camera/{cam}/set/lpr` KHÔNG tồn tại (400 unknown feature) — chỉ lpr/face qua
  `config/set` như trên. Global LPR tắt được khi mọi camera đã tắt LPR.

## 4ap. Cập nhật 02/11/2026 — thẻ Biển số trên trang Camera

- Thêm `PlateWatchCard` ngay dưới `FaceWatchCard` ở trang Camera: tiêu đề "Biển số",
  chip "Hôm nay N biển" + biển mới nhất, dải thumbnail sự kiện xe kèm biển số, "Xem tất cả" → màn Biển số.
- Dữ liệu: `repo.plateEvents(after=đầu ngày)` gọi `/api/events?labels=car,motorcycle,truck,bus&has_snapshot=1`,
  lọc `data.recognized_license_plate`; model thêm `FrigateEvent.recognizedPlate`.
- Ảnh dùng `eventSnapshot`, fallback `/{camera}/{label}/best.jpg`.

## 4aq. Cập nhật 02/11/2026 — bật LPR cho dahua2

- Main stream Dahua2 là **2304×1296** (subtype=0) — ảnh chụp xác nhận thấy rõ xe máy + biển số trong phòng.
- go2rtc thêm `dahua2_main` (subtype=0, chỉ dùng detect/LPR); ghi hình giữ subtype=1 640×360.
- dahua2: `detect 1280×720@5`, `motion` bật (threshold 30, contour_area 60, improve_contrast false)
  + mask timestamp/logo (toạ độ dùng 0.999, tránh bug so chuỗi `> "1.0"`), `objects.track: [motorcycle, car]`,
  `lpr: {enabled: true, min_area: 700}`, snapshots bật, `face_recognition: false` (phòng khách, tránh sinh
  sự kiện khuôn mặt ngoài ý muốn).
- Lưu ý runtime: config ghi `detect.enabled: true` nhưng trạng thái runtime vẫn OFF (override cũ) →
  phải gọi `PUT /api/camera/dahua2/set/detect {"value":"ON"}`; sau đó runtime True, detect ~0.4 fps.
- Đo sau khi bật: healthy, không lỗi validate/ffmpeg; `frigate.full_system` ~38 %, RAM dùng 78,7 % (theo dõi).

## 4ar. Cập nhật 02/11/2026 — test LPR cận cảnh + sửa thẻ Biển số

- Test thành công trên **chuông cửa** (di động, đưa sát biển): dedicated LPR đọc đúng
  `15F137811` (từ “15-F1 378.11”), score **0.99**, 2 event `license_plate` lúc 19:14–19:15.
- Nguyên nhân thẻ Biển số hiện “0 biển”: dedicated LPR tạo event label **`license_plate`**, còn
  app chỉ query `labels=car,motorcycle,truck,bus` → sửa thành thêm `license_plate`.
- App: thêm `FrigateEvent.displayLabel` (license_plate → “Biển số”, person → “Người”, xe → tiếng Việt);
  Cài đặt hiển thị **“N biển số”** ở mục Biển số đã nhận diện.
- Server: trả chuông cửa về chế độ thường (giữ `track: [person, car, motorcycle]`), dahua2 bỏ `type: lpr`;
  tắt `debug_save_plates`, xoá `/media/frigate/clips/lpr`. Đo lại: healthy, CPU ~58 %, không lỗi.

## 4as. Cập nhật 02/11/2026 — tự dừng phát khi app xuống nền

- `VideoPlayer` (Xem lại, sự kiện, toàn màn hình) thêm `LifecycleEventObserver`:
  `ON_STOP` (Home/khoá màn hình) → nhớ trạng thái và `player.pause()` (hết âm thanh nền);
  `ON_START` → phát tiếp nếu trước đó đang phát (không tự phát nếu người dùng đã pause).
- Dùng `androidx.lifecycle.compose.LocalLifecycleOwner` (lifecycle-runtime-compose 2.8.6).

## 4at. Cập nhật 2026-11-07 — kiểm tra bản vá bảo mật (Muse) + sửa hồi quy

- Xác minh handover `docs/agent-handover.md`: keystore rời HEAD, signing yêu cầu env, CI main xanh
  (run 42326924511) + log khôi phục keystore, bỏ trust-all (TOFU pin SHA-256), SecureStorage mã hoá
  + migration, SecurityTest pass.
- Sửa hồi quy phát hiện khi review:
  1) `usesCleartextTraffic=false` chặn mọi HTTP → hỏng go2rtc :1984 và HA HTTP; nay cho phép cleartext
     ở Android nhưng vẫn chặn HTTP công khai trong code, validate `haUrl`/`go2rtcUrl`.
  2) `isPrivateHost` thêm Tailscale `100.64/10`, IPv6 ULA `fc00::/7`, `*.ts.net`.
  3) Thiếu keystore thì `assembleRelease/bundleRelease` **fail** (không còn ký debug im lặng).
  4) `allowBackup=false` (tránh lỗi khôi phục EncryptedSharedPreferences).
- Version mặc định nay là `2.0.1` (chính sách ≥ 1.0.0); bản security/key mới: **v2.0.0 → v2.0.1**
  (breaking: đổi signing key, bản ≤ v1.2.17 phải gỡ/cài lại một lần).

## 4au. Chốt dự án 2026-11-07 — purge history, phát hành v2.0.0/v2.0.1

- **Purge keystore cũ**: dùng `git filter-branch` xoá `keystore/frigate-release.jks` khỏi **toàn bộ refs
  và tags**, force-push `main` + tất cả tag. `git rev-list --all --objects` không còn blob keystore;
  `commits?path=keystore/frigate-release.jks` trên GitHub trả **0 commit**.
  Backup mirror trước khi rewrite: `/root/work/backups/frigate-android-mirror-20261107-024127.git`.
- **Phát hành**: `v2.0.0` (run 42330676084) và `v2.0.1` (run 42331967905) — CI success, APK + AAB,
  ký bằng keystore mới từ GitHub Secrets (log: `Đã khôi phục keystore từ secret.`).
  Người dùng đã tải/cài v2.0.1 và test cập nhật OK.
- **Play Console**: chưa từng upload AAB → **không cần xoay upload key**; lần upload đầu tiên sẽ dùng
  keystore mới. (Chỉ xoay khi đã từng upload bằng key cũ.)
- **Tồn dư cần biết**: GitHub có thể vẫn phục vụ commit cũ theo SHA/PR refs trong thời gian cache
  (đã kiểm tra `GET /commits/99cd02a` vẫn 200) — key cũ coi như đã lộ vĩnh viễn, đã ngừng dùng;
  không ảnh hưởng vì chưa phát hành Play.
- **Việc còn lại (user-side, không chặn code)**: bật GitHub Pages cho `docs/privacy.html`; nộp AAB
  lên Play Console + App content; closed test 12 tester/14 ngày nếu dùng tài khoản cá nhân.

## 4av. Cập nhật 09/11/2026 — sửa lỗi “Hostname 192.168.10.2 not verified” (v2.0.2)

- Triệu chứng: app báo `Hostname 192.168.10.2 not verified: certificate: sha256/… DN: CN=*, O=FRIGATE
  DEFAULT CERT subjectAltNames: []` khi mở app.
- Nguyên nhân gốc (Frigate tự sinh lại cert mặc định — cert hiện tại notBefore 09/11/2026 07:38):
  1. `hostnameVerifier` đọc **snapshot** `acceptedCertFingerprints`; trong cùng handshake, trust manager
     vừa TOFU-chấp nhận + pin cert mới nhưng verifier vẫn dùng tập cũ → chặn hostname (cert `CN=*`,
     **không có SAN** nên verifier mặc định luôn fail).
  2. `apiFor()` cache theo `baseUrl|auth|trust` — **không gồm fingerprints** → sau khi pin cert mới,
     Retrofit/OkHttp cũ vẫn được dùng, lỗi lặp lại đến khi restart app.
  3. TOFU cũ chấp nhận **mọi** cert tự ký mới kể cả khi đã có pin cũ (âm thầm đổi pin).
- Sửa:
  - Dùng chung tập pin “live” (CopyOnWriteArraySet) cho trust manager + hostname verifier trong handshake.
  - TOFU chỉ auto-pin khi **chưa có pin nào**; nếu đã pin mà cert khác → từ chối kèm hướng dẫn.
  - `apiFor` key thêm danh sách fingerprints → đổi pin là client/API được tạo lại.
  - Thêm **Cài đặt → Kết nối → “Xoá chứng chỉ đã tin”** + `SecureStorage.clearAcceptedCertFingerprints()`
    để chấp nhận cert mới sau khi Frigate đổi cert.
- Phát hành **v2.0.2**; test: compile + `testReleaseUnitTest` pass.

## 4aw. Cập nhật 09/11/2026 — UX chứng chỉ cho người dùng cuối (v2.0.3)

- **Tự xoay pin khi cert mặc định của Frigate đổi**: lưu kèm `organization (O)` của cert đã pin
  (`SecureStorage.accepted_cert_orgs`); nếu cert mới vẫn `O=FRIGATE DEFAULT CERT` và pin cũ cũng vậy
  (hoặc pin cũ chưa có metadata) → tự thay pin + kết nối tiếp, hiện thông báo nhẹ
  “Frigate đã tạo chứng chỉ HTTPS mới…”. Người dùng không phải làm gì (đúng ca add-on recreate/update).
- **Preflight + hộp thoại 1 chạm khi đăng nhập**: `FrigateNet.inspectCertificate()` dò cert trước khi login;
  nếu là cert tự ký lần đầu → dialog “Máy chủ dùng chứng chỉ tự ký” (CN/O/SHA-256) với nút
  **Tin và kết nối**; nếu cert đổi khác cert mặc định → dialog **Chấp nhận cert mới** (chỉ nên bấm khi vừa
  cập nhật Frigate). Chấp nhận xong app tự đăng nhập lại, không cần mở lại app.
- Giữ nút nâng cao **Cài đặt → Kết nối → Xoá chứng chỉ đã tin** cho trường hợp cert lạ.
- Test: compile + `testReleaseUnitTest` pass; phát hành **v2.0.3**.

## 4ax. Cập nhật 10/12/2026 — token Frigate hết hạn 24 giờ gây “Phiên đăng nhập hết hạn” (v2.0.4)

**Hiện tượng người dùng báo**: sau khoảng một ngày không mở app, vào lại tab Camera thấy dòng đỏ
“Phiên đăng nhập hết hạn — đăng nhập lại.” kèm nút tải lại. Bấm tải lại thì dùng được ngay, không phải
nhập mật khẩu — nên đây là lỗi trải nghiệm chứ không phải mất phiên thật.

**Nguyên nhân** (đối chiếu source Frigate 0.18.4 `frigate/api/auth.py` + log nginx của add-on):
- `auth.session_length` mặc định **86400 s (24 giờ)**, `auth.refresh_time` 1800 s.
- JWT **chỉ được gia hạn khi `jwt_source == "cookie"`** (cookie `frigate_token`). App gửi
  `Authorization: Bearer` nên token không bao giờ được gia hạn → hết hạn cứng sau 24 giờ kể từ lần
  đăng nhập cuối.
- Code cũ: mọi request 401 gọi `handleUnauthorized()` (đăng nhập lại ngầm, chạy **song song**) *và*
  ném `FrigateApiException` lên UI ngay; không chạy lại request. Vì vậy đăng nhập lại thành công
  nhưng màn hình vẫn đỏ cho tới khi người dùng bấm tải lại.
- Bằng chứng: log Frigate `10/12/2026 15:54:41` (đúng lúc ảnh chụp lỗi) — 5 request `GET /api/*`
  trả 401 liên tiếp, `15:54:42 POST /api/login` 200, sau đó 2 request vẫn 401 vì đã gửi bằng token cũ.
  Lần đăng nhập trước là `09/12 09:03` (>24 giờ).

**Sửa** (`data/FrigateRepository.kt`, `data/Network.kt`):
- `call()`: gặp 401 → `reauthenticate()` → nếu có token mới thì **chạy lại đúng lệnh** một lần rồi mới
  trả kết quả; UI không còn nhận lỗi 401 oan.
- `reauthenticate()` dùng `Mutex` single-flight: nhiều request cùng 401 chỉ `POST /api/login` một lần,
  các request còn lại thấy token đã đổi nên chạy lại ngay.
- `LoginOutcome.transient` (lỗi mạng / HTTP 5xx): giữ phiên cũ, không xoá token, không bắt nhập lại mật
  khẩu; UI nhận thông báo “chưa kết nối được để đăng nhập lại”.
- Bỏ callback `onUnauthorized` khỏi `AuthInterceptor` — chỉ còn một chỗ xử lý 401, tránh đăng nhập lại
  chồng chéo.
- Không có mật khẩu đã lưu hoặc sai mật khẩu → vẫn chuyển về màn đăng nhập như cũ.

**Test**: `compileDebugKotlin` pass; `testDebugUnitTest`/`assembleRelease` do GitHub Actions chạy
(sự cố 10/12 làm LXC `.126` quá tải I/O nên không build nặng trên máy local nữa).

**Phát hành**: v2.0.4.

## 4ay. Cập nhật 10/12/2026 — hỗ trợ Android 6/7 + TV box (v2.0.5)

**Bối cảnh**: người dùng muốn cài FriCam lên TV box TX5 (`192.168.10.218`, Android 6.0.1/API 23,
armeabi-v7a, 1,8 GB RAM). Bản v2.0.4 báo `INSTALL_FAILED_OLDER_SDK` vì `minSdk 26`.

**Thay đổi**
- `minSdk 26 → 23`; bật **core library desugaring** (`desugar_jdk_libs 2.0.4`) vì `java.time` chỉ có từ API 26.
- Guard `Notify.ensureChannels` bằng `SDK_INT >= 26` (tạo `NotificationChannel` trên Android 6 sẽ crash).
- Manifest: thêm `LEANBACK_LAUNCHER`, `uses-feature touchscreen/leanback required=false`, banner TV 320×180;
  thêm icon launcher PNG cho API < 26 (trước chỉ có adaptive icon `mipmap-anydpi-v26`).
- Bổ sung **ISRG Root X1** (Let Encrypt) vào trust mặc định trong `FrigateNet` — Android 6/7 thiếu root này
  nên trước đây không mở được server HTTPS công khai (vd `demo.frigate.video` → "Trust anchor ... not found").
  Chỉ ghép thêm root công khai, hostname vẫn kiểm tra bình thường.
- **Fix crash**: chọn HLS/MP4 với server công khai ném `FrigateApiException` ngay trong composition
  (`go2rtcBase`) → app bị FATAL. Nay `streamUrl` được `runCatching`, hiện thông báo
  "HLS/MP4 cần go2rtc trong LAN" thay vì crash.

**Kết quả test trên TX5** (APK debug, server demo)
- Cài + mở app OK; đăng nhập demo OK; tab Camera (2 camera, snapshot, stats) OK.
- Tab Sự kiện: 50 sự kiện + thumbnail; mở sự kiện phát clip H.264 bằng **decoder phần cứng Amlogic** OK.
- Live **MJPEG** OK (~5 fps); **WebRTC** WHEP kết nối nhưng 0 frame trên box/đường mạng này (ghi nhận hạn chế).
- HLS/MP4: chỉ dùng trong LAN (:1984); giờ báo lỗi rõ ràng, không crash.
- D-pad: focus nav/danh sách/nút hoạt động; nhập liệu dùng bàn phím ảo của TV (không tiện bằng điện thoại).
- UI vẫn là giao diện điện thoại; timeline kéo seek bằng remote chưa tối ưu.

**Phát hành**: v2.0.5.

## 4az. Cập nhật 10/12/2026 — sửa login TLS 1.3, crash accessibility, âm thanh live (v2.0.6)

**Người dùng báo trên TV box (release v2.0.5, Android 6.0.1)**
1. Nhập đúng tài khoản vẫn báo “Không kết nối được https://192.168.10.2:8971”.
2. App crash sau ~30 giây, thường lúc đang nhập tài khoản.

### 4az.1 Login: Frigate chỉ bật TLS 1.3, Android 6 không có TLS 1.3
- `docker exec ... cat /usr/local/nginx/conf/listen.conf` cho thấy `ssl_protocols TLSv1.3;`
  (Mozilla “modern”). `openssl s_client -tls1_2` bị alert protocol version; chỉ `-tls1_3` thành công.
- Android 6.0.1 (API 23) **không hỗ trợ TLS 1.3** → mọi handshake tới 8971 đều “Handshake failed”,
  bất kể tài khoản và checkbox tin cert.
- **Sửa**: thêm `org.conscrypt:conscrypt-android:2.5.2`, chèn provider khi `SDK_INT < 29`
  (`FrigateApp.onCreate`). Sau đó handshake thành công (lỗi chuyển từ “Handshake failed” sang
  “Trust anchor … not found”).
- **UX**: nếu login lỗi chứng chỉ mà chưa bật tin cert, app hiện dialog
  **“Chứng chỉ HTTPS chưa được tin”** → “Tin và kết nối” (bật trust + đăng nhập lại, TOFU ghim fingerprint).
- Đã xác minh trên box: bật tin cert + tài khoản trống → Frigate trả `401` (đúng), người dùng đã đăng nhập OK.

### 4az.2 Crash ~30 s khi nhập liệu: Compose + accessibility trên Android 6/7
- Log: `java.lang.IllegalStateException: Already in the pool!` tại
  `AccessibilityEvent.recycle` ← `AccessibilityManager.sendAccessibilityEvent`
  ← `AndroidComposeViewAccessibilityDelegateCompat.sendSemanticsPropertyChangeEvents`.
- Nguyên nhân: Compose 1.7 gửi `TYPE_VIEW_TEXT_CHANGED`; trên Android 6/7, `AccessibilityManager`
  recycle event, Compose dùng lại cùng instance cho event thứ hai → recycle lần 2. Chỉ xảy ra khi
  **có accessibility service đang bật** (box đang bật Trợ năng của MQTV).
- **Sửa**: trên `SDK_INT < 26`, bọc `ComposeView` trong `FrameLayout` override
  `requestSendAccessibilityEvent` trả `true` (chặn event a11y của app, không crash). Đánh đổi:
  TalkBack không dùng được trong FriCam trên Android 6/7 — chấp nhận với app xem camera.
- Đã test: gõ liên tục 20 lần + chờ 40 s, không còn crash.

### 4az.3 Âm thanh live (điện thoại)
- MJPEG không có audio (đúng thiết kế). WebRTC dùng go2rtc; camera Dahua/EZVIZ chỉ có AAC/PCMA.
- Kiểm chứng bằng WebRTC client thật (aiortc) tới `go2rtc :1984`:
  `dahua1`/`ezviz`/`p4_panel` đều trả `m=audio … a=inactive` → 0 frame audio.
  Thêm nguồn `ffmpeg:dahua1#audio=opus` → nhận **421 frame audio Opus 48 kHz** + video.
- **Sửa phía app**: thêm `MODIFY_AUDIO_SETTINGS`, bật loa ngoài khi xem (WebRTC mặc định
  MODE_IN_COMMUNICATION), chip “Nguồn không có âm thanh (WebRTC cần Opus)” khi audio inactive.
- **Sửa phía server** (khuyến nghị, xem README mục 7b): thêm nguồn `ffmpeg:<stream>#audio=opus`
  vào `go2rtc.streams`, giữ nguồn gốc cho HLS/MP4 (AAC).

### 4az.4 TV UX + fallback
- Ẩn HLS/MP4 khỏi dropdown khi server công khai (không có go2rtc LAN) thay vì báo lỗi.
- AUTO: nếu WebRTC không có khung đầu sau 10 s → tự chuyển MJPEG (box Android 6/mạng chặn UDP).
- Đã test cài/mở app, đăng nhập demo, xem MJPEG, phát clip trên TX5.

**Phát hành**: v2.0.6.

## 4ba. Cập nhật 10/12/2026 — OOM/ANR trên TV box do /api/events/summary (v2.0.7)

**Hiện tượng**: release v2.0.6 mở app bị đen/ANR ~13 s; đôi lúc crash
`java.lang.OutOfMemoryError` trong `kotlinx.serialization` (log của bản debug, PID 7202).

**Nguyên nhân**
- `CamerasScreen` vòng lặp 8 giây gọi `repo.eventsToday()`; hàm này gọi
  `GET /api/events/summary` và parse toàn bộ thành `JsonElement`.
- Endpoint `/api/events/summary` thực tế trả **danh sách sự kiện đầy đủ** (kèm `data.path_data`,
  `snapshot_*`…), với demo đã ~10,7 MB; Frigate thật còn lớn hơn. Code lại tìm `day`/`count`
  (không tồn tại) nên kết quả luôn rỗng — tải nặng vô ích.
- Parse 10 MB trên box 1,8 GB + lặp mỗi 8 giây → OOM/ANR.

**Sửa**
- `eventsToday()` dùng `GET /api/events?after=<đầu ngày>&limit=500&include_thumbnails=0`,
  đếm theo `camera`, cache 60 giây.
- Vòng lặp Camera: stats 8 giây; sự kiện hôm nay + khuôn mặt + biển số chỉ làm mới mỗi 64 giây.
- Thêm `android:largeHeap="true"`.

**Phát hành**: v2.0.7.

## 4bb. Cập nhật 10/12/2026 — Timeline dùng được bằng remote trên TV (v2.0.8)

- Trên TV, khung video 16:9 full-width chiếm hết 1080p nên timeline bị đẩy khỏi màn hình.
  Sửa: TV dùng `weight(1f)` cho video, timeline + preview luôn hiện; điện thoại giữ 16:9.
- Timeline nhận phím: **◀ ▶** tua ±5 phút (hiện ảnh xem trước), **OK** phát tại mốc đó.
  Có viền focus để biết timeline đang được chọn.
- Thêm viền focus cho nút trên thanh live (back, sự kiện, cast, PiP, fullscreen, cài đặt)
  để remote thấy đang chọn nút nào.
- Đổi hướng dẫn trên TV thành “Dùng ◀ ▶ chọn thời điểm · OK để phát”.

**Phát hành**: v2.0.8.

## 4bc. Cập nhật 10/12/2026 — nút tiếng trên live, mặc định MJPEG, fallback theo độ trễ (v2.0.9)

- Thêm **nút loa** trên thanh live (cạnh PiP) để bật/tắt tiếng ngay, không cần mở Cài đặt.
  Mặc định **bật tiếng** (`muted = false`). Ở MJPEG, nhấn nút loa sẽ chuyển sang WebRTC
  (luồng có tiếng, độ trễ thấp tiếp theo) và hiện chip “MJPEG không có âm thanh”.
- `VideoPlayer` nhận `muted` từ màn live (trước đây nút tắt tiếng không điều khiển MP4/HLS),
  thêm callback `onFirstFrame`/`onPlayerError` để phát hiện luồng chết.
- **Mặc định live = MJPEG** (độ trễ thấp nhất). Nếu MJPEG lỗi/không có khung sau 6 s →
  WebRTC; WebRTC không có khung sau 10 s → MP4; MP4 lỗi/không phát sau 10 s → HLS;
  HLS lỗi thì quay lại MJPEG (ảnh tĩnh). Chọn tay trong dropdown “Luồng” thì tắt tự chuyển.
- Đã test: mở camera mặc định MJPEG, chip cảnh báo không tiếng, nút loa chuyển WebRTC,
  fallback MJPEG→WebRTC khi MJPEG lỗi.

**Phát hành**: v2.0.9.

## 4bd. Cập nhật 11/12/2026 — bật Opus cho go2rtc + giảm độ trễ MJPEG (v2.1.0)

### 4bd.1 Âm thanh: đã cấu hình Opus trên Frigate của người dùng (được phép)
- Thêm nguồn `ffmpeg:<stream>#audio=opus` cho `dahua1`, `dahua2`, `ezviz`, `yoosee`;
  giữ nguyên nguồn gốc (AAC) cho HLS/MP4. Sao lưu: `/config/config.yaml.bak-20261211-opus`.
- Đã restart add-on Frigate; kiểm chứng bằng client WHEP thật:
  `dahua1` 421 frame audio, `ezviz` 421, `dahua2` 425, `yoosee` 62 (8 kHz) — không còn `a=inactive`.
- HLS vẫn AAC (`mp4a.40.2`); CPU Frigate ~50% (trước ~45%); ffmpeg opus chỉ chạy khi có consumer WebRTC.
- `p4_panel` vẫn không có audio (nguồn Darboard chỉ đẩy video) — không phải lỗi app.
- Lưu ý: MJPEG vẫn không có tiếng. Muốn nghe phải ở WebRTC (nút loa trên thanh live).

### 4bd.2 Độ trễ MJPEG: bỏ backlog trong `MjpegSource`
- Trước: đọc socket, quét từng byte, ghi từng byte vào `ByteArrayOutputStream`, **giải mã mọi khung**,
  rồi `conflate()` ở tầng Bitmap → khung cũ vẫn bị giải mã; TV box không theo kịp 8 fps → backlog,
  đo được ~9 s trên TX5 (đồng hồ app 21:31:01 vs timestamp camera 21:30:52).
- Sau: tách JPEG trên buffer lớn (không ghi từng byte), phát `ByteArray` qua `conflate()` **trước khi**
  giải mã; chỉ giải mã khung mới nhất trên `Dispatchers.Default`, dùng `RGB_565`.
- Kỳ vọng: độ trễ TV về mức phía Frigate (~1–2 s). Cần đo lại trên TV/điện thoại.

**Phát hành**: v2.1.0.

## 5. Bàn giao v1.1.3 (31/10/2026) — mốc lịch sử (bản ổn định hiện tại: **v2.1.0**, xem mục 4bd)

### 5.1 Trạng thái
- Mốc v1.1.3 (APK + AAB), CI xanh, build local xanh. Bản ổn định hiện tại: **v2.0.1**.
- Toolchain: AGP 8.10.1 · Gradle 8.11.1 · Kotlin 2.2.10 · Media3 1.11.1 ·
  NextLib FFmpeg 1.11.1-0.17.0 · compileSdk/targetSdk 36 (Android 16).
- Kích thước: APK ~51,7 MB · AAB ~33,8 MB (FFmpeg làm APK tăng; AAB chia ABI khi phát hành).
- 18+ màn hình Compose, ~11.000 dòng Kotlin, unit test hợp đồng JSON.
- Dùng ~45/181 endpoint Frigate 0.18.2 (đã đối chiếu OpenAPI).

### 5.2 Chức năng đã hoàn thiện
| Nhóm | Nội dung |
|---|---|
| Camera | Lưới + LIVE/REC/fps/sự kiện hôm nay; live WebRTC-first (MJPEG first paint), MP4/HLS, fullscreen landscape, PiP, fit/crop, mute, overlay stats; header cố định + chip thông báo + sáng/tối |
| Sự kiện | Lưới/lọc (camera, nhãn, vùng, thời gian, có clip), tìm text, sự kiện tương tự, chi tiết + giữ/xoá/tải, sửa nhãn phụ/biển số/thuộc tính, false positive, thêm ảnh vào thư viện khuôn mặt |
| Xem lại | Timeline 24h kiểu Frigate, phát tại thời điểm hiện tại, chặn tua vượt giờ, ảnh xem trước khi kéo playhead, Tải (export job 2 bước) + Tải nhanh (clip.mp4) |
| Khuôn mặt | Thư viện (tạo/đăng ký/xoá/đổi tên), chi tiết xem toàn bộ ảnh, sự kiện khuôn mặt (đã biết/chưa rõ), train từ sự kiện (event_id hoặc cắt box +20% rồi register) |
| Cảnh báo | Review alert/detection, lọc chưa xem/đã xem, phát clip, đánh dấu đã xem |
| Hệ thống | Hero CPU/RAM/fps (đọc `cpu_usages.frigate.full_system`), biểu đồ detector 60 điểm, dung lượng (14dp, màu ngưỡng), lưu trữ camera + bandwidth, cảnh báo (ack/mute), clip đã xuất (tải/xoá) |
| Quản trị | Cấu hình camera 10 tính năng + profile, người dùng (tạo/role/password/xoá), LPR, nhật ký, dung lượng |
| Thông báo | Foreground service, lọc camera/nhãn, ảnh phát hiện trong thông báo, icon logo mới, chạm mở live + panel sự kiện |
| Truyền màn hình | Google Cast LAN + qua HA: `media_player.play_media` (HLS/MP4) → `webostv.command` (LG) → `androidtv.adb_command` (Android TV); cấu hình HA URL + token, nút kiểm tra kết nối |
| Trình phát | 1 hàng sát đáy (play · tua ±5s · seekbar · mute · toàn màn hình), tự ẩn 4s; FFmpeg software decoder + tự phục hồi lỗi codec/IO; timeline reserve 64dp cho ảnh xem trước (không đẩy layout) |
| Khác | Sáng/tối (lưu lựa chọn), demo mode (demo.frigate.video), privacy trong app, crash log có version/device |

### 5.3 Quy trình phát hành
1. Commit + tag `vX.Y.Z` trên `main` → GitHub Actions build **APK + AAB**, chạy unit test, tạo Release.
2. Tải APK ở Releases; AAB dùng để nộp Google Play.
3. APK ký bằng `keystore/frigate-release.jks` cố định → cập nhật đè được.

### 5.4 Hạn chế đã biết
- Frigate API không có endpoint cast/DLNA/PTZ → truyền màn hình qua HA; PTZ không hỗ trợ.
- Cast cần thiết bị đích tải được HLS của go2rtc (cùng LAN, port 1984 mở, không auth).
- LG webOS phụ thuộc dịch vụ `webostv.command` của HA; nếu model không nhận `media.viewer.open`
  sẽ fallback mở trình duyệt TV.
- APK lớn hơn do FFmpeg; nếu cần bản nhẹ có thể build flavor bỏ nextlib (mất khả năng H.265).

### 5.5 Việc còn lại (ngoài phạm vi code)
1. Bật GitHub Pages (Settings → Pages → main /docs) để có URL privacy cho Play.
2. Tạo app trên Play Console (25 USD một lần), upload AAB, khai App content
   (Sign-in: “bấm Dùng bản demo”), Ads = Không, Data safety, content rating.
3. Closed test 12 tester / 14 ngày (tài khoản cá nhân) → apply production.
4. Tuỳ chọn: i18n EN toàn bộ UI, widget/Quick tile, tìm chuyển động, timeline API.

### 5.6 Ghi chú kỹ thuật quan trọng
- Frigate API **không có** endpoint cast/DLNA; truyền màn hình đi qua HA.
- Tên feature camera đúng: `recordings` (không phải `record`).
- CPU/RAM hệ thống: `cpu_usages["frigate.full_system"]` (chuỗi %), không phải `service.cpu_usage`.
- Icon app là adaptive icon → không dùng `painterResource(R.mipmap.ic_launcher)`; logo header vẽ bằng Canvas.
- `targetSdk 36` bắt buộc cho Google Play từ 31/08/2026; WebRTC AAR đã đạt 16 KB page size.
