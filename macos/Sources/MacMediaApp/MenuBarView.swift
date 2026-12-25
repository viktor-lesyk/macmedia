import SwiftUI
import MacMediaCore

public struct MenuBarView: View {
    @ObservedObject var controller: AppController
    @ObservedObject var updater: UpdateManager
    @State private var qrMode: Int = 0 // 0 = Web Remote (instant), 1 = Android App
    @State private var showDiagnostics: Bool = false
    @State private var showUpdaterToken: Bool = false

    public init(controller: AppController) {
        self.controller = controller
        self.updater = controller.updater
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            // Header
            HStack {
                Circle()
                    .fill(controller.isRunning ? Color.green : Color.red)
                    .frame(width: 9, height: 9)
                Text("MacMedia")
                    .font(.headline)
                Spacer()
                Text("\(controller.connectedClients) live")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }

            Text(controller.activeTrackSummary)
                .font(.caption)
                .lineLimit(1)
                .foregroundStyle(.secondary)

            Divider()

            // Interface selector (Wi-Fi / Tailscale)
            HStack {
                Text("Address")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                Picker("", selection: $controller.selectedAddress) {
                    ForEach(controller.interfaces, id: \.address) { item in
                        Text("\(item.label) — \(item.address)").tag(item.address)
                    }
                }
                .labelsHidden()
                .controlSize(.small)
                Button("↻") {
                    controller.refreshInterfaces()
                    controller.refreshState()
                }
                .buttonStyle(.borderless)
                .help("Refresh network interfaces & status")
            }

            // QR mode picker
            Picker("QR Mode", selection: $qrMode) {
                Text("Web Remote (Instant)").tag(0)
                Text("Android App").tag(1)
            }
            .pickerStyle(.segmented)
            .controlSize(.small)

            let qrString = (qrMode == 0) ? controller.webRemoteURL() : controller.androidPairingURI()

            HStack(alignment: .center, spacing: 12) {
                if let img = QRCodeGenerator.makeImage(from: qrString, size: 130) {
                    Image(nsImage: img)
                        .interpolation(.none)
                        .resizable()
                        .frame(width: 130, height: 130)
                        .background(Color.white)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                }

                VStack(alignment: .leading, spacing: 6) {
                    Text("Pairing code")
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                    Text(controller.pairingCode)
                        .font(.system(size: 24, weight: .bold, design: .monospaced))
                    HStack(spacing: 6) {
                        Button("New code") { controller.rotatePairingCode() }
                            .controlSize(.small)
                        Button("Copy URL") { controller.copyToClipboard(qrString) }
                            .controlSize(.small)
                    }
                    Text(qrMode == 0 ? "Scan with Pixel Camera\nfor instant Chrome remote" : "Scan inside MacMedia\nAndroid app")
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }
            }

            Divider()

            // Permissions checklist
            VStack(alignment: .leading, spacing: 4) {
                Text("Setup Status")
                    .font(.caption.weight(.semibold))
                permissionRow("media-control CLI", ok: controller.permissions.mediaControlCli, hint: "brew install media-control")
                HStack {
                    permissionRow("Accessibility", ok: controller.permissions.accessibility, hint: "Slides & media keys")
                    Spacer()
                    if !controller.permissions.accessibility {
                        Button("Grant") { controller.requestAccessibilityPrompt() }
                            .controlSize(.mini)
                    }
                }
                permissionRow("Chrome Apple Events JS", ok: controller.permissions.chromeJavaScript, hint: "Optional multi-tab YT & notes")
                HStack {
                    permissionRow("Screen Recording", ok: controller.permissions.screenRecording ?? false, hint: "Optional slide preview")
                    Spacer()
                    if !(controller.permissions.screenRecording ?? false) {
                        Button("Grant") { controller.requestScreenRecordingPrompt() }
                            .controlSize(.mini)
                    }
                }
            }

            // Paired devices
            if !controller.pairedDevices.isEmpty {
                Divider()
                VStack(alignment: .leading, spacing: 4) {
                    Text("Paired Devices")
                        .font(.caption.weight(.semibold))
                    ForEach(controller.pairedDevices) { device in
                        HStack {
                            Text(device.name)
                                .font(.caption)
                                .lineLimit(1)
                            Text("(\(device.type))")
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                            Spacer()
                            Button("Revoke") { controller.revokeDevice(device.id) }
                                .controlSize(.mini)
                                .foregroundStyle(.red)
                        }
                    }
                }
            }

            Divider()

            // Updates
            VStack(alignment: .leading, spacing: 6) {
                HStack {
                    Text("v\(updater.currentVersion)")
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                    switch updater.state {
                    case .idle:
                        EmptyView()
                    case .checking:
                        Text("Checking...")
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    case .upToDate:
                        Text("Up to date")
                            .font(.caption2)
                            .foregroundStyle(.green)
                    case .available(let version, _, _):
                        Text("\(version) available")
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(.blue)
                    case .downloading:
                        Text("Downloading...")
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    case .installing(let version):
                        Text("Installing \(version)...")
                            .font(.caption2)
                            .foregroundStyle(.blue)
                    case .failed(let msg):
                        Text(msg)
                            .font(.caption2)
                            .foregroundStyle(.orange)
                            .lineLimit(2)
                    }
                    Spacer()
                    if case .available(let version, _, _) = updater.state {
                        Button("Update \(version)") {
                            updater.downloadAndInstall { controller.quit() }
                        }
                        .controlSize(.mini)
                    } else {
                        Button("Check updates") {
                            updater.checkForUpdates(silentIfUnavailable: false)
                        }
                        .controlSize(.mini)
                    }
                    Button(showUpdaterToken ? "Hide" : "Token") {
                        showUpdaterToken.toggle()
                    }
                    .controlSize(.mini)
                    .buttonStyle(.borderless)
                }

                if showUpdaterToken {
                    VStack(alignment: .leading, spacing: 4) {
                        TextField("owner/repo", text: $updater.repo)
                            .textFieldStyle(.roundedBorder)
                            .controlSize(.small)
                        SecureField("GitHub PAT (only if repo is private)", text: $updater.githubToken)
                            .textFieldStyle(.roundedBorder)
                            .controlSize(.small)
                        HStack {
                            Spacer()
                            Button("Save") { updater.saveConfig() }
                                .controlSize(.mini)
                        }
                    }
                }
            }

            Divider()

            // Toggles & Diagnostics
            HStack {
                Toggle("Launch at login", isOn: Binding(
                    get: { controller.loginItem.isEnabled },
                    set: { controller.loginItem.setEnabled($0) }
                ))
                .font(.caption)
                .toggleStyle(.checkbox)
                Spacer()
                Button(showDiagnostics ? "Hide logs" : "Logs") {
                    showDiagnostics.toggle()
                }
                .controlSize(.small)
            }

            if showDiagnostics {
                ScrollView {
                    VStack(alignment: .leading, spacing: 2) {
                        ForEach(Array(controller.logs.enumerated()), id: \.offset) { _, line in
                            Text(line)
                                .font(.system(size: 10, design: .monospaced))
                                .foregroundStyle(.secondary)
                                .frame(maxWidth: .infinity, alignment: .leading)
                        }
                    }
                }
                .frame(height: 90)
                .padding(6)
                .background(Color.black.opacity(0.08))
                .clipShape(RoundedRectangle(cornerRadius: 6))
            }

            HStack {
                Button(controller.isRunning ? "Pause Server" : "Start Server") {
                    if controller.isRunning { controller.stopServer() } else { controller.startServer() }
                }
                .controlSize(.small)
                Spacer()
                Button("Quit MacMedia") { controller.quit() }
                    .controlSize(.small)
            }
        }
        .padding(14)
        .frame(width: 340)
        .onAppear {
            controller.refreshInterfaces()
            controller.refreshState()
        }
    }

    @ViewBuilder
    private func permissionRow(_ label: String, ok: Bool, hint: String) -> some View {
        HStack(spacing: 6) {
            Image(systemName: ok ? "checkmark.circle.fill" : "exclamationmark.circle")
                .foregroundStyle(ok ? Color.green : Color.orange)
                .font(.caption)
            Text(label)
                .font(.caption)
            if !ok {
                Text("· \(hint)")
                    .font(.caption2)
                    .foregroundStyle(.secondary)
            }
        }
    }
}
