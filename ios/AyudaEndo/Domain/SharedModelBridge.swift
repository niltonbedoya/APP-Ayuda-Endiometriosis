// `@preconcurrency`: Kotlin classes exported by the KMP framework are not annotated `Sendable`. They are only used
// synchronously here, on the caller's isolation; the import keeps Swift 6 from flagging the framework's types.
@preconcurrency import Shared

// Conversions between the Swift domain values and the Kotlin `Shared` types, plus the JSON entry points.
//
// Kotlin exceptions cannot cross into Swift: a Kotlin `require` or a decoding error thrown through a function
// without `@Throws` terminates the app. So this file never builds a Kotlin object from unchecked input (it checks
// the ranges first) and never decodes JSON with `AgentJson.json` directly: it uses the shared `SwiftInterop`
// facade, whose decoders return `null` instead of throwing.

extension PainOnsetValue {
    init?(_ shared: PainOnset) { self.init(rawValue: shared.name) }

    var asShared: PainOnset {
        switch self {
        case .sudden: return PainOnset.sudden
        case .gradual: return PainOnset.gradual
        }
    }
}

extension BleedingLevelValue {
    init?(_ shared: BleedingLevel) { self.init(rawValue: shared.name) }

    var asShared: BleedingLevel {
        switch self {
        case .none: return BleedingLevel.none
        case .spotting: return BleedingLevel.spotting
        case .light: return BleedingLevel.light
        case .moderate: return BleedingLevel.moderate
        case .heavy: return BleedingLevel.heavy
        case .veryHeavy: return BleedingLevel.veryHeavy
        }
    }
}

extension SymptomValue {
    init?(_ shared: Symptom) { self.init(rawValue: shared.name) }

    var asShared: Symptom {
        switch self {
        case .fever: return Symptom.fever
        case .syncope: return Symptom.syncope
        case .peritonealSigns: return Symptom.peritonealSigns
        }
    }
}

extension TrafficLightValue {
    init?(_ shared: TrafficLight) { self.init(rawValue: shared.name) }

    var asShared: TrafficLight {
        switch self {
        case .red: return TrafficLight.red
        case .yellow: return TrafficLight.yellow
        case .green: return TrafficLight.green
        }
    }
}

extension SafetyStatusValue {
    init?(_ shared: SafetyStatus) { self.init(rawValue: shared.name) }

    var asShared: SafetyStatus {
        switch self {
        case .safe: return SafetyStatus.safe
        case .emergencyRedirect: return SafetyStatus.emergencyRedirect
        }
    }
}

extension EmergencyReasonValue {
    init?(_ shared: EmergencyReason) { self.init(rawValue: shared.name) }

    var asShared: EmergencyReason {
        switch self {
        case .suddenSeverePain: return EmergencyReason.suddenSeverePain
        case .abnormalHeavyBleeding: return EmergencyReason.abnormalHeavyBleeding
        case .peritonealSigns: return EmergencyReason.peritonealSigns
        case .syncope: return EmergencyReason.syncope
        case .fever: return EmergencyReason.fever
        }
    }
}

extension AgentRequestKind {
    init?(_ shared: AgentRequestType) { self.init(rawValue: shared.name) }

    var asShared: AgentRequestType {
        switch self {
        case .nutritionPlan: return AgentRequestType.nutritionPlan
        case .nutritionReplace: return AgentRequestType.nutritionReplace
        case .workoutPlan: return AgentRequestType.workoutPlan
        case .supplementInfo: return AgentRequestType.supplementInfo
        }
    }
}

// The Swift `GatewayFailure` (Ports.swift) shadows the Kotlin enum of the same name inside this module; the
// shared outcome rules take the Kotlin one, spelled `Shared.GatewayFailure`.
extension GatewayFailure {
    var asShared: Shared.GatewayFailure {
        switch self {
        case .offline: return Shared.GatewayFailure.offline
        case .timeout: return Shared.GatewayFailure.timeout
        case .rejected: return Shared.GatewayFailure.rejected
        case .unavailable: return Shared.GatewayFailure.unavailable
        case .malformed: return Shared.GatewayFailure.malformed
        }
    }
}

extension CheckInValues {
    /// The shared `CheckIn`, or `nil` when a value is out of range (building it would fail a Kotlin `require`).
    func toShared() -> CheckIn? {
        guard isWithinRanges else { return nil }
        return CheckIn(
            painScore: Int32(painScore),
            painOnset: painOnset?.asShared,
            energy: Int32(energy),
            bloating: Int32(bloating),
            bleedingLevel: bleedingLevel.asShared,
            symptoms: Set(symptoms.map { $0.asShared })
        )
    }

    init?(_ shared: CheckIn) {
        guard let bleeding = BleedingLevelValue(shared.bleedingLevel) else { return nil }
        var symptoms = Set<SymptomValue>()
        for symptom in shared.symptoms {
            guard let value = SymptomValue(symptom) else { return nil }
            symptoms.insert(value)
        }
        let onset: PainOnsetValue?
        if let sharedOnset = shared.painOnset {
            guard let value = PainOnsetValue(sharedOnset) else { return nil }
            onset = value
        } else {
            onset = nil
        }
        self.init(
            painScore: Int(shared.painScore),
            painOnset: onset,
            energy: Int(shared.energy),
            bloating: Int(shared.bloating),
            bleedingLevel: bleeding,
            symptoms: symptoms
        )
    }
}

extension RiskFlags {
    func toShared() -> RiskProfile {
        RiskProfile(pregnant: pregnant, breastfeeding: breastfeeding, anticoagulants: anticoagulants)
    }
}

extension StoredNutritionPlan {
    /// Serializes an accepted plan (a Kotlin object that already passed its contract rules).
    init(plan: WeeklyNutritionPlan) {
        self.init(json: SwiftInterop.shared.encodeWeeklyNutritionPlan(plan: plan))
    }

    /// Accepts [json] only when it decodes as a `WeeklyNutritionPlan` under the shared rules.
    init?(validating json: String) {
        guard SwiftInterop.shared.decodeWeeklyNutritionPlan(text: json) != nil else { return nil }
        self.init(json: json)
    }

    func decode() -> WeeklyNutritionPlan? {
        SwiftInterop.shared.decodeWeeklyNutritionPlan(text: json)
    }
}

extension AgentRequestPayload {
    /// The exact bytes the gateway will send for [request]; `nil` only for a request type this build does not know.
    init?(_ request: AgentRequest) {
        guard let kind = AgentRequestKind(request.type) else { return nil }
        let json = SwiftInterop.shared.encodeAgentRequest(request: request)
        self.init(kind: kind, body: Data(json.utf8))
    }
}

extension AgentResponsePayload {
    /// The checked envelope. Only `nil` if the shared rules changed after the gateway validated it.
    func decode() -> AgentResponse? {
        SwiftInterop.shared.decodeAgentResponse(text: json)
    }
}

/// Validates an untrusted `/v1/agent` body: a decodable `AgentResponse` whose `request_type` equals [kind].
enum AgentResponseValidator {
    static func validate(json: String, kind: AgentRequestKind) -> AgentResponsePayload? {
        guard let response = SwiftInterop.shared.decodeAgentResponse(text: json),
              response.requestType.name == kind.rawValue else { return nil }
        return AgentResponsePayload(kind: kind, json: json)
    }
}
