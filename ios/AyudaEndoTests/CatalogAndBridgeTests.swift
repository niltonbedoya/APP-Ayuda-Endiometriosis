@preconcurrency import Shared
@testable import AyudaEndo
import XCTest

/// P8-S3 catalogs (`shared/contracts/catalog/`, bundled as the `catalog` folder) and the Swift ↔ Kotlin bridge.
final class CatalogAndBridgeTests: XCTestCase {
    private func json(_ name: String) throws -> [String: Any] {
        let data = try Data(contentsOf: GoldenVectorTests.bundledFile("catalog", name))
        return try XCTUnwrap(try JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    /// Mirrors `ExerciseCatalogParityTest`: the Kotlin `ExerciseCatalog.DEFAULT` equals `exercises.json`.
    func testTheSharedExerciseCatalogEqualsTheJsonCatalog() throws {
        let file = try json("exercises.json")
        let catalog = ExerciseCatalog.Companion.shared.DEFAULT
        XCTAssertEqual(file["catalog_version"] as? String, catalog.version)

        let entries = try XCTUnwrap(file["exercises"] as? [[String: Any]])
        let expected = try entries.map { try KotlinBuilder.catalogExercise($0) }
        XCTAssertEqual(expected.map { $0.id }, catalog.exercises.map { $0.id }, "exercise ids and order")
        for (want, have) in zip(expected, catalog.exercises) {
            XCTAssertEqual(want, have, want.id)
        }

        let sessions = try XCTUnwrap(file["default_sessions"] as? [String: [String]])
        var kotlinSessions: [String: [String]] = [:]
        for (modality, ids) in catalog.defaultSessions {
            kotlinSessions[modality.name] = ids
        }
        XCTAssertEqual(sessions, kotlinSessions, "default_sessions")
    }

    /// The bundled curated knowledge decodes through the shared strict decoder (`SwiftInterop`), entry by entry.
    func testTheCuratedKnowledgeDecodesThroughTheSharedFramework() throws {
        let url = try GoldenVectorTests.bundledFile("catalog", "knowledge/es-ES.json")
        let text = try String(contentsOf: url, encoding: .utf8)
        let file = try json("knowledge/es-ES.json")
        let content = try XCTUnwrap(SwiftInterop.shared.decodeKnowledge(text: text), "the shared decoder rejected es-ES.json")
        XCTAssertEqual(content.locale, "es-ES")
        let sheetIds = try XCTUnwrap(file["supplements"] as? [[String: Any]]).compactMap { $0["id"] as? String }
        let articleIds = try XCTUnwrap(file["articles"] as? [[String: Any]]).compactMap { $0["id"] as? String }
        XCTAssertEqual(content.supplements.map { $0.id }, sheetIds)
        XCTAssertEqual(content.articles.map { $0.id }, articleIds)
        XCTAssertFalse(sheetIds.isEmpty)
        XCTAssertFalse(articleIds.isEmpty)
    }

    // MARK: Bridge

    func testSwiftCheckInRangesEqualTheSharedRanges() {
        let pain = CheckIn.Companion.shared.PAIN_RANGE
        let energy = CheckIn.Companion.shared.ENERGY_RANGE
        let bloating = CheckIn.Companion.shared.BLOATING_RANGE
        XCTAssertEqual([Int(pain.first), Int(pain.last)], [CheckInValues.painRange.lowerBound, CheckInValues.painRange.upperBound])
        XCTAssertEqual([Int(energy.first), Int(energy.last)], [CheckInValues.energyRange.lowerBound, CheckInValues.energyRange.upperBound])
        XCTAssertEqual([Int(bloating.first), Int(bloating.last)], [CheckInValues.bloatingRange.lowerBound, CheckInValues.bloatingRange.upperBound])
    }

    func testCheckInValuesRoundTripThroughTheSharedModel() throws {
        let values = Fixtures.checkIn().checkIn
        let shared = try XCTUnwrap(values.toShared())
        XCTAssertEqual(CheckInValues(shared), values)
        XCTAssertEqual(shared.bleedingLevel.name, "VERY_HEAVY")

        var outOfRange = values
        outOfRange.painScore = 11
        XCTAssertNil(outOfRange.toShared(), "an out-of-range value must never reach a Kotlin require")
        outOfRange.painScore = 3
        outOfRange.energy = 0
        XCTAssertNil(outOfRange.toShared())
    }

    func testEveryEnumMapsToTheSharedEntryWithTheSameWireName() {
        for value in PainOnsetValue.allCases { XCTAssertEqual(value.asShared.name, value.rawValue) }
        for value in BleedingLevelValue.allCases { XCTAssertEqual(value.asShared.name, value.rawValue) }
        for value in SymptomValue.allCases { XCTAssertEqual(value.asShared.name, value.rawValue) }
        for value in TrafficLightValue.allCases { XCTAssertEqual(value.asShared.name, value.rawValue) }
        for value in SafetyStatusValue.allCases { XCTAssertEqual(value.asShared.name, value.rawValue) }
        for value in EmergencyReasonValue.allCases { XCTAssertEqual(value.asShared.name, value.rawValue) }
    }

    func testGatewayFailuresAndRequestKindsMapToTheSharedEnums() {
        // Both modules declare `GatewayFailure`: this file imports both, so it names the Swift one explicitly.
        let failures: [AyudaEndo.GatewayFailure] = [.offline, .timeout, .rejected, .unavailable, .malformed]
        XCTAssertEqual(failures.map { $0.asShared.name }, ["OFFLINE", "TIMEOUT", "REJECTED", "UNAVAILABLE", "MALFORMED"])
        for kind in AgentRequestKind.allCases {
            XCTAssertEqual(kind.asShared.name, kind.rawValue)
        }
    }

    func testTheSharedTriageRunsOnBridgedValues() throws {
        var values = Fixtures.checkIn().checkIn
        values.symptoms = [.fever]
        let evaluation = Triage.shared.evaluate(
            checkIn: try XCTUnwrap(values.toShared()),
            profile: RiskFlags(pregnant: true).toShared(),
            message: nil
        )
        XCTAssertEqual(SafetyStatusValue(evaluation.status), .emergencyRedirect)
        XCTAssertTrue(evaluation.emergencyReasons.map { $0.name }.contains("FEVER"))
        XCTAssertTrue(evaluation.requiredDisclaimers.map { $0.name }.contains("PREGNANCY"))
    }

    func testTheAgentRequestPayloadIsTheSharedSerialization() throws {
        let checkIn = try XCTUnwrap(Fixtures.checkIn().checkIn.toShared())
        let request = AgentRequest(
            type: AgentRequestType.workoutPlan,
            checkIn: checkIn,
            profile: nil,
            currentPhase: nil,
            message: nil,
            projectedPhases: nil,
            batchCooking: nil,
            currentPlan: nil,
            replaceTarget: nil
        )
        let payload = try XCTUnwrap(AgentRequestPayload(request))
        XCTAssertEqual(payload.kind, .workoutPlan)
        let object = try XCTUnwrap(try JSONSerialization.jsonObject(with: payload.body) as? [String: Any])
        XCTAssertEqual(object["type"] as? String, "WORKOUT_PLAN")
        XCTAssertNotNil(object["checkin"])
    }

    func testResponseValidationChecksTheContractAndTheRequestType() {
        XCTAssertNotNil(AgentResponseValidator.validate(json: Fixtures.emergencyResponse(.workoutPlan), kind: .workoutPlan))
        XCTAssertNil(AgentResponseValidator.validate(json: Fixtures.emergencyResponse(.workoutPlan), kind: .nutritionPlan))
        XCTAssertNil(AgentResponseValidator.validate(json: Fixtures.completedWithoutResult(.workoutPlan), kind: .workoutPlan))
        XCTAssertNil(AgentResponseValidator.validate(json: "{", kind: .workoutPlan))
        let payload = AgentResponseValidator.validate(json: Fixtures.emergencyResponse(.workoutPlan), kind: .workoutPlan)
        XCTAssertEqual(payload?.decode()?.requestType.name, "WORKOUT_PLAN")
    }

    // MARK: LocalDate

    func testLocalDateMatchesEpochDaysAndIsoText() {
        XCTAssertEqual(LocalDate(iso: "1970-01-01")?.epochDay, 0)
        XCTAssertEqual(LocalDate(iso: "2026-11-28")?.epochDay, 20785)
        XCTAssertEqual(LocalDate(epochDay: 20785).iso, "2026-11-28")
        XCTAssertEqual(LocalDate(epochDay: -1).iso, "1969-12-31")
        XCTAssertEqual(LocalDate(iso: "2024-02-29")?.adding(days: 1).iso, "2024-03-01")
        XCTAssertNil(LocalDate(iso: "2026-02-29"))
        XCTAssertNil(LocalDate(iso: "2026-1-05"))
        XCTAssertNil(LocalDate(iso: "2026-13-01"))
        XCTAssertNil(LocalDate(iso: "2026-11-28T00:00"))
        for day in stride(from: -800, through: 80_000, by: 37) {
            XCTAssertEqual(LocalDate(iso: LocalDate(epochDay: day).iso)?.epochDay, day)
        }
    }
}
