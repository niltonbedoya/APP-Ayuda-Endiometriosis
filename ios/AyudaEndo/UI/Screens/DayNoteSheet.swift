import SwiftUI

// The bottom sheet where the user reads, writes, edits and deletes the quick note of one date (S4), mirroring Android
// `DayNoteSheet.kt`. Shown while the model has a date. The title is the long date; the field counts the 500 characters;
// a note over the limit cannot be saved; "Borrar nota" appears only when the day already has one.

struct DayNoteSheet: View {
    let model: DayNoteModel

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: Spacing.md) {
                    if let date = model.date {
                        Text(L10n.longDate(date))
                            .font(.title2.weight(.semibold))
                            .foregroundStyle(Color.mOnSurface)
                            .fixedSize(horizontal: false, vertical: true)
                            .accessibilityAddTraits(.isHeader)
                    }
                    SupportingText(text: L10n.string(.day_note_field_label))
                    TextField(
                        L10n.string(.day_note_placeholder),
                        text: Binding(get: { model.draft }, set: { model.setDraft($0) }),
                        axis: .vertical
                    )
                    .lineLimit(3...8)
                    .font(.body)
                    .textInputAutocapitalization(.sentences)
                    .disabled(model.loading)
                    .padding(Spacing.md)
                    .frame(minHeight: Targets.minimum, alignment: .topLeading)
                    .overlay(RoundedRectangle(cornerRadius: Shapes.control).strokeBorder(model.tooLong ? Color.mError : Color.mOutline, lineWidth: 1))
                    .accessibilityLabel(L10n.string(.day_note_field_label))
                    if model.tooLong {
                        Text(L10n.format(.day_note_too_long, SharedRules.dayNoteMaxLength))
                            .font(.subheadline)
                            .foregroundStyle(Color.mError)
                            .fixedSize(horizontal: false, vertical: true)
                    } else {
                        SupportingText(text: L10n.format(.day_note_counter, model.length, SharedRules.dayNoteMaxLength))
                    }
                    SupportingText(text: L10n.string(.day_note_privacy))
                    if model.failed {
                        Text(L10n.string(.day_note_failed))
                            .font(.subheadline)
                            .foregroundStyle(Color.mError)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    PrimaryButton(text: L10n.string(.day_note_save), enabled: !model.loading && !model.tooLong) {
                        Task { await model.save() }
                    }
                    if model.hasSaved {
                        SecondaryButton(text: L10n.string(.day_note_delete)) {
                            Task { await model.delete() }
                        }
                    }
                    Button { model.close() } label: {
                        Text(L10n.string(.day_note_close))
                            .font(.headline)
                            .multilineTextAlignment(.center)
                            .fixedSize(horizontal: false, vertical: true)
                            .frame(maxWidth: .infinity, minHeight: Targets.minimum)
                            .contentShape(Rectangle())
                    }
                    .foregroundStyle(Color.mPrimary)
                }
                .padding(.horizontal, Spacing.md)
                .padding(.vertical, Spacing.lg)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .scrollDismissesKeyboard(.interactively)
            .background(Color.mBackground.ignoresSafeArea())
        }
        .presentationDetents([.medium, .large])
    }
}

extension View {
    /// Presents [model] as a sheet while it has a date; dismissing it (swipe down) discards the draft.
    func dayNoteSheet(_ model: DayNoteModel) -> some View {
        sheet(isPresented: Binding(get: { model.isOpen }, set: { if !$0 { model.close() } })) {
            DayNoteSheet(model: model)
        }
    }
}
