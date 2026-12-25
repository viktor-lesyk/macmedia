import Foundation

/// Single-file zero-install Mobile Web Remote PWA served on HTTP port 8788.
/// Speaks the exact same Protocol v1 JSON-over-WebSocket as the native Android app,
/// so Pixel 6 users can control YouTube in Chrome within seconds of installing MacMedia.
public enum WebRemoteHTML {
    public static let page: String = #"""
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover,user-scalable=no">
  <meta name="theme-color" content="#0f1117">
  <meta name="apple-mobile-web-app-capable" content="yes">
  <meta name="mobile-web-app-capable" content="yes">
  <title>MacMedia Remote</title>
  <style>
    :root {
      --bg: #0f1117;
      --card: #1a1f2e;
      --card-2: #242b3d;
      --fg: #f3f5fa;
      --muted: #98a2b3;
      --accent: #6c8cff;
      --accent-2: #4f6ef7;
      --ok: #22c55e;
      --warn: #f59e0b;
      --err: #ef4444;
      --radius: 18px;
    }
    @media (prefers-color-scheme: light) {
      :root {
        --bg: #f4f6fb;
        --card: #ffffff;
        --card-2: #eaeff8;
        --fg: #111827;
        --muted: #64748b;
      }
    }
    * { box-sizing: border-box; -webkit-tap-highlight-color: transparent; }
    html, body { margin: 0; padding: 0; background: var(--bg); color: var(--fg); font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; }
    body { min-height: 100dvh; display: flex; flex-direction: column; padding: 14px 14px calc(18px + env(safe-area-inset-bottom)); max-width: 520px; margin: 0 auto; gap: 12px; }
    header { display: flex; align-items: center; justify-content: space-between; padding: 4px 2px; }
    .brand { font-weight: 700; font-size: 18px; letter-spacing: -0.02em; display: flex; align-items: center; gap: 8px; }
    .dot { width: 10px; height: 10px; border-radius: 50%; background: var(--warn); display: inline-block; }
    .dot.ok { background: var(--ok); }
    .dot.err { background: var(--err); }
    .status-pill { font-size: 12px; color: var(--muted); background: var(--card); padding: 6px 10px; border-radius: 999px; }
    .tabs { display: grid; grid-template-columns: 1fr 1fr; gap: 8px; background: var(--card); padding: 5px; border-radius: 14px; }
    .tab { border: 0; background: transparent; color: var(--muted); font-weight: 600; font-size: 14px; padding: 10px; border-radius: 10px; cursor: pointer; }
    .tab.active { background: var(--accent); color: #fff; }
    .card { background: var(--card); border-radius: var(--radius); padding: 16px; display: flex; flex-direction: column; gap: 14px; box-shadow: 0 4px 24px rgba(0,0,0,0.12); }
    .hidden { display: none !important; }
    .row { display: flex; align-items: center; gap: 12px; }
    .art { width: 64px; height: 64px; border-radius: 12px; background: var(--card-2); object-fit: cover; flex-shrink: 0; display: grid; place-items: center; font-size: 26px; }
    .meta { min-width: 0; flex: 1; }
    .title { font-weight: 700; font-size: 16px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
    .subtitle { font-size: 13px; color: var(--muted); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; margin-top: 3px; }
    .app-badge { display: inline-block; margin-top: 6px; font-size: 11px; color: var(--accent); background: rgba(108,140,255,0.14); padding: 2px 8px; border-radius: 999px; }
    select, input[type="text"], input[type="number"] {
      width: 100%; padding: 12px; border-radius: 12px; border: 1px solid rgba(148,163,184,0.25);
      background: var(--card-2); color: var(--fg); font-size: 15px;
    }
    input[type="range"] { width: 100%; accent-color: var(--accent); height: 28px; }
    .time-row { display: flex; justify-content: space-between; font-size: 12px; color: var(--muted); margin-top: -8px; font-variant-numeric: tabular-nums; }
    .controls { display: grid; grid-template-columns: repeat(5, 1fr); gap: 8px; align-items: center; }
    .btn {
      border: 0; border-radius: 14px; background: var(--card-2); color: var(--fg);
      font-size: 15px; font-weight: 600; padding: 14px 8px; cursor: pointer;
      display: flex; align-items: center; justify-content: center; gap: 6px;
      transition: transform 0.06s ease, opacity 0.15s ease;
    }
    .btn:active { transform: scale(0.95); }
    .btn.primary { background: var(--accent); color: #fff; }
    .btn.big-play { aspect-ratio: 1; font-size: 24px; border-radius: 999px; padding: 16px; }
    .slide-btns { display: grid; grid-template-columns: 0.72fr 1.28fr; gap: 10px; margin-top: auto; }
    .slide-btns .btn { min-height: 180px; font-size: 22px; border-radius: 22px; }
    .notes-box { background: var(--card-2); border-radius: 14px; padding: 12px; min-height: 140px; max-height: 36dvh; overflow-y: auto; font-size: 16px; line-height: 1.45; white-space: pre-wrap; color: var(--fg); }
    .grid-2 { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; }
    .grid-3 { display: grid; grid-template-columns: 1fr 1fr 1fr; gap: 8px; }
    .timer { font-size: 36px; font-weight: 700; text-align: center; font-variant-numeric: tabular-nums; }
    .toast { position: fixed; bottom: 18px; left: 50%; transform: translateX(-50%); background: #111827; color: #fff; padding: 10px 16px; border-radius: 999px; font-size: 13px; opacity: 0; pointer-events: none; transition: opacity 0.2s ease; max-width: 90vw; text-align: center; }
    .toast.show { opacity: 0.96; }
    label { font-size: 12px; color: var(--muted); font-weight: 600; }
  </style>
</head>
<body>
  <header>
    <div class="brand"><span id="statusDot" class="dot"></span><span id="serverTitle">MacMedia</span></div>
    <div id="statusText" class="status-pill">Connecting…</div>
  </header>

  <section id="pairCard" class="card hidden">
    <div class="title">Pair with your Mac</div>
    <div class="subtitle">Enter the 6-digit code shown in the MacMedia menu-bar icon.</div>
    <div>
      <label for="pairCode">Pairing code</label>
      <input id="pairCode" type="text" inputmode="numeric" maxlength="6" placeholder="123456" autocomplete="one-time-code">
    </div>
    <div>
      <label for="deviceName">Device name</label>
      <input id="deviceName" type="text" placeholder="Pixel 6 Chrome">
    </div>
    <button id="pairBtn" class="btn primary">Pair Device</button>
  </section>

  <main id="remoteUI" class="hidden" style="display:flex;flex-direction:column;gap:12px;">
    <nav class="tabs">
      <button class="tab active" data-tab="media">Media</button>
      <button class="tab" data-tab="present">Present</button>
    </nav>

    <section id="mediaPanel" class="card">
      <div class="row">
        <div id="artWrap" class="art">🎵</div>
        <div class="meta">
          <div id="trackTitle" class="title">Nothing playing</div>
          <div id="trackArtist" class="subtitle">Open YouTube in Chrome on your Mac</div>
          <span id="appBadge" class="app-badge">—</span>
        </div>
      </div>

      <div>
        <input id="seekBar" type="range" min="0" max="100" value="0">
        <div class="time-row"><span id="posLabel">0:00</span><span id="durLabel">0:00</span></div>
      </div>

      <div class="controls">
        <button class="btn" data-media="PREVIOUS_TRACK" title="Previous">⏮</button>
        <button class="btn" data-media="SEEK_BACKWARD" data-delta="10000" title="Back 10s">⏪</button>
        <button id="playPauseBtn" class="btn primary big-play" data-media="PLAY_PAUSE" title="Play/Pause">▶</button>
        <button class="btn" data-media="SEEK_FORWARD" data-delta="10000" title="Forward 10s">⏩</button>
        <button class="btn" data-media="NEXT_TRACK" title="Next">⏭</button>
      </div>

      <div>
        <div class="row" style="justify-content:space-between;">
          <label for="volSlider">Mac Volume</label>
          <span id="volLabel" style="font-size:12px;color:var(--muted);">50%</span>
        </div>
        <div class="row">
          <button id="muteBtn" class="btn" style="padding:10px 14px;" data-media="TOGGLE_MUTE">🔊</button>
          <input id="volSlider" type="range" min="0" max="100" value="50">
        </div>
      </div>

      <div>
        <label for="sourceSelect">Source</label>
        <div class="row" style="margin-top:4px;">
          <select id="sourceSelect"></select>
          <button class="btn" style="padding:12px;" data-media="REFRESH" title="Refresh">↻</button>
        </div>
      </div>
    </section>

    <section id="presentPanel" class="card hidden" style="min-height:calc(100dvh - 180px);">
      <div class="row" style="justify-content:space-between;">
        <div>
          <span class="app-badge" id="presAppBadge">Presentation</span>
          <span id="presSlideBadge" style="font-size:12px;color:var(--muted);margin-left:6px;"></span>
        </div>
        <div class="row" style="gap:6px;">
          <button class="btn" id="timerToggleBtn" style="padding:6px 10px;font-size:13px;font-variant-numeric:tabular-nums;">00:00</button>
          <button class="btn" id="timerResetBtn" style="padding:6px 8px;font-size:12px;">↺</button>
          <button class="btn" data-pres="REFRESH" style="padding:6px 8px;font-size:12px;" title="Refresh notes">↻</button>
        </div>
      </div>
      <div id="presNotesBox" class="notes-box">Open Google Slides, PowerPoint, Keynote, or a PDF presentation.</div>
      <div class="grid-3">
        <button class="btn" style="padding:10px;font-size:13px;" data-pres="START">▶ Start</button>
        <button class="btn" style="padding:10px;font-size:13px;" data-pres="BLACK_SCREEN">⬛ Black</button>
        <button class="btn" style="padding:10px;font-size:13px;" data-pres="END">■ End</button>
      </div>
      <div class="slide-btns">
        <button class="btn" data-pres="PREV_SLIDE">← Prev</button>
        <button class="btn primary" data-pres="NEXT_SLIDE">NEXT →</button>
      </div>
    </section>

    <div class="row" style="justify-content:center;">
      <button id="forgetBtn" class="btn" style="font-size:12px;padding:8px 14px;color:var(--muted);">Unpair this browser</button>
    </div>
  </main>

  <div id="toast" class="toast"></div>

  <script>
    (function () {
      const qs = new URLSearchParams(location.search);
      const wsPort = qs.get("wsPort") || "8787";
      const urlCode = qs.get("code") || "";
      const wsProto = location.protocol === "https:" ? "wss:" : "ws:";
      const wsUrl = `${wsProto}//${location.hostname}:${wsPort}`;
      const TOKEN_KEY = "macmedia_token_v1";

      let ws = null;
      let reconnectTimer = null;
      let heartbeatTimer = null;
      let backoffMs = 800;
      let authenticated = false;
      let currentSourceId = null;
      let mediaState = { sources: [], systemVolume: 50, muted: false };
      let seeking = false;
      let timerSec = 0;
      let timerHandle = null;

      const $ = (id) => document.getElementById(id);
      const uid = () => (crypto.randomUUID ? crypto.randomUUID() : String(Date.now()) + "-" + Math.random().toString(16).slice(2));
      const fmt = (ms) => {
        if (!ms || ms < 0) return "0:00";
        const s = Math.floor(ms / 1000);
        const m = Math.floor(s / 60);
        const r = s % 60;
        return `${m}:${String(r).padStart(2, "0")}`;
      };
      const vibrate = (ms = 20) => { try { navigator.vibrate && navigator.vibrate(ms); } catch (_) {} };
      const toast = (msg) => {
        const el = $("toast");
        el.textContent = msg;
        el.classList.add("show");
        clearTimeout(el._t);
        el._t = setTimeout(() => el.classList.remove("show"), 2600);
      };

      function setStatus(state, label) {
        $("statusDot").className = "dot" + (state === "ok" ? " ok" : state === "err" ? " err" : "");
        $("statusText").textContent = label;
      }

      function sendEnvelope(kind, type, payload) {
        if (!ws || ws.readyState !== WebSocket.OPEN) {
          toast("Not connected to Mac");
          return;
        }
        ws.send(JSON.stringify({ v: 1, id: uid(), kind, type, ts: Date.now(), payload }));
      }

      function connect() {
        clearTimeout(reconnectTimer);
        setStatus("warn", "Connecting…");
        ws = new WebSocket(wsUrl);

        ws.onopen = () => {
          backoffMs = 800;
          setStatus("warn", "Handshaking…");
          sendEnvelope("command", "auth.hello", {
            protocolVersions: [1],
            clientName: navigator.userAgent.includes("Pixel") ? "Pixel Browser" : "Web Remote",
            clientType: "web",
            appVersion: "0.1.0"
          });
          const savedToken = localStorage.getItem(TOKEN_KEY);
          if (savedToken) {
            sendEnvelope("command", "auth.authenticate", { token: savedToken });
          } else if (/^\d{6}$/.test(urlCode)) {
            $("pairCode").value = urlCode;
            sendEnvelope("command", "auth.pair", {
              code: urlCode,
              deviceName: $("deviceName").value || "Phone Browser",
              deviceType: "web"
            });
          } else {
            $("pairCard").classList.remove("hidden");
            $("remoteUI").classList.add("hidden");
            setStatus("warn", "Pair required");
          }
          clearInterval(heartbeatTimer);
          heartbeatTimer = setInterval(() => {
            if (ws && ws.readyState === WebSocket.OPEN) {
              sendEnvelope("heartbeat", "system.ping", {});
            }
          }, 20000);
        };

        ws.onmessage = (ev) => {
          let msg;
          try { msg = JSON.parse(ev.data); } catch (_) { return; }
          if (msg.type === "auth.hello" && msg.status === "ok" && msg.payload?.serverName) {
            $("serverTitle").textContent = msg.payload.serverName;
          } else if (msg.type === "auth.pair" && msg.status === "ok") {
            localStorage.setItem(TOKEN_KEY, msg.payload.token);
            authenticated = true;
            $("pairCard").classList.add("hidden");
            $("remoteUI").classList.remove("hidden");
            setStatus("ok", "Connected");
            if (urlCode) history.replaceState(null, "", location.pathname);
            toast("Paired with " + msg.payload.serverName);
          } else if (msg.type === "auth.authenticate" && msg.status === "ok") {
            authenticated = true;
            $("pairCard").classList.add("hidden");
            $("remoteUI").classList.remove("hidden");
            setStatus("ok", "Connected");
          } else if (msg.type === "media.state" && msg.payload) {
            renderMedia(msg.payload);
          } else if (msg.type === "presentation.state" && msg.payload) {
            const p = msg.payload;
            $("presAppBadge").textContent = p.activeApp || "Presentation";
            $("presSlideBadge").textContent = p.currentSlide
              ? (p.totalSlides ? `Slide ${p.currentSlide}/${p.totalSlides}` : `Slide ${p.currentSlide}`)
              : (p.activeTitle || p.adapterId || "");
            $("presNotesBox").textContent = (p.notes && p.notes.trim())
              ? p.notes
              : (p.notesStatus || "No speaker notes available.");
          } else if (msg.kind === "error") {
            const code = msg.error?.code;
            toast(msg.error?.message || "Command failed");
            if (code === "UNAUTHORIZED" || code === "PAIRING_CODE_INVALID" || code === "PAIRING_CODE_EXPIRED") {
              if (code === "UNAUTHORIZED") localStorage.removeItem(TOKEN_KEY);
              authenticated = false;
              $("pairCard").classList.remove("hidden");
              $("remoteUI").classList.add("hidden");
              setStatus("warn", "Pair required");
            }
          }
        };

        ws.onclose = () => {
          authenticated = false;
          clearInterval(heartbeatTimer);
          setStatus("err", "Reconnecting…");
          reconnectTimer = setTimeout(connect, backoffMs);
          backoffMs = Math.min(8000, Math.round(backoffMs * 1.5));
        };

        ws.onerror = () => {
          setStatus("err", "Offline");
        };
      }

      function renderMedia(state) {
        mediaState = state;
        const sources = state.sources || [];
        const sel = $("sourceSelect");
        const activeId = state.selectedSourceId || state.activeSourceId || (sources[0]?.id ?? null);
        currentSourceId = activeId;

        sel.innerHTML = "";
        if (!sources.length) {
          const opt = document.createElement("option");
          opt.textContent = "No active media detected";
          opt.value = "";
          sel.appendChild(opt);
        } else {
          sources.forEach((s) => {
            const opt = document.createElement("option");
            opt.value = s.id;
            opt.textContent = `${s.appName}: ${s.title}`;
            if (s.id === activeId) opt.selected = true;
            sel.appendChild(opt);
          });
        }

        const src = sources.find((s) => s.id === activeId) || sources[0];
        if (!src) {
          $("trackTitle").textContent = "Nothing playing";
          $("trackArtist").textContent = "Play YouTube in Chrome on your Mac";
          $("appBadge").textContent = "Idle";
          $("playPauseBtn").textContent = "▶";
          $("artWrap").innerHTML = "🎵";
          return;
        }

        $("trackTitle").textContent = src.title || "Playing";
        $("trackArtist").textContent = [src.artist, src.album].filter(Boolean).join(" · ") || src.appName;
        $("appBadge").textContent = src.appName || "Media";
        $("playPauseBtn").textContent = src.state === "playing" ? "⏸" : "▶";
        if (src.artworkBase64) {
          const mime = src.artworkMimeType || "image/jpeg";
          $("artWrap").innerHTML = `<img src="data:${mime};base64,${src.artworkBase64}" class="art" alt="">`;
        } else {
          $("artWrap").innerHTML = src.appName?.includes("YouTube") ? "▶" : "🎵";
        }
        if (!seeking) {
          const dur = src.durationMs || 0;
          const pos = src.positionMs || 0;
          $("seekBar").max = dur > 0 ? dur : 100;
          $("seekBar").value = dur > 0 ? Math.min(pos, dur) : 0;
          $("posLabel").textContent = fmt(pos);
          $("durLabel").textContent = dur > 0 ? fmt(dur) : "LIVE";
        }
        $("volSlider").value = state.systemVolume ?? 50;
        $("volLabel").textContent = `${state.systemVolume ?? 50}%`;
        $("muteBtn").textContent = state.muted ? "🔇" : "🔊";
      }

      $("pairBtn").addEventListener("click", () => {
        const code = $("pairCode").value.trim();
        if (!/^\d{6}$/.test(code)) { toast("Enter 6 digits"); return; }
        sendEnvelope("command", "auth.pair", {
          code,
          deviceName: $("deviceName").value.trim() || "Phone Browser",
          deviceType: "web"
        });
      });

      document.querySelectorAll(".tab").forEach((btn) => {
        btn.addEventListener("click", () => {
          document.querySelectorAll(".tab").forEach((b) => b.classList.remove("active"));
          btn.classList.add("active");
          const tab = btn.dataset.tab;
          $("mediaPanel").classList.toggle("hidden", tab !== "media");
          $("presentPanel").classList.toggle("hidden", tab !== "present");
        });
      });

      document.querySelectorAll("[data-media]").forEach((btn) => {
        btn.addEventListener("click", () => {
          vibrate(18);
          const action = btn.dataset.media;
          const payload = { action };
          if (currentSourceId && action !== "REFRESH" && action !== "TOGGLE_MUTE") {
            payload.sourceId = currentSourceId;
          }
          if (btn.dataset.delta) payload.deltaMs = Number(btn.dataset.delta);
          sendEnvelope("command", "media.command", payload);
        });
      });

      document.querySelectorAll("[data-pres]").forEach((btn) => {
        btn.addEventListener("click", () => {
          vibrate(25);
          sendEnvelope("command", "presentation.command", { action: btn.dataset.pres });
        });
      });

      document.querySelectorAll("[data-sys]").forEach((btn) => {
        btn.addEventListener("click", () => {
          vibrate(30);
          sendEnvelope("command", "system.command", { action: btn.dataset.sys });
        });
      });

      $("sourceSelect").addEventListener("change", (e) => {
        if (!e.target.value) return;
        sendEnvelope("command", "media.command", { action: "SELECT_SOURCE", sourceId: e.target.value });
      });

      $("seekBar").addEventListener("input", () => { seeking = true; $("posLabel").textContent = fmt(Number($("seekBar").value)); });
      $("seekBar").addEventListener("change", () => {
        seeking = false;
        sendEnvelope("command", "media.command", { action: "SEEK_TO", sourceId: currentSourceId, positionMs: Number($("seekBar").value) });
      });

      $("volSlider").addEventListener("input", () => { $("volLabel").textContent = `${$("volSlider").value}%`; });
      $("volSlider").addEventListener("change", () => {
        sendEnvelope("command", "media.command", { action: "SET_VOLUME", volume: Number($("volSlider").value) });
      });

      $("forgetBtn").addEventListener("click", () => {
        localStorage.removeItem(TOKEN_KEY);
        toast("Unpaired. Reloading…");
        setTimeout(() => location.reload(), 400);
      });

      function renderTimer() {
        const m = String(Math.floor(timerSec / 60)).padStart(2, "0");
        const s = String(timerSec % 60).padStart(2, "0");
        $("timerToggleBtn").textContent = `${m}:${s}`;
      }
      $("timerToggleBtn").addEventListener("click", () => {
        if (timerHandle) {
          clearInterval(timerHandle); timerHandle = null;
        } else {
          timerHandle = setInterval(() => { timerSec++; renderTimer(); }, 1000);
        }
      });
      $("timerResetBtn").addEventListener("click", () => {
        clearInterval(timerHandle); timerHandle = null; timerSec = 0;
        renderTimer();
      });

      $("deviceName").value = navigator.userAgent.includes("Android") ? "Android Browser" : "Web Remote";
      connect();
    })();
  </script>
</body>
</html>
"""#
}
