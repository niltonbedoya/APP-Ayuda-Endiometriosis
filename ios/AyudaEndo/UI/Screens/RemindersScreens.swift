import SwiftUI

// "Recordatorios" (S2, S3), a destination reached from Settings and from a reminder notification: today's occurrences
// with "Hecho", the reminders list, "Añadir recordatorio" and "Exportar recordatorios", and the editor in a sheet.
// Fit rules as everywhere (P8-S7): text wraps, the screen scrolls, every control is at least 44 pt, and a state is
// always a word, never a colour alone.

struct RemindersScreen: View {
    @State var model: RemindersModel
    let onBack: () -> Void
    let onOpenExport: () -> Void
    @State private var editing: ReminderEditorModel?

    var body: some View {
        ScreenScroll {
            ScreenTitle(text: L10n.string(.reminders_title), onBack: onBack)
            SupportingText(text: L10n.string(.reminders_intro))
            if model.notificationsDenied {
                NoteRow(text: L10n.string(.reminders_notifications_denied), systemImage: "bell.slash")
            }
            if model.actionFailed {
                ErrorText(text: L10n.string(.reminders_action_failed))
            }
            if model.failed {
                ErrorText(text: L10n.string(.reminders_load_failed))
            } else if model.loaded {
                todayCard
                listCard
            }
            PrimaryButton(text: L10n.string(.reminders_add)) { editing = model.newReminder() }
            SecondaryButton(text: L10n.string(.reminders_export), action: onOpenExport)
        }
        .followsToday { model.refreshToday() }
        .task(id: model.today) { await model.observe() }
        .sheet(item: $editing) { editor in
            ReminderEditorScreen(
                editor: editor,
                onSave: {
                    if await model.save(editor) { editing = nil }
                },
                onDelete: {
                    if await model.delete(editor) { editing = nil }
                },
                onCancel: { editing = nil }
            )
            .interactiveDismissDisabled()
        }
    }

    private var todayCard: some View {
        SectionCard {
            QuestionTitle(text: L10n.string(.reminders_today_title))
            if model.todayItems.isEmpty {
                SupportingText(text: L10n.string(.reminders_today_empty))
            }
            ForEach(model.todayItems) { item in
                TodayRow(item: item, canUndo: model.canUndo(item)) {
                    Task { await model.markDone(item) }
                } onUndo: {
                    Task { await model.undo(item) }
                }
            }
        }
    }

    private var listCard: some View {
        SectionCard {
            QuestionTitle(text: L10n.string(.reminders_list_title))
            if model.reminders.isEmpty {
                SupportingText(text: L10n.string(.reminders_list_empty))
            }
            ForEach(model.reminders) { reminder in
                Button { editing = model.edit(reminder) } label: {
                    HStack(alignment: .center, spacing: Spacing.sm) {
                        VStack(alignment: .leading, spacing: Spacing.xs) {
                            Text(reminder.name)
                                .font(.headline)
                                .foregroundStyle(Color.mOnSurface)
                                .fixedSize(horizontal: false, vertical: true)
                            ForEach(ReminderLabels.summary(reminder), id: \.self) { SupportingText(text: $0) }
                        }
                        Spacer(minLength: 0)
                        Image(systemName: "chevron.forward")
                            .foregroundStyle(Color.mOnSurfaceVariant)
                            .accessibilityHidden(true)
                    }
                    .padding(.vertical, Spacing.xs)
                    .frame(maxWidth: .infinity, minHeight: Targets.minimum, alignment: .leading)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityElement(children: .combine)
                .accessibilityHint(L10n.format(.reminders_edit_description, reminder.name))
            }
        }
    }
}

/// One occurrence of today: its name and time, then "Hecho", or the marked time and "Deshacer" while it can be undone.
private struct TodayRow: View {
    let item: ReminderDayItem
    let canUndo: Bool
    let onDone: () -> Void
    let onUndo: () -> Void

    var body: some View {
        let time = SharedRules.reminderTimeLabel(item.occurrence.minute)
        VStack(alignment: .leading, spacing: Spacing.sm) {
            VStack(alignment: .leading, spacing: Spacing.xs) {
                Text(item.occurrence.name)
                    .font(.headline)
                    .foregroundStyle(Color.mOnSurface)
                    .fixedSize(horizontal: false, vertical: true)
                SupportingText(text: time)
            }
            .accessibilityElement(children: .combine)
            if let entry = item.entry {
                NoteRow(text: L10n.format(.reminders_done_at, SharedRules.reminderTimeLabel(entry.markedMinute)), systemImage: "checkmark.circle.fill")
                if canUndo {
                    TextAction(text: L10n.string(.reminders_undo), action: onUndo)
                        .accessibilityLabel(L10n.format(.reminders_undo_description, item.occurrence.name, time))
                }
            } else {
                SecondaryButton(text: L10n.string(.reminders_done), action: onDone)
                    .accessibilityLabel(L10n.format(.reminders_done_description, item.occurrence.name, time))
            }
        }
        .padding(.vertical, Spacing.xs)
    }
}

/// The editor in a sheet: name with its counter, the times, the seven days, the alert, then save, delete and cancel.
struct ReminderEditorScreen: View {
    @State var editor: ReminderEditorModel
    let onSave: @MainActor () async -> Void
    let onDelete: @MainActor () async -> Void
    let onCancel: () -> Void
    @State private var working = false
    @State private var confirmDelete = false

    var body: some View {
        ScreenScroll {
            ScreenTitle(text: L10n.string(editor.isNew ? .reminders_editor_new_title : .reminders_editor_edit_title))
            SectionCard {
                QuestionTitle(text: L10n.string(.reminders_name_label))
                TextField(
                    L10n.string(.reminders_name_placeholder),
                    text: Binding(get: { editor.name }, set: { editor.setName($0) })
                )
                .font(.body)
                .textInputAutocapitalization(.sentences)
                .padding(Spacing.md)
                .frame(minHeight: Targets.minimum)
                .overlay(RoundedRectangle(cornerRadius: Shapes.control).strokeBorder(Color.mOutline, lineWidth: 1))
                .accessibilityLabel(L10n.string(.reminders_name_label))
                SupportingText(text: L10n.format(.reminders_name_counter, editor.nameLength, editor.nameMaxLength))
            }
            SectionCard {
                QuestionTitle(text: L10n.string(.reminders_times_label))
                ForEach(Array(editor.times.enumerated()), id: \.offset) { index, minute in
                    HStack(spacing: Spacing.sm) {
                        DatePicker(
                            L10n.format(.reminders_time_label, index + 1),
                            selection: Binding(
                                get: { ReminderLabels.date(minute: minute) },
                                set: { editor.setTime(at: index, minute: ReminderLabels.minute(of: $0)) }
                            ),
                            displayedComponents: .hourAndMinute
                        )
                        .environment(\.locale, L10n.locale)
                        .frame(minHeight: Targets.minimum)
                        if editor.canRemoveTime {
                            Button { editor.removeTime(at: index) } label: {
                                Image(systemName: "minus.circle")
                                    .font(.title3)
                                    .frame(minWidth: Targets.minimum, minHeight: Targets.minimum)
                                    .contentShape(Rectangle())
                            }
                            .foregroundStyle(Color.mPrimary)
                            .accessibilityLabel(L10n.format(.reminders_remove_time, SharedRules.reminderTimeLabel(minute)))
                        }
                    }
                }
                TextAction(text: L10n.string(.reminders_add_time)) { editor.addTime() }
            }
            SectionCard {
                QuestionTitle(text: L10n.string(.reminders_days_label))
                DayToggles(selected: editor.days) { editor.toggleDay($0) }
            }
            SectionCard {
                QuestionTitle(text: L10n.string(.reminders_alert_label))
                ChoiceChips(
                    options: AlertOffsetValue.allCases.map { ChoiceOption(value: $0, label: ReminderLabels.alert($0)) },
                    selected: editor.alertOffset
                ) { editor.alertOffset = $0 }
            }
            ForEach(editor.errors, id: \.self) { error in
                ErrorText(text: ReminderLabels.error(error, maxLength: editor.nameMaxLength))
            }
            PrimaryButton(text: L10n.string(.reminders_save), enabled: !working) {
                run(onSave)
            }
            if !editor.isNew {
                TextAction(text: L10n.string(.reminders_delete), role: .destructive) { confirmDelete = true }
                    .disabled(working)
            }
            SecondaryButton(text: L10n.string(.reminders_cancel), enabled: !working, action: onCancel)
        }
        .eraseConfirmation(
            isPresented: $confirmDelete,
            title: L10n.string(.reminders_delete_title),
            body: L10n.string(.reminders_delete_body),
            confirm: L10n.string(.reminders_delete_confirm)
        ) {
            run(onDelete)
        }
    }

    private func run(_ action: @escaping @MainActor () async -> Void) {
        guard !working else { return }
        working = true
        Task {
            await action()
            working = false
        }
    }
}

/// The seven weekday toggles, Monday first ("L M X J V S D"); VoiceOver reads the full day name and "selected".
private struct DayToggles: View {
    let selected: Set<Int>
    let onToggle: (Int) -> Void

    var body: some View {
        FlowLayout(spacing: Spacing.sm) {
            ForEach(1...7, id: \.self) { day in
                let isOn = selected.contains(day)
                Button { onToggle(day) } label: {
                    Text(ReminderLabels.shortDay(day))
                        .font(.headline)
                        .frame(minWidth: Targets.minimum, minHeight: Targets.minimum)
                        .foregroundStyle(isOn ? Color.mOnPrimary : Color.mOnSurface)
                        .background(isOn ? Color.mPrimary : Color.mSurface, in: Circle())
                        .overlay(Circle().strokeBorder(isOn ? Color.mPrimary : Color.mOutline, lineWidth: isOn ? 2 : 1))
                        .contentShape(Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(ReminderLabels.fullDay(day))
                .accessibilityAddTraits(isOn ? [.isSelected] : [])
            }
        }
    }
}

/// The words the reminder screens show, from the string catalog.
@MainActor
enum ReminderLabels {
    static func shortDay(_ day: Int) -> String {
        let keys: [L10nKey] = [.reminders_day_short_1, .reminders_day_short_2, .reminders_day_short_3, .reminders_day_short_4,
                               .reminders_day_short_5, .reminders_day_short_6, .reminders_day_short_7]
        return (1...7).contains(day) ? L10n.string(keys[day - 1]) : ""
    }

    static func fullDay(_ day: Int) -> String {
        let keys: [L10nKey] = [.reminders_day_full_1, .reminders_day_full_2, .reminders_day_full_3, .reminders_day_full_4,
                               .reminders_day_full_5, .reminders_day_full_6, .reminders_day_full_7]
        return (1...7).contains(day) ? L10n.string(keys[day - 1]) : ""
    }

    static func alert(_ offset: AlertOffsetValue) -> String {
        switch offset {
        case .atTime: return L10n.string(.reminders_alert_at_time)
        case .min5: return L10n.string(.reminders_alert_min_5)
        case .min10: return L10n.string(.reminders_alert_min_10)
        case .min15: return L10n.string(.reminders_alert_min_15)
        case .min30: return L10n.string(.reminders_alert_min_30)
        case .min60: return L10n.string(.reminders_alert_min_60)
        }
    }

    static func error(_ error: ReminderErrorValue, maxLength: Int) -> String {
        switch error {
        case .nameRequired: return L10n.string(.reminders_error_name_required)
        case .nameTooLong: return L10n.format(.reminders_error_name_too_long, maxLength)
        case .noTimes: return L10n.string(.reminders_error_no_times)
        case .timeOutOfRange: return L10n.string(.reminders_error_time_out_of_range)
        case .noDays: return L10n.string(.reminders_error_no_days)
        case .dayOutOfRange: return L10n.string(.reminders_error_day_out_of_range)
        }
    }

    /// The list lines under a reminder's name: its times, its days and its alert.
    static func summary(_ reminder: ReminderValue) -> [String] {
        let times = reminder.times.map(SharedRules.reminderTimeLabel).joined(separator: ", ")
        let days = Set(reminder.days) == Set(1...7)
            ? L10n.string(.reminders_every_day)
            : reminder.days.map(fullDay).joined(separator: ", ")
        return [
            L10n.format(.reminders_item_times, times),
            L10n.format(.reminders_item_days, days),
            L10n.format(.reminders_item_alert, alert(reminder.alertOffset)),
        ]
    }

    /// A minute of the day as a time today in the device calendar, for the time picker.
    static func date(minute: Int) -> Date {
        Calendar.current.date(bySettingHour: minute / 60, minute: minute % 60, second: 0, of: Date()) ?? Date()
    }

    static func minute(of date: Date) -> Int {
        let parts = Calendar.current.dateComponents([.hour, .minute], from: date)
        return (parts.hour ?? 0) * 60 + (parts.minute ?? 0)
    }
}
