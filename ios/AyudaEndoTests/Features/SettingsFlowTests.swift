@testable import AyudaEndo
import XCTest

@MainActor
final class SettingsFlowTests: XCTestCase {
    /// Turning the reminder off while the permission prompt of an "on" is still open: the last toggle wins.
    func testAnOffMadeWhileThePermissionPromptIsOpenWins() async {
        let app = FakeApp()
        let permission = GatedReminderPermission()
        app.reminderPermission = permission
        let settings = SettingsModel(dependencies: app.dependencies) {}

        let turningOn = settings.queueReminder(true)
        await waitUntil("prompt open") { permission.asked.current == 1 }
        let turningOff = settings.queueReminder(false)
        permission.answer(true)
        await turningOn.value
        await turningOff.value

        XCTAssertFalse(settings.reminderEnabled)
        XCTAssertFalse(app.reminderSettings.enabled.current)
        XCTAssertFalse(app.scheduler.scheduled.current)
    }

    func testARefusedPermissionKeepsTheReminderOff() async {
        let app = FakeApp()
        app.reminderPermission = FakeReminderPermission(granted: false)
        let settings = SettingsModel(dependencies: app.dependencies) {}

        await settings.setReminder(true)

        XCTAssertTrue(settings.permissionDenied)
        XCTAssertFalse(app.reminderSettings.enabled.current)
        XCTAssertFalse(app.scheduler.scheduled.current)
    }
}
