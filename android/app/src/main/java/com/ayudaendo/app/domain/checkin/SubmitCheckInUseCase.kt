package com.ayudaendo.app.domain.checkin

import com.ayudaendo.app.domain.model.DailyCheckIn
import com.ayudaendo.app.domain.port.CheckInRepository
import com.ayudaendo.shared.checkin.CheckInDraft
import com.ayudaendo.shared.checkin.TrafficLightClassifier
import kotlinx.coroutines.CancellationException
import java.time.Clock
import java.time.LocalDate

sealed interface SubmitResult {
    val record: DailyCheckIn

    data class Saved(override val record: DailyCheckIn) : SubmitResult

    /** The record could not be stored; the form keeps the answers for a retry. */
    data class NotSaved(override val record: DailyCheckIn) : SubmitResult
}

/**
 * Saves today's check-in with its traffic light, from the shared deterministic classifier. Nothing else is derived
 * from the entries (WEL-1): the app never evaluates what the user logs.
 */
class SubmitCheckInUseCase(
    private val checkIns: CheckInRepository,
    private val clock: Clock,
) {
    suspend operator fun invoke(draft: CheckInDraft): SubmitResult {
        val checkIn = draft.toCheckIn()
        val record = DailyCheckIn(
            date = LocalDate.now(clock),
            checkIn = checkIn,
            note = draft.normalizedNote(),
            trafficLight = TrafficLightClassifier.classify(checkIn),
        )
        return try {
            checkIns.save(record)
            SubmitResult.Saved(record)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The message is deliberately not logged: it may carry personal data (PRIV-1).
            SubmitResult.NotSaved(record)
        }
    }
}
