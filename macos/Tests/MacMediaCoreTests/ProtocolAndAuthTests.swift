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

    func testFriendlyAppNameNormalizesChromePWAAndOpaqueIDs() {
        XCTAssertEqual(MediaControlAdapter.friendlyAppName(for: "com.google.Chrome.app.agimnkijcaahngcdmfeangaknmldooml"), "Chrome")
        XCTAssertEqual(MediaControlAdapter.friendlyAppName(for: "com.brave.Browser.app.xyz123"), "Brave")
        XCTAssertEqual(MediaControlAdapter.friendlyAppName(for: "com.example.app.abcdef1234567890abcdef1234"), "Media")
    }

    func testChromeTabTargetParsing() {
        let target = ChromeYouTubeAdapter.parseTabTarget(from: "chrome_yt:2:5")
        XCTAssertEqual(target?.0, 2)
        XCTAssertEqual(target?.1, 5)
        XCTAssertNil(ChromeYouTubeAdapter.parseTabTarget(from: "nowplaying:com.google.Chrome"))
    }

    func testSemVerAndDownloadHostValidation() {
        XCTAssertTrue(SemVer.parse("v0.2.0")! > SemVer.parse("0.1.0-mvp")!)
        XCTAssertTrue(SemVer.parse("0.1.0")! > SemVer.parse("0.1.0-mvp")!)
        XCTAssertTrue(SemVer.parse("1.0.0")! > SemVer.parse("0.9.9")!)
        XCTAssertEqual(SemVer.parse("v1.2.3"), SemVer(major: 1, minor: 2, patch: 3))
        XCTAssertNil(SemVer.parse("not-a-version"))

        XCTAssertTrue(SemVer.isAllowedDownloadHost(URL(string: "https://github.com/viktor-lesyk/macmedia/releases/download/v0.2.0/macmedia-macos.zip")!))
        XCTAssertTrue(SemVer.isAllowedDownloadHost(URL(string: "https://objects.githubusercontent.com/abc")!))
        XCTAssertFalse(SemVer.isAllowedDownloadHost(URL(string: "http://github.com/foo")!))
        XCTAssertFalse(SemVer.isAllowedDownloadHost(URL(string: "https://evil.example.com/mac.zip")!))
    }

    func testNormalizeNotesCollapsesWordPerLineWhileKeepingParagraphsAndBullets() {
        let wordPerLine = "Welcome\neveryone\nto\nthe\ndemo\n\nNext\npoint\nhere"
        XCTAssertEqual(PresentationAdapter.normalizeNotes(wordPerLine), "Welcome everyone to the demo\n\nNext point here")

        let bullets = "- First point\n- Second point\n- Third point"
        XCTAssertEqual(PresentationAdapter.normalizeNotes(bullets), bullets)

        let shortTalkingPoints = "Intro\nDemo\nPricing\nQ&A"
        XCTAssertEqual(PresentationAdapter.normalizeNotes(shortTalkingPoints), shortTalkingPoints)

        let unicodeAndBlankLine = "First paragraph\r\n \r\n• Bullet one\u{0B}• Bullet two"
        XCTAssertEqual(PresentationAdapter.normalizeNotes(unicodeAndBlankLine), "First paragraph\n\n• Bullet one\n• Bullet two")

        XCTAssertEqual(PresentationAdapter.cleanTitle("Q4 Roadmap - Google Slides"), "Q4 Roadmap")
        XCTAssertEqual(PresentationAdapter.cleanTitle("LaunchDeck.pptx"), "LaunchDeck")
    }

    func testTLSFingerprintHelpersAndDefaultWSSPort() {
        XCTAssertEqual(MacMediaProtocol.defaultWSSPort, 8789)
        let sampleDER = Data([0x30, 0x82, 0x01, 0x0A, 0x02, 0x01, 0x01])
        let fp = TLSIdentityManager.sha256Fingerprint(ofDER: sampleDER)
        XCTAssertEqual(fp.count, 64)
        XCTAssertEqual(fp, fp.lowercased())

        let pem = """
        -----BEGIN CERTIFICATE-----
        \(sampleDER.base64EncodedString())
        -----END CERTIFICATE-----
        """
        XCTAssertEqual(TLSIdentityManager.derData(fromPEM: pem), sampleDER)
        XCTAssertEqual(TLSIdentityManager.sha256Fingerprint(ofDER: TLSIdentityManager.derData(fromPEM: pem)!), fp)
        XCTAssertNil(TLSIdentityManager.derData(fromPEM: "-----BEGIN CERTIFICATE-----\n-----END CERTIFICATE-----"))
    }

    func testMergeGoogleSlidesChunksPrioritizesActiveSlideshowAndPresenterView() {
        let editChunk = #"{"notes":"","idx":"1","tot":"12","inShow":false,"hasPresenter":false}"#
        let showChunk = #"{"notes":"","idx":"5","tot":"","inShow":true,"hasPresenter":false}"#
        let mergedShow = PresentationAdapter.mergeGoogleSlidesChunks([editChunk, showChunk])
        XCTAssertEqual(mergedShow.currentSlide, 5)
        XCTAssertEqual(mergedShow.totalSlides, 12)
        XCTAssertTrue(mergedShow.inSlideshow)
        XCTAssertFalse(mergedShow.hasPresenterView)

        let pvChunk = #"{"notes":"Speaker\nnote\nhere","idx":"7","tot":"12","inShow":true,"hasPresenter":true}"#
        let mergedPV = PresentationAdapter.mergeGoogleSlidesChunks([editChunk, showChunk, pvChunk])
        XCTAssertEqual(mergedPV.currentSlide, 7)
        XCTAssertEqual(mergedPV.totalSlides, 12)
        XCTAssertEqual(mergedPV.notes, "Speaker note here")
        XCTAssertTrue(mergedPV.inSlideshow)
        XCTAssertTrue(mergedPV.hasPresenterView)
    }
}
