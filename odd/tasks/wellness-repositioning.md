# Wellness repositioning

Objective: reposition Marea as a non-medical wellness and cycle-tracking app, ready for Google Play and the App Store in the EU, with no clinical sign-offs.
Branches: `docs/wellness-repositioning` (M0), then one branch per milestone. Delivery: one PR per milestone, chained when over ~400 lines. Tests: Vitest, JUnit (`:shared:jvmTest`, `:androidApp:testDebugUnitTest`), XCTest on CI.

## Specs

The full verbatim source is [`openspec/changes/wellness-repositioning/directive.md`](../../openspec/changes/wellness-repositioning/directive.md). The quotes below come from it.

- **S1** Remove the disease framing: "Eliminar el término **"Endometriosis"** (y cualquier mención a "patologías asociadas" o diagnósticos) del nombre del proyecto, metadatos, textos de interfaz, prompts de sistema y esquemas internos." New focus: "Asistente adaptativo de bienestar cíclico, energía vital, nutrición antiinflamatoria y movilidad consciente."
- **S2** "Eliminar el agente `triaje` y el *Red Flag Circuit Breaker*". Replacement: "un **banner o aviso informativo estático** en la UI (y en los metadatos de respuesta del `auditor`) recordando que la app es una herramienta de estilo de vida y bienestar que no evalúa síntomas ni sustituye la consulta profesional."
- **S3** "Eliminar cualquier funcionalidad de escaneo, lectura o extracción de datos de informes médicos o analíticas clínicas."
- **S4** "Eliminar el catálogo de suplementación/fitoquímica (NAC, cúrcuma, bisglicinato de magnesio, etc.) y cualquier lógica que cruce compuestos con embarazo, lactancia o fármacos (ej. anticoagulantes)". Replacement: "recomendaciones nutricionales exclusivamente a través de **alimentos reales y recetas** dentro del agente `planificador`."
- **S5** Keep the core: check-in and traffic-light calendar, the weekly menu with an atomic grocery list (HITL), and bimodal training ("movilidad, estiramientos y relajación en días rojos; fuerza progresiva en días verdes/amarillos").
- **S6** Contracts: "`WellnessState` (fase del ciclo, estado del semáforo `RED | YELLOW | GREEN` y previsión de días de menor energía `projected_low_energy_window`…)", "Renombrar el contrato `WorkoutPrescription` a **`WorkoutPlan`** (eliminar `contraindicated_movements` … y usar `intensity_guidelines` o `movement_notes`)". The auditor validates "que ninguna respuesta generada por el LLM mencione enfermedades, recomiende suplementos/fármacos, realice diagnósticos o sugiera ejercicios de alta intensidad en días de semáforo rojo, asegurando además la paridad atómica entre menú y lista de la compra."
- **S7** Legal: "**Política de Privacidad (RGPD)**" and "**Términos de Uso y Descargo de Responsabilidad (*Wellness Disclaimer*)**", with "Aceptación explícita en el *onboarding*".
- **S8** Immediate task: "1. Actualiza el `README.md` y las especificaciones en `openspec/` y `docs/`. 2. Propón la nueva estructura de carpetas, agentes y contratos Zod refactorizados (sin `triaje`, `fitoterapista` ni `mcp-ocr-medical`). 3. Define el nuevo plan de hitos TDD adaptado a esta arquitectura limpia de bienestar."

Deviations, with evidence, are in [`proposal.md`](../../openspec/changes/wellness-repositioning/proposal.md):
- `estimate_confidence` is kept;
- discomfort stays on a 0–10 scale;
- the static "Cuándo consultar" page is added;
- there is no Engram on the edge;
- the GDPR work goes beyond two documents.

## Tasks

| ID | Specs | Route | Status | Commit |
|----|-------|-------|--------|--------|
| M0 | S8 | inline | done, docs only | this branch (`docs/wellness-repositioning`) |
| M1 | S2, S5 | inline | done | `63eb986` (contracts and apps), `a117f45` (migration, native review approved), docs commit on `feat/m1-remove-triage` |
| M2 | S3 | inline | pending | — |
| M3 | S4 | inline | pending | — |
| M4 | S6 | inline | pending | — |
| M5 | S1, S6 | inline | pending | — |
| M6 | S7 | inline | pending | — |
| M7 | all | judges + inline | pending | — |

The route is inline because no Writer trigger reason applies: the milestones are sequential, and M4 depends on M1 to M3.

## Log

- **L1 (2026-11-28, user, verbatim):** "Me he quedado pensando una cosa sobre el tema de que lo tenga que firmar o tenga que pasar por un médico y por un abogado, cuando estamos hablando de que esto es una aplicación simplemente de apoyo y que no va a diagnosticar nada. Entonces he estado hablando directamente con la IA sobre todo esto y te voy a poner aquí debajo todo lo que he hablado que en Markdown para que preparemos un plan para por fases para evitar tener que pasar por un médico y todo esto y organizar la aplicación para poderla usar de la mejor manera posible, eliminando lo que tengamos que eliminar y sustituyendo palabras por otras, etcétera." The directive followed in two messages (`directive.md`).
- **L2:** Checked against the code:
  - there is no `mcp-ocr-medical`; the matching feature is the on-device scanner (ADR-0008);
  - `BiologicalState` is built on the device by `CycleEngine`;
  - `confidence_score` drives the cold-start message `home_low_confidence`;
  - the edge has no Engram.
- **L3:** Decision: remove triage, and add the static "Cuándo consultar" page with 112 that never reads the records. The owner was told the tradeoff and did not object.
- **L4:** Next: M0 PR, then M1.
- **L5 (2026-11-29, M1 done on `feat/m1-remove-triage`):**
  - Commits:
    - `63eb986` changes the contracts, vectors, edge, shared module and both apps together. Splitting them would have left the apps unable to compile.
    - `a117f45` holds the migration alone. Native review (risk, reliability) approved it and it is acknowledged.
  - Verification: edge typecheck plus 697 Vitest tests; `:shared:jvmTest` 297; Android unit tests 308; lint clean; `assembleDebug` OK. iOS could not be compiled here; its XCTests run on CI.
  - Decisions:
    - The traffic-light classifier moves to `shared/checkin` with the same thresholds. In `traffic_light.json`, the case "emergency symptom forces red" becomes "pain 10 with heavy bleeding is red", and every case drops `pain_onset` and `symptoms`.
    - The SAF-5 profile disclaimers stay without triage (`OnDeviceSafety.profileDisclaimers`, edge `disclaimers.ts`) until M3. The triage text matching (`tokens`, `tokenize`, negation) is removed.
    - `AgentResponse` decodes with `ignoreUnknownKeys`, so a stale `safety` key from an old edge is ignored. A missing `wellness_notice` or an `EMERGENCY_REDIRECT` outcome is rejected.
    - `shared/wellness/WellnessContent` holds `EMERGENCY_NUMBER = "112"` and `DIAL_URI = "tel:112"`. Android opens it with `ACTION_DIAL`, iOS with `openURL`. Both only open the dialer and never call.
    - The consent sentence that promised a red-flag reminder is dropped. The consent version is unchanged; consent v5 rewrites it in M6.
    - Android removes the Nutrition and Movement event channels, which only carried the emergency route. iOS `SubmitCheckIn` no longer takes the profile repository.
    - The iOS catalog and key lists are regenerated from `strings.xml`: 10 keys added and 26 removed.
    - Deviation from `tasks.md`: there was no separate red-flag events table. The red-flag data lived in four `check_ins` columns, so the migration rebuilds `check_ins` without them (schema 4). Between the two commits, new rows wrote neutral values to those columns.
  - Left for later:
    - The urgent-care article in `knowledge/es-ES.json` is removed with the articles in M3.
    - Review advisory (non-blocking): the iOS 3→4 migration test checks migrated rows with raw SQL, not through `SQLiteCheckInRepository`.
  - Next: M2.
