package com.ayudaendo.app.ui

import app.cash.turbine.test
import com.ayudaendo.app.domain.assertGroceryParity
import com.ayudaendo.app.domain.cycle.ObserveCycleForecastUseCase
import com.ayudaendo.app.domain.model.DailyCheckIn
import com.ayudaendo.app.domain.nutrition.AcceptPlanUseCase
import com.ayudaendo.app.domain.nutrition.LoadNutritionContextUseCase
import com.ayudaendo.app.domain.nutrition.ObserveActivePlanUseCase
import com.ayudaendo.app.domain.nutrition.ObserveNutritionDisclaimersUseCase
import com.ayudaendo.app.domain.nutrition.ReplaceMealUseCase
import com.ayudaendo.app.domain.nutrition.RequestNutritionPlanUseCase
import com.ayudaendo.app.domain.nutrition.ToggleGroceryItemUseCase
import com.ayudaendo.app.domain.port.GatewayFailure
import com.ayudaendo.app.fakes.DAIRY_FREE_MEAL
import com.ayudaendo.app.fakes.FakeAgentGateway
import com.ayudaendo.app.fakes.FakeCheckInRepository
import com.ayudaendo.app.fakes.FakeNutritionPlanRepository
import com.ayudaendo.app.fakes.FakeProfileRepository
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.fakes.completed
import com.ayudaendo.app.fakes.fixedClock
import com.ayudaendo.app.fakes.replaceFallback
import com.ayudaendo.app.fakes.replacing
import com.ayudaendo.app.fakes.samplePlan
import com.ayudaendo.app.fakes.sampleProfile
import com.ayudaendo.app.ui.screens.nutrition.NutritionEvent
import com.ayudaendo.app.ui.screens.nutrition.NutritionViewModel
import com.ayudaendo.app.ui.screens.nutrition.NutritionWork
import com.ayudaendo.shared.model.AgentRequestType
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.Disclaimer
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.ReplaceTarget
import com.ayudaendo.shared.model.RiskProfile
import com.ayudaendo.shared.model.SafetyStatus
import com.ayudaendo.shared.model.Symptom
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.nutrition.withDeviceGroceryList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.ayudaendo.app.fakes.FakeConsentRepository
import com.ayudaendo.app.domain.consent.ConsentPolicy
import com.ayudaendo.app.domain.model.ConsentRecord
import java.time.Instant

class NutritionViewModelTest : MainDispatcherTest() {
    private val checkIns = FakeCheckInRepository()
    private val profiles = FakeProfileRepository(sampleProfile())
    private val gateway = FakeAgentGateway()
    private val plans = FakeNutritionPlanRepository()
    private val consents = FakeConsentRepository(ConsentRecord(ConsentPolicy.CURRENT_VERSION, Instant.EPOCH))
    private val planLock = Mutex()

    private fun viewModel(): NutritionViewModel {
        val context = LoadNutritionContextUseCase(profiles, checkIns, ObserveCycleForecastUseCase(profiles, checkIns), fixedClock(), consents)
        return NutritionViewModel(
            ObserveActivePlanUseCase(plans),
            RequestNutritionPlanUseCase(context, gateway),
            ReplaceMealUseCase(context, gateway, plans),
            AcceptPlanUseCase(plans, planLock),
            ToggleGroceryItemUseCase(plans, planLock),
            ObserveNutritionDisclaimersUseCase(profiles),
        )
    }

    @Test
    fun aGeneratedPlanIsOnlyAProposalUntilTheUserAcceptsIt() = runTest {
        gateway.answer(completed(AgentRequestType.NUTRITION_PLAN, samplePlan()))
        val vm = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }

        vm.setBatchCooking(true)
        vm.generate()

        assertEquals(true, gateway.requests.single().batchCooking)
        val proposal = vm.state.value.proposal!!
        assertNull(proposal.changed)
        assertGroceryParity(proposal.plan)
        assertNull(vm.state.value.active)
        assertNull(plans.active.value)

        vm.accept()

        assertNull(vm.state.value.proposal)
        assertEquals(samplePlan().days, vm.state.value.active!!.days)
        assertGroceryParity(plans.active.value!!)
    }

    @Test
    fun discardingAProposalKeepsTheActivePlan() = runTest {
        plans.active.value = samplePlan().withDeviceGroceryList()
        gateway.answer(completed(AgentRequestType.NUTRITION_PLAN, samplePlan(days = 3)))
        val vm = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }

        vm.generate()
        vm.discard()

        assertNull(vm.state.value.proposal)
        assertEquals(7, vm.state.value.active!!.days.size)
        assertEquals(0, plans.saves)
    }

    @Test
    fun whileARequestIsInFlightTheScreenShowsItAndIgnoresRepeats() = runTest {
        gateway.gate = CompletableDeferred()
        gateway.answer(completed(AgentRequestType.NUTRITION_PLAN, samplePlan()))
        val vm = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }

        vm.generate()
        vm.generate()

        assertEquals(NutritionWork.GENERATING, vm.state.value.working)
        assertEquals(1, gateway.requests.size)
        gateway.gate!!.complete(Unit)
        advanceUntilIdle()
        assertNull(vm.state.value.working)
    }

    @Test
    fun aFailureIsShownWithARetryThatRepeatsTheRequest() = runTest {
        gateway.fail(GatewayFailure.OFFLINE)
        val vm = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }

        vm.generate()
        assertEquals(GatewayFailure.OFFLINE, vm.state.value.failure)
        assertNull(vm.state.value.proposal)

        gateway.answer(completed(AgentRequestType.NUTRITION_PLAN, samplePlan()))
        vm.retry()

        assertNull(vm.state.value.failure)
        assertTrue(vm.state.value.proposal != null)
        assertEquals(2, gateway.requests.size)
    }

    @Test
    fun aRedFlagRoutesToTheEmergencyScreenAndSendsNothing() = runTest {
        checkIns.records.value = mapOf(
            TODAY to DailyCheckIn(TODAY, CheckIn(2, null, 3, 0, BleedingLevel.NONE, setOf(Symptom.FEVER)), null, TrafficLight.RED, SafetyStatus.EMERGENCY_REDIRECT, listOf(EmergencyReason.FEVER)),
        )
        val vm = viewModel()

        vm.events.test {
            vm.generate()
            assertEquals(NutritionEvent.Emergency(listOf(EmergencyReason.FEVER)), awaitItem())
        }
        assertTrue(gateway.requests.isEmpty())
    }

    @Test
    fun replacingAMealShowsTheNewPlanAsAProposalWithTheMealHighlighted() = runTest {
        plans.active.value = samplePlan().withDeviceGroceryList()
        gateway.answer(completed(AgentRequestType.NUTRITION_REPLACE, samplePlan().replacing(2, 1, DAIRY_FREE_MEAL)))
        val vm = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }

        vm.openMeal(ReplaceTarget(2, 1))
        vm.startReplace()
        assertFalse("a blank message cannot be sent", vm.state.value.editor!!.canSend)
        vm.sendReplace()
        assertTrue(gateway.requests.isEmpty())

        vm.setMessage("sin lácteos")
        vm.sendReplace()

        assertNull(vm.state.value.editor)
        val proposal = vm.state.value.proposal!!
        assertEquals(ReplaceTarget(2, 1), proposal.changed)
        assertEquals(DAIRY_FREE_MEAL, proposal.plan.mealAt(2, 1))
        assertEquals("the active plan is unchanged until accepted", samplePlan().days, plans.active.value!!.days)

        vm.discard()
        assertEquals(samplePlan().days, vm.state.value.active!!.days)
    }

    @Test
    fun aReplacementFallbackKeepsTheMenuAndSaysSo() = runTest {
        val active = samplePlan().withDeviceGroceryList()
        plans.active.value = active
        gateway.answer(replaceFallback(active))
        val vm = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }

        vm.openMeal(ReplaceTarget(2, 1))
        vm.startReplace()
        vm.setMessage("sin lácteos")
        vm.sendReplace()

        assertTrue(vm.state.value.replaceUnchanged)
        assertNull(vm.state.value.proposal)
        assertEquals(active, plans.active.value)
        assertEquals(0, plans.saves)
    }

    @Test
    fun checkingAGroceryItemPersistsWithParity() = runTest {
        plans.active.value = samplePlan().withDeviceGroceryList()
        val vm = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }

        val pear = vm.state.value.active!!.groceryList.single { it.item == "pera" }
        vm.setChecked(pear, checked = true)

        assertTrue(plans.active.value!!.groceryList.single { it.item == "pera" }.checked)
        assertTrue(vm.state.value.active!!.groceryList.single { it.item == "pera" }.checked)
        assertGroceryParity(plans.active.value!!)
    }

    @Test
    fun aFailedSaveKeepsTheProposalAndRetrySavesItWithoutANewRequest() = runTest {
        gateway.answer(completed(AgentRequestType.NUTRITION_PLAN, samplePlan()))
        val vm = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
        vm.generate()

        plans.failSave = java.io.IOException("disk")
        vm.accept()

        assertTrue(vm.state.value.saveFailed)
        assertNull("not a network failure", vm.state.value.failure)
        assertTrue(vm.state.value.proposal != null)

        plans.failSave = null
        vm.retry()

        assertEquals("retry saves, it does not ask the server again", 1, gateway.requests.size)
        assertFalse(vm.state.value.saveFailed)
        assertNull(vm.state.value.proposal)
        assertEquals(samplePlan().days, plans.active.value!!.days)
    }

    @Test
    fun eachDisclaimerShowsOnlyWhenItsProfileFlagIsSet() = runTest {
        plans.active.value = samplePlan().withDeviceGroceryList()
        val vm = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
        assertEquals(emptyList<Disclaimer>(), vm.state.value.disclaimers)

        listOf(
            RiskProfile(pregnant = true) to listOf(Disclaimer.PREGNANCY),
            RiskProfile(breastfeeding = true) to listOf(Disclaimer.BREASTFEEDING),
            RiskProfile(anticoagulants = true) to listOf(Disclaimer.ANTICOAGULANTS),
            RiskProfile(pregnant = true, breastfeeding = true, anticoagulants = true) to
                listOf(Disclaimer.ANTICOAGULANTS, Disclaimer.BREASTFEEDING, Disclaimer.PREGNANCY),
            RiskProfile() to emptyList(),
        ).forEach { (risk, expected) ->
            profiles.profile.value = sampleProfile(risk = risk)
            assertEquals("for $risk", expected, vm.state.value.disclaimers)
        }
        assertTrue("read from the local profile, nothing sent", gateway.requests.isEmpty())
    }

    @Test
    fun aFailedSaveReplacesAnEarlierNetworkFailureSoOnlyOneFailureCardShows() = runTest {
        gateway.answer(completed(AgentRequestType.NUTRITION_PLAN, samplePlan()))
        val vm = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
        vm.generate()
        gateway.fail(GatewayFailure.OFFLINE)
        vm.generate()
        assertEquals(GatewayFailure.OFFLINE, vm.state.value.failure)
        assertTrue(vm.state.value.proposal != null)

        plans.failSave = java.io.IOException("disk")
        vm.accept()

        assertTrue(vm.state.value.saveFailed)
        assertNull("the network failure card must not show with the save failure", vm.state.value.failure)
    }

    @Test
    fun aReplacementSentWhileGeneratingIsNotLostOrSent() = runTest {
        plans.active.value = samplePlan().withDeviceGroceryList()
        gateway.gate = CompletableDeferred()
        gateway.answer(completed(AgentRequestType.NUTRITION_PLAN, samplePlan()))
        val vm = viewModel()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
        vm.generate()

        vm.openMeal(ReplaceTarget(1, 0))
        vm.startReplace()
        vm.setMessage("sin lácteos")
        vm.sendReplace()

        assertEquals(1, gateway.requests.size)
        assertEquals("the message stays in the open editor", "sin lácteos", vm.state.value.editor?.message)
        gateway.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, gateway.requests.size)
        assertEquals("sin lácteos", vm.state.value.editor?.message)
    }
}
