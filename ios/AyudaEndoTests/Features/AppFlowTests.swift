@testable import AyudaEndo
import SwiftUI
import XCTest

/// The gate in front of the app (P8-S1, Android `AppGateViewModelTest`) and the rebuild after an erase.
@MainActor
final class AppFlowTests: XCTestCase {
    func testGateOrderIsConsentThenProfileThenReady() async {
        let app = FakeApp()
        let gate = AppGateModel(consents: app.consents, profiles: app.profiles)
        let run = Task { await gate.run() }
        defer { run.cancel() }

        await waitUntil("consent gate") { gate.gate == .consentRequired }

        // A profile without the current consent still shows the consent first.
        app.profiles.store.set(UserProfile(lastPeriodStart: app.clock.today(), cycleLength: 28, periodLength: 5))
        await Task.yield()
        XCTAssertEqual(gate.gate, .consentRequired)
        app.profiles.store.set(nil)

        app.consents.store.set(ConsentRecord(version: SharedRules.consentVersion, acceptedAt: app.clock.now()))
        await waitUntil("profile gate") { gate.gate == .profileRequired }

        app.profiles.store.set(UserProfile(lastPeriodStart: app.clock.today(), cycleLength: 28, periodLength: 5))
        await waitUntil("ready") { gate.gate == .ready }

        // An older consent version is not enough (consent v4): from READY, the gate goes back to the consent.
        app.consents.store.set(ConsentRecord(version: SharedRules.consentVersion - 1, acceptedAt: app.clock.now()))
        await waitUntil("older consent asks again") { gate.gate == .consentRequired }
    }

    func testStorageFailuresBecomeRecoveryGatesAndRetryOpensAgain() async {
        let app = FakeApp()
        app.consents.store.fail(with: StorageUnavailableError.locked)
        let gate = AppGateModel(consents: app.consents, profiles: app.profiles)
        await gate.run()
        XCTAssertEqual(gate.gate, .storageLocked)

        app.consents.store.fail(with: nil)
        gate.retry()
        XCTAssertNil(gate.gate)
        XCTAssertEqual(gate.attempt, 1)
        let run = Task { await gate.run() }
        defer { run.cancel() }
        await waitUntil("consent after retry") { gate.gate == .consentRequired }
    }

    func testStorageErrorMappingMatchesAndroidRecovery() {
        XCTAssertEqual(AppGateModel.gate(for: StorageUnavailableError.locked), .storageLocked)
        XCTAssertEqual(AppGateModel.gate(for: StorageUnavailableError.temporarilyUnavailable), .storageUnavailable)
        XCTAssertEqual(AppGateModel.gate(for: DatabaseSchema.InvalidSchemaVersionError(version: -1)), .storageLocked)
        XCTAssertEqual(AppGateModel.gate(for: DatabaseSchema.NewerSchemaError(version: DatabaseSchema.currentVersion + 1)), .storageUnavailable)
        XCTAssertEqual(AppGateModel.gate(for: InjectedStorageError()), .storageUnavailable)
    }

    func testConsentAcceptStoresTheCurrentVersion() async {
        let app = FakeApp()
        let consent = ConsentModel(consents: app.consents, clock: app.clock, legalBaseURL: nil)
        ConsentDocumentValue.allCases.forEach { consent.setChecked($0, true) }
        await consent.accept()
        XCTAssertEqual(app.consents.store.current?.version, SharedRules.consentVersion)
        XCTAssertFalse(consent.failed)
    }

    /// M6: a user who accepted v4 is routed to the consent v5 screen, even with a profile, and sees the update notice.
    func testAStoredVersion4ConsentRoutesToTheVersion5Screen() async {
        let app = FakeApp()
        app.consents.store.set(ConsentRecord(version: 4, acceptedAt: app.clock.now()))
        app.profiles.store.set(UserProfile(lastPeriodStart: app.clock.today(), cycleLength: 28, periodLength: 5))
        XCTAssertEqual(SharedRules.consentVersion, 5)
        let gate = AppGateModel(consents: app.consents, profiles: app.profiles)
        let run = Task { await gate.run() }
        defer { run.cancel() }
        await waitUntil("consent v5 gate") { gate.gate == .consentRequired }

        let consent = ConsentModel(consents: app.consents, clock: app.clock, legalBaseURL: nil)
        let observing = Task { await consent.observe() }
        defer { observing.cancel() }
        await waitUntil("stored v4 read") { consent.record != nil }
        XCTAssertTrue(consent.showsUpdatedNotice)
        XCTAssertEqual(consent.currentVersion, 5)

        app.consents.store.set(ConsentRecord(version: 5, acceptedAt: app.clock.now()))
        await waitUntil("ready after v5") { gate.gate == .ready }
    }

    /// v5: the wellness disclaimer, the terms and the privacy policy are each checked before accepting.
    func testAcceptingIsIgnoredUntilAllThreeDocumentsAreChecked() async {
        let app = FakeApp()
        let consent = ConsentModel(consents: app.consents, clock: app.clock, legalBaseURL: nil)
        XCTAssertEqual(ConsentDocumentValue.allCases.map(\.rawValue), ["WELLNESS_DISCLAIMER", "TERMS_OF_USE", "PRIVACY_POLICY"])
        XCTAssertFalse(consent.canAccept)

        for document in ConsentDocumentValue.allCases {
            await consent.accept()
            XCTAssertNil(app.consents.store.current, "nothing is stored before every box is checked")
            consent.setChecked(document, true)
        }
        XCTAssertTrue(consent.canAccept)
        consent.setChecked(.termsOfUse, false)
        XCTAssertFalse(consent.canAccept)
        await consent.accept()
        XCTAssertNil(app.consents.store.current)

        consent.setChecked(.termsOfUse, true)
        await consent.accept()
        XCTAssertEqual(app.consents.store.current?.version, 5)
    }

    /// Each document links to its public page, built from the same base URL config as the gateway; no base, no link.
    func testEachDocumentLinksToItsPublicPageOnTheEdgeHost() {
        let app = FakeApp()
        let consent = ConsentModel(consents: app.consents, clock: app.clock, legalBaseURL: "https://marea.services-nba.com")
        XCTAssertEqual(consent.documentURL(.privacyPolicy)?.absoluteString, "https://marea.services-nba.com/legal/privacidad")
        XCTAssertEqual(consent.documentURL(.termsOfUse)?.absoluteString, "https://marea.services-nba.com/legal/terminos")
        XCTAssertEqual(
            consent.documentURL(.wellnessDisclaimer)?.absoluteString,
            "https://marea.services-nba.com/legal/terminos#aviso-de-bienestar"
        )
        let offline = ConsentModel(consents: app.consents, clock: app.clock, legalBaseURL: nil)
        XCTAssertNil(offline.documentURL(.privacyPolicy))
        for document in ConsentDocumentValue.allCases {
            let copy = ConsentDocumentCopy.of(document)
            XCTAssertFalse(L10n.string(copy.link).isEmpty)
            XCTAssertFalse(L10n.string(copy.check).isEmpty)
        }
    }

    /// "Borrar todos mis datos" shuts the database down for good: the app replaces the container with a fresh one,
    /// every model restarts ([generation]) and the gate asks for the consent again.
    func testEraseBuildsANewContainerAndTheGateAsksForConsentAgain() async throws {
        let directory = try TemporaryDirectory()
        defer { directory.remove() }
        let suiteName = "ayudaendo-tests-\(UUID().uuidString)"
        defer { UserDefaults().removePersistentDomain(forName: suiteName) }
        let keychain = InMemoryKeychain()
        let location = directory.location
        let app = AppModel(
            makeContainer: {
                DataContainer(location: location, keychain: keychain, edgeBaseURL: nil, reminderSettings: UserDefaultsReminderSettings(suiteName: suiteName))
            },
            reminderScheduler: FakeReminderScheduler(),
            reminderPermission: FakeReminderPermission(),
            reminderCenter: FakeReminderCenter(),
            exportFiles: ExportFiles(directory: directory.url.appendingPathComponent("exports", isDirectory: true)),
            clock: FixedClock(),
            versionName: "test"
        )
        let first = app.container
        let firstDependencies = app.dependencies

        try await firstDependencies.consents.save(ConsentRecord(version: SharedRules.consentVersion, acceptedAt: FixedClock().now()))
        try await firstDependencies.profiles.save(UserProfile(lastPeriodStart: Fixtures.day, cycleLength: 28, periodLength: 5))
        let gate = AppGateModel(consents: firstDependencies.consents, profiles: firstDependencies.profiles)
        let run = Task { await gate.run() }
        await waitUntil("ready before erase") { gate.gate == .ready }
        run.cancel()

        let settings = SettingsModel(dependencies: firstDependencies) { app.dataErased() }
        settings.eraseAll()
        await settings.erase.wait()

        XCTAssertFalse(settings.erase.failed)
        XCTAssertEqual(app.generation, 1)
        XCTAssertFalse(app.container === first, "a fresh DataContainer replaces the shut-down one")
        // The erased database refuses further use; the new one opens empty.
        do {
            _ = try await firstDependencies.consents.get()
            XCTFail("the erased database must stay shut down")
        } catch {}
        let fresh: ConsentRecord? = try await app.dependencies.consents.get()
        XCTAssertNil(fresh)

        let newGate = AppGateModel(consents: app.dependencies.consents, profiles: app.dependencies.profiles)
        let newRun = Task { await newGate.run() }
        defer { newRun.cancel() }
        await waitUntil("consent after erase") { newGate.gate == .consentRequired }
    }

    func testStorageRecoveryStartOverErasesAndRestarts() async {
        let app = FakeApp()
        let restarted = ValueStore<Int>(0)
        let recovery = StorageRecoveryModel(eraser: app.eraser) { restarted.set(restarted.current + 1) }
        recovery.startOver()
        await recovery.erase.wait()
        XCTAssertEqual(app.eraser.erasures.current, 1)
        XCTAssertEqual(restarted.current, 1)
        // Still running: nothing can be tapped while the app restarts.
        XCTAssertTrue(recovery.erase.running)
    }

    /// P10-S4 (PRIV-1): the neutral cover hides the screens from the app-switcher snapshot whenever the scene is not
    /// active, and is gone again once it is active.
    func testThePrivacyCoverShowsOnlyWhileTheSceneIsNotActive() {
        XCTAssertTrue(PrivacyCover.isShown(for: .inactive), "the app switcher snapshots an inactive scene")
        XCTAssertTrue(PrivacyCover.isShown(for: .background))
        XCTAssertFalse(PrivacyCover.isShown(for: .active), "the cover is removed when the scene is active again")
    }
}
