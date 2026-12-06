import SwiftUI

// "Infusiones" (S10, decision D4), mirroring Android `InfusionsScreen.kt`: a static, offline list of everyday hot drinks
// to go with lunch and dinner, grouped by moment and taste, each with a plant drawing and how to prepare it. It carries
// the wellness notice (WEL-1) and never claims an effect on the body.

struct InfusionsScreen: View {
    let onBack: () -> Void

    var body: some View {
        ScreenScroll {
            ScreenTitle(text: L10n.string(.infusions_title), onBack: onBack)
            WellnessNotice()
            BodyText(text: L10n.string(.infusions_note))
            ForEach(InfusionGroupValue.allCases, id: \.self) { group in
                let infusions = InfusionList.items(in: group)
                if !infusions.isEmpty {
                    QuestionTitle(text: InfusionCopy.groupTitle(group))
                    ForEach(infusions) { InfusionCard(infusion: $0) }
                }
            }
            SupportingText(text: L10n.string(.infusions_footer))
        }
        .accessibilityIdentifier("infusions_screen")
    }
}

/// One infusion: the plant drawing (decorative: the name says which plant), its name and taste, and "Cómo prepararla"
/// with the amount, water, temperature, steeping time and the numbered steps.
private struct InfusionCard: View {
    let infusion: InfusionItem

    var body: some View {
        if let name = InfusionCopy.name(infusion.id), let taste = InfusionCopy.taste(infusion.id) {
            SectionCard {
                if let asset = InfusionCopy.illustration(infusion.id) {
                    Image(asset)
                        .renderingMode(.template)
                        .resizable()
                        .aspectRatio(1.5, contentMode: .fit)
                        .frame(maxWidth: .infinity, maxHeight: 120)
                        .foregroundStyle(Color.mPrimary)
                        .accessibilityHidden(true)
                }
                Text(name)
                    .font(.headline)
                    .foregroundStyle(Color.mOnSurface)
                    .fixedSize(horizontal: false, vertical: true)
                BodyText(text: taste)
                Text(L10n.string(.infusions_how_title))
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(Color.mOnSurface)
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityAddTraits(.isHeader)
                BodyText(text: InfusionCopy.amountText(infusion))
                BodyText(text: InfusionCopy.waterText(infusion))
                BodyText(text: InfusionCopy.temperatureText(infusion))
                BodyText(text: InfusionCopy.steepText(infusion))
                ForEach(Array(InfusionCopy.steps(infusion.id).enumerated()), id: \.offset) { index, step in
                    BodyText(text: "\(index + 1). \(step)")
                }
            }
            .accessibilityIdentifier("infusion_\(infusion.id)")
        }
    }
}
