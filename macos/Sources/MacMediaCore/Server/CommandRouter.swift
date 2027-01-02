import Foundation

public struct ClientSessionState: Sendable {
    public var protocolNegotiated: Bool = false
    public var authenticatedDevice: PairedDevice?

    public var isAuthenticated: Bool { authenticatedDevice != nil }

    public init(protocolNegotiated: Bool = false, authenticatedDevice: PairedDevice? = nil) {
        self.protocolNegotiated = protocolNegotiated
        self.authenticatedDevice = authenticatedDevice
    }
}

public struct RoutedOutput: Sendable {
    public let responses: [Envelope]
    public let broadcastEvents: [Envelope]

    public init(responses: [Envelope], broadcastEvents: [Envelope] = []) {
        self.responses = responses
        self.broadcastEvents = broadcastEvents
    }
}

/// Platform-independent message router so auth, pairing, capability discovery,
/// media commands, and presentation commands are unit-testable without sockets.
public final class CommandRouter: @unchecked Sendable {
    private let serverName: String
    private let deviceStore: DeviceStore
    private let media: MediaAggregator
    private let presentation: PresentationAdapter
    private let system: SystemAdapter
    private let permissionsProvider: () -> PermissionSnapshot
    private let onDevicesChanged: () -> Void

    public init(
        serverName: String,
        deviceStore: DeviceStore,
        media: MediaAggregator,
        presentation: PresentationAdapter,
        system: SystemAdapter,
        permissionsProvider: @escaping () -> PermissionSnapshot,
        onDevicesChanged: @escaping () -> Void = {}
    ) {
        self.serverName = serverName
        self.deviceStore = deviceStore
        self.media = media
        self.presentation = presentation
        self.system = system
        self.permissionsProvider = permissionsProvider
        self.onDevicesChanged = onDevicesChanged
    }

    public func route(rawData: Data, session: inout ClientSessionState) -> RoutedOutput {
        let envelope: Envelope
        do {
            envelope = try Envelope.decode(from: rawData)
        } catch {
            return RoutedOutput(responses: [
                .errorResponse(replyTo: nil, type: "protocol.error", code: .invalidMessage, message: "Malformed JSON envelope: \(error.localizedDescription)")
            ])
        }

        guard envelope.v == MacMediaProtocol.version else {
            return RoutedOutput(responses: [
                .errorResponse(replyTo: envelope.id, type: envelope.type, code: .unsupportedVersion, message: "Unsupported protocol version \(envelope.v). Server speaks v\(MacMediaProtocol.version).")
            ])
        }

        let payload = envelope.payload ?? [:]

        switch envelope.type {
        case "system.ping":
            return RoutedOutput(responses: [
                Envelope(kind: .heartbeat, type: "system.pong", replyTo: envelope.id, status: "ok", payload: ["serverTs": .int(Int64(Date().timeIntervalSince1970 * 1000))])
            ])

        case "auth.hello":
            let versions = payload["protocolVersions"]?.arrayValue?.compactMap { $0.intValue } ?? []
            guard versions.contains(MacMediaProtocol.version) else {
                return RoutedOutput(responses: [
                    .errorResponse(replyTo: envelope.id, type: envelope.type, code: .unsupportedVersion, message: "Client does not support protocol v\(MacMediaProtocol.version).")
                ])
            }
            session.protocolNegotiated = true
            return RoutedOutput(responses: [
                .okResponse(replyTo: envelope.id, type: "auth.hello", payload: [
                    "protocolVersion": .int(Int64(MacMediaProtocol.version)),
                    "serverName": .string(serverName),
                    "serverVersion": .string(MacMediaProtocol.serverVersion),
                    "authRequired": .bool(true)
                ])
            ])

        case "auth.pair":
            guard let code = payload["code"]?.stringValue,
                  let deviceName = payload["deviceName"]?.stringValue else {
                return RoutedOutput(responses: [
                    .errorResponse(replyTo: envelope.id, type: envelope.type, code: .invalidMessage, message: "code and deviceName are required")
                ])
            }
            let deviceType = payload["deviceType"]?.stringValue ?? "android"
            switch deviceStore.pair(code: code, deviceName: deviceName, deviceType: deviceType) {
            case .success(let device, let rawToken):
                session.protocolNegotiated = true
                session.authenticatedDevice = device
                onDevicesChanged()
                let resp = Envelope.okResponse(replyTo: envelope.id, type: "auth.pair", payload: [
                    "deviceId": .string(device.id),
                    "token": .string(rawToken),
                    "serverName": .string(serverName),
                    "serverVersion": .string(MacMediaProtocol.serverVersion),
                    "protocolVersion": .int(Int64(MacMediaProtocol.version))
                ])
                return RoutedOutput(responses: [resp] + initialEvents())
            case .invalidCode:
                return RoutedOutput(responses: [
                    .errorResponse(replyTo: envelope.id, type: envelope.type, code: .pairingCodeInvalid, message: "Invalid pairing code", retryable: true)
                ])
            case .expiredCode:
                return RoutedOutput(responses: [
                    .errorResponse(replyTo: envelope.id, type: envelope.type, code: .pairingCodeExpired, message: "Pairing code expired. Check the Mac menu bar for a new code.", retryable: true)
                ])
            case .rateLimited(let seconds):
                return RoutedOutput(responses: [
                    .errorResponse(replyTo: envelope.id, type: envelope.type, code: .rateLimited, message: "Too many invalid attempts. Retry in \(seconds)s.", retryable: true)
                ])
            }

        case "auth.authenticate":
            guard let token = payload["token"]?.stringValue, !token.isEmpty else {
                return RoutedOutput(responses: [
                    .errorResponse(replyTo: envelope.id, type: envelope.type, code: .invalidMessage, message: "token is required")
                ])
            }
            guard let device = deviceStore.authenticate(token: token) else {
                return RoutedOutput(responses: [
                    .errorResponse(replyTo: envelope.id, type: envelope.type, code: .unauthorized, message: "Invalid or revoked device token", hint: "Re-pair using the 6-digit code in the Mac menu bar.")
                ])
            }
            session.protocolNegotiated = true
            session.authenticatedDevice = device
            onDevicesChanged()
            let resp = Envelope.okResponse(replyTo: envelope.id, type: "auth.authenticate", payload: [
                "deviceId": .string(device.id),
                "serverName": .string(serverName),
                "protocolVersion": .int(Int64(MacMediaProtocol.version))
            ])
            return RoutedOutput(responses: [resp] + initialEvents())

        default:
            break
        }

        // Everything below requires an authenticated device token.
        guard session.isAuthenticated else {
            return RoutedOutput(responses: [
                .errorResponse(replyTo: envelope.id, type: envelope.type, code: .unauthorized, message: "Authenticate or pair first.")
            ])
        }

        switch envelope.type {
        case "capabilities.get":
            return RoutedOutput(responses: [
                .okResponse(replyTo: envelope.id, type: "capabilities.get", payload: (try? buildCapabilities().toJSONObject()) ?? [:])
            ])

        case "media.command":
            guard let action = payload["action"]?.stringValue else {
                return RoutedOutput(responses: [
                    .errorResponse(replyTo: envelope.id, type: envelope.type, code: .invalidMessage, message: "action is required")
                ])
            }
            let req = MediaCommandRequest(
                action: action,
                sourceId: payload["sourceId"]?.stringValue,
                positionMs: payload["positionMs"]?.intValue.map { Int64($0) },
                deltaMs: payload["deltaMs"]?.intValue.map { Int64($0) },
                volume: payload["volume"]?.intValue
            )
            switch media.execute(req) {
            case .success(let snap):
                let snapObj = (try? snap.toJSONObject()) ?? [:]
                return RoutedOutput(
                    responses: [.okResponse(replyTo: envelope.id, type: "media.command", payload: snapObj)],
                    broadcastEvents: [.event(type: "media.state", payload: snapObj)]
                )
            case .failure(let err):
                return RoutedOutput(responses: [mapAdapterError(err, replyTo: envelope.id, type: envelope.type)])
            }

        case "presentation.command":
            guard let action = payload["action"]?.stringValue else {
                return RoutedOutput(responses: [
                    .errorResponse(replyTo: envelope.id, type: envelope.type, code: .invalidMessage, message: "action is required")
                ])
            }
            let shortcut = payload["shortcut"]?.objectValue
            let key = shortcut?["key"]?.stringValue
            let modifiers = shortcut?["modifiers"]?.arrayValue?.compactMap { $0.stringValue } ?? []
            let includePreview = payload["includePreview"]?.boolValue ?? false
            switch presentation.execute(action: action, shortcutKey: key, modifiers: modifiers) {
            case .success:
                let upperAction = action.uppercased()
                if upperAction == "START" || upperAction == "END" {
                    Thread.sleep(forTimeInterval: 0.55)
                } else if upperAction != "REFRESH" && upperAction != "TOGGLE_PREVIEW" {
                    Thread.sleep(forTimeInterval: 0.18)
                }
                let stateObj = (try? presentation.currentState(includePreview: includePreview).toJSONObject()) ?? [:]
                return RoutedOutput(
                    responses: [.okResponse(replyTo: envelope.id, type: "presentation.command", payload: stateObj)],
                    broadcastEvents: [.event(type: "presentation.state", payload: stateObj)]
                )
            case .failure(let err):
                return RoutedOutput(responses: [mapAdapterError(err, replyTo: envelope.id, type: envelope.type)])
            }

        case "system.command":
            guard let action = payload["action"]?.stringValue?.uppercased() else {
                return RoutedOutput(responses: [
                    .errorResponse(replyTo: envelope.id, type: envelope.type, code: .invalidMessage, message: "action is required")
                ])
            }
            let result: Result<Void, AdapterError>
            switch action {
            case "MOVE_CURSOR":
                let dx = Self.doubleValue(payload["dx"]) ?? 0
                let dy = Self.doubleValue(payload["dy"]) ?? 0
                switch SystemAdapter.moveCursor(dx: dx, dy: dy) {
                case .success:
                    return RoutedOutput(responses: [.okResponse(replyTo: envelope.id, type: "system.command")])
                case .failure(let err):
                    return RoutedOutput(responses: [mapAdapterError(err, replyTo: envelope.id, type: envelope.type)])
                }
            case "LEFT_CLICK":
                switch SystemAdapter.leftClick() {
                case .success:
                    return RoutedOutput(responses: [.okResponse(replyTo: envelope.id, type: "system.command")])
                case .failure(let err):
                    return RoutedOutput(responses: [mapAdapterError(err, replyTo: envelope.id, type: envelope.type)])
                }
            case "SET_VOLUME":
                result = system.setVolume(payload["volume"]?.intValue ?? 50)
            case "VOLUME_UP":
                result = system.adjustVolume(delta: 5)
            case "VOLUME_DOWN":
                result = system.adjustVolume(delta: -5)
            case "TOGGLE_MUTE":
                result = system.toggleMute()
            case "LOCK_SCREEN":
                result = system.lockScreen()
            case "SLEEP_DISPLAY":
                result = system.sleepDisplay()
            case "PRESS_KEY":
                if let keyName = payload["key"]?.stringValue, let code = SystemAdapter.keyCode(for: keyName) {
                    let mods = payload["modifiers"]?.arrayValue?.compactMap { $0.stringValue } ?? []
                    result = SystemAdapter.sendKey(keyCode: code, modifiers: SystemAdapter.modifierFlags(for: mods))
                } else {
                    result = .failure(.unsupported("Unknown key"))
                }
            default:
                result = .failure(.unsupported("Unknown system action: \(action)"))
            }
            switch result {
            case .success:
                let snapObj = (try? media.currentSnapshot().toJSONObject()) ?? [:]
                return RoutedOutput(
                    responses: [.okResponse(replyTo: envelope.id, type: "system.command", payload: snapObj)],
                    broadcastEvents: [.event(type: "media.state", payload: snapObj)]
                )
            case .failure(let err):
                return RoutedOutput(responses: [mapAdapterError(err, replyTo: envelope.id, type: envelope.type)])
            }

        default:
            return RoutedOutput(responses: [
                .errorResponse(replyTo: envelope.id, type: envelope.type, code: .unknownCommand, message: "Unknown message type: \(envelope.type)")
            ])
        }
    }

    public func buildCapabilities() -> CapabilitiesSnapshot {
        CapabilitiesSnapshot(
            serverName: serverName,
            mediaAdapters: media.adapterCapabilities(),
            presentationAdapters: presentation.supportedAdapters(),
            systemCapabilities: system.capabilities,
            permissions: permissionsProvider()
        )
    }

    private func initialEvents() -> [Envelope] {
        var events: [Envelope] = []
        if let capObj = try? buildCapabilities().toJSONObject() {
            events.append(.event(type: "capabilities.snapshot", payload: capObj))
        }
        if let mediaObj = try? media.currentSnapshot().toJSONObject() {
            events.append(.event(type: "media.state", payload: mediaObj))
        }
        if let presObj = try? presentation.currentState().toJSONObject() {
            events.append(.event(type: "presentation.state", payload: presObj))
        }
        return events
    }

    private func mapAdapterError(_ err: AdapterError, replyTo: String, type: String) -> Envelope {
        switch err {
        case .unavailable(let msg):
            return .errorResponse(replyTo: replyTo, type: type, code: .adapterUnavailable, message: msg)
        case .permissionRequired(let msg, let hint):
            return .errorResponse(replyTo: replyTo, type: type, code: .permissionRequired, message: msg, hint: hint)
        case .sourceNotFound(let msg):
            return .errorResponse(replyTo: replyTo, type: type, code: .sourceNotFound, message: msg)
        case .unsupported(let msg):
            return .errorResponse(replyTo: replyTo, type: type, code: .unknownCommand, message: msg)
        case .executionFailed(let msg):
            return .errorResponse(replyTo: replyTo, type: type, code: .internalError, message: msg)
        }
    }

    private static func doubleValue(_ value: JSONValue?) -> Double? {
        guard let value else { return nil }
        switch value {
        case .double(let d): return d
        case .int(let i): return Double(i)
        default: return nil
        }
    }
}
