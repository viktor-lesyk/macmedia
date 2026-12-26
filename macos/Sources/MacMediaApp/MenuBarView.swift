import SwiftUI
import MacMediaCore

public struct MenuBarView: View {
    @ObservedObject var controller: AppController
    @ObservedObject var updater: UpdateManager
    @State private var qrMode: Int = 1 // 0 = Web Remote (Home Wi-Fi), 1 = Android App (Encrypted)
    @State private var showDiagnostics: Bool = false
    @State private var showUpdaterToken: Bool = false
    @State private var showSetupGuide: Bool = false

    public init(controller: AppController) {
        self.controller = controller
        self.updater = controller.updater
    }

    private var setupReadyCount: Int {
        var count = 0
        if controller.permissions.accessibility { count += 1 }
        if controller.permissions.screenRecording ?? false { count += 1 }
        if controller.permissions.chromeJavaScript { count += 1 }
        if controller.permissions.mediaControlCli { count += 1 }
        return count
    }

    public var body: some View {
        if showSetupGuide {
            SetupGuideView(controller: controller, onBack: { showSetupGuide = false })
        } else {
            mainBody
        }
    }

    private var mainBody: some View {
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

            // QR mode picker (Browser Remote hidden when Public Wi-Fi protection is active)
            if controller.allowLegacyInsecure {
                Picker("QR Mode", selection: $qrMode) {
                    Text("Android App").tag(1)
                    Text("Web Remote").tag(0)
                }
                .pickerStyle(.segmented)
                .controlSize(.small)
            } else {
                HStack(spacing: 5) {
                    Image(systemName: "lock.shield.fill")
                        .font(.caption)
                        .foregroundStyle(.green)
                    Text("Android App QR · Public Wi-Fi Protection ON")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(.green)
                    Spacer()
                }
            }

            let effectiveQRMode = (qrMode == 0 && !controller.allowLegacyInsecure) ? 1 : qrMode
            let qrString = (effectiveQRMode == 0) ? controller.webRemoteURL() : controller.androidPairingURI()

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
                    HStack(spacing: 4) {
                        Text("Pairing code")
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                        Spacer()
                        if effectiveQRMode == 1 && controller.isTLSAvailable {
                            Label("Encrypted", systemImage: "lock.fill")
                                .font(.system(size: 9, weight: .semibold))
                                .foregroundStyle(.green)
                        }
                    }
                    Text(controller.pairingCode)
                        .font(.system(size: 24, weight: .bold, design: .monospaced))
                    HStack(spacing: 6) {
                        Button("New code") { controller.rotatePairingCode() }
                            .controlSize(.small)
                        Button("Copy URL") { controller.copyToClipboard(qrString, label: "Copied pairing URL") }
                            .controlSize(.small)
                    }
                    Text(
                        effectiveQRMode == 0
                            ? "Scan with Phone Camera\n(Home Wi-Fi browser link)"
                            : (controller.isTLSAvailable ? "Scan inside MacMedia app\n(pinned encrypted link)" : "Scan inside MacMedia\nAndroid app")
                    )
                    .font(.caption2)
                    .foregroundStyle(.secondary)
                }
            }

            // Plain-English toggle for legacy HTTP/WS vs encrypted-only public Wi-Fi protection
            VStack(alignment: .leading, spacing: 2) {
                Toggle("Allow Browser Remote (Home Wi-Fi only)", isOn: Binding(
                    get: { controller.allowLegacyInsecure },
                    set: { controller.setAllowLegacyInsecure($0) }
                ))
                .font(.caption)
                .toggleStyle(.checkbox)
                .disabled(!controller.isTLSAvailable)

                Text(
                    controller.allowLegacyInsecure
                        ? "Keeps the browser link & older app connections on. Turn off on hotel or conference Wi-Fi."
                        : "Public Wi-Fi protection is ON — only encrypted app connections are allowed."
                )
                .font(.caption2)
                .foregroundStyle(controller.allowLegacyInsecure ? Color.secondary : Color.green)
            }

            Divider()

            // Permissions checklist + Setup Guide entry point
            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Text("Setup Status")
                        .font(.caption.weight(.semibold))
                    Spacer()
                    Button(action: { showSetupGuide = true }) {
                        HStack(spacing: 4) {
                            Text("Setup Guide")
                            Text("\(setupReadyCount)/4")
                                .font(.caption2.weight(.semibold))
                                .foregroundStyle(setupReadyCount == 4 ? Color.green : Color.orange)
                        }
                    }
                    .controlSize(.mini)
                }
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
        .onChange(of: controller.allowLegacyInsecure) { enabled in
            if !enabled && qrMode == 0 {
                qrMode = 1
            }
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
