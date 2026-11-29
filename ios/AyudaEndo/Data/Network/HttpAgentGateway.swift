import Foundation

/// The reply was larger than the client accepts.
struct OversizedResponseError: Error, Equatable, Sendable {}

/// Refuses every HTTP redirect, like Android's `instanceFollowRedirects = false`: the 3xx response itself becomes
/// the final response, which the gateway reports as `.malformed`.
final class RedirectRefusingDelegate: NSObject, URLSessionTaskDelegate, Sendable {
    func urlSession(
        _ session: URLSession,
        task: URLSessionTask,
        willPerformHTTPRedirection response: HTTPURLResponse,
        newRequest request: URLRequest
    ) async -> URLRequest? {
        nil
    }
}

/// Client of the edge gateway (`edge/README.md`, ADR-0007), with the same behaviour as Android's
/// `HttpAgentGateway`:
/// - `POST /v1/install` once (200 or 201 with `{"install_token": "…"}`), the token kept in the encrypted
///   database and sent as `Authorization: Bearer`; a 401 forgets the token and installs again, once;
/// - 429 and 5xx are `.unavailable`, other 4xx `.rejected`, anything else but 200 (a refused redirect included)
///   `.malformed`; a 200 body must decode under the shared contract and carry the request's `request_type`;
/// - planner requests wait 130 s for the 120 s edge deadline, the others 40 s; bodies are capped at 512 KiB;
/// - an ephemeral session: no cookies, no cache, no credential storage;
/// - [consents] is read before every exchange, the install included: without the current consent (v5), or when it
///   cannot be read, nothing is sent and the result is `.unavailable` (the feature models check it too).
/// Nothing from the server or a model is ever returned as text.
///
/// URLSession has no connect timeout separate from the request timeout (Android: 15 s connect): the idle
/// `timeoutInterval` below covers connecting too.
final class HttpAgentGateway: AgentGateway {
    static let plannerTimeout: TimeInterval = 130
    static let defaultTimeout: TimeInterval = 40
    static let maxBodyBytes = 512 * 1024

    private let base: String?
    private let session: URLSession
    private let tokens: TokenCoordinator
    private let consents: any ConsentRepository
    private let maxBodyBytes: Int

    /// [baseURL] is the resolved `EdgeConfiguration` value (`nil` means no gateway is configured). [configuration]
    /// is for tests, which register a `URLProtocol` stub on an ephemeral configuration.
    init(
        baseURL: String?,
        tokens: any InstallTokenStore,
        consents: any ConsentRepository,
        configuration: URLSessionConfiguration = .ephemeral,
        maxBodyBytes: Int = HttpAgentGateway.maxBodyBytes
    ) {
        var trimmed = (baseURL ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        while trimmed.hasSuffix("/") { trimmed.removeLast() }
        self.base = trimmed.isEmpty ? nil : trimmed
        configuration.httpCookieStorage = nil
        configuration.httpShouldSetCookies = false
        configuration.urlCache = nil
        configuration.urlCredentialStorage = nil
        configuration.requestCachePolicy = .reloadIgnoringLocalCacheData
        configuration.waitsForConnectivity = false
        self.session = URLSession(configuration: configuration, delegate: RedirectRefusingDelegate(), delegateQueue: nil)
        self.maxBodyBytes = maxBodyBytes
        self.tokens = TokenCoordinator(store: tokens)
        self.consents = consents
    }

    deinit {
        session.invalidateAndCancel()
    }

    func send(_ request: AgentRequestPayload) async throws -> GatewayResult {
        guard await hasCurrentConsent() else { return .failure(.unavailable) }
        guard let base else { return .failure(.unavailable) }
        do {
            return try await exchange(request, base: base)
        } catch is CancellationError {
            throw CancellationError()
        } catch let error as URLError {
            if error.code == .cancelled, Task.isCancelled { throw CancellationError() }
            return .failure(error.code == .timedOut ? .timeout : .offline)
        } catch is OversizedResponseError {
            return .failure(.malformed)
        } catch {
            // For example the encrypted token store cannot be opened right now. Not logged: messages may name files.
            return .failure(.unavailable)
        }
    }

    /// A failed read counts as no consent: nothing is sent.
    private func hasCurrentConsent() async -> Bool {
        let record: ConsentRecord? = try? await consents.get()
        return await SharedRules.isCurrentConsent(record)
    }

    private func exchange(_ request: AgentRequestPayload, base: String) async throws -> GatewayResult {
        let timeout = request.kind.isPlanner ? Self.plannerTimeout : Self.defaultTimeout
        let install: @Sendable () async throws -> HTTPReply = { [session, maxBodyBytes] in
            try await Self.post(session: session, url: base + "/v1/install", headers: [:], body: nil,
                                timeout: Self.defaultTimeout, maxBodyBytes: maxBodyBytes)
        }
        var token: String
        switch try await tokens.current(install: install) {
        case let .ready(value): token = value
        case let .missing(reason): return .failure(reason)
        }
        var reply = try await postAgent(request, base: base, token: token, timeout: timeout)
        if reply.status == 401 {
            // The signing secret was rotated or the token is stale: forget it and install again, once.
            try await tokens.forget(token)
            switch try await tokens.current(install: install) {
            case let .ready(value): token = value
            case let .missing(reason): return .failure(reason)
            }
            reply = try await postAgent(request, base: base, token: token, timeout: timeout)
        }
        guard reply.status == 200 else { return .failure(Self.statusFailure(reply.status)) }
        let json = String(decoding: reply.body, as: UTF8.self)
        guard let payload = AgentResponseValidator.validate(json: json, kind: request.kind) else { return .failure(.malformed) }
        return .success(payload)
    }

    private func postAgent(_ request: AgentRequestPayload, base: String, token: String, timeout: TimeInterval) async throws -> HTTPReply {
        try await Self.post(
            session: session,
            url: base + "/v1/agent",
            headers: [
                "Authorization": "Bearer \(token)",
                "Content-Type": "application/json; charset=utf-8",
                "Accept": "application/json",
            ],
            body: request.body,
            timeout: timeout,
            maxBodyBytes: maxBodyBytes
        )
    }

    /// One POST. Transport problems throw (`URLError`, `OversizedResponseError`); any HTTP status is a reply.
    private static func post(
        session: URLSession,
        url: String,
        headers: [String: String],
        body: Data?,
        timeout: TimeInterval,
        maxBodyBytes: Int
    ) async throws -> HTTPReply {
        guard let target = URL(string: url) else { throw URLError(.badURL) }
        var request = URLRequest(url: target, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: timeout)
        request.httpMethod = "POST"
        request.httpShouldHandleCookies = false
        for (name, value) in headers {
            request.setValue(value, forHTTPHeaderField: name)
        }
        request.httpBody = body ?? Data()
        let (bytes, response) = try await session.bytes(for: request)
        guard let http = response as? HTTPURLResponse else { throw URLError(.badServerResponse) }
        if http.expectedContentLength > Int64(maxBodyBytes) { throw OversizedResponseError() }
        var data = Data()
        for try await byte in bytes {
            if data.count >= maxBodyBytes { throw OversizedResponseError() }
            data.append(byte)
        }
        return HTTPReply(status: http.statusCode, body: data)
    }

    static func statusFailure(_ status: Int) -> GatewayFailure {
        if status == 429 || status >= 500 { return .unavailable }
        if status >= 400 { return .rejected }
        return .malformed
    }
}

struct HTTPReply: Sendable {
    let status: Int
    let body: Data
}

/// Reads the install token from `/v1/install`: a JSON object whose `install_token` is a string without whitespace.
enum InstallTokenParser {
    static func parse(_ body: Data) -> String? {
        guard let object = try? JSONSerialization.jsonObject(with: body) as? [String: Any],
              let token = object["install_token"] as? String,
              !token.isEmpty,
              !token.contains(where: { $0.isWhitespace }) else { return nil }
        return token
    }
}

/// Serializes token installs like Android's mutex: concurrent callers share one in-flight `/v1/install`, and a
/// rejected token is cleared only if it is still the stored one (a concurrent request may already have replaced it).
actor TokenCoordinator {
    enum Outcome: Sendable {
        case ready(String)
        case missing(GatewayFailure)
    }

    private let store: any InstallTokenStore
    private var inFlight: Task<Outcome, any Error>?

    init(store: any InstallTokenStore) {
        self.store = store
    }

    /// The stored token, or a fresh one from [install] (one install at a time).
    func current(install: @escaping @Sendable () async throws -> HTTPReply) async throws -> Outcome {
        if let inFlight { return try await inFlight.value }
        let store = self.store
        let task = Task<Outcome, any Error> {
            if let stored = try await store.get() { return .ready(stored) }
            let reply = try await install()
            guard reply.status == 200 || reply.status == 201 else {
                return .missing(HttpAgentGateway.statusFailure(reply.status))
            }
            guard let token = InstallTokenParser.parse(reply.body) else { return .missing(.malformed) }
            try await store.save(token)
            return .ready(token)
        }
        inFlight = task
        defer { inFlight = nil }
        return try await task.value
    }

    func forget(_ rejected: String) async throws {
        if let inFlight { _ = try? await inFlight.value }
        if try await store.get() == rejected {
            try await store.clear()
        }
    }
}
