import XCTest
@testable import MacMediaCore

final class ProtocolAndAuthTests: XCTestCase {
    func testPairingCodeLifecycleAndRevocation() {
        let tempURL = FileManager.default.temporaryDirectory
            .appendingPathComponent("macmedia-test-\(UUID().uuidString).json")
        defer { try? FileManager.default.removeItem(at: tempURL) }

        let store = DeviceStore(storageURL: tempURL, codeTTLSeconds: 60, maxFailedAttempts: 3, lockoutSeconds: 10)
        let code = store.currentPairingCode().code
        XCTAssertEqual(code.count, 6)

        // Wrong code rejected.
        XCTAssertEqual(store.pair(code: "000000", deviceName: "Test", deviceType: "android"), .invalidCode)

        // Right code succeeds once and rotates immediately.
        guard case .success(let device, let token) = store.pair(code: code, deviceName: "Pixel 6", deviceType: "android") else {
            return XCTFail("Expected successful pairing")
        }
        XCTAssertFalse(token.isEmpty)
        XCTAssertNotEqual(store.currentPairingCode().code, code)

        // Reusing consumed code fails.
        XCTAssertEqual(store.pair(code: code, deviceName: "Replay", deviceType: "android"), .invalidCode)

        // Token authenticates cleanly.
        XCTAssertEqual(store.authenticate(token: token)?.id, device.id)

        // Token hash stored, NOT raw token.
        let disk = (try? String(contentsOf: tempURL, encoding: .utf8)) ?? ""
        XCTAssertFalse(disk.contains(token))
        XCTAssertTrue(disk.contains(DeviceStore.sha256Hex(token)))

        // Revocation invalidates token.
        XCTAssertTrue(store.revoke(deviceId: device.id))
        XCTAssertNil(store.authenticate(token: token))
    }

    func testPairingRateLimitLockout() {
        let store = DeviceStore(storageURL: nil, codeTTLSeconds: 60, maxFailedAttempts: 2, lockoutSeconds: 30)
        XCTAssertEqual(store.pair(code: "111111", deviceName: "Bad", deviceType: "web"), .invalidCode)
        if case .rateLimited(let seconds) = store.pair(code: "222222", deviceName: "Bad", deviceType: "web") {
            XCTAssertGreaterThan(seconds, 0)
        } else {
            XCTFail("Expected rate limit after 2 failed attempts")
        }
    }

    func testCommandRouterAuthGateAndHello() throws {
        let store = DeviceStore(storageURL: nil)
        let router = CommandRouter(
            serverName: "TestMac",
            deviceStore: store,
            media: MediaAggregator(),
            presentation: PresentationAdapter(),
            system: SystemAdapter(),
            permissionsProvider: { PermissionSnapshot(accessibility: false, chromeJavaScript: false, mediaControlCli: false) }
        )

        var session = ClientSessionState()
        let unauthCmd = try Envelope(kind: .command, type: "media.command", payload: ["action": .string("PLAY_PAUSE")]).toJSONData()
        let unauthOut = router.route(rawData: unauthCmd, session: &session)
        XCTAssertEqual(unauthOut.responses.first?.error?.code, .unauthorized)

        let hello = try Envelope(kind: .command, type: "auth.hello", payload: ["protocolVersions": .array([.int(1)]), "clientName": .string("Pixel 6"), "clientType": .string("android")]).toJSONData()
        let helloOut = router.route(rawData: hello, session: &session)
        XCTAssertEqual(helloOut.responses.first?.status, "ok")
        XCTAssertTrue(session.protocolNegotiated)

        let badVersion = try Envelope(v: 99, kind: .command, type: "system.ping").toJSONData()
        let badVerOut = router.route(rawData: badVersion, session: &session)
        XCTAssertEqual(badVerOut.responses.first?.error?.code, .unsupportedVersion)
    }

    func testMediaControlJSONParsing() {
        let sample: [String: Any] = [
            "bundleIdentifier": "com.google.Chrome",
            "title": "Lo-fi Hip Hop Radio",
            "artist": "Lofi Girl",
            "playing": true,
            "durationMicros": 600_000_000,
            "elapsedTimeMicros": 120_000_000,
            "timestampEpochMicros": 1_700_000_000_000_000
        ]
        let snap = MediaControlAdapter.parseSnapshot(from: sample, nowEpochMicros: 1_700_000_005_000_000)
        XCTAssertNotNil(snap)
        XCTAssertEqual(snap?.appName, "Chrome")
        XCTAssertEqual(snap?.state, .playing)
        XCTAssertEqual(snap?.durationMs, 600_000)
        XCTAssertEqual(snap?.positionMs, 125_000)
    }

    func testChromeTabTargetParsing() {
        let target = ChromeYouTubeAdapter.parseTabTarget(from: "chrome_yt:2:5")
        XCTAssertEqual(target?.0, 2)
        XCTAssertEqual(target?.1, 5)
        XCTAssertNil(ChromeYouTubeAdapter.parseTabTarget(from: "nowplaying:com.google.Chrome"))
    }
}
