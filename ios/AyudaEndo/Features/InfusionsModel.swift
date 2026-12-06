// `@preconcurrency`: Kotlin classes exported by the KMP framework are not `Sendable`. Everything here is `@MainActor`
// and only touches Kotlin objects synchronously.
@preconcurrency import Shared
import Foundation
import UIKit

// "Infusiones" (S10, decision D4), mirroring Android `InfusionCopy.kt` and `InfusionsScreen.kt`. The catalog is the
// shared `InfusionCatalog.DEFAULT` (static and offline); the es-ES copy is keyed by catalog id. Groups are moments and
// tastes, never effects on the body.

/// The moments and tastes an infusion is grouped by (raw value = Kotlin entry name), in display order.
enum InfusionGroupValue: String, CaseIterable, Sendable {
    case afterMeal = "AFTER_MEAL"
    case afternoon = "AFTERNOON"
    case night = "NIGHT"
    case warmSpiced = "WARM_SPICED"
}

/// Everyday kitchen measures for the amount of plant (raw value = Kotlin entry name).
enum PlantUnitValue: String, CaseIterable, Sendable {
    case teaspoon = "TEASPOON"
    case tablespoon = "TABLESPOON"
    case slice = "SLICE"
    case stick = "STICK"
    case pod = "POD"
}

/// One catalog infusion as plain Swift values.
struct InfusionItem: Identifiable, Equatable, Sendable {
    let id: String
    let group: InfusionGroupValue
    let quantity: Int
    let unit: PlantUnitValue
    let waterMl: Int
    let waterCelsius: Int
    let steepMinutes: Int
}

/// The shared catalog, read once into Swift values. An entry the app cannot map is skipped rather than crashing.
@MainActor
enum InfusionList {
    static var all: [InfusionItem] {
        InfusionCatalog.Companion.shared.DEFAULT.infusions.compactMap { infusion in
            guard let group = InfusionGroupValue(rawValue: infusion.group.name),
                  let unit = PlantUnitValue(rawValue: infusion.plantAmount.unit.name) else { return nil }
            return InfusionItem(
                id: infusion.id,
                group: group,
                quantity: Int(infusion.plantAmount.quantity),
                unit: unit,
                waterMl: Int(infusion.waterMl),
                waterCelsius: Int(infusion.waterCelsius),
                steepMinutes: Int(infusion.steepMinutes)
            )
        }
    }

    static func items(in group: InfusionGroupValue) -> [InfusionItem] {
        all.filter { $0.group == group }
    }
}

/// es-ES display copy per infusion id (Android `InfusionCopy`): the name, a taste description (never an effect on the
/// body), the preparation steps and a plant drawing (`tools/illustrations/generate-infusions.mjs`).
@MainActor
enum InfusionCopy {
    /// The name, or nil for an id without copy.
    static func name(_ infusionId: String) -> String? {
        L10nKey(rawValue: "infusion_\(infusionId)_name").map(L10n.string)
    }

    static func taste(_ infusionId: String) -> String? {
        L10nKey(rawValue: "infusion_\(infusionId)_taste").map(L10n.string)
    }

    /// The 3–5 preparation steps (Android string-array items, numbered keys here).
    static func steps(_ infusionId: String) -> [String] {
        (1...5).compactMap { L10nKey(rawValue: "infusion_\(infusionId)_steps_\($0)") }.map(L10n.string)
    }

    /// The asset of the decorative plant drawing for a catalog id, or nil when the app has none. The name already
    /// says which plant it is, so the drawing is hidden from VoiceOver.
    static func illustration(_ infusionId: String) -> String? {
        let name = "infusion_\(infusionId)"
        return UIImage(named: name, in: .main, with: nil) == nil ? nil : name
    }

    static func groupTitle(_ group: InfusionGroupValue) -> String {
        switch group {
        case .afterMeal: return L10n.string(.infusion_group_after_meal)
        case .afternoon: return L10n.string(.infusion_group_afternoon)
        case .night: return L10n.string(.infusion_group_night)
        case .warmSpiced: return L10n.string(.infusion_group_warm_spiced)
        }
    }

    /// "1 cucharada", "3 rodajas": the singular for one, the plural otherwise.
    static func unitText(_ unit: PlantUnitValue, quantity: Int) -> String {
        let one = quantity == 1
        let key: L10nKey
        switch unit {
        case .teaspoon: key = one ? .infusion_unit_teaspoon_one : .infusion_unit_teaspoon_other
        case .tablespoon: key = one ? .infusion_unit_tablespoon_one : .infusion_unit_tablespoon_other
        case .slice: key = one ? .infusion_unit_slice_one : .infusion_unit_slice_other
        case .stick: key = one ? .infusion_unit_stick_one : .infusion_unit_stick_other
        case .pod: key = one ? .infusion_unit_pod_one : .infusion_unit_pod_other
        }
        return L10n.format(key, quantity)
    }

    static func amountText(_ item: InfusionItem) -> String {
        L10n.format(.infusions_amount, unitText(item.unit, quantity: item.quantity))
    }

    static func waterText(_ item: InfusionItem) -> String { L10n.format(.infusions_water, item.waterMl) }

    static func temperatureText(_ item: InfusionItem) -> String { L10n.format(.infusions_temperature, item.waterCelsius) }

    static func steepText(_ item: InfusionItem) -> String { L10n.format(.infusions_steep, item.steepMinutes) }
}
