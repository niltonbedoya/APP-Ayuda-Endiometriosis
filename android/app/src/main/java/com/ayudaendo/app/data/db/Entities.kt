package com.ayudaendo.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.TrafficLight
import java.time.LocalDate

/** One row per local date; enums are stored by their stable wire name. */
@Entity(tableName = "check_ins")
data class CheckInEntity(
    @PrimaryKey val date: LocalDate,
    @ColumnInfo(name = "pain_score") val painScore: Int,
    val energy: Int,
    val bloating: Int,
    @ColumnInfo(name = "bleeding_level") val bleedingLevel: BleedingLevel,
    val note: String?,
    @ColumnInfo(name = "traffic_light") val trafficLight: TrafficLight,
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
