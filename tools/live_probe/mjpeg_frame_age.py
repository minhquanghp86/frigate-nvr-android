import time
import datetime
import urllib.request

t0 = time.time()
r = urllib.request.urlopen("http://127.0.0.1:5000/api/ezviz?fps=8&height=480", timeout=10)
data = b""
last = None
n = 0
while time.time() - t0 < 6:
    chunk = r.read(8192)
    if not chunk:
        break
    data += chunk
    s = data.find(b"\xff\xd8")
    e = data.find(b"\xff\xd9", s + 2) if s >= 0 else -1
    while s >= 0 and e >= 0:
        last = (time.time(), data[s:e + 2])
        n += 1
        data = data[e + 2:]
        s = data.find(b"\xff\xd8")
        e = data.find(b"\xff\xd9", s + 2) if s >= 0 else -1
open("/tmp/mjpeg_last.jpg", "wb").write(last[1])
print("frames_6s", n, "last_frame_received_utc", datetime.datetime.utcfromtimestamp(last[0]).strftime("%H:%M:%S.%f"), flush=True)
