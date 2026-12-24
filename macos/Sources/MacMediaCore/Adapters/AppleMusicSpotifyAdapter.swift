import Foundation

/// Native AppleScript adapter for Spotify desktop and Apple Music.
public final class AppleMusicSpotifyAdapter: MediaAdapter, @unchecked Sendable {
    public let id = "native_music"
    public let name = "Spotify & Apple Music"
    public let capabilities = [
        "PLAY", "PAUSE", "PLAY_PAUSE",
        "NEXT_TRACK", "PREVIOUS_TRACK",
        "SEEK_TO", "SEEK_FORWARD", "SEEK_BACKWARD"
    ]

    public init() {}

    public var isAvailable: Bool {
        FileManager.default.fileExists(atPath: "/Applications/Spotify.app") ||
        FileManager.default.fileExists(atPath: "/System/Applications/Music.app")
    }

    public func capabilityInfo() -> AdapterCapabilityInfo {
        AdapterCapabilityInfo(
            id: id,
            name: name,
            available: isAvailable,
            capabilities: capabilities,
            note: "Direct AppleScript fallback for Spotify & Apple Music"
        )
    }

    public func fetchSources() -> [MediaSourceSnapshot] {
        var results: [MediaSourceSnapshot] = []
        if let spotify = queryApp(name: "Spotify", bundleId: "com.spotify.client", sourceId: "native:spotify") {
            results.append(spotify)
        }
        if let music = queryApp(name: "Music", bundleId: "com.apple.Music", sourceId: "native:music") {
            results.append(music)
        }
        return results
    }

    private func queryApp(name appName: String, bundleId: String, sourceId: String) -> MediaSourceSnapshot? {
        let script = """
        if application "\(appName)" is not running then return ""
        tell application "\(appName)"
            set st to player state as string
            if st is "stopped" then return ""
            set tr to name of current track
            set ar to artist of current track
            set al to album of current track
            set pos to player position
            set dur to duration of current track
            return st & "|||" & tr & "|||" & ar & "|||" & al & "|||" & (pos as string) & "|||" & (dur as string)
        end tell
        """
        let res = ShellRunner.run(executable: "/usr/bin/osascript", arguments: ["-e", script], timeout: 2.0)
        guard res.status == 0, !res.stdout.isEmpty else { return nil }
        let parts = res.stdout.components(separatedBy: "|||")
        guard parts.count >= 6 else { return nil }
        let state: MediaPlaybackState = parts[0].lowercased().contains("play") ? .playing : .paused
        let posSec = Double(parts[4].replacingOccurrences(of: ",", with: ".")) ?? 0
        var durRaw = Double(parts[5].replacingOccurrences(of: ",", with: ".")) ?? 0
        // Spotify reports duration in ms; Apple Music reports seconds.
        let durMs: Int64 = appName == "Spotify" ? Int64(durRaw) : Int64(durRaw * 1000)

        return MediaSourceSnapshot(
            id: sourceId,
            adapterId: id,
            appName: appName == "Music" ? "Apple Music" : appName,
            bundleId: bundleId,
            title: parts[1],
            artist: parts[2],
            album: parts[3],
            state: state,
            positionMs: max(0, Int64(posSec * 1000)),
            durationMs: durMs > 0 ? durMs : nil,
            capabilities: capabilities
        )
    }

    public func execute(_ command: MediaCommandRequest, targetSourceId: String?) -> Result<Void, AdapterError> {
        let appName = (targetSourceId == "native:music") ? "Music" : "Spotify"
        let cmdScript: String
        switch command.action {
        case "PLAY": cmdScript = "play"
        case "PAUSE": cmdScript = "pause"
        case "PLAY_PAUSE": cmdScript = "playpause"
        case "NEXT_TRACK": cmdScript = "next track"
        case "PREVIOUS_TRACK": cmdScript = "previous track"
        case "SEEK_TO":
            guard let posMs = command.positionMs else {
                return .failure(.unsupported("positionMs required"))
            }
            cmdScript = "set player position to \(max(0.0, Double(posMs) / 1000.0))"
        default:
            return .failure(.unsupported("Unsupported \(appName) action: \(command.action)"))
        }

        let res = ShellRunner.run(executable: "/usr/bin/osascript", arguments: ["-e", "tell application \"\(appName)\" to \(cmdScript)"], timeout: 2.5)
        return res.status == 0 ? .success(()) : .failure(.executionFailed(res.stderr))
    }
}
