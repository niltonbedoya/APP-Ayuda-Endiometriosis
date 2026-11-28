import Combine
import SwiftUI
import UIKit

// "Hoy", the check-in, "Calendario", the emergency screen and "Ajustes", mirroring Android `HomeScreen.kt`,
// `CheckInScreen.kt`, `CalendarScreen.kt`, `EmergencyScreen.kt` and `SettingsScreen.kt`.

/// Calls [action] when the screen becomes active again and when the calendar day changes while it is open (Android
/// `LifecycleEventEffect(ON_RESUME)` + `DateChangeEffect`).
private struct FollowsToday: ViewModifier {
    @Environment(\.scenePhase) private var scenePhase
    let action: () -> Void

    func body(content: Content) -> some View {
        content
            .onAppear(perform: action)
            .onChange(of: scenePhase) { _, phase in
                if phase == .active { action() }
            }
            .onReceive(NotificationCenter.default.publisher(for: .NSCalendarDayChanged).receive(on: RunLoop.main)) { _ in action() }
    }
}

extension View {
    func followsToday(_ action: @escaping () -> Void) -> some View {
        modifier(FollowsToday(action: action))
    }
}

// MARK: - Home

/// "Hoy": cycle day and phase, the ring, today's status (recorded, or "previsto" from the on-device forecast), the
/// next risk window and the single primary action. The forecast is an estimate: the copy says so, never alarming.
struct HomeScreen: View {
    @State var model: HomeModel
    let onCheckIn: () -> Void
    let onOpenGuide: () -> Void
    let onOpenReports: () -> Void

    var body: some View {
        ScreenScroll {
            if let state = model.state {
                Text(L10n.format(.home_cycle_day, state.dayOfCycle))
                    .font(.title.weight(.semibold))
                    .foregroundStyle(Color.mOnBackground)
                    .accessibilityAddTraits(.isHeader)
                BodyText(text: Labels.phase(state.phase))
                CycleRingView(dayOfCycle: HomeModel.ringDay(state), days: state.days, description: HomeModel.ringDescription(state))
                SectionCard {
                    if state.todayProjected {
                        Text(L10n.string(.home_status_unlogged_title))
                            .font(.headline)
                            .foregroundStyle(Color.mOnSurface)
                            .fixedSize(horizontal: false, vertical: true)
                        SupportingText(text: L10n.string(.home_status_unlogged_body))
                        SupportingText(text: L10n.string(.home_status_projected_label))
                        StatusBadge(light: state.today)
                            .accessibilityElement(children: .ignore)
                            .accessibilityLabel(L10n.format(.home_status_projected_cd, Labels.status(state.today)))
                    } else {
                        SupportingText(text: L10n.string(.home_status_logged_title))
                        StatusBadge(light: state.today)
                        SupportingText(text: L10n.string(.home_status_logged_body))
                    }
                }
                SectionCard {
                    Text(HomeModel.riskWindowText(state))
                        .font(.headline)
                        .foregroundStyle(Color.mOnSurface)
                        .fixedSize(horizontal: false, vertical: true)
                    if state.longOverdue {
                        SupportingText(text: L10n.string(.home_long_overdue))
                    } else if state.overdue {
                        SupportingText(text: L10n.string(.home_overdue))
                    }
                    if state.lowConfidence {
                        SupportingText(text: L10n.string(.home_low_confidence))
                    }
                    SupportingText(text: L10n.string(.home_risk_window_note))
                }
            }
            if model.loaded {
                PrimaryButton(text: L10n.string(.home_cta), action: onCheckIn)
                Button(action: onOpenGuide) {
                    Text(L10n.string(.guide_entry_home))
                        .font(.headline)
                        .multilineTextAlignment(.center)
                        .fixedSize(horizontal: false, vertical: true)
                        .frame(maxWidth: .infinity, minHeight: Targets.minimum)
                        .contentShape(Rectangle())
                }
                .foregroundStyle(Color.mPrimary)
                Button(action: onOpenReports) {
                    Text(L10n.string(.reports_entry_home))
                        .font(.headline)
                        .multilineTextAlignment(.center)
                        .fixedSize(horizontal: false, vertical: true)
                        .frame(maxWidth: .infinity, minHeight: Targets.minimum)
                        .contentShape(Rectangle())
                }
                .foregroundStyle(Color.mPrimary)
            }
        }
        .followsToday { model.refreshToday() }
        .task(id: model.today) { await model.observe() }
    }
}

// MARK: - Check-in

/// Four required answers by tapping (< 30 s), red-flag checkboxes, optional note.
struct CheckInScreen: View {
    @State var model: CheckInModel
    let onClose: () -> Void

    var body: some View {
        let form = model.form
        ScreenScroll {
            ScreenTitle(text: L10n.string(.checkin_title), onBack: onClose)
            SectionCard {
                QuestionTitle(text: L10n.string(.checkin_pain_question))
                SupportingText(text: L10n.string(.checkin_pain_hint))
                ChoiceChips(
                    options: CheckInValues.painRange.map { ChoiceOption(value: $0, label: String($0), description: L10n.format(.checkin_pain_option, $0)) },
                    selected: form.painScore
                ) { model.setPain($0) }
                if model.asksOnset {
                    QuestionTitle(text: L10n.string(.checkin_onset_question))
                    ChoiceChips(
                        options: PainOnsetValue.allCases.map { ChoiceOption(value: $0, label: Labels.onset($0)) },
                        selected: form.painOnset
                    ) { model.setOnset($0) }
                }
            }
            SectionCard {
                QuestionTitle(text: L10n.string(.checkin_energy_question))
                ChoiceChips(
                    options: CheckInValues.energyRange.map { ChoiceOption(value: $0, label: Labels.energy($0)) },
                    selected: form.energy
                ) { model.setEnergy($0) }
            }
            SectionCard {
                QuestionTitle(text: L10n.string(.checkin_bloating_question))
                ChoiceChips(
                    options: CheckInValues.bloatingRange.map { ChoiceOption(value: $0, label: Labels.bloating($0)) },
                    selected: form.bloating
                ) { model.setBloating($0) }
            }
            SectionCard {
                QuestionTitle(text: L10n.string(.checkin_bleeding_question))
                DescribedChoiceList(
                    options: BleedingLevelValue.allCases.map {
                        ChoiceOption(value: $0, label: Labels.bleeding($0), description: Labels.bleedingDescription($0))
                    },
                    selected: form.bleedingLevel
                ) { model.setBleeding($0) }
            }
            SectionCard {
                QuestionTitle(text: L10n.string(.checkin_flags_question))
                SupportingText(text: L10n.string(.checkin_flags_hint))
                ForEach(SymptomValue.allCases, id: \.self) { symptom in
                    CheckboxRow(text: Labels.symptom(symptom), checked: form.symptoms.contains(symptom)) { _ in
                        model.toggleSymptom(symptom)
                    }
                }
            }
            VStack(alignment: .leading, spacing: Spacing.xs) {
                Text(L10n.string(.checkin_note_label))
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(Color.mOnSurfaceVariant)
                TextField(
                    L10n.string(.checkin_note_placeholder),
                    text: Binding(get: { model.form.note }, set: { model.setNote($0) }),
                    axis: .vertical
                )
                .lineLimit(2...6)
                .textInputAutocapitalization(.sentences)
                .padding(Spacing.md)
                .frame(minHeight: Targets.minimum)
                .background(Color.mSurface, in: RoundedRectangle(cornerRadius: Shapes.control))
                .overlay(RoundedRectangle(cornerRadius: Shapes.control).strokeBorder(Color.mOutline, lineWidth: 1))
                .accessibilityLabel(L10n.string(.checkin_note_label))
            }
            if !model.isComplete {
                SupportingText(text: L10n.string(.checkin_incomplete))
            }
            if model.saveFailed {
                ErrorText(text: L10n.string(.checkin_save_failed))
            }
            PrimaryButton(text: L10n.string(.checkin_save), enabled: model.isComplete && !model.saving) {
                Task { await model.save() }
            }
        }
        .task { await model.load() }
    }
}

// MARK: - Calendar

/// Month heatmap: color + icon per logged day, tap for the summary. Cells grow with text, never clip.
struct CalendarScreen: View {
    @State var model: CalendarModel

    var body: some View {
        ScreenScroll {
            ScreenTitle(text: L10n.string(.nav_calendar))
            header
            grid
            FlowLayout(spacing: Spacing.md) {
                ForEach([TrafficLightValue.green, .yellow, .red], id: \.self) { StatusBadge(light: $0) }
            }
            if let selected = model.selected {
                detail(selected, model.days[selected])
            } else {
                SupportingText(text: L10n.string(model.days.isEmpty ? .calendar_empty_month : .calendar_hint))
            }
        }
        .task(id: model.month) { await model.observe() }
    }

    private var header: some View {
        HStack {
            Button { model.previousMonth() } label: {
                Image(systemName: "chevron.left")
                    .font(.title3.weight(.semibold))
                    .frame(minWidth: Targets.minimum, minHeight: Targets.minimum)
                    .contentShape(Rectangle())
            }
            .foregroundStyle(Color.mPrimary)
            .accessibilityLabel(L10n.string(.calendar_previous_month))
            Text(L10n.monthTitle(year: model.month.year, month: model.month.month))
                .font(.title3.weight(.semibold))
                .foregroundStyle(Color.mOnBackground)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity)
                .accessibilityAddTraits(.isHeader)
            Button { model.nextMonth() } label: {
                Image(systemName: "chevron.right")
                    .font(.title3.weight(.semibold))
                    .frame(minWidth: Targets.minimum, minHeight: Targets.minimum)
                    .contentShape(Rectangle())
            }
            .foregroundStyle(model.canGoNext ? Color.mPrimary : Color.mOutlineVariant)
            .disabled(!model.canGoNext)
            .accessibilityLabel(L10n.string(.calendar_next_month))
        }
    }

    private var grid: some View {
        let cells = model.cells
        let weeks = stride(from: 0, to: cells.count, by: 7).map { Array(cells[$0..<min($0 + 7, cells.count)]) }
        return VStack(spacing: Spacing.xs) {
            HStack(spacing: Spacing.xs) {
                ForEach(Array(L10n.narrowWeekdaysFromMonday.enumerated()), id: \.offset) { _, name in
                    Text(name)
                        .font(.caption)
                        .foregroundStyle(Color.mOnSurfaceVariant)
                        .frame(maxWidth: .infinity)
                }
            }
            .accessibilityHidden(true)
            ForEach(Array(weeks.enumerated()), id: \.offset) { _, week in
                HStack(spacing: Spacing.xs) {
                    ForEach(0..<7, id: \.self) { column in
                        if column < week.count, let date = week[column] {
                            dayCell(date)
                        } else {
                            Color.clear.frame(maxWidth: .infinity, minHeight: 1)
                        }
                    }
                }
            }
        }
    }

    private func dayCell(_ date: LocalDate) -> some View {
        let light = model.days[date]?.trafficLight
        let isSelected = date == model.selected
        let label = L10n.longDate(date)
        let description = light.map { L10n.format(.calendar_day_logged, label, Labels.status($0)) } ?? L10n.format(.calendar_day_unlogged, label)
        return Button { model.select(date) } label: {
            VStack(spacing: 2) {
                Text(verbatim: String(date.day))
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(Color.mOnSurface)
                    .minimumScaleFactor(0.7)
                    .lineLimit(1)
                if let light {
                    StatusIcon(light: light, size: 14)
                }
            }
            .padding(.vertical, Spacing.xs)
            .frame(maxWidth: .infinity, minHeight: Targets.minimum)
            .background(
                isSelected ? Color.mPrimaryContainer : (light.map { StatusStyle.fill($0).opacity(0.22) } ?? Color.mSurface),
                in: RoundedRectangle(cornerRadius: 6)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 6)
                    .strokeBorder(Color.mPrimary, lineWidth: isSelected ? 2 : (date == model.today ? 1 : 0))
            )
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(description)
        .accessibilityAddTraits(isSelected ? [.isButton, .isSelected] : .isButton)
    }

    private func detail(_ date: LocalDate, _ record: DailyCheckIn?) -> some View {
        SectionCard {
            Text(L10n.longDate(date))
                .font(.headline)
                .foregroundStyle(Color.mOnSurface)
                .accessibilityAddTraits(.isHeader)
            if let record {
                StatusBadge(light: record.trafficLight)
                ForEach(CalendarModel.detailLines(record), id: \.self) { BodyText(text: $0) }
                if record.safetyStatus == .emergencyRedirect {
                    Text(L10n.string(.detail_emergency))
                        .font(.body.weight(.semibold))
                        .foregroundStyle(Color.mError)
                        .fixedSize(horizontal: false, vertical: true)
                }
            } else {
                SupportingText(text: L10n.string(.calendar_detail_unlogged))
            }
        }
    }
}

// MARK: - Emergency

/// Red-flag circuit breaker (SAF-1). It breaks the visual calm on purpose: alert background, white text, one
/// primary action (call 112). No ordinary recommendation is shown, and the colors are the same in dark mode.
struct EmergencyScreen: View {
    let reasons: [EmergencyReasonValue]
    let onInCare: () -> Void
    @Environment(\.openURL) private var openURL
    @State private var dialerMissing = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Spacing.lg) {
                Text(L10n.string(.emergency_title))
                    .font(.largeTitle.weight(.bold))
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityAddTraits(.isHeader)
                Text(L10n.string(.emergency_intro))
                    .font(.body)
                    .fixedSize(horizontal: false, vertical: true)
                VStack(alignment: .leading, spacing: Spacing.sm) {
                    Text(L10n.string(.emergency_reasons_title))
                        .font(.title2.weight(.semibold))
                        .fixedSize(horizontal: false, vertical: true)
                        .accessibilityAddTraits(.isHeader)
                    ForEach(reasons, id: \.self) { reason in
                        HStack(alignment: .firstTextBaseline, spacing: Spacing.sm) {
                            Circle().fill(Color.onAlert).frame(width: 8, height: 8).accessibilityHidden(true)
                            Text(Labels.reason(reason))
                                .font(.body)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                    }
                }
                Button(action: call) {
                    HStack(spacing: Spacing.sm) {
                        Image(systemName: "phone.fill").accessibilityHidden(true)
                        Text(L10n.string(.emergency_call))
                            .font(.title2.weight(.bold))
                            .multilineTextAlignment(.center)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    .padding(.horizontal, Spacing.lg)
                    .padding(.vertical, Spacing.md)
                    .frame(maxWidth: .infinity, minHeight: 64)
                    .foregroundStyle(Color.alert)
                    .background(Color.onAlert, in: Capsule())
                    .contentShape(Capsule())
                }
                .buttonStyle(.plain)
                if dialerMissing {
                    Text(L10n.string(.emergency_no_dialer))
                        .font(.body.weight(.semibold))
                        .fixedSize(horizontal: false, vertical: true)
                }
                Button(action: onInCare) {
                    Text(L10n.string(.emergency_in_care))
                        .font(.headline)
                        .multilineTextAlignment(.center)
                        .fixedSize(horizontal: false, vertical: true)
                        .padding(.horizontal, Spacing.lg)
                        .padding(.vertical, Spacing.md)
                        .frame(maxWidth: .infinity, minHeight: Targets.minimum)
                        .overlay(Capsule().strokeBorder(Color.onAlert, lineWidth: 2))
                        .contentShape(Capsule())
                }
                .buttonStyle(.plain)
                Text(L10n.string(.emergency_footer))
                    .font(.subheadline)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .foregroundStyle(Color.onAlert)
            .padding(.horizontal, Spacing.md)
            .padding(.vertical, Spacing.xl)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .background(Color.alert.ignoresSafeArea())
        .environment(\.colorScheme, .dark)
    }

    /// Opens the phone app with 112 (iOS asks the user to confirm before calling). A device that cannot call (an
    /// iPad, a simulator) refuses the URL, and the screen then says so (`emergency_no_dialer`).
    private func call() {
        guard let url = URL(string: "tel://\(L10n.string(.emergency_number))") else {
            dialerMissing = true
            return
        }
        openURL(url) { accepted in dialerMissing = !accepted }
    }
}

// MARK: - Settings

struct SettingsScreen: View {
    @State var model: SettingsModel
    let onEditProfile: () -> Void
    let onReadConsent: () -> Void
    let onOpenGuide: () -> Void
    let onOpenReports: () -> Void
    @State private var confirmErase = false

    var body: some View {
        ScreenScroll {
            ScreenTitle(text: L10n.string(.nav_settings))
            if let profile = model.profile {
                SectionCard {
                    QuestionTitle(text: L10n.string(.settings_profile_title))
                    SupportingText(text: L10n.format(
                        .settings_profile_body,
                        L10n.plural(.days_count, profile.cycleLength),
                        L10n.plural(.days_count, profile.periodLength)
                    ))
                    SecondaryButton(text: L10n.string(.settings_profile_edit), action: onEditProfile)
                }
            }
            SectionCard {
                QuestionTitle(text: L10n.string(.settings_privacy_title))
                SupportingText(text: L10n.string(.settings_privacy_body))
                SecondaryButton(text: L10n.string(.settings_consent_read), action: onReadConsent)
            }
            SectionCard {
                QuestionTitle(text: L10n.string(.settings_guide_title))
                SupportingText(text: L10n.string(.settings_guide_body))
                SecondaryButton(text: L10n.string(.settings_guide_open), action: onOpenGuide)
            }
            SectionCard {
                QuestionTitle(text: L10n.string(.settings_reports_title))
                SupportingText(text: L10n.string(.settings_reports_body))
                SecondaryButton(text: L10n.string(.settings_reports_open), action: onOpenReports)
            }
            SectionCard {
                Toggle(isOn: Binding(get: { model.reminderEnabled }, set: { value in Task { await model.setReminder(value) } })) {
                    QuestionTitle(text: L10n.string(.settings_reminder_title))
                }
                .tint(Color.mPrimary)
                .frame(minHeight: Targets.minimum)
                SupportingText(text: L10n.format(
                    .settings_reminder_body,
                    L10n.shortTime(hour: NotificationReminderScheduler.hour, minute: NotificationReminderScheduler.minute)
                ))
                if model.permissionDenied {
                    ErrorText(text: L10n.string(.settings_reminder_denied))
                }
            }
            SectionCard {
                QuestionTitle(text: L10n.string(.settings_erase_title))
                SupportingText(text: L10n.string(.settings_erase_body))
                if model.erase.failed {
                    ErrorText(text: L10n.string(.erase_failed))
                }
                Button { confirmErase = true } label: {
                    Text(L10n.string(.settings_erase_action))
                        .font(.headline)
                        .multilineTextAlignment(.center)
                        .fixedSize(horizontal: false, vertical: true)
                        .padding(.horizontal, Spacing.lg)
                        .padding(.vertical, Spacing.md)
                        .frame(maxWidth: .infinity, minHeight: Targets.minimum)
                        .foregroundStyle(Color.onAlert)
                        .background(model.erase.running ? Color.mOutline : Color.alert, in: Capsule())
                        .contentShape(Capsule())
                }
                .buttonStyle(.plain)
                .disabled(model.erase.running)
            }
            SupportingText(text: L10n.format(.settings_about, model.versionName))
        }
        .task { await model.observe() }
        .eraseConfirmation(
            isPresented: $confirmErase,
            title: L10n.string(.erase_dialog_title),
            body: L10n.string(.erase_dialog_body),
            confirm: L10n.string(.erase_dialog_confirm)
        ) {
            model.eraseAll()
        }
    }
}
