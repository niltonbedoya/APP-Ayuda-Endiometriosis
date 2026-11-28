@testable import AyudaEndo
import XCTest

/// SAF-3 on "Movimiento" (Android `MovementViewModelTest`) and the set timer transitions (shared `SetTimerState`).
@MainActor
final class MovementFlowTests: XCTestCase {
    private static let safe = #"{"status":"SAFE","alert_level":"INFO","emergency_reasons":[],"warning_reasons":[],"required_disclaimers":["GENERAL_NOT_MEDICAL_ADVICE"]}"#
    private static let audit = #"{"status":"APPROVED","contract_violations":[],"safety_violations":[],"atomic_parity_verified":true}"#

    /// A forged answer for a RED day: a restorative label around a heavy strength exercise.
    private static let heavyOnRed = #"{"outcome":"COMPLETED","request_type":"WORKOUT_PLAN","safety":"# + safe
        + #","result":{"modality":"RESTORATIVE","exercises":["#
        + #"{"exercise_id":"childs_pose","name":"Postura del niño","biomechanical_target":"Descompresión lumbopélvica","sets":2,"reps_or_duration":"60 s","video_ref":"childs-pose","safety_notes":"Para si notas dolor.","load_tags":[]},"#
        + #"{"exercise_id":"dumbbell_romanian_deadlift","name":"Peso muerto rumano","biomechanical_target":"Isquiotibiales","sets":3,"reps_or_duration":"8","video_ref":"rdl","safety_notes":"Espalda larga.","load_tags":["HEAVY_LOAD","HIGH_INTRA_ABDOMINAL_PRESSURE"]}"#
        + #"],"contraindicated_movements":[]},"audit":"# + audit + #","provider":"gemini","model":"gemini-3-flash"}"#

    func testOnARedDayAHeavyAnswerIsNeverShownAndTheSessionStaysRestorative() async {
        XCTAssertNotNil(AgentResponsePayload(kind: .workoutPlan, json: Self.heavyOnRed).decode(), "the forged answer is a valid envelope")
        let app = FakeApp()
        app.onboard()
        app.store(safeCheckIn(.red))
        app.gateway.answer(.workoutPlan, json: Self.heavyOnRed)
        let model = MovementModel(dependencies: app.dependencies, timer: SetTimerController(sleep: nil))
        let observing = Task { await model.observe() }
        defer { observing.cancel() }
        await waitUntil("today's day") { model.day != nil }

        XCTAssertEqual(model.day?.modality, .restorative)
        XCTAssertEqual(model.day?.canPersonalize, true)
        await model.personalize()

        XCTAssertEqual(app.gateway.requests.current.count, 1)
        XCTAssertFalse(model.personalized)
        XCTAssertEqual(model.notice, .keptDefault)
        XCTAssertFalse(model.session.isEmpty)
        XCTAssertTrue(model.session.allSatisfy { $0.modality == .restorative && !$0.hasLoadTags }, "\(model.session)")
        XCTAssertFalse(model.session.contains { $0.exerciseId == "dumbbell_romanian_deadlift" })
    }

    func testWithoutACheckInTheDayCountsAsRedAndNothingIsSent() async {
        let app = FakeApp()
        app.onboard()
        let model = MovementModel(dependencies: app.dependencies, timer: SetTimerController(sleep: nil))
        let observing = Task { await model.observe() }
        defer { observing.cancel() }
        await waitUntil("today's day") { model.day != nil }

        XCTAssertEqual(model.day?.status, .red)
        XCTAssertEqual(model.day?.modality, .restorative)
        XCTAssertEqual(model.day?.canPersonalize, false)
        await model.personalize()
        XCTAssertTrue(app.gateway.requests.current.isEmpty)
        XCTAssertTrue(model.session.allSatisfy { $0.modality == .restorative && !$0.hasLoadTags })
    }

    func testTheDefaultRedSessionHasNoLoadedWork() {
        let session = SharedRules.defaultSession(.red, pregnant: false)
        XCTAssertFalse(session.isEmpty)
        XCTAssertTrue(session.allSatisfy { $0.modality == .restorative && !$0.hasLoadTags })
    }

    // MARK: Set timer

    private let timed = SessionItem(exerciseId: "childs_pose", sets: 2, doseKind: .time, amount: 3, restSeconds: 2, modality: .restorative, hasLoadTags: false)

    func testTimedSetsCountDownRestAndFinish() throws {
        let timer = SetTimerController(sleep: nil)
        XCTAssertTrue(timer.start(timed))
        var snapshot = try XCTUnwrap(timer.snapshot)
        XCTAssertEqual(snapshot.set, 1)
        XCTAssertEqual(snapshot.phase, .work)
        XCTAssertEqual(snapshot.remainingSeconds, 3)
        XCTAssertTrue(snapshot.counting)

        timer.tick()
        timer.tick()
        XCTAssertEqual(timer.snapshot?.remainingSeconds, 1)
        timer.tick()
        snapshot = try XCTUnwrap(timer.snapshot)
        XCTAssertEqual(snapshot.phase, .rest)
        XCTAssertEqual(snapshot.remainingSeconds, 2)

        timer.pause()
        XCTAssertEqual(timer.snapshot?.paused, true)
        timer.tick()
        XCTAssertEqual(timer.snapshot?.remainingSeconds, 2, "a paused timer does not count")
        timer.resume()
        XCTAssertEqual(timer.snapshot?.paused, false)

        timer.skipRest()
        snapshot = try XCTUnwrap(timer.snapshot)
        XCTAssertEqual(snapshot.set, 2)
        XCTAssertEqual(snapshot.phase, .work)
        XCTAssertEqual(snapshot.remainingSeconds, 3)

        timer.tick()
        timer.tick()
        timer.tick()
        snapshot = try XCTUnwrap(timer.snapshot)
        XCTAssertEqual(snapshot.phase, .finished, "the last set has no rest")
        XCTAssertNil(snapshot.remainingSeconds)
        XCTAssertFalse(snapshot.counting)

        timer.close()
        XCTAssertNil(timer.snapshot)
    }

    func testRepSetsWaitForTheUserAndSkipRestOnlyActsWhileResting() throws {
        let reps = SessionItem(exerciseId: "glute_bridge", sets: 2, doseKind: .reps, amount: 10, restSeconds: 30, modality: .strength, hasLoadTags: false)
        let timer = SetTimerController(sleep: nil)
        XCTAssertTrue(timer.start(reps))
        XCTAssertNil(timer.snapshot?.remainingSeconds)
        XCTAssertEqual(timer.snapshot?.counting, false)

        timer.skipRest()
        XCTAssertEqual(timer.snapshot?.phase, .work, "skip rest does nothing while working")
        timer.completeSet()
        XCTAssertEqual(timer.snapshot?.phase, .rest)
        XCTAssertEqual(timer.snapshot?.remainingSeconds, 30)
        timer.skipRest()
        XCTAssertEqual(timer.snapshot?.set, 2)
        timer.finish()
        XCTAssertEqual(timer.snapshot?.phase, .finished)
    }

    func testImpossibleValuesNeverStartATimer() {
        let timer = SetTimerController(sleep: nil)
        let broken = SessionItem(exerciseId: "childs_pose", sets: 0, doseKind: .time, amount: 30, restSeconds: 0, modality: .restorative, hasLoadTags: false)
        XCTAssertFalse(timer.start(broken))
        XCTAssertNil(timer.snapshot)
    }
}
