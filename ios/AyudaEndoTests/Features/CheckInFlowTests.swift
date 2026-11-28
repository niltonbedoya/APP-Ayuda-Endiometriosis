@testable import AyudaEndo
import XCTest

/// SAF-1/SAF-2 on the check-in (Android `CheckInViewModelTest`): the on-device triage runs first, the emergency
/// route goes out before anything is stored, and an emergency never counts as an ordinary save.
@MainActor
final class CheckInFlowTests: XCTestCase {
    private func answer(_ model: CheckInModel, fever: Bool) {
        model.setPain(3)
        model.setEnergy(3)
        model.setBloating(1)
        model.setBleeding(.light)
        if fever { model.toggleSymptom(.fever) }
    }

    func testRedFlagRoutesToEmergencyBeforeSavingAndNeverAsAnOrdinarySave() async {
        let app = FakeApp()
        let model = CheckInModel(checkIns: app.checkIns, profiles: app.profiles, clock: app.clock)
        let emergencies = ValueStore<[[EmergencyReasonValue]]>([])
        let savesWhenRouted = ValueStore<Int?>(nil)
        let ordinarySaves = ValueStore<Int>(0)
        model.onEmergency = { reasons in
            savesWhenRouted.set(app.checkIns.saves.current)
            emergencies.set(emergencies.current + [reasons])
        }
        model.onSaved = { ordinarySaves.set(ordinarySaves.current + 1) }

        answer(model, fever: true)
        XCTAssertTrue(model.isComplete)
        await model.save()

        XCTAssertEqual(emergencies.current, [[.fever]])
        XCTAssertEqual(savesWhenRouted.current, 0, "the emergency route goes out before anything is stored")
        XCTAssertEqual(ordinarySaves.current, 0, "an emergency is never an ordinary save")
        let stored = app.checkIns.records.current[Fixtures.day]
        XCTAssertEqual(stored?.safetyStatus, .emergencyRedirect)
        XCTAssertEqual(stored?.trafficLight, .red)
        XCTAssertEqual(stored?.emergencyReasons, [.fever])
        XCTAssertFalse(model.saveFailed)
    }

    func testAStorageFailureNeverHidesTheEmergency() async {
        let app = FakeApp()
        app.checkIns.records.fail(with: InjectedStorageError())
        let model = CheckInModel(checkIns: app.checkIns, profiles: app.profiles, clock: app.clock)
        let routed = ValueStore<Bool>(false)
        model.onEmergency = { _ in routed.set(true) }

        answer(model, fever: true)
        await model.save()

        XCTAssertTrue(routed.current)
        XCTAssertFalse(model.saveFailed, "the emergency screen is shown instead of a save error")
    }

    func testAnOrdinaryCheckInIsSavedAndClosesTheScreen() async {
        let app = FakeApp()
        let model = CheckInModel(checkIns: app.checkIns, profiles: app.profiles, clock: app.clock)
        let routed = ValueStore<Bool>(false)
        let saved = ValueStore<Int>(0)
        model.onEmergency = { _ in routed.set(true) }
        model.onSaved = { saved.set(saved.current + 1) }

        answer(model, fever: false)
        await model.save()

        XCTAssertFalse(routed.current)
        XCTAssertEqual(saved.current, 1)
        XCTAssertEqual(app.checkIns.records.current[Fixtures.day]?.safetyStatus, .safe)
    }

    func testAnIncompleteFormSavesNothing() async {
        let app = FakeApp()
        let model = CheckInModel(checkIns: app.checkIns, profiles: app.profiles, clock: app.clock)
        model.setPain(3)
        XCTAssertFalse(model.isComplete)
        await model.save()
        XCTAssertEqual(app.checkIns.saves.current, 0)
    }
}
