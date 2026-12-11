# Bàn giao cho agent — Âm thanh live & độ trễ live (FriCam)

- Ngày: 11/12/2026
- Trạng thái: **đã thực hiện giai đoạn A (go2rtc Opus) và B (code giảm độ trễ v2.1.0).**
  Đang chờ đo lại trên TV (ADB box offline sau khi máy chủ restart) và trên điện thoại.

### 0. Việc đã làm ngày 11/12/2026 (sau khi người dùng cho phép)

**A. Âm thanh — ĐÃ sửa trên Frigate**
- Thêm nguồn `ffmpeg:<stream>#audio=opus` cho `dahua1`, `dahua2`, `ezviz`, `yoosee` trong
  `/config/config.yaml` (giữ nguồn gốc AAC cho HLS/MP4). Sao lưu: `/config/config.yaml.bak-20261211-opus`.
- Restart add-on Frigate. Kiểm chứng bằng WHEP thật: `dahua1` 421 frame audio, `ezviz` 421,
  `dahua2` 425, `yoosee` 62 (8 kHz); không còn `a=inactive`. HLS vẫn `mp4a.40.2` (AAC).
  CPU Frigate ~50% (trước ~45%); ffmpeg Opus chỉ chạy khi có consumer WebRTC.
- `p4_panel` vẫn không có audio (nguồn Darboard chỉ có video).

**B. Độ trễ — ĐÃ sửa code (v2.1.0)**
- `MjpegSource`: tách JPEG trên buffer lớn (không ghi từng byte), phát `ByteArray` qua `conflate()`
  **trước khi giải mã**, chỉ giải mã khung mới nhất trên `Dispatchers.Default`, dùng `RGB_565`.
- Đã build xanh, CI xanh, phát hành v2.1.0 và cài lên TV (versionName 2.1.0).
- **Chưa đo lại được** vì ADB TV `offline` sau khi máy chủ restart. Cần: đánh thức TV / bật lại
  ADB debugging, rồi chụp màn hình so đồng hồ app với timestamp camera.
- Phát hiện thêm khi test: sheet cài đặt camera trên TV **không cuộn được** nên mục “Tắt tiếng”
  (cuối sheet) bị cắt — nên thêm `verticalScroll` vào Column của sheet ở bản sau. Chip
  “MJPEG không có âm thanh” nằm góc dưới-trái che timestamp camera → có thể dời lên góc trên-trái.

**Chưa làm**: đo trên điện thoại; quyết định mặc định MJPEG vs WebRTC sau khi có số đo.
- Bản đang chạy trên TV: `com.minhquanghp86.frigatenvr` **v2.0.9** (release, tag `v2.0.9`, HEAD `91dcdba`).
- Repo: `/root/work/frigate-android` trên LXC `192.168.10.126` (remote `minhquanghp86/frigate-nvr-android`).
  Bản làm việc tương đương: `/root/tvbuild/frigate-android` (cùng commit `91dcdba`, có thêm `tools/live_probe/`).

---

## 1. Yêu cầu của người dùng

1. **Điện thoại: không có âm thanh khi phát live** (dù đã tắt “Tắt tiếng”). TV chưa kiểm tra được.
2. **Độ trễ live rất cao** — trước đây mở camera gần như phát ngay; giờ trễ rõ rệt.
3. Ràng buộc chung của người dùng: ưu tiên **luồng có độ trễ thấp nhất** trước; MJPEG là mặc định;
   nếu không phát được thì chuyển luồng khác. Không build nặng trên LXC (dùng GitHub Actions).

---

## 2. Kết luận điều tra (có bằng chứng)

### 2.1 Âm thanh — nguyên nhân gốc nằm ở **go2rtc của Frigate không có nguồn Opus**

Bằng chứng:

- Cấu hình go2rtc **thực tế đang chạy** (`/dev/shm/go2rtc.yaml` trong container Frigate, sinh từ `/config/config.yaml`):
  - `dahua1`: RTSP, audio **AAC 16 kHz** (không Opus).
  - `ezviz`: `ffmpeg:ezviz#audio=aac` (không Opus).
  - `yoosee`, `dahua2`: chỉ RTSP (AAC/PCMA).
  - `p4_panel`: cấu hình có `#audio=aac#audio=opus`, nhưng producer runtime chỉ có **H264** (không có audio).
- WHEP (WebRTC) của go2rtc chỉ đưa **Opus** ra trình duyệt/app. Kiểm chứng bằng client WebRTC thật
  (`tools/live_probe/webrtc_audio_probe.py`):
  - `dahua1`, `ezviz`, `yoosee`, `dahua2`, `p4_panel` → answer có `m=audio … a=inactive` → **0 frame audio**.
  - Thêm nguồn `ffmpeg:dahua1#audio=opus` (stream tạm `fricam_test2`, đã xoá sau khi test) → **421 frame audio Opus 48 kHz** + video.
- Trên app, mọi chế độ **MJPEG không có âm thanh** (đúng thiết kế, không phải bug). Mặc định hiện là MJPEG
  nên người dùng nghe không ra tiếng là **đúng theo thiết kế hiện tại**; chỉ khi bấm loa mới sang WebRTC, và WebRTC
  không có Opus từ go2rtc nên vẫn im lặng (app hiện chip “Nguồn không có âm thanh”).
- Chưa xác định được nguyên nhân riêng trên điện thoại (không có log điện thoại). Các điểm cần loại trừ ở mục 4.

**Kết luận:** nguyên nhân chính là **nguồn Opus thiếu trên go2rtc** + **mặc định MJPEG (không tiếng)**.
Sửa phía app không đủ nếu không có Opus.

### 2.2 Độ trễ — có 2 nguyên nhân chồng nhau, đo được

Phương pháp: camera **ezviz** đốt giờ lên hình (`12-11-2026 07:14:00`). So giờ đốt với giờ nhận khung.

| Đường | Đo ở đâu | Kết quả | Ghi chú |
|---|---|---|---|
| MJPEG Frigate `/api/ezviz?fps=8&height=480` | Trong container Frigate (127.0.0.1:5000) | Khung cuối sau 6 s: giờ đốt 07:16:43, nhận 07:16:45.0 → **≈ 1–2 s** | 46 khung/6 s ≈ 7,7 fps, không dồn ứ phía Frigate |
| WebRTC go2rtc `/api/webrtc?src=ezviz` | Client aiortc trên LXC `.127` | Khung cuối: giờ đốt 07:16:01, nhận 07:16:05 → **≈ 3–4 s** | Client Python, không phải libwebrtc Android; cần đo trên máy thật |
| **MJPEG trên TV TX5 (v2.0.7)** | Ảnh chụp TV: đồng hồ app **21:31:01**, khung camera đốt **21:30:52** | **≈ 9 s** tổng cộng | Chênh ~7 s so với phía Frigate → **khâu xử lý trong app trên TV** |

Suy luận:

- **Phía Frigate không phải thủ phạm chính** (1–2 s). Phần lớn độ trễ nằm trong app trên TV.
- **Nguyên nhân 2a (quan trọng nhất, mức độ giả thuyết mạnh):** `MjpegSource.parseFrames`
  (`data/MjpegSource.kt`) đọc socket trên luồng OkHttp, quét **từng byte** trong Kotlin, gom khung bằng
  `ByteArrayOutputStream` (đồng bộ, ghi từng byte), rồi `BitmapFactory.decodeByteArray` **giải mã toàn bộ
  853×480 cho mọi khung**. Trên Amlogic gxl (CPU ~A53 32-bit) khâu này có thể chậm hơn 8 fps.
  Khi đó dữ liệu tồn trong bộ đệm TCP và độ trễ **tích luỹ**. `conflate()` chỉ bỏ khung ở tầng Flow,
  **sau khi đã giải mã**, nên không chặn được backlog ở socket. → Cần kiểm chứng (mục 5, bước B2).
- **Nguyên nhân 2b (đã thay đổi hành vi):** trước v2.0.9, chế độ AUTO hiện MJPEG rồi **chuyển sang WebRTC**
  khi có khung (`BAN-GIAO.md` mục 4 / dòng ~144). Từ v2.0.9 mặc định là MJPEG và **không chuyển sang WebRTC**
  nếu MJPEG vẫn chạy (`CamerasScreen.kt` ~743–765). Vì vậy người dùng đang ở đường MJPEG chậm trên TV.
- **Điểm cần lưu ý:** tài liệu cũ coi WebRTC là “độ trễ thấp nhất”. **Phép đo phía Frigate cho thấy điều đó chưa được
  chứng minh**: WebRTC go2rtc (client Python) trễ hơn MJPEG (1–2 s so với 3–4 s). Quyết định mặc định phải dựa trên
  **đo trên điện thoại và TV**, không dựa trên giả định.

### 2.3 Các thứ đã loại trừ / chưa kiểm

- Đã loại trừ: Frigate không dồn khung (đếm được 7,7 fps đều); token/401 không liên quan độ trễ.
- Chưa kiểm: trên điện thoại (không có số đo); libwebrtc jitter buffer trên Android; độ trễ WebRTC trên TV
  (TX5 từng nhận 0 khung WebRTC ở v2.0.5 — cần đo lại ở v2.0.9).

---

## 3. Trạng thái hệ thống hiện tại (để agent không phá)

- **Frigate add-on** `app_ccab4aaf_frigate-fa` (0.18.4) trên HA `192.168.10.2` (VM). Truy cập: từ LXC `.126`
  `ssh root@192.168.10.2` rồi `docker exec app_ccab4aaf_frigate-fa …`. Từ `.127` (container của opencode) **không** có key tới `.2`.
- `/config/config.yaml` trong container: khối `go2rtc.streams` (**chứa RTSP có mật khẩu camera — không in ra chat/commit**).
  Có sẵn bản sao lưu dạng `config.yaml.bak-YYYYMMDD…` trong `/config/` — nên tạo bản mới trước khi sửa.
- go2rtc chạy dưới s6 (`/usr/local/go2rtc/bin/go2rtc -config=/config/go2rtc_homekit.yml -config=/dev/shm/go2rtc.yaml`).
  Frigate tự sinh `/dev/shm/go2rtc.yaml` từ config.yaml.
- **TV box**: `192.168.10.218:5555` (TX5, Android 6.0.1, RAM 1,8 GB). Đăng nhập tài khoản `Minhquang` (role viewer).
  Mật khẩu chỉ nằm trong app (EncryptedSharedPreferences) — **không ghi vào tài liệu/chat**.
- Trên TV hiện có màn Sheet cài đặt camera `p4_panel` đang mở (do phép thử của tôi) — đóng trước khi test.
- Chỉ còn **một** app FriCam trên TV (bản release v2.0.9). Bản debug đã gỡ.
- Không có log từ điện thoại người dùng.

---

## 4. Kế hoạch sửa (đề xuất, theo thứ tự)

### Giai đoạn A — Âm thanh (cần người dùng đồng ý trước khi chạm Frigate)

- **A1. Thêm Opus cho camera cần tiếng** (cấu hình, không đổi code):
  ```yaml
  go2rtc:
    streams:
      dahua1:
        - rtsp://<user>:<pass>@192.168.10.105:554/cam/realmonitor?channel=1&subtype=1
        - ffmpeg:dahua1#audio=opus
  ```
  Làm cho các camera người dùng cần (`dahua1`, `dahua2`, `ezviz`, `yoosee`). Giữ nguồn gốc (AAC) cho HLS/MP4.
  - Rủi ro: thêm một tiến trình ffmpeg mỗi camera (CPU Frigate vốn đã cao ~45% theo ghi chú cũ). Đo CPU trước/sau.
  - Kiểm thử: `tools/live_probe/webrtc_audio_probe.py` → phải thấy audio **không** còn `inactive` và có frame audio.
  - Hoàn tác: khôi phục bản `config.yaml.bak-…`, restart add-on.
- **A2. Kiểm tra `p4_panel`:** nguồn `ffmpeg:http://172.30.32.1:18080/cam/live/…#audio=aac#audio=opus` (Darboard server)
  hiện không sinh audio. Xem server Darboard có đẩy audio không (không phải lỗi Frigate).
- **A3. App (tuỳ chọn, nhỏ):** khi nguồn không có audio, nút loa không nên “chuyển WebRTC rồi im” mà hiện
  thông báo rõ ngay (đã có chip; có thể thêm toast khi bấm loa ở MJPEG mà camera không có Opus — cần biết trước
  bằng `/api/go2rtc/...` hoặc kết quả WHEP).
- **A4. Điện thoại:** chưa có log thiết bị. Khi cần, thêm log tạm (tag riêng) quanh `WebRtcLiveView` để xác nhận
  `audioActive`, kết quả answer SDP và trạng thái `isSpeakerphoneOn`; kiểm tra âm lượng media và `MODE_IN_COMMUNICATION`.
  Không cần `RECORD_AUDIO` vì không có track gửi đi (recvonly) — cần xác nhận không bị libwebrtc khởi tạo mic.

### Giai đoạn B — Độ trễ

- **B1. Đo chuẩn trên thiết bị (bắt buộc trước khi đổi mặc định):** dùng cùng camera ezviz, 5 mẫu mỗi chế độ
  (MJPEG, WebRTC, MP4) trên **điện thoại** và **TV**: chụp màn hình/ảnh có cả đồng hồ app và khung camera đốt giờ,
  tính `độ trễ = giờ app − giờ đốt`. (Đồng hồ app: `clockText` trong `CamerasScreen`, 1 s.)
- **B2. Kiểm chứng giả thuyết backlog trong `MjpegSource` (TV):** ghi log tạm thời 3 mốc mỗi khung
  (thời điểm đọc xong từ socket, thời điểm giải mã xong, thời điểm emit) và số byte chưa đọc (`InputStream.available()`).
  Nếu thời gian giải mã > 125 ms/khung (8 fps) hoặc backlog tăng → xác nhận.
- **B3. Sửa `MjpegSource` (nếu B2 xác nhận):** 
  1. Đọc socket liên tục, **không giải mã mọi khung**: chỉ giữ khung mới nhất (drop khung cũ trước khi decode).
  2. Tìm ranh giới `FF D8`/`FF D9` bằng quét khối (buffer lớn), không ghi từng byte vào `ByteArrayOutputStream`.
  3. Giải mã với `BitmapFactory.Options` (`inSampleSize=2` hoặc `inPreferredConfig=RGB_565`) khi màn hình không cần
     độ phân giải đầy đủ (TV 1080p, lưới nhỏ); tái sử dụng bitmap (`inBitmap`) nếu được (Android ≥ 4.4 hỗ trợ kích thước phù hợp).
  4. Giảm mặc định khi chạy trên TV: fps 5, height 360 (cùng các tuỳ chọn người dùng có thể đổi).
- **B4. Chính sách mặc định:** sau B1, áp dụng đúng yêu cầu người dùng “luồng độ trễ thấp nhất trước”:
  nếu đo được **WebRTC thấp hơn MJPEG** trên thiết bị → đặt WebRTC làm mặc định (MJPEG làm fallback);
  nếu MJPEG thấp hơn → giữ MJPEG. **Quyết định cuối thuộc về người dùng** sau khi xem số đo.
- **B5. Không đổi:** logic fallback 6 s/10 s (MJPEG→WebRTC→MP4→HLS) giữ nguyên, chỉ điều chỉnh thứ tự nếu B4 đổi mặc định.

### Giai đoạn C — Kiểm thử & phát hành

- Unit: giữ `testDebugUnitTest` xanh. Thêm test cho parser MJPEG (khung cắt đôi, khung hỏng, nhiều khung trong một chunk).
- Thiết bị: điện thoại (nếu có) + TX5 `.218`; mỗi bản: đăng nhập, live MJPEG/WebRTC, nút loa, timeline, sự kiện, không crash.
- Phát hành: bump version, README + `docs/BAN-GIAO.md`, commit, push, tag `vX.Y.Z` (quy trình trong `AGENTS.md`).
- Test trên CI (GitHub Actions) — không build Gradle nặng trên LXC.

---

## 5. Lệnh kiểm chứng nhanh (copy được)

```bash
# 1) Kiểm tra Opus của một stream qua WHEP (từ máy có venv aiortc)
/root/tvbuild/venv/bin/python tools/live_probe/webrtc_audio_probe.py

# 2) Độ trễ khung WebRTC (lưu /tmp/webrtc_<stream>.png; đọc timestamp đốt trên hình)
/root/tvbuild/venv/bin/python tools/live_probe/webrtc_frame.py ezviz

# 3) Độ trễ khung MJPEG ngay trong Frigate (copy script vào container rồi chạy)
#    (từ .126: ssh root@192.168.10.2 "docker cp … && docker exec … python3 /tmp/mjpeg_frame_age.py")

# 4) Trạng thái go2rtc sau khi sửa
ssh root@192.168.10.2 "docker exec app_ccab4aaf_frigate-fa wget -qO- http://127.0.0.1:1984/api/streams"

# 5) TV: nhật ký âm thanh/độ trễ khi test (không có log nhạy cảm trong các tag này)
adb -s 192.168.10.218:5555 logcat -d | grep -E "okhttp|webrtc|FATAL"
```

---

## 6. Việc người dùng cần làm / quyết định

1. Cho phép sửa `go2rtc.streams` trên Frigate (thêm `#audio=opus`) và restart add-on — **gián đoạn ~30–60 s**.
   Cho biết camera nào cần tiếng (đề xuất: `dahua1`, `ezviz`, `dahua2`, `yoosee`).
2. Test trên **điện thoại** và **TV** theo mẫu B1 (5 lần mỗi chế độ), gửi số đo hoặc ảnh có cả đồng hồ và khung camera.
3. Quyết định mặc định live sau khi có số đo (B4).

---

## 7. Lịch sử liên quan (commit/tag)

- `91dcdba` v2.0.9 — nút tiếng trên live, MJPEG mặc định, fallback theo độ trễ.
- `7ace3cd` v2.0.8 — timeline remote TV, video co giãn trên TV.
- `f7f475a` v2.0.7 — bỏ `/api/events/summary` 10 MB mỗi 8 s (OOM/ANR TV), `largeHeap`.
- `99154a1` v2.0.6 — TV UX (lưới 3/4 cột, font, viền focus).
- `07c9265` — TLS 1.3 (Conscrypt), chặn crash accessibility Android 6, dialog tin cert.
- `de688f7` v2.0.5 — hỗ trợ Android 6/7 (minSdk 23, desugaring, leanback).
- Tài liệu liên quan trong repo: `docs/BAN-GIAO.md` mục 4ay–4bc; `README.md` mục 7b (âm thanh live).

Ghi chú: tài liệu cũ nói WebRTC là “độ trễ thấp nhất” — chưa được chứng minh trong môi trường này (xem 2.2).
