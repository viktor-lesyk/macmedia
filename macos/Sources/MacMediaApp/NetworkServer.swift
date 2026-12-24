import Foundation
import Network
import Darwin
import MacMediaCore

/// Dual local server:
/// 1. Native WebSocket server on port 8787 using `NWProtocolWebSocket` + Bonjour `_macmedia._tcp`.
/// 2. Lightweight HTTP/1.1 server on port 8788 serving `/health` and the embedded zero-install Web Remote PWA.
public final class NetworkServer: @unchecked Sendable {
    public let wsPort: UInt16
    public let httpPort: UInt16
    private let serviceName: String
    private let router: CommandRouter
    private let onLog: (String) -> Void
    private let onClientCountChanged: (Int) -> Void

    private let queue = DispatchQueue(label: "io.macmedia.network", qos: .userInitiated)
    private var wsListener: NWListener?
    private var httpListener: NWListener?
    private var clients: [UUID: ClientEntry] = [:]

    private final class ClientEntry {
        let id = UUID()
        let connection: NWConnection
        var session = ClientSessionState()
        init(connection: NWConnection) {
            self.connection = connection
        }
    }

    public init(
        serviceName: String,
        wsPort: UInt16 = MacMediaProtocol.defaultWebSocketPort,
        httpPort: UInt16 = MacMediaProtocol.defaultHTTPPort,
        router: CommandRouter,
        onLog: @escaping (String) -> Void,
        onClientCountChanged: @escaping (Int) -> Void
    ) {
        self.serviceName = serviceName
        self.wsPort = wsPort
        self.httpPort = httpPort
        self.router = router
        self.onLog = onLog
        self.onClientCountChanged = onClientCountChanged
    }

    public func start() {
        startWebSocketListener()
        startHTTPListener()
    }

    public func stop() {
        queue.async { [weak self] in
            guard let self else { return }
            self.wsListener?.cancel()
            self.httpListener?.cancel()
            self.wsListener = nil
            self.httpListener = nil
            for (_, entry) in self.clients {
                entry.connection.cancel()
            }
            self.clients.removeAll()
            self.onClientCountChanged(0)
        }
    }

    public func broadcast(event: Envelope) {
        guard let data = try? event.toJSONData() else { return }
        queue.async { [weak self] in
            guard let self else { return }
            for entry in self.clients.values where entry.session.isAuthenticated {
                self.sendWebSocketFrame(data, to: entry.connection)
            }
        }
    }

    public func disconnectDevice(deviceId: String) {
        queue.async { [weak self] in
            guard let self else { return }
            let toDrop = self.clients.values.filter { $0.session.authenticatedDevice?.id == deviceId }
            for entry in toDrop {
                if let err = try? Envelope.errorResponse(
                    replyTo: nil,
                    type: "auth.revoked",
                    code: .unauthorized,
                    message: "This device was revoked on the Mac."
                ).toJSONData() {
                    self.sendWebSocketFrame(err, to: entry.connection)
                }
                entry.connection.cancel()
                self.clients.removeValue(forKey: entry.id)
            }
            self.onClientCountChanged(self.clients.count)
        }
    }

    private func startWebSocketListener() {
        guard let port = NWEndpoint.Port(rawValue: wsPort) else { return }
        let parameters = NWParameters.tcp
        parameters.allowLocalEndpointReuse = true
        let wsOptions = NWProtocolWebSocket.Options()
        wsOptions.autoReplyPing = true
        parameters.defaultProtocolStack.applicationProtocols.insert(wsOptions, at: 0)

        do {
            let listener = try NWListener(using: parameters, on: port)
            let txt = NWTXTRecord(["v": "\(MacMediaProtocol.version)", "name": serviceName, "httpPort": "\(httpPort)"])
            listener.service = NWListener.Service(name: serviceName, type: MacMediaProtocol.bonjourServiceType, txtRecord: txt)

            listener.stateUpdateHandler = { [weak self] state in
                guard let self else { return }
                switch state {
                case .ready:
                    self.onLog("WebSocket server listening on :\(self.wsPort) (Bonjour \(MacMediaProtocol.bonjourServiceType))")
                case .failed(let error):
                    self.onLog("WebSocket listener failed: \(error.localizedDescription)")
                default:
                    break
                }
            }

            listener.newConnectionHandler = { [weak self] connection in
                self?.acceptWebSocketClient(connection)
            }

            listener.start(queue: queue)
            wsListener = listener
        } catch {
            onLog("Failed to start WebSocket listener: \(error.localizedDescription)")
        }
    }

    private func acceptWebSocketClient(_ connection: NWConnection) {
        let entry = ClientEntry(connection: connection)
        clients[entry.id] = entry
        onClientCountChanged(clients.count)
        onLog("Client connected (\(connection.endpoint))")

        connection.stateUpdateHandler = { [weak self, weak entry] state in
            guard let self, let entry else { return }
            switch state {
            case .failed, .cancelled:
                self.clients.removeValue(forKey: entry.id)
                self.onClientCountChanged(self.clients.count)
            default:
                break
            }
        }

        connection.start(queue: queue)
        receiveNextWebSocketMessage(for: entry)
    }

    private func receiveNextWebSocketMessage(for entry: ClientEntry) {
        entry.connection.receiveMessage { [weak self, weak entry] data, context, _, error in
            guard let self, let entry else { return }

            if let metadata = context?.protocolMetadata(definition: NWProtocolWebSocket.definition) as? NWProtocolWebSocket.Metadata {
                if metadata.opcode == .close {
                    entry.connection.cancel()
                    self.clients.removeValue(forKey: entry.id)
                    self.onClientCountChanged(self.clients.count)
                    return
                }
                if (metadata.opcode == .text || metadata.opcode == .binary), let data, !data.isEmpty {
                    let output = self.router.route(rawData: data, session: &entry.session)
                    for resp in output.responses {
                        if let outData = try? resp.toJSONData() {
                            self.sendWebSocketFrame(outData, to: entry.connection)
                        }
                    }
                    for evt in output.broadcastEvents {
                        if let outData = try? evt.toJSONData() {
                            for other in self.clients.values where other.session.isAuthenticated {
                                self.sendWebSocketFrame(outData, to: other.connection)
                            }
                        }
                    }
                }
            }

            if error == nil {
                self.receiveNextWebSocketMessage(for: entry)
            } else {
                entry.connection.cancel()
                self.clients.removeValue(forKey: entry.id)
                self.onClientCountChanged(self.clients.count)
            }
        }
    }

    private func sendWebSocketFrame(_ data: Data, to connection: NWConnection) {
        let meta = NWProtocolWebSocket.Metadata(opcode: .text)
        let ctx = NWConnection.ContentContext(identifier: "macmedia-json", metadata: [meta])
        connection.send(content: data, contentContext: ctx, isComplete: true, completion: .idempotent)
    }

    private func startHTTPListener() {
        guard let port = NWEndpoint.Port(rawValue: httpPort) else { return }
        let parameters = NWParameters.tcp
        parameters.allowLocalEndpointReuse = true

        do {
            let listener = try NWListener(using: parameters, on: port)
            listener.stateUpdateHandler = { [weak self] state in
                guard let self else { return }
                if case .ready = state {
                    self.onLog("Web Remote HTTP server listening on :\(self.httpPort)")
                }
            }
            listener.newConnectionHandler = { [weak self] connection in
                self?.handleHTTPConnection(connection)
            }
            listener.start(queue: queue)
            httpListener = listener
        } catch {
            onLog("Failed to start HTTP listener: \(error.localizedDescription)")
        }
    }

    private func handleHTTPConnection(_ connection: NWConnection) {
        connection.start(queue: queue)
        connection.receive(minimumIncompleteLength: 1, maximumLength: 16_384) { data, _, _, _ in
            guard let data, let request = String(data: data, encoding: .utf8) else {
                connection.cancel()
                return
            }
            let firstLine = request.components(separatedBy: "\r\n").first ?? ""
            let parts = firstLine.split(separator: " ")
            let path = parts.count >= 2 ? String(parts[1]).split(separator: "?").first.map(String.init) ?? "/" : "/"

            let response: Data
            if path == "/health" {
                let body = Data("{\"status\":\"ok\",\"version\":\"\(MacMediaProtocol.serverVersion)\",\"protocol\":\(MacMediaProtocol.version)}".utf8)
                response = Self.httpResponse(status: "200 OK", contentType: "application/json; charset=utf-8", body: body)
            } else {
                let body = Data(WebRemoteHTML.page.utf8)
                response = Self.httpResponse(status: "200 OK", contentType: "text/html; charset=utf-8", body: body)
            }
            connection.send(content: response, isComplete: true, completion: .contentProcessed { _ in
                connection.cancel()
            })
        }
    }

    private static func httpResponse(status: String, contentType: String, body: Data) -> Data {
        let headers = "HTTP/1.1 \(status)\r\nContent-Type: \(contentType)\r\nContent-Length: \(body.count)\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n"
        var out = Data(headers.utf8)
        out.append(body)
        return out
    }

    /// Lists local IPv4 addresses (LAN Wi-Fi + Tailscale 100.x.y.z if installed).
    public static func localIPv4Addresses() -> [(label: String, address: String)] {
        var results: [(String, String)] = []
        var ifaddr: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&ifaddr) == 0, let first = ifaddr else { return [("localhost", "127.0.0.1")] }
        defer { freeifaddrs(first) }

        var ptr: UnsafeMutablePointer<ifaddrs>? = first
        while let current = ptr {
            defer { ptr = current.pointee.ifa_next }
            guard let addr = current.pointee.ifa_addr, addr.pointee.sa_family == UInt8(AF_INET) else { continue }
            let name = String(cString: current.pointee.ifa_name)
            if name == "lo0" { continue }

            var hostBuffer = [CChar](repeating: 0, count: Int(NI_MAXHOST))
            let res = getnameinfo(addr, socklen_t(addr.pointee.sa_len), &hostBuffer, socklen_t(hostBuffer.count), nil, 0, NI_NUMERICHOST)
            guard res == 0 else { continue }
            let ip = String(cString: hostBuffer)
            if ip.hasPrefix("169.254.") { continue }

            let label: String
            if ip.hasPrefix("100.") {
                label = "Tailscale (\(name))"
            } else if name.hasPrefix("en") {
                label = "Wi-Fi/LAN (\(name))"
            } else {
                label = name
            }
            results.append((label, ip))
        }

        if results.isEmpty {
            results.append(("Localhost", "127.0.0.1"))
        }
        var seen = Set<String>()
        let unique = results.filter { seen.insert($0.1).inserted }
        return unique.sorted { lhs, rhs in
            let lIsLan = lhs.0.hasPrefix("Wi-Fi")
            let rIsLan = rhs.0.hasPrefix("Wi-Fi")
            if lIsLan != rIsLan { return lIsLan }
            return lhs.0 < rhs.0
        }
    }
}
