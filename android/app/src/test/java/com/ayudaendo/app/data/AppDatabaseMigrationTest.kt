package com.ayudaendo.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.data.db.AppDatabase
import com.ayudaendo.app.data.db.RoomCheckInRepository
import com.ayudaendo.app.data.db.RoomConsentRepository
import com.ayudaendo.app.data.db.RoomDayNoteRepository
import com.ayudaendo.app.data.db.RoomInstallTokenStore
import com.ayudaendo.shared.model.AgentJson
import com.ayudaendo.shared.model.WeeklyNutritionPlan
import com.ayudaendo.app.data.db.RoomNutritionPlanRepository
import com.ayudaendo.app.data.db.RoomProfileRepository
import com.ayudaendo.app.data.db.RoomPersonalReminderRepository
import com.ayudaendo.app.data.db.RoomReminderLogRepository
import com.ayudaendo.shared.reminder.AlertOffset
import com.ayudaendo.shared.reminder.Reminder
import com.ayudaendo.shared.reminder.ReminderLogEntry
import com.ayudaendo.app.domain.model.ConsentRecord
import com.ayudaendo.app.domain.model.DailyCheckIn
import com.ayudaendo.app.domain.model.UserProfile
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.fakes.samplePlan
import com.ayudaendo.shared.model.FlowLevel
import com.ayudaendo.shared.model.CheckIn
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
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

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
                // Indices exist from version 8 (`reminder_log`); older schemas have none.
                entity.jsonObject["indices"]?.jsonArray?.forEach { index ->
                    db.execSQL(index.jsonObject.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                }
            }
            database.getValue("setupQueries").jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
            db.version = version
            db.fill()
        }
    }

    /** Every row of [sql] as strings, read through the open database. */
    private fun AppDatabase.rows(sql: String): List<List<String?>> = openHelper.readableDatabase.query(sql).use { cursor ->
        buildList { while (cursor.moveToNext()) add((0 until cursor.columnCount).map { cursor.getString(it) }) }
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
                        checkIn = CheckIn(10, 2, 1, FlowLevel.VERY_HEAVY),
                        note = "nota sintética",
                        trafficLight = TrafficLight.RED,
                    ),
                    DailyCheckIn(TODAY, CheckIn(2, 4, 0, FlowLevel.NONE), null, TrafficLight.GREEN),
                ),
                checkIns,
            )
            assertEquals(
                UserProfile(TODAY.minusDays(22), 29, 6),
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
    fun version2To3KeepsEveryRow() = runTest {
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
            assertEquals(TrafficLight.RED, checkIns.first().trafficLight)
            assertEquals(
                UserProfile(TODAY.minusDays(22), 29, 6),
                RoomProfileRepository(db.profileDao()).get(),
            )
            assertEquals(ConsentRecord(1, Instant.ofEpochMilli(1764288000000)), RoomConsentRepository(db.consentDao()).observe().first())
            assertEquals(samplePlan(), RoomNutritionPlanRepository(db.nutritionPlanDao()).getActive())
            assertEquals("tok-1", RoomInstallTokenStore(db.installTokenDao()).get())
            assertEquals("version 5 drops the table again", emptyList<List<String?>>(), db.rows(MEDICAL_REPORT_TABLE))
        } finally {
            db.close()
        }
    }

    /**
     * Version 4 (M1, WEL-1) drops the removed triage columns from `check_ins` (`pain_onset`, `symptoms`,
     * `safety_status`, `emergency_reasons`). Every row survives with the same kept values, and so does every other
     * table.
     */
    @Test
    fun version3To4DropsTheTriageColumnsAndKeepsEveryValue() = runTest {
        val planJson = AgentJson.json.encodeToString(WeeklyNutritionPlan.serializer(), samplePlan())
        createFromSchema(3) {
            execSQL(
                "INSERT INTO check_ins VALUES ('2026-11-27', 10, 'SUDDEN', 2, 1, 'VERY_HEAVY', 'FEVER,SYNCOPE', 'nota sintética', 'RED', " +
                    "'EMERGENCY_REDIRECT', 'ABNORMAL_HEAVY_BLEEDING,FEVER,SUDDEN_SEVERE_PAIN,SYNCOPE')",
            )
            // A stored light is kept as stored, even when the classifier would now say otherwise.
            execSQL("INSERT INTO check_ins VALUES ('2026-11-28', 2, NULL, 4, 0, 'NONE', '', NULL, 'YELLOW', 'SAFE', '')")
            execSQL("INSERT INTO profile VALUES (0, '2026-11-06', 29, 6, 0, 1, 1)")
            execSQL("INSERT INTO consent VALUES (0, 1, 1764288000000)")
            execSQL("INSERT INTO nutrition_plan VALUES (0, ?, ?)", arrayOf<Any>(RoomNutritionPlanRepository.PLAN_SCHEMA_VERSION, planJson))
            execSQL("INSERT INTO install_token VALUES (0, 'tok-1')")
            execSQL("INSERT INTO medical_report VALUES ('r-1', 'Ecografía', 20785, 'Texto sintético', 1764288000000)")
        }

        val db = AppDatabase.create(context, name, openHelperFactory = null)
        try {
            assertEquals(
                listOf(
                    DailyCheckIn(TODAY.minusDays(1), CheckIn(10, 2, 1, FlowLevel.VERY_HEAVY), "nota sintética", TrafficLight.RED),
                    DailyCheckIn(TODAY, CheckIn(2, 4, 0, FlowLevel.NONE), null, TrafficLight.YELLOW),
                ),
                RoomCheckInRepository(db.checkInDao()).observeRange(TODAY.minusDays(1), TODAY).first(),
            )
            val columns = db.openHelper.readableDatabase.query("SELECT name FROM pragma_table_info('check_ins') ORDER BY cid").use { cursor ->
                buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
            }
            assertEquals(listOf("date", "discomfort", "energy", "bloating", "flow_level", "note", "traffic_light"), columns)
            assertEquals(
                UserProfile(TODAY.minusDays(22), 29, 6),
                RoomProfileRepository(db.profileDao()).get(),
            )
            assertEquals(ConsentRecord(1, Instant.ofEpochMilli(1764288000000)), RoomConsentRepository(db.consentDao()).observe().first())
            assertEquals(samplePlan(), RoomNutritionPlanRepository(db.nutritionPlanDao()).getActive())
            assertEquals("tok-1", RoomInstallTokenStore(db.installTokenDao()).get())
            assertEquals("version 5 drops the table", emptyList<List<String?>>(), db.rows(MEDICAL_REPORT_TABLE))
        } finally {
            db.close()
        }
    }

    /**
     * Version 5 (M2, ADR-0009) drops the `medical_report` table of the removed report scanner, with every saved
     * report in it. Every other table keeps every row and value.
     */
    @Test
    fun version4To5DropsTheMedicalReportTableAndKeepsEveryOtherValue() = runTest {
        val planJson = AgentJson.json.encodeToString(WeeklyNutritionPlan.serializer(), samplePlan())
        createFromSchema(4) {
            execSQL("INSERT INTO check_ins VALUES ('2026-11-27', 10, 2, 1, 'VERY_HEAVY', 'nota sintética', 'RED')")
            execSQL("INSERT INTO check_ins VALUES ('2026-11-28', 2, 4, 0, 'NONE', NULL, 'YELLOW')")
            execSQL("INSERT INTO profile VALUES (0, '2026-11-06', 29, 6, 0, 1, 1)")
            execSQL("INSERT INTO consent VALUES (0, 1, 1764288000000)")
            execSQL("INSERT INTO nutrition_plan VALUES (0, ?, ?)", arrayOf<Any>(RoomNutritionPlanRepository.PLAN_SCHEMA_VERSION, planJson))
            execSQL("INSERT INTO install_token VALUES (0, 'tok-1')")
            execSQL("INSERT INTO medical_report VALUES ('r-1', 'Ecografía', 20785, 'Texto sintético', 1764288000000)")
        }

        val db = AppDatabase.create(context, name, openHelperFactory = null)
        try {
            assertEquals(AppDatabase.VERSION, db.openHelper.readableDatabase.version)
            assertEquals(
                listOf(
                    DailyCheckIn(TODAY.minusDays(1), CheckIn(10, 2, 1, FlowLevel.VERY_HEAVY), "nota sintética", TrafficLight.RED),
                    DailyCheckIn(TODAY, CheckIn(2, 4, 0, FlowLevel.NONE), null, TrafficLight.YELLOW),
                ),
                RoomCheckInRepository(db.checkInDao()).observeRange(TODAY.minusDays(1), TODAY).first(),
            )
            assertEquals(
                listOf(
                    listOf("2026-11-27", "10", "2", "1", "VERY_HEAVY", "nota sintética", "RED"),
                    listOf("2026-11-28", "2", "4", "0", "NONE", null, "YELLOW"),
                ),
                db.rows("SELECT date, discomfort, energy, bloating, flow_level, note, traffic_light FROM check_ins ORDER BY date"),
            )
            assertEquals(
                UserProfile(TODAY.minusDays(22), 29, 6),
                RoomProfileRepository(db.profileDao()).get(),
            )
            assertEquals(listOf(listOf("0", "1", "1764288000000")), db.rows("SELECT id, version, accepted_at_epoch_ms FROM consent"))
            assertEquals(ConsentRecord(1, Instant.ofEpochMilli(1764288000000)), RoomConsentRepository(db.consentDao()).observe().first())
            assertEquals(samplePlan(), RoomNutritionPlanRepository(db.nutritionPlanDao()).getActive())
            assertEquals("tok-1", RoomInstallTokenStore(db.installTokenDao()).get())
            assertEquals("the scanned reports table is gone", emptyList<List<String?>>(), db.rows(MEDICAL_REPORT_TABLE))
        } finally {
            db.close()
        }
    }

    /**
     * Version 6 (M3, WEL-4) drops the retired pregnancy, breastfeeding and anticoagulant columns from `profile`: no
     * such data is collected any more, so none stays on the device. The cycle data and every other table keep every
     * row and value. There never was a supplement favorites table, so there is nothing else to drop.
     */
    @Test
    fun version5To6DropsTheRiskProfileColumnsAndKeepsEveryOtherValue() = runTest {
        val planJson = AgentJson.json.encodeToString(WeeklyNutritionPlan.serializer(), samplePlan())
        createFromSchema(5) {
            execSQL("INSERT INTO check_ins VALUES ('2026-11-27', 10, 2, 1, 'VERY_HEAVY', 'nota sintética', 'RED')")
            execSQL("INSERT INTO check_ins VALUES ('2026-11-28', 2, 4, 0, 'NONE', NULL, 'YELLOW')")
            execSQL("INSERT INTO profile VALUES (0, '2026-11-06', 29, 6, 1, 1, 1)")
            execSQL("INSERT INTO consent VALUES (0, 1, 1764288000000)")
            execSQL("INSERT INTO nutrition_plan VALUES (0, ?, ?)", arrayOf<Any>(RoomNutritionPlanRepository.PLAN_SCHEMA_VERSION, planJson))
            execSQL("INSERT INTO install_token VALUES (0, 'tok-1')")
        }

        val db = AppDatabase.create(context, name, openHelperFactory = null)
        try {
            assertEquals(AppDatabase.VERSION, db.openHelper.readableDatabase.version)
            assertEquals(
                listOf("id", "last_period_start", "cycle_length", "period_length"),
                db.rows("SELECT name FROM pragma_table_info('profile') ORDER BY cid").map { it.single() },
            )
            assertEquals(listOf(listOf("0", "2026-11-06", "29", "6")), db.rows("SELECT * FROM profile"))
            assertEquals(UserProfile(TODAY.minusDays(22), 29, 6), RoomProfileRepository(db.profileDao()).get())
            assertEquals(
                listOf(
                    listOf("2026-11-27", "10", "2", "1", "VERY_HEAVY", "nota sintética", "RED"),
                    listOf("2026-11-28", "2", "4", "0", "NONE", null, "YELLOW"),
                ),
                db.rows("SELECT date, discomfort, energy, bloating, flow_level, note, traffic_light FROM check_ins ORDER BY date"),
            )
            assertEquals(listOf(listOf("0", "1", "1764288000000")), db.rows("SELECT id, version, accepted_at_epoch_ms FROM consent"))
            assertEquals(samplePlan(), RoomNutritionPlanRepository(db.nutritionPlanDao()).getActive())
            assertEquals("tok-1", RoomInstallTokenStore(db.installTokenDao()).get())
        } finally {
            db.close()
        }
    }

    /**
     * Version 7 (M4, ADR-0009) renames the check-in columns: `pain_score` becomes `discomfort` and `bleeding_level`
     * becomes `flow_level`. Every row keeps every value (the flow values are the same names), its stored traffic light
     * included, and every other table is untouched.
     */
    @Test
    fun version6To7RenamesTheCheckInColumnsAndKeepsEveryValue() = runTest {
        val planJson = AgentJson.json.encodeToString(WeeklyNutritionPlan.serializer(), samplePlan())
        val flows = FlowLevel.entries
        createFromSchema(6) {
            flows.forEachIndexed { index, flow ->
                execSQL(
                    "INSERT INTO check_ins VALUES (?, ?, ?, ?, ?, ?, ?)",
                    arrayOf<Any?>("2026-11-${10 + index}", index * 2, 1 + index % 5, index % 4, flow.name, if (index % 2 == 0) "nota $index" else null, TrafficLight.entries[index % 3].name),
                )
            }
            execSQL("INSERT INTO profile VALUES (0, '2026-11-06', 29, 6)")
            execSQL("INSERT INTO consent VALUES (0, 1, 1764288000000)")
            execSQL("INSERT INTO nutrition_plan VALUES (0, ?, ?)", arrayOf<Any>(RoomNutritionPlanRepository.PLAN_SCHEMA_VERSION, planJson))
            execSQL("INSERT INTO install_token VALUES (0, 'tok-1')")
        }

        val db = AppDatabase.create(context, name, openHelperFactory = null)
        try {
            assertEquals(AppDatabase.VERSION, db.openHelper.readableDatabase.version)
            assertEquals(
                listOf("date", "discomfort", "energy", "bloating", "flow_level", "note", "traffic_light"),
                db.rows("SELECT name FROM pragma_table_info('check_ins') ORDER BY cid").map { it.single() },
            )
            val expectedRows = flows.mapIndexed { index, flow ->
                listOf(
                    "2026-11-${10 + index}", "${index * 2}", "${1 + index % 5}", "${index % 4}", flow.name,
                    if (index % 2 == 0) "nota $index" else null, TrafficLight.entries[index % 3].name,
                )
            }
            assertEquals(
                expectedRows,
                db.rows("SELECT date, discomfort, energy, bloating, flow_level, note, traffic_light FROM check_ins ORDER BY date"),
            )
            val start = java.time.LocalDate.parse("2026-11-10")
            assertEquals(
                flows.mapIndexed { index, flow ->
                    DailyCheckIn(
                        start.plusDays(index.toLong()),
                        CheckIn(index * 2, 1 + index % 5, index % 4, flow),
                        if (index % 2 == 0) "nota $index" else null,
                        TrafficLight.entries[index % 3],
                    )
                },
                RoomCheckInRepository(db.checkInDao()).observeRange(start, start.plusDays(flows.size - 1L)).first(),
            )
            assertEquals(listOf(listOf("0", "2026-11-06", "29", "6")), db.rows("SELECT * FROM profile"))
            assertEquals(listOf(listOf("0", "1", "1764288000000")), db.rows("SELECT id, version, accepted_at_epoch_ms FROM consent"))
            assertEquals(samplePlan(), RoomNutritionPlanRepository(db.nutritionPlanDao()).getActive())
            assertEquals("tok-1", RoomInstallTokenStore(db.installTokenDao()).get())
        } finally {
            db.close()
        }
    }

    /**
     * Version 8 (personal reminders, S2, S3) adds `reminders` and `reminder_log`. Additive only: every existing row and
     * value survives, and both new tables start empty and work.
     */
    @Test
    fun version7To8AddsTheReminderTablesAndKeepsEveryValue() = runTest {
        val planJson = AgentJson.json.encodeToString(WeeklyNutritionPlan.serializer(), samplePlan())
        createFromSchema(7) {
            execSQL("INSERT INTO check_ins VALUES ('2026-11-27', 10, 2, 1, 'VERY_HEAVY', 'nota sintética', 'RED')")
            execSQL("INSERT INTO check_ins VALUES ('2026-11-28', 2, 4, 0, 'NONE', NULL, 'YELLOW')")
            execSQL("INSERT INTO profile VALUES (0, '2026-11-06', 29, 6)")
            execSQL("INSERT INTO consent VALUES (0, 5, 1764288000000)")
            execSQL("INSERT INTO nutrition_plan VALUES (0, ?, ?)", arrayOf<Any>(RoomNutritionPlanRepository.PLAN_SCHEMA_VERSION, planJson))
            execSQL("INSERT INTO install_token VALUES (0, 'tok-1')")
        }

        val db = AppDatabase.create(context, name, openHelperFactory = null)
        try {
            assertEquals(AppDatabase.VERSION, db.openHelper.readableDatabase.version)
            assertEquals(
                listOf(
                    listOf("2026-11-27", "10", "2", "1", "VERY_HEAVY", "nota sintética", "RED"),
                    listOf("2026-11-28", "2", "4", "0", "NONE", null, "YELLOW"),
                ),
                db.rows("SELECT date, discomfort, energy, bloating, flow_level, note, traffic_light FROM check_ins ORDER BY date"),
            )
            assertEquals(listOf(listOf("0", "2026-11-06", "29", "6")), db.rows("SELECT * FROM profile"))
            assertEquals(listOf(listOf("0", "5", "1764288000000")), db.rows("SELECT id, version, accepted_at_epoch_ms FROM consent"))
            assertEquals(samplePlan(), RoomNutritionPlanRepository(db.nutritionPlanDao()).getActive())
            assertEquals("tok-1", RoomInstallTokenStore(db.installTokenDao()).get())

            val reminders = RoomPersonalReminderRepository(db.personalReminderDao())
            val log = RoomReminderLogRepository(db.reminderLogDao())
            assertEquals(emptyList<Reminder>(), reminders.getAll())
            val reminder = Reminder("r-1", "Paseo", listOf(510), listOf(1, 3), AlertOffset.MIN_5)
            reminders.save(reminder)
            val entry = ReminderLogEntry("r-1", "Paseo", 20_785, 510, 20_785, 512)
            log.add(entry)
            assertEquals(listOf(reminder), reminders.getAll())
            assertEquals(listOf(entry), log.observeDay(20_785).first())
        } finally {
            db.close()
        }
    }

    /**
     * Version 9 (day notes, S4) adds `day_notes`. Additive only: every existing row and value survives, including the
     * reminders, and the new table starts empty and works.
     */
    @Test
    fun version8To9AddsTheDayNotesTableAndKeepsEveryValue() = runTest {
        val planJson = AgentJson.json.encodeToString(WeeklyNutritionPlan.serializer(), samplePlan())
        createFromSchema(8) {
            execSQL("INSERT INTO check_ins VALUES ('2026-11-27', 10, 2, 1, 'VERY_HEAVY', 'nota sintética', 'RED')")
            execSQL("INSERT INTO profile VALUES (0, '2026-11-06', 29, 6)")
            execSQL("INSERT INTO consent VALUES (0, 5, 1764288000000)")
            execSQL("INSERT INTO nutrition_plan VALUES (0, ?, ?)", arrayOf<Any>(RoomNutritionPlanRepository.PLAN_SCHEMA_VERSION, planJson))
            execSQL("INSERT INTO install_token VALUES (0, 'tok-1')")
            execSQL("INSERT INTO reminders VALUES ('r-1', 'Paseo', '510', '1,3', 'MIN_5', 1)")
            execSQL("INSERT INTO reminder_log VALUES ('r-1:20785:510', 'r-1', 'Paseo', 20785, 510, 20785, 512)")
        }

        val db = AppDatabase.create(context, name, openHelperFactory = null)
        try {
            assertEquals(9, db.openHelper.readableDatabase.version)
            assertEquals(
                listOf(listOf("2026-11-27", "10", "2", "1", "VERY_HEAVY", "nota sintética", "RED")),
                db.rows("SELECT date, discomfort, energy, bloating, flow_level, note, traffic_light FROM check_ins"),
            )
            assertEquals(listOf(listOf("0", "2026-11-06", "29", "6")), db.rows("SELECT * FROM profile"))
            assertEquals(listOf(listOf("0", "5", "1764288000000")), db.rows("SELECT id, version, accepted_at_epoch_ms FROM consent"))
            assertEquals(samplePlan(), RoomNutritionPlanRepository(db.nutritionPlanDao()).getActive())
            assertEquals("tok-1", RoomInstallTokenStore(db.installTokenDao()).get())
            assertEquals(
                listOf(Reminder("r-1", "Paseo", listOf(510), listOf(1, 3), AlertOffset.MIN_5)),
                RoomPersonalReminderRepository(db.personalReminderDao()).getAll(),
            )
            assertEquals(1, RoomReminderLogRepository(db.reminderLogDao()).observeRange(0, Int.MAX_VALUE).first().size)

            val notes = RoomDayNoteRepository(db.dayNoteDao(), Clock.fixed(Instant.ofEpochMilli(5_000), ZoneOffset.UTC))
            assertNull(notes.get(LocalDate.of(2026, 11, 27)))
            notes.save(LocalDate.of(2026, 11, 27), "Dormí poco")
            assertEquals("Dormí poco", notes.get(LocalDate.of(2026, 11, 27)))
            assertEquals(listOf(listOf("2026-11-27", "Dormí poco", "5000")), db.rows("SELECT date, text, updated_at FROM day_notes"))
        } finally {
            db.close()
        }
    }

    @Test
    fun theCurrentSchemaIsExportedForTheNextMigration() {
        val current = Json.parseToJsonElement(schema(AppDatabase.VERSION).readText()).jsonObject.getValue("database").jsonObject
        assertEquals(9, AppDatabase.VERSION)
        assertEquals(AppDatabase.VERSION, current.getValue("version").jsonPrimitive.content.toInt())
        val entities = current.getValue("entities").jsonArray.map { it.jsonObject }
        assertEquals(
            setOf("check_ins", "profile", "consent", "nutrition_plan", "install_token", "reminders", "reminder_log", "day_notes"),
            entities.map { it.getValue("tableName").jsonPrimitive.content }.toSet(),
        )
        val checkIns = entities.single { it.getValue("tableName").jsonPrimitive.content == "check_ins" }
        assertEquals(
            listOf("date", "discomfort", "energy", "bloating", "flow_level", "note", "traffic_light"),
            checkIns.getValue("fields").jsonArray.map { it.jsonObject.getValue("columnName").jsonPrimitive.content },
        )
        val profile = entities.single { it.getValue("tableName").jsonPrimitive.content == "profile" }
        assertEquals(
            listOf("id", "last_period_start", "cycle_length", "period_length"),
            profile.getValue("fields").jsonArray.map { it.jsonObject.getValue("columnName").jsonPrimitive.content },
        )
        val reminders = entities.single { it.getValue("tableName").jsonPrimitive.content == "reminders" }
        assertEquals(
            listOf("id", "name", "times", "days", "alert_offset", "position"),
            reminders.getValue("fields").jsonArray.map { it.jsonObject.getValue("columnName").jsonPrimitive.content },
        )
        val log = entities.single { it.getValue("tableName").jsonPrimitive.content == "reminder_log" }
        assertEquals(
            listOf("occurrence_key", "reminder_id", "name", "scheduled_day", "scheduled_minute", "marked_day", "marked_minute"),
            log.getValue("fields").jsonArray.map { it.jsonObject.getValue("columnName").jsonPrimitive.content },
        )
        val dayNotes = entities.single { it.getValue("tableName").jsonPrimitive.content == "day_notes" }
        assertEquals(
            listOf("date", "text", "updated_at"),
            dayNotes.getValue("fields").jsonArray.map { it.jsonObject.getValue("columnName").jsonPrimitive.content },
        )
    }

    private companion object {
        /** The `medical_report` table's entry in `sqlite_master`: no row once version 5 dropped it. */
        const val MEDICAL_REPORT_TABLE = "SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'medical_report'"
    }
}
