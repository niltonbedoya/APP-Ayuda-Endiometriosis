package com.ayudaendo.app.ui.screens.nutrition

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ayudaendo.app.domain.nutrition.AcceptPlanUseCase
import com.ayudaendo.app.domain.nutrition.NutritionOutcome
import com.ayudaendo.app.domain.nutrition.ObserveActivePlanUseCase
import com.ayudaendo.app.domain.nutrition.ObserveNutritionDisclaimersUseCase
import com.ayudaendo.app.domain.nutrition.ReplaceMealUseCase
import com.ayudaendo.app.domain.nutrition.RequestNutritionPlanUseCase
import com.ayudaendo.app.domain.nutrition.ToggleGroceryItemUseCase
import com.ayudaendo.app.domain.port.GatewayFailure
import com.ayudaendo.shared.model.Disclaimer
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.GroceryItem
import com.ayudaendo.shared.model.ReplaceTarget
import com.ayudaendo.shared.model.WeeklyNutritionPlan
import com.ayudaendo.shared.text.isBlankAfterEdgeSanitizing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A plan the user still has to choose (HITL). [changed] is the replaced meal, highlighted on screen. */
data class PlanProposal(val plan: WeeklyNutritionPlan, val changed: ReplaceTarget?)

/** The meal dialog: first the meal and "Cambiar este plato", then ([writing]) one message to send. */
data class MealEditor(val target: ReplaceTarget, val writing: Boolean = false, val message: String = "") {
    val canSend: Boolean get() = !message.isBlankAfterEdgeSanitizing()
}

enum class NutritionWork { GENERATING, REPLACING }

data class NutritionUiState(
    /** True until the stored plan has been read once. */
    val loading: Boolean = true,
    val active: WeeklyNutritionPlan? = null,
    val proposal: PlanProposal? = null,
    val batchCooking: Boolean = false,
    val working: NutritionWork? = null,
    /** The last request failed; the screen offers a retry. */
    val failure: GatewayFailure? = null,
    /** Saving the accepted proposal on the phone failed; the proposal stays and "Reintentar" saves it again. */
    val saveFailed: Boolean = false,
    /** A replacement did not happen ("Tu menú sigue igual"). */
    val replaceUnchanged: Boolean = false,
    val editor: MealEditor? = null,
    /** SAF-5: pregnancy, breastfeeding or anticoagulant disclaimers from the local profile, shown with any plan. */
    val disclaimers: List<Disclaimer> = emptyList(),
)

sealed interface NutritionEvent {
    /** SAF-1: the emergency screen replaces this one. */
    data class Emergency(val reasons: List<EmergencyReason>) : NutritionEvent
}

interface NutritionActions {
    fun setBatchCooking(enabled: Boolean)

    fun generate()

    fun accept()

    fun discard()

    fun retry()

    fun dismissNotice()

    fun openMeal(target: ReplaceTarget)

    fun startReplace()

    fun setMessage(message: String)

    fun sendReplace()

    fun closeEditor()

    fun setChecked(item: GroceryItem, checked: Boolean)
}

private data class LocalState(
    val proposal: PlanProposal? = null,
    val batchCooking: Boolean = false,
    val working: NutritionWork? = null,
    val failure: GatewayFailure? = null,
    val saveFailed: Boolean = false,
    val replaceUnchanged: Boolean = false,
    val editor: MealEditor? = null,
)

class NutritionViewModel(
    observeActive: ObserveActivePlanUseCase,
    private val requestPlan: RequestNutritionPlanUseCase,
    private val replaceMeal: ReplaceMealUseCase,
    private val acceptPlan: AcceptPlanUseCase,
    private val toggleGrocery: ToggleGroceryItemUseCase,
    observeDisclaimers: ObserveNutritionDisclaimersUseCase,
) : ViewModel(), NutritionActions {
    private val local = MutableStateFlow(LocalState())
    private val _events = Channel<NutritionEvent>(Channel.BUFFERED)
    val events: Flow<NutritionEvent> = _events.receiveAsFlow()

    /** What "Reintentar" repeats. */
    private var lastRequest: (() -> Unit)? = null

    val state: StateFlow<NutritionUiState> = combine(
        observeActive().catch { emit(null) },
        // A failed profile read is treated like an empty profile, the same rule as the menu request itself.
        observeDisclaimers().catch { emit(emptyList()) },
        local,
    ) { active, disclaimers, s ->
        NutritionUiState(
            loading = false,
            active = active,
            proposal = s.proposal,
            batchCooking = s.batchCooking,
            working = s.working,
            failure = s.failure,
            saveFailed = s.saveFailed,
            replaceUnchanged = s.replaceUnchanged,
            editor = s.editor,
            disclaimers = disclaimers,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), NutritionUiState())

    override fun setBatchCooking(enabled: Boolean) = local.update { it.copy(batchCooking = enabled) }

    override fun generate() {
        val batch = local.value.batchCooking
        run(NutritionWork.GENERATING, retry = ::generate) { requestPlan(batch) }
    }

    override fun accept() {
        val proposal = local.value.proposal ?: return
        viewModelScope.launch {
            try {
                acceptPlan(proposal.plan, replacement = proposal.changed != null)
                local.update { it.copy(proposal = null, saveFailed = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Not logged (PRIV-1). A local failure, not a network one: the proposal stays and retry saves it again.
                // It replaces any earlier network failure, so only one failure card (and one meaning of retry) shows.
                local.update { it.copy(saveFailed = true, failure = null) }
            }
        }
    }

    override fun discard() = local.update { it.copy(proposal = null, saveFailed = false) }

    override fun retry() {
        if (local.value.saveFailed) accept() else lastRequest?.invoke()
    }

    override fun dismissNotice() = local.update { it.copy(replaceUnchanged = false, failure = null, saveFailed = false) }

    override fun openMeal(target: ReplaceTarget) = local.update { it.copy(editor = MealEditor(target)) }

    override fun startReplace() = local.update { s -> s.copy(editor = s.editor?.copy(writing = true)) }

    override fun setMessage(message: String) =
        local.update { s -> s.copy(editor = s.editor?.copy(message = message.take(MESSAGE_MAX_LENGTH))) }

    override fun sendReplace() {
        // Checked before closing the editor: while a menu is being generated the message stays where the user wrote it.
        if (local.value.working != null) return
        val editor = local.value.editor ?: return
        if (!editor.canSend) return
        local.update { it.copy(editor = null) }
        replace(editor.target, editor.message)
    }

    private fun replace(target: ReplaceTarget, message: String) {
        run(NutritionWork.REPLACING, retry = { replace(target, message) }) { replaceMeal(target, message) }
    }

    override fun closeEditor() = local.update { it.copy(editor = null) }

    override fun setChecked(item: GroceryItem, checked: Boolean) {
        viewModelScope.launch {
            try {
                toggleGrocery(item.item, item.unit, checked)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The stored list is unchanged and still shown as it is; nothing to retry.
            }
        }
    }

    private fun run(work: NutritionWork, retry: () -> Unit, call: suspend () -> NutritionOutcome) {
        if (local.value.working != null) return
        lastRequest = retry
        local.update { it.copy(working = work, failure = null, saveFailed = false, replaceUnchanged = false) }
        viewModelScope.launch {
            val outcome = try {
                call()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // E.g. storage could not be read. Not logged (PRIV-1); shown as a calm failure with a retry.
                NutritionOutcome.Failed(GatewayFailure.UNAVAILABLE)
            }
            when (outcome) {
                is NutritionOutcome.Emergency -> {
                    local.update { it.copy(working = null) }
                    _events.send(NutritionEvent.Emergency(outcome.reasons))
                }
                is NutritionOutcome.Proposal -> local.update { it.copy(working = null, proposal = PlanProposal(outcome.plan, outcome.changed)) }
                NutritionOutcome.Unchanged -> local.update { it.copy(working = null, replaceUnchanged = true) }
                is NutritionOutcome.Failed -> local.update { it.copy(working = null, failure = outcome.reason) }
            }
        }
    }

    companion object {
        /** Keeps the dialog short; the edge accepts up to 1000 characters. */
        const val MESSAGE_MAX_LENGTH: Int = 300
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
