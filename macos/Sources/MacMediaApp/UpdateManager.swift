import Foundation
import AppKit
import MacMediaCore

public struct UpdaterConfig: Codable, Sendable {
    public var repo: String
    public var githubToken: String

    public init(repo: String = "viktor-lesyk/macmedia", githubToken: String = "") {
        self.repo = repo
        self.githubToken = githubToken
    }
}

public enum UpdateState: Equatable, Sendable {
    case idle
    case checking
    case upToDate
    case available(version: String, assetURL: URL, isApiAsset: Bool)
    case downloading
    case installing(version: String)
    case failed(String)
}

@MainActor
public final class UpdateManager: ObservableObject {
    @Published public private(set) var state: UpdateState = .idle
    @Published public var repo: String
    @Published public var githubToken: String

    public let currentVersion: String
    private let configURL: URL

    public init() {
        self.currentVersion = (Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String)
            ?? MacMediaProtocol.serverVersion
        let home = FileManager.default.homeDirectoryForCurrentUser
        self.configURL = home
            .appendingPathComponent(".config", isDirectory: true)
            .appendingPathComponent("macmedia", isDirectory: true)
            .appendingPathComponent("updater.json", isDirectory: false)
        let loaded = Self.loadConfig(from: configURL)
        self.repo = loaded.repo
        self.githubToken = loaded.githubToken
    }

    public func saveConfig() {
        let trimmedRepo = repo.trimmingCharacters(in: .whitespacesAndNewlines)
        repo = trimmedRepo.isEmpty ? "viktor-lesyk/macmedia" : trimmedRepo
        let trimmedToken = githubToken.trimmingCharacters(in: .whitespacesAndNewlines)
        githubToken = trimmedToken
        let cfg = UpdaterConfig(repo: repo, githubToken: githubToken)
        let fm = FileManager.default
        do {
            try fm.createDirectory(at: configURL.deletingLastPathComponent(), withIntermediateDirectories: true)
            let data = try JSONEncoder().encode(cfg)
            try data.write(to: configURL, options: .atomic)
            try fm.setAttributes([.posixPermissions: 0o600], ofItemAtPath: configURL.path)
        } catch {
            state = .failed("Could not save updater settings")
        }
    }

    public func checkForUpdates(silentIfUnavailable: Bool = false) {
        saveConfig()
        let cleanedRepo = repo
        guard cleanedRepo.split(separator: "/").count == 2 else {
            state = .failed("Repo must be owner/name")
            return
        }
        guard let url = URL(string: "https://api.github.com/repos/\(cleanedRepo)/releases/latest"),
              SemVer.isAllowedDownloadHost(url) else {
            state = .failed("Invalid GitHub repository URL")
            return
        }

        state = .checking
        let token = githubToken
        let current = currentVersion

        Task {
            do {
                var req = URLRequest(url: url, timeoutInterval: 15)
                req.setValue("application/vnd.github+json", forHTTPHeaderField: "Accept")
                req.setValue("MacMedia/\(current)", forHTTPHeaderField: "User-Agent")
                if !token.isEmpty {
                    req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
                }

                let (data, response) = try await URLSession.shared.data(for: req)
                guard let http = response as? HTTPURLResponse else {
                    throw UpdateError.message("Invalid response from GitHub")
                }
                if http.statusCode == 404 {
                    if silentIfUnavailable {
                        state = .idle
                    } else {
                        state = .failed(token.isEmpty ? "No public release yet (add token if private)" : "No release published yet")
                    }
                    return
                }
                if http.statusCode == 401 || http.statusCode == 403 {
                    throw UpdateError.message("GitHub auth failed (HTTP \(http.statusCode))")
                }
                guard (200...299).contains(http.statusCode) else {
                    throw UpdateError.message("GitHub HTTP \(http.statusCode)")
                }

                guard let json = try JSONSerialization.jsonObject(with: data) as? [String: Any],
                      let tagName = json["tag_name"] as? String else {
                    throw UpdateError.message("Malformed release metadata")
                }

                guard let latestVer = SemVer.parse(tagName),
                      let currentVer = SemVer.parse(current) else {
                    throw UpdateError.message("Could not compare versions (\(current) vs \(tagName))")
                }

                guard latestVer > currentVer else {
                    state = silentIfUnavailable ? .idle : .upToDate
                    return
                }

                let assets = (json["assets"] as? [[String: Any]]) ?? []
                guard let macAsset = assets.first(where: { ($0["name"] as? String) == "macmedia-macos.zip" }) else {
                    throw UpdateError.message("Release \(tagName) has no macmedia-macos.zip asset")
                }

                let useApi = !token.isEmpty
                let rawDownload = (useApi ? (macAsset["url"] as? String) : (macAsset["browser_download_url"] as? String))
                    ?? (macAsset["browser_download_url"] as? String)
                guard let rawDownload,
                      let assetURL = URL(string: rawDownload),
                      SemVer.isAllowedDownloadHost(assetURL) else {
                    throw UpdateError.message("Blocked untrusted download URL")
                }

                state = .available(version: tagName, assetURL: assetURL, isApiAsset: useApi && (macAsset["url"] as? String == rawDownload))
            } catch {
                state = silentIfUnavailable ? .idle : .failed(error.localizedDescription)
            }
        }
    }

    public func downloadAndInstall(onBeforeQuit: @escaping () -> Void) {
        guard case .available(let version, let assetURL, let isApiAsset) = state else { return }
        let bundleURL = Bundle.main.bundleURL
        guard bundleURL.pathExtension == "app" else {
            state = .failed("Auto-update requires running MacMedia.app")
            return
        }

        state = .downloading
        let token = githubToken
        let current = currentVersion

        Task {
            let fm = FileManager.default
            let workDir = fm.temporaryDirectory.appendingPathComponent("macmedia-update-\(UUID().uuidString)", isDirectory: true)
            do {
                try fm.createDirectory(at: workDir, withIntermediateDirectories: true)
                let zipURL = workDir.appendingPathComponent("macmedia-macos.zip")

                var req = URLRequest(url: assetURL, timeoutInterval: 120)
                req.setValue(isApiAsset ? "application/octet-stream" : "*/*", forHTTPHeaderField: "Accept")
                req.setValue("MacMedia/\(current)", forHTTPHeaderField: "User-Agent")
                if !token.isEmpty && isApiAsset {
                    req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
                }

                let (tempFile, response) = try await URLSession.shared.download(for: req)
                if let finalURL = response.url, !SemVer.isAllowedDownloadHost(finalURL) {
                    throw UpdateError.message("Rejected redirect to untrusted host")
                }
                if let http = response as? HTTPURLResponse, !(200...299).contains(http.statusCode) {
                    throw UpdateError.message("Download failed (HTTP \(http.statusCode))")
                }
                try? fm.removeItem(at: zipURL)
                try fm.moveItem(at: tempFile, to: zipURL)

                state = .installing(version: version)

                let unpackDir = workDir.appendingPathComponent("unpacked", isDirectory: true)
                try fm.createDirectory(at: unpackDir, withIntermediateDirectories: true)

                let unzip = ShellRunner.run(executable: "/usr/bin/ditto", arguments: ["-xk", zipURL.path, unpackDir.path], timeout: 30)
                guard unzip.status == 0 else {
                    throw UpdateError.message("Unzip failed: \(unzip.stderr)")
                }

                guard let newAppURL = Self.findAppBundle(named: "MacMedia.app", under: unpackDir),
                      fm.isExecutableFile(atPath: newAppURL.appendingPathComponent("Contents/MacOS/MacMediaApp").path) else {
                    throw UpdateError.message("Downloaded archive missing MacMedia.app")
                }

                _ = ShellRunner.run(executable: "/usr/bin/xattr", arguments: ["-dr", "com.apple.quarantine", newAppURL.path], timeout: 10)

                // Spawn detached swap-and-relaunch script with rollback if move fails.
                let pid = ProcessInfo.processInfo.processIdentifier
                let targetPath = bundleURL.path
                let backupPath = targetPath + ".bak"
                let helper = """
                #!/bin/sh
                PID=\(pid)
                NEW_APP='\(Self.shellEscape(newAppURL.path))'
                TARGET='\(Self.shellEscape(targetPath))'
                BACKUP='\(Self.shellEscape(backupPath))'
                WORK='\(Self.shellEscape(workDir.path))'
                while kill -0 "$PID" 2>/dev/null; do sleep 0.2; done
                rm -rf "$BACKUP"
                if [ -d "$TARGET" ]; then
                  mv "$TARGET" "$BACKUP" || exit 1
                fi
                if mv "$NEW_APP" "$TARGET"; then
                  rm -rf "$BACKUP" "$WORK"
                  open "$TARGET"
                else
                  [ -d "$BACKUP" ] && mv "$BACKUP" "$TARGET"
                  open "$TARGET"
                fi
                """
                let scriptURL = workDir.appendingPathComponent("apply-update.sh")
                try Data(helper.utf8).write(to: scriptURL, options: .atomic)
                try fm.setAttributes([.posixPermissions: 0o700], ofItemAtPath: scriptURL.path)

                let launcher = Process()
                launcher.executableURL = URL(fileURLWithPath: "/bin/sh")
                launcher.arguments = [scriptURL.path]
                try launcher.run()

                onBeforeQuit()
            } catch {
                try? fm.removeItem(at: workDir)
                state = .failed(error.localizedDescription)
            }
        }
    }

    private static func findAppBundle(named name: String, under dir: URL) -> URL? {
        let fm = FileManager.default
        guard let enumerator = fm.enumerator(at: dir, includingPropertiesForKeys: [.isDirectoryKey], options: [.skipsHiddenFiles]) else {
            return nil
        }
        for case let url as URL in enumerator {
            if url.lastPathComponent == name {
                return url
            }
        }
        return nil
    }

    private static func shellEscape(_ s: String) -> String {
        s.replacingOccurrences(of: "'", with: "'\\''")
    }

    private static func loadConfig(from url: URL) -> UpdaterConfig {
        guard let data = try? Data(contentsOf: url),
              let cfg = try? JSONDecoder().decode(UpdaterConfig.self, from: data) else {
            return UpdaterConfig()
        }
        return cfg
    }

    private enum UpdateError: LocalizedError {
        case message(String)
        var errorDescription: String? {
            switch self {
            case .message(let m): return m
            }
        }
    }
}
