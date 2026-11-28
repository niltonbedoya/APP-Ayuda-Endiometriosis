import SwiftUI
import UIKit

// "Guía" (P7-S6), mirroring Android `GuideScreens.kt`: a destination reached from Home and Settings, never a tab.
// Everything shown is curated content from the bundled file; nothing is generated and nothing is sent.

struct GuideScreen: View {
    @State var model: GuideModel
    let onBack: () -> Void
    let onOpenArticle: (String) -> Void
    let onOpenSheet: (String) -> Void

    var body: some View {
        ScreenScroll {
            ScreenTitle(text: L10n.string(.guide_title), onBack: onBack)
            SupportingText(text: L10n.string(.guide_intro))
            TextField(L10n.string(.guide_search_label), text: $model.query)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .submitLabel(.search)
                .font(.body)
                .padding(Spacing.md)
                .frame(minHeight: Targets.minimum)
                .background(Color.mSurface, in: RoundedRectangle(cornerRadius: Shapes.control))
                .overlay(RoundedRectangle(cornerRadius: Shapes.control).strokeBorder(Color.mOutline, lineWidth: 1))
                .accessibilityLabel(L10n.string(.guide_search_cd))
            SupportingText(text: L10n.string(.guide_search_note))
            if !model.loading {
                if model.failed || model.result == nil {
                    CalmText(text: L10n.string(.guide_unavailable))
                } else if let result = model.result, result.isEmpty {
                    CalmText(text: L10n.string(.guide_no_results))
                } else if let result = model.result {
                    results(result)
                }
            }
            NotMedicalNote()
        }
        .task(id: model.query) { await model.search() }
    }

    @ViewBuilder private func results(_ result: GuideSearchResult) -> some View {
        if !result.articles.isEmpty {
            QuestionTitle(text: L10n.string(.guide_articles))
            ForEach(result.articles) { article in
                GuideItemCard(title: article.title, draft: article.draft, onOpen: { onOpenArticle(article.id) }) {
                    SupportingText(text: article.summary)
                }
            }
        }
        if !result.sheets.isEmpty {
            QuestionTitle(text: L10n.string(.guide_supplements))
            ForEach(result.sheets) { sheet in
                GuideItemCard(title: sheet.compound, draft: sheet.draft, onOpen: { onOpenSheet(sheet.id) }) {
                    Text(Labels.evidence(sheet.evidence))
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(Color.mOnSurfaceVariant)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
        }
    }
}

/// One list entry: the whole card is the touch target (at least 44 pt) and VoiceOver reads it as one item.
private struct GuideItemCard<Details: View>: View {
    let title: String
    let draft: Bool
    let onOpen: () -> Void
    @ViewBuilder var details: () -> Details

    var body: some View {
        Button(action: onOpen) {
            HStack(alignment: .center, spacing: Spacing.sm) {
                VStack(alignment: .leading, spacing: Spacing.xs) {
                    Text(title)
                        .font(.headline)
                        .foregroundStyle(Color.mOnSurface)
                        .fixedSize(horizontal: false, vertical: true)
                    details()
                    if draft { DraftLabel() }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                Image(systemName: "chevron.forward")
                    .foregroundStyle(Color.mOnSurfaceVariant)
                    .accessibilityHidden(true)
            }
            .padding(Spacing.md)
            .frame(maxWidth: .infinity, minHeight: Targets.minimum, alignment: .leading)
            .background(Color.mSurface, in: RoundedRectangle(cornerRadius: Shapes.control))
            .overlay(RoundedRectangle(cornerRadius: Shapes.control).strokeBorder(Color.mOutlineVariant, lineWidth: 1))
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isButton)
    }
}

/// P7-S2: a DRAFT item always says so, in words, in the list and on its detail.
private struct DraftLabel: View {
    var body: some View {
        Text(L10n.string(.guide_draft_label))
            .font(.subheadline.weight(.medium))
            .foregroundStyle(Color.mOnSurface)
            .padding(.horizontal, Spacing.sm)
            .padding(.vertical, Spacing.xs)
            .overlay(RoundedRectangle(cornerRadius: 8).strokeBorder(Color.mOutline, lineWidth: 1))
            .accessibilityLabel(L10n.string(.guide_draft_cd))
    }
}

/// A calm status line, announced when it appears (Android: polite live region).
private struct CalmText: View {
    let text: String

    var body: some View {
        Text(text)
            .font(.body)
            .foregroundStyle(Color.mOnBackground)
            .fixedSize(horizontal: false, vertical: true)
            .onAppear { UIAccessibility.post(notification: .announcement, argument: text) }
    }
}

private struct NotMedicalNote: View {
    var body: some View {
        SupportingText(text: L10n.string(.guide_not_medical_device))
    }
}

private struct DetailHeading: View {
    let text: String

    var body: some View {
        Text(text)
            .font(.title2.weight(.semibold))
            .foregroundStyle(Color.mOnBackground)
            .fixedSize(horizontal: false, vertical: true)
            .accessibilityAddTraits(.isHeader)
    }
}

/// A supplement sheet: SAF-5 profile notes first, then the evidence level in words, what is known, absorption notes,
/// the warnings as a list, the mandatory disclaimer and the sources. SAF-6: curated text only, never a composed dose.
struct GuideSheetScreen: View {
    @State var model: GuideSheetModel
    let onBack: () -> Void

    var body: some View {
        ScreenScroll {
            ScreenTitle(text: L10n.string(.guide_title), onBack: onBack)
            if !model.loading {
                if let sheet = model.sheet {
                    DetailHeading(text: sheet.compound)
                    if sheet.draft { DraftLabel() }
                    if !model.profileNotes.isEmpty { ProfileNotes(notes: model.profileNotes) }
                    Text(Labels.evidence(sheet.evidence))
                        .font(.headline)
                        .foregroundStyle(Color.mOnBackground)
                        .fixedSize(horizontal: false, vertical: true)
                    QuestionTitle(text: L10n.string(.guide_sheet_target))
                    BodyText(text: sheet.biologicalTarget)
                    QuestionTitle(text: L10n.string(.guide_sheet_bioavailability))
                    BodyText(text: sheet.bioavailability)
                    QuestionTitle(text: L10n.string(.guide_sheet_warnings))
                    VStack(alignment: .leading, spacing: Spacing.sm) {
                        ForEach(Array(sheet.warnings.enumerated()), id: \.offset) { _, warning in
                            HStack(alignment: .firstTextBaseline, spacing: Spacing.sm) {
                                Text(verbatim: "•").accessibilityHidden(true)
                                BodyText(text: warning)
                            }
                        }
                    }
                    QuestionTitle(text: L10n.string(.guide_sheet_disclaimer))
                    BodyText(text: sheet.mandatoryDisclaimer)
                    SourcesList(sources: sheet.sources)
                    NotMedicalNote()
                } else {
                    CalmText(text: L10n.string(.guide_unavailable))
                }
            }
        }
        .task { await model.observe() }
    }
}

/// SAF-5: one sentence per matching profile topic, highlighted with a heavier outline and a heading (never color alone).
private struct ProfileNotes: View {
    let notes: [DisclaimerValue]

    var body: some View {
        VStack(alignment: .leading, spacing: Spacing.sm) {
            QuestionTitle(text: L10n.string(.guide_profile_notes_title))
            ForEach(notes.compactMap(Self.text), id: \.self) { BodyText(text: $0) }
        }
        .padding(Spacing.md)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.mSurface, in: RoundedRectangle(cornerRadius: Shapes.card))
        .overlay(RoundedRectangle(cornerRadius: Shapes.card).strokeBorder(Color.mPrimary, lineWidth: 2))
    }

    static func text(_ disclaimer: DisclaimerValue) -> String? {
        switch disclaimer {
        case .pregnancy: return L10n.string(.guide_profile_note_pregnancy)
        case .breastfeeding: return L10n.string(.guide_profile_note_breastfeeding)
        case .anticoagulants: return L10n.string(.guide_profile_note_anticoagulants)
        // Every sheet carries its own mandatory disclaimer.
        case .generalNotMedicalAdvice: return nil
        }
    }
}

/// An article: title, summary, paragraphs and sources. Information only: it opens nothing, not even the emergency flow.
struct GuideArticleScreen: View {
    @State var model: GuideArticleModel
    let onBack: () -> Void

    var body: some View {
        ScreenScroll {
            ScreenTitle(text: L10n.string(.guide_title), onBack: onBack)
            if !model.loading {
                if let article = model.article {
                    DetailHeading(text: article.title)
                    if article.draft { DraftLabel() }
                    Text(article.summary)
                        .font(.headline)
                        .foregroundStyle(Color.mOnBackground)
                        .fixedSize(horizontal: false, vertical: true)
                    ForEach(Array(article.paragraphs.enumerated()), id: \.offset) { _, paragraph in
                        BodyText(text: paragraph)
                    }
                    SourcesList(sources: article.sources)
                    NotMedicalNote()
                } else {
                    CalmText(text: L10n.string(.guide_unavailable))
                }
            }
        }
        .task { await model.load() }
    }
}

/// Title, publisher and year; the URL is visible text only and opens nothing.
private struct SourcesList: View {
    let sources: [GuideSource]

    var body: some View {
        QuestionTitle(text: L10n.string(.guide_sources))
        ForEach(Array(sources.enumerated()), id: \.offset) { _, source in
            VStack(alignment: .leading, spacing: Spacing.xs) {
                BodyText(text: source.title)
                SupportingText(text: L10n.format(.guide_source_meta, source.publisher, source.year))
                if let url = source.url {
                    // Plain text on purpose: `Text(verbatim:)` never turns it into a link.
                    Text(verbatim: url)
                        .font(.subheadline)
                        .foregroundStyle(Color.mOnSurfaceVariant)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
        }
    }
}
