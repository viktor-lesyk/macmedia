import Foundation
import CoreGraphics
import CoreAudio
import AudioToolbox

/// System-level volume, mute, lock, display sleep, and synthetic key/media-key helpers.
/// Volume and mute use native CoreAudio (<0.2 ms, zero subprocess overhead) with an
/// `osascript` fallback for virtual/HDMI devices that do not expose VirtualMainVolume.
public final class SystemAdapter: @unchecked Sendable {
    public let capabilities = [
        "SET_VOLUME", "VOLUME_UP", "VOLUME_DOWN", "TOGGLE_MUTE",
        "LOCK_SCREEN", "SLEEP_DISPLAY", "PRESS_KEY", "MOVE_CURSOR", "LEFT_CLICK"
    ]

    public init() {}

    public func volumeState() -> (volume: Int, muted: Bool) {
        if let device = Self.defaultOutputDeviceID(),
           let vol = Self.readCoreAudioVolume(device: device) {
            let muted = Self.readCoreAudioMute(device: device) ?? (vol == 0)
            return (vol, muted)
        }
        return Self.readVolumeViaOsascript()
    }

    public func setVolume(_ volume: Int) -> Result<Void, AdapterError> {
        let clamped = max(0, min(100, volume))
        if let device = Self.defaultOutputDeviceID(),
           Self.writeCoreAudioVolume(device: device, volume: clamped) {
            if clamped > 0 {
                _ = Self.writeCoreAudioMute(device: device, muted: false)
            }
            return .success(())
        }
        let res = ShellRunner.run(executable: "/usr/bin/osascript", arguments: ["-e", "set volume output volume \(clamped)"], timeout: 2.0)
        return res.status == 0 ? .success(()) : .failure(.executionFailed(res.stderr))
    }

    @discardableResult
    public func adjustVolume(delta: Int) -> Result<Void, AdapterError> {
        let current = volumeState().volume
        return setVolume(current + delta)
    }

    public func toggleMute() -> Result<Void, AdapterError> {
        let currentMuted = volumeState().muted
        if let device = Self.defaultOutputDeviceID(),
           Self.writeCoreAudioMute(device: device, muted: !currentMuted) {
            return .success(())
        }
        let res = ShellRunner.run(executable: "/usr/bin/osascript", arguments: ["-e", "set volume output muted \(!currentMuted)"], timeout: 2.0)
        return res.status == 0 ? .success(()) : .failure(.executionFailed(res.stderr))
    }

    // MARK: - CoreAudio helpers

    private static func defaultOutputDeviceID() -> AudioDeviceID? {
        var deviceID = AudioDeviceID(kAudioObjectUnknown)
        var dataSize = UInt32(MemoryLayout<AudioDeviceID>.size)
        var address = AudioObjectPropertyAddress(
            mSelector: kAudioHardwarePropertyDefaultOutputDevice,
            mScope: kAudioObjectPropertyScopeGlobal,
            mElement: kAudioObjectPropertyElementMain
        )
        let status = AudioObjectGetPropertyData(
            AudioObjectID(kAudioObjectSystemObject),
            &address,
            0,
            nil,
            &dataSize,
            &deviceID
        )
        guard status == noErr, deviceID != kAudioObjectUnknown else { return nil }
        return deviceID
    }

    private static func readCoreAudioVolume(device: AudioDeviceID) -> Int? {
        var address = AudioObjectPropertyAddress(
            mSelector: kAudioHardwareServiceDeviceProperty_VirtualMainVolume,
            mScope: kAudioDevicePropertyScopeOutput,
            mElement: kAudioObjectPropertyElementMain
        )
        guard AudioObjectHasProperty(device, &address) else { return nil }
        var volume: Float32 = 0
        var dataSize = UInt32(MemoryLayout<Float32>.size)
        let status = AudioObjectGetPropertyData(device, &address, 0, nil, &dataSize, &volume)
        guard status == noErr else { return nil }
        return max(0, min(100, Int((volume * 100.0).rounded())))
    }

    private static func writeCoreAudioVolume(device: AudioDeviceID, volume: Int) -> Bool {
        var address = AudioObjectPropertyAddress(
            mSelector: kAudioHardwareServiceDeviceProperty_VirtualMainVolume,
            mScope: kAudioDevicePropertyScopeOutput,
            mElement: kAudioObjectPropertyElementMain
        )
        guard AudioObjectHasProperty(device, &address) else { return false }
        var isSettable: DarwinBoolean = false
        guard AudioObjectIsPropertySettable(device, &address, &isSettable) == noErr, isSettable.boolValue else {
            return false
        }
        var scalar = Float32(max(0, min(100, volume))) / 100.0
        let dataSize = UInt32(MemoryLayout<Float32>.size)
        return AudioObjectSetPropertyData(device, &address, 0, nil, dataSize, &scalar) == noErr
    }

    private static func readCoreAudioMute(device: AudioDeviceID) -> Bool? {
        var address = AudioObjectPropertyAddress(
            mSelector: kAudioDevicePropertyMute,
            mScope: kAudioDevicePropertyScopeOutput,
            mElement: kAudioObjectPropertyElementMain
        )
        guard AudioObjectHasProperty(device, &address) else { return nil }
        var muted: UInt32 = 0
        var dataSize = UInt32(MemoryLayout<UInt32>.size)
        let status = AudioObjectGetPropertyData(device, &address, 0, nil, &dataSize, &muted)
        guard status == noErr else { return nil }
        return muted != 0
    }

    private static func writeCoreAudioMute(device: AudioDeviceID, muted: Bool) -> Bool {
        var address = AudioObjectPropertyAddress(
            mSelector: kAudioDevicePropertyMute,
            mScope: kAudioDevicePropertyScopeOutput,
            mElement: kAudioObjectPropertyElementMain
        )
        guard AudioObjectHasProperty(device, &address) else { return false }
        var isSettable: DarwinBoolean = false
        guard AudioObjectIsPropertySettable(device, &address, &isSettable) == noErr, isSettable.boolValue else {
            return false
        }
        var val: UInt32 = muted ? 1 : 0
        let dataSize = UInt32(MemoryLayout<UInt32>.size)
        return AudioObjectSetPropertyData(device, &address, 0, nil, dataSize, &val) == noErr
    }

    private static func readVolumeViaOsascript() -> (volume: Int, muted: Bool) {
        let script = "set v to output volume of (get volume settings)\nset m to output muted of (get volume settings)\nreturn (v as string) & \":\" & (m as string)"
        let res = ShellRunner.run(executable: "/usr/bin/osascript", arguments: ["-e", script], timeout: 2.0)
        guard res.status == 0 else { return (50, false) }
        let parts = res.stdout.components(separatedBy: ":")
        guard parts.count == 2 else { return (50, false) }
        return (Int(parts[0]) ?? 50, parts[1].lowercased() == "true")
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

    /// Moves the macOS cursor by a relative delta (used by virtual presentation pointer).
    public static func moveCursor(dx: Double, dy: Double) -> Result<Void, AdapterError> {
        let current = CGEvent(source: nil)?.location ?? .zero
        var next = CGPoint(x: current.x + dx, y: current.y + dy)

        // Clamp within combined active display bounds.
        let mainBounds = CGDisplayBounds(CGMainDisplayID())
        var minX = mainBounds.minX
        var minY = mainBounds.minY
        var maxX = mainBounds.maxX - 1
        var maxY = mainBounds.maxY - 1
        var count: UInt32 = 0
        CGGetActiveDisplayList(0, nil, &count)
        if count > 0 {
            var ids = [CGDirectDisplayID](repeating: 0, count: Int(count))
            CGGetActiveDisplayList(count, &ids, &count)
            for id in ids {
                let b = CGDisplayBounds(id)
                minX = min(minX, b.minX)
                minY = min(minY, b.minY)
                maxX = max(maxX, b.maxX - 1)
                maxY = max(maxY, b.maxY - 1)
            }
        }
        next.x = max(minX, min(maxX, next.x))
        next.y = max(minY, min(maxY, next.y))

        guard let event = CGEvent(mouseEventSource: nil, mouseType: .mouseMoved, mouseCursorPosition: next, mouseButton: .left) else {
            return .failure(.permissionRequired("Accessibility permission required for pointer control", hint: "System Settings -> Privacy & Security -> Accessibility"))
        }
        event.post(tap: .cghidEventTap)
        return .success(())
    }

    public static func leftClick() -> Result<Void, AdapterError> {
        let loc = CGEvent(source: nil)?.location ?? .zero
        guard let down = CGEvent(mouseEventSource: nil, mouseType: .leftMouseDown, mouseCursorPosition: loc, mouseButton: .left),
              let up = CGEvent(mouseEventSource: nil, mouseType: .leftMouseUp, mouseCursorPosition: loc, mouseButton: .left) else {
            return .failure(.permissionRequired("Accessibility permission required for pointer click", hint: "System Settings -> Privacy & Security -> Accessibility"))
        }
        down.post(tap: .cghidEventTap)
        up.post(tap: .cghidEventTap)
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
        case "l": return 37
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
