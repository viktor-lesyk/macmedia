import Foundation
import CoreGraphics

/// System-level volume, mute, lock, display sleep, and synthetic key/media-key helpers.
public final class SystemAdapter: @unchecked Sendable {
    public let capabilities = [
        "SET_VOLUME", "VOLUME_UP", "VOLUME_DOWN", "TOGGLE_MUTE",
        "LOCK_SCREEN", "SLEEP_DISPLAY", "PRESS_KEY"
    ]

    public init() {}

    public func volumeState() -> (volume: Int, muted: Bool) {
        let script = "set v to output volume of (get volume settings)\nset m to output muted of (get volume settings)\nreturn (v as string) & \":\" & (m as string)"
        let res = ShellRunner.run(executable: "/usr/bin/osascript", arguments: ["-e", script], timeout: 2.0)
        guard res.status == 0 else { return (50, false) }
        let parts = res.stdout.components(separatedBy: ":")
        guard parts.count == 2 else { return (50, false) }
        return (Int(parts[0]) ?? 50, parts[1].lowercased() == "true")
    }

    public func setVolume(_ volume: Int) -> Result<Void, AdapterError> {
        let clamped = max(0, min(100, volume))
        let res = ShellRunner.run(executable: "/usr/bin/osascript", arguments: ["-e", "set volume output volume \(clamped)"], timeout: 2.0)
        return res.status == 0 ? .success(()) : .failure(.executionFailed(res.stderr))
    }

    public func adjustVolume(delta: Int) -> Result<Void, AdapterError> {
        let current = volumeState().volume
        return setVolume(current + delta)
    }

    public func toggleMute() -> Result<Void, AdapterError> {
        let muted = volumeState().muted
        let res = ShellRunner.run(executable: "/usr/bin/osascript", arguments: ["-e", "set volume output muted \(!muted)"], timeout: 2.0)
        return res.status == 0 ? .success(()) : .failure(.executionFailed(res.stderr))
    }

    public func lockScreen() -> Result<Void, AdapterError> {
        // Control+Command+Q locks macOS screen cleanly via System Events (requires Accessibility).
        let res = ShellRunner.run(
            executable: "/usr/bin/osascript",
            arguments: ["-e", "tell application \"System Events\" to keystroke \"q\" using {control down, command down}"],
            timeout: 2.0
        )
        return res.status == 0 ? .success(()) : .failure(.permissionRequired("Accessibility permission needed to lock screen", hint: "System Settings -> Privacy & Security -> Accessibility"))
    }

    public func sleepDisplay() -> Result<Void, AdapterError> {
        let res = ShellRunner.run(executable: "/usr/bin/pmset", arguments: ["displaysleepnow"], timeout: 2.0)
        return res.status == 0 ? .success(()) : .failure(.executionFailed(res.stderr))
    }

    /// Sends a keyboard shortcut via CGEvent (requires Accessibility permission).
    public static func sendKey(keyCode: CGKeyCode, modifiers: CGEventFlags = []) -> Result<Void, AdapterError> {
        guard let source = CGEventSource(stateID: .hidSystemState),
              let keyDown = CGEvent(keyboardEventSource: source, virtualKey: keyCode, keyDown: true),
              let keyUp = CGEvent(keyboardEventSource: source, virtualKey: keyCode, keyDown: false) else {
            return .failure(.permissionRequired("Accessibility permission required for keyboard control", hint: "System Settings -> Privacy & Security -> Accessibility"))
        }
        keyDown.flags = modifiers
        keyUp.flags = modifiers
        keyDown.post(tap: .cghidEventTap)
        keyUp.post(tap: .cghidEventTap)
        return .success(())
    }

    /// Fallback lookup table for common key names sent by clients.
    public static func keyCode(for name: String) -> CGKeyCode? {
        switch name.lowercased() {
        case "right", "arrowright": return 124
        case "left", "arrowleft": return 123
        case "up", "arrowup": return 126
        case "down", "arrowdown": return 125
        case "space": return 49
        case "enter", "return": return 36
        case "escape", "esc": return 53
        case "b": return 11
        case "w": return 13
        case "p": return 35
        case "f": return 3
        case "home": return 115
        case "end": return 119
        case "pageup": return 116
        case "pagedown": return 121
        case "f5": return 96
        default: return nil
        }
    }

    public static func modifierFlags(for names: [String]) -> CGEventFlags {
        var flags: CGEventFlags = []
        for mod in names {
            switch mod.lowercased() {
            case "cmd", "command": flags.insert(.maskCommand)
            case "ctrl", "control": flags.insert(.maskControl)
            case "alt", "option": flags.insert(.maskAlternate)
            case "shift": flags.insert(.maskShift)
            default: break
            }
        }
        return flags
    }
}
