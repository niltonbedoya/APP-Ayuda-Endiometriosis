package com.ayudaendo.shared.vectors

import com.ayudaendo.shared.SharedInfo
import com.ayudaendo.shared.checkin.TrafficLightClassifier
import com.ayudaendo.shared.cycle.CycleEngine
import com.ayudaendo.shared.cycle.CycleForecast
import com.ayudaendo.shared.cycle.CycleInput
import com.ayudaendo.shared.export.ExportDay
import com.ayudaendo.shared.export.ExportRules
import com.ayudaendo.shared.report.CivilDate
import com.ayudaendo.shared.model.BiologicalState
import com.ayudaendo.shared.model.CyclePhase
import com.ayudaendo.shared.model.RiskIntensity
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.GroceryCategory
import com.ayudaendo.shared.model.GroceryItem
import com.ayudaendo.shared.model.Exercise
import com.ayudaendo.shared.model.Ingredient
import com.ayudaendo.shared.model.LoadTag
import com.ayudaendo.shared.model.MeasureUnit
import com.ayudaendo.shared.model.MenuDay
import com.ayudaendo.shared.model.Modality
import com.ayudaendo.shared.model.RiskProfile
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.model.WorkoutPrescription
import com.ayudaendo.shared.nutrition.GroceryConsolidator
import com.ayudaendo.shared.nutrition.GroceryParity
import com.ayudaendo.shared.report.ReportDay
import com.ayudaendo.shared.report.ReportRules
import com.ayudaendo.shared.report.ReportSummary
import com.ayudaendo.shared.scan.RecognizedLine
import com.ayudaendo.shared.scan.ReportTitle
import com.ayudaendo.shared.scan.ScanResult
import com.ayudaendo.shared.scan.ScanRules
import com.ayudaendo.shared.text.TextNormalizer
import com.ayudaendo.shared.workout.ExerciseCatalog
import com.ayudaendo.shared.workout.WorkoutGate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Runs every case of the cross-language golden vectors in `shared/contracts/vectors/`.
 * The directory comes from the `vectorsDir` system property set by `shared/build.gradle.kts`.
 */
class GoldenVectorTest {
    private val json = Json { ignoreUnknownKeys = false }

    private inline fun <reified T> load(fileName: String): T {
        val dir = System.getProperty("vectorsDir") ?: fail("System property 'vectorsDir' is not set")
        val file = File(dir, fileName)
        assertTrue(file.isFile, "Missing vector file ${file.absolutePath}")
        return json.decodeFromString<T>(file.readText(Charsets.UTF_8))
    }

    /** Evaluates every case, then fails once listing every mismatching case by name. */
    private fun <C> runAll(
        fileName: String,
        rulesVersion: String,
        cases: List<C>,
        name: (C) -> String,
        expectedVersion: String = SharedInfo.SAFETY_RULES_VERSION,
        check: (C) -> String?,
    ) {
        assertEquals(expectedVersion, rulesVersion, "$fileName rules_version")
        assertTrue(cases.isNotEmpty(), "$fileName has no cases")
        val failures = cases.mapNotNull { case ->
            runCatching { check(case) }.getOrElse { "threw $it" }?.let { "${name(case)}: $it" }
        }
        println("$fileName: ${cases.size} cases executed, ${failures.size} failed")
        assertTrue(failures.isEmpty(), "$fileName failures:\n" + failures.joinToString("\n"))
    }

    private fun <T> mismatch(expected: T, actual: T): String? =
        if (expected == actual) null else "expected <$expected> but was <$actual>"

    @Test
    fun trafficLightVectors() {
        val file = load<VectorFile<TrafficLightCase>>("traffic_light.json")
        runAll("traffic_light.json", file.rulesVersion, file.cases, { it.name }) { case ->
            mismatch(case.expected, TrafficLightClassifier.classify(case.input))
        }
    }

    @Test
    fun groceryVectors() {
        val file = load<VectorFile<GroceryCase>>("grocery.json")
        runAll("grocery.json", file.rulesVersion, file.cases, { it.name }) { case ->
            val actual = GroceryConsolidator.consolidate(case.input.days, case.input.previous)
            mismatch(case.expected, actual)
                ?: GroceryParity.violations(case.input.days, actual).takeIf { it.isNotEmpty() }
                    ?.let { "parity violations $it" }
        }
    }

    @Test
    fun textNormalizationVectors() {
        val file = load<TextNormalizationFile>("text_normalization.json")
        runAll("text_normalization.json", file.rulesVersion, file.cases, { it.name }) { case ->
            mismatch(case.expected, TextNormalizer.normalize(case.input))
        }
        runAll("text_normalization.json#invalid_ingredient_names", file.rulesVersion, file.invalidIngredientNames, { "\"$it\"" }) { name ->
            val built = runCatching { Ingredient(name, 1.0, MeasureUnit.G, GroceryCategory.OTHER) }
            if (built.isFailure) null else "ingredient with name \"$name\" was accepted"
        }
    }

    @Test
    fun workoutGateVectors() {
        val file = load<WorkoutGateFile>("workout_gate.json")
        runAll("workout_gate.json#modality_cases", file.rulesVersion, file.modalityCases, { it.status.name }) { case ->
            mismatch(case.expected, WorkoutGate.modalityFor(case.status))
        }
        runAll("workout_gate.json#violation_cases", file.rulesVersion, file.violationCases, { it.name }) { case ->
            mismatch(case.expected, WorkoutGate.violations(case.prescription.toDomain(), case.status))
        }
    }

    @Test
    fun catalogGateVectors() {
        val file = load<CatalogGateFile>("catalog_gate.json")
        runAll("catalog_gate.json", file.rulesVersion, file.cases, { it.name }) { case ->
            val result = WorkoutGate.evaluate(case.prescription, case.status, case.pregnant, ExerciseCatalog.DEFAULT)
            mismatch(case.expectedViolations, result.violations)?.let { "violations $it" }
                ?: mismatch(case.expectedNormalized, result.normalized.exercises.map(NormalizedExercise::of))?.let { "normalized $it" }
                ?: mismatch(case.prescription.modality, result.normalized.modality)?.let { "modality $it" }
        }
    }

    @Test
    fun cycleVectors() {
        val file = load<VectorFile<CycleCase>>("cycle.json")
        runAll("cycle.json", file.rulesVersion, file.cases, { it.name }, SharedInfo.CYCLE_RULES_VERSION) { case ->
            mismatch(case.expected, CycleEngine.forecast(case.input)?.let(ExpectedForecast::of))
        }
    }

    @Test
    fun exportColumnsVectors() {
        val file = load<ExportVectorFile>("export_columns.json")
        assertEquals(ExportRules.CSV_COLUMNS, file.columns, "export_columns.json columns")
        runAll("export_columns.json#field_cases", file.rulesVersion, file.fieldCases, { it.name }, ExportRules.RULES_VERSION) { case ->
            mismatch(case.expected, ExportRules.field(case.raw))
        }
        runAll("export_columns.json#cases", file.rulesVersion, file.cases, { it.name }, ExportRules.RULES_VERSION) { case ->
            val rows = ExportRules.rows(case.from, case.to, case.days)
            mismatch(case.expectedDates, rows.map { CivilDate.isoDate(it.epochDay) })?.let { "dates $it" }
                ?: mismatch(case.expectedCsv, ExportRules.csv(rows))?.let { "csv $it" }
        }
    }

    @Test
    fun scanLegibilityVectors() {
        val file = load<ScanVectorFile>("scan_legibility.json")
        runAll("scan_legibility.json", file.rulesVersion, file.cases, { it.name }, ScanRules.RULES_VERSION) { case ->
            mismatch(case.expected, ScanRules.evaluate(case.lines, file.today))
        }
    }

    @Test
    fun reportTitleVectors() {
        val file = load<VectorFile<TitleCase>>("report_title.json")
        runAll("report_title.json", file.rulesVersion, file.cases, { it.name }, ReportTitle.RULES_VERSION) { case ->
            mismatch(case.expected, ReportTitle.input(case.raw))
        }
    }

    @Test
    fun reportSummaryVectors() {
        val file = load<VectorFile<ReportCase>>("report_summary.json")
        runAll("report_summary.json", file.rulesVersion, file.cases, { it.name }, ReportRules.RULES_VERSION) { case ->
            mismatch(case.expected, ReportRules.summarize(case.from, case.to, case.lastPeriodStart, case.days))
        }
    }
}

@Serializable
private data class VectorFile<C>(
    @SerialName("rules_version") val rulesVersion: String,
    val cases: List<C>,
)

@Serializable
private data class ExportVectorFile(
    @SerialName("rules_version") val rulesVersion: String,
    val notes: String,
    val columns: List<String>,
    @SerialName("field_cases") val fieldCases: List<FieldCase>,
    val cases: List<ExportCase>,
)

@Serializable
private data class FieldCase(val name: String, val raw: String, val expected: String)

@Serializable
private data class ExportCase(
    val name: String,
    val from: Int,
    val to: Int,
    val days: List<ExportDay>,
    @SerialName("expected_dates") val expectedDates: List<String>,
    @SerialName("expected_csv") val expectedCsv: String,
)

@Serializable
private data class ScanVectorFile(
    @SerialName("rules_version") val rulesVersion: String,
    val today: Int,
    val cases: List<ScanCase>,
)

@Serializable
private data class ScanCase(val name: String, val lines: List<RecognizedLine>, val expected: ScanResult)

@Serializable
private data class TitleCase(
    val name: String,
    val raw: String,
    val expected: String,
)

@Serializable
private data class ReportCase(
    val name: String,
    val from: Int,
    val to: Int,
    @SerialName("last_period_start") val lastPeriodStart: Int?,
    val days: List<ReportDay>,
    val expected: ReportSummary?,
)

@Serializable
private data class TrafficLightCase(val name: String, val input: CheckIn, val expected: TrafficLight)

@Serializable
private data class GroceryInput(val days: List<MenuDay>, val previous: List<GroceryItem>)

@Serializable
private data class GroceryCase(val name: String, val input: GroceryInput, val expected: List<GroceryItem>)

@Serializable
private data class WorkoutGateFile(
    @SerialName("rules_version") val rulesVersion: String,
    @SerialName("modality_cases") val modalityCases: List<ModalityCase>,
    @SerialName("violation_cases") val violationCases: List<ViolationCase>,
)

@Serializable
private data class ModalityCase(val status: TrafficLight, val expected: Modality)

@Serializable
private data class ViolationCase(
    val name: String,
    val status: TrafficLight,
    val prescription: LegacyPrescription,
    val expected: List<String>,
)

/**
 * workout_gate.json predates catalog ids: its exercises carry only name and load tags. The legacy gate never reads
 * the id, so each exercise gets a synthetic valid one.
 */
@Serializable
private data class LegacyPrescription(val modality: Modality, val exercises: List<LegacyExercise>) {
    fun toDomain(): WorkoutPrescription = WorkoutPrescription(
        modality,
        exercises.mapIndexed { i, it -> Exercise(exerciseId = "vector_exercise_$i", name = it.name, loadTags = it.loadTags) },
    )
}

@Serializable
private data class LegacyExercise(val name: String, @SerialName("load_tags") val loadTags: List<LoadTag>)

@Serializable
private data class CatalogGateFile(
    @SerialName("rules_version") val rulesVersion: String,
    val notes: String,
    val cases: List<CatalogGateCase>,
)

@Serializable
private data class CatalogGateCase(
    val name: String,
    val status: TrafficLight,
    val pregnant: Boolean,
    val prescription: WorkoutPrescription,
    @SerialName("expected_violations") val expectedViolations: List<String>,
    @SerialName("expected_normalized") val expectedNormalized: List<NormalizedExercise>,
)

@Serializable
private data class NormalizedExercise(
    @SerialName("exercise_id") val exerciseId: String,
    @SerialName("load_tags") val loadTags: List<LoadTag>,
    @SerialName("video_ref") val videoRef: String,
) {
    companion object {
        fun of(exercise: Exercise): NormalizedExercise = NormalizedExercise(exercise.exerciseId, exercise.loadTags, exercise.videoRef)
    }
}

@Serializable
private data class TextNormalizationFile(
    @SerialName("rules_version") val rulesVersion: String,
    val cases: List<TextCase>,
    @SerialName("invalid_ingredient_names") val invalidIngredientNames: List<String>,
)

@Serializable
private data class TextCase(val name: String, val input: String, val expected: String)

@Serializable
private data class CycleCase(val name: String, val input: CycleInput, val expected: ExpectedForecast?)

/** `CycleForecast` flattened so a vector reads one row per field; positions 0–13 are offsets 1–14. */
@Serializable
private data class ExpectedForecast(
    val state: BiologicalState,
    @SerialName("traffic_light_observed") val trafficLightObserved: Boolean,
    @SerialName("estimated_cycle_length") val estimatedCycleLength: Int,
    @SerialName("complete_cycles") val completeCycles: Int,
    @SerialName("cycle_start") val cycleStart: Int,
    @SerialName("is_overdue") val isOverdue: Boolean,
    @SerialName("period_starts") val periodStarts: List<Int>,
    @SerialName("today_risk_score") val todayRiskScore: Int,
    @SerialName("cycle_days") val cycleDays: List<Int>,
    val phases: List<CyclePhase>,
    @SerialName("risk_scores") val riskScores: List<Int>,
    @SerialName("risk_intensities") val riskIntensities: List<RiskIntensity>,
) {
    companion object {
        fun of(forecast: CycleForecast): ExpectedForecast {
            val days = forecast.projection
            check(days.map { it.offset } == (1..14).toList()) { "projection offsets ${days.map { it.offset }}" }
            check(days.all { it.epochDay == forecast.today.epochDay + it.offset }) { "projection epoch days drift from today" }
            return ExpectedForecast(
                state = forecast.state,
                trafficLightObserved = forecast.trafficLightObserved,
                estimatedCycleLength = forecast.estimatedCycleLength,
                completeCycles = forecast.completeCycles,
                cycleStart = forecast.cycleStart,
                isOverdue = forecast.isOverdue,
                periodStarts = forecast.periodStarts,
                todayRiskScore = forecast.today.riskScore,
                cycleDays = days.map { it.cycleDay },
                phases = days.map { it.phase },
                riskScores = days.map { it.riskScore },
                riskIntensities = days.map { it.riskIntensity },
            )
        }
    }
}
