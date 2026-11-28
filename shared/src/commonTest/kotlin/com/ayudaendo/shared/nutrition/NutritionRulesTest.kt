package com.ayudaendo.shared.nutrition

import com.ayudaendo.shared.checkIn
import com.ayudaendo.shared.cycle.CycleInputs
import com.ayudaendo.shared.gateway.GatewayFailure
import com.ayudaendo.shared.ingredient
import com.ayudaendo.shared.model.AgentArtifact
import com.ayudaendo.shared.model.AgentJson
import com.ayudaendo.shared.model.AgentRequestType
import com.ayudaendo.shared.model.AgentResponse
import com.ayudaendo.shared.model.AgentSamples
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.MeasureUnit
import com.ayudaendo.shared.model.ReplaceTarget
import com.ayudaendo.shared.model.RiskProfile
import com.ayudaendo.shared.model.WeeklyNutritionPlan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NutritionRulesTest {
    private fun response(text: String): AgentResponse = AgentJson.json.decodeFromString(AgentResponse.serializer(), text)

    private val plan: WeeklyNutritionPlan = AgentJson.json.decodeFromString(WeeklyNutritionPlan.serializer(), AgentSamples.PLAN)
    private val target = ReplaceTarget(dayIndex = 1, mealIndex = 0)
    private val emergency = response(AgentSamples.EMERGENCY_RESPONSE)
    private val planFallback = response(AgentSamples.FALLBACK_PROVIDER_UNAVAILABLE).let {
        (it as AgentResponse.Fallback).copy(requestType = AgentRequestType.NUTRITION_PLAN)
    }
    private val completedPlan = response(AgentSamples.COMPLETED_NUTRITION_PLAN) as AgentResponse.Completed
    private val completedReplace = response(AgentSamples.COMPLETED_NUTRITION_REPLACE) as AgentResponse.Completed

    private fun replaced(meal: Int = 0, name: String = "Crema de zanahoria"): WeeklyNutritionPlan {
        val day = plan.days[0]
        val changed = day.meals[meal].copy(name = name, ingredients = listOf(ingredient("Zanahoria", 200.0, MeasureUnit.G)))
        return plan.copy(days = listOf(day.copy(meals = day.meals.toMutableList().also { it[meal] = changed })) + plan.days.drop(1))
    }

    private fun completedReplaceWith(candidate: WeeklyNutritionPlan) = completedReplace.copy(result = AgentArtifact.NutritionPlan(candidate))

    @Test
    fun theDeviceGroceryListReplacesAnyServerListAndKeepsTicksByItemAndUnit() {
        val serverList = plan.groceryList.map { it.copy(quantity = 1.0) }
        val derived = plan.copy(groceryList = serverList).withDeviceGroceryList()
        assertEquals(GroceryConsolidator.consolidate(plan.days), derived.groceryList)
        assertTrue(GroceryParity.violations(derived.days, derived.groceryList).isEmpty())

        val ticked = derived.groceryList.map { it.copy(checked = it.item == "salmon") }
        assertEquals(ticked, plan.withDeviceGroceryList(ticked).groceryList)
    }

    @Test
    fun aPlanEmergencyIsAnEmergencyWithTheEdgeReasons() {
        assertEquals(NutritionOutcome.Emergency(listOf(EmergencyReason.FEVER)), NutritionRules.planOutcome(emergency))
    }

    @Test
    fun aPlanFallbackIsUnavailable() {
        assertEquals(NutritionOutcome.Failed(GatewayFailure.UNAVAILABLE), NutritionRules.planOutcome(planFallback))
    }

    @Test
    fun aCompletedPlanIsAProposalWithTheGroceryListDerivedOnTheDevice() {
        val proposal = NutritionRules.planOutcome(completedPlan)
        assertEquals(NutritionOutcome.Proposal(plan.withDeviceGroceryList(), changed = null), proposal)
    }

    @Test
    fun aCompletedEmptyPlanIsMalformed() {
        val empty = completedPlan.copy(result = AgentArtifact.NutritionPlan(plan.copy(days = emptyList(), groceryList = emptyList())))
        assertEquals(NutritionOutcome.Failed(GatewayFailure.MALFORMED), NutritionRules.planOutcome(empty))
    }

    @Test
    fun aCompletedPlanAnsweredAsAnotherRequestTypeIsMalformed() {
        val wrongType = completedPlan.copy(requestType = AgentRequestType.NUTRITION_REPLACE)
        assertEquals(NutritionOutcome.Failed(GatewayFailure.MALFORMED), NutritionRules.planOutcome(wrongType))
    }

    @Test
    fun aReplacementChangingOnlyTheTargetIsAProposalKeepingTheCurrentTicks() {
        val current = plan.withDeviceGroceryList().let { it.copy(groceryList = it.groceryList.map { line -> line.copy(checked = line.item == "salmon") }) }
        val candidate = replaced()

        val outcome = NutritionRules.replaceOutcome(completedReplaceWith(candidate), current, target)

        val proposal = assertNotNull(outcome as? NutritionOutcome.Proposal)
        assertEquals(target, proposal.changed)
        assertEquals(candidate.days, proposal.plan.days)
        assertEquals(true, proposal.plan.groceryList.single { it.item == "salmon" }.checked)
        assertTrue(GroceryParity.violations(proposal.plan.days, proposal.plan.groceryList).isEmpty())
    }

    @Test
    fun aReplacementTouchingAnotherMealOrTheNotesOrNothingIsNotTrusted() {
        assertTrue(NutritionRules.onlyTargetChanged(plan, replaced(), target))
        assertEquals(false, NutritionRules.onlyTargetChanged(plan, replaced(meal = 1), target), "another meal changed")
        assertEquals(false, NutritionRules.onlyTargetChanged(plan, plan, target), "the target did not change")
        assertEquals(false, NutritionRules.onlyTargetChanged(plan, replaced().copy(seasonalityNotes = listOf("Otra nota.")), target))
        assertEquals(false, NutritionRules.onlyTargetChanged(plan, replaced().copy(days = replaced().days.take(1)), target), "a day was dropped")
        val disabled = replaced().let { it.copy(days = listOf(it.days[0]) + it.days[1].copy(enabled = true)) }
        assertEquals(false, NutritionRules.onlyTargetChanged(plan, disabled, target), "a day was enabled")

        assertEquals(NutritionOutcome.Unchanged, NutritionRules.replaceOutcome(completedReplaceWith(replaced(meal = 1)), plan, target))
        assertEquals(NutritionOutcome.Unchanged, NutritionRules.replaceOutcome(completedReplaceWith(plan), plan, target))
    }

    @Test
    fun aReplacementAnsweredAsAnotherRequestTypeIsNotTrusted() {
        val wrongType = completedPlan.copy(result = AgentArtifact.NutritionPlan(replaced()))
        assertEquals(NutritionOutcome.Unchanged, NutritionRules.replaceOutcome(wrongType, plan, target))
    }

    @Test
    fun aReplacementFallbackChangesNothingAndAnEmergencyIsAnEmergency() {
        assertEquals(NutritionOutcome.Unchanged, NutritionRules.replaceOutcome(response(AgentSamples.FALLBACK_AUDIT_REJECTED), plan, target))
        assertEquals(NutritionOutcome.Emergency(listOf(EmergencyReason.FEVER)), NutritionRules.replaceOutcome(emergency, plan, target))
    }

    @Test
    fun theReplaceRequestTrimsTheMessageAndIsNullWhenThereIsNothingToSend() {
        val request = assertNotNull(NutritionRules.replaceRequest(plan, target, "  sin pescado  ", checkIn(), RiskProfile(), null))
        assertEquals(AgentRequestType.NUTRITION_REPLACE, request.type)
        assertEquals("sin pescado", request.message)
        assertEquals(target, request.replaceTarget)

        assertNull(NutritionRules.replaceRequest(plan, target, "   ", checkIn(), RiskProfile(), null), "blank message")
        assertNull(NutritionRules.replaceRequest(plan, ReplaceTarget(5, 0), "sin pescado", checkIn(), RiskProfile(), null), "missing target")
    }

    @Test
    fun projectedPhasesAreTodayAndTheNextSixDays() {
        assertNull(NutritionRules.projectedPhases(null))
        val forecast = assertNotNull(CycleInputs.forecast(20_000, 20_000 - 3, 28, 5, emptyList()))

        val phases = assertNotNull(NutritionRules.projectedPhases(forecast))

        assertEquals(NutritionRules.PLAN_DAYS, phases.size)
        assertEquals((listOf(forecast.today) + forecast.projection).take(7).map { it.phase }, phases)
    }
}
