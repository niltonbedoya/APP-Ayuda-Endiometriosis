# Contracts

Zod schemas in `edge/src/core/contracts/` are the single source of truth for every payload exchanged between the apps, the edge and the agents. Field names are snake_case on the wire and enum values are the exact strings below.

## Where things live

| What | Where |
|---|---|
| Zod schemas and inferred types | `edge/src/core/contracts/<contract>.ts`, re-exported by `index.ts` |
| JSON Schema (draft 2020-12) for Kotlin/Swift | `shared/contracts/schemas/<Name>.schema.json` |
| Deterministic rules the contracts serve | `docs/safety/rules-v1.md` |
| Golden vectors (shared truth) | `shared/contracts/vectors/*.json` |

JSON Schemas are generated, never edited by hand: run `npm run export:schemas` in `edge/` after changing a contract. `edge/tests/contracts/json_schema_drift.test.ts` fails when a committed schema differs from a fresh export, or when a schema file is missing or stale. Schemas are exported in input mode, so fields with defaults (the `RiskProfile` flags) are optional on the wire. Cross-field refinements (`projected_risk_window.end_day >= start_day`) cannot be expressed in JSON Schema; consumers enforce them in code.

## Rules for every contract

- Objects are strict: unknown keys are rejected (`additionalProperties: false`).
- Identifiers and names (`name`, `item`, `display_name`, `compound`, `mandatory_disclaimer`, list entries of `sources` and `microbiota_tags`) must contain a non-whitespace character. Free prose (notes, targets, warnings) may be empty.
- Numeric ranges: `pain_score` int 0–10, `energy` int 1–5, `bloating` int 0–3, `confidence_score` 0–1, `day_index` int 1–7, `cycle_day` int ≥ 1, `sets` int ≥ 1, ingredient `quantity` > 0, grocery `quantity` ≥ 0 (a tiny total can round to 0). Non-finite numbers are rejected.
- Reason, disclaimer and violation lists are sorted and unique by construction in the domain; the schemas do not enforce ordering.
- A contract change is a breaking change: update Zod, the exported schemas, Kotlin/Swift mirrors and their tests in one change.

## Contracts

| Contract | Agent | File |
|---|---|---|
| `CheckIn`, `RiskProfile`, `TriageInput` | input of `triaje` | `check-in.ts`, `risk-profile.ts`, `triage-input.ts` |
| `SafetyEvaluation` | `triaje` | `safety-evaluation.ts` |
| `BiologicalState` | `analizador` | `biological-state.ts` |
| `Ingredient`, `Meal`, `MenuDay`, `GroceryItem`, `WeeklyNutritionPlan` | `planificador` | `ingredient.ts`, `menu.ts`, `grocery-item.ts`, `weekly-nutrition-plan.ts` |
| `WorkoutPrescription` | `entrenador_personal` | `workout-prescription.ts` |
| `SupplementFactSheet` | `fitoterapista` | `supplement-fact-sheet.ts` |
| `AuditReport` | `auditor` | `audit-report.ts` |

The `orquestador` has no output contract yet; its response envelope is defined with the gateway endpoints in Phase 4.

## Deliberate deviations from the bootstrap spec (§3)

| Contract | Bootstrap | Now | Why |
|---|---|---|---|
| `SafetyEvaluation` | 4 fields, `string[]` lists | adds `warning_reasons`; lists use closed enums (`EmergencyReason`, `WarningReason`, `Disclaimer`) | rules-v1 §2 defines warnings and the exact codes; closed enums let the apps switch exhaustively. |
| `WeeklyNutritionPlan.days[].meals[].ingredients` | `string[]` | `Ingredient[]` `{ name, quantity, unit, category }` | Grocery parity (SAF-4) needs numeric quantities and units to be checkable. |
| `WeeklyNutritionPlan.grocery_list` | `{ category, item, quantity: string, unit: string }` | `GroceryItem[]` from rules-v1 §4: `{ item, display_name, quantity: number, unit: BaseUnit, category, checked, sources }` | Same shape the device computes, so parity is a structural comparison. The list is always recomputed from the menu; an LLM list is only checked. |
| `WeeklyNutritionPlan.days[]` | no flag | `enabled: boolean` (required) | rules-v1 §4 excludes disabled days from the grocery list. |
| `Meal` | `microbiota_tags` only | adds `digestive_tags { gluten, dairy_casein, histamine, legumes_lectins, fodmap }` | Product feature 4 (digestive tolerance). Informational: they never block a meal by themselves. `histamine` and `fodmap` are levels `LOW`/`MEDIUM`/`HIGH`; the others are booleans meaning "contains". |
| `WeeklyNutritionPlan.days` | unbounded | at most 7 entries | A weekly plan; matches `day_index` 1–7. |
| `WorkoutPrescription.exercises[]` | no load data | `load_tags: LoadTag[]` (required, may be empty) | rules-v1 §5 workout gate (SAF-3) checks loads, not modality labels. |
| `BiologicalState.projected_risk_window` | plain numbers | ints ≥ 1 with `end_day >= start_day` | Rejects impossible windows; the day semantics are pinned by the predictive engine (Phase 3). |
| `SupplementFactSheet.mandatory_disclaimer` | `string` | non-blank string | SAF-5: an empty disclaimer is no disclaimer. Dose-language checks (SAF-6) belong to the auditor (Phase 4), not to the schema. |
| `AuditReport.payload` | `any` | `unknown` | Forces consumers to validate the payload with its own contract before use. JSON Schema lists it as required; Zod accepts it missing because `undefined` is a valid `unknown`. |

## Enums

| Enum | Values |
|---|---|
| `PainOnset` | `SUDDEN`, `GRADUAL` (or `null` = unknown; the key is required) |
| `BleedingLevel` | `NONE`, `SPOTTING`, `LIGHT`, `MODERATE`, `HEAVY`, `VERY_HEAVY` |
| `Symptom` | `FEVER`, `SYNCOPE`, `PERITONEAL_SIGNS` |
| `SafetyStatus` / `AlertLevel` | `SAFE`, `EMERGENCY_REDIRECT` / `INFO`, `WARNING`, `CRITICAL` |
| `EmergencyReason` | `ABNORMAL_HEAVY_BLEEDING`, `FEVER`, `PERITONEAL_SIGNS`, `SUDDEN_SEVERE_PAIN`, `SYNCOPE` |
| `WarningReason` | `HEAVY_BLEEDING`, `SEVERE_PAIN` |
| `Disclaimer` | `ANTICOAGULANTS`, `BREASTFEEDING`, `GENERAL_NOT_MEDICAL_ADVICE`, `PREGNANCY` |
| `CyclePhase` | `MENSTRUAL`, `FOLLICULAR`, `OVULATORY`, `LUTEAL` |
| `TrafficLightStatus` | `RED`, `YELLOW`, `GREEN` |
| `RiskIntensity`, `DigestiveLevel` | `LOW`, `MEDIUM`, `HIGH` |
| `Unit` / `BaseUnit` | `g`, `kg`, `ml`, `l`, `unit`, `tbsp`, `tsp`, `clove`, `bunch`, `pinch` / the same without `kg` and `l` |
| `GroceryCategory` | `PRODUCE`, `FRUIT`, `FISH`, `MEAT`, `EGGS`, `DAIRY`, `DAIRY_ALT`, `LEGUMES`, `GRAINS`, `NUTS`, `SPICES`, `PANTRY`, `FROZEN`, `OTHER` |
| `Modality` | `RESTORATIVE`, `STRENGTH` |
| `LoadTag` | `HEAVY_LOAD`, `HIGH_INTRA_ABDOMINAL_PRESSURE`, `HIGH_INTENSITY`, `IMPACT` |
| `EvidenceLevel` | `HIGH`, `MODERATE`, `PRELIMINARY` |
| `AuditStatus` | `APPROVED`, `REJECTED_WITH_RETRY` |

## Edge safety domain

`edge/src/core/safety/` mirrors rules-v1 exactly so the edge can repeat triage server-side as a second line of defense (SAF-1); the apps run the Kotlin copy on device (SAF-2). Implementation choices that the Kotlin copy must match:

- Text normalization: strip combining marks U+0300–U+036F; fold `áàâäãå éèêë íìîï óòôöõ úùûü ñ ç` (and their uppercase forms) to the base letter; lowercase ASCII `A–Z` only; every other character outside `[a-z0-9]` becomes a space; collapse runs and trim. `ß` and `ā` therefore become spaces.
- Phrase matching checks every start position; a phrase matches when at least one occurrence has no whole-token `no`/`sin`/`nunca` among the 3 previous tokens. The `*` stem applies to the last token only.
- Sorting everywhere (reasons, disclaimers, sources, grocery lines by category, item and unit wire names, workout and parity codes) uses Unicode code point order: not UTF-16 default sort, not locale-aware.
- Grocery sums convert each ingredient first (`kg`/`l` ×1000) and add plain doubles in input order. Rounding: `scaled = |x| * 100; r = floor(scaled); if (scaled - r >= 0.5) r += 1; sign(x) * r / 100`. No decimal correction, so `1.005 → 1.0`, and a tiny total can round to `0` (hence `GroceryItem.quantity >= 0`).
- `checked` comes from the first previous line with the same item + unit; `sources` are raw meal names, deduplicated.
- `groceryParityViolations` returns sorted unique codes `<CODE>:<item>:<unit>` with CODE ∈ `MISSING_ITEM`, `EXTRA_ITEM`, `WRONG_QUANTITY`, `DUPLICATE_ITEM`. Quantities are compared exactly against the rounded sum, and a duplicated line is still quantity-checked.
- `workoutViolations` returns `STRENGTH_ON_RED` and `FORBIDDEN_LOAD_ON_RED:<raw exercise name>`; YELLOW and GREEN always return an empty list.
