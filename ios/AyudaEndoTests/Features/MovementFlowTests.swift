@testable import AyudaEndo
import XCTest

/// WEL-2 on "Movimiento" (Android `MovementViewModelTest`) and the set timer transitions (shared `SetTimerState`).
@MainActor
final class MovementFlowTests: XCTestCase {
    private static let audit = #"{"status":"APPROVED","contract_violations":[],"safety_violations":[],"atomic_parity_verified":true}"#

    /// A forged answer for a RED day: a gentle label around a heavy strength exercise.
    private static let heavyOnRed = #"{"outcome":"COMPLETED","request_type":"WORKOUT_PLAN","wellness_notice":"WELLNESS_V1","#
        + #""result":{"modality":"GENTLE","exercises":["#
        + #"{"exercise_id":"childs_pose","name":"Postura del niño","biomechanical_target":"Descompresión lumbopélvica","sets":2,"reps_or_duration":"60 s","video_ref":"childs-pose","movement_notes":"Para si notas dolor.","load_tags":[]},"#
        + #"{"exercise_id":"dumbbell_romanian_deadlift","name":"Peso muerto rumano","biomechanical_target":"Isquiotibiales","sets":3,"reps_or_duration":"8","video_ref":"rdl","movement_notes":"Espalda larga.","load_tags":["HEAVY_LOAD","HIGH_INTRA_ABDOMINAL_PRESSURE"]}"#
        + #"],"intensity_guidelines":[]},"audit":"# + audit + #","provider":"gemini","model":"gemini-3-flash"}"#

    func testOnARedDayAHeavyAnswerIsNeverShownAndTheSessionStaysGentle() async {
        XCTAssertNotNil(AgentResponsePayload(kind: .workoutPlan, json: Self.heavyOnRed).decode(), "the forged answer is a valid envelope")
        let app = FakeApp()
        app.onboard()
        app.store(safeCheckIn(.red))
        app.gateway.answer(.workoutPlan, json: Self.heavyOnRed)
        let model = MovementModel(dependencies: app.dependencies, timer: SetTimerController(sleep: nil))
        let observing = Task { await model.observe() }
        defer { observing.cancel() }
        await waitUntil("today's day") { model.day != nil }

        XCTAssertEqual(model.day?.modality, .gentle)
        XCTAssertEqual(model.day?.canPersonalize, true)
        await model.personalize()

        XCTAssertEqual(app.gateway.requests.current.count, 1)
        XCTAssertFalse(model.personalized)
        XCTAssertEqual(model.notice, .keptDefault)
        XCTAssertFalse(model.session.isEmpty)
        XCTAssertTrue(model.session.allSatisfy { $0.modality == .gentle && !$0.hasLoadTags }, "\(model.session)")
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
        XCTAssertEqual(model.day?.modality, .gentle)
        XCTAssertEqual(model.day?.canPersonalize, false)
        await model.personalize()
        XCTAssertTrue(app.gateway.requests.current.isEmpty)
        XCTAssertTrue(model.session.allSatisfy { $0.modality == .gentle && !$0.hasLoadTags })
    }

    func testTheDefaultRedSessionHasNoLoadedWork() {
        let session = SharedRules.defaultSession(.red)
        XCTAssertFalse(session.isEmpty)
        XCTAssertTrue(session.allSatisfy { $0.modality == .gentle && !$0.hasLoadTags })
    }

    // MARK: Set timer

    private let timed = SessionItem(exerciseId: "childs_pose", sets: 2, doseKind: .time, amount: 3, restSeconds: 2, modality: .gentle, hasLoadTags: false)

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
        let broken = SessionItem(exerciseId: "childs_pose", sets: 0, doseKind: .time, amount: 30, restSeconds: 0, modality: .gentle, hasLoadTags: false)
        XCTAssertFalse(timer.start(broken))
        XCTAssertNil(timer.snapshot)
    }

    // MARK: Explorar por tipo (S7)

    func testEveryCategoryHasAtLeastThreeExercisesAndTheGentleOnesCarryNoLoad() {
        XCTAssertEqual(ExerciseCategoryValue.allCases.count, 6)
        for category in ExerciseCategoryValue.allCases {
            let items = SharedRules.categoryExercises(category)
            XCTAssertGreaterThanOrEqual(items.count, 3, category.rawValue)
            for item in items {
                XCTAssertEqual(item.modality, category == .strength ? .strength : .gentle, item.exerciseId)
                if category != .strength { XCTAssertFalse(item.hasLoadTags, item.exerciseId) }
                XCTAssertFalse(ExerciseCopy.cues(item.exerciseId).isEmpty, item.exerciseId)
                XCTAssertNotNil(ExerciseCopy.illustration(item.exerciseId), item.exerciseId)
            }
        }
    }

    func testTheCategoryNotesFollowTheTrafficLight() {
        XCTAssertEqual(ExerciseCopy.exploreNote(.red), "Hoy, mejor relajación, respiración o meditación.")
        XCTAssertEqual(ExerciseCopy.exploreNote(.yellow), "Estiramientos suaves y suelo pélvico van bien en un día moderado.")
        XCTAssertEqual(ExerciseCopy.exploreNote(.green), "Buen día para fuerza si te apetece.")
        XCTAssertEqual(SharedRules.categoryFit(.breathing, checkIn: .red), .suggested)
        XCTAssertEqual(SharedRules.categoryFit(.stretching, checkIn: .yellow), .suggested)
        XCTAssertEqual(SharedRules.categoryFit(.strength, checkIn: .green), .suggested)
        XCTAssertEqual(SharedRules.categoryFit(.meditation, checkIn: .green), .fine)
    }

    /// WEL-2: on a RED day (or without a check-in) strength is not recommended and no strength exercise can start.
    func testOnARedDayNoStrengthExerciseCanBeStartedFromACategory() async {
        for light: TrafficLightValue? in [.red, nil] {
            XCTAssertEqual(SharedRules.categoryFit(.strength, checkIn: light), .notToday)
            for item in SharedRules.categoryExercises(.strength) {
                XCTAssertFalse(SharedRules.canStart(item.exerciseId, checkIn: light), item.exerciseId)
            }
            for category in ExerciseCategoryValue.allCases where category != .strength {
                for item in SharedRules.categoryExercises(category) {
                    XCTAssertTrue(SharedRules.canStart(item.exerciseId, checkIn: light), item.exerciseId)
                }
            }
        }
        let app = FakeApp()
        app.onboard()
        app.store(safeCheckIn(.red))
        let model = MovementModel(dependencies: app.dependencies, timer: SetTimerController(sleep: nil))
        let observing = Task { await model.observe() }
        defer { observing.cancel() }
        await waitUntil("today's day") { model.day != nil }

        model.startTimer("wall_push_up")
        XCTAssertNil(model.shownTimer, "WEL-2: no strength timer on a RED day")
        model.startTimer("mindful_sitting")
        XCTAssertEqual(model.shownTimer?.exerciseId, "mindful_sitting")
        model.startTimer("not_in_the_catalog")
        XCTAssertEqual(model.shownTimer?.exerciseId, "mindful_sitting")
    }

    func testAnExploredStrengthExerciseStartsOnGreenAndClosesWhenTheDayTurnsRed() async {
        let app = FakeApp()
        app.onboard()
        app.store(safeCheckIn(.green))
        let model = MovementModel(dependencies: app.dependencies, timer: SetTimerController(sleep: nil))
        let observing = Task { await model.observe() }
        defer { observing.cancel() }
        await waitUntil("today's day") { model.day != nil }

        model.startTimer("wall_push_up")
        XCTAssertEqual(model.shownTimer?.exerciseId, "wall_push_up")

        app.store(safeCheckIn(.red))
        await waitUntil("the day turns red") { model.day?.status == .red }
        XCTAssertNil(model.shownTimer, "WEL-2: the strength timer does not outlive the GREEN day")
        XCTAssertNil(model.timer.snapshot, "it is closed, not just hidden")
    }

    // MARK: Avatar (S8)

    func testTheAvatarShowsAPickedPhotoAndQuitarFotoRemovesIt() throws {
        let app = FakeApp()
        defer { try? app.avatar.delete() }
        let model = MovementModel(dependencies: app.dependencies, timer: SetTimerController(sleep: nil))
        XCTAssertNil(model.avatar, "the illustrated figure shows by default")

        model.savePhoto(AvatarTestImage.data(width: 800, height: 600))
        XCTAssertNotNil(model.avatar)
        XCTAssertFalse(model.avatarFailed)
        XCTAssertNotNil(app.avatar.load())
        // A new model (the next launch) reads the same photo back.
        XCTAssertNotNil(MovementModel(dependencies: app.dependencies, timer: SetTimerController(sleep: nil)).avatar)

        model.removePhoto()
        XCTAssertNil(model.avatar)
        XCTAssertNil(app.avatar.load())
    }

    func testAnUnusablePhotoIsReportedAndKeepsThePreviousOne() {
        let app = FakeApp()
        defer { try? app.avatar.delete() }
        let model = MovementModel(dependencies: app.dependencies, timer: SetTimerController(sleep: nil))
        model.savePhoto(AvatarTestImage.data(width: 100, height: 100))
        let before = model.avatar

        model.savePhoto(Data([1, 2, 3]))

        XCTAssertTrue(model.avatarFailed)
        XCTAssertEqual(model.avatar, before)
        model.dismissPhotoFailure()
        XCTAssertFalse(model.avatarFailed)
    }
}
