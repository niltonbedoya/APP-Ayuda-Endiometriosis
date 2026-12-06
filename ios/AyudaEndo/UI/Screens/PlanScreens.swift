import PhotosUI
import SwiftUI
import UIKit

// "Comida" and "Movimiento", mirroring Android `NutritionScreen.kt` and `MovementScreen.kt`. Everything shown is
// device copy or validated data; server or model text is never shown raw.

// MARK: - Nutrition

/// The weekly menu (P5-S1), its grocery list derived on the device (WEL-3), proposals the user accepts or discards
/// (HITL) and the one-meal replacement (P5-S3).
struct NutritionScreen: View {
    @State var model: NutritionModel
    /// Opens the offline "Infusiones" section (S10).
    var onOpenInfusions: () -> Void = {}
    let onOpenSettings: () -> Void

    var body: some View {
        ScreenScroll {
            ScreenTitle(text: L10n.string(.nutrition_title), onOpenSettings: onOpenSettings)
            WellnessNotice()
            InfusionsEntryCard(onOpen: onOpenInfusions)
            if !model.loading {
                content
            }
        }
        .task { await model.observe() }
        .sheet(isPresented: Binding(get: { editorMeal != nil }, set: { if !$0 { model.closeEditor() } })) {
            if let editor = model.editor, let meal = editorMeal {
                MealSheet(model: model, editor: editor, meal: meal)
            }
        }
    }

    private var editorMeal: MealView? {
        guard let editor = model.editor else { return nil }
        return model.active?.meal(dayIndex: editor.target.dayIndex, mealIndex: editor.target.mealIndex)
    }

    @ViewBuilder private var content: some View {
        if let failure = model.failure {
            noticeCard(text: NutritionCopy.failure(failure), button: L10n.string(.nutrition_retry)) { Task { await model.retry() } }
        }
        if model.saveFailed {
            noticeCard(text: L10n.string(.nutrition_failure_save), button: L10n.string(.nutrition_retry)) { Task { await model.retry() } }
        }
        if model.replaceUnchanged {
            noticeCard(text: L10n.string(.nutrition_unchanged), button: L10n.string(.nutrition_dismiss)) { model.dismissNotice() }
        }
        if let work = model.working {
            SectionCard {
                HStack(spacing: Spacing.sm) {
                    Image(systemName: "fork.knife").foregroundStyle(Color.mPrimary).accessibilityHidden(true)
                    BodyText(text: L10n.string(work == .generating ? .nutrition_working_plan : .nutrition_working_replace))
                }
                .accessibilityElement(children: .combine)
            }
        }
        if let proposal = model.proposal {
            proposalSection(proposal)
        } else if let active = model.active {
            activeSection(active)
            generateCard(again: true)
        } else {
            generateCard(again: false)
        }
    }

    private func noticeCard(text: String, button: String, action: @escaping () -> Void) -> some View {
        SectionCard {
            BodyText(text: text)
            SecondaryButton(text: button, action: action)
        }
        .onAppear { UIAccessibility.post(notification: .announcement, argument: text) }
    }

    private func generateCard(again: Bool) -> some View {
        SectionCard {
            SectionHeading(text: L10n.string(again ? .nutrition_generate_again_title : .nutrition_intro_title))
            SupportingText(text: L10n.string(again ? .nutrition_generate_again_hint : .nutrition_intro_body))
            SupportingText(text: L10n.string(.nutrition_privacy))
            CheckboxRow(text: L10n.string(.nutrition_batch), checked: model.batchCooking) { model.batchCooking = $0 }
            SupportingText(text: L10n.string(.nutrition_batch_hint))
            PrimaryButton(text: L10n.string(again ? .nutrition_generate_again : .nutrition_generate), enabled: model.working == nil) {
                Task { await model.generate() }
            }
        }
    }

    private func proposalSection(_ proposal: MenuPlanView) -> some View {
        let changed = model.proposalChanged
        // A replacement only changes one day: show that day, the rest is unchanged by construction.
        let days = changed.map { target in proposal.days.filter { $0.dayIndex == target.dayIndex } } ?? proposal.days
        return VStack(alignment: .leading, spacing: Spacing.md) {
            SectionHeading(text: L10n.string(.nutrition_proposal_title))
            SupportingText(text: L10n.string(changed == nil ? .nutrition_proposal_body : .nutrition_replace_proposal_body))
            ForEach(days) { day in DayCard(day: day, highlighted: changed, onMeal: nil) }
            SeasonalityCard(notes: proposal.seasonality)
            PrimaryButton(text: L10n.string(.nutrition_accept)) { Task { await model.accept() } }
            SecondaryButton(text: L10n.string(changed == nil ? .nutrition_discard : .nutrition_keep_current)) { model.discard() }
        }
    }

    private func activeSection(_ plan: MenuPlanView) -> some View {
        VStack(alignment: .leading, spacing: Spacing.md) {
            SectionHeading(text: L10n.string(.nutrition_active_title))
            SupportingText(text: L10n.string(.nutrition_active_hint))
            ForEach(plan.days) { day in DayCard(day: day, highlighted: nil) { model.openMeal($0) } }
            SeasonalityCard(notes: plan.seasonality)
            GroceryCard(lines: plan.grocery) { line, checked in Task { await model.setChecked(line, checked: checked) } }
        }
    }
}

/// S10 (Android `InfusionsEntryCard`): the way into the offline "Infusiones" section. Always shown, with or without a
/// menu, because the section is static copy and needs no connection. At least 44 pt tall; the drawing is decorative.
private struct InfusionsEntryCard: View {
    let onOpen: () -> Void

    var body: some View {
        Button(action: onOpen) {
            SectionCard {
                HStack(spacing: Spacing.md) {
                    if let name = InfusionCopy.illustration("chamomile") {
                        Image(name)
                            .renderingMode(.template)
                            .resizable()
                            .aspectRatio(1.5, contentMode: .fit)
                            .frame(width: 72)
                            .foregroundStyle(Color.mPrimary)
                            .accessibilityHidden(true)
                    }
                    VStack(alignment: .leading, spacing: Spacing.xs) {
                        Text(L10n.string(.infusions_title))
                            .font(.headline)
                            .foregroundStyle(Color.mOnSurface)
                            .fixedSize(horizontal: false, vertical: true)
                        SupportingText(text: L10n.string(.infusions_note))
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    Image(systemName: "chevron.forward")
                        .foregroundStyle(Color.mOnSurfaceVariant)
                        .accessibilityHidden(true)
                }
                .frame(minHeight: Targets.minimum)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("nutrition_infusions")
    }
}

private struct SectionHeading: View {
    let text: String

    var body: some View {
        Text(text)
            .font(.title3.weight(.semibold))
            .foregroundStyle(Color.mOnBackground)
            .fixedSize(horizontal: false, vertical: true)
            .accessibilityAddTraits(.isHeader)
    }
}

private struct DayCard: View {
    let day: MenuDayView
    let highlighted: MealTarget?
    let onMeal: ((MealTarget) -> Void)?

    var body: some View {
        SectionCard {
            Text(L10n.format(.nutrition_day, day.dayIndex))
                .font(.headline)
                .foregroundStyle(Color.mOnSurface)
                .accessibilityAddTraits(.isHeader)
            if day.batchCooking {
                InfoChip(systemImage: "fork.knife", text: L10n.string(.nutrition_day_batch))
            }
            if !day.enabled {
                SupportingText(text: L10n.string(.nutrition_day_disabled))
            }
            ForEach(Array(day.meals.enumerated()), id: \.offset) { index, meal in
                let target = MealTarget(dayIndex: day.dayIndex, mealIndex: index)
                MealCard(meal: meal, highlighted: highlighted == target, onOpen: opener(target))
            }
        }
    }

    private func opener(_ target: MealTarget) -> (() -> Void)? {
        guard let onMeal else { return nil }
        return { onMeal(target) }
    }
}

/// A meal; on the active plan it opens the meal sheet. The new meal of a replacement is marked by icon + word.
private struct MealCard: View {
    let meal: MealView
    let highlighted: Bool
    let onOpen: (() -> Void)?

    var body: some View {
        let content = VStack(alignment: .leading, spacing: Spacing.xs) {
            if highlighted {
                Label(L10n.string(.nutrition_changed), systemImage: "star.fill")
                    .font(.subheadline.weight(.semibold))
            }
            if let slot = meal.slot {
                Text(L10n.string(NutritionCopy.slotKey(slot)))
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(Color.mPrimary)
            }
            Text(meal.name)
                .font(.headline)
                .fixedSize(horizontal: false, vertical: true)
            Text(L10n.format(.nutrition_ingredients, meal.ingredients.map(\.name).joined(separator: ", ")))
                .font(.subheadline)
                .fixedSize(horizontal: false, vertical: true)
            if let tags = meal.tags {
                DigestiveChips(tags: tags)
            }
        }
        .foregroundStyle(highlighted ? Color.mOnPrimaryContainer : Color.mOnSurface)
        .padding(Spacing.md)
        .frame(maxWidth: .infinity, minHeight: Targets.minimum, alignment: .leading)
        .background(highlighted ? Color.mPrimaryContainer : Color.mSurface, in: RoundedRectangle(cornerRadius: Shapes.control))
        .overlay(
            RoundedRectangle(cornerRadius: Shapes.control)
                .strokeBorder(highlighted ? Color.mPrimary : Color.mOutlineVariant, lineWidth: highlighted ? 2 : 1)
        )
        if let onOpen {
            Button(action: onOpen) { content.contentShape(Rectangle()) }
                .buttonStyle(.plain)
                .accessibilityHint(L10n.string(.nutrition_meal_open))
        } else {
            content.accessibilityElement(children: .combine)
        }
    }
}

/// Digestive-tolerance tags as icon + word (never color alone). Informational: they never block a meal.
private struct DigestiveChips: View {
    let tags: DigestiveTagsView

    var body: some View {
        FlowLayout(spacing: Spacing.xs) {
            ForEach(Array(NutritionCopy.tags(tags).enumerated()), id: \.offset) { _, tag in
                InfoChip(systemImage: tag.free ? "checkmark" : "circle.fill", text: tag.text)
            }
        }
    }
}

/// A small, non-interactive label chip; the text wraps instead of clipping at large sizes.
private struct InfoChip: View {
    let systemImage: String
    let text: String

    var body: some View {
        HStack(spacing: Spacing.xs) {
            Image(systemName: systemImage)
                .font(.caption2.weight(.bold))
                .accessibilityHidden(true)
            Text(text)
                .font(.caption)
                .fixedSize(horizontal: false, vertical: true)
        }
        .foregroundStyle(Color.mOnSecondaryContainer)
        .padding(.horizontal, Spacing.sm)
        .padding(.vertical, Spacing.xs)
        .background(Color.mSecondaryContainer, in: RoundedRectangle(cornerRadius: 8))
    }
}

private struct SeasonalityCard: View {
    let notes: [String]

    var body: some View {
        if !notes.isEmpty {
            SectionCard {
                Text(L10n.string(.nutrition_seasonality_title))
                    .font(.headline)
                    .foregroundStyle(Color.mOnSurface)
                    .accessibilityAddTraits(.isHeader)
                ForEach(Array(notes.enumerated()), id: \.offset) { _, note in SupportingText(text: note) }
            }
        }
    }
}

/// WEL-3: [lines] is the list the device derived from the enabled days; ticking a line persists it.
private struct GroceryCard: View {
    let lines: [GroceryLineView]
    let onChecked: (GroceryLineView, Bool) -> Void

    var body: some View {
        SectionCard {
            Text(L10n.string(.nutrition_grocery_title))
                .font(.headline)
                .foregroundStyle(Color.mOnSurface)
                .accessibilityAddTraits(.isHeader)
            SupportingText(text: L10n.string(.nutrition_grocery_hint))
            ForEach(groups, id: \.category) { group in
                Text(NutritionCopy.category(group.category))
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(Color.mOnSurface)
                    .padding(.top, Spacing.sm)
                    .accessibilityAddTraits(.isHeader)
                ForEach(group.lines) { line in
                    CheckboxRow(
                        text: L10n.format(.nutrition_grocery_line, line.displayName, NutritionCopy.quantity(line.quantity, line.unit)),
                        checked: line.checked
                    ) { onChecked(line, $0) }
                }
            }
        }
    }

    private var groups: [GroceryGroup] { GroceryGroup.grouping(lines) }
}

struct GroceryGroup: Equatable, Identifiable {
    let category: GroceryCategoryValue
    let lines: [GroceryLineView]
    var id: GroceryCategoryValue { category }

    /// Kotlin `groupBy`: categories in order of first appearance, lines in list order.
    static func grouping(_ lines: [GroceryLineView]) -> [GroceryGroup] {
        var order: [GroceryCategoryValue] = []
        var byCategory: [GroceryCategoryValue: [GroceryLineView]] = [:]
        for line in lines {
            if byCategory[line.category] == nil { order.append(line.category) }
            byCategory[line.category, default: []].append(line)
        }
        return order.map { GroceryGroup(category: $0, lines: byCategory[$0] ?? []) }
    }
}

/// Tap a meal (1), "Cambiar este plato" (2), type one message, "Enviar" (3). The body scrolls, so it never clips at
/// the largest text sizes; the message field takes focus by itself.
private struct MealSheet: View {
    let model: NutritionModel
    let editor: MealEditor
    let meal: MealView
    @FocusState private var focused: Bool

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: Spacing.sm) {
                    Text(meal.name)
                        .font(.title3.weight(.semibold))
                        .fixedSize(horizontal: false, vertical: true)
                        .accessibilityAddTraits(.isHeader)
                    if !editor.writing {
                        ForEach(Array(meal.ingredients.enumerated()), id: \.offset) { _, ingredient in
                            SupportingText(text: L10n.format(.nutrition_grocery_line, ingredient.name, NutritionCopy.quantity(ingredient.quantity, ingredient.unit)))
                        }
                        if let tags = meal.tags {
                            DigestiveChips(tags: tags)
                        }
                        PrimaryButton(text: L10n.string(.nutrition_change_meal)) { model.startReplace() }
                    } else {
                        BodyText(text: L10n.string(.nutrition_message_label))
                        TextField(
                            L10n.string(.nutrition_message_placeholder),
                            text: Binding(get: { model.editor?.message ?? "" }, set: { model.setMessage($0) }),
                            axis: .vertical
                        )
                        .lineLimit(2...5)
                        .textInputAutocapitalization(.sentences)
                        .focused($focused)
                        .padding(Spacing.md)
                        .frame(minHeight: Targets.minimum)
                        .background(Color.mSurface, in: RoundedRectangle(cornerRadius: Shapes.control))
                        .overlay(RoundedRectangle(cornerRadius: Shapes.control).strokeBorder(Color.mOutline, lineWidth: 1))
                        .accessibilityLabel(L10n.string(.nutrition_message_label))
                        .onAppear { focused = true }
                        PrimaryButton(text: L10n.string(.nutrition_send), enabled: model.canSend && model.working == nil) {
                            Task { await model.sendReplace() }
                        }
                    }
                    SecondaryButton(text: L10n.string(editor.writing ? .nutrition_cancel : .nutrition_close)) { model.closeEditor() }
                }
                .foregroundStyle(Color.mOnSurface)
                .padding(Spacing.md)
            }
            .background(Color.mBackground.ignoresSafeArea())
        }
        .presentationDetents([.medium, .large])
    }
}

// MARK: - Movement

/// "Movimiento" (P6-S5): the day's session, built on the device from the catalog for the modality the shared rule
/// picks (WEL-2), an optional personalization the client gate checks, and a set timer.
struct MovementScreen: View {
    @State var model: MovementModel
    let onCheckIn: () -> Void
    let onOpenSettings: () -> Void
    /// Kept here, not in the section, so the open category survives a set timer replacing the screen.
    @State private var openCategory: ExerciseCategoryValue?
    @State private var pickedPhoto: PhotosPickerItem?

    var body: some View {
        ScreenScroll {
            ScreenTitle(text: L10n.string(.movement_title), onOpenSettings: onOpenSettings)
            WellnessNotice()
            if !model.loading, let day = model.day {
                if let timer = model.shownTimer {
                    TimerCard(timer: timer, controller: model.timer)
                    BodyText(text: L10n.string(.movement_stop))
                } else {
                    avatarCard
                    dayCard(day)
                    BodyText(text: L10n.string(.movement_stop))
                    sessionSection
                    exploreSection(day)
                    // Next to the Personalizar button at the end of the screen, so the answer shows where the user tapped.
                    if let notice = model.notice {
                        SectionCard {
                            BodyText(text: ExerciseCopy.notice(notice))
                            SecondaryButton(text: L10n.string(.movement_dismiss)) { model.dismissNotice() }
                        }
                    }
                    if model.working {
                        SectionCard {
                            HStack(spacing: Spacing.sm) {
                                Image(systemName: "figure.mind.and.body").foregroundStyle(Color.mPrimary).accessibilityHidden(true)
                                BodyText(text: L10n.string(.movement_working))
                            }
                            .accessibilityElement(children: .combine)
                        }
                    }
                    personalizeCard(day)
                }
            }
        }
        .followsToday { model.refreshToday() }
        .task(id: model.today) { await model.observe() }
    }

    private func dayCard(_ day: MovementDay) -> some View {
        SectionCard {
            if let light = day.checkIn {
                SupportingText(text: L10n.string(.movement_logged))
                StatusBadge(light: light)
            } else {
                QuestionTitle(text: L10n.string(.movement_no_checkin_title))
                BodyText(text: L10n.string(.movement_no_checkin_body))
            }
            Text(L10n.string(day.modality == .gentle ? .movement_modality_gentle : .movement_modality_strength))
                .font(.headline)
                .foregroundStyle(Color.mOnSurface)
            BodyText(text: L10n.string(day.modality == .gentle ? .movement_gentle_guidance : .movement_strength_guidance))
            if day.checkIn == nil {
                PrimaryButton(text: L10n.string(.movement_checkin), action: onCheckIn)
            }
        }
    }

    private var sessionSection: some View {
        VStack(alignment: .leading, spacing: Spacing.md) {
            QuestionTitle(text: L10n.string(model.personalized ? .movement_session_personalized : .movement_session_default))
            if model.personalized {
                SecondaryButton(text: L10n.string(.movement_use_default)) { model.useDefault() }
            }
            ForEach(model.session) { item in
                ExerciseCard(item: item) { model.startTimer(item.exerciseId) }
            }
        }
    }

    /// S8: the avatar at the top of "Ejercicios": the illustrated figure by default, or the user's own photo, picked
    /// with the system photo picker (no permission). The image is decorative for VoiceOver; the buttons have labels.
    private var avatarCard: some View {
        SectionCard {
            QuestionTitle(text: L10n.string(.avatar_title))
            HStack {
                Spacer(minLength: 0)
                AvatarCircle(photo: model.avatar)
                Spacer(minLength: 0)
            }
            SupportingText(text: L10n.string(.avatar_privacy))
            if model.avatarFailed {
                BodyText(text: L10n.string(.avatar_failed))
            }
            PhotosPicker(selection: $pickedPhoto, matching: .images, photoLibrary: .shared()) {
                Text(L10n.string(.avatar_choose))
                    .font(.headline)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, Spacing.lg)
                    .padding(.vertical, Spacing.md)
                    .frame(maxWidth: .infinity, minHeight: Targets.minimum)
                    .foregroundStyle(Color.mPrimary)
                    .overlay(Capsule().strokeBorder(Color.mOutline, lineWidth: 1))
                    .contentShape(Capsule())
            }
            .buttonStyle(.plain)
            .onChange(of: pickedPhoto) { _, item in
                guard let item else { return }
                Task {
                    model.dismissPhotoFailure()
                    if let data = try? await item.loadTransferable(type: Data.self) {
                        model.savePhoto(data)
                    } else {
                        model.photoUnavailable()
                    }
                    pickedPhoto = nil
                }
            }
            if model.avatar != nil {
                SecondaryButton(text: L10n.string(.avatar_remove)) { model.removePhoto() }
            }
        }
    }

    /// S7: "Explorar por tipo". The six categories, each expandable to its exercises, with a note for today's traffic
    /// light (without a check-in the day counts as RED). WEL-2: strength is "No recomendada hoy" on a RED day and its
    /// exercises have no start button; the model refuses to start them too.
    private func exploreSection(_ day: MovementDay) -> some View {
        VStack(alignment: .leading, spacing: Spacing.md) {
            QuestionTitle(text: L10n.string(.explore_title))
            SupportingText(text: L10n.string(.explore_note_intro))
            BodyText(text: ExerciseCopy.exploreNote(day.status))
            ForEach(ExerciseCategoryValue.allCases) { category in
                categoryCard(category, day)
            }
        }
    }

    private func categoryCard(_ category: ExerciseCategoryValue, _ day: MovementDay) -> some View {
        let fit = SharedRules.categoryFit(category, checkIn: day.checkIn)
        let name = ExerciseCopy.categoryName(category)
        let fitText = ExerciseCopy.fit(fit)
        let expanded = openCategory == category
        return SectionCard {
            Button {
                openCategory = expanded ? nil : category
            } label: {
                VStack(alignment: .leading, spacing: Spacing.xs) {
                    Text(name)
                        .font(.headline)
                        .foregroundStyle(Color.mOnSurface)
                        .fixedSize(horizontal: false, vertical: true)
                    Text(fitText)
                        .font(.subheadline)
                        .foregroundStyle(Color.mOnSurfaceVariant)
                        .fixedSize(horizontal: false, vertical: true)
                }
                .frame(maxWidth: .infinity, minHeight: Targets.minimum, alignment: .leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(L10n.format(expanded ? .category_collapse_cd : .category_expand_cd, name, fitText))
            if fit == .notToday {
                BodyText(text: L10n.string(.category_not_today_reason))
            }
            if expanded {
                BodyText(text: ExerciseCopy.categoryAbout(category))
                ForEach(SharedRules.categoryExercises(category)) { item in
                    let startable = SharedRules.canStart(item.exerciseId, checkIn: day.checkIn)
                    ExerciseCard(item: item, onStart: startable ? { model.startTimer(item.exerciseId) } : nil)
                }
            }
        }
    }

    private func personalizeCard(_ day: MovementDay) -> some View {
        SectionCard {
            QuestionTitle(text: L10n.string(.movement_personalize_title))
            if day.canPersonalize {
                BodyText(text: L10n.string(.movement_personalize_body))
                SupportingText(text: L10n.string(.movement_personalize_privacy))
                PrimaryButton(text: L10n.string(.movement_personalize), enabled: !model.working) {
                    Task { await model.personalize() }
                }
            } else {
                BodyText(text: L10n.string(day.checkIn == nil ? .movement_personalize_needs_checkin : .movement_personalize_needs_consent))
            }
        }
    }
}

private struct ExerciseCard: View {
    let item: SessionItem
    /// `nil` when WEL-2 does not let the exercise start today: no button at all.
    let onStart: (() -> Void)?

    var body: some View {
        let name = ExerciseCopy.name(item.exerciseId)
        SectionCard {
            Text(name)
                .font(.headline)
                .foregroundStyle(Color.mOnSurface)
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityAddTraits(.isHeader)
            ExerciseIllustration(exerciseId: item.exerciseId, maxHeight: 160)
            BodyText(text: L10n.format(.movement_dose_line, L10n.plural(.movement_sets, item.sets), ExerciseCopy.dose(item)))
            if item.sets > 1, item.restSeconds > 0 {
                SupportingText(text: L10n.format(.movement_rest, item.restSeconds))
            }
            ForEach(Array(ExerciseCopy.cues(item.exerciseId).enumerated()), id: \.offset) { _, cue in
                HStack(alignment: .firstTextBaseline, spacing: Spacing.sm) {
                    Text(verbatim: "•").accessibilityHidden(true)
                    BodyText(text: cue)
                }
            }
            if let onStart {
                SecondaryButton(text: L10n.string(.movement_start), action: onStart)
                    .accessibilityLabel(L10n.format(.movement_start_cd, name))
            }
        }
    }
}

/// S8: the avatar circle (96 pt, never below 72): the user's own photo, or the illustrated figure tinted with the
/// theme. Decorative for VoiceOver.
private struct AvatarCircle: View {
    let photo: Data?
    private let size: CGFloat = 96

    var body: some View {
        ZStack {
            Circle().fill(Color.mSecondaryContainer)
            if let photo, let image = UIImage(data: photo) {
                Image(uiImage: image)
                    .resizable()
                    .scaledToFill()
                    .frame(width: size, height: size)
                    .clipShape(Circle())
            } else {
                Image("avatar_default")
                    .renderingMode(.template)
                    .resizable()
                    .scaledToFit()
                    .foregroundStyle(Color.mPrimary)
                    .padding(Spacing.xs)
            }
        }
        .frame(width: size, height: size)
        .overlay(Circle().strokeBorder(Color.mOutlineVariant, lineWidth: 1))
        .accessibilityHidden(true)
    }
}

/// S1 (Android `ExerciseIllustration`): a simple drawing of how to position yourself, tinted with the theme so it
/// reads in light and dark mode. Decorative for VoiceOver: the name and the cues already say everything, and they
/// always stay. Full card width at 3:2, capped at [maxHeight]; an id without a drawing shows nothing.
private struct ExerciseIllustration: View {
    let exerciseId: String
    let maxHeight: CGFloat

    var body: some View {
        if let name = ExerciseCopy.illustration(exerciseId) {
            Image(name)
                .renderingMode(.template)
                .resizable()
                .aspectRatio(1.5, contentMode: .fit)
                .frame(maxWidth: .infinity, maxHeight: maxHeight)
                .foregroundStyle(Color.mPrimary)
                .accessibilityHidden(true)
        }
    }
}

/// The set timer: the set ("Serie n de N") and the phase are words, never color alone, and are announced when they
/// change. The remaining seconds are not announced every second.
private struct TimerCard: View {
    let timer: TimerSnapshot
    let controller: SetTimerController

    var body: some View {
        let setText = L10n.format(.timer_set, timer.set, timer.sets)
        let phaseText = ExerciseCopy.phase(timer)
        SectionCard {
            Text(ExerciseCopy.name(timer.exerciseId))
                .font(.title3.weight(.semibold))
                .foregroundStyle(Color.mOnSurface)
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityAddTraits(.isHeader)
            ExerciseIllustration(exerciseId: timer.exerciseId, maxHeight: 200)
            VStack(alignment: .leading, spacing: Spacing.xs) {
                Text(setText).font(.headline)
                Text(phaseText).font(.body)
            }
            .foregroundStyle(Color.mOnSurface)
            .accessibilityElement(children: .combine)
            .onChange(of: "\(setText)|\(phaseText)") { _, _ in
                UIAccessibility.post(notification: .announcement, argument: L10n.format(.timer_announcement, setText, phaseText))
            }
            if let remaining = timer.remainingSeconds {
                Text(L10n.format(.timer_seconds, remaining))
                    .font(.system(.largeTitle, design: .rounded).weight(.semibold).monospacedDigit())
                    .foregroundStyle(Color.mOnSurface)
                    .accessibilityLabel(L10n.plural(.timer_seconds_cd, remaining))
            } else if timer.phase == .work, timer.doseKind == .reps {
                Text(L10n.plural(.movement_dose_reps, timer.amount))
                    .font(.title2.weight(.semibold))
                    .foregroundStyle(Color.mOnSurface)
            }
            buttons
        }
    }

    @ViewBuilder private var buttons: some View {
        if timer.phase == .finished {
            PrimaryButton(text: L10n.string(.timer_close)) { controller.close() }
        } else {
            if timer.phase == .work, timer.doseKind == .reps {
                PrimaryButton(text: L10n.string(.timer_set_done)) { controller.completeSet() }
            }
            if timer.phase == .rest {
                PrimaryButton(text: L10n.string(.timer_skip_rest)) { controller.skipRest() }
            }
            if timer.paused {
                SecondaryButton(text: L10n.string(.timer_resume)) { controller.resume() }
            } else {
                SecondaryButton(text: L10n.string(.timer_pause)) { controller.pause() }
            }
            SecondaryButton(text: L10n.string(.timer_finish)) { controller.finish() }
        }
    }
}
