import Foundation

/// Talks to the partner API. Adds the gateway header, the Bearer token and JSON handling.
@MainActor
final class APIClient {
    let config: APIConfig
    var token: String?
    /// Called when an authorized request gets 401: the session is over.
    var onUnauthorized: (() -> Void)?

    private let transport: URLSession

    init(config: APIConfig = .current, transport: URLSession = .shared) {
        self.config = config
        self.transport = transport
    }

    func get<T: Decodable>(_ type: T.Type, _ path: String, query: [URLQueryItem] = []) async throws -> T {
        let data = try await send("GET", path, query: query)
        return try decode(type, from: data)
    }

    func post<T: Decodable>(_ type: T.Type, _ path: String, body: (any Encodable)? = nil,
                            authorized: Bool = true) async throws -> T {
        let data = try await send("POST", path, body: body, authorized: authorized)
        return try decode(type, from: data)
    }

    /// POST that only needs to succeed; the response body is ignored.
    func post(_ path: String, body: (any Encodable)? = nil) async throws {
        _ = try await send("POST", path, body: body)
    }

    func delete(_ path: String) async throws {
        _ = try await send("DELETE", path)
    }

    private func send(_ method: String, _ path: String, query: [URLQueryItem] = [],
                      body: (any Encodable)? = nil, authorized: Bool = true) async throws -> Data {
        guard let baseURL = config.baseURL,
              var components = URLComponents(url: baseURL.appendingPathComponent(path),
                                             resolvingAgainstBaseURL: false) else {
            throw APIError.configuration
        }
        if !query.isEmpty { components.queryItems = query }
        guard let url = components.url else { throw APIError.configuration }

        var request = URLRequest(url: url, timeoutInterval: 20)
        request.httpMethod = method
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        if let devKey = config.devKey { request.setValue(devKey, forHTTPHeaderField: "X-Grad-Dev-Key") }
        if authorized, let token { request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization") }
        if let body {
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
            request.httpBody = try JSONEncoder().encode(body)
        }

        let data: Data
        let response: URLResponse
        do {
            (data, response) = try await transport.data(for: request)
        } catch let error as URLError where error.code == .cancelled {
            throw CancellationError()
        } catch is CancellationError {
            throw CancellationError()
        } catch {
            throw APIError.network
        }
        guard let http = response as? HTTPURLResponse else { throw APIError.network }
        if (200...299).contains(http.statusCode) { return data }

        let code = (try? JSONDecoder().decode(ErrorBody.self, from: data))?.error
        if http.statusCode == 401 {
            if authorized && token != nil && code == nil { onUnauthorized?() }
            throw APIError.unauthorized(code: code)
        }
        throw APIError.server(status: http.statusCode, code: code)
    }

    private func decode<T: Decodable>(_ type: T.Type, from data: Data) throws -> T {
        do {
            return try JSONDecoder.partner.decode(type, from: data)
        } catch {
            throw APIError.decoding
        }
    }

    private struct ErrorBody: Decodable { let error: String? }
}

extension JSONDecoder {
    static var partner: JSONDecoder {
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .custom { decoder in
            let value = try decoder.singleValueContainer().decode(String.self)
            guard let date = APIDate.parse(value) else {
                throw DecodingError.dataCorrupted(.init(codingPath: decoder.codingPath, debugDescription: "Bad date"))
            }
            return date
        }
        return decoder
    }
}

enum APIDate {
    static func parse(_ value: String) -> Date? {
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        if let date = formatter.date(from: value) { return date }
        formatter.formatOptions = [.withInternetDateTime]
        return formatter.date(from: value)
    }
}
