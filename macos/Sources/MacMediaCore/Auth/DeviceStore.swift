import Foundation
import CryptoKit
import Security

public struct PairedDevice: Codable, Equatable, Identifiable, Sendable {
    public let id: String
    public let name: String
    public let type: String
    public let tokenHash: String
    public let pairedAt: Int64
    public var lastSeenAt: Int64

    public init(id: String, name: String, type: String, tokenHash: String, pairedAt: Int64, lastSeenAt: Int64) {
        self.id = id
        self.name = name
        self.type = type
        self.tokenHash = tokenHash
        self.pairedAt = pairedAt
        self.lastSeenAt = lastSeenAt
    }
}

public struct PairingCode: Equatable, Sendable {
    public let code: String
    public let expiresAt: Date

    public var isExpired: Bool { Date() >= expiresAt }
}

public enum PairingResult: Equatable, Sendable {
    case success(device: PairedDevice, rawToken: String)
    case invalidCode
    case expiredCode
    case rateLimited(retryAfterSeconds: Int)
}

public final class DeviceStore: @unchecked Sendable {
    private let lock = NSLock()
    private let storageURL: URL?
    private let codeTTLSeconds: TimeInterval
    private let maxFailedAttempts: Int
    private let lockoutSeconds: TimeInterval

    private var devices: [PairedDevice] = []
    private var activePairingCode: PairingCode?
    private var failedAttempts: Int = 0
    private var lockoutUntil: Date?

    public init(
        storageURL: URL? = DeviceStore.defaultStorageURL(),
        codeTTLSeconds: TimeInterval = 300,
        maxFailedAttempts: Int = 5,
        lockoutSeconds: TimeInterval = 60
    ) {
        self.storageURL = storageURL
        self.codeTTLSeconds = codeTTLSeconds
        self.maxFailedAttempts = maxFailedAttempts
        self.lockoutSeconds = lockoutSeconds
        self.load()
        _ = self.rotatePairingCode()
    }

    public static func defaultStorageURL() -> URL {
        let home = FileManager.default.homeDirectoryForCurrentUser
        return home
            .appendingPathComponent(".config", isDirectory: true)
            .appendingPathComponent("macmedia", isDirectory: true)
            .appendingPathComponent("devices.json", isDirectory: false)
    }

    public func currentPairingCode() -> PairingCode {
        lock.lock()
        defer { lock.unlock() }
        if let existing = activePairingCode, !existing.isExpired {
            return existing
        }
        return rotatePairingCodeLocked()
    }

    @discardableResult
    public func rotatePairingCode() -> PairingCode {
        lock.lock()
        defer { lock.unlock() }
        return rotatePairingCodeLocked()
    }

    private func rotatePairingCodeLocked() -> PairingCode {
        let codeValue = Self.generateSixDigitCode()
        let code = PairingCode(code: codeValue, expiresAt: Date().addingTimeInterval(codeTTLSeconds))
        activePairingCode = code
        return code
    }

    public func pair(code: String, deviceName: String, deviceType: String) -> PairingResult {
        lock.lock()
        defer { lock.unlock() }

        let now = Date()
        if let lockoutUntil, now < lockoutUntil {
            let remaining = max(1, Int(ceil(lockoutUntil.timeIntervalSince(now))))
            return .rateLimited(retryAfterSeconds: remaining)
        }

        guard let active = activePairingCode else {
            return .expiredCode
        }
        if now >= active.expiresAt {
            activePairingCode = nil
            return .expiredCode
        }
        guard Self.constantTimeEquals(active.code, code.trimmingCharacters(in: .whitespacesAndNewlines)) else {
            failedAttempts += 1
            if failedAttempts >= maxFailedAttempts {
                lockoutUntil = now.addingTimeInterval(lockoutSeconds)
                failedAttempts = 0
                return .rateLimited(retryAfterSeconds: Int(lockoutSeconds))
            }
            return .invalidCode
        }

        // One-time code consumed on successful pairing.
        failedAttempts = 0
        lockoutUntil = nil
        _ = rotatePairingCodeLocked()

        let rawToken = Self.generateToken()
        let hash = Self.sha256Hex(rawToken)
        let nowMs = Int64(now.timeIntervalSince1970 * 1000)
        let safeName = String(deviceName.trimmingCharacters(in: .whitespacesAndNewlines).prefix(80))
        let device = PairedDevice(
            id: UUID().uuidString,
            name: safeName.isEmpty ? "Unknown Device" : safeName,
            type: deviceType,
            tokenHash: hash,
            pairedAt: nowMs,
            lastSeenAt: nowMs
        )
        devices.append(device)
        saveLocked()
        return .success(device: device, rawToken: rawToken)
    }

    public func authenticate(token: String) -> PairedDevice? {
        lock.lock()
        defer { lock.unlock() }
        let hash = Self.sha256Hex(token)
        guard let idx = devices.firstIndex(where: { Self.constantTimeEquals($0.tokenHash, hash) }) else {
            return nil
        }
        devices[idx].lastSeenAt = Int64(Date().timeIntervalSince1970 * 1000)
        let updated = devices[idx]
        saveLocked()
        return updated
    }

    public func listDevices() -> [PairedDevice] {
        lock.lock()
        defer { lock.unlock() }
        return devices.sorted { $0.lastSeenAt > $1.lastSeenAt }
    }

    @discardableResult
    public func revoke(deviceId: String) -> Bool {
        lock.lock()
        defer { lock.unlock() }
        let before = devices.count
        devices.removeAll { $0.id == deviceId }
        if devices.count != before {
            saveLocked()
            return true
        }
        return false
    }

    private func load() {
        guard let url = storageURL, FileManager.default.fileExists(atPath: url.path) else { return }
        do {
            let data = try Data(contentsOf: url)
            devices = try JSONDecoder().decode([PairedDevice].self, from: data)
        } catch {
            devices = []
        }
    }

    private func saveLocked() {
        guard let url = storageURL else { return }
        let fm = FileManager.default
        do {
            try fm.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
            let encoder = JSONEncoder()
            encoder.outputFormatting = [.prettyPrinted, .sortedKeys]
            let data = try encoder.encode(devices)
            try data.write(to: url, options: .atomic)
            try fm.setAttributes([.posixPermissions: 0o600], ofItemAtPath: url.path)
        } catch {
            // Non-fatal in-memory operation; caller surfaces diagnostics via logs.
        }
    }

    public static func sha256Hex(_ input: String) -> String {
        let digest = SHA256.hash(data: Data(input.utf8))
        return digest.map { String(format: "%02x", $0) }.joined()
    }

    private static func generateSixDigitCode() -> String {
        var value: UInt32 = 0
        _ = SecRandomCopyBytes(kSecRandomDefault, MemoryLayout<UInt32>.size, &value)
        return String(format: "%06u", value % 1_000_000)
    }

    private static func generateToken() -> String {
        var bytes = [UInt8](repeating: 0, count: 32)
        _ = SecRandomCopyBytes(kSecRandomDefault, bytes.count, &bytes)
        return Data(bytes).base64EncodedString()
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
    }

    private static func constantTimeEquals(_ a: String, _ b: String) -> Bool {
        let ab = Array(a.utf8)
        let bb = Array(b.utf8)
        guard ab.count == bb.count else { return false }
        var diff: UInt8 = 0
        for i in 0..<ab.count {
            diff |= ab[i] ^ bb[i]
        }
        return diff == 0
    }
}
