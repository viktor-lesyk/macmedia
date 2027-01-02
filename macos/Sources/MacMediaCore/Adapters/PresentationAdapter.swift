import Foundation
import AppKit
import CoreGraphics
import ImageIO
import UniformTypeIdentifiers

/// Smart capability-based presentation controller supporting:
/// - Google Slides (Chrome tab detection/focus + Presenter View buttons + cleaned speaker notes)
/// - Microsoft PowerPoint (native AppleScript control for slideshow & edit mode, slide count, speaker notes)
/// - Apple Keynote (native AppleScript control, slide count, presenter notes)
/// - PDF presentations (Chrome PDF tabs + Preview / Acrobat)
/// - Optional live window slide preview (requires macOS Screen Recording permission; off unless requested)
public final class PresentationAdapter: @unchecked Sendable {
    private static let powerPointBundle = "com.microsoft.Powerpoint"
    private static let keynoteBundle = "com.apple.iWork.Keynote"
    private static let previewBundle = "com.apple.Preview"
    private static let acrobatBundle = "com.adobe.Reader"
    private static let libreOfficeBundle = "org.libreoffice.script"
    private static let chromeBundle = "com.google.Chrome"

    private let lock = NSLock()
    private var lastDetectedBundleId: String?
    private var lastHadPresenterView: Bool = false

    public init() {}

    public func supportedAdapters() -> [AdapterCapabilityInfo] {
        let baseCaps = ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "BLACK_SCREEN", "WHITE_SCREEN", "FIRST_SLIDE", "LAST_SLIDE", "CUSTOM_SHORTCUT", "REFRESH"]
        return [
            AdapterCapabilityInfo(id: "google_slides", name: "Google Slides (Chrome)", available: true, capabilities: baseCaps + ["NOTES", "PREVIEW"], note: "Auto-focuses deck tab; notes require Presenter View + Chrome Apple Events JS"),
            AdapterCapabilityInfo(id: "powerpoint", name: "Microsoft PowerPoint", available: true, capabilities: baseCaps + ["NOTES", "SLIDE_NUMBER", "PREVIEW"], note: "Native AppleScript control + speaker notes"),
            AdapterCapabilityInfo(id: "keynote", name: "Apple Keynote", available: true, capabilities: baseCaps + ["NOTES", "SLIDE_NUMBER", "PREVIEW"], note: "Native AppleScript control + presenter notes"),
            AdapterCapabilityInfo(id: "pdf", name: "PDF Presentation (Browser / Preview / Acrobat)", available: true, capabilities: ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "FIRST_SLIDE", "LAST_SLIDE", "REFRESH", "PREVIEW"], note: "Focuses Chrome PDF tab or frontmost PDF viewer"),
            AdapterCapabilityInfo(id: "generic", name: "Generic Keyboard Fallback", available: true, capabilities: ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "BLACK_SCREEN", "WHITE_SCREEN", "CUSTOM_SHORTCUT", "REFRESH"])
        ]
    }

    public func currentState(includePreview: Bool = false) -> PresentationStateSnapshot {
        let front = NSWorkspace.shared.frontmostApplication
        let bundleId = front?.bundleIdentifier
        let appName = front?.localizedName

        var base: PresentationStateSnapshot
        var previewBundle: String? = bundleId

        if bundleId == Self.powerPointBundle, let pp = queryPowerPointState() {
            base = pp
            previewBundle = Self.powerPointBundle
        } else if bundleId == Self.keynoteBundle, let kn = queryKeynoteState() {
            base = kn
            previewBundle = Self.keynoteBundle
        } else if bundleId == Self.previewBundle || bundleId == Self.acrobatBundle {
            base = PresentationStateSnapshot(
                activeApp: appName ?? "PDF Viewer",
                activeTitle: nil,
                adapterId: "pdf",
                notes: nil,
                notesStatus: "PDF viewers do not have speaker notes.",
                capabilities: ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "FIRST_SLIDE", "LAST_SLIDE", "REFRESH", "PREVIEW"]
            )
            previewBundle = bundleId
        } else if bundleId == Self.libreOfficeBundle {
            base = PresentationStateSnapshot(
                activeApp: appName ?? "LibreOffice Impress",
                activeTitle: nil,
                adapterId: "libreoffice",
                notes: nil,
                notesStatus: "Speaker notes not yet supported for LibreOffice.",
                capabilities: ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "BLACK_SCREEN", "WHITE_SCREEN", "REFRESH", "PREVIEW"]
            )
            previewBundle = Self.libreOfficeBundle
        } else if bundleId == Self.chromeBundle, let chromeState = queryChromePresentationState() {
            base = chromeState
            previewBundle = Self.chromeBundle
        } else if Self.isAppRunning(bundleId: Self.powerPointBundle), let pp = queryPowerPointState() {
            base = pp
            previewBundle = Self.powerPointBundle
        } else if Self.isAppRunning(bundleId: Self.keynoteBundle), let kn = queryKeynoteState() {
            base = kn
            previewBundle = Self.keynoteBundle
        } else if let gs = queryChromePresentationState() {
            base = gs
            previewBundle = Self.chromeBundle
        } else {
            base = PresentationStateSnapshot(
                activeApp: appName,
                activeTitle: nil,
                adapterId: "generic",
                notes: nil,
                notesStatus: "Open Google Slides, PowerPoint, Keynote, or a PDF presentation.",
                capabilities: ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "BLACK_SCREEN", "WHITE_SCREEN", "CUSTOM_SHORTCUT", "REFRESH"]
            )
            previewBundle = bundleId
        }

        lock.lock()
        lastDetectedBundleId = previewBundle
        lock.unlock()

        if includePreview, let targetBundle = previewBundle {
            if CGPreflightScreenCaptureAccess() {
                let b64 = Self.captureWindowPreviewBase64(forBundleId: targetBundle)
                return PresentationStateSnapshot(
                    activeApp: base.activeApp,
                    activeTitle: base.activeTitle,
                    adapterId: base.adapterId,
                    inSlideshow: base.inSlideshow,
                    currentSlide: base.currentSlide,
                    totalSlides: base.totalSlides,
                    notes: base.notes,
                    notesStatus: base.notesStatus,
                    previewBase64: b64,
                    previewStatus: b64 == nil ? "No visible window found to preview." : nil,
                    capabilities: base.capabilities
                )
            } else {
                return PresentationStateSnapshot(
                    activeApp: base.activeApp,
                    activeTitle: base.activeTitle,
                    adapterId: base.adapterId,
                    inSlideshow: base.inSlideshow,
                    currentSlide: base.currentSlide,
                    totalSlides: base.totalSlides,
                    notes: base.notes,
                    notesStatus: base.notesStatus,
                    previewBase64: nil,
                    previewStatus: "Grant Screen Recording in MacMedia menu bar to enable slide previews.",
                    capabilities: base.capabilities
                )
            }
        }

        return base
    }

    public func execute(action: String, shortcutKey: String? = nil, modifiers: [String] = []) -> Result<Void, AdapterError> {
        let upper = action.uppercased()
        if upper == "REFRESH" || upper == "TOGGLE_PREVIEW" {
            return .success(())
        }

        let frontBundle = NSWorkspace.shared.frontmostApplication?.bundleIdentifier
        let isNativeFront = frontBundle == Self.powerPointBundle ||
            frontBundle == Self.keynoteBundle ||
            frontBundle == Self.previewBundle ||
            frontBundle == Self.acrobatBundle ||
            frontBundle == Self.libreOfficeBundle

        // 1. PowerPoint frontmost — fast-path arrow keys for instant slides, NEVER fall through to Chrome!
        if frontBundle == Self.powerPointBundle {
            if upper == "NEXT_SLIDE" || upper == "PREV_SLIDE" {
                return sendKeyboardFallback(action: upper, adapterId: "powerpoint", frontBundle: frontBundle, shortcutKey: shortcutKey, modifiers: modifiers)
            }
            if case .success = executePowerPoint(action: upper) {
                return .success(())
            }
            return sendKeyboardFallback(action: upper, adapterId: "powerpoint", frontBundle: frontBundle, shortcutKey: shortcutKey, modifiers: modifiers)
        }

        // 2. Keynote frontmost — NEVER fall through to Chrome!
        if frontBundle == Self.keynoteBundle {
            if case .success = executeKeynote(action: upper) {
                return .success(())
            }
            return sendKeyboardFallback(action: upper, adapterId: "keynote", frontBundle: frontBundle, shortcutKey: shortcutKey, modifiers: modifiers)
        }

        // 3. Preview / Acrobat / LibreOffice frontmost — send directly, NEVER steal focus to Chrome!
        if isNativeFront {
            let aid = frontBundle == Self.libreOfficeBundle ? "libreoffice" : "pdf"
            return sendKeyboardFallback(action: upper, adapterId: aid, frontBundle: frontBundle, shortcutKey: shortcutKey, modifiers: modifiers)
        }

        // 4. Chrome frontmost — avoid redundant focusChromePresentationTab() osascript loops (~500ms saved!).
        if frontBundle == Self.chromeBundle {
            lock.lock()
            let hasPV = lastHadPresenterView
            lock.unlock()
            if (upper == "NEXT_SLIDE" || upper == "PREV_SLIDE") && hasPV {
                if case .success = executeGoogleSlidesViaPresenterView(action: upper) {
                    return .success(())
                }
            }
            return sendKeyboardFallback(action: upper, adapterId: "google_slides", frontBundle: frontBundle, shortcutKey: shortcutKey, modifiers: modifiers)
        }

        // 5. Chrome in background — prefer Slides Presenter View JS button first for Next/Prev!
        if upper == "NEXT_SLIDE" || upper == "PREV_SLIDE" {
            if case .success = executeGoogleSlidesViaPresenterView(action: upper) {
                return .success(())
            }
        }

        // If user isn't in Chrome and PowerPoint/Keynote IS running in background, honor the active native app first.
        if Self.isAppRunning(bundleId: Self.powerPointBundle),
           case .success = executePowerPoint(action: upper) {
            return .success(())
        }
        if Self.isAppRunning(bundleId: Self.keynoteBundle),
           case .success = executeKeynote(action: upper) {
            return .success(())
        }

        // Focus Chrome Google Slides / PDF / Canva tab before CGEvent injection.
        let focusOutcome = focusChromePresentationTab()
        let effectiveAdapter: String
        switch focusOutcome {
        case .focusedSlides: effectiveAdapter = "google_slides"
        case .focusedPDF: effectiveAdapter = "pdf"
        case .focusedCanva: effectiveAdapter = "canva"
        case .none: effectiveAdapter = "generic"
        }
        if focusOutcome != .none {
            Thread.sleep(forTimeInterval: 0.08)
        }

        return sendKeyboardFallback(action: upper, adapterId: effectiveAdapter, frontBundle: frontBundle, shortcutKey: shortcutKey, modifiers: modifiers)
    }

    private func sendKeyboardFallback(action: String, adapterId: String, frontBundle: String?, shortcutKey: String?, modifiers: [String]) -> Result<Void, AdapterError> {
        switch action {
        case "NEXT_SLIDE":
            return SystemAdapter.sendKey(keyCode: 124) // Right arrow
        case "PREV_SLIDE":
            return SystemAdapter.sendKey(keyCode: 123) // Left arrow
        case "END":
            return SystemAdapter.sendKey(keyCode: 53)  // Escape
        case "BLACK_SCREEN":
            return SystemAdapter.sendKey(keyCode: 11)  // B
        case "WHITE_SCREEN":
            return SystemAdapter.sendKey(keyCode: 13)  // W
        case "TOGGLE_LASER":
            if adapterId == "powerpoint" {
                return SystemAdapter.sendKey(keyCode: 37, modifiers: [.maskControl]) // Ctrl+L on PowerPoint macOS
            }
            return SystemAdapter.sendKey(keyCode: 37) // L on Google Slides
        case "PAUSE_RESUME":
            return SystemAdapter.sendKey(keyCode: 49)  // Space
        case "FIRST_SLIDE":
            return SystemAdapter.sendKey(keyCode: 115) // Home
        case "LAST_SLIDE":
            return SystemAdapter.sendKey(keyCode: 119) // End
        case "START":
            switch adapterId {
            case "keynote":
                return SystemAdapter.sendKey(keyCode: 35, modifiers: [.maskCommand, .maskAlternate]) // Cmd+Opt+P
            case "powerpoint":
                return SystemAdapter.sendKey(keyCode: 36, modifiers: [.maskCommand, .maskShift]) // Cmd+Shift+Enter
            case "pdf":
                if frontBundle == Self.acrobatBundle {
                    return SystemAdapter.sendKey(keyCode: 37, modifiers: [.maskCommand]) // Cmd+L
                }
                return SystemAdapter.sendKey(keyCode: 3, modifiers: [.maskCommand, .maskControl]) // Cmd+Ctrl+F
            case "libreoffice":
                return SystemAdapter.sendKey(keyCode: 96) // F5
            default:
                return SystemAdapter.sendKey(keyCode: 36, modifiers: [.maskCommand]) // Cmd+Enter (Google Slides)
            }
        case "CUSTOM_SHORTCUT":
            guard let shortcutKey, let code = SystemAdapter.keyCode(for: shortcutKey) else {
                return .failure(.unsupported("Unknown shortcut key: \(shortcutKey ?? "")"))
            }
            return SystemAdapter.sendKey(keyCode: code, modifiers: SystemAdapter.modifierFlags(for: modifiers))
        default:
            return .failure(.unsupported("Unsupported presentation action: \(action)"))
        }
    }

    // MARK: - Notes normalization

    /// Strips app suffixes and file extensions so the remote shows the deck's real name.
    public static func cleanTitle(_ raw: String?) -> String? {
        guard var title = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !title.isEmpty else {
            return nil
        }
        let suffixes = [
            " - Google Slides",
            " – Google Slides",
            " - Google Chrome",
            " – Google Chrome",
            " - Canva",
            " – Canva"
        ]
        for suffix in suffixes where title.hasSuffix(suffix) {
            title = String(title.dropLast(suffix.count)).trimmingCharacters(in: .whitespacesAndNewlines)
        }
        for ext in [".pptx", ".ppt", ".key", ".pdf"] where title.lowercased().hasSuffix(ext) {
            title = String(title.dropLast(ext.count)).trimmingCharacters(in: .whitespacesAndNewlines)
        }
        return title.isEmpty ? nil : title
    }

    /// Fixes Google Slides Presenter View DOM quirks where `innerText` inserts a newline
    /// between individual word spans while keeping real paragraph breaks and bullet lists.
    public static func normalizeNotes(_ raw: String) -> String {
        let unified = raw
            .replacingOccurrences(of: "\r\n", with: "\n")
            .replacingOccurrences(of: "\r", with: "\n")
            .replacingOccurrences(of: "\u{0B}", with: "\n") // PowerPoint soft line break
            .replacingOccurrences(of: "\u{00A0}", with: " ")
            .replacingOccurrences(of: "\t", with: "  ")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        guard !unified.isEmpty else { return "" }

        // Split into paragraph blocks on blank lines (including whitespace-only blank lines).
        var blocks: [[String]] = []
        var currentBlock: [String] = []
        for rawLine in unified.components(separatedBy: "\n") {
            let trimmedRight = rawLine.replacingOccurrences(of: #"\s+$"#, with: "", options: .regularExpression)
            let trimmed = trimmedRight.trimmingCharacters(in: .whitespaces)
            if trimmed.isEmpty {
                if !currentBlock.isEmpty {
                    blocks.append(currentBlock)
                    currentBlock = []
                }
            } else {
                // Keep minimal leading indent for nested bullet items only.
                let isBullet = Self.isBulletOrNumberedLine(trimmed)
                let leadingSpaces = isBullet ? min(trimmedRight.prefix(while: { $0 == " " }).count, 4) : 0
                currentBlock.append(String(repeating: " ", count: leadingSpaces) + trimmed)
            }
        }
        if !currentBlock.isEmpty {
            blocks.append(currentBlock)
        }

        var cleanedParagraphs: [String] = []
        for lines in blocks {
            guard !lines.isEmpty else { continue }
            let hasAnyBullet = lines.contains { Self.isBulletOrNumberedLine($0.trimmingCharacters(in: .whitespaces)) }
            let shortFragmentCount = lines.filter { line in
                let t = line.trimmingCharacters(in: .whitespaces)
                let endsSentence = t.hasSuffix(".") || t.hasSuffix("?") || t.hasSuffix("!") || t.hasSuffix(":")
                let wordCount = t.split(separator: " ").count
                return !endsSentence && wordCount <= 2
            }.count
            let singleWordCount = lines.filter { $0.trimmingCharacters(in: .whitespaces).split(separator: " ").count == 1 }.count
            let hasLowercaseContinuation = lines.dropFirst().contains { line in
                guard let first = line.trimmingCharacters(in: .whitespaces).first else { return false }
                return first.isLowercase
            }

            let isWordPerLineDump = !hasAnyBullet && lines.count >= 3 &&
                Double(shortFragmentCount) / Double(lines.count) >= 0.75 &&
                (hasLowercaseContinuation || (lines.count >= 5 && Double(singleWordCount) / Double(lines.count) >= 0.85))

            if isWordPerLineDump {
                let joined = lines.joined(separator: " ")
                    .replacingOccurrences(of: #"\s{2,}"#, with: " ", options: .regularExpression)
                    .replacingOccurrences(of: #"\s+([,.;:!?])"#, with: "$1", options: .regularExpression)
                cleanedParagraphs.append(joined)
            } else {
                cleanedParagraphs.append(lines.joined(separator: "\n"))
            }
        }

        return String(cleanedParagraphs.joined(separator: "\n\n").prefix(4000))
    }

    private static func isBulletOrNumberedLine(_ line: String) -> Bool {
        if line.hasPrefix("- ") || line.hasPrefix("• ") || line.hasPrefix("* ") ||
            line.hasPrefix("◦ ") || line.hasPrefix("▪ ") || line.hasPrefix("▸ ") ||
            line.hasPrefix("– ") || line.hasPrefix("— ") {
            return true
        }
        return line.range(of: #"^\d+[\.\)]\s"#, options: .regularExpression) != nil
    }

    // MARK: - PowerPoint (AppleScript — both Slide Show and Edit mode)

    private func queryPowerPointState() -> PresentationStateSnapshot? {
        let script = """
        if application "Microsoft PowerPoint" is not running then return ""
        tell application "Microsoft PowerPoint"
            if (count of presentations) is 0 then return ""
            set pres to active presentation
            set pName to "PowerPoint"
            try
                set pName to name of pres
            end try
            set totalCount to 0
            try
                set totalCount to count of slides of pres
            end try
            set inShow to false
            set idx to 0
            try
                if (count of slide show windows) > 0 then
                    set inShow to true
                    try
                        set idx to slide index of slide of slide show view of slide show window 1
                    on error
                        try
                            set idx to current show position of slide show view of slide show window 1
                        on error
                            set idx to 0
                        end try
                    end try
                else
                    try
                        set idx to slide index of slide of view of document window 1
                    on error
                        try
                            set idx to slide index of slide range of selection of document window 1
                        on error
                            set idx to 0
                        end try
                    end try
                end if
            on error
                set idx to 0
            end try
            set noteText to ""
            if idx > 0 then
                try
                    set np to notes page of slide idx of pres
                    repeat with sh in shapes of np
                        try
                            if has text frame of sh then
                                set tc to content of text range of text frame of sh
                                if tc is not missing value and tc is not "" and tc is not (idx as string) then
                                    if noteText is not "" then set noteText to noteText & linefeed & linefeed
                                    set noteText to noteText & tc
                                end if
                            end if
                        end try
                    end repeat
                end try
            end if
            return pName & ":::" & (inShow as string) & ":::" & (idx as string) & ":::" & (totalCount as string) & ":::" & noteText
        end tell
        """
        let res = ShellRunner.run(executable: "/usr/bin/osascript", arguments: ["-e", script], timeout: 2.5)
        if res.status != 0 {
            let errLower = res.stderr.lowercased()
            if errLower.contains("-1743") || errLower.contains("not authorized") {
                return PresentationStateSnapshot(
                    activeApp: "PowerPoint",
                    activeTitle: "PowerPoint",
                    adapterId: "powerpoint",
                    notes: nil,
                    notesStatus: "Allow MacMedia to control PowerPoint in System Settings -> Privacy & Security -> Automation for live slide count & notes.",
                    capabilities: ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "BLACK_SCREEN", "WHITE_SCREEN", "FIRST_SLIDE", "LAST_SLIDE", "PREVIEW", "REFRESH"]
                )
            }
            return nil
        }
        guard !res.stdout.isEmpty else { return nil }
        let parts = res.stdout.components(separatedBy: ":::")
        guard parts.count >= 5 else { return nil }
        let title = parts[0]
        let inShow = parts[1].lowercased() == "true"
        let current = Int(parts[2])
        let total = Int(parts[3])
        let rawNotes = parts[4...].joined(separator: ":::")
        let cleaned = Self.normalizeNotes(rawNotes)
        return PresentationStateSnapshot(
            activeApp: "PowerPoint",
            activeTitle: Self.cleanTitle(title) ?? title,
            adapterId: "powerpoint",
            inSlideshow: inShow,
            currentSlide: (current ?? 0) > 0 ? current : nil,
            totalSlides: (total ?? 0) > 0 ? total : nil,
            notes: cleaned.isEmpty ? nil : cleaned,
            notesStatus: cleaned.isEmpty ? "No speaker notes on this slide." : nil,
            capabilities: ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "BLACK_SCREEN", "WHITE_SCREEN", "FIRST_SLIDE", "LAST_SLIDE", "NOTES", "SLIDE_NUMBER", "PREVIEW", "REFRESH"]
        )
    }

    private func executePowerPoint(action: String) -> Result<Void, AdapterError> {
        let script: String
        switch action {
        case "NEXT_SLIDE":
            script = """
            tell application "Microsoft PowerPoint"
                if (count of slide show windows) > 0 then
                    go to next slide slide show view of slide show window 1
                    return "OK"
                else if (count of presentations) > 0 then
                    set pres to active presentation
                    set totalCount to count of slides of pres
                    set idx to slide index of slide range of selection of document window 1
                    if idx < totalCount then
                        set view of document window 1 to slide view
                        go to slide slide (idx + 1) of pres
                    end if
                    return "OK"
                end if
                error "NO_DECK"
            end tell
            """
        case "PREV_SLIDE":
            script = """
            tell application "Microsoft PowerPoint"
                if (count of slide show windows) > 0 then
                    go to previous slide slide show view of slide show window 1
                    return "OK"
                else if (count of presentations) > 0 then
                    set pres to active presentation
                    set idx to slide index of slide range of selection of document window 1
                    if idx > 1 then
                        set view of document window 1 to slide view
                        go to slide slide (idx - 1) of pres
                    end if
                    return "OK"
                end if
                error "NO_DECK"
            end tell
            """
        case "START":
            script = "tell application \"Microsoft PowerPoint\" to run slide show slide show settings of active presentation"
        case "END":
            script = "tell application \"Microsoft PowerPoint\" to if (count of slide show windows) > 0 then exit slide show slide show view of slide show window 1 else error \"NOT_IN_SHOW\""
        case "FIRST_SLIDE":
            script = "tell application \"Microsoft PowerPoint\" to if (count of slide show windows) > 0 then go to first slide slide show view of slide show window 1 else error \"NOT_IN_SHOW\""
        case "LAST_SLIDE":
            script = "tell application \"Microsoft PowerPoint\" to if (count of slide show windows) > 0 then go to last slide slide show view of slide show window 1 else error \"NOT_IN_SHOW\""
        default:
            return .failure(.unsupported("Fallback to keyboard for \(action)"))
        }
        let res = ShellRunner.run(executable: "/usr/bin/osascript", arguments: ["-e", script], timeout: 2.0)
        return res.status == 0 ? .success(()) : .failure(.executionFailed(res.stderr))
    }

    // MARK: - Keynote (AppleScript)

    private func queryKeynoteState() -> PresentationStateSnapshot? {
        let script = """
        if application "Keynote" is not running then return ""
        tell application "Keynote"
            if (count of documents) is 0 then return ""
            set doc to front document
            set dName to name of doc
            set totalCount to count of slides of doc
            set idx to slide number of current slide of doc
            set inShow to playing
            set noteText to ""
            try
                set noteText to presenter notes of current slide of doc
            end try
            return dName & ":::" & (inShow as string) & ":::" & (idx as string) & ":::" & (totalCount as string) & ":::" & noteText
        end tell
        """
        let res = ShellRunner.run(executable: "/usr/bin/osascript", arguments: ["-e", script], timeout: 2.5)
        guard res.status == 0, !res.stdout.isEmpty else { return nil }
        let parts = res.stdout.components(separatedBy: ":::")
        guard parts.count >= 5 else { return nil }
        let rawNotes = parts[4...].joined(separator: ":::")
        let cleaned = Self.normalizeNotes(rawNotes)
        return PresentationStateSnapshot(
            activeApp: "Keynote",
            activeTitle: Self.cleanTitle(parts[0]) ?? parts[0],
            adapterId: "keynote",
            inSlideshow: parts[1].lowercased() == "true",
            currentSlide: Int(parts[2]),
            totalSlides: Int(parts[3]),
            notes: cleaned.isEmpty ? nil : cleaned,
            notesStatus: cleaned.isEmpty ? "No presenter notes on this slide." : nil,
            capabilities: ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "BLACK_SCREEN", "WHITE_SCREEN", "FIRST_SLIDE", "LAST_SLIDE", "NOTES", "SLIDE_NUMBER", "PREVIEW", "REFRESH"]
        )
    }

    private func executeKeynote(action: String) -> Result<Void, AdapterError> {
        let script: String
        switch action {
        case "NEXT_SLIDE":
            script = "tell application \"Keynote\" to show next"
        case "PREV_SLIDE":
            script = "tell application \"Keynote\" to show previous"
        case "START":
            script = "tell application \"Keynote\" to start front document"
        case "END":
            script = "tell application \"Keynote\" to stop front document"
        default:
            return .failure(.unsupported("Fallback to keyboard for \(action)"))
        }
        let res = ShellRunner.run(executable: "/usr/bin/osascript", arguments: ["-e", script], timeout: 2.0)
        return res.status == 0 ? .success(()) : .failure(.executionFailed(res.stderr))
    }

    // MARK: - Google Chrome (Google Slides Presenter View + PDF tabs + Canva)

    private func executeGoogleSlidesViaPresenterView(action: String) -> Result<Void, AdapterError> {
        guard FileManager.default.fileExists(atPath: "/Applications/Google Chrome.app") else {
            return .failure(.unavailable("Chrome not installed"))
        }
        let label = action == "NEXT_SLIDE" ? "Next slide" : "Previous slide"
        let js = "(function(){const b=document.querySelector('[aria-label=\"\(label)\"]');if(b&&b.getBoundingClientRect().width>0){b.click();return 'CLICKED';}return 'NO_BTN';})()"
        let escapedJS = js.replacingOccurrences(of: "\\", with: "\\\\").replacingOccurrences(of: "\"", with: "\\\"")
        let script = """
        if application "Google Chrome" is not running then return "NONE"
        tell application "Google Chrome"
            repeat with w in windows
                repeat with t in tabs of w
                    if URL of t contains "docs.google.com/presentation" then
                        try
                            set r to execute t javascript "\(escapedJS)"
                            if r is "CLICKED" then return "CLICKED"
                        end try
                    end if
                end repeat
            end repeat
            return "NONE"
        end tell
        """
        let res = ShellRunner.run(executable: "/usr/bin/osascript", arguments: ["-e", script], timeout: 2.0)
        return res.stdout == "CLICKED" ? .success(()) : .failure(.sourceNotFound("Presenter View button not found"))
    }

    private enum ChromeFocusResult {
        case focusedSlides
        case focusedPDF
        case focusedCanva
        case none
    }

    private func focusChromePresentationTab() -> ChromeFocusResult {
        guard FileManager.default.fileExists(atPath: "/Applications/Google Chrome.app") else { return .none }
        let script = """
        if application "Google Chrome" is not running then return "NONE"
        tell application "Google Chrome"
            repeat with w in windows
                set activeU to URL of active tab of w
                if activeU contains "docs.google.com/presentation" and activeU does not contain "/presenter" then
                    set index of w to 1
                    activate
                    return "SLIDES"
                end if
                if activeU contains ".pdf" then
                    set index of w to 1
                    activate
                    return "PDF"
                end if
                if activeU contains "canva.com/design" then
                    set index of w to 1
                    activate
                    return "CANVA"
                end if
            end repeat
            repeat with w in windows
                set tIdx to 0
                repeat with t in tabs of w
                    set tIdx to tIdx + 1
                    set u to URL of t
                    if u contains "docs.google.com/presentation" and u does not contain "/presenter" then
                        set active tab index of w to tIdx
                        set index of w to 1
                        activate
                        return "SLIDES"
                    end if
                end repeat
            end repeat
            repeat with w in windows
                set tIdx to 0
                repeat with t in tabs of w
                    set tIdx to tIdx + 1
                    if URL of t contains ".pdf" then
                        set active tab index of w to tIdx
                        set index of w to 1
                        activate
                        return "PDF"
                    end if
                end repeat
            end repeat
            return "NONE"
        end tell
        """
        let res = ShellRunner.run(executable: "/usr/bin/osascript", arguments: ["-e", script], timeout: 2.0)
        switch res.stdout {
        case "SLIDES": return .focusedSlides
        case "PDF": return .focusedPDF
        case "CANVA": return .focusedCanva
        default: return .none
        }
    }

    private func queryChromePresentationState() -> PresentationStateSnapshot? {
        guard FileManager.default.fileExists(atPath: "/Applications/Google Chrome.app") else { return nil }
        let slidesJS = #"""
        (function(){
          const presentIframe=document.querySelector('iframe.punch-present-iframe');
          const hasPresentIframe=Boolean(presentIframe);
          const docs=[];
          if(presentIframe){
            try{if(presentIframe.contentDocument)docs.push(presentIframe.contentDocument);}catch(e){}
          }
          document.querySelectorAll('iframe').forEach(function(f){
            if(f===presentIframe)return;
            try{if(f.contentDocument)docs.push(f.contentDocument);}catch(e){}
          });
          docs.push(document);
          function readText(el){
            if(!el)return '';
            const t=(el.textContent||el.innerText||'').replace(/\s+/g,' ').trim();
            return t;
          }
          function parseSlideNums(raw){
            if(!raw)return null;
            const frac=raw.match(/(\d+)\s*(?:\/|of)\s*(\d+)/i);
            if(frac){
              const i=parseInt(frac[1],10);
              const t=parseInt(frac[2],10);
              if(i>0&&t>0&&i<=2000&&t<=2000)return {i:String(i),t:String(t)};
            }
            const labelled=raw.match(/Slide\s+(\d+)/i);
            if(labelled){
              const i=parseInt(labelled[1],10);
              if(i>0&&i<=2000)return {i:String(i),t:''};
            }
            const only=raw.match(/^\s*(\d+)\s*$/);
            if(only){
              const i=parseInt(only[1],10);
              if(i>0&&i<=2000)return {i:String(i),t:''};
            }
            return null;
          }
          let notes='';
          let hasPresenter=/\/presenter(\b|$)/.test(location.pathname);
          let inShow=hasPresenter||/\/present(\b|$)/.test(location.pathname)||hasPresentIframe;
          let idx='';
          let tot='';
          for(let d=0;d<docs.length;d++){
            const doc=docs[d];
            const isOuterWithPresentIframe=(doc===document&&hasPresentIframe);
            const n=doc.querySelector('.punch-viewer-speakernotes-text-body-scrollable,.punch-viewer-speakernotes-text-container,.punch-viewer-speakernotes-page,[aria-label*="Speaker notes"]');
            if(n){
              hasPresenter=true;
              inShow=true;
              if(!notes){
                const blocks=Array.from(n.querySelectorAll('p,li')).filter(function(el){
                  if(el.tagName==='P'&&el.closest('li'))return false;
                  return true;
                });
                if(blocks.length>0){
                  const parts=[];
                  let prevTag='';
                  let prevList=null;
                  blocks.forEach(function(el){
                    const raw=(el.innerText||'').replace(/\r?\n/g,' ').replace(/[ \t\u00a0]+/g,' ').trim();
                    if(!raw)return;
                    if(el.tagName==='LI'){
                      const parent=el.parentElement;
                      const isOL=parent&&parent.tagName==='OL';
                      let prefix='• ';
                      if(isOL){
                        const liIdx=Array.from(parent.children).filter(function(c){return c.tagName==='LI';}).indexOf(el)+1;
                        prefix=liIdx+'. ';
                      }
                      let depth=0;
                      let cur=parent;
                      while(cur&&cur!==n){
                        if(cur.tagName==='UL'||cur.tagName==='OL')depth++;
                        cur=cur.parentElement;
                      }
                      const indent=depth>1?'  '.repeat(Math.min(depth-1,2)):'';
                      const sep=(parts.length>0&&(prevTag!=='LI'||prevList!==parent))?'\n\n':(parts.length>0?'\n':'');
                      parts.push(sep+indent+prefix+raw);
                      prevList=parent;
                    }else{
                      const sep=parts.length>0?'\n\n':'';
                      parts.push(sep+raw);
                      prevList=null;
                    }
                    prevTag=el.tagName;
                  });
                  notes=parts.join('').trim();
                }else{
                  notes=(n.innerText||'').trim();
                }
              }
            }
            if(doc.querySelector('.punch-viewer-content,.punch-viewer-container,.punch-viewer-navbar'))inShow=true;
            if(!idx||!tot){
              const pvEl=doc.querySelector('.punch-viewer-speakernotes-page-number');
              const pvParsed=parseSlideNums(readText(pvEl))||parseSlideNums(pvEl?.getAttribute?.('aria-label')||'');
              if(pvParsed){
                if(!idx&&pvParsed.i)idx=pvParsed.i;
                if(!tot&&pvParsed.t)tot=pvParsed.t;
              }
            }
            if(!idx||!tot){
              const navEls=doc.querySelectorAll('.punch-viewer-nav-label,.punch-viewer-navbar .docs-material-menu-button-flat-default-caption,.punch-viewer-nav-rounded-container .docs-material-menu-button-flat-default-caption,.punch-viewer-navbar [role="listbox"],.punch-viewer-navbar [aria-haspopup="listbox"]');
              for(let k=0;k<navEls.length;k++){
                const el=navEls[k];
                const parsed=parseSlideNums(readText(el))||parseSlideNums(el.getAttribute('aria-label')||'');
                if(parsed){
                  if(!idx&&parsed.i)idx=parsed.i;
                  if(!tot&&parsed.t)tot=parsed.t;
                  if(idx&&tot)break;
                }
              }
            }
            if(!idx||!tot){
              const opts=Array.from(doc.querySelectorAll('.punch-viewer-nav-menu [role="option"],.punch-viewer-navbar [role="option"],[role="listbox"] [role="option"]'));
              if(opts.length>0){
                if(!tot)tot=String(opts.length);
                if(!idx){
                  const selIdx=opts.findIndex(function(o){
                    const cls=o.className||'';
                    return o.getAttribute('aria-selected')==='true'||(typeof cls==='string'&&(cls.indexOf('goog-option-selected')>=0||cls.indexOf('goog-menuitem-highlight')>=0));
                  });
                  if(selIdx>=0)idx=String(selIdx+1);
                }
              }
            }
            if(!idx||!tot){
              const stageEls=doc.querySelectorAll('.punch-viewer-content,.punch-viewer-svgpage-svgcontainer,[role="region"][aria-roledescription="slide"]');
              for(let s=0;s<stageEls.length;s++){
                const el=stageEls[s];
                const pos=el.getAttribute('aria-posinset');
                const size=el.getAttribute('aria-setsize');
                if(!idx&&pos&&/^\d+$/.test(pos))idx=pos;
                if(!tot&&size&&/^\d+$/.test(size))tot=size;
                if(!idx){
                  const p=parseSlideNums(el.getAttribute('aria-label')||'');
                  if(p){
                    if(p.i)idx=p.i;
                    if(!tot&&p.t)tot=p.t;
                  }
                }
                if(idx&&tot)break;
              }
            }
            const thumbs=Array.from(doc.querySelectorAll('.punch-filmstrip-thumbnail'));
            if(thumbs.length>0){
              if(!tot)tot=String(thumbs.length);
              if(!idx&&!isOuterWithPresentIframe){
                const selIdx=thumbs.findIndex(function(th){return th.getAttribute('aria-selected')==='true';});
                if(selIdx>=0)idx=String(selIdx+1);
                else{
                  const selEl=doc.querySelector('.punch-filmstrip-selected-thumbnail-pagenumber');
                  const selPage=readText(selEl).match(/\d+/)?.[0];
                  if(selPage)idx=selPage;
                }
              }
            }
          }
          return JSON.stringify({notes:notes,idx:idx,tot:tot,inShow:inShow,hasPresenter:hasPresenter});
        })()
        """#
        let escapedSlidesJS = slidesJS
            .replacingOccurrences(of: "\n", with: " ")
            .replacingOccurrences(of: "\\", with: "\\\\")
            .replacingOccurrences(of: "\"", with: "\\\"")
        let script = """
        if application "Google Chrome" is not running then return ""
        tell application "Google Chrome"
            set foundKind to ""
            set foundTitle to ""
            set foundNotes to ""
            set foundInShow to false
            set jsDisabled to false

            repeat with w in windows
                repeat with t in tabs of w
                    set u to URL of t
                    if u contains "docs.google.com/presentation" then
                        if foundKind is "" then
                            set foundKind to "SLIDES"
                            set foundTitle to title of t
                        end if
                        if (u contains "/presenter") or (u contains "/present?") or (u contains "/present#") then
                            set foundInShow to true
                        end if
                        try
                            set jsRes to execute t javascript "\(escapedSlidesJS)"
                            if jsRes is not "" then
                                if foundNotes is "" then
                                    set foundNotes to jsRes
                                else
                                    set foundNotes to foundNotes & "|||TAB|||" & jsRes
                                end if
                            end if
                        on error errMsg
                            if errMsg contains "JavaScript through AppleScript is turned off" then
                                set jsDisabled to true
                            end if
                        end try
                    else if (foundKind is "") and (u contains ".pdf") then
                        set foundKind to "PDF"
                        set foundTitle to title of t
                    else if (foundKind is "") and (u contains "canva.com/design") then
                        set foundKind to "CANVA"
                        set foundTitle to title of t
                    end if
                end repeat
            end repeat

            if foundKind is "" then return ""
            return foundKind & ":::" & foundTitle & ":::" & (jsDisabled as string) & ":::" & (foundInShow as string) & ":::" & foundNotes
        end tell
        """
        let res = ShellRunner.run(executable: "/usr/bin/osascript", arguments: ["-e", script], timeout: 2.5)
        guard res.status == 0, !res.stdout.isEmpty else { return nil }
        let parts = res.stdout.components(separatedBy: ":::")
        guard parts.count >= 5 else { return nil }
        let kind = parts[0]
        let rawTitle = parts[1]
        let title = Self.cleanTitle(rawTitle) ?? rawTitle
        let jsDisabled = parts[2].lowercased() == "true"
        var inSlideshow = parts[3].lowercased() == "true"
        var hasPresenterView = false
        let jsonStr = parts[4...].joined(separator: ":::")

        if kind == "PDF" {
            return PresentationStateSnapshot(
                activeApp: "Chrome PDF",
                activeTitle: title,
                adapterId: "pdf",
                notes: nil,
                notesStatus: "PDF presentations do not have speaker notes.",
                capabilities: ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "FIRST_SLIDE", "LAST_SLIDE", "PREVIEW", "REFRESH"]
            )
        }
        if kind == "CANVA" {
            return PresentationStateSnapshot(
                activeApp: "Canva (Chrome)",
                activeTitle: title,
                adapterId: "canva",
                notes: nil,
                notesStatus: "Canva does not expose speaker notes to external apps.",
                capabilities: ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "BLACK_SCREEN", "PREVIEW", "REFRESH"]
            )
        }

        let merged = Self.mergeGoogleSlidesChunks(jsonStr.components(separatedBy: "|||TAB|||"))
        let notes = merged.notes
        let currentSlide = merged.currentSlide
        let totalSlides = merged.totalSlides
        if merged.inSlideshow {
            inSlideshow = true
        }
        hasPresenterView = merged.hasPresenterView

        lock.lock()
        lastHadPresenterView = hasPresenterView
        lock.unlock()

        let status: String?
        if notes != nil {
            status = nil
        } else if jsDisabled {
            status = "Enable Chrome -> View -> Developer -> Allow JavaScript from Apple Events for Google Slides notes."
        } else {
            status = "Open Presenter View in Google Slides to mirror speaker notes here."
        }

        return PresentationStateSnapshot(
            activeApp: "Google Slides",
            activeTitle: title,
            adapterId: "google_slides",
            inSlideshow: inSlideshow,
            currentSlide: currentSlide,
            totalSlides: totalSlides,
            notes: notes,
            notesStatus: status,
            capabilities: ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "BLACK_SCREEN", "WHITE_SCREEN", "FIRST_SLIDE", "LAST_SLIDE", "NOTES", "PREVIEW", "REFRESH"]
        )
    }

    // MARK: - Optional window slide preview (requires Screen Recording permission)

    private static func captureWindowPreviewBase64(forBundleId bundleId: String) -> String? {
        guard let app = NSRunningApplication.runningApplications(withBundleIdentifier: bundleId).first else {
            return nil
        }
        let targetPID = app.processIdentifier
        guard let windowInfo = CGWindowListCopyWindowInfo([.optionOnScreenOnly, .excludeDesktopElements], kCGNullWindowID) as? [[String: Any]] else {
            return nil
        }

        var bestWindowID: CGWindowID?
        var bestArea: Double = 0
        for win in windowInfo {
            guard let ownerPID = win[kCGWindowOwnerPID as String] as? pid_t, ownerPID == targetPID,
                  let layer = win[kCGWindowLayer as String] as? Int, layer == 0,
                  let wid = win[kCGWindowNumber as String] as? CGWindowID,
                  let bounds = win[kCGWindowBounds as String] as? [String: Any],
                  let width = (bounds["Width"] as? NSNumber)?.doubleValue,
                  let height = (bounds["Height"] as? NSNumber)?.doubleValue,
                  width >= 200, height >= 150 else {
                continue
            }
            let area = width * height
            if area > bestArea {
                bestArea = area
                bestWindowID = wid
            }
        }

        guard let wid = bestWindowID else { return nil }
        let tmp = FileManager.default.temporaryDirectory
            .appendingPathComponent("macmedia-preview-\(UUID().uuidString).jpg")
        defer { try? FileManager.default.removeItem(at: tmp) }

        let cap = ShellRunner.run(executable: "/usr/sbin/screencapture", arguments: ["-x", "-t", "jpg", "-l", "\(wid)", tmp.path], timeout: 3.0)
        guard cap.status == 0, FileManager.default.fileExists(atPath: tmp.path) else { return nil }

        // Native in-memory ImageIO thumbnailing replaces spawning /usr/bin/sips.
        let data = Self.downscaleJPEG(at: tmp, maxPixelSize: 640, quality: 0.55)
            ?? (try? Data(contentsOf: tmp))
        guard let data, !data.isEmpty, data.count <= 220_000 else {
            return nil
        }
        return data.base64EncodedString()
    }

    private static func downscaleJPEG(at url: URL, maxPixelSize: Int, quality: CGFloat) -> Data? {
        guard let source = CGImageSourceCreateWithURL(url as CFURL, nil) else { return nil }
        let thumbOpts: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: maxPixelSize
        ]
        guard let cgImage = CGImageSourceCreateThumbnailAtIndex(source, 0, thumbOpts as CFDictionary) else {
            return nil
        }
        let mutableData = NSMutableData()
        guard let dest = CGImageDestinationCreateWithData(
            mutableData,
            UTType.jpeg.identifier as CFString,
            1,
            nil
        ) else {
            return nil
        }
        CGImageDestinationAddImage(dest, cgImage, [kCGImageDestinationLossyCompressionQuality: quality] as CFDictionary)
        guard CGImageDestinationFinalize(dest) else { return nil }
        return mutableData as Data
    }

    /// Merges per-tab JSON payloads from Google Slides so active Presenter View / Slideshow tabs
    /// always take priority over a frozen background `/edit` tab for slide numbering.
    public static func mergeGoogleSlidesChunks(_ chunks: [String]) -> (notes: String?, currentSlide: Int?, totalSlides: Int?, inSlideshow: Bool, hasPresenterView: Bool) {
        struct ParsedChunk {
            let rank: Int
            let notes: String?
            let idx: Int?
            let tot: Int?
            let inShow: Bool
            let hasPresenter: Bool
        }

        var parsed: [ParsedChunk] = []
        for chunk in chunks {
            let trimmed = chunk.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !trimmed.isEmpty,
                  let data = trimmed.data(using: .utf8),
                  let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
                continue
            }
            let hasPresenter = (obj["hasPresenter"] as? Bool) ?? false
            let inShow = ((obj["inShow"] as? Bool) ?? false) || hasPresenter
            let rank = hasPresenter ? 3 : (inShow ? 2 : 1)
            let rawNotes = (obj["notes"] as? String).map { Self.normalizeNotes($0) }
            let cleanNotes = (rawNotes?.isEmpty == false) ? rawNotes : nil
            let idx = (obj["idx"] as? String).flatMap { Int($0) }.flatMap { $0 > 0 ? $0 : nil }
            let tot = (obj["tot"] as? String).flatMap { Int($0) }.flatMap { $0 > 0 ? $0 : nil }
            parsed.append(ParsedChunk(rank: rank, notes: cleanNotes, idx: idx, tot: tot, inShow: inShow, hasPresenter: hasPresenter))
        }

        let sorted = parsed.sorted { $0.rank > $1.rank }
        let notes = sorted.compactMap { $0.notes }.first
        let currentSlide = sorted.compactMap { $0.idx }.first
        let totalSlides = sorted.compactMap { $0.tot }.first
        let inSlideshow = sorted.contains { $0.inShow }
        let hasPresenterView = sorted.contains { $0.hasPresenter }
        return (notes, currentSlide, totalSlides, inSlideshow, hasPresenterView)
    }

    private static func isAppRunning(bundleId: String) -> Bool {
        !NSRunningApplication.runningApplications(withBundleIdentifier: bundleId).isEmpty
    }
}
