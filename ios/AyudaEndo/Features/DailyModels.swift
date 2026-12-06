import Foundation
import Observation

// Check-in, Home and Calendar, mirroring Android `SubmitCheckInUseCase`, `CheckInViewModel`,
// `ObserveCycleForecastUseCase`, `HomeViewModel` and `CalendarViewModel`.

/// Iterates [stream] and runs [body] for its latest value only: a new value cancels the work for the previous one
/// (Kotlin `flatMapLatest`). Returns when the stream ends or the caller is cancelled; storage errors end it.
@MainActor
func forEachLatest<T: Sendable>(
    _ stream: AsyncThrowingStream<T, any Error>,
    _ body: @escaping @MainActor @Sendable (T) async -> Void
) async throws {
    var inner: Task<Void, Never>?
    defer { inner?.cancel() }
    for try await value in stream {
        inner?.cancel()
        inner = Task { @MainActor in await body(value) }
    }
    await inner?.value
}

// MARK: - Check-in

/// Check-in answers as the form collects them; `nil` means "not answered yet" (shared `CheckInDraft`).
struct CheckInForm: Equatable, Sendable {
    var discomfort: Int?
    var energy: Int?
    var bloating: Int?
    var flowLevel: FlowLevelValue?
    var note = ""

    init() {}

    /// A stored check-in and its note, reopened for editing.
    init(_ record: DailyCheckIn) {
        discomfort = record.checkIn.discomfort
        energy = record.checkIn.energy
        bloating = record.checkIn.bloating
        flowLevel = record.checkIn.flowLevel
        note = record.note ?? ""
    }
}

enum SubmitOutcome: Equatable {
    case saved(DailyCheckIn)
    /// The record could not be stored; the form keeps the answers for a retry.
    case notSaved(DailyCheckIn)

    var record: DailyCheckIn {
        switch self {
        case let .saved(record), let .notSaved(record): return record
        }
    }
}

/// Saves today's check-in with its traffic light, from the shared deterministic classifier. Nothing else is derived
/// from the entries (WEL-1): the app never evaluates what the user logs. Mirrors Android `SubmitCheckInUseCase`.
@MainActor
struct SubmitCheckIn {
    let checkIns: any CheckInRepository
    let clock: any AppClock

    /// `nil` for an incomplete form (nothing is saved).
    func callAsFunction(_ form: CheckInForm) async -> SubmitOutcome? {
        guard let prepared = SharedRules.prepare(form) else { return nil }
        let record = DailyCheckIn(
            date: clock.today(),
            checkIn: prepared.values,
            note: prepared.note,
            trafficLight: prepared.trafficLight
        )
        do {
            try await checkIns.save(record)
            return .saved(record)
        } catch {
            // Not logged: it may carry health data (PRIV-1).
            return .notSaved(record)
        }
    }
}

/// Four required answers by tapping (< 30 s) and an optional note. Nothing here is evaluated (WEL-1).
@MainActor
@Observable
final class CheckInModel {
    private(set) var form = CheckInForm()
    private(set) var saving = false
    private(set) var saveFailed = false

    @ObservationIgnored var onSaved: (@MainActor () -> Void)?

    @ObservationIgnored private let submit: SubmitCheckIn
    @ObservationIgnored private let checkIns: any CheckInRepository
    @ObservationIgnored private let clock: any AppClock
    @ObservationIgnored private var edited = false

    init(checkIns: any CheckInRepository, clock: any AppClock) {
        self.checkIns = checkIns
        self.clock = clock
        submit = SubmitCheckIn(checkIns: checkIns, clock: clock)
    }

    var isComplete: Bool { SharedRules.isComplete(form) }
    var noteMaxLength: Int { SharedRules.noteMaxLength }

    /// Today's stored check-in, reopened; a late read never overwrites what the user already changed.
    func load() async {
        let existing: DailyCheckIn? = try? await checkIns.get(date: clock.today())
        if let existing, !edited { form = CheckInForm(existing) }
    }

    func setPain(_ score: Int) { edit { $0.discomfort = score } }
    func setEnergy(_ level: Int) { edit { $0.energy = level } }
    func setBloating(_ level: Int) { edit { $0.bloating = level } }
    func setBleeding(_ level: FlowLevelValue) { edit { $0.flowLevel = level } }

    func setNote(_ note: String) {
        let capped = String(note.prefix(SharedRules.noteMaxLength))
        edit { $0.note = capped }
    }

    private func edit(_ change: (inout CheckInForm) -> Void) {
        edited = true
        change(&form)
        saveFailed = false
    }

    func save() async {
        guard !saving, isComplete else { return }
        saving = true
        saveFailed = false
        let outcome = await submit(form)
        saving = false
        guard let outcome else { return }
        if case .notSaved = outcome { saveFailed = true }
        if case .saved = outcome { onSaved?() }
    }
}

// MARK: - Cycle forecast and Home

/// The shared cycle forecast for [today], fed with the profile and the check-ins of the last `LOOKBACK_DAYS` days
/// (Android `ObserveCycleForecastUseCase`). Home also needs the records since the cycle start, which can be older
/// than the look-back when the last period is stale, so one range covers both (from the earlier of the two).
@MainActor
@Observable
final class HomeModel {
    /// `nil` until loaded, and when there is no forecast (no profile, or a period start after today).
    private(set) var state: HomeState?
    private(set) var loaded = false
    /// Follows the clock: the screen calls [refreshToday] when it becomes active and when the day changes.
    private(set) var today: LocalDate

    @ObservationIgnored private let profiles: any ProfileRepository
    @ObservationIgnored private let checkIns: any CheckInRepository
    @ObservationIgnored private let clock: any AppClock

    init(profiles: any ProfileRepository, checkIns: any CheckInRepository, clock: any AppClock) {
        self.profiles = profiles
        self.checkIns = checkIns
        self.clock = clock
        today = clock.today()
    }

    /// Re-reads the date; a no-op unless the day changed.
    func refreshToday() {
        let now = clock.today()
        if now != today { today = now }
    }

    func observe() async {
        let today = self.today
        let checkIns = self.checkIns
        do {
            try await forEachLatest(profiles.observe()) { [weak self] profile in
                guard let profile else {
                    self?.publish(nil)
                    return
                }
                let lookbackStart = today.adding(days: -(SharedRules.lookbackDays - 1))
                let from = min(lookbackStart, profile.lastPeriodStart)
                do {
                    for try await records in checkIns.observeRange(from: from, to: today) {
                        let recent = records.filter { $0.date >= lookbackStart }
                        guard let forecast = SharedRules.forecast(profile: profile, records: recent, today: today) else {
                            self?.publish(nil)
                            continue
                        }
                        let start = SharedRules.cycleStart(forecast)
                        let cycle = records.filter { $0.date >= start && $0.date <= today }
                        self?.publish(SharedRules.homeState(forecast: forecast, today: today, records: cycle))
                    }
                } catch {
                    // Storage failures are the gate's to report; Home keeps what it showed.
                }
            }
        } catch {
            // Same: the gate reports storage failures.
        }
    }

    private func publish(_ value: HomeState?) {
        state = value
        loaded = true
    }

    // MARK: Day notes (S4)

    /// The calendar date of ring segment [index] (0 = day 1 of the cycle): the ring starts on the cycle's first day and
    /// [dayOfCycle] is today's day, so later segments are the days ahead. A note may be written for them too.
    static func ringDate(today: LocalDate, dayOfCycle: Int, index: Int) -> LocalDate {
        today.adding(days: index - (dayOfCycle - 1))
    }

    // MARK: Copy (Android `HomeScreen`)

    /// The ring is capped for a stale last period; today then sits on its last segment.
    static func ringDay(_ state: HomeState) -> Int { min(state.dayOfCycle, state.days.count) }

    /// Window days are offsets from today, so "dentro de 4 a 8 días" needs no date formatting. A LOW window is only
    /// the calmest stretch ahead, not days of higher risk.
    static func lowEnergyWindowText(_ state: HomeState) -> String {
        if state.intensity == .low { return L10n.string(.home_low_energy_none) }
        if state.riskStart == state.riskEnd { return L10n.plural(.home_low_energy_single, state.riskStart) }
        return L10n.format(.home_low_energy_range, state.riskStart, state.riskEnd)
    }

    static func ringDescription(_ state: HomeState) -> String {
        let logged = state.days.compactMap { $0 }
        var parts = [
            L10n.format(.ring_cd_position, state.dayOfCycle, state.days.count),
            L10n.plural(.ring_cd_logged, logged.count),
        ]
        if !logged.isEmpty {
            parts.append(L10n.format(
                .ring_cd_breakdown,
                logged.filter { $0 == .green }.count,
                logged.filter { $0 == .yellow }.count,
                logged.filter { $0 == .red }.count
            ))
        }
        parts.append(state.todayProjected ? L10n.string(.ring_cd_today_unlogged) : L10n.format(.ring_cd_today_logged, Labels.status(state.today)))
        return parts.joined(separator: " ")
    }
}

// MARK: - Calendar

struct YearMonth: Equatable, Hashable, Comparable, Sendable {
    let year: Int
    let month: Int

    init(year: Int, month: Int) {
        let zeroBased = month - 1
        let carry = zeroBased >= 0 ? zeroBased / 12 : -((11 - zeroBased) / 12)
        self.year = year + carry
        self.month = zeroBased - carry * 12 + 1
    }

    init(_ date: LocalDate) {
        self.init(year: date.year, month: date.month)
    }

    var first: LocalDate { LocalDate(year: year, month: month, day: 1) ?? LocalDate(epochDay: 0) }

    var length: Int { first.adding(days: 32).monthStart.adding(days: -1).day }

    var last: LocalDate { LocalDate(year: year, month: month, day: length) ?? first }

    func adding(months: Int) -> YearMonth { YearMonth(year: year, month: month + months) }

    static func < (lhs: YearMonth, rhs: YearMonth) -> Bool { (lhs.year, lhs.month) < (rhs.year, rhs.month) }
}

private extension LocalDate {
    var monthStart: LocalDate { LocalDate(year: year, month: month, day: 1) ?? self }
}

/// Month heatmap (Android `CalendarViewModel`): one month at a time, never past the current month.
@MainActor
@Observable
final class CalendarModel {
    private(set) var month: YearMonth
    let today: LocalDate
    private(set) var days: [LocalDate: DailyCheckIn] = [:]
    private(set) var selected: LocalDate?
    /// The note the user wrote for [selected], or nil when the day has none (S4).
    private(set) var selectedNote: String?

    @ObservationIgnored private let checkIns: any CheckInRepository
    @ObservationIgnored private let dayNotes: any DayNoteRepository

    init(checkIns: any CheckInRepository, dayNotes: any DayNoteRepository, clock: any AppClock) {
        self.checkIns = checkIns
        self.dayNotes = dayNotes
        today = clock.today()
        month = YearMonth(today)
    }

    /// Future months hold no data yet, so navigation stops at the current month.
    var canGoNext: Bool { month < YearMonth(today) }

    func previousMonth() {
        month = month.adding(months: -1)
        days = [:]
        selected = nil
        selectedNote = nil
    }

    func nextMonth() {
        guard canGoNext else { return }
        month = month.adding(months: 1)
        days = [:]
        selected = nil
        selectedNote = nil
    }

    func select(_ date: LocalDate) {
        selected = date
        selectedNote = nil
    }

    /// Restarted by the screen for every selected day (`.task(id: selected)`): the note follows every edit.
    func observeSelectedNote() async {
        guard let shown = selected else {
            selectedNote = nil
            return
        }
        do {
            for try await note in dayNotes.observe(date: shown) {
                guard shown == selected else { return }
                selectedNote = note
            }
        } catch {
            // The gate reports storage failures.
        }
    }

    /// Restarted by the screen for every month (`.task(id: month)`).
    func observe() async {
        let shown = month
        do {
            for try await rows in checkIns.observeRange(from: shown.first, to: shown.last) {
                guard shown == month else { return }
                days = Dictionary(rows.map { ($0.date, $0) }, uniquingKeysWith: { first, _ in first })
            }
        } catch {
            // The gate reports storage failures.
        }
    }

    /// Monday-first cells for the month; `nil` pads the first week.
    var cells: [LocalDate?] {
        // epochDay 0 (1970-01-01) was a Thursday: (epochDay + 3) mod 7 is 0 on Mondays.
        let leading = ((month.first.epochDay + 3) % 7 + 7) % 7
        return Array(repeating: nil, count: leading) + (0..<month.length).map { Optional(month.first.adding(days: $0)) }
    }

    /// The summary lines of a stored day (Android `DayDetail`).
    static func detailLines(_ record: DailyCheckIn) -> [String] {
        let checkIn = record.checkIn
        var lines = [L10n.format(.detail_discomfort, checkIn.discomfort)]
        lines.append(L10n.format(.detail_energy, Labels.energy(checkIn.energy)))
        lines.append(L10n.format(.detail_bloating, Labels.bloating(checkIn.bloating)))
        lines.append(L10n.format(.detail_flow, Labels.flow(checkIn.flowLevel)))
        if let note = record.note { lines.append(L10n.format(.detail_note, note)) }
        return lines
    }
}
