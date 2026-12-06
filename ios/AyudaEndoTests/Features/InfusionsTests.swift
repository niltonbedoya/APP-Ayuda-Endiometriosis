@preconcurrency import Shared
@testable import AyudaEndo
import UIKit
import XCTest

/// S10, decision D4 (Android `InfusionCopyTest`, `InfusionsFlowTest`, `InfusionCatalogTest`): the offline infusion
/// catalog equals `infusions.json`, every id has copy and its own plant drawing, the section opens from the Menús tab,
/// and no infusion string makes a health claim.
@MainActor
final class InfusionsTests: XCTestCase {
    private func catalogFile() throws -> [String: Any] {
        let data = try Data(contentsOf: GoldenVectorTests.bundledFile("catalog", "infusions.json"))
        return try XCTUnwrap(try JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    func testTheSharedInfusionCatalogEqualsTheJsonCatalog() throws {
        let file = try catalogFile()
        let entries = try XCTUnwrap(file["infusions"] as? [[String: Any]])
        let items = InfusionList.all
        XCTAssertEqual(file["catalog_version"] as? String, InfusionCatalog.Companion.shared.DEFAULT.version)
        XCTAssertEqual(entries.compactMap { $0["id"] as? String }, items.map(\.id), "infusion ids and order")
        for (entry, item) in zip(entries, items) {
            XCTAssertEqual(entry["group"] as? String, item.group.rawValue, item.id)
            XCTAssertEqual(entry["water_ml"] as? Int, item.waterMl, item.id)
            XCTAssertEqual(entry["water_celsius"] as? Int, item.waterCelsius, item.id)
            XCTAssertEqual(entry["steep_minutes"] as? Int, item.steepMinutes, item.id)
            let amount = try XCTUnwrap(entry["plant_amount"] as? [String: Any])
            XCTAssertEqual(amount["quantity"] as? Int, item.quantity, item.id)
            XCTAssertEqual(amount["unit"] as? String, item.unit.rawValue, item.id)
        }
    }

    func testEveryGroupHasInfusionsAndEveryNumberIsInASaneRange() {
        for group in InfusionGroupValue.allCases {
            XCTAssertFalse(InfusionList.items(in: group).isEmpty, "empty group \(group)")
        }
        XCTAssertEqual(InfusionList.all.count, InfusionGroupValue.allCases.map { InfusionList.items(in: $0).count }.reduce(0, +))
        for item in InfusionList.all {
            XCTAssertTrue((150...400).contains(item.waterMl), item.id)
            XCTAssertTrue((70...100).contains(item.waterCelsius), item.id)
            XCTAssertTrue((2...10).contains(item.steepMinutes), item.id)
        }
    }

    func testEveryCatalogIdHasANameATasteAndThreeToFiveSteps() {
        let ids = InfusionList.all.map(\.id)
        XCTAssertTrue((10...12).contains(ids.count))
        for id in ids {
            let name = InfusionCopy.name(id) ?? ""
            XCTAssertFalse(name.isEmpty, "no name for \(id)")
            XCTAssertNotEqual(name, id, "the name of \(id) is the raw id")
            XCTAssertFalse((InfusionCopy.taste(id) ?? "").isEmpty, "no taste for \(id)")
            XCTAssertTrue((3...5).contains(InfusionCopy.steps(id).count), "\(id) has \(InfusionCopy.steps(id).count) steps")
        }
        XCTAssertEqual(Set(ids.compactMap { InfusionCopy.name($0) }).count, ids.count, "names are distinct")
    }

    func testEveryCatalogIdHasItsOwnIllustrationInTheAppBundle() throws {
        let ids = InfusionList.all.map(\.id)
        for id in ids {
            let name = try XCTUnwrap(InfusionCopy.illustration(id), "no illustration for \(id)")
            XCTAssertEqual(name, "infusion_\(id)")
            let image = try XCTUnwrap(UIImage(named: name, in: .main, with: nil), "no asset \(name) in the app bundle")
            XCTAssertEqual(image.renderingMode, .alwaysTemplate, "\(name) must render as a template to take the theme color")
        }
        XCTAssertEqual(Set(ids.compactMap { InfusionCopy.illustration($0) }).count, ids.count, "illustrations are distinct")
    }

    func testAnUnknownIdHasNoCopy() {
        XCTAssertNil(InfusionCopy.name("willow_bark"))
        XCTAssertNil(InfusionCopy.taste("willow_bark"))
        XCTAssertEqual(InfusionCopy.steps("willow_bark"), [])
        XCTAssertNil(InfusionCopy.illustration("willow_bark"))
    }

    func testTheGroupsAndNumbersReadInSpanish() throws {
        XCTAssertEqual(InfusionGroupValue.allCases.map(InfusionCopy.groupTitle), ["Después de comer", "Para la tarde", "Para la noche", "Cálidas y especiadas"])
        let chamomile = try XCTUnwrap(InfusionList.all.first { $0.id == "chamomile" })
        XCTAssertEqual(InfusionCopy.amountText(chamomile), "Cantidad: 1 cucharada")
        XCTAssertEqual(InfusionCopy.waterText(chamomile), "Agua: 250 ml")
        XCTAssertEqual(InfusionCopy.temperatureText(chamomile), "Temperatura: 95 °C")
        XCTAssertEqual(InfusionCopy.steepText(chamomile), "Reposo: 5 min")
        let ginger = try XCTUnwrap(InfusionList.all.first { $0.id == "ginger_lemon" })
        XCTAssertEqual(InfusionCopy.amountText(ginger), "Cantidad: 3 rodajas")
    }

    func testTheInfusionsSectionOpensFromTheMenusTab() {
        let router = AppRouter()
        router.openInfusions()
        XCTAssertEqual(router.nutritionPath, [.infusions])
        XCTAssertEqual(router.homePath, [])
        XCTAssertEqual(router.settingsPath, [])
    }

    /// WEL-6 and D4: a cup is described by moment, taste and preparation, never by an effect on the body.
    func testNoInfusionStringMakesAHealthClaim() throws {
        let banned = try NSRegularExpression(
            pattern: "digest|depur|detox|limpie|hígado|higado|hormon|antiinflam|inflamaci|sanar|curar|benefici|propiedad|medicinal|remedio|terap|"
                + "fitoterapia|suplemento|dosis|fármaco|farmaco|aliv|calmante|relajante|dormir|sueño|adelgaz|quemagrasa",
            options: [.caseInsensitive]
        )
        let keys = L10nKey.allCases.filter { $0.rawValue.hasPrefix("infusion") }
        XCTAssertGreaterThan(keys.count, 100)
        for key in keys {
            let text = L10n.string(key)
            let range = NSRange(text.startIndex..., in: text)
            XCTAssertNil(banned.firstMatch(in: text, range: range), "\(key.rawValue): \"\(text)\" makes a health claim")
        }
    }
}
