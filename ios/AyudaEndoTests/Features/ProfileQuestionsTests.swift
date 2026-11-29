@testable import AyudaEndo
import XCTest

/// M3 (Android `ProfileQuestionsTest`, WEL-4 with SAF-5 removed): onboarding and "Editar perfil" share one form, and
/// it asks only about the cycle. No field holds pregnancy, breastfeeding or medication data, and no copy the screens
/// can show (every string comes from `L10nKey`) asks about them.
@MainActor
final class ProfileQuestionsTests: XCTestCase {
    private static let cycleFields = ["lastPeriodStart", "cycleLength", "periodLength"]
    private static let retiredWords = [
        "situaciones es tu caso",
        "embaraz",
        "lactancia",
        "dando el pecho",
        "anticoagul",
        "medicación",
        "medicamento",
        "fármaco",
    ]

    func testTheFormAndTheStoredProfileHoldOnlyCycleData() {
        XCTAssertEqual(Mirror(reflecting: ProfileInput()).children.compactMap(\.label), Self.cycleFields)
        let profile = UserProfile(lastPeriodStart: Fixtures.day, cycleLength: 30, periodLength: 4)
        XCTAssertEqual(Mirror(reflecting: profile).children.compactMap(\.label), Self.cycleFields)
        XCTAssertEqual(ProfileInput(profile), ProfileInput(lastPeriodStart: Fixtures.day, cycleLength: 30, periodLength: 4))
    }

    func testOnboardingAndTheEditorSaveOnlyTheCycle() async {
        let app = FakeApp()
        let onboarding = ProfileModel(profiles: app.profiles, clock: app.clock)
        await onboarding.load()
        XCTAssertEqual(onboarding.input, ProfileInput(), "onboarding starts empty")
        onboarding.setLastPeriodStart(app.clock.today().adding(days: -3))
        onboarding.setCycleLength(30)
        await onboarding.save()
        let stored = UserProfile(lastPeriodStart: app.clock.today().adding(days: -3), cycleLength: 30, periodLength: UserProfile.defaultPeriodLength)
        XCTAssertEqual(app.profiles.store.current, stored)

        let editor = ProfileModel(profiles: app.profiles, clock: app.clock)
        await editor.load()
        XCTAssertEqual(editor.input, ProfileInput(stored), "the editor shows the same cycle-only form")
    }

    func testNoCopyAsksAboutPregnancyBreastfeedingOrMedication() {
        let plurals = Set(AndroidStringKeys.plurals)
        XCTAssertEqual(L10nKey.allCases.filter { $0.rawValue.hasPrefix("profile_risk") }, [])
        for key in L10nKey.allCases where !plurals.contains(key.rawValue) {
            let text = L10n.string(key).lowercased()
            for word in Self.retiredWords {
                XCTAssertFalse(text.contains(word), "\(key.rawValue) mentions \(word)")
            }
        }
    }
}
