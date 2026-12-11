# Công cụ đo live (Frigate go2rtc / MJPEG)

Chạy từ một máy có Python 3 + `aiortc aiohttp pillow` (venv), ví dụ `/root/tvbuild/venv`.
Các script dùng địa chỉ cố định `192.168.10.2` (HA/Frigate): sửa nếu đổi IP.

| Script | Việc làm | Ghi chú |
|---|---|---|
| `webrtc_audio_probe.py` | Kết nối WHEP tới go2rtc `:1984` cho `dahua1`, `ezviz`, `p4_panel`; in hướng audio trong SDP và số frame audio/video nhận được | Kết quả `audio inactive` = nguồn không có Opus |
| `webrtc_frame.py <stream>` | Nhận video WebRTC ~8 s, lưu khung cuối `/tmp/webrtc_<stream>.png` và in giờ nhận | Dùng để đọc timestamp đốt trên hình camera → tính độ trễ |
| `mjpeg_frame_age.py` | Chạy **trong container Frigate** (`http://127.0.0.1:5000/api/<cam>`, không cần auth) để lấy khung MJPEG cuối sau 6 s | Dùng `docker cp`/`docker exec` qua host HA |

Cách tính độ trễ: camera ezviz (và nhiều camera khác) đốt sẵn giờ lên hình (độ phân giải 1 s).
`độ trễ ≈ giờ nhận khung − giờ đốt trên hình` (đổi múi giờ: Frigate/HA là UTC+7; container/LXC có thể là UTC).
