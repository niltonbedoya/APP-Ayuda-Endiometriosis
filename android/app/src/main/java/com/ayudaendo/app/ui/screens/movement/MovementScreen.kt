package com.ayudaendo.app.ui.screens.movement

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ayudaendo.app.R
import com.ayudaendo.app.domain.workout.MovementDay
import com.ayudaendo.app.ui.components.MareaPreviews
import com.ayudaendo.app.ui.components.PrimaryButton
import com.ayudaendo.app.ui.components.QuestionTitle
import com.ayudaendo.app.ui.components.ScreenColumn
import com.ayudaendo.app.ui.components.ScreenTitle
import com.ayudaendo.app.ui.components.SecondaryButton
import com.ayudaendo.app.ui.components.SectionCard
import com.ayudaendo.app.ui.components.StatusBadge
import com.ayudaendo.app.ui.components.SupportingText
import com.ayudaendo.app.ui.components.WellnessNotice
import com.ayudaendo.app.ui.theme.Marea
import com.ayudaendo.app.ui.theme.MareaTheme
import com.ayudaendo.shared.model.Modality
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.workout.DoseKind
import com.ayudaendo.shared.workout.ExerciseCatalog
import com.ayudaendo.shared.workout.ExerciseDose
import com.ayudaendo.shared.workout.PersonalizeNotice
import com.ayudaendo.shared.workout.SessionExercise
import com.ayudaendo.shared.workout.SetTimerState
import com.ayudaendo.shared.workout.TimerPhase
import com.ayudaendo.shared.workout.TimerPlan
import com.ayudaendo.shared.workout.toSession
import java.time.LocalDate

object MovementTags {
    const val DAY = "movement_day"
    const val CHECK_IN = "movement_check_in"
    const val GUIDANCE = "movement_guidance"
    const val STOP = "movement_stop"
    const val SESSION = "movement_session"
    const val USE_DEFAULT = "movement_use_default"
    const val PERSONALIZE = "movement_personalize"
    const val PERSONALIZE_UNAVAILABLE = "movement_personalize_unavailable"
    const val WORKING = "movement_working"
    const val NOTICE = "movement_notice"
    const val DISMISS = "movement_dismiss"
    const val TIMER = "movement_timer"
    const val TIMER_SET = "movement_timer_set"
    const val TIMER_PHASE = "movement_timer_phase"
    const val TIMER_SECONDS = "movement_timer_seconds"
    const val TIMER_PAUSE = "movement_timer_pause"
    const val TIMER_RESUME = "movement_timer_resume"
    const val TIMER_SET_DONE = "movement_timer_set_done"
    const val TIMER_SKIP_REST = "movement_timer_skip_rest"
    const val TIMER_FINISH = "movement_timer_finish"
    const val TIMER_CLOSE = "movement_timer_close"
    const val TIMER_ILLUSTRATION = "movement_timer_illustration"
    const val AVATAR = "movement_avatar"
    const val AVATAR_DEFAULT = "movement_avatar_default"
    const val AVATAR_PHOTO = "movement_avatar_photo"
    const val AVATAR_CHOOSE = "movement_avatar_choose"
    const val AVATAR_REMOVE = "movement_avatar_remove"
    const val AVATAR_FAILED = "movement_avatar_failed"
    const val EXPLORE = "movement_explore"
    const val EXPLORE_NOTE = "movement_explore_note"

    fun category(name: String): String = "movement_category_$name"

    fun categoryHeader(name: String): String = "movement_category_header_$name"

    fun categoryFit(name: String): String = "movement_category_fit_$name"

    fun categoryReason(name: String): String = "movement_category_reason_$name"

    fun exercise(id: String): String = "movement_exercise_$id"

    fun exerciseName(id: String): String = "movement_exercise_name_$id"

    fun exerciseDose(id: String): String = "movement_exercise_dose_$id"

    fun exerciseIllustration(id: String): String = "movement_exercise_illustration_$id"

    fun start(id: String): String = "movement_start_$id"
}

/**
 * "Movimiento" (P6-S5): the day's session, built on the device from the catalog for the modality the shared rule
 * picks (WEL-2), an optional personalization the client gate checks, and a set timer. Names, cues and doses come
 * from string resources and the catalog; model text is never shown. There are no real videos yet, so no video
 * button either.
 */
@Composable
fun MovementScreen(state: MovementUiState, actions: MovementActions, onCheckIn: () -> Unit, contentPadding: PaddingValues, onOpenSettings: () -> Unit = {}) {
    // Kept here, not in the section, so the open category survives a set timer replacing the screen.
    var openCategory by rememberSaveable { mutableStateOf<String?>(null) }
    ScreenColumn(contentPadding) {
        ScreenTitle(stringResource(R.string.movement_title), onOpenSettings = onOpenSettings)
        WellnessNotice()
        val day = state.day
        if (state.loading || day == null) return@ScreenColumn

        val timer = state.timer
        if (timer != null) {
            TimerCard(timer, actions)
            StopNote()
            return@ScreenColumn
        }

        AvatarCard(state.avatar, state.avatarFailed, actions)
        DayCard(day, onCheckIn)
        StopNote()
        SessionSection(state, actions)
        ExploreSection(day, openCategory, onToggle = { openCategory = if (openCategory == it) null else it }, actions = actions)
        // Next to the Personalizar button at the end of the screen, so the answer shows where the user tapped.
        state.notice?.let { NoticeCard(it, onDismiss = actions::dismissNotice) }
        if (state.working) WorkingCard()
        PersonalizeCard(day, state.working, actions)
    }
}

@Composable
private fun DayCard(day: MovementDay, onCheckIn: () -> Unit) {
    SectionCard(Modifier.testTag(MovementTags.DAY)) {
        val light = day.checkIn
        if (light != null) {
            Text(stringResource(R.string.movement_logged), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            StatusBadge(light)
        } else {
            QuestionTitle(stringResource(R.string.movement_no_checkin_title))
            Text(stringResource(R.string.movement_no_checkin_body), style = MaterialTheme.typography.bodyLarge)
        }
        Text(stringResource(modalityText(day.modality)), style = MaterialTheme.typography.titleMedium)
        Text(
            text = stringResource(if (day.modality == Modality.GENTLE) R.string.movement_gentle_guidance else R.string.movement_strength_guidance),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.testTag(MovementTags.GUIDANCE),
        )
        if (light == null) {
            PrimaryButton(stringResource(R.string.movement_checkin), onClick = onCheckIn, modifier = Modifier.testTag(MovementTags.CHECK_IN))
        }
    }
}

@StringRes
private fun modalityText(modality: Modality): Int = when (modality) {
    Modality.GENTLE -> R.string.movement_modality_gentle
    Modality.STRENGTH -> R.string.movement_modality_strength
}

@Composable
private fun StopNote() {
    Text(
        text = stringResource(R.string.movement_stop),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.testTag(MovementTags.STOP),
    )
}

@Composable
private fun NoticeCard(notice: PersonalizeNotice, onDismiss: () -> Unit) {
    SectionCard(Modifier.testTag(MovementTags.NOTICE).semantics { liveRegion = LiveRegionMode.Polite }) {
        Text(stringResource(noticeText(notice)), style = MaterialTheme.typography.bodyLarge)
        SecondaryButton(stringResource(R.string.movement_dismiss), onClick = onDismiss, modifier = Modifier.testTag(MovementTags.DISMISS))
    }
}

@StringRes
private fun noticeText(notice: PersonalizeNotice): Int = when (notice) {
    PersonalizeNotice.OFFLINE -> R.string.movement_notice_offline
    PersonalizeNotice.TIMEOUT -> R.string.movement_notice_timeout
    PersonalizeNotice.KEPT_DEFAULT -> R.string.movement_notice_kept
}

/** No spinner: the text says what is happening (and respects reduce-motion). */
@Composable
private fun WorkingCard() {
    SectionCard(Modifier.testTag(MovementTags.WORKING).semantics { liveRegion = LiveRegionMode.Polite }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_movement), contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
            Spacer(Modifier.width(Marea.spacing.sm))
            Text(stringResource(R.string.movement_working), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun SessionSection(state: MovementUiState, actions: MovementActions) {
    Column(Modifier.testTag(MovementTags.SESSION), verticalArrangement = Arrangement.spacedBy(Marea.spacing.md)) {
        QuestionTitle(stringResource(if (state.personalized) R.string.movement_session_personalized else R.string.movement_session_default))
        if (state.personalized) {
            SecondaryButton(stringResource(R.string.movement_use_default), onClick = actions::useDefault, modifier = Modifier.testTag(MovementTags.USE_DEFAULT))
        }
        state.session.forEach { ExerciseCard(it, onStart = { actions.startTimer(it.exerciseId) }) }
    }
}

@Composable
internal fun ExerciseCard(item: SessionExercise, onStart: (() -> Unit)?, tagPrefix: String = "") {
    val name = exerciseName(item.exerciseId)
    SectionCard(Modifier.testTag(tagPrefix + MovementTags.exercise(item.exerciseId))) {
        Text(name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag(tagPrefix + MovementTags.exerciseName(item.exerciseId)))
        ExerciseIllustration(item.exerciseId, maxHeight = 160.dp, tag = tagPrefix + MovementTags.exerciseIllustration(item.exerciseId))
        Text(
            text = stringResource(R.string.movement_dose_line, pluralStringResource(R.plurals.movement_sets, item.sets, item.sets), doseText(item.dose)),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.testTag(tagPrefix + MovementTags.exerciseDose(item.exerciseId)),
        )
        if (item.sets > 1 && item.restSeconds > 0) SupportingText(stringResource(R.string.movement_rest, item.restSeconds))
        ExerciseCopy.cues(item.exerciseId)?.let { cues ->
            stringArrayResource(cues).forEach { cue ->
                Row {
                    Text("•", style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.width(Marea.spacing.sm))
                    Text(cue, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                }
            }
        }
        if (onStart != null) {
            val startDescription = stringResource(R.string.movement_start_cd, name)
            SecondaryButton(
                text = stringResource(R.string.movement_start),
                onClick = onStart,
                modifier = Modifier
                    .testTag(tagPrefix + MovementTags.start(item.exerciseId))
                    .semantics { contentDescription = startDescription },
            )
        }
    }
}

/**
 * S1: a simple drawing of how to position yourself, tinted with the theme so it reads in light and dark mode. It is
 * decorative (no content description): the name and the cues already say everything, and they always stay. Full
 * card width at 3:2, capped at [maxHeight] and centered on wide screens. An id without a drawing shows nothing.
 */
@Composable
private fun ExerciseIllustration(exerciseId: String, maxHeight: Dp, tag: String) {
    val drawable = ExerciseCopy.illustration(exerciseId) ?: return
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Image(
            painter = painterResource(drawable),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary),
            modifier = Modifier
                .heightIn(max = maxHeight)
                .aspectRatio(3f / 2f)
                .testTag(tag),
        )
    }
}

/**
 * A catalog id always has copy (ExerciseCopyTest); the id itself is never shown as a name. A generic name covers
 * an id without copy, so the card title and the start button's spoken label are never blank.
 */
@Composable
private fun exerciseName(id: String): String = stringResource(ExerciseCopy.name(id) ?: R.string.exercise_fallback_name)

@Composable
private fun doseText(dose: ExerciseDose): String = when (dose.kind) {
    DoseKind.TIME -> stringResource(R.string.movement_dose_seconds, dose.amount)
    DoseKind.REPS -> pluralStringResource(R.plurals.movement_dose_reps, dose.amount, dose.amount)
}

@Composable
private fun PersonalizeCard(day: MovementDay, working: Boolean, actions: MovementActions) {
    SectionCard {
        QuestionTitle(stringResource(R.string.movement_personalize_title))
        if (day.canPersonalize) {
            Text(stringResource(R.string.movement_personalize_body), style = MaterialTheme.typography.bodyLarge)
            SupportingText(stringResource(R.string.movement_personalize_privacy))
            PrimaryButton(
                text = stringResource(R.string.movement_personalize),
                onClick = actions::personalize,
                enabled = !working,
                modifier = Modifier.testTag(MovementTags.PERSONALIZE),
            )
        } else {
            Text(
                text = stringResource(if (day.checkIn == null) R.string.movement_personalize_needs_checkin else R.string.movement_personalize_needs_consent),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.testTag(MovementTags.PERSONALIZE_UNAVAILABLE),
            )
        }
    }
}

/**
 * The set timer: the set ("Serie n de N") and the phase are words, never color alone, and are announced by TalkBack
 * when they change (one polite live region). The remaining seconds are outside it, so they are not read every second.
 */
@Composable
private fun TimerCard(timer: SetTimerState, actions: MovementActions) {
    val plan = timer.plan
    SectionCard(Modifier.testTag(MovementTags.TIMER)) {
        Text(exerciseName(plan.exerciseId), style = MaterialTheme.typography.titleLarge)
        ExerciseIllustration(plan.exerciseId, maxHeight = 200.dp, tag = MovementTags.TIMER_ILLUSTRATION)
        Column(
            modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(Marea.spacing.xs),
        ) {
            Text(
                text = stringResource(R.string.timer_set, timer.set, plan.sets),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.testTag(MovementTags.TIMER_SET),
            )
            Text(phaseText(timer), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag(MovementTags.TIMER_PHASE))
        }
        val remaining = timer.remainingSeconds
        if (remaining != null) {
            val spoken = pluralStringResource(R.plurals.timer_seconds_cd, remaining, remaining)
            Text(
                text = stringResource(R.string.timer_seconds, remaining),
                style = MaterialTheme.typography.displaySmall,
                modifier = Modifier
                    .testTag(MovementTags.TIMER_SECONDS)
                    .semantics { contentDescription = spoken },
            )
        } else if (timer.phase == TimerPhase.WORK && plan.doseKind == DoseKind.REPS) {
            Text(pluralStringResource(R.plurals.movement_dose_reps, plan.amount, plan.amount), style = MaterialTheme.typography.headlineSmall)
        }
        TimerButtons(timer, actions)
    }
}

@Composable
private fun phaseText(timer: SetTimerState): String {
    val phase = stringResource(
        when {
            timer.phase == TimerPhase.FINISHED -> R.string.timer_phase_finished
            timer.phase == TimerPhase.REST -> R.string.timer_phase_rest
            timer.plan.doseKind == DoseKind.REPS -> R.string.timer_phase_reps
            else -> R.string.timer_phase_work
        },
    )
    return if (timer.paused) stringResource(R.string.timer_announcement, phase, stringResource(R.string.timer_phase_paused)) else phase
}

@Composable
private fun TimerButtons(timer: SetTimerState, actions: MovementActions) {
    if (timer.phase == TimerPhase.FINISHED) {
        PrimaryButton(stringResource(R.string.timer_close), onClick = actions::closeTimer, modifier = Modifier.testTag(MovementTags.TIMER_CLOSE))
        return
    }
    if (timer.phase == TimerPhase.WORK && timer.plan.doseKind == DoseKind.REPS) {
        PrimaryButton(stringResource(R.string.timer_set_done), onClick = actions::completeSet, modifier = Modifier.testTag(MovementTags.TIMER_SET_DONE))
    }
    if (timer.phase == TimerPhase.REST) {
        PrimaryButton(stringResource(R.string.timer_skip_rest), onClick = actions::skipRest, modifier = Modifier.testTag(MovementTags.TIMER_SKIP_REST))
    }
    if (timer.paused) {
        SecondaryButton(stringResource(R.string.timer_resume), onClick = actions::resumeTimer, modifier = Modifier.testTag(MovementTags.TIMER_RESUME))
    } else {
        SecondaryButton(stringResource(R.string.timer_pause), onClick = actions::pauseTimer, modifier = Modifier.testTag(MovementTags.TIMER_PAUSE))
    }
    SecondaryButton(stringResource(R.string.timer_finish), onClick = actions::finishTimer, modifier = Modifier.testTag(MovementTags.TIMER_FINISH))
}

private val PREVIEW_DAY = MovementDay(LocalDate.of(2026, 11, 28), TrafficLight.RED, aiConsent = true)

@MareaPreviews
@Composable
private fun MovementScreenPreview() {
    val catalog = ExerciseCatalog.DEFAULT
    MareaTheme {
        MovementScreen(
            state = MovementUiState(
                loading = false,
                day = PREVIEW_DAY,
                session = catalog.defaultSession(PREVIEW_DAY.modality).toSession(catalog),
            ),
            actions = NoMovementActions,
            onCheckIn = {},
            contentPadding = PaddingValues(),
        )
    }
}

@MareaPreviews
@Composable
private fun MovementTimerPreview() {
    MareaTheme {
        MovementScreen(
            state = MovementUiState(
                loading = false,
                day = PREVIEW_DAY,
                timer = SetTimerState(TimerPlan("childs_pose", 2, DoseKind.TIME, 60, 20), set = 1, phase = TimerPhase.REST, remainingSeconds = 12),
            ),
            actions = NoMovementActions,
            onCheckIn = {},
            contentPadding = PaddingValues(),
        )
    }
}
