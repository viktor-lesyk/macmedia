import SwiftUI
import MacMediaCore

/// Visual, plain-English onboarding guide for macOS permissions and optional helpers.
/// Uses strictly macOS 13+ SwiftUI APIs and avoids CLI/notarization prerequisites beyond `brew install media-control`.
public struct SetupGuideView: View {
    @ObservedObject var controller: AppController
    let onBack: () -> Void
    @State private var copiedBrewCommand: Bool = false

    private let brewCommand = "brew install media-control"

    public init(controller: AppController, onBack: @escaping () -> Void) {
        self.controller = controller
        self.onBack = onBack
    }

    private var readyCount: Int {
        var count = 0
        if controller.permissions.accessibility { count += 1 }
        if controller.permissions.screenRecording ?? false { count += 1 }
        if controller.permissions.chromeJavaScript { count += 1 }
        if controller.permissions.mediaControlCli { count += 1 }
        return count
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            // Header
            HStack(spacing: 8) {
                Button(action: onBack) {
                    HStack(spacing: 3) {
                        Image(systemName: "chevron.left")
                            .font(.caption.weight(.semibold))
                        Text("Back")
                            .font(.caption.weight(.medium))
                    }
                }
                .buttonStyle(.borderless)

                Spacer()

                Text("Setup Guide")
                    .font(.headline)

                Spacer()

                Text("\(readyCount)/4")
                    .font(.caption2.weight(.semibold))
                    .padding(.horizontal, 7)
                    .padding(.vertical, 2)
                    .background(readyCount == 4 ? Color.green.opacity(0.18) : Color.orange.opacity(0.18))
                    .foregroundStyle(readyCount == 4 ? Color.green : Color.orange)
                    .clipShape(Capsule())

                Button(action: { controller.refreshState() }) {
                    Image(systemName: "arrow.clockwise")
                        .font(.caption)
                }
                .buttonStyle(.borderless)
                .help("Re-check permissions")
            }

            Text("Turn on the features you want. Only Accessibility is needed for slides, media keys, and pointer control.")
                .font(.caption2)
                .foregroundStyle(.secondary)

            ScrollView {
                VStack(alignment: .leading, spacing: 10) {
                    // Step 1: Accessibility
                    stepCard(
                        number: 1,
                        title: "Accessibility",
                        requirement: "Recommended",
                        ok: controller.permissions.accessibility,
                        description: "Lets MacMedia send slide arrows, media keys, and pointer movement to your Mac."
                    ) {
                        VStack(alignment: .leading, spacing: 4) {
                            stepLine(icon: "gearshape", text: "Open Privacy & Security → Accessibility.")
                            stepLine(icon: "switch.2", text: "Turn ON MacMedia (or click + and pick MacMedia.app).")
                            stepLine(icon: "arrow.clockwise", text: "Come back here and click the refresh icon.")
                        }
                        HStack(spacing: 6) {
                            Button("Grant & Open Settings") {
                                controller.requestAccessibilityPrompt()
                            }
                            .controlSize(.small)
                            Button("Open Pane") {
                                PermissionsManager.openAccessibilitySettings()
                            }
                            .controlSize(.small)
                        }
                    }

                    // Step 2: Screen Recording
                    stepCard(
                        number: 2,
                        title: "Screen Recording",
                        requirement: "Optional",
                        ok: controller.permissions.screenRecording ?? false,
                        description: "Lets your phone show a live preview thumbnail of the current presentation slide."
                    ) {
                        VStack(alignment: .leading, spacing: 4) {
                            stepLine(icon: "rectangle.inset.filled.and.person.filled", text: "Open Screen & System Audio Recording.")
                            stepLine(icon: "switch.2", text: "Turn ON MacMedia, then reopen the app if asked.")
                        }
                        HStack(alignment: .top, spacing: 6) {
                            Image(systemName: "calendar.badge.exclamationmark")
                                .font(.caption)
                                .foregroundStyle(.orange)
                            Text("macOS Sequoia+ asks to re-allow Screen Recording roughly once a month. If slide previews go blank, tap Allow Again when prompted or check this toggle.")
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                        }
                        .padding(7)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(Color.orange.opacity(0.10))
                        .clipShape(RoundedRectangle(cornerRadius: 6))

                        HStack(spacing: 6) {
                            Button("Allow & Open Settings") {
                                controller.requestScreenRecordingPrompt()
                            }
                            .controlSize(.small)
                            Button("Open Pane") {
                                PermissionsManager.openScreenRecordingSettings()
                            }
                            .controlSize(.small)
                        }
                    }

                    // Step 3: Chrome Apple Events JS
                    stepCard(
                        number: 3,
                        title: "Chrome Apple Events JS",
                        requirement: "Optional",
                        ok: controller.permissions.chromeJavaScript,
                        description: "Enables multi-tab YouTube targeting and speaker notes inside Google Slides Presenter View."
                    ) {
                        VStack(alignment: .leading, spacing: 4) {
                            stepLine(icon: "globe", text: "Open Google Chrome.")
                            stepLine(icon: "menubar.rectangle", text: "In the top menu bar, click View → Developer.")
                            stepLine(icon: "checkmark.square", text: "Enable Allow JavaScript from Apple Events.")
                        }
                        HStack(spacing: 6) {
                            Button("Open Chrome") {
                                PermissionsManager.openChrome()
                            }
                            .controlSize(.small)
                            Button("Automation Settings") {
                                PermissionsManager.openAutomationSettings()
                            }
                            .controlSize(.small)
                        }
                    }

                    // Step 4: media-control CLI
                    stepCard(
                        number: 4,
                        title: "media-control CLI",
                        requirement: "Optional",
                        ok: controller.permissions.mediaControlCli,
                        description: "Adds richer now-playing metadata, artwork, and seeking across all macOS media apps."
                    ) {
                        VStack(alignment: .leading, spacing: 4) {
                            stepLine(icon: "terminal", text: "Requires Homebrew (brew.sh). Open Terminal and run:")
                        }
                        HStack(spacing: 6) {
                            Text(brewCommand)
                                .font(.system(size: 11, design: .monospaced))
                                .textSelection(.enabled)
                                .lineLimit(1)
                            Spacer()
                            Button(copiedBrewCommand ? "Copied" : "Copy") {
                                controller.copyToClipboard(brewCommand, label: "Copied Homebrew command")
                                copiedBrewCommand = true
                                DispatchQueue.main.asyncAfter(deadline: .now() + 2.0) {
                                    copiedBrewCommand = false
                                }
                            }
                            .controlSize(.mini)
                        }
                        .padding(.horizontal, 8)
                        .padding(.vertical, 6)
                        .background(Color.black.opacity(0.08))
                        .clipShape(RoundedRectangle(cornerRadius: 6))

                        HStack(spacing: 6) {
                            Button("Open Terminal") {
                                PermissionsManager.openTerminal()
                            }
                            .controlSize(.small)
                            Text("Chrome YT, Spotify & Music work even without it.")
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                        }
                    }
                }
                .padding(.vertical, 2)
            }
            .frame(height: 410)
        }
        .padding(14)
        .frame(width: 380)
        .onAppear {
            controller.refreshState()
        }
    }

    @ViewBuilder
    private func stepCard<Content: View>(
        number: Int,
        title: String,
        requirement: String,
        ok: Bool,
        description: String,
        @ViewBuilder content: () -> Content
    ) -> some View {
        VStack(alignment: .leading, spacing: 7) {
            HStack(spacing: 7) {
                if ok {
                    Image(systemName: "checkmark.circle.fill")
                        .font(.system(size: 16))
                        .foregroundStyle(.green)
                } else {
                    Text("\(number)")
                        .font(.system(size: 11, weight: .bold))
                        .foregroundStyle(.white)
                        .frame(width: 17, height: 17)
                        .background(Color.orange)
                        .clipShape(Circle())
                }

                Text(title)
                    .font(.caption.weight(.semibold))

                Text(requirement)
                    .font(.system(size: 9, weight: .medium))
                    .foregroundStyle(.secondary)
                    .padding(.horizontal, 5)
                    .padding(.vertical, 1)
                    .background(Color.secondary.opacity(0.14))
                    .clipShape(Capsule())

                Spacer()

                Text(ok ? "Ready" : "Pending")
                    .font(.caption2.weight(.semibold))
                    .foregroundStyle(ok ? Color.green : Color.orange)
            }

            Text(description)
                .font(.caption2)
                .foregroundStyle(.secondary)

            content()
        }
        .padding(10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.primary.opacity(0.04))
        .overlay(
            RoundedRectangle(cornerRadius: 8)
                .stroke(ok ? Color.green.opacity(0.28) : Color.orange.opacity(0.25), lineWidth: 1)
        )
        .clipShape(RoundedRectangle(cornerRadius: 8))
    }

    @ViewBuilder
    private func stepLine(icon: String, text: String) -> some View {
        HStack(alignment: .top, spacing: 6) {
            Image(systemName: icon)
                .font(.system(size: 10))
                .foregroundStyle(.secondary)
                .frame(width: 12, alignment: .center)
                .padding(.top, 1)
            Text(text)
                .font(.caption2)
                .foregroundStyle(.primary.opacity(0.9))
        }
    }
}
