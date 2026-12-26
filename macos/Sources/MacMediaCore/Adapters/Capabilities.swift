import Foundation

public enum MediaPlaybackState: String, Codable, Equatable, Sendable {
    case playing
    case paused
    case stopped
    case unknown
}

public struct MediaSourceSnapshot: Codable, Equatable, Sendable {
    public let id: String
    public let adapterId: String
    public let appName: String
    public let bundleId: String?
    public let tabUrl: String?
    public let title: String
    public let artist: String?
    public let album: String?
    public let artworkBase64: String?
    public let artworkMimeType: String?
    public let state: MediaPlaybackState
    public let positionMs: Int64?
    public let durationMs: Int64?
    public let capabilities: [String]

    public init(
        id: String,
        adapterId: String,
        appName: String,
        bundleId: String? = nil,
        tabUrl: String? = nil,
        title: String,
        artist: String? = nil,
        album: String? = nil,
        artworkBase64: String? = nil,
        artworkMimeType: String? = nil,
        state: MediaPlaybackState,
        positionMs: Int64? = nil,
        durationMs: Int64? = nil,
        capabilities: [String]
    ) {
        self.id = id
        self.adapterId = adapterId
        self.appName = appName
        self.bundleId = bundleId
        self.tabUrl = tabUrl
        self.title = title
        self.artist = artist
        self.album = album
        self.artworkBase64 = artworkBase64
        self.artworkMimeType = artworkMimeType
        self.state = state
        self.positionMs = positionMs
        self.durationMs = durationMs
        self.capabilities = capabilities
    }
}

public struct MediaStateSnapshot: Codable, Equatable, Sendable {
    public let activeSourceId: String?
    public let selectedSourceId: String?
    public let systemVolume: Int
    public let muted: Bool
    public let sources: [MediaSourceSnapshot]

    public init(
        activeSourceId: String?,
        selectedSourceId: String?,
        systemVolume: Int,
        muted: Bool,
        sources: [MediaSourceSnapshot]
    ) {
        self.activeSourceId = activeSourceId
        self.selectedSourceId = selectedSourceId
        self.systemVolume = systemVolume
        self.muted = muted
        self.sources = sources
    }
}

public struct AdapterCapabilityInfo: Codable, Equatable, Sendable {
    public let id: String
    public let name: String
    public let available: Bool
    public let capabilities: [String]
    public let note: String?

    public init(id: String, name: String, available: Bool, capabilities: [String], note: String? = nil) {
        self.id = id
        self.name = name
        self.available = available
        self.capabilities = capabilities
        self.note = note
    }
}

public struct PermissionSnapshot: Codable, Equatable, Sendable {
    public let accessibility: Bool
    public let chromeJavaScript: Bool
    public let mediaControlCli: Bool
    public let automation: Bool?
    public let screenRecording: Bool?

    public init(accessibility: Bool, chromeJavaScript: Bool, mediaControlCli: Bool, automation: Bool? = nil, screenRecording: Bool? = nil) {
        self.accessibility = accessibility
        self.chromeJavaScript = chromeJavaScript
        self.mediaControlCli = mediaControlCli
        self.automation = automation
        self.screenRecording = screenRecording
    }
}

public struct CapabilitiesSnapshot: Codable, Equatable, Sendable {
    public let serverName: String
    public let serverVersion: String
    public let osVersion: String
    public let protocolVersion: Int
    public let mediaAdapters: [AdapterCapabilityInfo]
    public let presentationAdapters: [AdapterCapabilityInfo]
    public let systemCapabilities: [String]
    public let permissions: PermissionSnapshot

    public init(
        serverName: String,
        serverVersion: String = MacMediaProtocol.serverVersion,
        osVersion: String = ProcessInfo.processInfo.operatingSystemVersionString,
        protocolVersion: Int = MacMediaProtocol.version,
        mediaAdapters: [AdapterCapabilityInfo],
        presentationAdapters: [AdapterCapabilityInfo],
        systemCapabilities: [String],
        permissions: PermissionSnapshot
    ) {
        self.serverName = serverName
        self.serverVersion = serverVersion
        self.osVersion = osVersion
        self.protocolVersion = protocolVersion
        self.mediaAdapters = mediaAdapters
        self.presentationAdapters = presentationAdapters
        self.systemCapabilities = systemCapabilities
        self.permissions = permissions
    }
}

public struct PresentationStateSnapshot: Codable, Equatable, Sendable {
    public let activeApp: String?
    public let activeTitle: String?
    public let adapterId: String
    public let inSlideshow: Bool?
    public let currentSlide: Int?
    public let totalSlides: Int?
    public let notes: String?
    public let notesStatus: String?
    public let previewBase64: String?
    public let nextPreviewBase64: String?
    public let previewStatus: String?
    public let capabilities: [String]

    public init(
        activeApp: String?,
        activeTitle: String?,
        adapterId: String,
        inSlideshow: Bool? = nil,
        currentSlide: Int? = nil,
        totalSlides: Int? = nil,
        notes: String? = nil,
        notesStatus: String? = nil,
        previewBase64: String? = nil,
        nextPreviewBase64: String? = nil,
        previewStatus: String? = nil,
        capabilities: [String]
    ) {
        self.activeApp = activeApp
        self.activeTitle = activeTitle
        self.adapterId = adapterId
        self.inSlideshow = inSlideshow
        self.currentSlide = currentSlide
        self.totalSlides = totalSlides
        self.notes = notes
        self.notesStatus = notesStatus
        self.previewBase64 = previewBase64
        self.nextPreviewBase64 = nextPreviewBase64
        self.previewStatus = previewStatus
        self.capabilities = capabilities
    }
}

public struct MediaCommandRequest: Sendable {
    public let action: String
    public let sourceId: String?
    public let positionMs: Int64?
    public let deltaMs: Int64?
    public let volume: Int?

    public init(action: String, sourceId: String? = nil, positionMs: Int64? = nil, deltaMs: Int64? = nil, volume: Int? = nil) {
        self.action = action.uppercased()
        self.sourceId = sourceId
        self.positionMs = positionMs
        self.deltaMs = deltaMs
        self.volume = volume
    }
}

public enum AdapterError: Error, Equatable, Sendable {
    case unavailable(String)
    case permissionRequired(String, hint: String)
    case sourceNotFound(String)
    case unsupported(String)
    case executionFailed(String)
}

public protocol MediaAdapter: AnyObject, Sendable {
    var id: String { get }
    var name: String { get }
    var capabilities: [String] { get }
    var isAvailable: Bool { get }
    func capabilityInfo() -> AdapterCapabilityInfo
    func fetchSources() -> [MediaSourceSnapshot]
    func execute(_ command: MediaCommandRequest, targetSourceId: String?) -> Result<Void, AdapterError>
}

public enum ShellRunner {
    @discardableResult
    public static func run(
        executable: String,
        arguments: [String] = [],
        environment: [String: String]? = nil,
        timeout: TimeInterval = 4.0
    ) -> (status: Int32, stdout: String, stderr: String) {
        let process = Process()
        process.executableURL = URL(fileURLWithPath: executable)
        process.arguments = arguments
        if let environment {
            var merged = ProcessInfo.processInfo.environment
            for (k, v) in environment { merged[k] = v }
            process.environment = merged
        }

        let outPipe = Pipe()
        let errPipe = Pipe()
        process.standardOutput = outPipe
        process.standardError = errPipe

        do {
            try process.run()
        } catch {
            return (-1, "", error.localizedDescription)
        }

        let deadline = Date().addingTimeInterval(timeout)
        while process.isRunning && Date() < deadline {
            Thread.sleep(forTimeInterval: 0.02)
        }
        if process.isRunning {
            process.terminate()
            return (-2, "", "Timed out after \(timeout)s")
        }

        let outData = outPipe.fileHandleForReading.readDataToEndOfFile()
        let errData = errPipe.fileHandleForReading.readDataToEndOfFile()
        return (
            process.terminationStatus,
            String(decoding: outData, as: UTF8.self).trimmingCharacters(in: .whitespacesAndNewlines),
            String(decoding: errData, as: UTF8.self).trimmingCharacters(in: .whitespacesAndNewlines)
        )
    }

    public static func findBinary(named name: String) -> String? {
        let candidates = [
            "/opt/homebrew/bin/\(name)",
            "/usr/local/bin/\(name)",
            "/usr/bin/\(name)"
        ]
        let fm = FileManager.default
        for path in candidates where fm.isExecutableFile(atPath: path) {
            return path
        }
        let which = run(executable: "/usr/bin/which", arguments: [name])
        if which.status == 0 && !which.stdout.isEmpty {
            return which.stdout.components(separatedBy: .newlines).first
        }
        return nil
    }
}
