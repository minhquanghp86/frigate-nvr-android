import asyncio
import sys

import aiohttp
from aiortc import RTCPeerConnection, RTCSessionDescription


async def test(src: str):
    pc = RTCPeerConnection()
    pc.addTransceiver("video", direction="recvonly")
    pc.addTransceiver("audio", direction="recvonly")
    counters = {"video": 0, "audio": 0}
    info = {}

    @pc.on("track")
    def on_track(track):
        print(f"TRACK {track.kind} {type(track).__name__}")

        async def reader():
            try:
                while True:
                    frame = await asyncio.wait_for(track.recv(), timeout=10)
                    counters[track.kind] = counters.get(track.kind, 0) + 1
                    if track.kind == "audio" and "fmt" not in info:
                        info["fmt"] = (
                            getattr(frame, "sample_rate", None),
                            getattr(getattr(frame, "layout", None), "name", None),
                            type(frame).__name__,
                        )
            except Exception as e:
                print(f"END {track.kind} {type(e).__name__}")

        asyncio.ensure_future(reader())

    offer = await pc.createOffer()
    await pc.setLocalDescription(offer)
    url = f"http://192.168.10.2:1984/api/webrtc?src={src}"
    async with aiohttp.ClientSession() as s:
        async with s.post(
            url,
            data=pc.localDescription.sdp,
            headers={"Content-Type": "application/sdp"},
        ) as r:
            answer = await r.text()
            print(f"src={src} status={r.status}")
            if r.status != 201:
                print(answer[:500])
                await pc.close()
                return

    await pc.setRemoteDescription(RTCSessionDescription(answer, "answer"))
    for t in pc.getTransceivers():
        print(f"transceiver {t.kind}: dir={t.direction} current={t.currentDirection}")
    await asyncio.sleep(6)
    print(f"RESULT {src}: video={counters['video']} audio={counters['audio']} {info}")
    await pc.close()


async def main():
    await test("dahua1")
    await test("ezviz")
    await test("yoosee")
    await test("dahua2")


asyncio.run(main())
