@testable import AyudaEndo
import XCTest

/// WEL-1 (Android `WellnessFlowTest`): "Cuándo consultar" opens from Home and from Settings, reads the same whatever
/// the user recorded, and its only action opens the dialer with 112; the wellness notice carries the mandated copy.
@MainActor
final class WellnessFlowTests: XCTestCase {
    private static let mandated = [
        "Cuándo consultar",
        "Marea te ayuda a conocer tus propios patrones de energía y bienestar. No evalúa lo que registras ni sustituye a un profesional sanitario.",
        "Si notas algo que te preocupa o que es muy distinto de lo habitual en ti, habla con tu profesional sanitario.",
        "Si crees que se trata de una urgencia, llama al 112.",
        "Llamar al 112",
    ]

    func testTheHelpPageOpensFromHome() {
        let router = AppRouter()
        router.openHelpFromHome()
        XCTAssertEqual(router.homePath, [.help])
        XCTAssertEqual(router.calendarPath, [])
    }

    func testTheHelpPageOpensFromSettings() {
        let router = AppRouter()
        router.tab = .calendar
        router.openSettings()
        router.openHelpFromSettings()
        XCTAssertEqual(router.calendarPath, [.settings, .help], "Help opens on the stack Ajustes was opened on")
        XCTAssertEqual(router.homePath, [])
    }

    func testTheHelpPageShowsTheMandatedCopyWhateverTheUserRecorded() async {
        XCTAssertEqual(HelpContent.texts, Self.mandated)

        let app = FakeApp()
        let model = CheckInModel(checkIns: app.checkIns, clock: app.clock)
        model.setPain(0)
        await model.save()
        XCTAssertEqual(HelpContent.texts, Self.mandated, "same copy after a discomfort 0 day")

        model.setPain(10)
        model.setEnergy(1)
        model.setBloating(3)
        model.setBleeding(.veryHeavy)
        model.setNote("nota 10")
        await model.save()
        XCTAssertEqual(app.checkIns.records.current[Fixtures.day]?.trafficLight, .red)

        XCTAssertEqual(HelpContent.texts, Self.mandated, "the page never reads the records")
        XCTAssertFalse(HelpContent.texts.contains { $0.contains("nota 10") })
    }

    func testTheCallButtonOnlyOpensTheDialerWith112() {
        XCTAssertEqual(HelpContent.dialURL, URL(string: "tel:112"))
        XCTAssertEqual(L10n.string(.help_no_dialer), "Este dispositivo no puede abrir el marcador. Llama al 112 desde otro teléfono.")
    }

    func testTheWellnessNoticeCarriesTheMandatedCopy() {
        XCTAssertEqual(
            L10n.string(.wellness_notice),
            "Marea es una herramienta de bienestar y hábitos. No sustituye la consulta con un profesional sanitario."
        )
    }
}
