@testable import AyudaEndo
import XCTest

/// P8-S5: edge client parity with Android's `HttpAgentGatewayTest`, through a `URLProtocol` stub (no network).
final class HttpAgentGatewayTests: XCTestCase {
    private let base = "http://localhost:8787"
    private let body = Data(#"{"type":"WORKOUT_PLAN","checkin":{}}"#.utf8)

    private func request(_ kind: AgentRequestKind = .workoutPlan) -> AgentRequestPayload {
        AgentRequestPayload(kind: kind, body: body)
    }

    /// A current (v5) consent unless a test changes it.
    private let consents: FakeConsents = {
        let consents = FakeConsents()
        consents.store.set(ConsentRecord(version: 5, acceptedAt: Date(timeIntervalSince1970: 0)))
        return consents
    }()

    private func gateway(tokens: MemoryTokenStore = MemoryTokenStore(), base: String? = "http://localhost:8787/") -> HttpAgentGateway {
        HttpAgentGateway(baseURL: base, tokens: tokens, consents: consents, configuration: StubURLProtocol.configuration())
    }

    private var registry: StubRegistry { StubURLProtocol.registry }

    /// Install answers 201 with [token]; `/v1/agent` answers [agent].
    private func serve(token: String = "install-1", agent: @escaping @Sendable (RecordedRequest) -> StubReply) {
        registry.reset { request in
            request.path == "/v1/install" ? .json(201, #"{"install_token":""# + token + #""}"#) : agent(request)
        }
    }

    func testInstallsOnceThenSendsTheBearerTokenAndTheExactBody() async throws {
        let tokens = MemoryTokenStore()
        serve { _ in .json(200, Fixtures.fallbackResponse(.workoutPlan)) }
        let gateway = self.gateway(tokens: tokens)

        let first = try await gateway.send(request())
        let second = try await gateway.send(request())

        XCTAssertEqual(first, .success(AgentResponsePayload(kind: .workoutPlan, json: Fixtures.fallbackResponse(.workoutPlan))))
        XCTAssertEqual(second, first)
        XCTAssertEqual(registry.requests(to: "/v1/install").count, 1)
        let agentCalls = registry.requests(to: "/v1/agent")
        XCTAssertEqual(agentCalls.count, 2)
        XCTAssertEqual(agentCalls.map(\.method), ["POST", "POST"])
        XCTAssertEqual(agentCalls.first?.headers["Authorization"], "Bearer install-1")
        XCTAssertEqual(agentCalls.first?.headers["Content-Type"], "application/json; charset=utf-8")
        XCTAssertEqual(agentCalls.first?.body, body)
        XCTAssertEqual(agentCalls.first?.url.absoluteString, "http://localhost:8787/v1/agent")
        let stored = await tokens.token
        XCTAssertEqual(stored, "install-1")
    }

    /// M6: with a stored v4 consent (or none, or an unreadable one) nothing reaches the edge, not even `/v1/install`.
    func testWithAVersion4ConsentNothingIsSentUntilVersion5IsAccepted() async throws {
        let tokens = MemoryTokenStore()
        serve { _ in .json(200, Fixtures.fallbackResponse(.workoutPlan)) }
        let gateway = self.gateway(tokens: tokens)

        consents.store.set(ConsentRecord(version: 4, acceptedAt: Date(timeIntervalSince1970: 0)))
        let withV4 = try await gateway.send(request())
        XCTAssertEqual(withV4, .failure(.unavailable))
        consents.store.set(nil)
        let withNone = try await gateway.send(request())
        XCTAssertEqual(withNone, .failure(.unavailable))
        consents.store.set(ConsentRecord(version: 5, acceptedAt: Date(timeIntervalSince1970: 0)))
        consents.store.fail(with: InjectedStorageError())
        let unreadable = try await gateway.send(request())
        XCTAssertEqual(unreadable, .failure(.unavailable))
        XCTAssertTrue(registry.requests(to: "/v1/install").isEmpty)
        XCTAssertTrue(registry.requests(to: "/v1/agent").isEmpty)
        let stored = await tokens.token
        XCTAssertNil(stored)

        consents.store.fail(with: nil)
        let accepted = try await gateway.send(request())
        XCTAssertEqual(accepted, .success(AgentResponsePayload(kind: .workoutPlan, json: Fixtures.fallbackResponse(.workoutPlan))))
        XCTAssertEqual(registry.requests(to: "/v1/install").count, 1)
        XCTAssertEqual(registry.requests(to: "/v1/agent").count, 1)
    }

    func testAStoredTokenIsReusedWithoutInstalling() async throws {
        serve { _ in .json(200, Fixtures.fallbackResponse(.workoutPlan)) }
        let result = try await gateway(tokens: MemoryTokenStore(token: "kept")).send(request())
        XCTAssertEqual(result, .success(AgentResponsePayload(kind: .workoutPlan, json: Fixtures.fallbackResponse(.workoutPlan))))
        XCTAssertTrue(registry.requests(to: "/v1/install").isEmpty)
        XCTAssertEqual(registry.requests(to: "/v1/agent").first?.headers["Authorization"], "Bearer kept")
    }

    func testA401ForgetsTheTokenAndInstallsAgainOnce() async throws {
        let tokens = MemoryTokenStore(token: "stale")
        serve(token: "fresh") { request in
            request.headers["Authorization"] == "Bearer fresh"
                ? .json(200, Fixtures.fallbackResponse(.workoutPlan))
                : .json(401, #"{"error":"unauthorized"}"#)
        }
        let result = try await gateway(tokens: tokens).send(request())
        XCTAssertEqual(result, .success(AgentResponsePayload(kind: .workoutPlan, json: Fixtures.fallbackResponse(.workoutPlan))))
        XCTAssertEqual(registry.requests(to: "/v1/install").count, 1)
        XCTAssertEqual(registry.requests(to: "/v1/agent").map { $0.headers["Authorization"] }, ["Bearer stale", "Bearer fresh"])
        let stored = await tokens.token
        XCTAssertEqual(stored, "fresh")
    }

    func testASecond401IsRejectedWithoutAThirdAttempt() async throws {
        serve { _ in .json(401, "{}") }
        let result = try await gateway().send(request())
        XCTAssertEqual(result, .failure(.rejected))
        XCTAssertEqual(registry.requests(to: "/v1/agent").count, 2)
        XCTAssertEqual(registry.requests(to: "/v1/install").count, 2)
    }

    func testStatusesMapToTypedFailures() async throws {
        let cases: [(Int, GatewayFailure)] = [
            (429, .unavailable), (500, .unavailable), (503, .unavailable),
            (400, .rejected), (403, .rejected), (404, .rejected), (413, .rejected),
            (204, .malformed), (302, .malformed),
        ]
        for (status, expected) in cases {
            serve { _ in .http(status: status, body: Data("server text".utf8)) }
            let result = try await gateway(tokens: MemoryTokenStore(token: "t")).send(request())
            XCTAssertEqual(result, .failure(expected), "status \(status)")
        }
    }

    func testInstallFailuresAreTyped() async throws {
        let cases: [(StubReply, GatewayFailure)] = [
            (.json(503, "{}"), .unavailable),
            (.json(400, "{}"), .rejected),
            (.json(200, #"{"install_token":"   "}"#), .malformed),
            (.json(200, #"{"install_token":"a b"}"#), .malformed),
            (.json(201, #"{"install_token":7}"#), .malformed),
            (.json(201, "not json"), .malformed),
        ]
        for (reply, expected) in cases {
            let tokens = MemoryTokenStore()
            registry.reset { _ in reply }
            let result = try await gateway(tokens: tokens).send(request())
            XCTAssertEqual(result, .failure(expected), "\(reply)")
            XCTAssertTrue(registry.requests(to: "/v1/agent").isEmpty)
            let stored = await tokens.token
            XCTAssertNil(stored)
        }
    }

    func testAResponseForAnotherRequestTypeIsMalformed() async throws {
        serve { _ in .json(200, Fixtures.fallbackResponse(.nutritionPlan)) }
        let result = try await gateway().send(request(.workoutPlan))
        XCTAssertEqual(result, .failure(.malformed))
    }

    func testBrokenJsonAndContractViolationsAreMalformedWithoutCrashing() async throws {
        for body in ["{", "[]", "", Fixtures.completedWithoutResult(.workoutPlan)] {
            serve { _ in .json(200, body) }
            let result = try await gateway().send(request())
            XCTAssertEqual(result, .failure(.malformed), body)
        }
    }

    func testABodyOverTheCapIsMalformed() async throws {
        let oversized = Data(repeating: UInt8(ascii: " "), count: HttpAgentGateway.maxBodyBytes + 1)
        serve { _ in .http(status: 200, body: oversized) }
        let result = try await gateway().send(request())
        XCTAssertEqual(result, .failure(.malformed))
    }

    func testARedirectIsNeverFollowed() async throws {
        let elsewhere = URL(string: "http://localhost:8787/elsewhere")!
        serve { request in
            request.path == "/elsewhere" ? .json(200, Fixtures.fallbackResponse(.workoutPlan)) : .redirect(status: 307, location: elsewhere)
        }
        let result = try await gateway().send(request())
        XCTAssertTrue(registry.requests(to: "/elsewhere").isEmpty, "the redirect target was requested")
        XCTAssertEqual(result, .failure(.malformed))
    }

    func testTheRedirectDelegateRefusesEveryRedirect() async throws {
        let url = URL(string: "http://localhost:8787/v1/agent")!
        let response = try XCTUnwrap(HTTPURLResponse(url: url, statusCode: 302, httpVersion: "HTTP/1.1", headerFields: nil))
        let session = URLSession(configuration: .ephemeral)
        let task = session.dataTask(with: url)
        let next = await RedirectRefusingDelegate().urlSession(
            session, task: task, willPerformHTTPRedirection: response, newRequest: URLRequest(url: URL(string: "https://example.invalid/")!)
        )
        XCTAssertNil(next)
        session.invalidateAndCancel()
    }

    func testTransportErrorsAreTyped() async throws {
        let cases: [(URLError.Code, GatewayFailure)] = [
            (.timedOut, .timeout),
            (.notConnectedToInternet, .offline),
            (.cannotConnectToHost, .offline),
            (.networkConnectionLost, .offline),
        ]
        for (code, expected) in cases {
            serve { _ in .failure(code) }
            let result = try await gateway(tokens: MemoryTokenStore(token: "t")).send(request())
            XCTAssertEqual(result, .failure(expected), "\(code)")
        }
    }

    func testPlannerRequestsWait130SecondsAndOthers40() async throws {
        // Only the recorded timeouts matter here, not the replies.
        serve { _ in .json(200, Fixtures.fallbackResponse(.workoutPlan)) }
        let gateway = self.gateway(tokens: MemoryTokenStore(token: "t"))
        for kind in AgentRequestKind.allCases {
            _ = try await gateway.send(request(kind))
        }
        let timeouts = registry.requests(to: "/v1/agent").map(\.timeout)
        XCTAssertEqual(timeouts, [130, 130, 40])
        XCTAssertEqual(AgentRequestKind.allCases, [.nutritionPlan, .nutritionReplace, .workoutPlan], "WEL-4: no supplement request type")
    }

    func testWithoutABaseURLNothingIsSent() async throws {
        serve { _ in .json(200, Fixtures.fallbackResponse(.workoutPlan)) }
        for missing in [nil, "", "   "] as [String?] {
            let result = try await gateway(base: missing).send(request())
            XCTAssertEqual(result, .failure(.unavailable))
        }
        XCTAssertTrue(registry.requests.isEmpty)
    }

    func testATokenStoreThatCannotOpenIsUnavailable() async throws {
        let tokens = MemoryTokenStore()
        await tokens.fail(true)
        serve { _ in .json(200, Fixtures.fallbackResponse(.workoutPlan)) }
        let result = try await gateway(tokens: tokens).send(request())
        XCTAssertEqual(result, .failure(.unavailable))
        XCTAssertTrue(registry.requests.isEmpty)
    }

    // MARK: Base URL configuration

    func testTheBaseURLAcceptsHttpsAndDebugLocalhostOnly() {
        XCTAssertEqual(EdgeConfiguration.resolve(" https://edge.example.org/ ", allowInsecureLocalhost: false), "https://edge.example.org")
        XCTAssertEqual(EdgeConfiguration.resolve("http://localhost:8787", allowInsecureLocalhost: true), "http://localhost:8787")
        XCTAssertEqual(EdgeConfiguration.resolve("http://127.0.0.1:8787", allowInsecureLocalhost: true), "http://127.0.0.1:8787")
        XCTAssertNil(EdgeConfiguration.resolve("http://localhost:8787", allowInsecureLocalhost: false))
        XCTAssertNil(EdgeConfiguration.resolve("http://edge.example.org", allowInsecureLocalhost: true))
        XCTAssertNil(EdgeConfiguration.resolve("$(EDGE_BASE_URL)", allowInsecureLocalhost: true))
        XCTAssertNil(EdgeConfiguration.resolve("", allowInsecureLocalhost: true))
        XCTAssertNil(EdgeConfiguration.resolve(nil, allowInsecureLocalhost: true))
        XCTAssertNil(EdgeConfiguration.resolve("ftp://edge.example.org", allowInsecureLocalhost: true))
    }
}
