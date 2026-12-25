import Foundation

/// Minimal Semantic Version comparator for GitHub Releases update checks.
/// Strips leading "v" and ignores pre-release / build suffixes when comparing core X.Y.Z numbers,
/// treating a stable release as newer than a pre-release of the same X.Y.Z.
public struct SemVer: Comparable, Equatable, Sendable {
    public let major: Int
    public let minor: Int
    public let patch: Int
    public let isPreRelease: Bool

    public init(major: Int, minor: Int, patch: Int, isPreRelease: Bool = false) {
        self.major = major
        self.minor = minor
        self.patch = patch
        self.isPreRelease = isPreRelease
    }

    public static func parse(_ raw: String) -> SemVer? {
        var cleaned = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if cleaned.hasPrefix("v") || cleaned.hasPrefix("V") {
            cleaned.removeFirst()
        }
        // Drop build metadata (+...)
        if let plus = cleaned.firstIndex(of: "+") {
            cleaned = String(cleaned[..<plus])
        }
        let isPre: Bool
        let core: String
        if let dash = cleaned.firstIndex(of: "-") {
            core = String(cleaned[..<dash])
            isPre = true
        } else {
            core = cleaned
            isPre = false
        }
        let parts = core.split(separator: ".")
        guard parts.count >= 2, parts.count <= 3,
              let maj = Int(parts[0]), maj >= 0,
              let min = Int(parts[1]), min >= 0 else {
            return nil
        }
        let pat: Int
        if parts.count == 3 {
            guard let p = Int(parts[2]), p >= 0 else { return nil }
            pat = p
        } else {
            pat = 0
        }
        return SemVer(major: maj, minor: min, patch: pat, isPreRelease: isPre)
    }

    public static func < (lhs: SemVer, rhs: SemVer) -> Bool {
        if lhs.major != rhs.major { return lhs.major < rhs.major }
        if lhs.minor != rhs.minor { return lhs.minor < rhs.minor }
        if lhs.patch != rhs.patch { return lhs.patch < rhs.patch }
        if lhs.isPreRelease != rhs.isPreRelease { return lhs.isPreRelease && !rhs.isPreRelease }
        return false
    }

    public static func isAllowedDownloadHost(_ url: URL) -> Bool {
        guard url.scheme?.lowercased() == "https", let host = url.host?.lowercased() else {
            return false
        }
        return host == "github.com" ||
            host == "api.github.com" ||
            host.hasSuffix(".githubusercontent.com")
    }
}
