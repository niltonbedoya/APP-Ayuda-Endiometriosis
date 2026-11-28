package com.ayudaendo.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.data.db.AppDatabase
import com.ayudaendo.app.data.db.RoomCheckInRepository
import com.ayudaendo.app.data.db.RoomConsentRepository
import com.ayudaendo.app.data.db.RoomInstallTokenStore
import com.ayudaendo.app.data.db.RoomMedicalReportRepository
import com.ayudaendo.app.domain.report.MedicalReport
import com.ayudaendo.shared.model.AgentJson
import com.ayudaendo.shared.model.WeeklyNutritionPlan
import com.ayudaendo.app.data.db.RoomNutritionPlanRepository
import com.ayudaendo.app.data.db.RoomProfileRepository
import com.ayudaendo.app.domain.model.ConsentRecord
import com.ayudaendo.app.domain.model.DailyCheckIn
import com.ayudaendo.app.domain.model.UserProfile
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.fakes.samplePlan
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.PainOnset
import com.ayudaendo.shared.model.RiskProfile
import com.ayudaendo.shared.model.SafetyStatus
import com.ayudaendo.shared.model.Symptom
import com.ayudaendo.shared.model.TrafficLight
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant

/**
 * Migrations run against the exported schema history (`android/app/schemas/`): the version-1 database is
 * built from `1.json` exactly as Room created it on devices, filled with Phase 2 rows, then opened by the
 * current [AppDatabase]. Room validates the migrated schema against the current entities on open.
 */
@RunWith(AndroidJUnit4::class)
class AppDatabaseMigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val name = "migration-test.db"

    @After
    fun cleanUp() {
        context.deleteDatabase(name)
    }

    private fun schema(version: Int): File {
        val dir = System.getProperty("room.schemaDir") ?: "schemas"
        return File(dir, "${AppDatabase::class.java.name}/$version.json")
    }

    /** Creates the database of [version] from its exported schema, like Room's MigrationTestHelper does. */
    private fun createFromSchema(version: Int, fill: SQLiteDatabase.() -> Unit) {
        val database = Json.parseToJsonElement(schema(version).readText()).jsonObject.getValue("database").jsonObject
        val file = context.getDatabasePath(name).apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            database.getValue("entities").jsonArray.forEach { entity ->
                val table = entity.jsonObject.getValue("tableName").jsonPrimitive.content
                db.execSQL(entity.jsonObject.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table))
            }
            database.getValue("setupQueries").jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
            db.version = version
            db.fill()
        }
    }

    @Test
    fun version1To2KeepsEveryCheckInProfileAndConsentAndAddsTheNutritionTables() = runTest {
        createFromSchema(1) {
            execSQL(
                "INSERT INTO check_ins VALUES ('2026-11-27', 10, 'SUDDEN', 2, 1, 'VERY_HEAVY', 'FEVER,SYNCOPE', 'nota sintética', 'RED', " +
                    "'EMERGENCY_REDIRECT', 'ABNORMAL_HEAVY_BLEEDING,FEVER,SUDDEN_SEVERE_PAIN,SYNCOPE')",
            )
            execSQL("INSERT INTO check_ins VALUES ('2026-11-28', 2, NULL, 4, 0, 'NONE', '', NULL, 'GREEN', 'SAFE', '')")
            execSQL("INSERT INTO profile VALUES (0, '2026-11-06', 29, 6, 0, 1, 1)")
            execSQL("INSERT INTO consent VALUES (0, 1, 1764288000000)")
        }

        val db = AppDatabase.create(context, name, openHelperFactory = null)
        try {
            val checkIns = RoomCheckInRepository(db.checkInDao()).observeRange(TODAY.minusDays(1), TODAY).first()
            assertEquals(
                listOf(
                    DailyCheckIn(
                        date = TODAY.minusDays(1),
                        checkIn = CheckIn(10, PainOnset.SUDDEN, 2, 1, BleedingLevel.VERY_HEAVY, setOf(Symptom.FEVER, Symptom.SYNCOPE)),
                        note = "nota sintética",
                        trafficLight = TrafficLight.RED,
                        safetyStatus = SafetyStatus.EMERGENCY_REDIRECT,
                        emergencyReasons = listOf(
                            EmergencyReason.ABNORMAL_HEAVY_BLEEDING,
                            EmergencyReason.FEVER,
                            EmergencyReason.SUDDEN_SEVERE_PAIN,
                            EmergencyReason.SYNCOPE,
                        ),
                    ),
                    DailyCheckIn(TODAY, CheckIn(2, null, 4, 0, BleedingLevel.NONE, emptySet()), null, TrafficLight.GREEN, SafetyStatus.SAFE, emptyList()),
                ),
                checkIns,
            )
            assertEquals(
                UserProfile(TODAY.minusDays(22), 29, 6, RiskProfile(pregnant = false, breastfeeding = true, anticoagulants = true)),
                RoomProfileRepository(db.profileDao()).get(),
            )
            assertEquals(ConsentRecord(1, Instant.ofEpochMilli(1764288000000)), RoomConsentRepository(db.consentDao()).observe().first())

            val plans = RoomNutritionPlanRepository(db.nutritionPlanDao())
            val tokens = RoomInstallTokenStore(db.installTokenDao())
            assertNull(plans.getActive())
            assertNull(tokens.get())
            plans.saveActive(samplePlan())
            tokens.save("tok-1")
            assertEquals(samplePlan(), plans.getActive())
            assertEquals("tok-1", tokens.get())
        } finally {
            db.close()
        }
    }

    @Test
    fun version2To3KeepsEveryRowAndAddsAnEmptyMedicalReportTable() = runTest {
        val planJson = AgentJson.json.encodeToString(WeeklyNutritionPlan.serializer(), samplePlan())
        createFromSchema(2) {
            execSQL(
                "INSERT INTO check_ins VALUES ('2026-11-27', 10, 'SUDDEN', 2, 1, 'VERY_HEAVY', 'FEVER,SYNCOPE', 'nota sintética', 'RED', " +
                    "'EMERGENCY_REDIRECT', 'ABNORMAL_HEAVY_BLEEDING,FEVER,SUDDEN_SEVERE_PAIN,SYNCOPE')",
            )
            execSQL("INSERT INTO check_ins VALUES ('2026-11-28', 2, NULL, 4, 0, 'NONE', '', NULL, 'GREEN', 'SAFE', '')")
            execSQL("INSERT INTO profile VALUES (0, '2026-11-06', 29, 6, 0, 1, 1)")
            execSQL("INSERT INTO consent VALUES (0, 1, 1764288000000)")
            execSQL("INSERT INTO nutrition_plan VALUES (0, ?, ?)", arrayOf<Any>(RoomNutritionPlanRepository.PLAN_SCHEMA_VERSION, planJson))
            execSQL("INSERT INTO install_token VALUES (0, 'tok-1')")
        }

        val db = AppDatabase.create(context, name, openHelperFactory = null)
        try {
            val checkIns = RoomCheckInRepository(db.checkInDao()).observeRange(TODAY.minusDays(1), TODAY).first()
            assertEquals(listOf(TODAY.minusDays(1), TODAY), checkIns.map { it.date })
            assertEquals(SafetyStatus.EMERGENCY_REDIRECT, checkIns.first().safetyStatus)
            assertEquals(
                UserProfile(TODAY.minusDays(22), 29, 6, RiskProfile(pregnant = false, breastfeeding = true, anticoagulants = true)),
                RoomProfileRepository(db.profileDao()).get(),
            )
            assertEquals(ConsentRecord(1, Instant.ofEpochMilli(1764288000000)), RoomConsentRepository(db.consentDao()).observe().first())
            assertEquals(samplePlan(), RoomNutritionPlanRepository(db.nutritionPlanDao()).getActive())
            assertEquals("tok-1", RoomInstallTokenStore(db.installTokenDao()).get())

            val reports = RoomMedicalReportRepository(db.medicalReportDao())
            assertEquals(emptyList<MedicalReport>(), reports.observeAll().first())
            val report = MedicalReport("r-1", "Ecografía", TODAY, "Texto sintético", Instant.ofEpochMilli(1764288000000))
            reports.save(report)
            assertEquals(listOf(report), reports.observeAll().first())
        } finally {
            db.close()
        }
    }

    @Test
    fun theCurrentSchemaIsExportedForTheNextMigration() {
        val current = Json.parseToJsonElement(schema(3).readText()).jsonObject.getValue("database").jsonObject
        assertEquals(3, current.getValue("version").jsonPrimitive.content.toInt())
        val tables = current.getValue("entities").jsonArray.map { it.jsonObject.getValue("tableName").jsonPrimitive.content }.toSet()
        assertEquals(setOf("check_ins", "profile", "consent", "nutrition_plan", "install_token", "medical_report"), tables)
    }
}
