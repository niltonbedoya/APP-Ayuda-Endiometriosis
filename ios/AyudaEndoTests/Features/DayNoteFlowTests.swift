@testable import AyudaEndo
import XCTest

/// S4 (Android `DayNoteViewModelTest`, `CycleRingGeometryTest`, `DayNotesFlowTest`): the sheet reads, writes, edits and
/// deletes the note of one date with the shared trim and 500 limit; a ring tap maps to the day the ring draws there;
/// a selected Calendario day shows its note.
@MainActor
final class DayNoteFlowTests: XCTestCase {
    private let today = Fixtures.day

    // MARK: Shared rule bridge

    func testTheSharedRuleTrimsDeletesAnEmptyNoteAndLimitsTo500CodePoints() {
        XCTAssertEqual(SharedRules.dayNoteMaxLength, 500)
        XCTAssertEqual(SharedRules.decideDayNote("  Dormí mejor \n"), DayNoteDecisionValue(action: .save, text: "Dormí mejor"))
        for blank in ["", "   ", "\n\t "] {
            XCTAssertEqual(SharedRules.decideDayNote(blank), DayNoteDecisionValue(action: .delete, text: ""))
        }
        XCTAssertEqual(SharedRules.decideDayNote(String(repeating: "a", count: 500)).action, .save)
        XCTAssertEqual(SharedRules.decideDayNote(String(repeating: "a", count: 501)).action, .tooLong)
        XCTAssertEqual(SharedRules.decideDayNote("  " + String(repeating: "a", count: 500) + "  ").action, .save, "the limit counts the trimmed text")
    }

    func testAnEmojiCountsOnceOnBothApps() {
        XCTAssertEqual(SharedRules.dayNoteLength("😀"), 1)
        XCTAssertEqual(SharedRules.decideDayNote(String(repeating: "😀", count: 500)).action, .save)
        XCTAssertEqual(SharedRules.decideDayNote(String(repeating: "😀", count: 501)).action, .tooLong)
    }

    // MARK: Sheet

    func testTheSheetIsClosedUntilADayIsOpened() {
        let model = DayNoteModel(notes: FakeApp().dayNotes)
        XCTAssertNil(model.date)
        XCTAssertFalse(model.isOpen)
    }

    func testOpeningADayWithoutANoteShowsAnEmptyDraftAndNothingToDelete() async {
        let model = DayNoteModel(notes: FakeApp().dayNotes)

        await model.open(today)

        XCTAssertEqual(model.date, today)
        XCTAssertEqual(model.draft, "")
        XCTAssertFalse(model.hasSaved)
        XCTAssertFalse(model.loading)
    }

    func testOpeningADayWithANoteShowsItForEditing() async {
        let app = FakeApp()
        app.dayNotes.store.set([today: "Dormí bien"])
        let model = DayNoteModel(notes: app.dayNotes)

        await model.open(today)

        XCTAssertEqual(model.draft, "Dormí bien")
        XCTAssertTrue(model.hasSaved)
    }

    func testSavingStoresTheTrimmedTextForThatDateOnlyAndClosesTheSheet() async {
        let app = FakeApp()
        let model = DayNoteModel(notes: app.dayNotes)
        let later = today.adding(days: 2)
        await model.open(later)
        model.setDraft("  Paseo corto \n")

        await model.save()

        XCTAssertEqual(app.dayNotes.store.current, [later: "Paseo corto"])
        XCTAssertNil(model.date)
    }

    func testSavingAnEditedNoteReplacesTheOldOne() async {
        let app = FakeApp()
        app.dayNotes.store.set([today: "antes"])
        let model = DayNoteModel(notes: app.dayNotes)
        await model.open(today)
        model.setDraft("después")

        await model.save()

        XCTAssertEqual(app.dayNotes.store.current, [today: "después"])
    }

    func testSavingAnEmptyNoteDeletesTheDaysNote() async {
        let app = FakeApp()
        app.dayNotes.store.set([today: "antes"])
        let model = DayNoteModel(notes: app.dayNotes)
        await model.open(today)
        model.setDraft("   ")

        await model.save()

        XCTAssertEqual(app.dayNotes.store.current, [:])
        XCTAssertNil(model.date)
    }

    func testDeleteRemovesTheNoteAndClosesTheSheet() async {
        let app = FakeApp()
        app.dayNotes.store.set([today: "antes"])
        let model = DayNoteModel(notes: app.dayNotes)
        await model.open(today)

        await model.delete()

        XCTAssertEqual(app.dayNotes.store.current, [:])
        XCTAssertNil(model.date)
    }

    func testANoteOverFiveHundredCharactersIsNotSavedAndTheSheetStaysOpen() async {
        let app = FakeApp()
        let model = DayNoteModel(notes: app.dayNotes)
        await model.open(today)
        model.setDraft(String(repeating: "a", count: 501))

        XCTAssertTrue(model.tooLong)
        XCTAssertEqual(model.length, 501)
        await model.save()

        XCTAssertEqual(app.dayNotes.store.current, [:])
        XCTAssertEqual(model.date, today)
    }

    func testExactlyFiveHundredCharactersAreSaved() async {
        let app = FakeApp()
        let model = DayNoteModel(notes: app.dayNotes)
        await model.open(today)
        model.setDraft(String(repeating: "a", count: 500))

        XCTAssertFalse(model.tooLong)
        await model.save()

        XCTAssertEqual(app.dayNotes.store.current[today], String(repeating: "a", count: 500))
    }

    func testAFailedSaveKeepsTheSheetAndTheDraftAndReportsIt() async {
        let app = FakeApp()
        let model = DayNoteModel(notes: app.dayNotes)
        await model.open(today)
        model.setDraft("hola")
        app.dayNotes.store.fail(with: InjectedStorageError())

        await model.save()

        XCTAssertEqual(model.date, today)
        XCTAssertEqual(model.draft, "hola")
        XCTAssertTrue(model.failed)
        model.setDraft("hola de nuevo")
        XCTAssertFalse(model.failed)
    }

    func testCloseDiscardsTheDraftWithoutSaving() async {
        let app = FakeApp()
        let model = DayNoteModel(notes: app.dayNotes)
        await model.open(today)
        model.setDraft("no guardar")

        model.close()

        XCTAssertNil(model.date)
        XCTAssertEqual(app.dayNotes.store.current, [:])
    }

    // MARK: Ring tap

    func testRingSegmentsMapToTheDatesOfTheCycle() {
        // Day 23 of the cycle is today, 2026-11-28: segment 0 is 2026-11-06, segment 22 is today, segment 27 is 2026-12-03.
        XCTAssertEqual(HomeModel.ringDate(today: today, dayOfCycle: 23, index: 0), LocalDate(year: 2026, month: 11, day: 6))
        XCTAssertEqual(HomeModel.ringDate(today: today, dayOfCycle: 23, index: 22), today)
        XCTAssertEqual(HomeModel.ringDate(today: today, dayOfCycle: 23, index: 27), LocalDate(year: 2026, month: 12, day: 3))
    }

    func testTheCenterOfEverySegmentMapsBackToItsDayForRingsOfEveryLength() {
        let size = CGSize(width: 300, height: 300)
        for count in [21, 28, 35, 45] {
            for index in 0..<count {
                let point = CycleRingView.center(ofDay: index, size: size, count: count)
                XCTAssertEqual(CycleRingView.dayIndex(at: point, size: size, count: count), index, "ring of \(count), day index \(index)")
            }
        }
    }

    func testTheFirstDayStartsAtTheTopAndDaysGoClockwise() {
        let size = CGSize(width: 300, height: 300)
        let top = CycleRingView.center(ofDay: 0, size: size, count: 28)
        XCTAssertEqual(CycleRingView.dayIndex(at: CGPoint(x: 152, y: top.y), size: size, count: 28), 0)
        XCTAssertEqual(CycleRingView.dayIndex(at: CGPoint(x: 148, y: top.y), size: size, count: 28), 27)
        XCTAssertEqual(CycleRingView.dayIndex(at: CGPoint(x: 276, y: 152), size: size, count: 28), 7, "a quarter of the way round is at 3 o'clock")
    }

    func testATapInTheMiddleOrOutsideTheRingHitsNoDay() {
        let size = CGSize(width: 300, height: 300)
        XCTAssertNil(CycleRingView.dayIndex(at: CGPoint(x: 150, y: 150), size: size, count: 28))
        XCTAssertNil(CycleRingView.dayIndex(at: CGPoint(x: 1, y: 1), size: size, count: 28))
        XCTAssertNil(CycleRingView.dayIndex(at: CGPoint(x: 150, y: 0), size: size, count: 28))
        XCTAssertNil(CycleRingView.dayIndex(at: CGPoint(x: 150, y: 30), size: size, count: 0), "a ring without days hits nothing")
    }

    // MARK: Calendario

    func testASelectedCalendarDayShowsItsNoteAndFollowsEdits() async throws {
        let app = FakeApp()
        let day = today.adding(days: -3)
        app.dayNotes.store.set([day: "Fui a nadar"])
        let model = CalendarModel(checkIns: app.checkIns, dayNotes: app.dayNotes, clock: app.clock)
        model.select(day)
        XCTAssertNil(model.selectedNote, "the note arrives from the observation")

        let observing = Task { await model.observeSelectedNote() }
        try await waitUntil { model.selectedNote == "Fui a nadar" }

        app.dayNotes.store.set([day: "Fui a nadar con calma"])
        try await waitUntil { model.selectedNote == "Fui a nadar con calma" }
        app.dayNotes.store.set([:])
        try await waitUntil { model.selectedNote == nil }
        observing.cancel()
    }

    func testSelectingAnotherDayClearsTheShownNote() async throws {
        let app = FakeApp()
        app.dayNotes.store.set([today: "hoy"])
        let model = CalendarModel(checkIns: app.checkIns, dayNotes: app.dayNotes, clock: app.clock)
        model.select(today)
        let observing = Task { await model.observeSelectedNote() }
        try await waitUntil { model.selectedNote == "hoy" }
        observing.cancel()

        model.select(today.adding(days: -1))

        XCTAssertNil(model.selectedNote)
    }

    private func waitUntil(_ condition: @MainActor () -> Bool) async throws {
        for _ in 0..<200 {
            if condition() { return }
            try await Task.sleep(nanoseconds: 10_000_000)
        }
        XCTFail("the condition never became true")
    }
}
