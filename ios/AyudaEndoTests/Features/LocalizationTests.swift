@testable import AyudaEndo
@preconcurrency import Shared
import XCTest

/// P8-S6: es-ES copy comes only from `Localizable.xcstrings`, mirrored from Android `strings.xml`. Swift reads copy
/// through `L10nKey`, so every key Swift can use is one of these cases.
final class LocalizationTests: XCTestCase {
    func testEveryKeyUsedInSwiftExistsInTheCompiledCatalog() {
        let missing = L10nKey.allCases.map(\.rawValue).filter { !L10n.resolves(rawKey: $0) }
        XCTAssertEqual(missing, [])
    }

    func testTheCatalogHasEveryAndroidStringKey() {
        let missing = AndroidStringKeys.all.filter { !L10n.resolves(rawKey: $0) }
        XCTAssertEqual(missing, [])
        XCTAssertEqual(Set(AndroidStringKeys.all), Set(L10nKey.allCases.map(\.rawValue)), "the Swift keys mirror strings.xml one to one")
        XCTAssertEqual(AndroidStringKeys.all.count, Set(AndroidStringKeys.all).count, "no duplicate keys")
    }

    func testPluralsSelectTheirForm() {
        for key in AndroidStringKeys.plurals {
            XCTAssertNotNil(L10nKey(rawValue: key), key)
        }
        XCTAssertNotEqual(L10n.plural(.movement_sets, 1), L10n.plural(.movement_sets, 3))
        XCTAssertTrue(L10n.plural(.movement_sets, 3).contains("3"))
    }

    /// P10-S3: a checkbox row reads as a toggle with its state in words, from the catalog.
    @MainActor
    func testACheckboxRowSpeaksItsState() {
        XCTAssertEqual(CheckboxRow.stateDescription(checked: true), "Marcada")
        XCTAssertEqual(CheckboxRow.stateDescription(checked: false), "Sin marcar")
    }

    func testCopyIsSpanish() {
        XCTAssertEqual(L10n.string(.nav_home), "Hoy")
        XCTAssertEqual(L10n.format(.timer_set, 1, 3), "Serie 1 de 3")
    }

    /// S5 (RM4): no copy says "medicación", "medicamento", "pastilla", "dosis" or any drug word; the feature is
    /// "Recordatorios". Checked with the shared word rules (whole words, accents folded, Spanish inflections).
    func testNoCopyUsesAReminderDrugWord() {
        let found = L10nKey.allCases.compactMap { key -> String? in
            let terms = ReminderLanguage.shared.forbiddenTermsIn(text: L10n.string(key))
            return terms.isEmpty ? nil : "\(key.rawValue): \(terms)"
        }
        XCTAssertEqual(found, [])
        XCTAssertEqual(L10n.string(.reminders_title), "Recordatorios")
    }
}
