package com.ayudaendo.app.domain

import com.ayudaendo.app.data.FakeTokenStore
import com.ayudaendo.app.data.ScriptedTransport
import com.ayudaendo.app.data.network.HttpAgentGateway
import com.ayudaendo.app.data.network.HttpReply
import com.ayudaendo.app.domain.cycle.ObserveCycleForecastUseCase
import com.ayudaendo.app.domain.model.DailyCheckIn
import com.ayudaendo.app.domain.nutrition.AcceptPlanUseCase
import com.ayudaendo.app.domain.nutrition.LoadNutritionContextUseCase
import com.ayudaendo.app.domain.nutrition.ObserveActivePlanUseCase
import com.ayudaendo.app.domain.nutrition.ReplaceMealUseCase
import com.ayudaendo.app.domain.nutrition.RequestNutritionPlanUseCase
import com.ayudaendo.app.domain.nutrition.ToggleGroceryItemUseCase
import com.ayudaendo.app.domain.port.GatewayFailure
import com.ayudaendo.app.fakes.DAIRY_FREE_MEAL
import com.ayudaendo.app.fakes.FakeAgentGateway
import com.ayudaendo.app.fakes.FakeCheckInRepository
import com.ayudaendo.app.fakes.FakeConsentRepository
import com.ayudaendo.app.domain.consent.ConsentPolicy
import com.ayudaendo.app.domain.model.ConsentRecord
import java.time.Instant
import com.ayudaendo.app.fakes.FakeNutritionPlanRepository
import com.ayudaendo.app.fakes.FakeProfileRepository
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.fakes.completed
import com.ayudaendo.app.fakes.edgeEmergency
import com.ayudaendo.app.fakes.fixedClock
import com.ayudaendo.app.fakes.planFallback
import com.ayudaendo.app.fakes.replaceFallback
import com.ayudaendo.app.fakes.replacing
import com.ayudaendo.app.fakes.samplePlan
import com.ayudaendo.app.fakes.sampleProfile
import com.ayudaendo.shared.model.AgentJson
import com.ayudaendo.shared.model.AgentRequestType
import com.ayudaendo.shared.model.AgentResponse
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.MeasureUnit
import com.ayudaendo.shared.model.PainOnset
import com.ayudaendo.shared.model.ReplaceTarget
import com.ayudaendo.shared.model.RiskProfile
import com.ayudaendo.shared.model.SafetyStatus
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.model.WeeklyNutritionPlan
import com.ayudaendo.shared.nutrition.GroceryConsolidator
import com.ayudaendo.shared.nutrition.GroceryParity
import com.ayudaendo.shared.nutrition.NutritionOutcome
import com.ayudaendo.shared.nutrition.withDeviceGroceryList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** SAF-4 for every mutation: every ingredient of the enabled days is on the list and nothing else is. */
fun assertGroceryParity(plan: WeeklyNutritionPlan) {
    assertEquals(emptyList<String>(), GroceryParity.violations(plan.days, plan.groceryList))
    assertFalse("a server list was trusted", plan.groceryList.any { it.item == "chocolate" })
}

class NutritionUseCasesTest {
    private val checkIns = FakeCheckInRepository()
    private val profiles = FakeProfileRepository(sampleProfile(lastPeriodStart = TODAY.minusDays(25), risk = RiskProfile(breastfeeding = true)))
    private val gateway = FakeAgentGateway()
    private val plans = FakeNutritionPlanRepository()
    private val consents = FakeConsentRepository(ConsentRecord(ConsentPolicy.CURRENT_VERSION, Instant.EPOCH))
    private val context = LoadNutritionContextUseCase(profiles, checkIns, ObserveCycleForecastUseCase(profiles, checkIns), fixedClock(), consents)
    private val requestPlan = RequestNutritionPlanUseCase(context, gateway)
    private val replaceMeal = ReplaceMealUseCase(context, gateway, plans)
    private val planLock = Mutex()
    private val accept = AcceptPlanUseCase(plans, planLock)
    private val toggle = ToggleGroceryItemUseCase(plans, planLock)

    private val calm = CheckIn(3, null, 4, 1, BleedingLevel.LIGHT, emptySet())

    private fun storeToday(checkIn: CheckIn, note: String? = null, status: SafetyStatus = SafetyStatus.SAFE, reasons: List<EmergencyReason> = emptyList()) {
        checkIns.records.value = mapOf(TODAY to DailyCheckIn(TODAY, checkIn, note, TrafficLight.GREEN, status, reasons))
    }

    @Test
    fun planRequestCarriesTodaysCheckInRiskProfileAndEachDaysProjectedPhase() = runTest {
        storeToday(calm)
        gateway.answer(completed(AgentRequestType.NUTRITION_PLAN, samplePlan()))

        requestPlan(batchCooking = true)

        val forecast = ObserveCycleForecastUseCase(profiles, checkIns)(TODAY).first()!!
        val expected = (listOf(forecast.today) + forecast.projection).take(7).map { it.phase }
        val request = gateway.requests.single()
        assertEquals(AgentRequestType.NUTRITION_PLAN, request.type)
        assertEquals(calm, request.checkIn)
        assertEquals(RiskProfile(breastfeeding = true), request.profile)
        assertEquals(forecast.state.currentPhase, request.currentPhase)
        assertEquals(expected, request.projectedPhases)
        assertTrue("day 1..7 cross a phase change, so phases differ per day", expected.toSet().size > 1)
        assertEquals(true, request.batchCooking)
        assertNull("the note never leaves the device", request.message)
    }

    @Test
    fun withoutTheCurrentConsentNoMenuRequestIsSent() = runTest {
        storeToday(calm)
        plans.active.value = samplePlan()
        for (record in listOf(null, ConsentRecord(ConsentPolicy.CURRENT_VERSION - 1, Instant.EPOCH))) {
            consents.record.value = record
            assertEquals(NutritionOutcome.Failed(GatewayFailure.UNAVAILABLE), requestPlan(batchCooking = false))
            assertEquals(NutritionOutcome.Failed(GatewayFailure.UNAVAILABLE), replaceMeal(ReplaceTarget(1, 0), "sin lácteos"))
        }
        assertEquals("nothing reaches the gateway without the current consent", emptyList<Any>(), gateway.requests)
    }

    @Test
    fun aRedFlagIsAnEmergencyEvenWithoutConsent() = runTest {
        consents.record.value = null
        storeToday(calm, status = SafetyStatus.EMERGENCY_REDIRECT, reasons = listOf(EmergencyReason.FEVER))

        // SAF-1: the on-device triage runs before the consent check, so the emergency is never hidden.
        assertEquals(NutritionOutcome.Emergency(listOf(EmergencyReason.FEVER)), requestPlan(batchCooking = false))
        assertEquals(emptyList<Any>(), gateway.requests)
    }

    @Test
    fun withoutACheckInTodayTheRequestUsesTheNeutralCheckIn() = runTest {
        gateway.answer(completed(AgentRequestType.NUTRITION_PLAN, samplePlan()))

        requestPlan(batchCooking = false)

        assertEquals(LoadNutritionContextUseCase.NEUTRAL_CHECK_IN, gateway.requests.single().checkIn)
        assertEquals(false, gateway.requests.single().batchCooking)
    }

    @Test
    fun aRedFlagCheckInTodayRoutesToEmergencyAndSendsNothing() = runTest {
        storeToday(CheckIn(10, PainOnset.SUDDEN, 2, 2, BleedingLevel.NONE, emptySet()))

        val outcome = requestPlan(batchCooking = false)

        assertEquals(NutritionOutcome.Emergency(listOf(EmergencyReason.SUDDEN_SEVERE_PAIN)), outcome)
        assertTrue(gateway.requests.isEmpty())
    }

    @Test
    fun aRedFlagInTodaysNoteRoutesToEmergencyAndSendsNothing() = runTest {
        storeToday(calm, note = "Esta mañana me he desmayado")

        val outcome = requestPlan(batchCooking = false)

        assertEquals(NutritionOutcome.Emergency(listOf(EmergencyReason.SYNCOPE)), outcome)
        assertTrue(gateway.requests.isEmpty())
    }

    @Test
    fun theEdgeEmergencyRedirectRoutesToEmergency() = runTest {
        gateway.answer(edgeEmergency(AgentRequestType.NUTRITION_PLAN, listOf(EmergencyReason.FEVER)))

        assertEquals(NutritionOutcome.Emergency(listOf(EmergencyReason.FEVER)), requestPlan(batchCooking = false))
    }

    @Test
    fun aCompletedPlanIsAProposalWithTheGroceryListDerivedOnTheDevice() = runTest {
        gateway.answer(completed(AgentRequestType.NUTRITION_PLAN, samplePlan()))

        val outcome = requestPlan(batchCooking = false) as NutritionOutcome.Proposal

        assertNull(outcome.changed)
        assertEquals(GroceryConsolidator.consolidate(samplePlan().days), outcome.plan.groceryList)
        assertGroceryParity(outcome.plan)
        assertNull("a proposal is not stored until accepted", plans.active.value)
    }

    @Test
    fun aFallbackOrATransportFailureIsATypedFailureWithNoPlan() = runTest {
        gateway.answer(planFallback())
        assertEquals(NutritionOutcome.Failed(GatewayFailure.UNAVAILABLE), requestPlan(batchCooking = false))

        GatewayFailure.entries.forEach { reason ->
            gateway.fail(reason)
            assertEquals(NutritionOutcome.Failed(reason), requestPlan(batchCooking = false))
        }
        assertNull(plans.active.value)
    }

    @Test
    fun aCompletedEnvelopeWithAnEmptyPlanIsMalformed() = runTest {
        gateway.answer(completed(AgentRequestType.NUTRITION_PLAN, WeeklyNutritionPlan(emptyList(), emptyList(), emptyList())))

        assertEquals(NutritionOutcome.Failed(GatewayFailure.MALFORMED), requestPlan(batchCooking = false))
    }

    @Test
    fun acceptingAProposalStoresItWithParity() = runTest {
        accept(samplePlan())

        val stored = plans.active.value!!
        assertEquals(samplePlan().days, stored.days)
        assertGroceryParity(stored)
    }

    @Test
    fun checkingAGroceryItemPersistsAndKeepsParity() = runTest {
        accept(samplePlan())

        toggle("calabacin", MeasureUnit.G, checked = true)

        val stored = plans.active.value!!
        assertGroceryParity(stored)
        assertEquals(listOf("calabacin"), stored.groceryList.filter { it.checked }.map { it.item })

        toggle("calabacin", MeasureUnit.G, checked = false)
        assertTrue(plans.active.value!!.groceryList.none { it.checked })
        assertGroceryParity(plans.active.value!!)
    }

    @Test
    fun observingTheActivePlanAlwaysRederivesTheList() = runTest {
        plans.active.value = samplePlan()

        assertGroceryParity(ObserveActivePlanUseCase(plans)().first()!!)
    }

    @Test
    fun replaceSendsTheActivePlanTheTargetAndTheMessage() = runTest {
        accept(samplePlan())
        val active = plans.active.value!!
        gateway.answer(completed(AgentRequestType.NUTRITION_REPLACE, active.replacing(2, 1, DAIRY_FREE_MEAL)))

        replaceMeal(ReplaceTarget(2, 1), "sin lácteos")

        val request = gateway.requests.single()
        assertEquals(AgentRequestType.NUTRITION_REPLACE, request.type)
        assertEquals(ReplaceTarget(2, 1), request.replaceTarget)
        assertEquals("sin lácteos", request.message)
        assertEquals(active, request.currentPlan)
        assertGroceryParity(request.currentPlan!!)
        assertNull(request.projectedPhases)
    }

    @Test
    fun aCompletedReplacementIsAProposalWithTheChangedMealAndCheckedItemsKept() = runTest {
        accept(samplePlan())
        toggle("pera", MeasureUnit.UNIT, checked = true)
        gateway.answer(completed(AgentRequestType.NUTRITION_REPLACE, samplePlan().replacing(2, 1, DAIRY_FREE_MEAL)))

        val outcome = replaceMeal(ReplaceTarget(2, 1), "sin lácteos") as NutritionOutcome.Proposal

        assertEquals(ReplaceTarget(2, 1), outcome.changed)
        assertEquals(DAIRY_FREE_MEAL, outcome.plan.mealAt(2, 1))
        assertGroceryParity(outcome.plan)
        assertTrue(outcome.plan.groceryList.single { it.item == "pera" }.checked)
        assertTrue(outcome.plan.groceryList.any { it.item == "huevo" })

        accept(outcome.plan, replacement = true)
        assertGroceryParity(plans.active.value!!)
        assertTrue(plans.active.value!!.groceryList.single { it.item == "pera" }.checked)
    }

    @Test
    fun aReplacementFallbackChangesNothing() = runTest {
        accept(samplePlan())
        val before = plans.active.value
        gateway.answer(replaceFallback(before!!))

        assertEquals(NutritionOutcome.Unchanged, replaceMeal(ReplaceTarget(2, 1), "sin lácteos"))
        assertEquals(before, plans.active.value)
    }

    @Test
    fun aReplacementThatTouchesAnotherMealIsNotTrusted() = runTest {
        accept(samplePlan())
        val sneaky = samplePlan().replacing(2, 1, DAIRY_FREE_MEAL).replacing(3, 0, DAIRY_FREE_MEAL)
        gateway.answer(completed(AgentRequestType.NUTRITION_REPLACE, sneaky))

        assertEquals(NutritionOutcome.Unchanged, replaceMeal(ReplaceTarget(2, 1), "sin lácteos"))
    }

    @Test
    fun aReplacementThatChangesTheSeasonalityNotesIsNotTrusted() = runTest {
        accept(samplePlan())
        val before = plans.active.value
        val rewritten = samplePlan().replacing(2, 1, DAIRY_FREE_MEAL).copy(seasonalityNotes = listOf("Texto nuevo que nadie ha pedido."))
        gateway.answer(completed(AgentRequestType.NUTRITION_REPLACE, rewritten))

        assertEquals(NutritionOutcome.Unchanged, replaceMeal(ReplaceTarget(2, 1), "sin lácteos"))
        assertEquals(before, plans.active.value)
        assertEquals("only the first accept was stored", 1, plans.saves)
    }

    @Test
    fun acceptingCarriesTheActivePlansCheckedLinesOverTheProposalsSnapshot() = runTest {
        accept(samplePlan())
        toggle("calabaza", MeasureUnit.G, checked = true)
        // The proposal was built from a snapshot where "calabaza" was not ticked yet and "pera" still was.
        val snapshot = samplePlan().replacing(2, 1, DAIRY_FREE_MEAL).withDeviceGroceryList()
            .let { p -> p.copy(groceryList = p.groceryList.map { if (it.item == "pera") it.copy(checked = true) else it }) }
        toggle("pera", MeasureUnit.UNIT, checked = false)

        accept(snapshot, replacement = true)

        val stored = plans.active.value!!
        assertEquals(DAIRY_FREE_MEAL, stored.mealAt(2, 1))
        assertGroceryParity(stored)
        assertEquals(listOf("calabaza"), stored.groceryList.filter { it.checked }.map { it.item })
    }

    @Test
    fun acceptingANewWeekStartsItsGroceryListUnticked() = runTest {
        accept(samplePlan())
        toggle("pera", MeasureUnit.UNIT, checked = true)

        accept(samplePlan().replacing(2, 1, DAIRY_FREE_MEAL).withDeviceGroceryList())

        val stored = plans.active.value!!
        assertGroceryParity(stored)
        assertTrue("last week's ticks must not carry into a new week", stored.groceryList.none { it.checked })
    }

    @Test
    fun aToggleDuringAnAcceptIsNeitherLostNorRevertsThePlan() = runTest {
        accept(samplePlan())
        val proposal = samplePlan().replacing(2, 1, DAIRY_FREE_MEAL).withDeviceGroceryList()
        plans.saveGate = CompletableDeferred()

        // The toggle reads the old plan and is stored late; the accept starts while it is still in flight.
        val ticking = launch { toggle("pera", MeasureUnit.UNIT, checked = true) }
        val accepting = launch { accept(proposal, replacement = true) }
        runCurrent()
        plans.saveGate!!.complete(Unit)
        ticking.join()
        accepting.join()

        val stored = plans.active.value!!
        assertEquals("the accepted plan was overwritten", DAIRY_FREE_MEAL, stored.mealAt(2, 1))
        assertGroceryParity(stored)
        assertTrue("the tick was lost", stored.groceryList.single { it.item == "pera" }.checked)
    }

    @Test
    fun aRedFlagInTheReplaceMessageRoutesToEmergencyAndSendsNothing() = runTest {
        accept(samplePlan())

        val outcome = replaceMeal(ReplaceTarget(2, 1), "tengo fiebre, algo suave")

        assertEquals(NutritionOutcome.Emergency(listOf(EmergencyReason.FEVER)), outcome)
        assertTrue(gateway.requests.isEmpty())
    }

    @Test
    fun aReplacementTransportFailureIsATypedFailure() = runTest {
        accept(samplePlan())
        gateway.fail(GatewayFailure.TIMEOUT)

        assertEquals(NutritionOutcome.Failed(GatewayFailure.TIMEOUT), replaceMeal(ReplaceTarget(2, 1), "sin lácteos"))
    }

    @Test
    fun theCheckInNoteIsNeverInAnySerializedRequestBody() = runTest {
        storeToday(calm, note = "Nota privada: hoy he discutido con Lucía y he dormido fatal")
        plans.active.value = samplePlan()
        fun ok(type: AgentRequestType) =
            HttpReply(200, AgentJson.json.encodeToString(AgentResponse.serializer(), completed(type, samplePlan())))
        val transport = ScriptedTransport(
            HttpReply(201, """{"install_token":"tok-1"}"""),
            ok(AgentRequestType.NUTRITION_PLAN),
            ok(AgentRequestType.NUTRITION_REPLACE),
        )
        // The real HTTP client on a scripted transport: what is asserted is the exact body bytes sent.
        val http = HttpAgentGateway("http://10.0.2.2:8787", FakeTokenStore(), transport, StandardTestDispatcher(testScheduler))

        RequestNutritionPlanUseCase(context, http)(batchCooking = false)
        ReplaceMealUseCase(context, http, plans)(ReplaceTarget(2, 1), "sin lácteos")

        val bodies = transport.exchanges.mapNotNull { it.body }
        assertEquals("one plan and one replace request were sent", 2, bodies.size)
        bodies.forEach { body ->
            listOf("Nota privada", "Lucía", "dormido").forEach { fragment ->
                assertFalse("the note left the device in $body", body.contains(fragment))
            }
            assertFalse("no note field at all", body.contains("\"note\""))
        }
        assertTrue("the replace message is the only free text sent", bodies[1].contains("\"message\":\"sin lácteos\""))
    }
}
