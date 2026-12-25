import Foundation
import AppKit
import CoreGraphics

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

        // 1. PowerPoint frontmost — NEVER fall through to Chrome!
        if frontBundle == Self.powerPointBundle {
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

        // 4. Chrome frontmost (or background presentation) — prefer Slides Presenter View JS button first for Next/Prev!
        if upper == "NEXT_SLIDE" || upper == "PREV_SLIDE" {
            if case .success = executeGoogleSlidesViaPresenterView(action: upper) {
                return .success(())
            }
        }

        // If user isn't in Chrome and PowerPoint/Keynote IS running in background, honor the active native app first.
        if frontBundle != Self.chromeBundle {
            if Self.isAppRunning(bundleId: Self.powerPointBundle),
               case .success = executePowerPoint(action: upper) {
                return .success(())
            }
            if Self.isAppRunning(bundleId: Self.keynoteBundle),
               case .success = executeKeynote(action: upper) {
                return .success(())
            }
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

    /// Fixes Google Slides Presenter View DOM quirks where `innerText` inserts a newline
    /// between individual word spans while keeping real paragraph breaks and bullet lists.
    public static func normalizeNotes(_ raw: String) -> String {
        let unified = raw
            .replacingOccurrences(of: "\r\n", with: "\n")
            .replacingOccurrences(of: "\r", with: "\n")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        guard !unified.isEmpty else { return "" }

        let paragraphs = unified.components(separatedBy: "\n\n")
        var cleanedParagraphs: [String] = []

        for para in paragraphs {
            let lines = para
                .components(separatedBy: "\n")
                .map { $0.trimmingCharacters(in: .whitespaces) }
                .filter { !$0.isEmpty }
            guard !lines.isEmpty else { continue }

            // Detect word-per-line DOM output: mostly short lines without sentence punctuation or bullet markers.
            let singleWordOrFragmentCount = lines.filter { line in
                let isBullet = line.hasPrefix("-") || line.hasPrefix("•") || line.hasPrefix("*")
                let isNumbered = line.range(of: #"^\d+[\.\)]\s"#, options: .regularExpression) != nil
                let endsSentence = line.hasSuffix(".") || line.hasSuffix("?") || line.hasSuffix("!") || line.hasSuffix(":")
                let wordCount = line.split(separator: " ").count
                return !isBullet && !isNumbered && !endsSentence && wordCount <= 2
            }.count

            if lines.count >= 3 && Double(singleWordOrFragmentCount) / Double(lines.count) >= 0.5 {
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

    // MARK: - PowerPoint (AppleScript — both Slide Show and Edit mode)

    private func queryPowerPointState() -> PresentationStateSnapshot? {
        let script = """
        if application "Microsoft PowerPoint" is not running then return ""
        tell application "Microsoft PowerPoint"
            if (count of presentations) is 0 then return ""
            set pres to active presentation
            set pName to name of pres
            set totalCount to count of slides of pres
            set inShow to false
            set idx to 1
            try
                if (count of slide show windows) > 0 then
                    set inShow to true
                    set idx to slide number of slide show view of slide show window 1
                else
                    set idx to slide index of slide range of selection of document window 1
                end if
            on error
                set idx to 1
            end try
            set noteText to ""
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
            return pName & ":::" & (inShow as string) & ":::" & (idx as string) & ":::" & (totalCount as string) & ":::" & noteText
        end tell
        """
        let res = ShellRunner.run(executable: "/usr/bin/osascript", arguments: ["-e", script], timeout: 2.5)
        guard res.status == 0, !res.stdout.isEmpty else { return nil }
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
            activeTitle: title,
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
            activeTitle: parts[0],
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
        let script = #"""
        if application "Google Chrome" is not running then return ""
        tell application "Google Chrome"
            set foundKind to ""
            set foundTitle to ""
            set foundNotes to ""
            set jsDisabled to false

            repeat with w in windows
                repeat with t in tabs of w
                    set u to URL of t
                    if u contains "docs.google.com/presentation" then
                        if foundKind is "" then
                            set foundKind to "SLIDES"
                            set foundTitle to title of t
                        end if
                        try
                            set jsRes to execute t javascript "(function(){const n=document.querySelector('.punch-viewer-speakernotes-text-body-scrollable,.punch-viewer-speakernotes-text-container,.punch-viewer-speakernotes-page,[aria-label*=\"Speaker notes\"]');const notes=n?n.innerText.trim():'';const m=document.body.innerText.match(/(\\d+)\\s*\\/\\s*(\\d+)/);const idx=document.querySelector('.punch-viewer-speakernotes-page-number,.punch-viewer-nav-label')?.innerText?.match(/\\d+/)?.[0]||'';return JSON.stringify({notes:notes,idx:idx||(m?m[1]:''),tot:(m?m[2]:'')});})()"
                            if jsRes is not "" then
                                set foundNotes to jsRes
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
            return foundKind & ":::" & foundTitle & ":::" & (jsDisabled as string) & ":::" & foundNotes
        end tell
        """#
        let res = ShellRunner.run(executable: "/usr/bin/osascript", arguments: ["-e", script], timeout: 2.5)
        guard res.status == 0, !res.stdout.isEmpty else { return nil }
        let parts = res.stdout.components(separatedBy: ":::")
        guard parts.count >= 4 else { return nil }
        let kind = parts[0]
        let title = parts[1]
        let jsDisabled = parts[2].lowercased() == "true"
        let jsonStr = parts[3...].joined(separator: ":::")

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

        var notes: String? = nil
        var currentSlide: Int? = nil
        var totalSlides: Int? = nil
        if let data = jsonStr.data(using: .utf8),
           let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
            if let n = obj["notes"] as? String {
                let cleaned = Self.normalizeNotes(n)
                if !cleaned.isEmpty { notes = cleaned }
            }
            if let iStr = obj["idx"] as? String, let i = Int(iStr), i > 0 {
                currentSlide = i
            }
            if let tStr = obj["tot"] as? String, let t = Int(tStr), t > 0 {
                totalSlides = t
            }
        }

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

        // Downscale to 640px max edge and lower JPEG quality (~20–45 KB payload).
        _ = ShellRunner.run(executable: "/usr/bin/sips", arguments: ["-Z", "640", "-s", "formatOptions", "55", tmp.path], timeout: 3.0)

        guard let data = try? Data(contentsOf: tmp), !data.isEmpty, data.count <= 220_000 else {
            return nil
        }
        return data.base64EncodedString()
    }

    private static func isAppRunning(bundleId: String) -> Bool {
        !NSRunningApplication.runningApplications(withBundleIdentifier: bundleId).isEmpty
    }
}
