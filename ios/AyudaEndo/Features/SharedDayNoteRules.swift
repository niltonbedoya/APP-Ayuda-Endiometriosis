// `@preconcurrency`: Kotlin classes are not `Sendable`. Like `SharedReminderRules.swift`, every function here is
// `@MainActor` and only touches Kotlin objects synchronously; the Swift values it returns are what crosses actors.
@preconcurrency import Shared
import Foundation

// The day note rules (S4) from the shared `com.ayudaendo.shared.note` module. This file only converts values: the trim,
// the 500-character limit (Unicode code points) and "an empty note deletes it" are the Kotlin rules, the same on Android.

/// What saving a day note does. Raw value = the Kotlin `DayNoteAction` entry name.
enum DayNoteActionValue: String, Sendable {
    case save = "SAVE"
    case delete = "DELETE"
    case tooLong = "TOO_LONG"
}

/// The outcome of `DayNoteRules.decide`: the action and the trimmed text to write.
struct DayNoteDecisionValue: Equatable, Sendable {
    let action: DayNoteActionValue
    let text: String
}

@MainActor
extension SharedRules {
    static var dayNoteMaxLength: Int { Int(DayNoteRules.shared.MAX_LENGTH) }

    /// The length the 500-character limit counts: Unicode code points (Swift `unicodeScalars.count`).
    static func dayNoteLength(_ text: String) -> Int { Int(DayNoteRules.shared.length(text: text)) }

    /// The note without leading or trailing whitespace.
    static func dayNoteNormalized(_ raw: String) -> String { DayNoteRules.shared.normalized(raw: raw) }

    /// Delete when empty, refuse when over the limit, otherwise save the trimmed text.
    static func decideDayNote(_ raw: String) -> DayNoteDecisionValue {
        let decision = DayNoteRules.shared.decide(raw: raw)
        return DayNoteDecisionValue(action: DayNoteActionValue(rawValue: decision.action.name) ?? .tooLong, text: decision.text)
    }
}
