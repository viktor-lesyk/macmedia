import Foundation
import CryptoKit
import Security

public struct TLSIdentity: @unchecked Sendable {
    public let identity: SecIdentity
    public let certificate: SecCertificate
    /// Lowercase 64-character SHA-256 hex digest of the DER-encoded leaf certificate.
    public let fingerprintSHA256Hex: String

    public init(identity: SecIdentity, certificate: SecCertificate, fingerprintSHA256Hex: String) {
        self.identity = identity
        self.certificate = certificate
        self.fingerprintSHA256Hex = fingerprintSHA256Hex
    }

    public var shortFingerprint: String {
        let prefix = fingerprintSHA256Hex.prefix(12).uppercased()
        return stride(from: 0, to: prefix.count, by: 4).map { idx in
            let start = prefix.index(prefix.startIndex, offsetBy: idx)
            let end = prefix.index(start, offsetBy: min(4, prefix.count - idx))
            return String(prefix[start..<end])
        }.joined(separator: ":")
    }
}

public enum TLSIdentityError: Error, LocalizedError {
    case opensslUnavailable
    case generationFailed(String)
    case missingFiles
    case importFailed(OSStatus)
    case identityMissing
    case certificateMissing

    public var errorDescription: String? {
        switch self {
        case .opensslUnavailable:
            return "/usr/bin/openssl not found"
        case .generationFailed(let detail):
            return "TLS certificate generation failed: \(detail)"
        case .missingFiles:
            return "TLS identity files are missing"
        case .importFailed(let status):
            return "SecPKCS12Import failed (OSStatus \(status))"
        case .identityMissing:
            return "PKCS#12 bundle did not contain a SecIdentity"
        case .certificateMissing:
            return "Could not extract leaf SecCertificate from identity"
        }
    }
}

/// Generates and persists a local self-signed TLS identity (`tls-cert.pem`, `tls-identity.p12`,
/// and `tls-password`) under `~/.config/macmedia/` with `0600` permissions using `/usr/bin/openssl`.
/// Clients authenticate the server by pinning the leaf certificate SHA-256 fingerprint from the pairing QR.
public enum TLSIdentityManager {
    public static func defaultDirectoryURL() -> URL {
        FileManager.default.homeDirectoryForCurrentUser
            .appendingPathComponent(".config", isDirectory: true)
            .appendingPathComponent("macmedia", isDirectory: true)
    }

    public static func loadOrCreate(directoryURL: URL = defaultDirectoryURL()) throws -> TLSIdentity {
        let fm = FileManager.default
        try fm.createDirectory(at: directoryURL, withIntermediateDirectories: true)
        try? fm.setAttributes([.posixPermissions: 0o700], ofItemAtPath: directoryURL.path)

        let p12URL = directoryURL.appendingPathComponent("tls-identity.p12")
        let certURL = directoryURL.appendingPathComponent("tls-cert.pem")
        let passURL = directoryURL.appendingPathComponent("tls-password")
        let keyURL = directoryURL.appendingPathComponent("tls-key.pem")

        if fm.fileExists(atPath: p12URL.path),
           fm.fileExists(atPath: certURL.path),
           fm.fileExists(atPath: passURL.path) {
            do {
                return try loadIdentity(p12URL: p12URL, passURL: passURL)
            } catch {
                // Corrupt or unreadable identity — regenerate cleanly below.
                try? fm.removeItem(at: p12URL)
                try? fm.removeItem(at: certURL)
                try? fm.removeItem(at: passURL)
            }
        }

        guard fm.isExecutableFile(atPath: "/usr/bin/openssl") else {
            throw TLSIdentityError.opensslUnavailable
        }

        defer {
            // Never leave an extra copy of the unencrypted private key on disk.
            try? fm.removeItem(at: keyURL)
        }

        let password = generatePasswordHex()

        // macOS ships LibreSSL as /usr/bin/openssl, so omit OpenSSL-3-only flags such as `-legacy` / `-addext`.
        let reqResult = ShellRunner.run(
            executable: "/usr/bin/openssl",
            arguments: [
                "req", "-x509",
                "-newkey", "rsa:2048",
                "-sha256",
                "-days", "3650",
                "-nodes",
                "-keyout", keyURL.path,
                "-out", certURL.path,
                "-subj", "/CN=MacMedia Local"
            ],
            timeout: 15.0
        )
        guard reqResult.status == 0,
              fm.fileExists(atPath: keyURL.path),
              fm.fileExists(atPath: certURL.path) else {
            let detail = reqResult.stderr.isEmpty ? "exit \(reqResult.status)" : reqResult.stderr
            throw TLSIdentityError.generationFailed(detail)
        }
        try? fm.setAttributes([.posixPermissions: 0o600], ofItemAtPath: keyURL.path)
        try? fm.setAttributes([.posixPermissions: 0o600], ofItemAtPath: certURL.path)

        let p12Result = ShellRunner.run(
            executable: "/usr/bin/openssl",
            arguments: [
                "pkcs12", "-export",
                "-inkey", keyURL.path,
                "-in", certURL.path,
                "-out", p12URL.path,
                "-passout", "env:MACMEDIA_P12_PASS"
            ],
            environment: ["MACMEDIA_P12_PASS": password],
            timeout: 15.0
        )
        guard p12Result.status == 0, fm.fileExists(atPath: p12URL.path) else {
            let detail = p12Result.stderr.isEmpty ? "exit \(p12Result.status)" : p12Result.stderr
            throw TLSIdentityError.generationFailed(detail)
        }

        try Data(password.utf8).write(to: passURL, options: .atomic)
        try fm.setAttributes([.posixPermissions: 0o600], ofItemAtPath: p12URL.path)
        try fm.setAttributes([.posixPermissions: 0o600], ofItemAtPath: certURL.path)
        try fm.setAttributes([.posixPermissions: 0o600], ofItemAtPath: passURL.path)

        return try loadIdentity(p12URL: p12URL, passURL: passURL)
    }

    private static func loadIdentity(p12URL: URL, passURL: URL) throws -> TLSIdentity {
        let p12Data = try Data(contentsOf: p12URL)
        let password = String(decoding: try Data(contentsOf: passURL), as: UTF8.self)
            .trimmingCharacters(in: .whitespacesAndNewlines)

        var options: [String: Any] = [
            kSecImportExportPassphrase as String: password
        ]
        #if compiler(>=6.0)
        if #available(macOS 15.0, *) {
            options[kSecImportToMemoryOnly as String] = true
        }
        #endif

        var rawItems: CFArray?
        let status = SecPKCS12Import(p12Data as CFData, options as CFDictionary, &rawItems)
        guard status == errSecSuccess else {
            throw TLSIdentityError.importFailed(status)
        }
        guard let items = rawItems as? [[String: Any]],
              let first = items.first,
              let identityObj = first[kSecImportItemIdentity as String] else {
            throw TLSIdentityError.identityMissing
        }
        let cfObj = identityObj as CFTypeRef
        guard CFGetTypeID(cfObj) == SecIdentityGetTypeID() else {
            throw TLSIdentityError.identityMissing
        }
        let secIdentity = unsafeBitCast(cfObj, to: SecIdentity.self)

        var certRef: SecCertificate?
        let certStatus = SecIdentityCopyCertificate(secIdentity, &certRef)
        guard certStatus == errSecSuccess, let certificate = certRef else {
            throw TLSIdentityError.certificateMissing
        }

        let derData = SecCertificateCopyData(certificate) as Data
        let fp = sha256Fingerprint(ofDER: derData)
        return TLSIdentity(identity: secIdentity, certificate: certificate, fingerprintSHA256Hex: fp)
    }

    public static func sha256Fingerprint(ofDER derData: Data) -> String {
        SHA256.hash(data: derData).map { String(format: "%02x", $0) }.joined()
    }

    public static func derData(fromPEM pem: String) -> Data? {
        let base64 = pem
            .components(separatedBy: .newlines)
            .map { $0.trimmingCharacters(in: .whitespaces) }
            .filter { !$0.isEmpty && !$0.hasPrefix("-----") }
            .joined()
        guard !base64.isEmpty else { return nil }
        return Data(base64Encoded: base64)
    }

    private static func generatePasswordHex() -> String {
        var bytes = [UInt8](repeating: 0, count: 32)
        _ = SecRandomCopyBytes(kSecRandomDefault, bytes.count, &bytes)
        return bytes.map { String(format: "%02x", $0) }.joined()
    }
}
