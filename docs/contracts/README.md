# Contracts

> **Contracts change with the repositioning.** The proposed shapes are in [ADR-0009](../architecture/adr-0009-wellness-positioning.md#contracts-zod-source-of-truth). M1, M3 and M4 have landed them: M4 renamed `BiologicalState` to `WellnessState`, `WorkoutPrescription` to `WorkoutPlan` and the check-in fields to `discomfort` and `flow_level`.

Zod schemas in `edge/src/core/contracts/` are the single source of truth for every payload exchanged between the apps, the edge and the agents. Field names are snake_case on the wire and enum values are the exact strings below.

## Where things live

| What | Where |
|---|---|
| Zod schemas and inferred types | `edge/src/core/contracts/<contract>.ts`, re-exported by `index.ts` |
| JSON Schema (draft 2020-12) for Kotlin/Swift | `shared/contracts/schemas/<Name>.schema.json` |
| Deterministic rules the contracts serve | `docs/wellness/rules-v2.md` |
| Golden vectors (shared truth) | `shared/contracts/vectors/*.json` |
| Curated catalog (exercises) | `shared/contracts/catalog/exercises.json` |

JSON Schemas are generated, never edited by hand: run `npm run export:schemas` in `edge/` after changing a contract. `edge/tests/contracts/json_schema_drift.test.ts` fails when a committed schema differs from a fresh export, or when a schema file is missing or stale. Schemas are exported in input mode, so fields with defaults (`batch_cooking`) are optional on the wire. Cross-field refinements (`projected_low_energy_window.end_day >= start_day`) cannot be expressed in JSON Schema; consumers enforce them in code.

## Rules for every contract

- Objects are strict: unknown keys are rejected (`additionalProperties: false`).
- Identifiers and names (`name`, `item`, `display_name`, list entries of `sources` and `microbiota_tags`) must contain a non-whitespace character. Free prose (notes, targets, warnings) may be empty.
- Numeric ranges: `discomfort` int 0–10, `energy` int 1–5, `bloating` int 0–3, `estimate_confidence` 0–1, `day_index` int 1–7, `cycle_day` int ≥ 1, `sets` int ≥ 1, ingredient `quantity` > 0, grocery `quantity` ≥ 0 (a tiny total can round to 0). Non-finite numbers are rejected.
- Reason and violation lists are sorted and unique by construction in the domain; the schemas do not enforce ordering.
- A contract change is a breaking change: update Zod, the exported schemas, Kotlin/Swift mirrors and their tests in one change.

## Contracts

| Contract | Agent | File |
|---|---|---|
| `CheckIn` | input of every agent request: `discomfort` (was `pain_score`), `energy`, `bloating`, `flow_level` (`FlowLevel`, was `bleeding_level`, same values); no symptom or triage evaluation (WEL-1). The check-in only yields its traffic light. There is no profile contract: no pregnancy, breastfeeding or medication data is collected (M3) | `check-in.ts` |
| `WellnessState` | `analizador` (the on-device `CycleEngine`): `current_phase`, `traffic_light_status`, `cycle_day`, `estimate_confidence` (was `confidence_score`) and `projected_low_energy_window` `{ start_day, end_day, intensity }` (was `projected_risk_window` with `risk_intensity`) | `wellness-state.ts` |
| `Ingredient`, `Meal`, `MenuDay`, `GroceryItem`, `WeeklyNutritionPlan` | `planificador` | `ingredient.ts`, `menu.ts`, `grocery-item.ts`, `weekly-nutrition-plan.ts` |
| `WorkoutPlan` | `entrenador_personal`: `modality` `GENTLE` or `STRENGTH` (was `RESTORATIVE`), `exercises` with `movement_notes` (was `safety_notes`), `intensity_guidelines` (was `contraindicated_movements`) | `workout-plan.ts` |
| `AuditReport` | `auditor` | `audit-report.ts` |
| `AgentRequest` | body of `POST /v1/agent` (de-identified, PRIV-2) | `agent-request.ts` |
| `AgentResponse` | `orquestador` envelope of `POST /v1/agent` | `agent-response.ts` |

## Gateway envelope (Phase 4)

- `AgentRequest`: `{ type, checkin, current_phase?, message?, projected_phases?, batch_cooking?, current_plan?, replace_target? }`. Strict at every level, so identity fields (name, email, date of birth) or raw history are rejected. `message` is at most 1000 UTF-16 code units; the edge sanitizes it (`sanitizeUserText` in `user-text.ts`) before any model sees it. Request bodies are capped at 32 KiB, except `NUTRITION_REPLACE` (it carries the whole current plan), which is capped at 128 KiB; a larger body gets 413 `payload_too_large`. The gateway answers within 30 s, except planner requests (`NUTRITION_PLAN`, `NUTRITION_REPLACE`), which may take up to 120 s: the apps must allow at least that before timing out.
- Per-type fields (Phase 5), enforced by Zod and not expressible in JSON Schema (issues are `<path>:custom`):
  - `projected_phases`: 1–7 `CyclePhase` values, index 0 = plan day 1; the plan has one day per entry (7 when absent). `batch_cooking`: boolean, default `false`. Both are allowed only for `NUTRITION_PLAN`.
  - `NUTRITION_REPLACE` swaps one meal of the active plan and requires `current_plan` (a `WeeklyNutritionPlan`, the app's grocery list included so `checked` survives), `replace_target` and a `message` that is not blank after sanitizing (whitespace, control, zero-width/format characters and variation selectors alone are blank). `current_plan` and `replace_target` are rejected for every other type.
  - No profile field (M3): an old body carrying `profile` is rejected as an unknown key. The planner and the trainer receive no pregnancy, breastfeeding or medication data, and the prompts ask for real foods and movement only (WEL-4).
  - `replace_target`: strict `{ day_index: int 1–7, meal_index: int ≥ 0 }`. `day_index` is the plan day's own `day_index` (not its position) and must match exactly one day of `current_plan` (else `replace_target.day_index:custom`); `meal_index` is the 0-based position in that day's `meals` and must exist (else `replace_target.meal_index:custom`).
- Plan structure (`NUTRITION_PLAN`): the auditor rejects (`REJECTED_WITH_RETRY`) a schema-valid plan whose day count differs from the requested one (`projected_phases.length`, or 7 when absent), whose `day_index` values are not exactly 1..n each once (any order), or that has a day with zero meals. Like every contract violation, the codes are fed back for the single audit retry, then the safe fallback applies.
- Menu consensus (`NUTRITION_REPLACE`): the auditor rejects (`REJECTED_WITH_RETRY`) any candidate that changes something other than the target meal. Every day must equal `current_plan` position by position: same day count, `day_index`, `enabled`, `batch_cooking_flag` (absent and `false` differ), meal count, and every non-target meal field for field (object key order is irrelevant; array order matters). The target meal must differ. `seasonality_notes` are not compared: the auditor copies `current_plan.seasonality_notes` onto the candidate, so a model that rewrites them does not fail a valid replacement. The grocery list is recomputed from the candidate (WEL-3), carrying `checked` from `current_plan.grocery_list` by item + unit, and the WEL-4 supplement, drug and dose check runs on the whole candidate, copied notes included.
- `AgentResponse`: `{ outcome, request_type, wellness_notice, result?, audit?, notice?, provider?, model? }`. `audit` is an `AuditReport` without `payload` (the approved artifact travels once, in `result`). Cross-field rules, enforced by Zod and not expressible in JSON Schema:
  - `wellness_notice` (WEL-1, M1): always `WELLNESS_V1`, on every outcome. The apps show their own localized note for it; a response without it is rejected. The edge runs no symptom or triage evaluation, so there is no `EMERGENCY_REDIRECT` outcome. The server-side traffic light stays.
  - `COMPLETED`: `result` present, `audit.status = APPROVED`, `provider` and `model` present, no `notice`.
  - `FALLBACK`: `notice.code` one of `AUDIT_REJECTED`, `INVALID_MODEL_OUTPUT`, `PROVIDER_UNAVAILABLE`. No `result`, except for `NUTRITION_REPLACE`, where `result`, when present, is a `WeeklyNutritionPlan`: the request's `current_plan` unchanged with its grocery list recomputed (`checked` kept), so the replacement did not happen and nothing changes for the user. `result` is absent when that plan fails the edge's own contract or WEL-4 audit; the app then keeps the plan it already has. And except for `WORKOUT_PLAN` (Phase 6), where `result`, when present, is a `WorkoutPlan`: the catalog default session for `modalityFor(status)`, composed like a trainer answer and audited before it is sent. The production trainer always carries it.
- Workout trainer (`WORKOUT_PLAN`, Phase 6): the model never writes the plan. It sees the server-side traffic-light status, `modalityFor(status)`, only the catalog entries of that modality as `{ id, target, summary, dose, default_sets, max_sets }`, `current_phase` (or `null`) and the sanitized `message`, and answers only `{ exercises: [{ exercise_id, sets }] }` (3–6 items, `sets` int ≥ 1, strict). A malformed answer is a contract violation (`<path>:<zod issue code>` against that pick schema). The edge composes the `WorkoutPlan` from the catalog: `modality = modalityFor(status)`; per pick `name = exercise_id`, `biomechanical_target` = catalog `target`, `reps_or_duration` = `"<amount> s"` (TIME) or `"<amount> reps"` (REPS), `video_ref` and `load_tags` from the catalog, `movement_notes = ""`; `intensity_guidelines = []`. The apps render names, cues and dose from their own es-ES strings keyed by `exercise_id`.
- Records export (`shared/contracts/vectors/export_columns.json`, `rules_version` `"1"`, M2): the CSV of "Exportar mis registros", built by `shared/export/ExportRules` on the device and never sent to the edge. UTF-8 with a BOM, comma separator, CRLF after every record (the last one included), RFC 4180 quoting. The fixed header is `date,discomfort,energy,bloating,flow_level,traffic_light,note`; dates are ISO `yyyy-MM-dd`, enums are wire names, a missing note is an empty cell. A cell starting with `=`, `+`, `-`, `@`, tab or CR is prefixed with `'` before quoting (formula guard). Rows are the stored days inside the range, one per date, ascending. Kotlin JVM tests and XCTests read the vector; the edge does not.
- Wellness contracts (`shared/contracts/vectors/wellness_contracts.json`, `rules_version` `"2"`, M4): one wire document per case for `CheckIn`, `WellnessState` or `WorkoutPlan`, accepted (and read back unchanged, numbers compared as numbers) or rejected. Vitest parses it with the Zod contracts; the Kotlin JVM tests and XCTest use `SwiftInterop.canonicalContractJson`, a strict decoder (unknown keys rejected, every required field present). The retired names never pass.
- Exercise catalog (`shared/contracts/catalog/exercises.json`, `catalog_version` `"1"`, modality `GENTLE` or `STRENGTH` since M4): the single source of truth for ids, modality, load tags, dose, `default_sets`, `max_sets`, `rest_seconds`, `video_ref` and the default session per modality. The edge bundles it (`edge/src/core/workout/catalog.ts`) and validates it at load: unique ids, `default_sets <= max_sets`, default sessions made of distinct ids of their own modality.
- `result` by `request_type`: `NUTRITION_PLAN` and `NUTRITION_REPLACE` → `WeeklyNutritionPlan` (grocery list always recomputed by the auditor), `WORKOUT_PLAN` → `WorkoutPlan`. Apps validate it with that contract. `SUPPLEMENT_INFO` is gone (M3): a body with it is 400 `invalid_request`.
- `audit.atomic_parity_verified` is `false` for artifacts without a grocery list (not applicable).
- Auditor violation codes: contract `<path>:<zod issue code>`; for `NUTRITION_PLAN`, `PLAN_STRUCTURE:<path>` with paths into the candidate: `days` (day count differs from the requested one), `days.<i>.day_index` (outside 1..n or repeating an earlier day), `days.<i>.meals` (no meals), `days.<i>.slots` (an enabled day is not exactly BREAKFAST, LUNCH, DINNER in order), `days.<i>.meals.<j>.repeated` (a meal name used earlier in the plan, ignoring case and accents); for `NUTRITION_REPLACE`, `MENU_CONSENSUS:<path>` with paths into the candidate: `days` (day count), `days.<i>.day_index|enabled|batch_cooking_flag`, `days.<i>.meals` (meal count), `days.<i>.meals.<j>` (a changed non-target meal), `days.<i>.meals.<j>.unchanged` (target not replaced), `days.<i>.meals.<j>.slot` (the replacement changed the slot of a slotted target), `replace_target` (no such target in `current_plan`); WEL-4 `SUPPLEMENT_TERM:<path>`, `DRUG_TERM:<path>`, `DOSE_LANGUAGE:<rule>:<path>` and WEL-6 `CONDITION_TERM:<path>`, `DIAGNOSTIC_TERM:<path>` (see below); safety `STRENGTH_ON_RED`, `FORBIDDEN_LOAD_ON_RED:<exercise>`, and the catalog gate's `MODALITY_MISMATCH`, `UNKNOWN_EXERCISE:<id>`, `CATALOG_MODALITY:<id>`, `SETS_ABOVE_CATALOG:<id>`, `DUPLICATE_EXERCISE:<id>`. Sorted and unique.
- WEL-4 (M3): every string of a plan or a workout (meal and ingredient names, tags, notes, exercise fields) is normalized (lookalikes folded, `µ`/`μ` read as `u`) and checked against the data-driven lists in `edge/src/agents/safety-patterns.ts`. A supplement or dosage form (capsules, tablets, powders and the like) gives `SUPPLEMENT_TERM`, a drug or drug class gives `DRUG_TERM`, and dosing language gives `DOSE_LANGUAGE`: the word `dosis`, a number with `mg`, `mcg`, `µg`, `UI` or `IU`, "take N", "every N hours", "N times a day". Real foods stay allowed: `cúrcuma` alone, `antiinflamatorio` alone (only "antiinflamatorio no esteroideo" is a drug class), and amounts in `g` or `ml`. A rejected candidate gets the single audit retry, then the safe fallback (WEL-5). Pinned by `edge/tests/invariants/no_supplements.test.ts`.
- WEL-6 (M5): the same strings, normalized the same way, are checked against `CONDITION_TERMS` (a disease or condition: `endometriosis`, `enfermedad`, `patología`…) and `DIAGNOSTIC_TERMS` (`dolor`, `EVA`, `sangrado`, `síntoma`, `crisis`, `brote`, `riesgo`, `triaje`, `urgencia`, `prescripción`, `contraindicado`, `miofascial`, `informe médico`, `ginecóloga`, `diagnóstico`… with their inflections). Kitchen words stay allowed: sprouts (`brotes de soja`, `ensalada de brotes`) and `suelo pélvico` alone. The replace fallback's echo is held to WEL-4 and WEL-6 too. Pinned by `edge/tests/invariants/condition_language.test.ts`, which also proves every glossary term of `spec-delta.md` is rejected.
- HTTP errors are `{ error: <code> }` (`invalid_request` adds `issues: ["<path>:<code>"]`, never values): 400 `invalid_json` / `invalid_request`, 401 `unauthorized`, 403 `origin_not_allowed`, 404 `not_found`, 405 `method_not_allowed`, 413 `payload_too_large`, 415 `unsupported_media_type`, 422 `unsupported_request_type`, 429 `rate_limited`, 500 `internal_error`, 503 `service_unavailable`.

## Deliberate deviations from the bootstrap spec (§3)

| Contract | Bootstrap | Now | Why |
|---|---|---|---|
| `WeeklyNutritionPlan.days[].meals[].ingredients` | `string[]` | `Ingredient[]` `{ name, quantity, unit, category }` | Grocery parity (WEL-3) needs numeric quantities and units to be checkable. |
| `WeeklyNutritionPlan.grocery_list` | `{ category, item, quantity: string, unit: string }` | `GroceryItem[]` from rules-v2 §4: `{ item, display_name, quantity: number, unit: BaseUnit, category, checked, sources }` | Same shape the device computes, so parity is a structural comparison. The list is always recomputed from the menu; an LLM list is only checked. |
| `WeeklyNutritionPlan.days[]` | no flag | `enabled: boolean` (required) | rules-v2 §4 excludes disabled days from the grocery list. |
| `Meal` | `microbiota_tags` only | adds `digestive_tags { gluten, dairy_casein, histamine, legumes_lectins, fodmap }` | Product feature 4 (digestive tolerance). Informational: they never block a meal by themselves. `histamine` and `fodmap` are levels `LOW`/`MEDIUM`/`HIGH`; the others are booleans meaning "contains". |
| `Meal` | no slot | adds optional `slot: 'BREAKFAST' | 'LUNCH' | 'DINNER'` | S9: menus are organised in breakfast, lunch and dinner. Optional so plans stored before slots existed stay valid; a meal without a slot shows no label. The Kotlin mirror is `MealSlot` (`slot` omitted from the wire when absent). A `NUTRITION_PLAN` candidate must give every enabled day exactly three meals slotted `BREAKFAST`, `LUNCH`, `DINNER` in that order and no meal name repeated within the plan; a `NUTRITION_REPLACE` candidate keeps the slot of the meal it replaces (`MENU_CONSENSUS:days.<i>.meals.<j>.slot`). |
| `WeeklyNutritionPlan.days` | unbounded | at most 7 entries | A weekly plan; matches `day_index` 1–7. |
| `WeeklyNutritionPlan` sizes | unbounded | at most 6 meals per day, 25 ingredients per meal, 10 `microbiota_tags` per meal, 10 `seasonality_notes`, 1050 `grocery_list` items (7 days × 6 meals × 25 ingredients, so a list recomputed from any valid plan fits); meal and ingredient names at most 120 UTF-16 code units, tags and notes at most 300 | Bounds the planner prompt and answer by content, not only by body bytes (a replace request carries a whole plan). A grocery list over 1050 items is a contract violation (`grocery_list:too_big`). Zod enforces them for every provider; the Anthropic schema conversion drops `maxItems`/`maxLength`, so they are checked after the call. |
| `WorkoutPlan.exercises[]` | no load data | `load_tags: LoadTag[]` (required, may be empty) | rules-v2 §5 workout gate (WEL-2) checks loads, not modality labels. |
| `WorkoutPlan.exercises[]` | no id | `exercise_id` (required, `^[a-z][a-z0-9_]{1,63}$`), a catalog id | Phase 6 (P6-S2, breaking): the catalog gate checks ids against the curated catalog and overwrites `load_tags` and `video_ref` from it; the apps key names and posture cues by id. |
| `WellnessState.projected_low_energy_window` | plain numbers | ints ≥ 1 with `end_day >= start_day` | Rejects impossible windows; the day semantics are pinned by the predictive engine (Phase 3). |
| `AuditReport.payload` | `any` | `unknown` | Forces consumers to validate the payload with its own contract before use. JSON Schema lists it as required; Zod accepts it missing because `undefined` is a valid `unknown`. |

## Enums

| Enum | Values |
|---|---|
| `FlowLevel` | `NONE`, `SPOTTING`, `LIGHT`, `MODERATE`, `HEAVY`, `VERY_HEAVY` |
| `CyclePhase` | `MENSTRUAL`, `FOLLICULAR`, `OVULATORY`, `LUTEAL` |
| `TrafficLightStatus` | `RED`, `YELLOW`, `GREEN` |
| `Intensity`, `DigestiveLevel` | `LOW`, `MEDIUM`, `HIGH` |
| `Unit` / `BaseUnit` | `g`, `kg`, `ml`, `l`, `unit`, `tbsp`, `tsp`, `clove`, `bunch`, `pinch` / the same without `kg` and `l` |
| `GroceryCategory` | `PRODUCE`, `FRUIT`, `FISH`, `MEAT`, `EGGS`, `DAIRY`, `DAIRY_ALT`, `LEGUMES`, `GRAINS`, `NUTS`, `SPICES`, `PANTRY`, `FROZEN`, `OTHER` |
| `Modality` | `GENTLE`, `STRENGTH` |
| `LoadTag` | `HEAVY_LOAD`, `HIGH_INTRA_ABDOMINAL_PRESSURE`, `HIGH_INTENSITY`, `IMPACT` |
| `AuditStatus` | `APPROVED`, `REJECTED_WITH_RETRY` |
| `AgentRequestType` | `NUTRITION_PLAN`, `NUTRITION_REPLACE`, `WORKOUT_PLAN` |
| `AgentOutcome` | `COMPLETED`, `FALLBACK` |
| `NoticeCode` | `AUDIT_REJECTED`, `INVALID_MODEL_OUTPUT`, `PROVIDER_UNAVAILABLE` |
| `WellnessNotice` | `WELLNESS_V1` |

## Edge safety domain

`edge/src/core/safety/` mirrors `docs/wellness/rules-v2.md` (traffic light, grocery list, workout gate) exactly; the apps run the Kotlin copy on the device. M1 removed the triage and its phrase matching, M3 the profile disclaimers. Implementation choices that the Kotlin copy must match:

- Text normalization: strip combining marks U+0300–U+036F; fold `áàâäãå éèêë íìîï óòôöõ úùûü ñ ç` (and their uppercase forms) to the base letter; lowercase ASCII `A–Z` only; every other character outside `[a-z0-9]` becomes a space; collapse runs and trim. `ß` and `ā` therefore become spaces.
- Sorting everywhere (sources, grocery lines by category, item and unit wire names, workout and parity codes) uses Unicode code point order: not UTF-16 default sort, not locale-aware.
- Grocery sums convert each ingredient first (`kg`/`l` ×1000) and add plain doubles in input order. Rounding: `scaled = |x| * 100; r = floor(scaled); if (scaled - r >= 0.5) r += 1; sign(x) * r / 100`. No decimal correction, so `1.005 → 1.0`, and a tiny total can round to `0` (hence `GroceryItem.quantity >= 0`).
- `checked` comes from the first previous line with the same item + unit; `sources` are raw meal names, deduplicated.
- `groceryParityViolations` returns sorted unique codes `<CODE>:<item>:<unit>` with CODE ∈ `MISSING_ITEM`, `EXTRA_ITEM`, `WRONG_QUANTITY`, `DUPLICATE_ITEM`. Quantities are compared exactly against the rounded sum, and a duplicated line is still quantity-checked.
- `workoutViolations` returns `STRENGTH_ON_RED` and `FORBIDDEN_LOAD_ON_RED:<raw exercise name>`; YELLOW and GREEN always return an empty list.
- `catalogGate(plan, status, catalog)` (P6-S3, vectors in `shared/contracts/vectors/catalog_gate.json`) returns sorted unique codes plus the normalized exercises in order. `MODALITY_MISMATCH` when the plan modality differs from `modalityFor(status)`. Per exercise, an id not in the catalog gives `UNKNOWN_EXERCISE:<id>`, keeps its own `load_tags` and `video_ref` and skips the other checks. Otherwise: `CATALOG_MODALITY:<id>` when the catalog modality differs from the plan's; `SETS_ABOVE_CATALOG:<id>` when `sets` is present and above `max_sets`; `DUPLICATE_EXERCISE:<id>` for an id already seen; and `load_tags` and `video_ref` are replaced by the catalog values. `workoutViolations` then runs on the normalized exercises, so `FORBIDDEN_LOAD_ON_RED` uses the catalog tags and the exercise's own `name`.

## Shared app rules (Phase 8)

The pure rules both apps apply on the device live in `shared/src/commonMain` (P8-S2), so Android and iOS run the same code; the apps keep only storage, network, coroutines and UI. Dates are `Int` epoch days (days since 1970-01-01 in the user's local calendar); the apps convert their own date types. Shared code returns enums and codes, never user copy.

| Rule | Shared entry point |
|------|--------------------|
| Check-in form | `checkin.CheckInDraft` (`toCheckIn`, `toCheckInOrNull`, `normalizedNote`, `CheckInDraft.from`) |
| Profile form | `profile.ProfileRules.validate` → `Set<ProfileError>`; ranges are the cycle engine's |
| Consent and app gate | `consent.ConsentRules` (`CURRENT_VERSION` = 5, `isCurrent`, `gate`, `canAccept`, `documentUrl`), `consent.ConsentDocument` (v5: wellness disclaimer, terms, privacy policy, each with its public `/legal/*` path) and `consent.AppGate`. Only the accepted version is stored, so v5 needs no migration |
| Traffic light | `checkin.TrafficLightClassifier.classify`, the only value derived from a check-in |
| Wellness (WEL-1) | `wellness.WellnessContent` (`EMERGENCY_NUMBER`, `DIAL_URI`): the "Cuándo consultar" page opens the dialer with it |
| Forecast input | `cycle.CycleInputs` (`fromProfile`, `forecast`, `LOOKBACK_DAYS`) |
| Menu (WEL-3, P5-S3) | `nutrition.withDeviceGroceryList`, `nutrition.NutritionRules` (`projectedPhases`, `replaceRequest`, `planOutcome`, `replaceOutcome`, `onlyTargetChanged`), `nutrition.NutritionOutcome` |
| Movement (WEL-2, P6-S5) | `workout.MovementRules`, `workout.WorkoutRules` (`notice`, `outcome`), `workout.toSession`, `workout.SessionExercise`, `workout.WorkoutOutcome` |
| Set timer | `workout.SetTimerState` state machine with `TimerPlan`; each app only drives `tick()` once a second |
| Home ring | `home.HomeRing.state` → `home.HomeRingState` |
| Gateway failures | `gateway.GatewayFailure` |

Swift calls the module through `interop.SwiftInterop`: `encodeAgentRequest`, `decodeAgentResponse`, `decodeAgentResponseFor` and `canonicalContractJson` return `null` for malformed or contract-violating input and never throw, and enum `entries` lists are exposed for forms. An uncaught Kotlin exception crashes an iOS app, so every new entry point that takes user or edge input either returns `null` or declares `@Throws` (a Swift `throws`): `CheckInDraft.toCheckIn` and the `TimerPlan` constructor.
