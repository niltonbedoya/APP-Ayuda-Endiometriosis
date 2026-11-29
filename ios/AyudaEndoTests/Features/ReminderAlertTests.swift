@testable import AyudaEndo
import XCTest

/// S3: the personal reminder notifications on a fake notification centre, and "Hecho" with its same-day undo. The
/// fixed clock is Saturday 2026-11-28 (epoch day 20785) at 12:00.
@MainActor
final class ReminderAlertTests: XCTestCase {
    private let today = 20785
    private let checkIn = NotificationReminderScheduler.identifier

    private func everyDay(_ id: String, _ name: String, times: [Int], alert: AlertOffsetValue = .atTime) -> ReminderValue {
        ReminderValue(id: id, name: name, times: times, days: [1, 2, 3, 4, 5, 6, 7], alertOffset: alert)
    }

    private func store(_ app: FakeApp, _ reminders: ReminderValue...) {
        app.reminders.store.set(reminders)
    }

    // MARK: Pending set

    func testNeverMoreThan64PendingAndTheCheckInRequestIsKept() async {
        let app = FakeApp()
        app.reminderCenter.pending.set([checkIn])
        store(app, everyDay("a", "Agua", times: [480, 780, 1200]), everyDay("b", "Paseo", times: [540, 1020]))

        await app.dependencies.reminderAlerts.refill()

        XCTAssertEqual(app.reminderCenter.pending.current.count, 64)
        XCTAssertEqual(app.reminderCenter.reminderRequests.count, 63)
        XCTAssertTrue(app.reminderCenter.pending.current.contains(checkIn), "the daily check-in reminder is never removed")
    }

    func testASlotStaysFreeForTheCheckInReminderWhileItIsOff() async {
        let app = FakeApp()
        store(app, everyDay("a", "Agua", times: [480, 780, 1200, 1300]))

        await app.dependencies.reminderAlerts.refill()

        XCTAssertEqual(app.reminderCenter.pending.current.count, 63, "turning the check-in reminder on later never passes 64")
    }

    func testEachRequestIsTheNextAlertWithTheNameAndTheScheduledTime() async throws {
        let app = FakeApp()
        store(app, everyDay("a", "Agua con limón", times: [780], alert: .min15), everyDay("late", "Estirar", times: [20], alert: .min60))

        await app.dependencies.reminderAlerts.refill()

        let requests = app.reminderCenter.reminderRequests
        let first = try XCTUnwrap(requests.first { $0.identifier == "reminder.a:20785:780" })
        XCTAssertEqual(first.title, "Agua con limón")
        XCTAssertEqual(first.body, L10n.format(.reminders_notification_body, "13:00"))
        XCTAssertEqual(first.fireAt, DateComponents(year: 2026, month: 11, day: 28, hour: 12, minute: 45), "15 minutes before")
        XCTAssertEqual([first.reminderId, String(first.day), String(first.minute)], ["a", "20785", "780"])
        // 00:20 with a 60-minute alert: tomorrow's occurrence alerts tonight at 23:20.
        let late = try XCTUnwrap(requests.first { $0.identifier == "reminder.late:20786:20" })
        XCTAssertEqual(late.fireAt, DateComponents(year: 2026, month: 11, day: 28, hour: 23, minute: 20))
    }

    func testARefillDropsRequestsOfRemindersThatAreGone() async {
        let app = FakeApp()
        app.reminderCenter.pending.set([checkIn, "reminder.gone:20786:480"])
        store(app, everyDay("a", "Agua", times: [1300]))

        await app.dependencies.reminderAlerts.refill()

        XCTAssertFalse(app.reminderCenter.pending.current.contains("reminder.gone:20786:480"))
        XCTAssertTrue(app.reminderCenter.pending.current.contains("reminder.a:20785:1300"))
        XCTAssertTrue(app.reminderCenter.pending.current.contains(checkIn))
    }

    func testDeletingAReminderRemovesItsPendingAndDeliveredNotificationsOnly() async throws {
        let app = FakeApp()
        app.reminderCenter.pending.set([checkIn])
        app.reminderCenter.delivered.set(["reminder.a:20785:480", "reminder.b:20785:540", checkIn])
        store(app, everyDay("a", "Agua", times: [1300]), everyDay("b", "Paseo", times: [1310]))
        let alerts = app.dependencies.reminderAlerts
        await alerts.refill()

        try await app.reminders.delete(id: "a")
        await alerts.forget(reminderId: "a")

        XCTAssertFalse(app.reminderCenter.pending.current.contains { $0.hasPrefix("reminder.a:") })
        XCTAssertTrue(app.reminderCenter.pending.current.contains("reminder.b:20785:1310"), "the other reminder is refilled")
        XCTAssertTrue(app.reminderCenter.pending.current.contains(checkIn))
        XCTAssertEqual(app.reminderCenter.delivered.current, ["reminder.b:20785:540", checkIn])
    }

    func testAStorageThatCannotBeReadKeepsWhatIsPending() async {
        let app = FakeApp()
        app.reminderCenter.pending.set([checkIn, "reminder.a:20785:1300"])
        app.reminders.store.fail(with: InjectedStorageError())

        await app.dependencies.reminderAlerts.refill()

        XCTAssertEqual(app.reminderCenter.pending.current, [checkIn, "reminder.a:20785:1300"])
    }

    func testCancelAllRemovesEveryReminderNotificationAndKeepsTheCheckInReminder() async {
        let app = FakeApp()
        app.reminderCenter.pending.set([checkIn, "reminder.a:20785:1300", "reminder.b:20786:480"])
        app.reminderCenter.delivered.set(["reminder.a:20785:480", checkIn])

        await app.dependencies.reminderAlerts.cancelAll()

        XCTAssertEqual(app.reminderCenter.pending.current, [checkIn])
        XCTAssertEqual(app.reminderCenter.delivered.current, [checkIn])
    }

    // MARK: "Hecho"

    func testHechoWritesExactlyOneEntryAndStaysIdempotent() async throws {
        let app = FakeApp()
        app.clock = FixedClock(day: Fixtures.day, minuteOfDay: 12 * 60 + 5)
        store(app, everyDay("a", "Agua", times: [720]))
        app.reminderCenter.delivered.set(["reminder.a:20785:720"])
        let actions = app.dependencies.reminderActions

        let first = try await actions.markDone(reminderId: "a", day: today, minute: 720)
        try await app.reminders.save(everyDay("a", "Agua renombrada", times: [720]))
        let second = try await actions.markDone(reminderId: "a", day: today, minute: 720)

        XCTAssertTrue(first)
        XCTAssertFalse(second)
        XCTAssertEqual(app.reminderLog.store.current, [
            ReminderLogValue(reminderId: "a", name: "Agua", scheduledDay: today, scheduledMinute: 720, markedDay: today, markedMinute: 725, key: "a:20785:720"),
        ], "the first entry, with the name it had then")
        XCTAssertEqual(app.reminderCenter.delivered.current, [], "the marked notification leaves the notification centre")
    }

    func testTheNotificationActionWritesTheEntryThroughItsPayload() async throws {
        let app = FakeApp()
        store(app, everyDay("a", "Agua", times: [480]))
        let payload = try XCTUnwrap(ReminderNotificationPayload(
            identifier: "reminder.a:20785:480",
            userInfo: [ReminderNotifications.reminderIdKey: "a", ReminderNotifications.dayKey: 20785, ReminderNotifications.minuteKey: 480]
        ))

        try await app.dependencies.reminderActions.markDone(reminderId: payload.reminderId, day: payload.day, minute: payload.minute)

        XCTAssertEqual(app.reminderLog.store.current.map(\.key), ["a:20785:480"])
        XCTAssertNil(ReminderNotificationPayload(identifier: checkIn, userInfo: [:]), "the check-in reminder is not an occurrence")
        XCTAssertNil(ReminderNotificationPayload(identifier: "reminder.a:20785:480", userInfo: [:]))
    }

    func testHechoForADeletedReminderWritesNothing() async throws {
        let app = FakeApp()
        let written = try await app.dependencies.reminderActions.markDone(reminderId: "gone", day: today, minute: 480)
        XCTAssertFalse(written)
        XCTAssertEqual(app.reminderLog.store.current, [])
    }

    func testUndoWorksOnTheScheduledDayOnly() async throws {
        let app = FakeApp()
        store(app, everyDay("a", "Agua", times: [480]))
        try await app.dependencies.reminderActions.markDone(reminderId: "a", day: today, minute: 480)
        try await app.dependencies.reminderActions.markDone(reminderId: "a", day: today - 1, minute: 480)
        let entries = app.reminderLog.store.current

        let yesterday = try await app.dependencies.reminderActions.undo(try XCTUnwrap(entries.first { $0.scheduledDay == today - 1 }))
        let sameDay = try await app.dependencies.reminderActions.undo(try XCTUnwrap(entries.first { $0.scheduledDay == today }))

        XCTAssertFalse(yesterday)
        XCTAssertTrue(sameDay)
        XCTAssertEqual(app.reminderLog.store.current.map(\.scheduledDay), [today - 1])
    }

    // MARK: Opening "Recordatorios"

    func testATapOnAReminderNotificationAsksToOpenTheRemindersScreen() throws {
        let directory = try TemporaryDirectory()
        defer { directory.remove() }
        let location = directory.location
        let app = AppModel(
            makeContainer: {
                DataContainer(location: location, keychain: InMemoryKeychain(), edgeBaseURL: nil, reminderSettings: FakeReminderSettings())
            },
            reminderScheduler: FakeReminderScheduler(),
            reminderPermission: FakeReminderPermission(),
            reminderCenter: FakeReminderCenter(),
            exportFiles: ExportFiles(directory: directory.url.appendingPathComponent("exports", isDirectory: true)),
            clock: FixedClock(),
            versionName: "test"
        )
        XCTAssertFalse(app.remindersRequested)
        app.openReminders()
        XCTAssertTrue(app.remindersRequested)
        app.remindersOpened()
        XCTAssertFalse(app.remindersRequested)
    }
}
