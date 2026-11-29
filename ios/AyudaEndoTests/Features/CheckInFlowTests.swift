@testable import AyudaEndo
import XCTest

/// The check-in (Android `CheckInViewModelTest`): the answers are only saved with their traffic light. Nothing is
/// evaluated (WEL-1): a hard day is just a RED day and closes the screen like any other save.
@MainActor
final class CheckInFlowTests: XCTestCase {
    private func answer(_ model: CheckInModel, pain: Int = 3) {
        model.setPain(pain)
        model.setEnergy(3)
        model.setBloating(1)
        model.setBleeding(.light)
    }

    func testAHardDayWithAWorryingNoteIsJustSavedAsARedDay() async {
        let app = FakeApp()
        let model = CheckInModel(checkIns: app.checkIns, clock: app.clock)
        let saved = ValueStore<Int>(0)
        model.onSaved = { saved.set(saved.current + 1) }

        answer(model, pain: 10)
        model.setNote("me he desmayado y tengo fiebre")
        XCTAssertTrue(model.isComplete)
        await model.save()

        XCTAssertEqual(saved.current, 1, "an ordinary save that closes the screen")
        let stored = app.checkIns.records.current[Fixtures.day]
        XCTAssertEqual(stored?.trafficLight, .red)
        XCTAssertEqual(stored?.checkIn.discomfort, 10)
        XCTAssertEqual(stored?.note, "me he desmayado y tengo fiebre")
        XCTAssertFalse(model.saveFailed)
    }

    func testAStorageFailureShowsTheSaveErrorAndKeepsTheScreen() async {
        let app = FakeApp()
        app.checkIns.records.fail(with: InjectedStorageError())
        let model = CheckInModel(checkIns: app.checkIns, clock: app.clock)
        let saved = ValueStore<Int>(0)
        model.onSaved = { saved.set(saved.current + 1) }

        answer(model)
        await model.save()

        XCTAssertTrue(model.saveFailed)
        XCTAssertEqual(saved.current, 0)
        XCTAssertEqual(model.form.discomfort, 3, "the answers stay for a retry")
    }

    func testAnOrdinaryCheckInIsSavedAndClosesTheScreen() async {
        let app = FakeApp()
        let model = CheckInModel(checkIns: app.checkIns, clock: app.clock)
        let saved = ValueStore<Int>(0)
        model.onSaved = { saved.set(saved.current + 1) }

        answer(model)
        await model.save()

        XCTAssertEqual(saved.current, 1)
        XCTAssertEqual(app.checkIns.saves.current, 1)
        XCTAssertEqual(app.checkIns.records.current[Fixtures.day]?.trafficLight, .yellow)
    }

    func testAnIncompleteFormSavesNothing() async {
        let app = FakeApp()
        let model = CheckInModel(checkIns: app.checkIns, clock: app.clock)
        model.setPain(3)
        XCTAssertFalse(model.isComplete)
        await model.save()
        XCTAssertEqual(app.checkIns.saves.current, 0)
    }
}
