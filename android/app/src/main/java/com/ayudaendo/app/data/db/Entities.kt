package com.ayudaendo.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.PainOnset
import com.ayudaendo.shared.model.SafetyStatus
import com.ayudaendo.shared.model.Symptom
import com.ayudaendo.shared.model.TrafficLight
import java.time.LocalDate

/** One row per local date; enums are stored by their stable wire name. */
@Entity(tableName = "check_ins")
data class CheckInEntity(
    @PrimaryKey val date: LocalDate,
    @ColumnInfo(name = "pain_score") val painScore: Int,
    @ColumnInfo(name = "pain_onset") val painOnset: PainOnset?,
    val energy: Int,
    val bloating: Int,
    @ColumnInfo(name = "bleeding_level") val bleedingLevel: BleedingLevel,
    val symptoms: Set<Symptom>,
    val note: String?,
    @ColumnInfo(name = "traffic_light") val trafficLight: TrafficLight,
    @ColumnInfo(name = "safety_status") val safetyStatus: SafetyStatus,
    @ColumnInfo(name = "emergency_reasons") val emergencyReasons: List<EmergencyReason>,
)

@Entity(tableName = "profile")
data class ProfileEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    @ColumnInfo(name = "last_period_start") val lastPeriodStart: LocalDate,
    @ColumnInfo(name = "cycle_length") val cycleLength: Int,
    @ColumnInfo(name = "period_length") val periodLength: Int,
    val pregnant: Boolean,
    val breastfeeding: Boolean,
    val anticoagulants: Boolean,
)

@Entity(tableName = "consent")
data class ConsentEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val version: Int,
    @ColumnInfo(name = "accepted_at_epoch_ms") val acceptedAtEpochMs: Long,
)

const val SINGLETON_ID: Int = 0

/** Dates as ISO-8601 text (`2026-11-28`): sortable, readable in a schema dump, timezone-free. */
class Converters {
    @TypeConverter
    fun dateToText(date: LocalDate?): String? = date?.toString()

    @TypeConverter
    fun textToDate(text: String?): LocalDate? = text?.let(LocalDate::parse)

    @TypeConverter
    fun symptomsToText(symptoms: Set<Symptom>): String = symptoms.map { it.name }.sorted().joinToString(SEPARATOR)

    @TypeConverter
    fun textToSymptoms(text: String): Set<Symptom> = text.splitNames().mapTo(mutableSetOf()) { Symptom.valueOf(it) }

    @TypeConverter
    fun reasonsToText(reasons: List<EmergencyReason>): String = reasons.joinToString(SEPARATOR) { it.name }

    @TypeConverter
    fun textToReasons(text: String): List<EmergencyReason> = text.splitNames().map { EmergencyReason.valueOf(it) }

    private fun String.splitNames(): List<String> = if (isEmpty()) emptyList() else split(SEPARATOR)

    private companion object {
        const val SEPARATOR = ","
    }
}

/**
 * The active weekly menu as the shared `WeeklyNutritionPlan` JSON ([com.ayudaendo.shared.model.AgentJson]), in one
 * row. [schemaVersion] names the JSON shape so a later app version can migrate or drop it instead of misreading it.
 */
@Entity(tableName = "nutrition_plan")
data class NutritionPlanEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    @ColumnInfo(name = "schema_version") val schemaVersion: Int,
    @ColumnInfo(name = "plan_json") val planJson: String,
)

/** The anonymous edge install token (`/v1/install`). Not health data, but kept encrypted and erased with everything else. */
@Entity(tableName = "install_token")
data class InstallTokenEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val token: String,
)

/**
 * A saved medical report (P9-S3, ADR-0008): the recognized text the user confirmed, never the photo. [reportDate] is
 * an epoch day and [createdAt] epoch milliseconds, so rows sort by number on every platform.
 */
@Entity(tableName = "medical_report")
data class MedicalReportEntity(
    @PrimaryKey val id: String,
    val title: String,
    @ColumnInfo(name = "report_date") val reportDate: Long,
    @ColumnInfo(name = "recognized_text") val recognizedText: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)
