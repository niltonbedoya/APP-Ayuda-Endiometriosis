package com.ayudaendo.app.domain.consent

import com.ayudaendo.app.domain.model.ConsentRecord
import com.ayudaendo.app.domain.port.ConsentRepository
import com.ayudaendo.app.domain.port.ProfileRepository
import com.ayudaendo.app.domain.port.StorageLockedException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import java.time.Clock

/** Bump [CURRENT_VERSION] whenever the consent text changes materially: everyone is asked again. */
object ConsentPolicy {
    const val CURRENT_VERSION: Int = 1

    fun isCurrent(record: ConsentRecord?): Boolean = record?.version == CURRENT_VERSION
}

/**
 * What the app must show before the main destinations become usable. [STORAGE_LOCKED] means the
 * encrypted data on this device can no longer be opened; the only way forward is starting over.
 */
enum class AppGate { STORAGE_LOCKED, CONSENT_REQUIRED, PROFILE_REQUIRED, READY }

/**
 * Repositories are resolved inside the flow, because opening the encrypted storage is what fails
 * when it is locked; that failure becomes [AppGate.STORAGE_LOCKED] instead of a crash.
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
            if (e is StorageLockedException) emit(AppGate.STORAGE_LOCKED) else throw e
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
