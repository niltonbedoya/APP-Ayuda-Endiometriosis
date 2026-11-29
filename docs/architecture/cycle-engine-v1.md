# Cycle engine — v1

Normative source for the on-device predictive engine (`shared/`, package `com.ayudaendo.shared.cycle`). Golden vectors in `shared/contracts/vectors/cycle.json` (`rules_version` `"1"`) pin every rule; any other implementation (Swift, TypeScript) must pass all of them. Changing a rule means changing this file, the vectors and every implementation in one change.

The engine is deterministic statistics over the user's own history: no LLM, no ML library, no network. It is a self-tracking aid, not a medical device. It never diagnoses, and its output is a projection with an explicit `confidence_score` that never reaches 1.

## 1. Inputs

All dates are **epoch days**: whole days since 1970-01-01 in the user's local calendar (`LocalDate.toEpochDay()` on Android, the same count on iOS). The engine only needs day differences, so it takes plain integers and adds no date-time dependency; time zones and clocks stay in the apps.

`CycleInput`

| Field | Type | Notes |
|---|---|---|
| `today` | int | Epoch day the forecast is for |
| `profile.average_cycle_length` | int 21–45 | Onboarding default, used until the user has a complete plausible cycle |
| `profile.period_length` | int 2–10 | Days of menstruation; drives the `MENSTRUAL` phase |
| `period_starts` | int[] | Period starts the user marked explicitly (onboarding or calendar) |
| `checkins` | `{ day, checkin }[]` | Dated `CheckIn` (rules-v2 §1); at most one per day |

Entries dated after `today` are ignored. Duplicate check-in days are rejected at construction. The traffic light of every check-in is derived with the rules-v2 §3 classifier, so stored history can never disagree with the current rules.

## 2. Period starts

- A **bleeding day** is a check-in with `flow_level` `LIGHT`, `MODERATE`, `HEAVY` or `VERY_HEAVY`. `SPOTTING` and `NONE` are not bleeding: spotting never starts a period, and a period preceded by spotting starts on its first `LIGHT`-or-heavier day.
- A bleeding day `d` is a **detected start** when no bleeding day exists in `d − 5 … d − 1`. Days without a check-in count as not bleeding. Five dry days is the minimum plausible cycle (15) minus the longest period (10).
- **Resolved starts** = every explicit start, plus each detected start (in ascending order) that is at least `15` days away from every explicit start and every detected start already kept. Explicit starts always win: they are the user's own statement. Detection therefore never splits a plausible cycle with mid-cycle bleeding.

Known limitation: a bleeding first check-in is taken as a start even if the user began logging mid-period. Marking the real start explicitly fixes it.

## 3. Cycle length

- **Lengths** = differences between consecutive resolved starts.
- A length is **plausible** when `15 ≤ length ≤ 60`; implausible ones (a missed start, a mistaken mark) are ignored.
- **Complete cycles** `n` = the most recent plausible lengths, at most 6.
- **Estimated length** `L` = median of those lengths; with an even count, the mean of the two middle values rounded half up (`(a + b + 1) div 2`). With `n = 0`, `L = average_cycle_length`.

## 4. Cycle day and phase

- `cycle_start` = the latest resolved start `≤ today`. With none, the engine returns **no forecast** (the app asks for the last period start instead of guessing).
- `cycle_day = today − cycle_start + 1` (1-based).
- **Overdue** when `cycle_day > L`; `cycle_day` keeps counting and `overdue_days = cycle_day − L`.
- With `P = period_length` and ovulation day `O = L − 14`, the phase of cycle day `c` is the first match:
  1. `c ≤ P` → `MENSTRUAL`
  2. `O − 1 ≤ c ≤ O + 1` → `OVULATORY`
  3. `c < O − 1` → `FOLLICULAR`
  4. otherwise → `LUTEAL` (includes every overdue day)

## 5. Projection (offsets 0–14)

Offset `k` means `today + k`. Offset 0 is today; offsets 1–14 are the projection horizon.

**Predicted cycle day** `c(k)`: if not overdue, `((cycle_day + k − 1) mod L) + 1` (the next period is expected after day `L`); if overdue, `cycle_day + k` (the next start is unknown, so the count continues).

**Personal history.** Each check-in dated `D` with a resolved start `S ≤ D` (the latest one) has history cycle day `D − S + 1`; check-ins before the first start are unused. For a predicted cycle day `c`, the samples are the check-ins whose history cycle day is `c − 1`, `c` or `c + 1`:

- `m` = number of samples, `pain_sum` = sum of their `discomfort`, `red` = how many classify `RED`;
- `k_cycles` = number of distinct cycles (resolved starts) the samples come from.

**Prior** (per-mille) for cycle day `c`: `600` if `c ≤ P` (menstrual), else `500` if `c ≥ L − 2` (the last three days before the expected period, and every overdue day), else `200`.

**Risk score** (integer per-mille, 0–1000):

```
if m == 0:  score = prior
else:       w = min(k_cycles, 3)                       // personal weight in quarters: 1/4, 2/4, 3/4
            personal_x_m = 50 × pain_sum + 500 × red   // = 1000 × m × (½·mean_pain/10 + ½·red_share)
            score = floor((w × personal_x_m + (4 − w) × prior × m) / (4 × m))
```

Personal history halves pain and red share equally; the prior always keeps at least one quarter of the weight. Integer arithmetic makes every implementation agree exactly.

**Intensity**: `HIGH` if `score ≥ 550`, `MEDIUM` if `score ≥ 350`, else `LOW`. With no history the prior alone gives `HIGH` on menstrual days, `MEDIUM` on the last three luteal days and `LOW` elsewhere.

## 6. `WellnessState`

| Field | Rule |
|---|---|
| `current_phase` | Phase of `cycle_day` (§4) |
| `cycle_day` | §4 |
| `traffic_light_status` | Today's check-in classified by rules-v2 §3 when present; otherwise the projected status for offset 0: `HIGH → RED`, `MEDIUM → YELLOW`, `LOW → GREEN` |
| `projected_low_energy_window` | §7 (`intensity` is the window's level; was `projected_risk_window` with `risk_intensity`) |
| `estimate_confidence` | §8 (was `confidence_score`) |

A projected `RED` is deliberately conservative: it keeps movement GENTLE (WEL-2) until the user checks in.

## 7. Risk window

Over offsets 1–14, let `max` be the highest intensity.

- If `max` is `MEDIUM` or `HIGH`: the window is the **first** contiguous run of offsets whose intensity equals `max`.
- If every offset is `LOW`: the window is the first contiguous run of offsets whose score equals the highest score.

`start_day` and `end_day` are offsets (1–14, `end_day ≥ start_day`): the window covers `today + start_day … today + end_day`. A window is always returned; `risk_intensity` = `max`.

## 8. Confidence

```
base      = 0.2 + 0.1 × n                                  // n = complete cycles (0–6): 0.2 … 0.8
regular   = n ≥ 2 ? max(0.5, 1 − 2 × cv) : 1               // cv = population std-dev / mean of the n lengths
overdue   = max(0.5, 1 − 0.05 × overdue_days)              // 1 when not overdue
estimate_confidence = floor(base × regular × overdue × 100 + 0.5) / 100
```

Evaluated in IEEE-754 double in this order. Cold start (`n ≤ 1`) is at most `0.3`; the score never exceeds `0.8`. It grows with each complete cycle, falls with irregularity and with every overdue day.

| Situation | n | cv | overdue days | confidence |
|---|---|---|---|---|
| Onboarding start only | 0 | — | 0 | 0.2 |
| Three cycles of 28 | 3 | 0 | 0 | 0.5 |
| Cycles 24, 32, 28, 36 | 4 | 0.1491 | 0 | 0.42 |
| Three cycles of 28, today day 33 | 3 | 0 | 5 | 0.38 |

## 9. Outputs

- `WellnessState`: exactly the wire contract (`shared/contracts/schemas/WellnessState.schema.json`).
- `CycleForecast` (on-device only, for Home and Calendar): the state, whether the traffic light was observed or projected, `L`, `n`, `cycle_start`, overdue flag, resolved period starts, and a `DayProjection` (offset, epoch day, cycle day, phase, risk score, intensity) for today and each of the 14 offsets.
