import SwiftUI

// Consent (gate and review), profile (onboarding and editing) and storage recovery, mirroring Android
// `ConsentScreen.kt`, `ProfileScreen.kt` and `StorageRecoveryScreen.kt`.

// MARK: - Consent

enum ConsentMode {
    /// The blocking gate: each of the three documents must be checked.
    case gate
    /// Read-only, from Settings.
    case review(onBack: () -> Void)
}

/// The in-app summary, the link label and the checkbox text of each consent v5 document (Android `ConsentScreen.kt`).
struct ConsentDocumentCopy {
    let title: L10nKey
    let bodies: [L10nKey]
    let link: L10nKey
    let check: L10nKey

    static func of(_ document: ConsentDocumentValue) -> ConsentDocumentCopy {
        switch document {
        case .wellnessDisclaimer:
            return ConsentDocumentCopy(
                title: .consent_section_wellness_title,
                bodies: [.consent_section_wellness_body],
                link: .consent_link_wellness,
                check: .consent_check_wellness
            )
        case .termsOfUse:
            return ConsentDocumentCopy(
                title: .consent_section_terms_title,
                bodies: [.consent_section_terms_body],
                link: .consent_link_terms,
                check: .consent_check_terms
            )
        case .privacyPolicy:
            return ConsentDocumentCopy(
                title: .consent_section_data_title,
                bodies: [
                    .consent_section_data_body,
                    .consent_section_data_menu_body,
                    .consent_section_data_offline_body,
                    .consent_section_rights_body
                ],
                link: .consent_link_privacy,
                check: .consent_check_privacy
            )
        }
    }
}

/// Versioned consent v5 (M6): the wellness disclaimer, the terms of use and the privacy policy, each with an in-app
/// summary, a link to its public page on the edge host and, in the gate, its own explicit checkbox. The privacy
/// checkbox carries the explicit health-data consent (GDPR art. 9.2.a).
struct ConsentScreen: View {
    @State var model: ConsentModel
    let mode: ConsentMode
    @Environment(\.openURL) private var openURL
    /// The page the browser could not open, shown as text instead.
    @State private var unopened: URL?

    private var isGate: Bool {
        if case .gate = mode { return true }
        return false
    }

    var body: some View {
        ScreenScroll {
            switch mode {
            case .gate:
                ScreenTitle(text: L10n.string(.consent_title))
                if model.showsUpdatedNotice {
                    Text(L10n.string(.consent_updated_notice))
                        .font(.headline)
                        .foregroundStyle(Color.mPrimary)
                        .fixedSize(horizontal: false, vertical: true)
                }
            case let .review(onBack):
                ScreenTitle(text: L10n.string(.consent_review_title), onBack: onBack)
            }
            SupportingText(text: L10n.string(.consent_intro))
            ForEach(ConsentDocumentValue.allCases, id: \.self) { document in
                documentSection(document)
            }
            if let unopened {
                BodyText(text: L10n.format(.consent_link_failed, unopened.absoluteString))
            }
            SupportingText(text: L10n.format(.consent_version, model.currentVersion))
            switch mode {
            case .gate:
                if !model.canAccept {
                    SupportingText(text: L10n.string(.consent_accept_hint))
                }
                if model.failed {
                    ErrorText(text: L10n.string(.consent_accept_failed))
                }
                PrimaryButton(text: L10n.string(.consent_accept), enabled: model.canAccept && !model.accepting) {
                    Task { await model.accept() }
                }
            case .review:
                if let record = model.record {
                    SupportingText(text: L10n.format(.consent_accepted_on, L10n.longDate(record.acceptedAt)))
                }
            }
        }
        .task { await model.observe() }
    }

    @ViewBuilder
    private func documentSection(_ document: ConsentDocumentValue) -> some View {
        let copy = ConsentDocumentCopy.of(document)
        SectionCard {
            QuestionTitle(text: L10n.string(copy.title))
            ForEach(copy.bodies, id: \.self) { key in
                BodyText(text: L10n.string(key))
            }
            if let url = model.documentURL(document) {
                SecondaryButton(text: L10n.string(copy.link)) { open(url) }
                    .accessibilityIdentifier("consent_link_\(document.rawValue)")
            }
        }
        if isGate {
            CheckboxRow(text: L10n.string(copy.check), checked: model.checked.contains(document)) { value in
                model.setChecked(document, value)
            }
            .accessibilityIdentifier("consent_check_\(document.rawValue)")
        }
    }

    /// The system opens the page in the browser; if it refuses, the address is shown instead.
    private func open(_ url: URL) {
        openURL(url) { accepted in unopened = accepted ? nil : url }
    }
}

// MARK: - Profile

/// Onboarding (no back, "Empezar") or editing from Settings (back, "Guardar cambios").
struct ProfileScreen: View {
    @State var model: ProfileModel
    var onBack: (() -> Void)?
    @State private var picking = false

    private var editing: Bool { onBack != nil }

    var body: some View {
        let input = model.input
        ScreenScroll {
            ScreenTitle(text: L10n.string(editing ? .profile_title_edit : .profile_title_onboarding), onBack: onBack)
            if !editing {
                SupportingText(text: L10n.string(.profile_intro))
            }
            SectionCard {
                QuestionTitle(text: L10n.string(.profile_last_period_label))
                SecondaryButton(
                    text: input.lastPeriodStart.map { L10n.format(.profile_last_period_change, L10n.longDate($0)) }
                        ?? L10n.string(.profile_last_period_choose)
                ) { picking = true }
                if model.errors.contains(.lastPeriodMissing) {
                    ErrorText(text: L10n.string(.profile_error_last_period_missing))
                }
                if model.errors.contains(.lastPeriodInFuture) {
                    ErrorText(text: L10n.string(.profile_error_last_period_future))
                }
            }
            LengthCard(
                label: L10n.string(.profile_cycle_length_label),
                help: L10n.string(.profile_cycle_length_help),
                value: input.cycleLength,
                range: UserProfile.cycleLengthRange,
                error: model.errors.contains(.cycleLengthOutOfRange) ? Self.rangeError(.profile_error_cycle_length, UserProfile.cycleLengthRange) : nil
            ) { model.setCycleLength($0) }
            LengthCard(
                label: L10n.string(.profile_period_length_label),
                help: L10n.string(.profile_period_length_help),
                value: input.periodLength,
                range: UserProfile.periodLengthRange,
                error: model.errors.contains(.periodLengthOutOfRange) ? Self.rangeError(.profile_error_period_length, UserProfile.periodLengthRange) : nil
            ) { model.setPeriodLength($0) }
            if model.saveFailed {
                ErrorText(text: L10n.string(.profile_save_failed))
            }
            PrimaryButton(text: L10n.string(editing ? .profile_save_edit : .profile_save_onboarding), enabled: !model.saving) {
                Task { await model.save() }
            }
        }
        .task { await model.load() }
        .sheet(isPresented: $picking) {
            LastPeriodPicker(initial: input.lastPeriodStart ?? model.today, today: model.today) { picked in
                picking = false
                model.setLastPeriodStart(picked)
            } onDismiss: {
                picking = false
            }
        }
    }

    /// "… entre 21 y 45 días." with the unit pluralized for the upper bound.
    private static func rangeError(_ key: L10nKey, _ range: ClosedRange<Int>) -> String {
        L10n.format(key, range.lowerBound, L10n.plural(.days_count, range.upperBound))
    }
}

private struct LengthCard: View {
    let label: String
    let help: String
    let value: Int
    let range: ClosedRange<Int>
    let error: String?
    let onChange: (Int) -> Void

    var body: some View {
        SectionCard {
            QuestionTitle(text: label)
            DayStepper(label: label, value: value, range: range, valueText: L10n.plural(.days_count, value), onChange: onChange)
            SupportingText(text: help)
            if let error {
                ErrorText(text: error)
            }
        }
    }
}

/// A date picker limited to today and earlier, in a sheet whose content scrolls at the largest text sizes.
private struct LastPeriodPicker: View {
    let today: LocalDate
    let onPicked: (LocalDate) -> Void
    let onDismiss: () -> Void
    @State private var selection: Date

    init(initial: LocalDate, today: LocalDate, onPicked: @escaping (LocalDate) -> Void, onDismiss: @escaping () -> Void) {
        self.today = today
        self.onPicked = onPicked
        self.onDismiss = onDismiss
        _selection = State(initialValue: L10n.date(min(initial, today)))
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                DatePicker(
                    L10n.string(.profile_last_period_label),
                    selection: $selection,
                    in: ...L10n.date(today),
                    displayedComponents: .date
                )
                .datePickerStyle(.graphical)
                .environment(\.locale, L10n.locale)
                .environment(\.calendar, L10n.calendar)
                .padding(Spacing.md)
            }
            .background(Color.mBackground.ignoresSafeArea())
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L10n.string(.date_picker_cancel), action: onDismiss)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(L10n.string(.date_picker_confirm)) {
                        let parts = L10n.calendar.dateComponents([.year, .month, .day], from: selection)
                        if let year = parts.year, let month = parts.month, let day = parts.day,
                           let picked = LocalDate(year: year, month: month, day: day) {
                            onPicked(min(picked, today))
                        } else {
                            onDismiss()
                        }
                    }
                }
            }
        }
    }
}

// MARK: - Storage recovery

/// Why the storage cannot be opened, which decides the copy and which action comes first.
enum StorageProblem {
    /// The key is gone (or the file cannot be trusted): starting over is the way forward; retrying is still offered.
    case locked
    /// It may pass: retrying comes first; starting over stays available.
    case temporary
}

struct StorageRecoveryScreen: View {
    @State var model: StorageRecoveryModel
    let problem: StorageProblem
    let onRetry: () -> Void
    @State private var confirming = false

    var body: some View {
        let locked = problem == .locked
        let running = model.erase.running
        ScreenScroll {
            ScreenTitle(text: L10n.string(locked ? .recovery_title : .recovery_temporary_title))
            SectionCard {
                BodyText(text: L10n.string(locked ? .recovery_body : .recovery_temporary_body))
                SupportingText(text: L10n.string(.recovery_privacy))
            }
            SupportingText(text: L10n.string(locked ? .recovery_next : .recovery_temporary_next))
            if model.erase.failed {
                ErrorText(text: L10n.string(.erase_failed))
            }
            if locked {
                PrimaryButton(text: L10n.string(.recovery_action), enabled: !running) { confirming = true }
                SecondaryButton(text: L10n.string(.recovery_retry), enabled: !running, action: onRetry)
            } else {
                PrimaryButton(text: L10n.string(.recovery_retry), enabled: !running, action: onRetry)
                SecondaryButton(text: L10n.string(.recovery_action), enabled: !running) { confirming = true }
            }
        }
        .eraseConfirmation(
            isPresented: $confirming,
            title: L10n.string(.recovery_dialog_title),
            body: L10n.string(.recovery_dialog_body),
            confirm: L10n.string(.recovery_dialog_confirm)
        ) {
            model.startOver()
        }
    }
}
