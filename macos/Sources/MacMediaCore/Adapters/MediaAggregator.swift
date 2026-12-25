import Foundation

/// Coordinates all media adapters, maintains active/selected source state,
/// and throttles rapid event broadcasts.
public final class MediaAggregator: @unchecked Sendable {
    public let mediaControl: MediaControlAdapter
    public let chromeYouTube: ChromeYouTubeAdapter
    public let nativeMusic: AppleMusicSpotifyAdapter
    public let system: SystemAdapter

    private let lock = NSLock()
    private var selectedSourceId: String?
    private var onStateChanged: ((MediaStateSnapshot) -> Void)?
    private var lastEmit: Date = .distantPast
    private var cachedSources: [MediaSourceSnapshot] = []

    public init(
        mediaControl: MediaControlAdapter = MediaControlAdapter(),
        chromeYouTube: ChromeYouTubeAdapter = ChromeYouTubeAdapter(),
        nativeMusic: AppleMusicSpotifyAdapter = AppleMusicSpotifyAdapter(),
        system: SystemAdapter = SystemAdapter()
    ) {
        self.mediaControl = mediaControl
        self.chromeYouTube = chromeYouTube
        self.nativeMusic = nativeMusic
        self.system = system

        self.mediaControl.setOnChange { [weak self] in
            self?.emitIfDue(force: false)
        }
    }

    public func setOnStateChanged(_ handler: @escaping (MediaStateSnapshot) -> Void) {
        lock.lock()
        onStateChanged = handler
        lock.unlock()
    }

    public func start() {
        mediaControl.refreshBinary()
        mediaControl.startStreaming()
    }

    public func stop() {
        mediaControl.stopStreaming()
    }

    public func adapterCapabilities() -> [AdapterCapabilityInfo] {
        [
            mediaControl.capabilityInfo(),
            chromeYouTube.capabilityInfo(),
            nativeMusic.capabilityInfo()
        ]
    }

    public func currentSnapshot() -> MediaStateSnapshot {
        var sources: [MediaSourceSnapshot] = []
        sources.append(contentsOf: mediaControl.fetchSources())
        sources.append(contentsOf: chromeYouTube.fetchSources())

        // Avoid duplicate Spotify/Music entries when media-control already lists them.
        let existingBundles = Set(sources.compactMap { $0.bundleId })
        for native in nativeMusic.fetchSources() {
            if let bid = native.bundleId, !existingBundles.contains(bid) {
                sources.append(native)
            }
        }

        let vol = system.volumeState()

        lock.lock()
        cachedSources = sources
        let selected = selectedSourceId
        lock.unlock()

        return buildSnapshot(sources: sources, selected: selected, volume: vol.volume, muted: vol.muted)
    }

    /// Fast snapshot for volume/mute updates without re-running Chrome/Spotify AppleScripts.
    private func cachedVolumeSnapshot() -> MediaStateSnapshot {
        let vol = system.volumeState()
        lock.lock()
        let sources = cachedSources
        let selected = selectedSourceId
        lock.unlock()
        return buildSnapshot(sources: sources, selected: selected, volume: vol.volume, muted: vol.muted)
    }

    private func buildSnapshot(sources: [MediaSourceSnapshot], selected: String?, volume: Int, muted: Bool) -> MediaStateSnapshot {
        let activeId: String?
        if let selected, sources.contains(where: { $0.id == selected }) {
            activeId = selected
        } else if let playing = sources.first(where: { $0.state == .playing }) {
            activeId = playing.id
        } else {
            activeId = sources.first?.id
        }

        return MediaStateSnapshot(
            activeSourceId: activeId,
            selectedSourceId: selected,
            systemVolume: volume,
            muted: muted,
            sources: sources
        )
    }

    public func execute(_ command: MediaCommandRequest) -> Result<MediaStateSnapshot, AdapterError> {
        switch command.action {
        case "SELECT_SOURCE":
            lock.lock()
            selectedSourceId = command.sourceId
            lock.unlock()
            let snap = currentSnapshot()
            emitIfDue(force: true)
            return .success(snap)

        case "SET_VOLUME":
            guard let v = command.volume else { return .failure(.unsupported("volume required")) }
            if case .failure(let err) = system.setVolume(v) {
                return .failure(err)
            }
            return .success(cachedVolumeSnapshot())

        case "VOLUME_UP":
            if case .failure(let err) = system.adjustVolume(delta: 6) { return .failure(err) }
            return .success(cachedVolumeSnapshot())

        case "VOLUME_DOWN":
            if case .failure(let err) = system.adjustVolume(delta: -6) { return .failure(err) }
            return .success(cachedVolumeSnapshot())

        case "TOGGLE_MUTE":
            if case .failure(let err) = system.toggleMute() { return .failure(err) }
            return .success(cachedVolumeSnapshot())

        case "REFRESH":
            let snap = currentSnapshot()
            emitIfDue(force: true)
            return .success(snap)

        default:
            break
        }

        lock.lock()
        let targetId = command.sourceId ?? selectedSourceId
        let sourcesSnapshot = cachedSources
        lock.unlock()

        let activeSource = sourcesSnapshot.first(where: { $0.id == targetId }) ?? sourcesSnapshot.first
        let isTrackSkip = (command.action == "NEXT_TRACK" || command.action == "PREVIOUS_TRACK")
        let targetsChrome = (targetId?.contains("com.google.Chrome") == true) || (activeSource?.bundleId == "com.google.Chrome")

        let result: Result<Void, AdapterError>
        if let targetId, targetId.hasPrefix("chrome_yt:") {
            result = chromeYouTube.execute(command, targetSourceId: targetId, preferredTitle: activeSource?.title)
        } else if let targetId, targetId.hasPrefix("native:") {
            result = nativeMusic.execute(command, targetSourceId: targetId)
        } else if isTrackSkip && targetsChrome && chromeYouTube.isAvailable && chromeYouTube.isJavaScriptFromAppleEventsEnabled {
            // Chrome frequently ignores MediaRemote next/prev commands (or exits 0 silently) on YouTube tabs,
            // so prefer clicking the real enabled YouTube / YouTube Music button directly and fall back to media-control.
            let chromeAttempt = chromeYouTube.execute(command, targetSourceId: nil, preferredTitle: activeSource?.title)
            if case .success = chromeAttempt {
                result = chromeAttempt
            } else if mediaControl.isAvailable {
                result = mediaControl.execute(command, targetSourceId: targetId)
            } else {
                result = chromeAttempt
            }
        } else if mediaControl.isAvailable {
            let primary = mediaControl.execute(command, targetSourceId: targetId)
            if case .success = primary {
                result = primary
            } else if chromeYouTube.isAvailable {
                result = chromeYouTube.execute(command, targetSourceId: nil, preferredTitle: activeSource?.title)
            } else {
                result = primary
            }
        } else if chromeYouTube.isAvailable {
            result = chromeYouTube.execute(command, targetSourceId: nil, preferredTitle: activeSource?.title)
        } else {
            // Final blind fallback: fail honestly so UI shows clear hint.
            result = .failure(.unavailable("No media adapter available. Install media-control via Homebrew or enable Chrome Apple Events JS."))
        }

        switch result {
        case .success:
            if isTrackSkip {
                // Give YouTube / player a brief moment to swap track metadata before emitting refreshed state.
                Thread.sleep(forTimeInterval: 0.35)
            } else {
                Thread.sleep(forTimeInterval: 0.08)
            }
            let snap = currentSnapshot()
            emitIfDue(force: true)
            return .success(snap)
        case .failure(let error):
            return .failure(error)
        }
    }

    public func emitIfDue(force: Bool) {
        lock.lock()
        let now = Date()
        if !force && now.timeIntervalSince(lastEmit) < 0.25 {
            lock.unlock()
            return
        }
        lastEmit = now
        let handler = onStateChanged
        lock.unlock()

        guard let handler else { return }
        DispatchQueue.global(qos: .utility).async { [weak self] in
            guard let self else { return }
            handler(self.currentSnapshot())
        }
    }
}
