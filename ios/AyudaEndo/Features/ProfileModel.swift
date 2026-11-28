import Foundation
import Observation

/// Profile answers as the form collects them; `nil` means "not answered yet" (Android `ProfileInput`).
struct ProfileInput: Equatable, Sendable {
    var lastPeriodStart: LocalDate?
    var cycleLength: Int = UserProfile.defaultCycleLength
    var periodLength: Int = UserProfile.defaultPeriodLength
    var risk = RiskFlags()

    init(lastPeriodStart: LocalDate? = nil, cycleLength: Int = UserProfile.defaultCycleLength, periodLength: Int = UserProfile.defaultPeriodLength, risk: RiskFlags = RiskFlags()) {
        self.lastPeriodStart = lastPeriodStart
        self.cycleLength = cycleLength
        self.periodLength = periodLength
        self.risk = risk
    }

    init(_ profile: UserProfile) {
        self.init(lastPeriodStart: profile.lastPeriodStart, cycleLength: profile.cycleLength, periodLength: profile.periodLength, risk: profile.risk)
    }
}

/// Onboarding and "Editar perfil" (Android `ProfileViewModel` + `SaveProfileUseCase`). Validation is the shared
/// `ProfileRules`.
@MainActor
@Observable
final class ProfileModel {
    private(set) var input = ProfileInput()
    private(set) var errors: Set<ProfileErrorValue> = []
    /// True from the tap until the result; it stays true after a successful save, while the screen closes.
    private(set) var saving = false
    private(set) var saveFailed = false
    let today: LocalDate

    @ObservationIgnored private let profiles: any ProfileRepository
    @ObservationIgnored private let clock: any AppClock
    @ObservationIgnored private var edited = false
    @ObservationIgnored var onSaved: (@MainActor () -> Void)?

    init(profiles: any ProfileRepository, clock: any AppClock) {
        self.profiles = profiles
        self.clock = clock
        today = clock.today()
    }

    /// Loads the stored profile; a late read never overwrites what the user already changed.
    func load() async {
        let existing = try? await profiles.get()
        if let existing, !edited { input = ProfileInput(existing) }
    }

    func setLastPeriodStart(_ date: LocalDate) { edit { $0.lastPeriodStart = date } }
    func setCycleLength(_ days: Int) { edit { $0.cycleLength = days } }
    func setPeriodLength(_ days: Int) { edit { $0.periodLength = days } }
    func setRisk(_ risk: RiskFlags) { edit { $0.risk = risk } }

    private func edit(_ change: (inout ProfileInput) -> Void) {
        edited = true
        change(&input)
        errors = []
        saveFailed = false
    }

    /// Ignored while a save is in flight, so a double tap can never close the screen twice.
    func save() async {
        guard !saving else { return }
        saving = true
        saveFailed = false
        let found = SharedRules.validateProfile(
            lastPeriodStart: input.lastPeriodStart,
            cycleLength: input.cycleLength,
            periodLength: input.periodLength,
            today: clock.today()
        )
        guard found.isEmpty, let start = input.lastPeriodStart else {
            errors = found.isEmpty ? [.lastPeriodMissing] : found
            saving = false
            return
        }
        let profile = UserProfile(lastPeriodStart: start, cycleLength: input.cycleLength, periodLength: input.periodLength, risk: input.risk)
        do {
            try await profiles.save(profile)
        } catch {
            saving = false
            saveFailed = !(error is CancellationError)
            return
        }
        onSaved?()
    }
}
