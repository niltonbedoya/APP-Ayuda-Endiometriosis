import Foundation

/// What a stubbed request looked like when it reached the "network".
struct RecordedRequest: Sendable {
    let url: URL
    let method: String
    let headers: [String: String]
    let body: Data
    let timeout: TimeInterval

    var path: String { url.path }
}

/// What the stub answers.
enum StubReply: Sendable {
    case http(status: Int, body: Data, headers: [String: String] = [:])
    /// Calls `wasRedirectedTo` (a real redirect as URLSession sees one), then delivers the 3xx response.
    case redirect(status: Int, location: URL)
    case failure(URLError.Code)

    static func json(_ status: Int, _ text: String) -> StubReply {
        .http(status: status, body: Data(text.utf8), headers: ["Content-Type": "application/json"])
    }
}

/// The handler and the recorded requests, shared by every `StubURLProtocol` instance.
/// `@unchecked Sendable`: every mutable property is read and written only inside `lock.withLock`.
final class StubRegistry: @unchecked Sendable {
    private let lock = NSLock()
    private var handler: @Sendable (RecordedRequest) -> StubReply = { _ in .http(status: 500, body: Data()) }
    private var recorded: [RecordedRequest] = []

    func reset(_ handler: @escaping @Sendable (RecordedRequest) -> StubReply) {
        lock.withLock {
            self.handler = handler
            recorded = []
        }
    }

    var requests: [RecordedRequest] { lock.withLock { recorded } }

    func requests(to path: String) -> [RecordedRequest] { requests.filter { $0.path == path } }

    fileprivate func reply(to request: RecordedRequest) -> StubReply {
        lock.withLock {
            recorded.append(request)
            return handler(request)
        }
    }
}

/// A `URLProtocol` that answers every request from `StubRegistry.shared`, so gateway tests never touch the network.
final class StubURLProtocol: URLProtocol {
    static let registry = StubRegistry()

    /// An ephemeral configuration that routes every request through this stub.
    static func configuration() -> URLSessionConfiguration {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.protocolClasses = [StubURLProtocol.self]
        return configuration
    }

    override class func canInit(with request: URLRequest) -> Bool { true }

    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        guard let url = request.url else {
            client?.urlProtocol(self, didFailWithError: URLError(.badURL))
            return
        }
        let recorded = RecordedRequest(
            url: url,
            method: request.httpMethod ?? "GET",
            headers: request.allHTTPHeaderFields ?? [:],
            body: Self.body(of: request),
            timeout: request.timeoutInterval
        )
        switch Self.registry.reply(to: recorded) {
        case let .http(status, body, headers):
            deliver(status: status, headers: headers, body: body, url: url)
        case let .redirect(status, location):
            let response = HTTPURLResponse(url: url, statusCode: status, httpVersion: "HTTP/1.1", headerFields: ["Location": location.absoluteString])!
            client?.urlProtocol(self, wasRedirectedTo: URLRequest(url: location), redirectResponse: response)
            deliver(status: status, headers: ["Location": location.absoluteString], body: Data(), url: url)
        case let .failure(code):
            client?.urlProtocol(self, didFailWithError: URLError(code))
        }
    }

    override func stopLoading() {}

    private func deliver(status: Int, headers: [String: String], body: Data, url: URL) {
        let response = HTTPURLResponse(url: url, statusCode: status, httpVersion: "HTTP/1.1", headerFields: headers)!
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        if !body.isEmpty { client?.urlProtocol(self, didLoad: body) }
        client?.urlProtocolDidFinishLoading(self)
    }

    /// URLSession hands protocols the body as a stream, not as `httpBody`.
    private static func body(of request: URLRequest) -> Data {
        if let body = request.httpBody { return body }
        guard let stream = request.httpBodyStream else { return Data() }
        stream.open()
        defer { stream.close() }
        var data = Data()
        var buffer = [UInt8](repeating: 0, count: 4096)
        while stream.hasBytesAvailable {
            let read = stream.read(&buffer, maxLength: buffer.count)
            if read <= 0 { break }
            data.append(buffer, count: read)
        }
        return data
    }
}
