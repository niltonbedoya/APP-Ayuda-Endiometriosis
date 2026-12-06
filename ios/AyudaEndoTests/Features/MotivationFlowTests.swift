@testable import AyudaEndo
import XCTest

/// Client improvements S5 and S6, mirroring Android `MotivationFlowTest`: five tabs with Ajustes behind a gear on
/// every main screen, and the Motivación copy (five themed blocks, the reference phrases, no condition or healing
/// words, decorative stars that never move between runs).
@MainActor
final class MotivationFlowTests: XCTestCase {
    func testTheTabsAreHoyCalendarioMenusEjerciciosAndMotivacion() {
        XCTAssertEqual(L10n.string(.nav_home), "Hoy")
        XCTAssertEqual(L10n.string(.nav_calendar), "Calendario")
        XCTAssertEqual(L10n.string(.nav_nutrition), "Menús")
        XCTAssertEqual(L10n.string(.nav_movement), "Ejercicios")
        XCTAssertEqual(L10n.string(.nav_motivation), "Motivación")
        XCTAssertEqual(L10n.string(.nav_settings), "Ajustes", "the gear is labeled Ajustes for VoiceOver")
    }

    func testTheGearOnEveryTabPushesAjustesOnThatTabsStack() {
        let router = AppRouter()
        for tab in [AppTab.home, .calendar, .nutrition, .movement, .motivation] {
            router.tab = tab
            router.openSettings()
            XCTAssertEqual(router.path(for: tab), [.settings], "Ajustes opens on the stack of \(tab)")
            router.pop(on: tab)
            XCTAssertEqual(router.path(for: tab), [], "back returns to the tab")
        }
    }

    func testBackOnAnEmptyStackDoesNothing() {
        let router = AppRouter()
        router.pop(on: .motivation)
        XCTAssertEqual(router.motivationPath, [])
    }

    func testThereAreFiveBlocksWithTheirHeadings() {
        XCTAssertEqual(MotivationContent.sections.count, 5)
        XCTAssertEqual(
            MotivationContent.sections.map { L10n.string($0.title) },
            [
                "Salud y hábitos sanos",
                "Inteligencia emocional",
                "Motivación y acción",
                "Amor propio y cuidado personal",
                "Límites sanos",
            ]
        )
    }

    func testEveryBlockHasSixAffirmations() {
        for section in MotivationContent.sections {
            XCTAssertEqual(section.items.count, MotivationContent.itemsPerSection)
            XCTAssertTrue(section.items.allSatisfy { !L10n.string($0).isEmpty })
        }
    }

    func testTheThreeReferencePhrasesAreThereWithTheCuidarmeRewording() {
        let texts = MotivationContent.sections.flatMap { $0.items.map(L10n.string) }
        XCTAssertTrue(texts.contains("Yo soy capaz de crear la vida que deseo."))
        XCTAssertTrue(texts.contains("Yo soy capaz de cuidarme eligiendo cada día hábitos sanos."))
        XCTAssertTrue(texts.contains("Yo soy valiente, fuerte y tengo la capacidad de lograr todos mis objetivos."))
    }

    func testTheCopyNamesNoConditionNorHealingAndNeverScolds() {
        let banned = [
            "sanar", "curar", "enfermedad", "síntoma", "sintoma", "dolor", "diagnóstic", "endometriosis",
            "debes", "deberías", "culpa", "riesgo", "crisis", "patolog",
        ]
        let texts = MotivationContent.allTexts
        XCTAssertEqual(texts.count, 5 * 7 + 1)
        for text in texts {
            for word in banned {
                XCTAssertFalse(text.lowercased().contains(word), "«\(text)» contains «\(word)»")
            }
        }
    }

    func testTheStarsAreTheSameOnEveryRun() {
        let first = MotivationContent.stars(count: 24)
        XCTAssertEqual(first, MotivationContent.stars(count: 24))
        XCTAssertEqual(first.count, 24)
        XCTAssertTrue(first.allSatisfy { (0...1).contains($0.x) && (0...1).contains($0.y) && (4...8).contains($0.radius) })
        XCTAssertNotEqual(first, MotivationContent.stars(count: 24, seed: 7), "another seed scatters them differently")
    }
}
