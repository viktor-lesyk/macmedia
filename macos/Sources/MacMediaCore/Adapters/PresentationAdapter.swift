import Foundation
import AppKit
import CoreGraphics

/// Capability-based presentation controller supporting Google Slides, PowerPoint,
/// Keynote, PDF viewers, Canva, Gamma, LibreOffice Impress, and generic keyboard fallback.
public final class PresentationAdapter: @unchecked Sendable {
    public init() {}

    public func supportedAdapters() -> [AdapterCapabilityInfo] {
        let baseCaps = ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "BLACK_SCREEN", "WHITE_SCREEN", "FIRST_SLIDE", "LAST_SLIDE", "CUSTOM_SHORTCUT"]
        return [
            AdapterCapabilityInfo(id: "google_slides", name: "Google Slides (Chrome)", available: true, capabilities: baseCaps, note: "Keyboard adapter; no OAuth required"),
            AdapterCapabilityInfo(id: "powerpoint", name: "Microsoft PowerPoint", available: true, capabilities: baseCaps),
            AdapterCapabilityInfo(id: "keynote", name: "Apple Keynote", available: true, capabilities: baseCaps),
            AdapterCapabilityInfo(id: "pdf", name: "PDF Viewer (Preview / Acrobat)", available: true, capabilities: ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "FIRST_SLIDE", "LAST_SLIDE"]),
            AdapterCapabilityInfo(id: "generic", name: "Generic Keyboard Fallback", available: true, capabilities: ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "BLACK_SCREEN", "WHITE_SCREEN", "CUSTOM_SHORTCUT"])
        ]
    }

    public func currentState() -> PresentationStateSnapshot {
        let front = NSWorkspace.shared.frontmostApplication
        let bundleId = front?.bundleIdentifier
        let appName = front?.localizedName

        let adapterId: String
        let caps: [String]
        switch bundleId {
        case "com.apple.iWork.Keynote":
            adapterId = "keynote"
            caps = ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "BLACK_SCREEN", "WHITE_SCREEN", "FIRST_SLIDE", "LAST_SLIDE"]
        case "com.microsoft.Powerpoint":
            adapterId = "powerpoint"
            caps = ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "BLACK_SCREEN", "WHITE_SCREEN", "FIRST_SLIDE", "LAST_SLIDE"]
        case "com.apple.Preview", "com.adobe.Reader":
            adapterId = "pdf"
            caps = ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "FIRST_SLIDE", "LAST_SLIDE"]
        case "org.libreoffice.script":
            adapterId = "libreoffice"
            caps = ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "BLACK_SCREEN", "WHITE_SCREEN"]
        case "com.google.Chrome", "com.brave.Browser", "com.apple.Safari", "company.thebrowser.Browser":
            adapterId = "google_slides"
            caps = ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "BLACK_SCREEN", "WHITE_SCREEN", "CUSTOM_SHORTCUT"]
        default:
            adapterId = "generic"
            caps = ["NEXT_SLIDE", "PREV_SLIDE", "START", "END", "BLACK_SCREEN", "WHITE_SCREEN", "CUSTOM_SHORTCUT"]
        }

        return PresentationStateSnapshot(
            activeApp: appName,
            activeTitle: nil,
            adapterId: adapterId,
            inSlideshow: nil,
            currentSlide: nil,
            totalSlides: nil,
            capabilities: caps
        )
    }

    public func execute(action: String, shortcutKey: String? = nil, modifiers: [String] = []) -> Result<Void, AdapterError> {
        let adapterId = currentState().adapterId
        switch action.uppercased() {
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
            switch adapterId {
            case "keynote":
                return SystemAdapter.sendKey(keyCode: 35, modifiers: [.maskCommand, .maskAlternate]) // Cmd+Opt+P
            case "powerpoint":
                return SystemAdapter.sendKey(keyCode: 36, modifiers: [.maskCommand, .maskShift]) // Cmd+Shift+Enter
            case "pdf":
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
}
