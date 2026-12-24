#!/usr/bin/env python3
"""
Automated Protocol v1 verification suite:
1. Validates all JSON Schemas under protocol/schemas/ are valid JSON.
2. Starts mock_mac_server.py on ephemeral loopback ports.
3. Exercises HTTP /health and embedded Web Remote HTML serving.
4. Exercises real RFC 6455 WebSocket flow: unauth rejection, version mismatch,
   auth.hello, invalid pairing code, valid pairing + code rotation, token auth,
   capabilities.get, media.command (PLAY_PAUSE, SEEK_FORWARD, SELECT_SOURCE,
   SET_VOLUME), presentation.command, system.command, heartbeat ping/pong,
   and token revocation!
"""
from __future__ import annotations

import asyncio
import base64
import json
import os
import secrets
import struct
import sys
import urllib.request
import uuid
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from mock_mac_server import MockMacMediaServer, read_ws_frame  # noqa: E402

ROOT = Path(__file__).resolve().parent.parent


def send_masked_text(text: str) -> bytes:
    data = text.encode("utf-8")
    mask = secrets.token_bytes(4)
    header = bytearray([0x81])
    n = len(data)
    if n < 126:
        header.append(0x80 | n)
    elif n < 65536:
        header.append(0x80 | 126)
        header.extend(struct.pack("!H", n))
    else:
        header.append(0x80 | 127)
        header.extend(struct.pack("!Q", n))
    masked = bytes(b ^ mask[i % 4] for i, b in enumerate(data))
    return bytes(header) + mask + masked


class WSClient:
    def __init__(self, host: str, port: int) -> None:
        self.host = host
        self.port = port
        self.reader: asyncio.StreamReader | None = None
        self.writer: asyncio.StreamWriter | None = None

    async def connect(self) -> None:
        self.reader, self.writer = await asyncio.open_connection(self.host, self.port)
        key = base64.b64encode(secrets.token_bytes(16)).decode()
        req = (
            f"GET / HTTP/1.1\r\n"
            f"Host: {self.host}:{self.port}\r\n"
            f"Upgrade: websocket\r\n"
            f"Connection: Upgrade\r\n"
            f"Sec-WebSocket-Key: {key}\r\n"
            f"Sec-WebSocket-Version: 13\r\n\r\n"
        )
        self.writer.write(req.encode())
        await self.writer.drain()
        resp = await self.reader.readuntil(b"\r\n\r\n")
        assert b"101 Switching Protocols" in resp, f"Handshake failed: {resp!r}"

    async def send(self, kind: str, mtype: str, payload: dict | None = None, v: int = 1) -> str:
        mid = str(uuid.uuid4())
        msg = {"v": v, "id": mid, "kind": kind, "type": mtype, "ts": 1735078800000}
        if payload is not None:
            msg["payload"] = payload
        assert self.writer is not None
        self.writer.write(send_masked_text(json.dumps(msg)))
        await self.writer.drain()
        return mid

    async def recv(self) -> dict:
        assert self.reader is not None
        frame = await asyncio.wait_for(read_ws_frame(self.reader), timeout=3.0)
        assert frame is not None, "Unexpected EOF"
        opcode, payload = frame
        assert opcode == 0x1, f"Expected text frame, got opcode {opcode}"
        return json.loads(payload.decode("utf-8"))

    async def close(self) -> None:
        if self.writer:
            self.writer.close()


def check_envelope(msg: dict) -> None:
    for req in ("v", "id", "kind", "type", "ts"):
        assert req in msg, f"Envelope missing {req}: {msg}"
    assert msg["v"] == 1
    assert msg["kind"] in ("command", "response", "event", "heartbeat", "error")
    if msg["kind"] == "response":
        assert "replyTo" in msg and msg.get("status") in ("ok", "error")
    if msg["kind"] == "error":
        assert "error" in msg and "code" in msg["error"] and "message" in msg["error"]


async def run_tests() -> None:
    # 1. Validate all JSON schemas parse cleanly and have draft 2020-12 metadata.
    schema_dir = ROOT / "protocol" / "schemas"
    schemas = sorted(schema_dir.glob("*.schema.json"))
    assert len(schemas) == 5, f"Expected 5 schemas, found {len(schemas)}"
    for sp in schemas:
        data = json.loads(sp.read_text(encoding="utf-8"))
        assert data.get("$schema") == "https://json-schema.org/draft/2020-12/schema"
        assert "$id" in data
    print(f"[PASS] Validated {len(schemas)} JSON schemas")

    # 2. Boot mock server on random high ports.
    ws_port = 18787
    http_port = 18788
    srv = MockMacMediaServer(host="127.0.0.1", ws_port=ws_port, http_port=http_port, pairing_code="654321")
    await srv.start()
    try:
        # 3. Verify HTTP /health and embedded Web Remote HTML (run blocking urllib off the event loop).
        def fetch(url: str) -> str:
            with urllib.request.urlopen(url, timeout=3) as r:
                return r.read().decode("utf-8")

        health = json.loads(await asyncio.to_thread(fetch, f"http://127.0.0.1:{http_port}/health"))
        assert health["status"] == "ok" and health["protocol"] == 1
        html = await asyncio.to_thread(fetch, f"http://127.0.0.1:{http_port}/?code=654321")
        assert "MacMedia" in html and "mediaPanel" in html and "presentPanel" in html
        print("[PASS] HTTP /health & embedded Web Remote HTML verified")

        # 4. WebSocket lifecycle checks.
        c = WSClient("127.0.0.1", ws_port)
        await c.connect()

        # Unauthenticated command must fail.
        await c.send("command", "media.command", {"action": "PLAY_PAUSE"})
        r = await c.recv()
        check_envelope(r)
        assert r["kind"] == "error" and r["error"]["code"] == "UNAUTHORIZED"

        # Unsupported version must fail.
        await c.send("command", "system.ping", {}, v=99)
        r = await c.recv()
        assert r["kind"] == "error" and r["error"]["code"] == "UNSUPPORTED_VERSION"

        # Hello negotiation.
        await c.send("command", "auth.hello", {"protocolVersions": [1], "clientName": "Pixel 6", "clientType": "android"})
        r = await c.recv()
        check_envelope(r)
        assert r["status"] == "ok" and r["payload"]["protocolVersion"] == 1

        # Ping/pong heartbeat.
        await c.send("heartbeat", "system.ping", {})
        r = await c.recv()
        check_envelope(r)
        assert r["kind"] == "heartbeat" and r["type"] == "system.pong"

        # Wrong pairing code rejected.
        await c.send("command", "auth.pair", {"code": "000000", "deviceName": "Test", "deviceType": "test"})
        r = await c.recv()
        assert r["kind"] == "error" and r["error"]["code"] == "PAIRING_CODE_INVALID"

        # Valid pairing succeeds and pushes 3 initial events.
        await c.send("command", "auth.pair", {"code": "654321", "deviceName": "Pixel 6", "deviceType": "android"})
        pair_resp = await c.recv()
        check_envelope(pair_resp)
        assert pair_resp["status"] == "ok"
        token = pair_resp["payload"]["token"]
        device_id = pair_resp["payload"]["deviceId"]
        initial_types = set()
        for _ in range(3):
            evt = await c.recv()
            check_envelope(evt)
            assert evt["kind"] == "event"
            initial_types.add(evt["type"])
        assert initial_types == {"capabilities.snapshot", "media.state", "presentation.state"}

        # One-time code cannot be reused.
        await c.send("command", "auth.pair", {"code": "654321", "deviceName": "Replay", "deviceType": "test"})
        r = await c.recv()
        assert r["kind"] == "error" and r["error"]["code"] == "PAIRING_CODE_INVALID"

        # Media commands: toggle play/pause -> paused, seek forward, switch tab, volume.
        await c.send("command", "media.command", {"action": "PLAY_PAUSE"})
        r = await c.recv()
        evt = await c.recv()
        check_envelope(r)
        check_envelope(evt)
        assert r["status"] == "ok" and evt["type"] == "media.state"
        assert r["payload"]["sources"][0]["state"] == "paused"

        await c.send("command", "media.command", {"action": "SEEK_FORWARD", "deltaMs": 10000})
        r = await c.recv()
        _ = await c.recv()
        assert r["payload"]["sources"][0]["positionMs"] == 134_000

        await c.send("command", "media.command", {"action": "SELECT_SOURCE", "sourceId": "chrome_yt:1:2"})
        r = await c.recv()
        _ = await c.recv()
        assert r["payload"]["selectedSourceId"] == "chrome_yt:1:2"

        await c.send("command", "media.command", {"action": "SET_VOLUME", "volume": 40})
        r = await c.recv()
        _ = await c.recv()
        assert r["payload"]["systemVolume"] == 40

        # Presentation command.
        await c.send("command", "presentation.command", {"action": "NEXT_SLIDE"})
        r = await c.recv()
        evt = await c.recv()
        assert r["status"] == "ok" and evt["type"] == "presentation.state"

        # System command.
        await c.send("command", "system.command", {"action": "TOGGLE_MUTE"})
        r = await c.recv()
        _ = await c.recv()
        assert r["payload"]["muted"] is True

        await c.close()

        # Returning client authenticates with bearer token.
        c2 = WSClient("127.0.0.1", ws_port)
        await c2.connect()
        await c2.send("command", "auth.authenticate", {"token": token, "deviceName": "Pixel 6"})
        r = await c2.recv()
        assert r["status"] == "ok"
        for _ in range(3):
            await c2.recv()
        await c2.close()

        # Revoked token is rejected.
        assert srv.state.revoke_device(device_id)
        c3 = WSClient("127.0.0.1", ws_port)
        await c3.connect()
        await c3.send("command", "auth.authenticate", {"token": token})
        r = await c3.recv()
        assert r["kind"] == "error" and r["error"]["code"] == "UNAUTHORIZED"
        await c3.close()

        print("[PASS] Full WebSocket E2E protocol suite passed (auth, pairing, replay block, media, slides, system, revoke)")
    finally:
        await srv.stop()


if __name__ == "__main__":
    asyncio.run(run_tests())
