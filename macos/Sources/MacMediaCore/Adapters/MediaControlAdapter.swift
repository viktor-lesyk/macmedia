import Foundation

/// Tier-1 media adapter backed by `ungive/media-control` (Homebrew).
/// Works across macOS 13–15.4+ Sequoia and macOS Tahoe without disabling SIP
/// because `media-control` uses the entitled `/usr/bin/perl` MediaRemote adapter.
public final class MediaControlAdapter: MediaAdapter, @unchecked Sendable {
    public let id = "media_control"
    public let name = "macOS Now Playing (media-control)"
    public let capabilities = [
        "PLAY", "PAUSE", "PLAY_PAUSE", "STOP",
        "NEXT_TRACK", "PREVIOUS_TRACK",
        "SEEK_FORWARD", "SEEK_BACKWARD", "SEEK_TO",
        "METADATA", "ARTWORK", "EVENT_STREAM"
    ]

    private let lock = NSLock()
    private var binaryPath: String?
    private var streamProcess: Process?
    private var latestPayload: [String: Any] = [:]
    private var onChange: (() -> Void)?

    public init(onChange: (() -> Void)? = nil) {
        self.binaryPath = ShellRunner.findBinary(named: "media-control")
        self.onChange = onChange
    }

    public func setOnChange(_ callback: @escaping () -> Void) {
        lock.lock()
        onChange = callback
        lock.unlock()
    }

    public func refreshBinary() {
        lock.lock()
        binaryPath = ShellRunner.findBinary(named: "media-control")
        lock.unlock()
    }

    public var isAvailable: Bool {
        lock.lock()
        defer { lock.unlock() }
        return binaryPath != nil
    }

    public func capabilityInfo() -> AdapterCapabilityInfo {
        let available = isAvailable
        return AdapterCapabilityInfo(
            id: id,
            name: name,
            available: available,
            capabilities: capabilities,
            note: available ? "Event-driven Now Playing (Chrome YouTube, Spotify, Music, VLC)" : "Install via: brew install media-control"
        )
    }

    public func startStreaming() {
        lock.lock()
        guard streamProcess == nil, let bin = binaryPath else {
            lock.unlock()
            return
        }
        let process = Process()
        process.executableURL = URL(fileURLWithPath: bin)
        process.arguments = ["stream", "--micros"]
        let pipe = Pipe()
        process.standardOutput = pipe
        process.standardError = FileHandle.nullDevice
        streamProcess = process
        lock.unlock()

        var buffer = Data()
        pipe.fileHandleForReading.readabilityHandler = { [weak self] handle in
            let chunk = handle.availableData
            guard !chunk.isEmpty else { return }
            buffer.append(chunk)
            while let newlineIdx = buffer.firstIndex(of: 0x0A) {
                let lineData = Data(buffer[..<newlineIdx])
                buffer.removeSubrange(...newlineIdx)
                self?.handleStreamLine(lineData)
            }
        }

        process.terminationHandler = { [weak self] _ in
            pipe.fileHandleForReading.readabilityHandler = nil
            self?.lock.lock()
            self?.streamProcess = nil
            self?.lock.unlock()
        }

        do {
            try process.run()
        } catch {
            lock.lock()
            streamProcess = nil
            lock.unlock()
        }
    }

    public func stopStreaming() {
        lock.lock()
        let proc = streamProcess
        streamProcess = nil
        lock.unlock()
        proc?.terminate()
    }

    internal func handleStreamLine(_ lineData: Data) {
        guard !lineData.isEmpty,
              let json = try? JSONSerialization.jsonObject(with: lineData) as? [String: Any],
              let payload = json["payload"] as? [String: Any] else {
            return
        }
        let isDiff = (json["diff"] as? Bool) ?? false

        lock.lock()
        if !isDiff && payload.isEmpty {
            latestPayload = [:]
        } else if !isDiff {
            latestPayload = payload.filter { !($0.value is NSNull) }
        } else {
            for (k, v) in payload {
                if v is NSNull {
                    latestPayload.removeValue(forKey: k)
                } else {
                    latestPayload[k] = v
                }
            }
        }
        let cb = onChange
        lock.unlock()
        cb?()
    }

    public func fetchSources() -> [MediaSourceSnapshot] {
        guard let bin = binaryPath else { return [] }

        var payload: [String: Any]
        lock.lock()
        payload = latestPayload
        lock.unlock()

        if payload.isEmpty {
            let result = ShellRunner.run(executable: bin, arguments: ["get", "--micros"], timeout: 2.5)
            guard result.status == 0,
                  let data = result.stdout.data(using: .utf8),
                  let parsed = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
                return []
            }
            payload = parsed
            lock.lock()
            latestPayload = parsed
            lock.unlock()
        }

        guard let snapshot = Self.parseSnapshot(from: payload) else {
            return []
        }
        return [snapshot]
    }

    public static func parseSnapshot(from payload: [String: Any], nowEpochMicros: Int64 = Int64(Date().timeIntervalSince1970 * 1_000_000)) -> MediaSourceSnapshot? {
        let title = (payload["title"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let bundleId = payload["bundleIdentifier"] as? String
        if title.isEmpty && (bundleId == nil || bundleId?.isEmpty == true) {
            return nil
        }

        let playing = payload["playing"] as? Bool
        let state: MediaPlaybackState
        if let playing {
            state = playing ? .playing : .paused
        } else {
            state = .unknown
        }

        let artist = payload["artist"] as? String
        let album = payload["album"] as? String
        let rawArtwork = payload["artworkData"] as? String
        let artworkMime = payload["artworkMimeType"] as? String ?? "image/jpeg"
        // Cap inline base64 artwork (~250 KB) to avoid flooding WebSocket frames.
        let safeArtwork = (rawArtwork != nil && rawArtwork!.count <= 350_000) ? rawArtwork : nil

        let durationMs: Int64?
        if let dMicros = (payload["durationMicros"] as? NSNumber)?.int64Value, dMicros > 0 {
            durationMs = dMicros / 1000
        } else if let dSec = (payload["duration"] as? NSNumber)?.doubleValue, dSec > 0 {
            durationMs = Int64(dSec * 1000)
        } else {
            durationMs = nil
        }

        let positionMs: Int64?
        if let eMicros = (payload["elapsedTimeMicros"] as? NSNumber)?.int64Value {
            var posMicros = eMicros
            if playing == true, let tsMicros = (payload["timestampEpochMicros"] as? NSNumber)?.int64Value {
                let delta = max(0, nowEpochMicros - tsMicros)
                posMicros += delta
            }
            let rawPos = max(0, posMicros / 1000)
            if let durationMs {
                positionMs = min(rawPos, durationMs)
            } else {
                positionMs = rawPos
            }
        } else if let eSec = (payload["elapsedTime"] as? NSNumber)?.doubleValue {
            positionMs = max(0, Int64(eSec * 1000))
        } else {
            positionMs = nil
        }

        let friendlyApp = Self.friendlyAppName(for: bundleId)
        let sourceId = "nowplaying:\(bundleId ?? "system")"

        return MediaSourceSnapshot(
            id: sourceId,
            adapterId: "media_control",
            appName: friendlyApp,
            bundleId: bundleId,
            title: title.isEmpty ? "Playing" : title,
            artist: artist,
            album: album,
            artworkBase64: safeArtwork,
            artworkMimeType: safeArtwork != nil ? artworkMime : nil,
            state: state,
            positionMs: positionMs,
            durationMs: durationMs,
            capabilities: [
                "PLAY", "PAUSE", "PLAY_PAUSE", "STOP",
                "NEXT_TRACK", "PREVIOUS_TRACK",
                "SEEK_FORWARD", "SEEK_BACKWARD", "SEEK_TO"
            ]
        )
    }

    public func execute(_ command: MediaCommandRequest, targetSourceId: String?) -> Result<Void, AdapterError> {
        guard let bin = binaryPath else {
            return .failure(.unavailable("media-control not installed. Run: brew install media-control"))
        }

        let args: [String]
        switch command.action {
        case "PLAY":
            args = ["play"]
        case "PAUSE":
            args = ["pause"]
        case "PLAY_PAUSE":
            args = ["toggle-play-pause"]
        case "STOP":
            args = ["stop"]
        case "NEXT_TRACK":
            args = ["next-track"]
        case "PREVIOUS_TRACK":
            args = ["previous-track"]
        case "SEEK_TO":
            guard let posMs = command.positionMs else {
                return .failure(.unsupported("positionMs required for SEEK_TO"))
            }
            let seconds = max(0.0, Double(posMs) / 1000.0)
            args = ["seek", String(format: "%.2f", seconds)]
        case "SEEK_FORWARD":
            let delta = command.deltaMs ?? 15_000
            if let current = fetchSources().first?.positionMs {
                let target = max(0.0, Double(current + delta) / 1000.0)
                args = ["seek", String(format: "%.2f", target)]
            } else {
                args = ["skip-fifteen-seconds"]
            }
        case "SEEK_BACKWARD":
            let delta = command.deltaMs ?? 15_000
            if let current = fetchSources().first?.positionMs {
                let target = max(0.0, Double(max(0, current - delta)) / 1000.0)
                args = ["seek", String(format: "%.2f", target)]
            } else {
                args = ["go-back-fifteen-seconds"]
            }
        default:
            return .failure(.unsupported("Unsupported media-control action: \(command.action)"))
        }

        let result = ShellRunner.run(executable: bin, arguments: args, timeout: 3.0)
        if result.status == 0 {
            return .success(())
        }
        return .failure(.executionFailed(result.stderr.isEmpty ? "media-control exited \(result.status)" : result.stderr))
    }

    internal static func friendlyAppName(for bundleId: String?) -> String {
        guard let bundleId else { return "Now Playing" }
        if bundleId == "com.google.Chrome" || bundleId.hasPrefix("com.google.Chrome.") {
            return "Chrome"
        }
        if bundleId == "com.brave.Browser" || bundleId.hasPrefix("com.brave.Browser.") {
            return "Brave"
        }
        if bundleId == "com.microsoft.edgemac" || bundleId.hasPrefix("com.microsoft.edgemac.") {
            return "Edge"
        }
        if bundleId == "com.apple.Safari" || bundleId.hasPrefix("com.apple.Safari.") {
            return "Safari"
        }
        switch bundleId {
        case "company.thebrowser.Browser": return "Arc"
        case "com.spotify.client": return "Spotify"
        case "com.apple.Music": return "Apple Music"
        case "org.videolan.vlc": return "VLC"
        default:
            let last = bundleId.components(separatedBy: ".").last ?? bundleId
            if last.count >= 20 && last.allSatisfy({ $0.isASCII && ($0.isLetter || $0.isNumber) }) {
                return "Media"
            }
            return last.capitalized
        }
    }
}
