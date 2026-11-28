import Foundation

/// Single mapping from domain values to Spanish copy (Android `Labels`), so every screen words them the same way.
enum Labels {
    static func status(_ light: TrafficLightValue) -> String {
        switch light {
        case .green: return L10n.string(.status_green)
        case .yellow: return L10n.string(.status_yellow)
        case .red: return L10n.string(.status_red)
        }
    }

    static func reason(_ reason: EmergencyReasonValue) -> String {
        switch reason {
        case .suddenSeverePain: return L10n.string(.reason_sudden_severe_pain)
        case .abnormalHeavyBleeding: return L10n.string(.reason_abnormal_heavy_bleeding)
        case .peritonealSigns: return L10n.string(.reason_peritoneal_signs)
        case .syncope: return L10n.string(.reason_syncope)
        case .fever: return L10n.string(.reason_fever)
        }
    }

    static func bleeding(_ level: BleedingLevelValue) -> String {
        switch level {
        case .none: return L10n.string(.bleeding_none)
        case .spotting: return L10n.string(.bleeding_spotting)
        case .light: return L10n.string(.bleeding_light)
        case .moderate: return L10n.string(.bleeding_moderate)
        case .heavy: return L10n.string(.bleeding_heavy)
        case .veryHeavy: return L10n.string(.bleeding_very_heavy)
        }
    }

    static func bleedingDescription(_ level: BleedingLevelValue) -> String {
        switch level {
        case .none: return L10n.string(.bleeding_none_desc)
        case .spotting: return L10n.string(.bleeding_spotting_desc)
        case .light: return L10n.string(.bleeding_light_desc)
        case .moderate: return L10n.string(.bleeding_moderate_desc)
        case .heavy: return L10n.string(.bleeding_heavy_desc)
        case .veryHeavy: return L10n.string(.bleeding_very_heavy_desc)
        }
    }

    static func symptom(_ symptom: SymptomValue) -> String {
        switch symptom {
        case .fever: return L10n.string(.symptom_fever)
        case .syncope: return L10n.string(.symptom_syncope)
        case .peritonealSigns: return L10n.string(.symptom_peritoneal)
        }
    }

    static func onset(_ onset: PainOnsetValue) -> String {
        switch onset {
        case .sudden: return L10n.string(.checkin_onset_sudden)
        case .gradual: return L10n.string(.checkin_onset_gradual)
        }
    }

    /// A supplement sheet's evidence level, always as a word (never color alone).
    static func evidence(_ level: EvidenceLevelValue) -> String {
        switch level {
        case .high: return L10n.string(.guide_evidence_high)
        case .moderate: return L10n.string(.guide_evidence_moderate)
        case .preliminary: return L10n.string(.guide_evidence_preliminary)
        }
    }

    /// Energy 1...5.
    static func energy(_ level: Int) -> String {
        let keys: [L10nKey] = [.energy_1, .energy_2, .energy_3, .energy_4, .energy_5]
        return keys.indices.contains(level - 1) ? L10n.string(keys[level - 1]) : ""
    }

    /// Bloating 0...3.
    static func bloating(_ level: Int) -> String {
        let keys: [L10nKey] = [.bloating_0, .bloating_1, .bloating_2, .bloating_3]
        return keys.indices.contains(level) ? L10n.string(keys[level]) : ""
    }

    static func phase(_ phase: CyclePhaseValue) -> String {
        switch phase {
        case .menstrual: return L10n.string(.home_phase_menstrual)
        case .follicular: return L10n.string(.home_phase_follicular)
        case .ovulatory: return L10n.string(.home_phase_ovulatory)
        case .luteal: return L10n.string(.home_phase_luteal)
        }
    }
}
