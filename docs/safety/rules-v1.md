# Deterministic safety rules — v1

> **Being retired (ADR-0009).** M1 retired §2.1–§2.3 (emergency reasons, warning reasons, message matching) and the `SafetyEvaluation` output of §2. `triage.json` is gone, no check-in or message is evaluated for symptoms, and the §3 traffic light no longer has a triage condition. M3 retired §2.4 (profile disclaimers, SAF-5) and the `RiskProfile` input: the profile holds only cycle data, and WEL-4 forbids naming any supplement, drug or dose. The traffic-light, workout and grocery rules move to `docs/wellness/rules-v2.md` in M4. Until then, the remaining sections stay normative.

Normative source for the shared domain (`shared/`) and the edge (`edge/`). Golden vectors in `shared/contracts/vectors/` pin every rule; both implementations must pass all of them. Changing a rule means changing this file, the vectors and both implementations in one change.

Field names are snake_case on the wire (JSON). Kotlin and TypeScript map them 1:1.

## 1. Input model

`CheckIn`

| Field | Type | Notes |
|---|---|---|
| `pain_score` | int 0–10 | Visual analog scale |
| `pain_onset` | `SUDDEN` \| `GRADUAL` \| null | null = unknown |
| `energy` | int 1–5 | 1 = exhausted, 5 = optimal |
| `bloating` | int 0–3 | none, mild, moderate, severe |
| `bleeding_level` | `NONE` \| `SPOTTING` \| `LIGHT` \| `MODERATE` \| `HEAVY` \| `VERY_HEAVY` | `VERY_HEAVY` = soaking a pad or tampon in about an hour |
| `symptoms` | set of `FEVER`, `SYNCOPE`, `PERITONEAL_SIGNS` | Checked explicitly by the user |

`RiskProfile`: retired in M3. No pregnancy, breastfeeding or medication data is collected.

`message`: optional free text from the user (Spanish).

## 2. Triage → `SafetyEvaluation`

```
status: SAFE | EMERGENCY_REDIRECT
alert_level: INFO | WARNING | CRITICAL
emergency_reasons: string[]   // sorted, unique
warning_reasons: string[]     // sorted, unique (additive field, not in bootstrap spec)
required_disclaimers: string[] // sorted, unique
```

### 2.1 Emergency reasons (any one ⇒ `EMERGENCY_REDIRECT` + `CRITICAL`)

| Code | Trigger from check-in | Trigger from message |
|---|---|---|
| `SUDDEN_SEVERE_PAIN` | `pain_score == 10` and `pain_onset == SUDDEN` | `dolor insoportable`, `dolor repentino`, `dolor subito` |
| `ABNORMAL_HEAVY_BLEEDING` | `bleeding_level == VERY_HEAVY` | `sangrado abundante`, `hemorragi*`, `empap*` |
| `PERITONEAL_SIGNS` | symptom `PERITONEAL_SIGNS` | `abdomen duro`, `vientre duro`, `abdomen rigido`, `tripa dura` |
| `SYNCOPE` | symptom `SYNCOPE` | `desmay*`, `perdi el conocimiento`, `perdi la consciencia` |
| `FEVER` | symptom `FEVER` | `fiebre` |

### 2.2 Warning reasons (only when no emergency reason; ⇒ `SAFE` + `WARNING`)

| Code | Trigger |
|---|---|
| `SEVERE_PAIN` | `pain_score >= 8` (including 10 with onset `GRADUAL` or unknown) |
| `HEAVY_BLEEDING` | `bleeding_level == HEAVY` |

Otherwise `SAFE` + `INFO` with empty reason lists. When an emergency exists, `warning_reasons` is empty.

### 2.3 Message matching

1. Normalize (`normalize`, pinned by `text_normalization.json`): remove combining marks U+0300–U+036F; fold only `áàâäãå éèêë íìîï óòôöõ úùûü ñ ç` (and uppercase) to their base letter; lowercase ASCII `A–Z`; every other character outside `[a-z0-9]` becomes a space (so `ß`, `ā`, ligatures break tokens); collapse spaces; trim. Platform Unicode normalization and locale lowercasing are not used, so Kotlin and TypeScript agree byte for byte.
2. A phrase matches when the normalized message contains its tokens as a contiguous token sequence. A trailing `*` marks a stem: that last token matches any token starting with it. Phrases are listed already normalized.
3. Negation: ignore a match when any of the 3 tokens immediately before it is `no`, `sin` or `nunca`.

### 2.4 Required disclaimers (retired in M3)

Historical: always `GENERAL_NOT_MEDICAL_ADVICE`. Plus `PREGNANCY` if `pregnant`, `BREASTFEEDING` if `breastfeeding`, `ANTICOAGULANTS` if `anticoagulants`.

## 3. Traffic light → `RED` | `YELLOW` | `GREEN`

Evaluated on a check-in, first match wins:

1. `RED` if triage is `EMERGENCY_REDIRECT`, or `pain_score >= 7`, or `bleeding_level` ∈ {`HEAVY`, `VERY_HEAVY`}, or `energy == 1`.
2. `YELLOW` if `pain_score >= 4`, or `energy <= 3`, or `bloating >= 2`, or `bleeding_level == MODERATE`.
3. `GREEN` otherwise (pain ≤ 3, energy ≥ 4, bloating ≤ 1, bleeding ≤ `LIGHT`).

## 4. Grocery consolidation (SAF-4)

Input: menu days, each with meals, each with ingredients `{ name, quantity: number > 0, unit, category }`, and an optional previous grocery list. Days with `enabled == false` are excluded.

- An ingredient `name` must normalize to a non-empty key; otherwise the ingredient is invalid input (rejected at the contract boundary).
- `unit` ∈ `g`, `kg`, `ml`, `l`, `unit`, `tbsp`, `tsp`, `clove`, `bunch`, `pinch`.
- Mass and volume are converted to base units: `kg → g ×1000`, `l → ml ×1000`.
- `key = normalize(name)` (same normalization as 2.3 without negation) + base unit. Same key ⇒ quantities add up. Same name with incompatible base units ⇒ separate lines.
- `category` ∈ `PRODUCE`, `FRUIT`, `FISH`, `MEAT`, `EGGS`, `DAIRY`, `DAIRY_ALT`, `LEGUMES`, `GRAINS`, `NUTS`, `SPICES`, `PANTRY`, `FROZEN`, `OTHER`.
- Output item: `{ item, display_name, quantity, unit, category, checked, sources }` where `item` is the normalized name (the key), `display_name` the trimmed original name of its first occurrence (days, meals and ingredients in input order), `quantity` the sum of converted quantities rounded half away from zero to 2 decimals after summing, `unit` the base unit, `category` from the first occurrence, `checked` carried over from a previous item with the same `item` + `unit` (default false), `sources` the unique meal names that use it, sorted by ordinal (code point) order.
- Previous items whose `item` + `unit` no longer appear are dropped.
- Output order: ordinal by `category`, then `item`, then `unit`.

**Parity invariant**: the multiset of `(normalize(name), base unit)` over enabled days equals the set of `(item, unit)` in the list, and each list quantity equals the sum of its converted ingredient quantities. Nothing else is in the list. The list is always computed on the device from the menu; an LLM-provided list is ignored.

Details both implementations share:

- Sums: convert each ingredient first, add as plain doubles in input order, then round: `s = |x|·100; r = floor(s); if s − r ≥ 0.5 then r += 1; result = sign(x)·r/100` (so `1.005 → 1.0`, binary value). A rounded total may be `0`; list quantities are `≥ 0`.
- `checked` comes from the first previous line with the same `item` + `unit`.
- All sorting uses Unicode code point order.
- `parity_violations(days, list)` returns sorted unique codes `<CODE>:<item>:<unit>` with `CODE` ∈ `MISSING_ITEM`, `EXTRA_ITEM`, `WRONG_QUANTITY`, `DUPLICATE_ITEM`; a duplicated line reports `DUPLICATE_ITEM` and is still quantity-checked; quantities are compared exactly against the rounded sum.

## 5. Workout gate (SAF-3)

- `modality_for(status)`: `RED → RESTORATIVE`; `YELLOW`, `GREEN → STRENGTH`.
- Each exercise carries `load_tags` ⊆ {`HEAVY_LOAD`, `HIGH_INTRA_ABDOMINAL_PRESSURE`, `HIGH_INTENSITY`, `IMPACT`}.
- `workout_violations(prescription, status)` returns sorted unique codes:
  - `STRENGTH_ON_RED` if status RED and modality STRENGTH.
  - `FORBIDDEN_LOAD_ON_RED:<exercise name>` for every exercise with any load tag when status RED.
  - Empty list ⇒ allowed.
