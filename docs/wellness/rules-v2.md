# Deterministic wellness rules — v2

Normative source for the shared domain (`shared/`) and the edge (`edge/`). It replaces `docs/safety/rules-v1.md` (ADR-0009, M4). Golden vectors in `shared/contracts/vectors/` pin every rule; every implementation (Kotlin, TypeScript, and Swift through the shared framework) must pass all of them. Changing a rule means changing this file, the vectors and every implementation in one change.

The vector files of these rules carry `rules_version` `"2"` (`SharedInfo.WELLNESS_RULES_VERSION`). `cycle.json` follows `docs/architecture/cycle-engine-v1.md` and `export_columns.json` follows the records export rules; both keep their own version.

Field names are snake_case on the wire (JSON). Kotlin, Swift and TypeScript map them 1:1.

Nothing here evaluates symptoms or predicts a health state. The only value derived from a check-in is its traffic light, which describes the user's own day and selects the kind of movement (§5).

## 1. Input model

`CheckIn`: the user's own entries for one day.

| Field | Type | Notes |
|---|---|---|
| `discomfort` | int 0–10 | Physical discomfort, the user's own rating. Was `pain_score` (v1), same scale |
| `energy` | int 1–5 | 1 = exhausted, 5 = full of energy |
| `bloating` | int 0–3 | none, mild, moderate, a lot |
| `flow_level` | `FlowLevel`: `NONE` \| `SPOTTING` \| `LIGHT` \| `MODERATE` \| `HEAVY` \| `VERY_HEAVY` | Menstrual flow. Was `bleeding_level` (v1), same values. `VERY_HEAVY` = soaking a pad or tampon in about an hour |

Unknown keys are rejected, so `pain_score` and `bleeding_level` no longer pass.

`message`: optional free text from the user (Spanish), sent to the planner only after sanitizing.

## 2. Text normalization

`normalize`, pinned by `text_normalization.json`, makes grocery keys and name checks agree byte for byte on every side:

1. Remove combining marks U+0300–U+036F; fold only `áàâäãå éèêë íìîï óòôöõ úùûü ñ ç` (and uppercase) to their base letter; lowercase ASCII `A–Z`; every other character outside `[a-z0-9]` becomes a space (so `ß`, `ā` and ligatures break tokens); collapse spaces; trim.
2. Platform Unicode normalization and locale lowercasing are never used.

All sorting in these rules uses Unicode code point order.

## 3. Traffic light → `RED` | `YELLOW` | `GREEN`

Evaluated on a check-in, first match wins:

1. `RED` if `discomfort >= 7`, or `flow_level` ∈ {`HEAVY`, `VERY_HEAVY`}, or `energy == 1`.
2. `YELLOW` if `discomfort >= 4`, or `energy <= 3`, or `bloating >= 2`, or `flow_level == MODERATE`.
3. `GREEN` otherwise (discomfort ≤ 3, energy ≥ 4, bloating ≤ 1, flow ≤ `LIGHT`).

The light is always shown with an icon and a word, never color alone. Vectors: `traffic_light.json`.

## 4. Grocery consolidation (WEL-3)

Input: menu days, each with meals, each with ingredients `{ name, quantity: number > 0, unit, category }`, and an optional previous grocery list. Days with `enabled == false` are excluded.

- An ingredient `name` must normalize to a non-empty key; otherwise the ingredient is invalid input (rejected at the contract boundary).
- `unit` ∈ `g`, `kg`, `ml`, `l`, `unit`, `tbsp`, `tsp`, `clove`, `bunch`, `pinch`.
- Mass and volume are converted to base units: `kg → g ×1000`, `l → ml ×1000`.
- `key = normalize(name)` (§2) + base unit. Same key ⇒ quantities add up. Same name with incompatible base units ⇒ separate lines.
- `category` ∈ `PRODUCE`, `FRUIT`, `FISH`, `MEAT`, `EGGS`, `DAIRY`, `DAIRY_ALT`, `LEGUMES`, `GRAINS`, `NUTS`, `SPICES`, `PANTRY`, `FROZEN`, `OTHER`.
- Output item: `{ item, display_name, quantity, unit, category, checked, sources }` where `item` is the normalized name (the key), `display_name` the trimmed original name of its first occurrence (days, meals and ingredients in input order), `quantity` the sum of converted quantities rounded half away from zero to 2 decimals after summing, `unit` the base unit, `category` from the first occurrence, `checked` carried over from a previous item with the same `item` + `unit` (default false), `sources` the unique meal names that use it, sorted by code point order.
- Previous items whose `item` + `unit` no longer appear are dropped.
- Output order: code point order by `category`, then `item`, then `unit`.

**WEL-3 parity invariant**: every menu mutation recomputes the list atomically. The multiset of `(normalize(name), base unit)` over enabled days equals the set of `(item, unit)` in the list, and each list quantity equals the sum of its converted ingredient quantities. Nothing else is in the list. The list is always computed on the device from the menu; an LLM-provided list is ignored.

Details every implementation shares:

- Sums: convert each ingredient first, add as plain doubles in input order, then round: `s = |x|·100; r = floor(s); if s − r ≥ 0.5 then r += 1; result = sign(x)·r/100` (so `1.005 → 1.0`, binary value). A rounded total may be `0`; list quantities are `≥ 0`.
- `checked` comes from the first previous line with the same `item` + `unit`.
- `parity_violations(days, list)` returns sorted unique codes `<CODE>:<item>:<unit>` with `CODE` ∈ `MISSING_ITEM`, `EXTRA_ITEM`, `WRONG_QUANTITY`, `DUPLICATE_ITEM`; a duplicated line reports `DUPLICATE_ITEM` and is still quantity-checked; quantities are compared exactly against the rounded sum.

Vectors: `grocery.json`.

## 5. Workout gate (WEL-2)

**WEL-2**: on a RED day, only gentle work: no heavy load, no abdominal hyperpressure, no high intensity, no impact.

- `modality_for(status)`: `RED → GENTLE`; `YELLOW`, `GREEN → STRENGTH`. `GENTLE` was `RESTORATIVE` in v1.
- Each exercise carries `load_tags` ⊆ {`HEAVY_LOAD`, `HIGH_INTRA_ABDOMINAL_PRESSURE`, `HIGH_INTENSITY`, `IMPACT`}.
- `workout_violations(plan, status)` returns sorted unique codes:
  - `STRENGTH_ON_RED` if status RED and modality STRENGTH.
  - `FORBIDDEN_LOAD_ON_RED:<exercise name>` for every exercise with any load tag when status RED, whatever the plan's modality.
  - Empty list ⇒ allowed. A GENTLE plan of unloaded exercises passes on RED.

**Catalog gate** (`catalog_gate.json`), the same on the edge and the device. The catalog is `shared/contracts/catalog/exercises.json`; every entry has a `modality` of `GENTLE` or `STRENGTH`, and every `GENTLE` entry has no load tags.

- `MODALITY_MISMATCH` if the plan's modality is not `modality_for(status)`.
- `UNKNOWN_EXERCISE:<id>` for an id outside the catalog; that exercise keeps its own tags and video ref and skips the other per-exercise checks.
- `CATALOG_MODALITY:<id>` when the entry's modality differs from the plan's; `SETS_ABOVE_CATALOG:<id>` when `sets > max_sets`; `DUPLICATE_EXERCISE:<id>` when an id repeats.
- Load tags and video refs are never trusted from the plan: they are overwritten from the catalog, then `workout_violations` runs on the result. A loaded catalog exercise with forged empty tags still fails on RED.

Vectors: `workout_gate.json`, `catalog_gate.json`.

## 6. Wire contracts

Zod (`edge/src/core/contracts/`) is the source of truth; `wellness_contracts.json` pins the accepted and rejected shapes on every side.

`WellnessState` (from the on-device `CycleEngine`, `cycle-engine-v1`):

| Field | Type | Notes |
|---|---|---|
| `current_phase` | `MENSTRUAL` \| `FOLLICULAR` \| `OVULATORY` \| `LUTEAL` | |
| `traffic_light_status` | `RED` \| `YELLOW` \| `GREEN` | §3, or projected when there is no check-in today |
| `cycle_day` | int ≥ 1 | |
| `estimate_confidence` | number 0–1 | Quality of the cycle estimate. Was `confidence_score` |
| `projected_low_energy_window` | `{ start_day ≥ 1, end_day ≥ start_day, intensity: LOW \| MEDIUM \| HIGH }` | Day offsets from today. Was `projected_risk_window` with `risk_intensity` |

`WorkoutPlan` (from the `entrenador_personal`, or built from the catalog on the device):

| Field | Type | Notes |
|---|---|---|
| `modality` | `GENTLE` \| `STRENGTH` | §5 |
| `exercises` | `{ exercise_id, name, biomechanical_target, sets?, reps_or_duration, video_ref, movement_notes, load_tags }[]` | `movement_notes` was `safety_notes` |
| `intensity_guidelines` | string[] | Was `contraindicated_movements` |

Unknown keys are rejected at every level, so the v1 names never pass.

## 7. Language rules (WEL-4)

No supplement, drug or dose is named or recommended, in any form. The `auditor` normalizes every user-visible string of a plan or workout (compatibility forms folded, invisible characters removed, micro signs read as `u`, then §2) and rejects the artifact (retry or fallback, WEL-5) with:

- `SUPPLEMENT_TERM:<json path>` when it names a supplement or a dosage form;
- `DRUG_TERM:<json path>` when it names a drug;
- `DOSE_LANGUAGE:<rule>:<json path>` when it reads as a dose.

The term lists live in `edge/src/agents/safety-patterns.ts` and are matched as whole words. Real food stays allowed: grams, kilograms and millilitres are food quantities, a spice alone is a spice, and an anti-inflammatory style of cooking is a style, never an effect on the body.

Since M5 the same pass applies WEL-6: no disease is named and no diagnostic language is used. It adds:

- `CONDITION_TERM:<json path>` when a string names a disease or a condition;
- `DIAGNOSTIC_TERM:<json path>` when it uses diagnostic or clinical words (pain, bleeding, symptoms, flares, risk, triage, prescriptions, therapeutic techniques).

Sprouts (`brotes de soja`) stay a food. The glossary of `openspec/changes/wellness-repositioning/spec-delta.md` is the source of the words, and a test proves the auditor rejects each of them.
