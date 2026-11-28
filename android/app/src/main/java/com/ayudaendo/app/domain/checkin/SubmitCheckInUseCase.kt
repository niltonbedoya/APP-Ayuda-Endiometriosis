package com.ayudaendo.app.domain.checkin

import com.ayudaendo.app.domain.model.CheckInDraft
import com.ayudaendo.app.domain.model.DailyCheckIn
import com.ayudaendo.app.domain.port.CheckInRepository
import com.ayudaendo.app.domain.port.ProfileRepository
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.RiskProfile
import com.ayudaendo.shared.model.SafetyEvaluation
import com.ayudaendo.shared.model.SafetyStatus
import com.ayudaendo.shared.triage.TrafficLightClassifier
import com.ayudaendo.shared.triage.Triage
import kotlinx.coroutines.CancellationException
import java.time.Clock
import java.time.LocalDate

sealed interface SubmitResult {
    val record: DailyCheckIn
    val evaluation: SafetyEvaluation

    data class Saved(override val record: DailyCheckIn, override val evaluation: SafetyEvaluation) : SubmitResult

    /** The record could not be stored; for an emergency, the emergency route was still taken first. */
    data class NotSaved(override val record: DailyCheckIn, override val evaluation: SafetyEvaluation) : SubmitResult
}

/**
 * Saves today's check-in. Triage runs first (SAF-1) using the shared, deterministic rules (SAF-2);
 * when it redirects to emergency care, [onEmergency] runs before anything else, persistence included,
 * so a storage failure can never hide the emergency screen.
 */
class SubmitCheckInUseCase(
    private val checkIns: CheckInRepository,
    private val profiles: ProfileRepository,
    private val clock: Clock,
) {
    suspend operator fun invoke(
        draft: CheckInDraft,
        onEmergency: suspend (List<EmergencyReason>) -> Unit,
    ): SubmitResult {
        val checkIn = draft.toCheckIn()
        val note = draft.normalizedNote()
        val risk = riskProfileOrDefault()
        val evaluation = Triage.evaluate(checkIn, risk, note)
        if (evaluation.status == SafetyStatus.EMERGENCY_REDIRECT) onEmergency(evaluation.emergencyReasons)

        val record = DailyCheckIn(
            date = LocalDate.now(clock),
            checkIn = checkIn,
            note = note,
            trafficLight = TrafficLightClassifier.classify(checkIn, evaluation),
            safetyStatus = evaluation.status,
            emergencyReasons = evaluation.emergencyReasons,
        )
        return try {
            checkIns.save(record)
            SubmitResult.Saved(record, evaluation)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The message is deliberately not logged: it may carry health data (PRIV-1).
            SubmitResult.NotSaved(record, evaluation)
        }
    }

    /** The profile only adds disclaimers: a failed read must not stop triage (SAF-1), so use the default. */
    private suspend fun riskProfileOrDefault(): RiskProfile =
        try {
            profiles.get()?.risk ?: RiskProfile()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            RiskProfile()
        }
}
