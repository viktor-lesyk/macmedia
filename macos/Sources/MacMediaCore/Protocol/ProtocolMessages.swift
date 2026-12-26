import Foundation

public enum MacMediaProtocol {
    public static let version = 1
    public static let serverVersion = "0.1.0-mvp"
    public static let bonjourServiceType = "_macmedia._tcp"
    public static let defaultWebSocketPort: UInt16 = 8787
    public static let defaultHTTPPort: UInt16 = 8788
    public static let defaultWSSPort: UInt16 = 8789
}

public enum MessageKind: String, Codable, Sendable {
    case command
    case response
    case event
    case heartbeat
    case error
}

public enum ProtocolErrorCode: String, Codable, Sendable {
    case unsupportedVersion = "UNSUPPORTED_VERSION"
    case unauthorized = "UNAUTHORIZED"
    case pairingCodeInvalid = "PAIRING_CODE_INVALID"
    case pairingCodeExpired = "PAIRING_CODE_EXPIRED"
    case invalidMessage = "INVALID_MESSAGE"
    case unknownCommand = "UNKNOWN_COMMAND"
    case permissionRequired = "PERMISSION_REQUIRED"
    case adapterUnavailable = "ADAPTER_UNAVAILABLE"
    case sourceNotFound = "SOURCE_NOT_FOUND"
    case rateLimited = "RATE_LIMITED"
    case internalError = "INTERNAL_ERROR"
}

public struct ProtocolErrorBody: Codable, Equatable, Sendable {
    public let code: ProtocolErrorCode
    public let message: String
    public let retryable: Bool
    public let hint: String?

    public init(code: ProtocolErrorCode, message: String, retryable: Bool = false, hint: String? = nil) {
        self.code = code
        self.message = message
        self.retryable = retryable
        self.hint = hint
    }
}

public enum JSONValue: Codable, Equatable, Sendable {
    case string(String)
    case int(Int64)
    case double(Double)
    case bool(Bool)
    case array([JSONValue])
    case object([String: JSONValue])
    case null

    public init(from decoder: Decoder) throws {
        let container = try decoder.singleValueContainer()
        if container.decodeNil() {
            self = .null
        } else if let boolValue = try? container.decode(Bool.self) {
            self = .bool(boolValue)
        } else if let intValue = try? container.decode(Int64.self) {
            self = .int(intValue)
        } else if let doubleValue = try? container.decode(Double.self) {
            self = .double(doubleValue)
        } else if let stringValue = try? container.decode(String.self) {
            self = .string(stringValue)
        } else if let arrayValue = try? container.decode([JSONValue].self) {
            self = .array(arrayValue)
        } else if let objectValue = try? container.decode([String: JSONValue].self) {
            self = .object(objectValue)
        } else {
            throw DecodingError.dataCorruptedError(in: container, debugDescription: "Unsupported JSON value")
        }
    }

    public func encode(to encoder: Encoder) throws {
        var container = encoder.singleValueContainer()
        switch self {
        case .string(let v): try container.encode(v)
        case .int(let v): try container.encode(v)
        case .double(let v): try container.encode(v)
        case .bool(let v): try container.encode(v)
        case .array(let v): try container.encode(v)
        case .object(let v): try container.encode(v)
        case .null: try container.encodeNil()
        }
    }

    public var stringValue: String? {
        if case .string(let v) = self { return v }
        return nil
    }

    public var intValue: Int? {
        switch self {
        case .int(let v): return Int(v)
        case .double(let v): return Int(v)
        default: return nil
        }
    }

    public var boolValue: Bool? {
        if case .bool(let v) = self { return v }
        return nil
    }

    public var arrayValue: [JSONValue]? {
        if case .array(let v) = self { return v }
        return nil
    }

    public var objectValue: [String: JSONValue]? {
        if case .object(let v) = self { return v }
        return nil
    }
}

public struct Envelope: Codable, Equatable, Sendable {
    public let v: Int
    public let id: String
    public let kind: MessageKind
    public let type: String
    public let ts: Int64
    public let replyTo: String?
    public let status: String?
    public let payload: [String: JSONValue]?
    public let error: ProtocolErrorBody?

    public init(
        v: Int = MacMediaProtocol.version,
        id: String = UUID().uuidString,
        kind: MessageKind,
        type: String,
        ts: Int64 = Int64(Date().timeIntervalSince1970 * 1000),
        replyTo: String? = nil,
        status: String? = nil,
        payload: [String: JSONValue]? = nil,
        error: ProtocolErrorBody? = nil
    ) {
        self.v = v
        self.id = id
        self.kind = kind
        self.type = type
        self.ts = ts
        self.replyTo = replyTo
        self.status = status
        self.payload = payload
        self.error = error
    }

    public static func okResponse(
        replyTo: String,
        type: String,
        payload: [String: JSONValue]? = nil
    ) -> Envelope {
        Envelope(
            kind: .response,
            type: type,
            replyTo: replyTo,
            status: "ok",
            payload: payload
        )
    }

    public static func errorResponse(
        replyTo: String?,
        type: String,
        code: ProtocolErrorCode,
        message: String,
        retryable: Bool = false,
        hint: String? = nil
    ) -> Envelope {
        Envelope(
            kind: .error,
            type: type,
            replyTo: replyTo,
            status: "error",
            error: ProtocolErrorBody(code: code, message: message, retryable: retryable, hint: hint)
        )
    }

    public static func event(type: String, payload: [String: JSONValue]) -> Envelope {
        Envelope(kind: .event, type: type, payload: payload)
    }

    public func toJSONData() throws -> Data {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.withoutEscapingSlashes]
        return try encoder.encode(self)
    }

    public func toJSONString() throws -> String {
        let data = try toJSONData()
        return String(decoding: data, as: UTF8.self)
    }

    public static func decode(from data: Data) throws -> Envelope {
        try JSONDecoder().decode(Envelope.self, from: data)
    }
}

public extension Encodable {
    func toJSONObject() throws -> [String: JSONValue] {
        let data = try JSONEncoder().encode(self)
        let decoded = try JSONDecoder().decode(JSONValue.self, from: data)
        return decoded.objectValue ?? [:]
    }
}
