package com.ayudaendo.app.data.db

import com.ayudaendo.app.data.network.InstallTokenStore
import com.ayudaendo.app.domain.port.NutritionPlanRepository
import com.ayudaendo.shared.model.AgentJson
import com.ayudaendo.shared.model.WeeklyNutritionPlan
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * The accepted weekly menu, one row of shared `WeeklyNutritionPlan` JSON in the encrypted database (PRIV-1).
 * A row that cannot be read (an unknown [PLAN_SCHEMA_VERSION] or broken JSON) is treated as "no plan": the user
 * can ask for a new menu instead of the screen crashing.
 */
class RoomNutritionPlanRepository(private val dao: NutritionPlanDao) : NutritionPlanRepository {
    override fun observeActive(): Flow<WeeklyNutritionPlan?> = dao.observe().map { it?.toPlan() }.distinctUntilChanged()

    override suspend fun getActive(): WeeklyNutritionPlan? = dao.get()?.toPlan()

    override suspend fun saveActive(plan: WeeklyNutritionPlan) = dao.upsert(
        NutritionPlanEntity(
            schemaVersion = PLAN_SCHEMA_VERSION,
            planJson = AgentJson.json.encodeToString(WeeklyNutritionPlan.serializer(), plan),
        ),
    )

    private fun NutritionPlanEntity.toPlan(): WeeklyNutritionPlan? {
        if (schemaVersion != PLAN_SCHEMA_VERSION) return null
        return try {
            AgentJson.json.decodeFromString(WeeklyNutritionPlan.serializer(), planJson)
        } catch (_: IllegalArgumentException) {
            // Broken JSON (SerializationException) or a contract rule of the shared model failed on decode.
            // Not logged: the JSON describes the user's menu.
            null
        }
    }

    companion object {
        /** Version of the stored JSON shape: the Phase 5 `WeeklyNutritionPlan` contract. */
        const val PLAN_SCHEMA_VERSION: Int = 1
    }
}

/** The install token lives in the same encrypted database, so "Borrar todos mis datos" also forgets the install id. */
class RoomInstallTokenStore(private val dao: InstallTokenDao) : InstallTokenStore {
    override suspend fun get(): String? = dao.get()?.token

    override suspend fun save(token: String) = dao.upsert(InstallTokenEntity(token = token))

    override suspend fun clear() = dao.clear()
}
