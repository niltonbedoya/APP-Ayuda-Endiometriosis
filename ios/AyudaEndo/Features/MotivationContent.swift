import Foundation

// "Motivación" (S6), mirroring Android `MotivationScreen.kt` (`MotivationCopy`): five themed blocks of six
// affirmations, static and offline. The copy lives in `Localizable.xcstrings`; an Android string-array is numbered
// keys here (`motivation_s1_items_1` ... `_6`).

enum MotivationContent {
    /// One themed block: a heading and its affirmations.
    struct Section: Equatable {
        let title: L10nKey
        let items: [L10nKey]
    }

    static let itemsPerSection = 6

    /// The five blocks, in screen order.
    static let sections: [Section] = [
        section(1, title: .motivation_s1_title),
        section(2, title: .motivation_s2_title),
        section(3, title: .motivation_s3_title),
        section(4, title: .motivation_s4_title),
        section(5, title: .motivation_s5_title),
    ]

    private static func section(_ number: Int, title: L10nKey) -> Section {
        let items = (1...itemsPerSection).compactMap { L10nKey(rawValue: "motivation_s\(number)_items_\($0)") }
        return Section(title: title, items: items)
    }

    /// Every user-visible string of the screen, headings first: what the copy scan reads.
    static var allTexts: [String] {
        [L10n.string(.motivation_title)] + sections.flatMap { [L10n.string($0.title)] + $0.items.map(L10n.string) }
    }

    /// One star: its centre as a fraction of the area, its radius in points and which of the two greens it uses.
    struct Star: Equatable {
        let x: Double
        let y: Double
        let radius: Double
        let accent: Bool
    }

    /// Deterministic star positions (a fixed-seed generator), so screenshots and tests never change between runs.
    static func stars(count: Int, seed: UInt64 = 2026) -> [Star] {
        var generator = SeededGenerator(seed: seed)
        return (0..<count).map { index in
            Star(
                x: Double.random(in: 0...1, using: &generator),
                y: Double.random(in: 0...1, using: &generator),
                radius: Double(Int.random(in: 4...8, using: &generator)),
                accent: index % 2 == 0
            )
        }
    }
}

/// SplitMix64: a tiny deterministic generator.
struct SeededGenerator: RandomNumberGenerator {
    private var state: UInt64

    init(seed: UInt64) { state = seed }

    mutating func next() -> UInt64 {
        state &+= 0x9E37_79B9_7F4A_7C15
        var value = state
        value = (value ^ (value >> 30)) &* 0xBF58_476D_1CE4_E5B9
        value = (value ^ (value >> 27)) &* 0x94D0_49BB_1331_11EB
        return value ^ (value >> 31)
    }
}
