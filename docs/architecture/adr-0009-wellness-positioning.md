# ADR-0009: Wellness positioning, no clinical features

- **Status:** Accepted (2026-11-28). It is applied milestone by milestone; see [`tasks.md`](../../openspec/changes/wellness-repositioning/tasks.md). M1 to M5 have landed: the contracts below are the ones in force since M4 (2026-11-29). M5 added the wellness-language rules (WEL-6) and moved the application ID and the edge domain ([ADR-0010](adr-0010-application-id-and-domain.md)).
- **Supersedes in part:** the clinical scope of [`bootstrap-spec.md`](bootstrap-spec.md), [ADR-0006](adr-0006-curated-knowledge-and-local-search.md) (supplement catalog) and [ADR-0008](adr-0008-on-device-scan-and-report.md) (report scan).

## Decision

Marea is a **cycle-aware wellness assistant**. It tracks energy, discomfort and flow, shows the user's own patterns, and adapts real-food menus and movement to the day. It does not evaluate symptoms, predict disease states, read medical documents or talk about supplements or drugs. Under EU MDR art. 2(1), it is meant to stay outside the definition of a medical device. The reasoning and the deviations from the owner's directive are in the [proposal](../../openspec/changes/wellness-repositioning/proposal.md).

## Folder structure after the change

Only the folders that change are shown.

```
shared/src/commonMain/kotlin/com/ayudaendo/shared/
  triage/            removed (M1)
  safety/            red-flag rules removed; workout gate kept (M1)
  scan/              removed (M2, done)
  report/            became export/: records export rules, CSV columns (M2, done)
  knowledge/         removed (M3)
  cycle/             CycleEngine → produces WellnessState (M4, done)
  wellness/          new: notice + "Cuándo consultar" content keys (M1)
shared/contracts/
  vectors/triage.json                         removed (M1)
  vectors/scan_legibility, report_title,
          report_summary                      removed; vectors/export_columns.json added (M2, done)
  catalog/knowledge/                          removed (M3)
  catalog/exercises.json                      modality GENTLE | STRENGTH (M4, done)
  schemas/                                    regenerated from Zod (M4, done)
android/app/src/main/java/com/ayudaendo/app/
  ui/screens/emergency/     removed (M1)
  ui/screens/help/          new: "Cuándo consultar" (M1)
  ui/screens/reports/       scan removed; became ui/screens/export/ (M2, done)
  ui/screens/guide/         supplement sheets and articles removed (M3)
  data/scan/                removed, with ML Kit and CAMERA (M2, done)
  data/report/              became data/export/ (M2, done)
  data/knowledge/           removed (M3)
ios/AyudaEndo/Features/     same removals and additions as Android
                            (VisionTextRecognizer, Reports, ReportPdf, Guide)
edge/src/
  core/safety/              triage removed; wellness-language rules (M1, M5)
  core/contracts/           see below
  agents/                   orchestrator, planner, trainer, auditor
docs/safety/rules-v1.md     replaced by docs/wellness/rules-v2.md (M4, done)
```

## Agents

| Agent | Where | Role after the change |
|-------|-------|-----------------------|
| `orquestador` | edge | Validates the request, sanitizes user text (OWASP LLM01), routes straight to the planner or the trainer, and runs the auditor. It keeps no memory: no Engram, no store of user data (PRIV-1) |
| `analizador` | device (`shared` `CycleEngine`) | Produces `WellnessState` from the user's own records. Deterministic, offline, no LLM |
| `planificador` | edge | Unchanged in shape: `WeeklyNutritionPlan`, conversational replacement, batch cooking, digestive tags. The grocery list is always derived on the device (WEL-3) |
| `entrenador_personal` | edge, optional | Produces a `WorkoutPlan` that only picks catalog exercises. Offline, the app builds the same plan from the catalog |
| `auditor` | edge, and re-checked on the device | Schema, wellness language (WEL-6), no supplements or drugs (WEL-4), no load on RED (WEL-2), grocery parity (WEL-3). Attaches the wellness notice code to every response |
| `triaje` | — | Removed (M1) |
| `fitoterapista` | — | Removed (M3) |

## Contracts (Zod, source of truth)

In force since M4. The field docs are in [`docs/contracts/README.md`](../contracts/README.md) and [`rules-v2.md`](../wellness/rules-v2.md) §6; `wellness_contracts.json` pins them on every side.

```ts
// check-in.ts (M1 removes pain_onset and symptoms; M4 renames the fields)
export const FlowLevelSchema = z.enum(['NONE', 'SPOTTING', 'LIGHT', 'MODERATE', 'HEAVY', 'VERY_HEAVY']);
export const CheckInSchema = z.strictObject({
  discomfort: z.int().min(0).max(10),   // was pain_score; same scale, no data loss
  energy: z.int().min(1).max(5),
  bloating: z.int().min(0).max(3),
  flow_level: FlowLevelSchema,          // was bleeding_level
});

// wellness-state.ts (M4, replaces biological-state.ts)
export const IntensitySchema = z.enum(['LOW', 'MEDIUM', 'HIGH']);
export const LowEnergyWindowSchema = z.strictObject({
  start_day: z.int().min(1),
  end_day: z.int().min(1),
  intensity: IntensitySchema,
}); // refine: end_day >= start_day
export const WellnessStateSchema = z.strictObject({
  current_phase: CyclePhaseSchema,          // MENSTRUAL | FOLLICULAR | OVULATORY | LUTEAL
  traffic_light_status: TrafficLightStatusSchema, // RED | YELLOW | GREEN
  cycle_day: z.int().min(1),
  estimate_confidence: z.number().min(0).max(1), // was confidence_score; cycle estimate quality
  projected_low_energy_window: LowEnergyWindowSchema, // was projected_risk_window
});

// workout-plan.ts (M4, replaces workout-prescription.ts)
export const ModalitySchema = z.enum(['GENTLE', 'STRENGTH']); // was RESTORATIVE | STRENGTH
export const WorkoutPlanSchema = z.strictObject({
  modality: ModalitySchema,
  exercises: z.array(ExerciseSchema),     // safety_notes → movement_notes
  intensity_guidelines: z.array(z.string()), // was contraindicated_movements
});

// agent-request.ts
export const AgentRequestTypeSchema = z.enum(['NUTRITION_PLAN', 'NUTRITION_REPLACE', 'WORKOUT_PLAN']);
// SUPPLEMENT_INFO and risk_profile removed (M3)

// agent-response.ts
export const AgentOutcomeSchema = z.enum(['COMPLETED', 'FALLBACK']); // EMERGENCY_REDIRECT removed (M1)
export const NoticeCodeSchema = z.enum(['AUDIT_REJECTED', 'INVALID_MODEL_OUTPUT', 'PROVIDER_UNAVAILABLE']);
// every response carries wellness_notice: 'WELLNESS_V1' (WEL-1)
```

**Removed:**
- `SafetyEvaluation`, `TriageInput` and `PainOnset`, in M1;
- `SupplementFactSheet`, `KnowledgeContent` and `RiskProfile`, in M3.

**Unchanged:** `WeeklyNutritionPlan`, `MenuDay`, `Meal`, `Ingredient`, `GroceryItem` and `AuditReport`. `AuditReport` gains the wellness-language rule IDs.

Each contract change is breaking. It updates Zod, the exported JSON Schemas, the Kotlin and Swift mirrors and the golden vectors in one commit, as `CLAUDE.md` §3 requires.

## Stored data on the device

The removals delete stored tables: red-flag events in M1, scanned reports in M2, the risk profile and supplement favorites in M3. Each milestone ships a Room migration and a GRDB migration, pinned by migration tests from the previous schema. The renamed check-in fields keep their values. Deleting stored data is high risk (risk item 1 in `tasks.md`), so each migration gets its own commit and review.

## Consequences

- No clinical sign-off is needed. The remaining legal work is GDPR: privacy policy, terms and disclaimer, consent v5, records of processing and a light DPIA (M6).
- The app loses its active safety net. The static "Cuándo consultar" page and the wellness notice are its replacement. The page is the one place where 112 appears.
- ML Kit and the camera permission leave the Android app. That removes the telemetry question and shrinks the APK.
