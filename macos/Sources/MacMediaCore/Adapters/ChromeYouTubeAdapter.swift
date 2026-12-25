import Foundation

/// Tier-2 direct Google Chrome adapter for YouTube and YouTube Music tabs.
/// Allows picking and controlling a specific YouTube tab even if another app
/// owns macOS Now Playing. Requires Chrome menu:
///   View -> Developer -> Allow JavaScript from Apple Events
public final class ChromeYouTubeAdapter: MediaAdapter, @unchecked Sendable {
    public let id = "chrome_youtube"
    public let name = "Google Chrome (YouTube)"
    public let capabilities = [
        "PLAY", "PAUSE", "PLAY_PAUSE",
        "NEXT_TRACK", "PREVIOUS_TRACK",
        "SEEK_FORWARD", "SEEK_BACKWARD", "SEEK_TO",
        "SET_VOLUME", "MULTI_TAB"
    ]

    private let lock = NSLock()
    private var lastJsAllowed: Bool = true
    private var cachedTabs: [MediaSourceSnapshot] = []
    private var lastPollDate: Date = .distantPast

    public init() {}

    public var isAvailable: Bool {
        FileManager.default.fileExists(atPath: "/Applications/Google Chrome.app")
    }

    public var isJavaScriptFromAppleEventsEnabled: Bool {
        lock.lock()
        defer { lock.unlock() }
        return lastJsAllowed
    }

    public func capabilityInfo() -> AdapterCapabilityInfo {
        let note: String
        if !isAvailable {
            note = "Google Chrome not installed"
        } else if !isJavaScriptFromAppleEventsEnabled {
            note = "Optional: Enable Chrome → View → Developer → Allow JavaScript from Apple Events"
        } else {
            note = "Multi-tab YouTube & YouTube Music targeting ready"
        }
        return AdapterCapabilityInfo(
            id: id,
            name: name,
            available: isAvailable && isJavaScriptFromAppleEventsEnabled,
            capabilities: capabilities,
            note: note
        )
    }

    public func fetchSources() -> [MediaSourceSnapshot] {
        guard isAvailable else { return [] }

        lock.lock()
        if Date().timeIntervalSince(lastPollDate) < 1.2 && !cachedTabs.isEmpty {
            let copy = cachedTabs
            lock.unlock()
            return copy
        }
        lock.unlock()

        let script = #"""
        if application "Google Chrome" is not running then return "[]"
        set outLines to {}
        tell application "Google Chrome"
            set winCount to count of windows
            repeat with w from 1 to winCount
                set tabCount to count of tabs of window w
                repeat with t from 1 to tabCount
                    set aTab to tab t of window w
                    set u to URL of aTab
                    if u contains "youtube.com/watch" or u contains "youtube.com/shorts" or u contains "music.youtube.com" then
                        try
                            set jsRes to execute aTab javascript "(function(){const v=document.querySelector('video');const t=(document.title||'').replace(/ - YouTube( Music)?$/,'');const ch=document.querySelector('#owner #channel-name a, .ytmusic-player-bar .byline a')?.textContent?.trim()||'';if(!v){return JSON.stringify({hasVideo:false,title:t,artist:ch,paused:true,pos:0,dur:0});}return JSON.stringify({hasVideo:true,title:t,artist:ch,paused:v.paused,pos:Math.floor((v.currentTime||0)*1000),dur:isFinite(v.duration)?Math.floor(v.duration*1000):0});})()"
                            set end of outLines to (w as string) & ":::" & (t as string) & ":::" & u & ":::" & jsRes
                        on error errMsg
                            if errMsg contains "JavaScript through AppleScript is turned off" then
                                return "JS_DISABLED"
                            end if
                        end try
                    end if
                end repeat
            end repeat
        end tell
        set AppleScript's text item delimiters to linefeed
        return outLines as string
        """#

        let result = ShellRunner.run(executable: "/usr/bin/osascript", arguments: ["-e", script], timeout: 3.0)
        if result.stdout == "JS_DISABLED" || result.stderr.contains("JavaScript through AppleScript is turned off") {
            lock.lock()
            lastJsAllowed = false
            cachedTabs = []
            lastPollDate = Date()
            lock.unlock()
            return []
        }

        if result.status != 0 || result.stdout.isEmpty || result.stdout == "[]" {
            lock.lock()
            cachedTabs = []
            lastPollDate = Date()
            lock.unlock()
            return []
        }

        lock.lock()
        lastJsAllowed = true
        lock.unlock()

        var sources: [MediaSourceSnapshot] = []
        for line in result.stdout.components(separatedBy: .newlines) {
            let parts = line.components(separatedBy: ":::")
            guard parts.count >= 4,
                  let winIdx = Int(parts[0]),
                  let tabIdx = Int(parts[1]) else { continue }
            let url = parts[2]
            let jsonPart = parts[3...].joined(separator: ":::")
            guard let data = jsonPart.data(using: .utf8),
                  let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { continue }
            let title = (obj["title"] as? String) ?? "YouTube"
            let artist = obj["artist"] as? String
            let paused = (obj["paused"] as? Bool) ?? true
            let pos = (obj["pos"] as? NSNumber)?.int64Value
            let dur = (obj["dur"] as? NSNumber)?.int64Value
            let isMusic = url.contains("music.youtube.com")

            sources.append(MediaSourceSnapshot(
                id: "chrome_yt:\(winIdx):\(tabIdx)",
                adapterId: id,
                appName: isMusic ? "YouTube Music (Chrome)" : "YouTube (Chrome)",
                bundleId: "com.google.Chrome",
                tabUrl: url,
                title: title.isEmpty ? "YouTube" : title,
                artist: (artist?.isEmpty == false) ? artist : (isMusic ? "YouTube Music" : "YouTube"),
                state: paused ? .paused : .playing,
                positionMs: pos,
                durationMs: (dur ?? 0) > 0 ? dur : nil,
                capabilities: ["PLAY", "PAUSE", "PLAY_PAUSE", "NEXT_TRACK", "PREVIOUS_TRACK", "SEEK_FORWARD", "SEEK_BACKWARD", "SEEK_TO", "SET_VOLUME"]
            ))
        }

        lock.lock()
        cachedTabs = sources
        lastPollDate = Date()
        lock.unlock()
        return sources
    }

    public func execute(_ command: MediaCommandRequest, targetSourceId: String?) -> Result<Void, AdapterError> {
        execute(command, targetSourceId: targetSourceId, preferredTitle: nil)
    }

    public func execute(_ command: MediaCommandRequest, targetSourceId: String?, preferredTitle: String?) -> Result<Void, AdapterError> {
        guard isAvailable else {
            return .failure(.unavailable("Google Chrome is not installed"))
        }

        let target = Self.parseTabTarget(from: targetSourceId)
        let js: String
        switch command.action {
        case "PLAY":
            js = "(function(){const v=document.querySelector('video');if(v){v.play();return 'OK';}return 'NO_OP';})()"
        case "PAUSE":
            js = "(function(){const v=document.querySelector('video');if(v){v.pause();return 'OK';}return 'NO_OP';})()"
        case "PLAY_PAUSE":
            js = "(function(){const v=document.querySelector('video');if(v){if(v.paused)v.play();else v.pause();return 'OK';}return 'NO_OP';})()"
        case "NEXT_TRACK":
            js = "(function(){const sels=['ytmusic-player-bar tp-yt-paper-icon-button.next-button','ytmusic-player-bar .next-button','.next-button','.ytp-next-button'];for(const s of sels){const b=document.querySelector(s);if(b&&!b.disabled&&b.getAttribute('aria-disabled')!=='true'&&b.getBoundingClientRect().width>0){b.click();return 'CLICKED';}}if(location.hostname==='www.youtube.com'||location.hostname==='youtube.com'){const p=document.querySelector('#movie_player')||document;p.dispatchEvent(new KeyboardEvent('keydown',{key:'N',code:'KeyN',shiftKey:true,keyCode:78,which:78,bubbles:true,cancelable:true}));return 'CLICKED';}return 'NO_BUTTON';})()"
        case "PREVIOUS_TRACK":
            js = "(function(){const sels=['ytmusic-player-bar tp-yt-paper-icon-button.previous-button','ytmusic-player-bar .previous-button','.previous-button','.ytp-prev-button'];for(const s of sels){const b=document.querySelector(s);if(b&&!b.disabled&&b.getAttribute('aria-disabled')!=='true'&&b.getBoundingClientRect().width>0){b.click();return 'CLICKED';}}const v=document.querySelector('video');if(v&&v.currentTime>3){v.currentTime=0;return 'RESTARTED';}if(location.hostname==='www.youtube.com'||location.hostname==='youtube.com'){const p=document.querySelector('#movie_player')||document;p.dispatchEvent(new KeyboardEvent('keydown',{key:'P',code:'KeyP',shiftKey:true,keyCode:80,which:80,bubbles:true,cancelable:true}));return 'CLICKED';}return 'NO_BUTTON';})()"
        case "SEEK_FORWARD":
            let sec = Double(command.deltaMs ?? 10_000) / 1000.0
            js = "(function(){const v=document.querySelector('video');if(v){v.currentTime=Math.min((v.duration||1e9),v.currentTime+\(sec));return 'OK';}return 'NO_OP';})()"
        case "SEEK_BACKWARD":
            let sec = Double(command.deltaMs ?? 10_000) / 1000.0
            js = "(function(){const v=document.querySelector('video');if(v){v.currentTime=Math.max(0,v.currentTime-\(sec));return 'OK';}return 'NO_OP';})()"
        case "SEEK_TO":
            guard let posMs = command.positionMs else {
                return .failure(.unsupported("positionMs required for SEEK_TO"))
            }
            let sec = max(0.0, Double(posMs) / 1000.0)
            js = "(function(){const v=document.querySelector('video');if(v){v.currentTime=\(sec);return 'OK';}return 'NO_OP';})()"
        case "SET_VOLUME":
            guard let vol = command.volume else {
                return .failure(.unsupported("volume required for SET_VOLUME"))
            }
            let normalized = max(0.0, min(1.0, Double(vol) / 100.0))
            js = "(function(){const v=document.querySelector('video');if(v){v.volume=\(normalized);return 'OK';}return 'NO_OP';})()"
        default:
            return .failure(.unsupported("Unsupported Chrome YouTube action: \(command.action)"))
        }

        let escapedJS = js.replacingOccurrences(of: "\\", with: "\\\\").replacingOccurrences(of: "\"", with: "\\\"")
        let escapedTitle = (preferredTitle ?? "")
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "\\", with: "\\\\")
            .replacingOccurrences(of: "\"", with: "\\\"")
        let script: String
        if let (w, t) = target {
            script = """
            tell application "Google Chrome"
                if (count of windows) >= \(w) and (count of tabs of window \(w)) >= \(t) then
                    set r to execute tab \(t) of window \(w) javascript "\(escapedJS)"
                    return r as string
                end if
                return "NOT_FOUND"
            end tell
            """
        } else {
            // Prefer: (1) tab matching active title from media-control, (2) actively playing tab, (3) first YouTube tab.
            script = """
            tell application "Google Chrome"
                set desiredTitle to "\(escapedTitle)"
                set titleMatch to missing value
                set playingTab to missing value
                set firstTab to missing value
                repeat with w in windows
                    repeat with t in tabs of w
                        set u to URL of t
                        if u contains "youtube.com/watch" or u contains "youtube.com/shorts" or u contains "music.youtube.com" then
                            if firstTab is missing value then set firstTab to t
                            if desiredTitle is not "" then
                                set tabTitle to title of t
                                if tabTitle contains desiredTitle then set titleMatch to t
                            end if
                            try
                                set isPlaying to execute t javascript "(function(){const v=document.querySelector('video');return v&&!v.paused?'YES':'NO';})()"
                                if isPlaying is "YES" and playingTab is missing value then set playingTab to t
                            end try
                        end if
                    end repeat
                end repeat
                set chosen to titleMatch
                if chosen is missing value then set chosen to playingTab
                if chosen is missing value then set chosen to firstTab
                if chosen is missing value then return "NOT_FOUND"
                set r to execute chosen javascript "\(escapedJS)"
                return r as string
            end tell
            """
        }

        let result = ShellRunner.run(executable: "/usr/bin/osascript", arguments: ["-e", script], timeout: 3.0)
        if result.stderr.contains("JavaScript through AppleScript is turned off") {
            lock.lock()
            lastJsAllowed = false
            lock.unlock()
            return .failure(.permissionRequired(
                "Chrome JavaScript from Apple Events is disabled",
                hint: "In Chrome menu bar: View -> Developer -> Allow JavaScript from Apple Events"
            ))
        }
        if result.stdout == "NOT_FOUND" || result.stdout == "NO_BUTTON" || result.stdout == "NO_OP" {
            return .failure(.sourceNotFound("Chrome YouTube target could not execute \(command.action) (\(result.stdout))"))
        }
        if result.status == 0 {
            lock.lock()
            lastPollDate = .distantPast
            lock.unlock()
            return .success(())
        }
        return .failure(.executionFailed(result.stderr))
    }

    public static func parseTabTarget(from sourceId: String?) -> (Int, Int)? {
        guard let sourceId, sourceId.hasPrefix("chrome_yt:") else { return nil }
        let parts = sourceId.split(separator: ":")
        guard parts.count == 3, let w = Int(parts[1]), let t = Int(parts[2]) else { return nil }
        return (w, t)
    }
}
