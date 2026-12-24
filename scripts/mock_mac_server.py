#!/usr/bin/env python3
"""
Zero-dependency MacMedia Protocol v1 mock server (RFC 6455 WebSocket + HTTP Web Remote).
Used for automated E2E protocol verification on Linux without macOS/Xcode.
"""
from __future__ import annotations

import asyncio
import base64
import hashlib
import json
import os
import re
import secrets
import struct
import sys
import time
import uuid
from pathlib import Path
from typing import Any

WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
ROOT = Path(__file__).resolve().parent.parent


def load_web_remote_html() -> str:
    swift_path = ROOT / "macos" / "Sources" / "MacMediaCore" / "Server" / "WebRemoteHTML.swift"
    text = swift_path.read_text(encoding="utf-8")
    m = re.search(r'#"""\n(.*?)\n"""#', text, re.S)
    if not m:
        raise RuntimeError("Could not extract WebRemoteHTML.page from WebRemoteHTML.swift")
    return m.group(1)


def now_ms() -> int:
    return int(time.time() * 1000)


def envelope(
    kind: str,
    msg_type: str,
    *,
    reply_to: str | None = None,
    status: str | None = None,
    payload: dict[str, Any] | None = None,
    error: dict[str, Any] | None = None,
) -> dict[str, Any]:
    obj: dict[str, Any] = {
        "v": 1,
        "id": str(uuid.uuid4()),
        "kind": kind,
        "type": msg_type,
        "ts": now_ms(),
    }
    if reply_to is not None:
        obj["replyTo"] = reply_to
    if status is not None:
        obj["status"] = status
    if payload is not None:
        obj["payload"] = payload
    if error is not None:
        obj["error"] = error
    return obj


class MockState:
    def __init__(self, pairing_code: str | None = None) -> None:
        self.pairing_code = pairing_code or f"{secrets.randbelow(1_000_000):06d}"
        self.devices: dict[str, dict[str, Any]] = {}  # tokenHash -> device
        self.failed_attempts = 0
        self.lockout_until = 0.0
        self.server_name = "MockMacBook"
        self.selected_source_id: str | None = None
        self.system_volume = 62
        self.muted = False
        self.sources: list[dict[str, Any]] = [
            {
                "id": "nowplaying:com.google.Chrome",
                "adapterId": "media_control",
                "appName": "Chrome",
                "bundleId": "com.google.Chrome",
                "tabUrl": "https://www.youtube.com/watch?v=jfKfPfyJRdk",
                "title": "lofi hip hop radio - beats to relax/study to",
                "artist": "Lofi Girl",
                "album": "YouTube",
                "state": "playing",
                "positionMs": 124_000,
                "durationMs": 600_000,
                "capabilities": [
                    "PLAY", "PAUSE", "PLAY_PAUSE", "STOP",
                    "NEXT_TRACK", "PREVIOUS_TRACK",
                    "SEEK_FORWARD", "SEEK_BACKWARD", "SEEK_TO",
                ],
            },
            {
                "id": "chrome_yt:1:2",
                "adapterId": "chrome_youtube",
                "appName": "YouTube (Chrome)",
                "bundleId": "com.google.Chrome",
                "tabUrl": "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                "title": "Second YouTube Tab",
                "artist": "Demo Channel",
                "album": None,
                "state": "paused",
                "positionMs": 30_000,
                "durationMs": 212_000,
                "capabilities": [
                    "PLAY", "PAUSE", "PLAY_PAUSE",
                    "NEXT_TRACK", "PREVIOUS_TRACK",
                    "SEEK_FORWARD", "SEEK_BACKWARD", "SEEK_TO", "SET_VOLUME",
                ],
            },
        ]
        self.presentation_state: dict[str, Any] = {
            "activeApp": "Google Chrome",
            "activeTitle": "Q1 Architecture Deck",
            "adapterId": "google_slides",
            "inSlideshow": True,
            "currentSlide": None,
            "totalSlides": None,
            "capabilities": [
                "NEXT_SLIDE", "PREV_SLIDE", "START", "END",
                "BLACK_SCREEN", "WHITE_SCREEN", "CUSTOM_SHORTCUT",
            ],
        }
        self.last_commands: list[dict[str, Any]] = []

    def media_snapshot(self) -> dict[str, Any]:
        active = self.selected_source_id
        if not active or not any(s["id"] == active for s in self.sources):
            playing = next((s for s in self.sources if s["state"] == "playing"), None)
            active = playing["id"] if playing else (self.sources[0]["id"] if self.sources else None)
        return {
            "activeSourceId": active,
            "selectedSourceId": self.selected_source_id,
            "systemVolume": self.system_volume,
            "muted": self.muted,
            "sources": self.sources,
        }

    def capabilities_snapshot(self) -> dict[str, Any]:
        return {
            "serverName": self.server_name,
            "serverVersion": "0.1.0-mock",
            "osVersion": "Linux Mock",
            "protocolVersion": 1,
            "mediaAdapters": [
                {
                    "id": "media_control",
                    "name": "macOS Now Playing (mock)",
                    "available": True,
                    "capabilities": ["PLAY", "PAUSE", "PLAY_PAUSE", "NEXT_TRACK", "PREVIOUS_TRACK", "SEEK_TO"],
                    "note": "Mock event stream",
                }
            ],
            "presentationAdapters": [
                {
                    "id": "google_slides",
                    "name": "Google Slides (mock)",
                    "available": True,
                    "capabilities": ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "BLACK_SCREEN", "WHITE_SCREEN"],
                }
            ],
            "systemCapabilities": ["SET_VOLUME", "VOLUME_UP", "VOLUME_DOWN", "TOGGLE_MUTE", "LOCK_SCREEN", "SLEEP_DISPLAY", "PRESS_KEY"],
            "permissions": {"accessibility": True, "chromeJavaScript": True, "mediaControlCli": True, "automation": True},
        }

    def route(self, raw: str, session: dict[str, Any]) -> tuple[list[dict[str, Any]], list[dict[str, Any]]]:
        try:
            msg = json.loads(raw)
        except json.JSONDecodeError:
            return [envelope("error", "protocol.error", status="error", error={"code": "INVALID_MESSAGE", "message": "Invalid JSON", "retryable": False})], []

        if msg.get("v") != 1:
            return [envelope("error", msg.get("type", "protocol.error"), reply_to=msg.get("id"), status="error", error={"code": "UNSUPPORTED_VERSION", "message": "Only v1 supported", "retryable": False})], []

        mtype = msg.get("type", "")
        mid = msg.get("id")
        payload = msg.get("payload") or {}

        if mtype == "system.ping":
            return [envelope("heartbeat", "system.pong", reply_to=mid, status="ok", payload={"serverTs": now_ms()})], []

        if mtype == "auth.hello":
            if 1 not in (payload.get("protocolVersions") or []):
                return [envelope("error", mtype, reply_to=mid, status="error", error={"code": "UNSUPPORTED_VERSION", "message": "Client must support v1", "retryable": False})], []
            session["hello"] = True
            return [envelope("response", "auth.hello", reply_to=mid, status="ok", payload={"protocolVersion": 1, "serverName": self.server_name, "serverVersion": "0.1.0-mock", "authRequired": True})], []

        if mtype == "auth.pair":
            if time.time() < self.lockout_until:
                return [envelope("error", mtype, reply_to=mid, status="error", error={"code": "RATE_LIMITED", "message": "Too many attempts", "retryable": True})], []
            code = str(payload.get("code", "")).strip()
            if code != self.pairing_code:
                self.failed_attempts += 1
                if self.failed_attempts >= 5:
                    self.lockout_until = time.time() + 60
                    self.failed_attempts = 0
                    return [envelope("error", mtype, reply_to=mid, status="error", error={"code": "RATE_LIMITED", "message": "Locked out", "retryable": True})], []
                return [envelope("error", mtype, reply_to=mid, status="error", error={"code": "PAIRING_CODE_INVALID", "message": "Invalid pairing code", "retryable": True})], []
            self.failed_attempts = 0
            self.pairing_code = f"{secrets.randbelow(1_000_000):06d}"
            raw_token = secrets.token_urlsafe(32)
            token_hash = hashlib.sha256(raw_token.encode()).hexdigest()
            dev_id = str(uuid.uuid4())
            self.devices[token_hash] = {"id": dev_id, "name": payload.get("deviceName", "Test"), "type": payload.get("deviceType", "test")}
            session["device_id"] = dev_id
            resp = envelope("response", "auth.pair", reply_to=mid, status="ok", payload={
                "deviceId": dev_id,
                "token": raw_token,
                "serverName": self.server_name,
                "serverVersion": "0.1.0-mock",
                "protocolVersion": 1,
            })
            return [
                resp,
                envelope("event", "capabilities.snapshot", payload=self.capabilities_snapshot()),
                envelope("event", "media.state", payload=self.media_snapshot()),
                envelope("event", "presentation.state", payload=self.presentation_state),
            ], []

        if mtype == "auth.authenticate":
            tok = str(payload.get("token", ""))
            h = hashlib.sha256(tok.encode()).hexdigest()
            dev = self.devices.get(h)
            if not dev:
                return [envelope("error", mtype, reply_to=mid, status="error", error={"code": "UNAUTHORIZED", "message": "Invalid or revoked token", "retryable": False})], []
            session["device_id"] = dev["id"]
            return [
                envelope("response", "auth.authenticate", reply_to=mid, status="ok", payload={"deviceId": dev["id"], "serverName": self.server_name, "protocolVersion": 1}),
                envelope("event", "capabilities.snapshot", payload=self.capabilities_snapshot()),
                envelope("event", "media.state", payload=self.media_snapshot()),
                envelope("event", "presentation.state", payload=self.presentation_state),
            ], []

        if not session.get("device_id"):
            return [envelope("error", mtype, reply_to=mid, status="error", error={"code": "UNAUTHORIZED", "message": "Authenticate or pair first", "retryable": False})], []

        if mtype == "capabilities.get":
            return [envelope("response", mtype, reply_to=mid, status="ok", payload=self.capabilities_snapshot())], []

        if mtype == "media.command":
            action = str(payload.get("action", "")).upper()
            self.last_commands.append({"type": mtype, "payload": payload})
            src_id = payload.get("sourceId") or self.selected_source_id or self.sources[0]["id"]
            src = next((s for s in self.sources if s["id"] == src_id), self.sources[0])
            if action == "PLAY":
                src["state"] = "playing"
            elif action == "PAUSE":
                src["state"] = "paused"
            elif action == "PLAY_PAUSE":
                src["state"] = "paused" if src["state"] == "playing" else "playing"
            elif action == "SEEK_FORWARD":
                delta = int(payload.get("deltaMs") or 10_000)
                src["positionMs"] = min(src["durationMs"], src["positionMs"] + delta)
            elif action == "SEEK_BACKWARD":
                delta = int(payload.get("deltaMs") or 10_000)
                src["positionMs"] = max(0, src["positionMs"] - delta)
            elif action == "SEEK_TO":
                src["positionMs"] = max(0, min(src["durationMs"], int(payload.get("positionMs") or 0)))
            elif action == "SET_VOLUME":
                self.system_volume = max(0, min(100, int(payload.get("volume") or 50)))
            elif action == "VOLUME_UP":
                self.system_volume = min(100, self.system_volume + 6)
            elif action == "VOLUME_DOWN":
                self.system_volume = max(0, self.system_volume - 6)
            elif action == "TOGGLE_MUTE":
                self.muted = not self.muted
            elif action == "SELECT_SOURCE":
                self.selected_source_id = payload.get("sourceId")
            elif action in ("NEXT_TRACK", "PREVIOUS_TRACK", "STOP", "REFRESH"):
                pass
            else:
                return [envelope("error", mtype, reply_to=mid, status="error", error={"code": "UNKNOWN_COMMAND", "message": f"Unknown media action {action}", "retryable": False})], []
            snap = self.media_snapshot()
            return [envelope("response", mtype, reply_to=mid, status="ok", payload=snap)], [envelope("event", "media.state", payload=snap)]

        if mtype == "presentation.command":
            self.last_commands.append({"type": mtype, "payload": payload})
            return [envelope("response", mtype, reply_to=mid, status="ok", payload=self.presentation_state)], [envelope("event", "presentation.state", payload=self.presentation_state)]

        if mtype == "system.command":
            action = str(payload.get("action", "")).upper()
            self.last_commands.append({"type": mtype, "payload": payload})
            if action == "VOLUME_UP":
                self.system_volume = min(100, self.system_volume + 6)
            elif action == "VOLUME_DOWN":
                self.system_volume = max(0, self.system_volume - 6)
            elif action == "TOGGLE_MUTE":
                self.muted = not self.muted
            elif action == "SET_VOLUME":
                self.system_volume = max(0, min(100, int(payload.get("volume") or 50)))
            snap = self.media_snapshot()
            return [envelope("response", mtype, reply_to=mid, status="ok", payload=snap)], [envelope("event", "media.state", payload=snap)]

        return [envelope("error", mtype, reply_to=mid, status="error", error={"code": "UNKNOWN_COMMAND", "message": f"Unknown type {mtype}", "retryable": False})], []

    def revoke_device(self, device_id: str) -> bool:
        for h, dev in list(self.devices.items()):
            if dev["id"] == device_id:
                del self.devices[h]
                return True
        return False


def encode_ws_text(text: str) -> bytes:
    data = text.encode("utf-8")
    header = bytearray([0x81])  # FIN + text
    n = len(data)
    if n < 126:
        header.append(n)
    elif n < 65536:
        header.append(126)
        header.extend(struct.pack("!H", n))
    else:
        header.append(127)
        header.extend(struct.pack("!Q", n))
    return bytes(header) + data


async def read_ws_frame(reader: asyncio.StreamReader) -> tuple[int, bytes] | None:
    try:
        b1, b2 = await reader.readexactly(2)
    except asyncio.IncompleteReadError:
        return None
    opcode = b1 & 0x0F
    masked = (b2 & 0x80) != 0
    length = b2 & 0x7F
    if length == 126:
        length = struct.unpack("!H", await reader.readexactly(2))[0]
    elif length == 127:
        length = struct.unpack("!Q", await reader.readexactly(8))[0]
    mask = await reader.readexactly(4) if masked else b""
    payload = await reader.readexactly(length)
    if masked:
        payload = bytes(b ^ mask[i % 4] for i, b in enumerate(payload))
    return opcode, payload


class MockMacMediaServer:
    def __init__(self, host: str = "127.0.0.1", ws_port: int = 8787, http_port: int = 8788, pairing_code: str | None = None) -> None:
        self.host = host
        self.ws_port = ws_port
        self.http_port = http_port
        self.state = MockState(pairing_code=pairing_code)
        self.html = load_web_remote_html()
        self.clients: dict[asyncio.StreamWriter, dict[str, Any]] = {}
        self._ws_server: asyncio.AbstractServer | None = None
        self._http_server: asyncio.AbstractServer | None = None

    async def start(self) -> None:
        self._ws_server = await asyncio.start_server(self._handle_ws, self.host, self.ws_port)
        self._http_server = await asyncio.start_server(self._handle_http, self.host, self.http_port)

    async def stop(self) -> None:
        for writer in list(self.clients.keys()):
            writer.close()
        if self._ws_server:
            self._ws_server.close()
            await self._ws_server.wait_closed()
        if self._http_server:
            self._http_server.close()
            await self._http_server.wait_closed()

    async def _handle_ws(self, reader: asyncio.StreamReader, writer: asyncio.StreamWriter) -> None:
        raw_headers = await reader.readuntil(b"\r\n\r\n")
        headers: dict[str, str] = {}
        for line in raw_headers.decode("utf-8", "ignore").split("\r\n")[1:]:
            if ":" in line:
                k, v = line.split(":", 1)
                headers[k.strip().lower()] = v.strip()
        key = headers.get("sec-websocket-key")
        if not key:
            writer.close()
            return
        accept = base64.b64encode(hashlib.sha1((key + WS_GUID).encode()).digest()).decode()
        writer.write(
            f"HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: {accept}\r\n\r\n".encode()
        )
        await writer.drain()

        session: dict[str, Any] = {}
        self.clients[writer] = session
        try:
            while True:
                frame = await read_ws_frame(reader)
                if frame is None:
                    break
                opcode, payload = frame
                if opcode == 0x8:  # close
                    break
                if opcode == 0x9:  # ping -> pong
                    writer.write(bytes([0x8A, len(payload)]) + payload)
                    await writer.drain()
                    continue
                if opcode == 0x1:  # text
                    resps, broadcasts = self.state.route(payload.decode("utf-8"), session)
                    for r in resps:
                        writer.write(encode_ws_text(json.dumps(r)))
                    await writer.drain()
                    for evt in broadcasts:
                        frame_bytes = encode_ws_text(json.dumps(evt))
                        for other_w, other_s in list(self.clients.items()):
                            if other_s.get("device_id"):
                                other_w.write(frame_bytes)
                                await other_w.drain()
        finally:
            self.clients.pop(writer, None)
            writer.close()

    async def _handle_http(self, reader: asyncio.StreamReader, writer: asyncio.StreamWriter) -> None:
        try:
            raw = await reader.read(8192)
            first = raw.decode("utf-8", "ignore").split("\r\n", 1)[0]
            parts = first.split(" ")
            path = parts[1].split("?")[0] if len(parts) >= 2 else "/"
            if path == "/health":
                body = json.dumps({"status": "ok", "version": "0.1.0-mock", "protocol": 1}).encode()
                ctype = "application/json; charset=utf-8"
            else:
                body = self.html.encode("utf-8")
                ctype = "text/html; charset=utf-8"
            resp = (
                f"HTTP/1.1 200 OK\r\nContent-Type: {ctype}\r\nContent-Length: {len(body)}\r\nConnection: close\r\n\r\n".encode()
                + body
            )
            writer.write(resp)
            await writer.drain()
        finally:
            writer.close()


async def main() -> None:
    ws_port = int(os.environ.get("MACMEDIA_WS_PORT", "8787"))
    http_port = int(os.environ.get("MACMEDIA_HTTP_PORT", "8788"))
    code = os.environ.get("MACMEDIA_PAIR_CODE", "123456")
    srv = MockMacMediaServer(host="127.0.0.1", ws_port=ws_port, http_port=http_port, pairing_code=code)
    await srv.start()
    print(f"Mock MacMedia server running: WS=ws://127.0.0.1:{ws_port}  Web=http://127.0.0.1:{http_port}/?code={code}&wsPort={ws_port}", flush=True)
    try:
        await asyncio.Event().wait()
    finally:
        await srv.stop()


if __name__ == "__main__":
    try:
        asyncio.run(main())
    except KeyboardInterrupt:
        sys.exit(0)
