import asyncio
import datetime
import sys

import aiohttp
from aiortc import RTCPeerConnection, RTCSessionDescription


async def main(src):
    pc = RTCPeerConnection()
    pc.addTransceiver("video", direction="recvonly")
    pc.addTransceiver("audio", direction="recvonly")
    got = {}

    @pc.on("track")
    def on_track(track):
        if track.kind != "video":
            return

        async def reader():
            n = 0
            t_end = asyncio.get_event_loop().time() + 8
            try:
                while asyncio.get_event_loop().time() < t_end:
                    frame = await asyncio.wait_for(track.recv(), timeout=20)
                    n += 1
                    got["t"] = datetime.datetime.now()
                    got["img"] = frame.to_image()
                    got["burn_frame_index"] = n
            except Exception as e:
                got["err"] = type(e).__name__
            got["n"] = n

        asyncio.ensure_future(reader())

    offer = await pc.createOffer()
    await pc.setLocalDescription(offer)
    async with aiohttp.ClientSession() as s:
        async with s.post(
            "http://192.168.10.2:1984/api/webrtc?src=" + src,
            data=pc.localDescription.sdp,
            headers={"Content-Type": "application/sdp"},
        ) as r:
            answer = await r.text()
            print("status", r.status, flush=True)
    await pc.setRemoteDescription(RTCSessionDescription(answer, "answer"))
    for _ in range(120):
        if "img" in got:
            break
        await asyncio.sleep(0.1)
    if "img" in got:
        got["img"].save("/tmp/webrtc_%s.png" % src)
        print("frames_in_8s", got.get("n"), "last_frame_received_utc", got["t"].strftime("%H:%M:%S.%f"), flush=True)
    else:
        print("no frame", flush=True)
    await pc.close()


asyncio.run(main(sys.argv[1]))
