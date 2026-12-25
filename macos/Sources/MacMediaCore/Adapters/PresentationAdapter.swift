import Foundation
import AppKit
import CoreGraphics

/// Smart capability-based presentation controller supporting:
/// - Google Slides (Chrome tab detection/focus + Presenter View speaker notes via JS)
/// - Microsoft PowerPoint (native AppleScript slide control, slide count, speaker notes)
/// - Apple Keynote (native AppleScript slide control, slide count, presenter notes)
/// - PDF presentations (Chrome PDF tabs + Preview / Acrobat)
/// - Generic keyboard fallback (Canva, Gamma, LibreOffice, browsers)
public final class PresentationAdapter: @unchecked Sendable {
    public init() {}

    public func supportedAdapters() -> [AdapterCapabilityInfo] {
        let baseCaps = ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "BLACK_SCREEN", "WHITE_SCREEN", "FIRST_SLIDE", "LAST_SLIDE", "CUSTOM_SHORTCUT", "REFRESH"]
        return [
            AdapterCapabilityInfo(id: "google_slides", name: "Google Slides (Chrome)", available: true, capabilities: baseCaps + ["NOTES"], note: "Auto-focuses deck tab; notes require Presenter View + Chrome Apple Events JS"),
            AdapterCapabilityInfo(id: "powerpoint", name: "Microsoft PowerPoint", available: true, capabilities: baseCaps + ["NOTES", "SLIDE_NUMBER"], note: "Native AppleScript control + speaker notes"),
            AdapterCapabilityInfo(id: "keynote", name: "Apple Keynote", available: true, capabilities: baseCaps + ["NOTES", "SLIDE_NUMBER"], note: "Native AppleScript control + presenter notes"),
            AdapterCapabilityInfo(id: "pdf", name: "PDF Presentation (Browser / Preview / Acrobat)", available: true, capabilities: ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "FIRST_SLIDE", "LAST_SLIDE", "REFRESH"], note: "Focuses Chrome PDF tab or frontmost PDF viewer"),
            AdapterCapabilityInfo(id: "generic", name: "Generic Keyboard Fallback", available: true, capabilities: ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "BLACK_SCREEN", "WHITE_SCREEN", "CUSTOM_SHORTCUT", "REFRESH"])
        ]
    }

    public func currentState() -> PresentationStateSnapshot {
        let front = NSWorkspace.shared.frontmostApplication
        let bundleId = front?.bundleIdentifier
        let appName = front?.localizedName

        // 1. Native PowerPoint
        if bundleId == "com.microsoft.Powerpoint", let pp = queryPowerPointState() {
            return pp
        }
        // 2. Native Keynote
        if bundleId == "com.apple.iWork.Keynote", let kn = queryKeynoteState() {
            return kn
        }
        // 3. Preview / Acrobat PDF
        if bundleId == "com.apple.Preview" || bundleId == "com.adobe.Reader" {
            return PresentationStateSnapshot(
                activeApp: appName ?? "PDF Viewer",
                activeTitle: nil,
                adapterId: "pdf",
                notes: nil,
                notesStatus: "PDF viewers do not have speaker notes.",
                capabilities: ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "FIRST_SLIDE", "LAST_SLIDE", "REFRESH"]
            )
        }
        // 4. LibreOffice Impress
        if bundleId == "org.libreoffice.script" {
            return PresentationStateSnapshot(
                activeApp: appName ?? "LibreOffice Impress",
                activeTitle: nil,
                adapterId: "libreoffice",
                notes: nil,
                notesStatus: "Speaker notes not yet supported for LibreOffice.",
                capabilities: ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "BLACK_SCREEN", "WHITE_SCREEN", "REFRESH"]
            )
        }
        // 5. Google Chrome (Google Slides / PDF tab / Canva fallback)
        if bundleId == "com.google.Chrome" || bundleId == nil {
            if let chromeState = queryChromePresentationState() {
                return chromeState
            }
        }
        // Also check background PowerPoint / Keynote / Google Slides tab if user switched briefly
        if let gs = queryChromePresentationState() {
            return gs
        }
        if Self.isAppRunning(bundleId: "com.microsoft.Powerpoint"), let pp = queryPowerPointState() {
            return pp
        }
        if Self.isAppRunning(bundleId: "com.apple.iWork.Keynote"), let kn = queryKeynoteState() {
            return kn
        }

        return PresentationStateSnapshot(
            activeApp: appName,
            activeTitle: nil,
            adapterId: "generic",
            notes: nil,
            notesStatus: "Open Google Slides, PowerPoint, Keynote, or a PDF presentation.",
            capabilities: ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "BLACK_SCREEN", "WHITE_SCREEN", "CUSTOM_SHORTCUT", "REFRESH"]
        )
    }

    public func execute(action: String, shortcutKey: String? = nil, modifiers: [String] = []) -> Result<Void, AdapterError> {
        let upper = action.uppercased()
        if upper == "REFRESH" {
            return .success(())
        }

        let frontBundle = NSWorkspace.shared.frontmostApplication?.bundleIdentifier

        // 1. Native PowerPoint (use AppleScript when PowerPoint is frontmost or active slideshow)
        if frontBundle == "com.microsoft.Powerpoint" || (frontBundle != "com.google.Chrome" && frontBundle != "com.apple.Preview" && frontBundle != "com.adobe.Reader" && frontBundle != "com.apple.iWork.Keynote" && Self.isAppRunning(bundleId: "com.microsoft.Powerpoint")) {
            if case .success = executePowerPoint(action: upper) {
                return .success(())
            }
        }

        // 2. Native Keynote
        if frontBundle == "com.apple.iWork.Keynote" || (frontBundle != "com.google.Chrome" && frontBundle != "com.apple.Preview" && frontBundle != "com.adobe.Reader" && Self.isAppRunning(bundleId: "com.apple.iWork.Keynote")) {
            if case .success = executeKeynote(action: upper) {
                return .success(())
            }
        }

        // 3. Google Chrome presentation tabs (Google Slides or PDF tab) — ensure the deck tab has focus!
        if frontBundle == "com.google.Chrome" || (frontBundle != "com.apple.Preview" && frontBundle != "com.adobe.Reader") {
            let focusOutcome = focusChromePresentationTab()
            if focusOutcome == .focusedSlides || focusOutcome == .focusedPDF || focusOutcome == .focusedCanva {
                // Brief pause so Chrome completes window/tab focus before CGEvent lands.
                Thread.sleep(forTimeInterval: 0.06)
            }
        }

        // 4. Universal CGEvent keyboard injection
        switch upper {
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
        case "PAUSE_RESUME":
            return SystemAdapter.sendKey(keyCode: 49)  // Space
        case "FIRST_SLIDE":
            return SystemAdapter.sendKey(keyCode: 115) // Home
        case "LAST_SLIDE":
            return SystemAdapter.sendKey(keyCode: 119) // End
        case "START":
            let state = currentState()
            switch state.adapterId {
            case "keynote":
                return SystemAdapter.sendKey(keyCode: 35, modifiers: [.maskCommand, .maskAlternate]) // Cmd+Opt+P
            case "powerpoint":
                return SystemAdapter.sendKey(keyCode: 36, modifiers: [.maskCommand, .maskShift]) // Cmd+Shift+Enter
            case "pdf":
                if frontBundle == "com.adobe.Reader" {
                    return SystemAdapter.sendKey(keyCode: 37, modifiers: [.maskCommand]) // Cmd+L (Acrobat fullscreen)
                }
                return SystemAdapter.sendKey(keyCode: 3, modifiers: [.maskCommand, .maskControl]) // Cmd+Ctrl+F (Preview fullscreen)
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

    // MARK: - PowerPoint (AppleScript)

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
                                if noteText is not "" then set noteText to noteText & linefeed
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
        let notes = parts[4...].joined(separator: ":::").trimmingCharacters(in: .whitespacesAndNewlines)
        return PresentationStateSnapshot(
            activeApp: "PowerPoint",
            activeTitle: title,
            adapterId: "powerpoint",
            inSlideshow: inShow,
            currentSlide: (current ?? 0) > 0 ? current : nil,
            totalSlides: (total ?? 0) > 0 ? total : nil,
            notes: notes.isEmpty ? nil : String(notes.prefix(4000)),
            notesStatus: notes.isEmpty ? "No speaker notes on this slide." : nil,
            capabilities: ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "BLACK_SCREEN", "WHITE_SCREEN", "FIRST_SLIDE", "LAST_SLIDE", "NOTES", "SLIDE_NUMBER", "REFRESH"]
        )
    }

    private func executePowerPoint(action: String) -> Result<Void, AdapterError> {
        let script: String
        switch action {
        case "NEXT_SLIDE":
            script = "tell application \"Microsoft PowerPoint\" to if (count of slide show windows) > 0 then go to next slide slide show view of slide show window 1 else error \"NOT_IN_SHOW\""
        case "PREV_SLIDE":
            script = "tell application \"Microsoft PowerPoint\" to if (count of slide show windows) > 0 then go to previous slide slide show view of slide show window 1 else error \"NOT_IN_SHOW\""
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
        let notes = parts[4...].joined(separator: ":::").trimmingCharacters(in: .whitespacesAndNewlines)
        return PresentationStateSnapshot(
            activeApp: "Keynote",
            activeTitle: parts[0],
            adapterId: "keynote",
            inSlideshow: parts[1].lowercased() == "true",
            currentSlide: Int(parts[2]),
            totalSlides: Int(parts[3]),
            notes: notes.isEmpty ? nil : String(notes.prefix(4000)),
            notesStatus: notes.isEmpty ? "No presenter notes on this slide." : nil,
            capabilities: ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "BLACK_SCREEN", "WHITE_SCREEN", "FIRST_SLIDE", "LAST_SLIDE", "NOTES", "SLIDE_NUMBER", "REFRESH"]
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

    // MARK: - Google Chrome (Google Slides + PDF tabs + Canva)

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
            set winIdx to 0
            repeat with w in windows
                set winIdx to winIdx + 1
                set activeU to URL of active tab of w
                if activeU contains "docs.google.com/presentation" and activeU does not contain "/presenter" then
                    set index of w to 1
                    activate
                    return "SLIDES"
                end if
                if (activeU contains ".pdf") then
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
            set winIdx to 0
            repeat with w in windows
                set winIdx to winIdx + 1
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
                    set u to URL of t
                    if u contains ".pdf" then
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
            set notesStatus to ""
            set curSlide to ""
            set totSlide to ""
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
                            set jsRes to execute t javascript "(function(){const n=document.querySelector('.punch-viewer-speakernotes-text-container,[aria-label*=\"Speaker notes\"],.punch-viewer-speakernotes-page');const notes=n?n.innerText.trim():'';const c=document.querySelector('.punch-viewer-nav-rounded-box .goog-inline-block, .docs-gm .punch-viewer-nav-v2');const m=document.body.innerText.match(/(\\d+)\\s*\\/\\s*(\\d+)/);const idx=document.querySelector('.punch-viewer-speakernotes-page-number, .punch-viewer-nav-label')?.innerText?.match(/\\d+/)?.[0]||'';return JSON.stringify({notes:notes,idx:idx||(m?m[1]:''),tot:(m?m[2]:'')});})()"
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
                capabilities: ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "FIRST_SLIDE", "LAST_SLIDE", "REFRESH"]
            )
        }
        if kind == "CANVA" {
            return PresentationStateSnapshot(
                activeApp: "Canva (Chrome)",
                activeTitle: title,
                adapterId: "canva",
                notes: nil,
                notesStatus: "Canva does not expose speaker notes to external apps.",
                capabilities: ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "BLACK_SCREEN", "REFRESH"]
            )
        }

        // Google Slides
        var notes: String? = nil
        var currentSlide: Int? = nil
        var totalSlides: Int? = nil
        if let data = jsonStr.data(using: .utf8),
           let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
            if let n = obj["notes"] as? String, !n.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                notes = String(n.trimmingCharacters(in: .whitespacesAndNewlines).prefix(4000))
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
            capabilities: ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "BLACK_SCREEN", "WHITE_SCREEN", "FIRST_SLIDE", "LAST_SLIDE", "NOTES", "REFRESH"]
        )
    }

    private static func isAppRunning(bundleId: String) -> Bool {
        !NSRunningApplication.runningApplications(withBundleIdentifier: bundleId).isEmpty
    }
}
