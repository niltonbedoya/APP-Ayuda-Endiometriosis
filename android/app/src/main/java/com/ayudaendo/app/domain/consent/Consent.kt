package com.ayudaendo.app.domain.consent

import com.ayudaendo.app.domain.model.ConsentRecord
import com.ayudaendo.app.domain.port.ConsentRepository
import com.ayudaendo.app.domain.port.ProfileRepository
import com.ayudaendo.app.domain.port.StorageLockedException
import com.ayudaendo.app.domain.port.StorageTemporarilyUnavailableException
import com.ayudaendo.shared.consent.AppGate
import com.ayudaendo.shared.consent.ConsentRules
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import java.time.Clock

/** Android adapter over the shared [ConsentRules] (the version history lives there). */
object ConsentPolicy {
    const val CURRENT_VERSION: Int = ConsentRules.CURRENT_VERSION

    fun isCurrent(record: ConsentRecord?): Boolean = ConsentRules.isCurrent(record?.version)
}

/**
 * Repositories are resolved inside the flow, because opening the encrypted storage is what fails;
 * that failure becomes [AppGate.STORAGE_LOCKED] or [AppGate.STORAGE_UNAVAILABLE] instead of a crash.
 * Collecting the flow again (retry) opens the storage again. The rest is the shared [ConsentRules.gate].
 */
class ObserveAppGateUseCase(
    private val consents: () -> ConsentRepository,
    private val profiles: () -> ProfileRepository,
) {
    operator fun invoke(): Flow<AppGate> =
        flow {
            val gates = combine(consents().observe(), profiles().observe()) { consent, profile ->
                ConsentRules.gate(acceptedVersion = consent?.version, hasProfile = profile != null)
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
