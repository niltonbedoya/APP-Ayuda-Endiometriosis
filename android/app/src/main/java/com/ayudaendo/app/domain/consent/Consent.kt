package com.ayudaendo.app.domain.consent

import com.ayudaendo.app.domain.model.ConsentRecord
import com.ayudaendo.app.domain.port.ConsentRepository
import com.ayudaendo.app.domain.port.ProfileRepository
import com.ayudaendo.app.domain.port.StorageLockedException
import com.ayudaendo.app.domain.port.StorageTemporarilyUnavailableException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import java.time.Clock

/**
 * Bump [CURRENT_VERSION] whenever the consent text changes materially: everyone is asked again.
 *
 * - 1 (Phase 2): fully offline.
 * - 2 (Phase 5): the menu feature sends a minimal, unnamed summary to the edge when the user asks for it.
 * - 3 (Phase 5 review): the text names the external AI service and the explicit consent covers sending.
 * - 4 (Phase 6): sending also covers personalizing the movement session.
 */
object ConsentPolicy {
    const val CURRENT_VERSION: Int = 4

    fun isCurrent(record: ConsentRecord?): Boolean = record?.version == CURRENT_VERSION
}

/**
 * What the app must show before the main destinations become usable. [STORAGE_LOCKED] means the
 * encrypted data on this device can no longer be opened; [STORAGE_UNAVAILABLE] means opening it
 * failed in a way that may pass, so retrying comes first.
 */
enum class AppGate { STORAGE_LOCKED, STORAGE_UNAVAILABLE, CONSENT_REQUIRED, PROFILE_REQUIRED, READY }

/**
 * Repositories are resolved inside the flow, because opening the encrypted storage is what fails;
 * that failure becomes [AppGate.STORAGE_LOCKED] or [AppGate.STORAGE_UNAVAILABLE] instead of a crash.
 * Collecting the flow again (retry) opens the storage again.
 */
class ObserveAppGateUseCase(
    private val consents: () -> ConsentRepository,
    private val profiles: () -> ProfileRepository,
) {
    operator fun invoke(): Flow<AppGate> =
        flow {
            val gates = combine(consents().observe(), profiles().observe()) { consent, profile ->
                when {
                    !ConsentPolicy.isCurrent(consent) -> AppGate.CONSENT_REQUIRED
                    profile == null -> AppGate.PROFILE_REQUIRED
                    else -> AppGate.READY
                }
            }
            emitAll(gates)
        }.catch { e ->
            when (e) {
                is StorageLockedException -> emit(AppGate.STORAGE_LOCKED)
                is StorageTemporarilyUnavailableException -> emit(AppGate.STORAGE_UNAVAILABLE)
                else -> throw e
            }
        }.distinctUntilChanged()
}

class AcceptConsentUseCase(
    private val consents: ConsentRepository,
    private val clock: Clock,
) {
    suspend operator fun invoke() {
        consents.save(ConsentRecord(version = ConsentPolicy.CURRENT_VERSION, acceptedAt = clock.instant()))
    }
}
