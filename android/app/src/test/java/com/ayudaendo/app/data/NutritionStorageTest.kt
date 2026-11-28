package com.ayudaendo.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.ayudaendo.app.data.db.AppDatabase
import com.ayudaendo.app.data.db.NutritionPlanEntity
import com.ayudaendo.app.data.db.RoomInstallTokenStore
import com.ayudaendo.app.data.db.RoomNutritionPlanRepository
import com.ayudaendo.app.domain.nutrition.withDeviceGroceryList
import com.ayudaendo.app.fakes.samplePlan
import com.ayudaendo.shared.model.AgentJson
import com.ayudaendo.shared.model.WeeklyNutritionPlan
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NutritionStorageTest {
    private lateinit var db: AppDatabase
    private lateinit var plans: RoomNutritionPlanRepository

    @Before
    fun setUp() {
        db = AppDatabase.create(ApplicationProvider.getApplicationContext<Context>(), name = null, openHelperFactory = null)
        plans = RoomNutritionPlanRepository(db.nutritionPlanDao())
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun theActivePlanIsOneRowOfSharedPlanJsonWithItsSchemaVersion() = runTest {
        val plan = samplePlan().withDeviceGroceryList()

        plans.saveActive(plan)
        plans.saveActive(plan.copy(seasonalityNotes = listOf("Otra nota")))

        val row = db.nutritionPlanDao().get()!!
        assertEquals(RoomNutritionPlanRepository.PLAN_SCHEMA_VERSION, row.schemaVersion)
        assertEquals(plan.copy(seasonalityNotes = listOf("Otra nota")), AgentJson.json.decodeFromString(WeeklyNutritionPlan.serializer(), row.planJson))
        assertEquals(plan.copy(seasonalityNotes = listOf("Otra nota")), plans.getActive())
    }

    @Test
    fun observersSeeTheAcceptedPlan() = runTest {
        plans.observeActive().test {
            assertNull(awaitItem())
            plans.saveActive(samplePlan())
            assertEquals(samplePlan(), awaitItem())
        }
    }

    @Test
    fun aRowItCannotReadIsTreatedAsNoPlanInsteadOfCrashing() = runTest {
        db.nutritionPlanDao().upsert(NutritionPlanEntity(schemaVersion = 99, planJson = AgentJson.json.encodeToString(WeeklyNutritionPlan.serializer(), samplePlan())))
        assertNull(plans.getActive())

        db.nutritionPlanDao().upsert(NutritionPlanEntity(schemaVersion = RoomNutritionPlanRepository.PLAN_SCHEMA_VERSION, planJson = "{\"days\":"))
        assertNull(plans.getActive())
    }

    @Test
    fun theInstallTokenIsStoredInTheEncryptedDatabaseAndCleared() = runTest {
        val tokens = RoomInstallTokenStore(db.installTokenDao())
        assertNull(tokens.get())

        tokens.save("tok-1")
        tokens.save("tok-2")
        assertEquals("tok-2", tokens.get())

        tokens.clear()
        assertNull(tokens.get())
    }
}
