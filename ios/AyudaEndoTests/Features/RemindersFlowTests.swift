@testable import AyudaEndo
import XCTest

/// "Recordatorios" (S2, S3, S5) on fakes, mirroring Android's reminder view-model tests: the editor's validation, the
/// "Hoy" list with "Hecho" and its undo, saving and deleting with their notifications. The fixed clock is Saturday
/// 2026-11-28 (epoch day 20785, ISO weekday 6) at 12:00.
@MainActor
final class RemindersFlowTests: XCTestCase {
    private let today = 20785

    private func observing(_ model: RemindersModel) -> Task<Void, Never> {
        Task { await model.observe() }
    }

    // MARK: Editor

    func testABlankNameAndNoDaysAreReportedTogetherAndNothingIsSaved() async throws {
        let app = FakeApp()
        let model = RemindersModel(dependencies: app.dependencies)
        let editor = model.newReminder()
        editor.setName("   ")
        for day in 1...7 { editor.toggleDay(day) }

        let saved = await model.save(editor)

        XCTAssertFalse(saved)
        XCTAssertEqual(editor.errors, [.nameRequired, .noDays], "every error at once, in the shared order")
        let stored = try await app.reminders.all()
        XCTAssertEqual(stored, [])
        XCTAssertFalse(L10n.string(.reminders_error_name_required).isEmpty)
    }

    func testTheNameStopsAt60CodePointsAndAnEmojiCountsOnce() {
        let editor = RemindersModel(dependencies: FakeApp().dependencies).newReminder()
        let sixtyEmoji = String(repeating: "🌿", count: 60)

        editor.setName(sixtyEmoji)
        XCTAssertEqual(editor.name, sixtyEmoji)
        XCTAssertEqual(editor.nameLength, 60)
        editor.setName(sixtyEmoji + "a")
        XCTAssertEqual(editor.name, sixtyEmoji, "an edit past the limit is not applied")
        XCTAssertEqual(L10n.format(.reminders_name_counter, editor.nameLength, editor.nameMaxLength), "60 de 60 caracteres")
    }

    func testASavedReminderIsTrimmedSortedAndDeduplicated() async throws {
        let app = FakeApp()
        let model = RemindersModel(dependencies: app.dependencies)
        let editor = model.newReminder()
        editor.setName("  Agua con limón ")
        editor.setTime(at: 0, minute: 1260)
        editor.addTime()
        editor.setTime(at: 1, minute: 480)
        editor.addTime()
        editor.setTime(at: 2, minute: 480)
        for day in [2, 4, 5, 6] { editor.toggleDay(day) }
        editor.alertOffset = .min10

        let saved = await model.save(editor)

        XCTAssertTrue(saved)
        let stored = try await app.reminders.all()
        XCTAssertEqual(stored, [
            ReminderValue(id: editor.id, name: "Agua con limón", times: [480, 1260], days: [1, 3, 7], alertOffset: .min10),
        ])
    }

    func testTheLastTimeCannotBeRemoved() {
        let editor = RemindersModel(dependencies: FakeApp().dependencies).newReminder()
        XCTAssertEqual(editor.times, [ReminderEditorModel.defaultTime])
        XCTAssertFalse(editor.canRemoveTime)
        editor.removeTime(at: 0)
        XCTAssertEqual(editor.times, [540])
        editor.addTime()
        XCTAssertEqual(editor.times, [540, 600], "one hour after the last time")
        editor.removeTime(at: 0)
        XCTAssertEqual(editor.times, [600])
    }

    // MARK: Saving and deleting

    func testSavingSchedulesTheAlertsAndARefusedPermissionKeepsTheReminder() async throws {
        let app = FakeApp()
        app.reminderPermission = FakeReminderPermission(granted: false)
        let model = RemindersModel(dependencies: app.dependencies)
        let editor = model.newReminder()
        editor.setName("Paseo")
        editor.setTime(at: 0, minute: 1300)

        let saved = await model.save(editor)

        XCTAssertTrue(saved)
        XCTAssertTrue(model.notificationsDenied)
        let names = try await app.reminders.all().map(\.name)
        XCTAssertEqual(names, ["Paseo"])
        XCTAssertTrue(app.reminderCenter.pending.current.contains("reminder.\(editor.id):20785:1300"))
    }

    func testDeletingCancelsItsAlertsAndKeepsItsLog() async throws {
        let app = FakeApp()
        let model = RemindersModel(dependencies: app.dependencies)
        let editor = model.newReminder()
        editor.setName("Agua")
        editor.setTime(at: 0, minute: 1300)
        _ = await model.save(editor)
        try await app.dependencies.reminderActions.markDone(reminderId: editor.id, day: today, minute: 1300)

        let stored = try await app.reminders.get(id: editor.id)
        let deleted = await model.delete(model.edit(try XCTUnwrap(stored)))

        XCTAssertTrue(deleted)
        let remaining = try await app.reminders.all()
        XCTAssertEqual(remaining, [])
        XCTAssertFalse(app.reminderCenter.pending.current.contains { $0.hasPrefix("reminder.\(editor.id):") })
        XCTAssertEqual(app.reminderLog.store.current.map(\.name), ["Agua"], "past entries stay")
    }

    // MARK: "Hoy"

    func testTodayListsTheOccurrencesInTimeOrderAndHechoMarksOne() async throws {
        let app = FakeApp()
        app.reminders.store.set([
            ReminderValue(id: "b", name: "Paseo", times: [1200], days: [6], alertOffset: .atTime),
            ReminderValue(id: "a", name: "Agua", times: [1260, 480], days: [6, 7], alertOffset: .min5),
            ReminderValue(id: "c", name: "Solo lunes", times: [600], days: [1], alertOffset: .atTime),
        ])
        let model = RemindersModel(dependencies: app.dependencies)
        let run = observing(model)
        defer { run.cancel() }
        await waitUntil("today's list") { model.todayItems.count == 3 }

        XCTAssertEqual(model.todayItems.map(\.id), ["a:20785:480", "b:20785:1200", "a:20785:1260"])
        XCTAssertEqual(model.reminders.map(\.id), ["b", "a", "c"], "the list keeps its order")
        XCTAssertFalse(model.todayItems[0].done)

        await model.markDone(model.todayItems[0])
        await waitUntil("marked") { model.todayItems.first?.done == true }

        XCTAssertEqual(model.todayItems[0].entry?.markedMinute, 720)
        XCTAssertTrue(model.canUndo(model.todayItems[0]))
        XCTAssertEqual(L10n.format(.reminders_done_at, SharedRules.reminderTimeLabel(720)), "Hecho a las 12:00")

        await model.undo(model.todayItems[0])
        await waitUntil("undone") { model.todayItems.first?.done == false }
        XCTAssertEqual(app.reminderLog.store.current, [])
    }

    func testAStorageFailureShowsTheCalmMessage() async {
        let app = FakeApp()
        app.reminders.store.fail(with: InjectedStorageError())
        let model = RemindersModel(dependencies: app.dependencies)
        await model.observe()
        XCTAssertTrue(model.failed)
        XCTAssertFalse(L10n.string(.reminders_load_failed).isEmpty)
    }

    // MARK: Labels

    func testTheListSummarySaysTimesDaysAndAlertInWords() {
        let everyDay = ReminderValue(id: "a", name: "Agua", times: [480, 1260], days: Array(1...7), alertOffset: .min60)
        XCTAssertEqual(ReminderLabels.summary(everyDay), ["Horas: 08:00, 21:00", "Días: todos los días", "Aviso: 1 h antes"])
        let some = ReminderValue(id: "b", name: "Paseo", times: [600], days: [1, 3], alertOffset: .atTime)
        XCTAssertEqual(ReminderLabels.summary(some), ["Horas: 10:00", "Días: lunes, miércoles", "Aviso: A la hora"])
        XCTAssertEqual((1...7).map(ReminderLabels.shortDay).joined(separator: " "), "L M X J V S D")
        XCTAssertEqual(AlertOffsetValue.allCases.map(ReminderLabels.alert), [
            "A la hora", "5 min antes", "10 min antes", "15 min antes", "30 min antes", "1 h antes",
        ])
    }

    // MARK: Opening from a notification

    func testATapOnANotificationOpensRemindersOnTopOfSettings() {
        let router = AppRouter()
        router.tab = .movement
        router.homePath = [.checkIn]
        router.openRemindersFromNotification()
        XCTAssertEqual(router.tab, .home)
        XCTAssertEqual(router.homePath, [.settings, .reminders], "back walks Recordatorios, Ajustes, Hoy")
    }
}
