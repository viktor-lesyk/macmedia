import Foundation
import AppKit
import SwiftUI
import MacMediaCore

@MainActor
public final class AppController: ObservableObject {
    @Published public var isRunning: Bool = false
    @Published public var connectedClients: Int = 0
    @Published public var pairingCode: String = "------"
    @Published public var pairingExpiresAt: Date = Date()
    @Published public var pairedDevices: [PairedDevice] = []
    @Published public var interfaces: [(label: String, address: String)] = []
    @Published public var selectedAddress: String = "127.0.0.1"
    @Published public var permissions: PermissionSnapshot = PermissionSnapshot(accessibility: false, chromeJavaScript: false, mediaControlCli: false)
    @Published public var activeTrackSummary: String = "No active media"
    @Published public var allowLegacyInsecure: Bool
    @Published public var logs: [String] = []

    public let loginItem = LoginItemManager()
    public let updater = UpdateManager()
    public let serverName: String
    public let wsPort: UInt16 = MacMediaProtocol.defaultWebSocketPort
    public let wssPort: UInt16 = MacMediaProtocol.defaultWSSPort
    public let httpPort: UInt16 = MacMediaProtocol.defaultHTTPPort

    private static let allowLegacyDefaultsKey = "macmedia.allowLegacyInsecure"
    private let tlsIdentity: TLSIdentity?
    private let deviceStore: DeviceStore
    private let media: MediaAggregator
    private let presentation: PresentationAdapter
    private let system: SystemAdapter
    private var router: CommandRouter?
    private var server: NetworkServer?
    private var presentationWatcher: PresentationWatcher?

    private final class PresentationWatcher: @unchecked Sendable {
        private struct Signature: Equatable {
            let adapterId: String
            let activeApp: String?
            let activeTitle: String?
            let inSlideshow: Bool?
            let currentSlide: Int?
            let totalSlides: Int?
            let notes: String?
        }

        private let presentation: PresentationAdapter
        private let server: NetworkServer
        private let queue = DispatchQueue(label: "io.macmedia.presentation-watch", qos: .utility)
        private let lock = NSLock()
        private var timer: DispatchSourceTimer?
        private var lastSignature: Signature?
        private var isPolling = false

        init(presentation: PresentationAdapter, server: NetworkServer) {
            self.presentation = presentation
            self.server = server
        }

        func start() {
            stop()
            let t = DispatchSource.makeTimerSource(queue: queue)
            t.schedule(deadline: .now() + 1.5, repeating: 1.5)
            t.setEventHandler { [weak self] in
                self?.pollIfNeeded()
            }
            lock.lock()
            timer = t
            lock.unlock()
            t.resume()
        }

        func stop() {
            lock.lock()
            let currentTimer = timer
            timer = nil
            lastSignature = nil
            lock.unlock()
            currentTimer?.cancel()
        }

        private func pollIfNeeded() {
            lock.lock()
            if isPolling {
                lock.unlock()
                return
            }
            guard server.hasAuthenticatedClients else {
                lock.unlock()
                return
            }
            isPolling = true
            lock.unlock()

            defer {
                lock.lock()
                isPolling = false
                lock.unlock()
            }

            let frontBundle = NSWorkspace.shared.frontmostApplication?.bundleIdentifier
            let watchedBundles: Set<String> = [
                "com.google.Chrome",
                "com.microsoft.Powerpoint",
                "com.apple.iWork.Keynote",
                "com.apple.Preview",
                "com.adobe.Reader",
                "org.libreoffice.script"
            ]
            let hasActiveNative = !NSRunningApplication.runningApplications(withBundleIdentifier: "com.microsoft.Powerpoint").isEmpty ||
                !NSRunningApplication.runningApplications(withBundleIdentifier: "com.apple.iWork.Keynote").isEmpty
            guard (frontBundle.map { watchedBundles.contains($0) } == true) || hasActiveNative else {
                return
            }

            let snap = presentation.currentState(includePreview: false)
            let sig = Signature(
                adapterId: snap.adapterId,
                activeApp: snap.activeApp,
                activeTitle: snap.activeTitle,
                inSlideshow: snap.inSlideshow,
                currentSlide: snap.currentSlide,
                totalSlides: snap.totalSlides,
                notes: snap.notes
            )
            lock.lock()
            let changed = (sig != lastSignature)
            if changed {
                lastSignature = sig
            }
            lock.unlock()

            guard changed, let obj = try? snap.toJSONObject() else { return }
            server.broadcast(event: .event(type: "presentation.state", payload: obj))
        }
    }

    public var isTLSAvailable: Bool { tlsIdentity != nil }
    public var tlsFingerprintShort: String? { tlsIdentity?.shortFingerprint }

    public init() {
        self.serverName = Host.current().localizedName ?? "MacBook"
        let savedLegacy = UserDefaults.standard.object(forKey: Self.allowLegacyDefaultsKey) as? Bool ?? true
        self.allowLegacyInsecure = savedLegacy
        var tlsErrorLog: String?
        do {
            self.tlsIdentity = try TLSIdentityManager.loadOrCreate()
        } catch {
            self.tlsIdentity = nil
            tlsErrorLog = "TLS setup unavailable (falling back to ws://): \(error.localizedDescription)"
        }
        self.deviceStore = DeviceStore()
        self.media = MediaAggregator()
        self.presentation = PresentationAdapter()
        self.system = SystemAdapter()

        let builtRouter = CommandRouter(
            serverName: serverName,
            deviceStore: deviceStore,
            media: media,
            presentation: presentation,
            system: system,
            permissionsProvider: { [media] in
                PermissionsManager.snapshot(
                    mediaControlAvailable: media.mediaControl.isAvailable,
                    chromeJsEnabled: media.chromeYouTube.isJavaScriptFromAppleEventsEnabled
                )
            },
            onDevicesChanged: { [weak self] in
                Task { @MainActor in self?.refreshState() }
            }
        )
        self.router = builtRouter

        self.server = NetworkServer(
            serviceName: serverName,
            wsPort: wsPort,
            wssPort: wssPort,
            httpPort: httpPort,
            tlsIdentity: tlsIdentity,
            allowLegacyInsecure: savedLegacy,
            router: builtRouter,
            onLog: { [weak self] line in
                Task { @MainActor in self?.appendLog(line) }
            },
            onClientCountChanged: { [weak self] count in
                Task { @MainActor in self?.connectedClients = count }
            }
        )

        if let tlsErrorLog {
            appendLog(tlsErrorLog)
        } else if let fp = tlsIdentity?.shortFingerprint {
            appendLog("TLS ready (SHA-256 \(fp)…)")
        }

        media.setOnStateChanged { [weak self] snap in
            guard let self else { return }
            if let obj = try? snap.toJSONObject() {
                self.server?.broadcast(event: .event(type: "media.state", payload: obj))
            }
            Task { @MainActor in
                if let active = snap.sources.first(where: { $0.id == snap.activeSourceId }) ?? snap.sources.first {
                    let icon = active.state == .playing ? "▶" : "⏸"
                    self.activeTrackSummary = "\(icon) \(active.appName): \(active.title)"
                } else {
                    self.activeTrackSummary = "No active media"
                }
            }
        }

        refreshInterfaces()
        refreshState()
        startServer()
        Task { @MainActor in
            try? await Task.sleep(nanoseconds: 5_000_000_000)
            updater.checkForUpdates(silentIfUnavailable: true)
        }
    }

    public func startServer() {
        media.start()
        server?.start()
        if let server {
            let watcher = presentationWatcher ?? PresentationWatcher(presentation: presentation, server: server)
            presentationWatcher = watcher
            watcher.start()
        }
        isRunning = true
        appendLog("MacMedia v\(MacMediaProtocol.serverVersion) started")
    }

    public func stopServer() {
        presentationWatcher?.stop()
        server?.stop()
        media.stop()
        isRunning = false
        appendLog("MacMedia stopped")
    }

    public func rotatePairingCode() {
        let next = deviceStore.rotatePairingCode()
        pairingCode = next.code
        pairingExpiresAt = next.expiresAt
        appendLog("Generated new pairing code")
    }

    public func revokeDevice(_ id: String) {
        if deviceStore.revoke(deviceId: id) {
            server?.disconnectDevice(deviceId: id)
            appendLog("Revoked device \(id.prefix(8))")
            refreshState()
        }
    }

    public func refreshInterfaces() {
        let list = NetworkServer.localIPv4Addresses()
        interfaces = list
        if !list.contains(where: { $0.address == selectedAddress }), let first = list.first {
            selectedAddress = first.address
        }
    }

    public func refreshState() {
        let code = deviceStore.currentPairingCode()
        pairingCode = code.code
        pairingExpiresAt = code.expiresAt
        pairedDevices = deviceStore.listDevices()
        permissions = PermissionsManager.snapshot(
            mediaControlAvailable: media.mediaControl.isAvailable,
            chromeJsEnabled: media.chromeYouTube.isJavaScriptFromAppleEventsEnabled
        )
    }

    public func setAllowLegacyInsecure(_ enabled: Bool) {
        let effective = isTLSAvailable ? enabled : true
        allowLegacyInsecure = effective
        UserDefaults.standard.set(effective, forKey: Self.allowLegacyDefaultsKey)
        server?.setLegacyInsecureEnabled(effective)
    }

    public func androidPairingURI() -> String {
        let encodedName = serverName.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? "Mac"
        if let tlsIdentity {
            return "macmedia://pair?host=\(selectedAddress)&port=\(wssPort)&httpPort=\(httpPort)&code=\(pairingCode)&name=\(encodedName)&v=\(MacMediaProtocol.version)&tls=1&fp=\(tlsIdentity.fingerprintSHA256Hex)"
        }
        return "macmedia://pair?host=\(selectedAddress)&port=\(wsPort)&httpPort=\(httpPort)&code=\(pairingCode)&name=\(encodedName)&v=\(MacMediaProtocol.version)"
    }

    public func webRemoteURL() -> String {
        "http://\(selectedAddress):\(httpPort)/?code=\(pairingCode)&wsPort=\(wsPort)"
    }

    public func copyToClipboard(_ value: String, label: String = "Copied to clipboard") {
        NSPasteboard.general.clearContents()
        NSPasteboard.general.setString(value, forType: .string)
        appendLog(label)
    }

    public func requestAccessibilityPrompt() {
        _ = PermissionsManager.isAccessibilityTrusted(prompt: true)
        PermissionsManager.openAccessibilitySettings()
        refreshState()
    }

    public func requestScreenRecordingPrompt() {
        PermissionsManager.requestScreenRecording()
        refreshState()
    }

    public func appendLog(_ line: String) {
        let df = DateFormatter()
        df.dateFormat = "HH:mm:ss"
        logs.append("[\(df.string(from: Date()))] \(line)")
        if logs.count > 40 {
            logs.removeFirst(logs.count - 40)
        }
    }

    public func quit() {
        stopServer()
        NSApplication.shared.terminate(nil)
    }
}
