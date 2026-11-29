# Spec delta: wellness repositioning

Changes to the invariants in `CLAUDE.md` §2 and to the product requirements. Each row is applied in the milestone shown. Until then, the current rule stays enforced and keeps its tests.

## Invariants

| ID | Change | New wording | Milestone |
|----|--------|-------------|-----------|
| SAF-1 | **Removed** | Triage, red flags and `EMERGENCY_REDIRECT` no longer exist | M1 |
| SAF-2 | **Removed** | No symptom evaluation, on or off the device | M1 |
| WEL-1 | **Added** (replaces SAF-1/2) | Every screen that shows a plan, a menu or a routine carries the wellness notice. The "Cuándo consultar" page is static, always reachable, works offline, and never reads the user's records. Every edge `AgentResponse` (completed or fallback) carries `wellness_notice: 'WELLNESS_V1'`; plain HTTP error bodies (`{error}`) are transport errors, not agent responses | M1 |
| SAF-3 | Kept, renamed **WEL-2** | On a RED day, no heavy load, no abdominal hyperpressure, no high intensity, no impact | M4 |
| SAF-4 | Kept, renamed **WEL-3** | Every menu mutation recomputes the grocery list atomically: every ingredient appears in it, and nothing else does | M4 |
| SAF-5 | **Removed** | No pregnancy, breastfeeding or medication data is collected, so there is nothing to cross-check | M3 |
| SAF-6 | Widened, renamed **WEL-4** | No supplement, drug or dose is named or recommended, in any form | M3 |
| SAF-7 | Kept, renamed **WEL-5** | Every LLM artifact passes the `auditor` (schema, wellness language, WEL-2, WEL-3, WEL-4). Rejected output is retried or replaced by a safe fallback, never shown raw | M5 |
| WEL-6 | **Added** | No user-facing text, prompt, schema, store listing or public domain names a disease or uses diagnostic language. The glossary below is enforced by a test over the string resources, the prompts and the catalogs | M5 |
| PRIV-1 | Kept, reworded | Wellness records live only on the device, encrypted at rest. Nothing about the user is stored centrally | M4 |
| PRIV-2 | Kept | API keys never ship in the apps. Every LLM call goes through the edge, which receives the minimum, de-identified payload | — |

## Product requirements

| # | Requirement | Milestone |
|---|-------------|-----------|
| R1 | The daily check-in records energy (1–5), physical discomfort (0–10), bloating (0–3) and menstrual flow. It has no symptom checklist and no onset question | M1, M4 |
| R2 | The traffic light describes the user's own day: GREEN "Buen día", YELLOW "Día moderado", RED "Día de descanso". It always shows an icon and a word | M5 |
| R3 | The forecast shows the user's own pattern of lower-energy days, 7–14 days ahead, and says it is an estimate while `estimate_confidence` is low | M4 |
| R4 | "Exportar mis registros" makes a PDF and a CSV of the user's own records, with no interpretation, shared only through the system share sheet | M2 |
| R5 | Nutrition advice is limited to real foods and recipes. Digestive tags (gluten, dairy/casein, histamine, legumes/lectins, FODMAP) are labels the user chooses, not diagnoses | M3 |
| R6 | Onboarding asks for explicit acceptance of the terms, the wellness disclaimer and the privacy policy (consent v5). All three are reachable from settings and from a public URL | M6 |

## Glossary (WEL-6)

The table applies to user-facing es-ES copy, the prompts and the identifiers. The words in the left column must not appear in user-facing text.

| Do not use | Use instead | Identifier |
|------------|-------------|------------|
| endometriosis, patología, enfermedad, condición asociada | (nothing: the app names no condition) | — |
| dolor, EVA, escala de dolor | molestia física | `discomfort` |
| sangrado | flujo menstrual | `flow_level` |
| síntoma | registro | `entry` |
| crisis, brote, día rojo de crisis | día de descanso | `RED` |
| asintomático | buen día | `GREEN` |
| predicción de brotes, picos de dolor, ventana de riesgo | días de menor energía | `projected_low_energy_window` |
| riesgo, `risk_intensity` | intensidad | `intensity` |
| triaje, urgencia, señal de alarma | (removed; only the static "Cuándo consultar" page) | — |
| prescripción, contraindicado | plan, nota de movimiento | `WorkoutPlan`, `movement_notes` |
| suelo pélvico terapéutico, descompresión lumbopélvica, miofascial | movilidad suave, respiración, estiramientos | `GENTLE` |
| antiinflamatorio (as a treatment claim) | antiinflamatoria as a style of cooking, never as an effect on the body | — |
| suplemento, fitoterapia, dosis, fármaco | (removed) | — |
| informe médico, ginecóloga | mis registros | — |

The test treats this list as data, so a word added here is enforced from the next build.
