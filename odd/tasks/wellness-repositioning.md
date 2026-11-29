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
| M2 | S3 | inline | done | `d2bdd8d` (shared export rules and vectors), `4c365cb` (export screens, scanner and ML Kit removed), `9c07c08` (migration alone), docs commit on `feat/m2-export` |
| M3 | S4 | inline | done | `e174e83` (contracts, auditor WEL-4, prompts), `cdb5c73` (guide, risk questions and SAF-5 disclaimers removed), `81d834f` (migration alone), docs commit on `feat/m3-remove-supplements` |
| M4 | S6 | inline | done | `df4fe53` (contracts on every side, WEL-2), `0bdcdb8` (migration alone), docs commit on `feat/m4-wellness-contracts` |
| M5 | S1, S6 | inline | done | `b444bc6` (WEL-6 glossary test, copy rewrite, iOS strings), `849d2db` (prompts and auditor WEL-6 rules), `f5c540f` (domain and application ID alone, risk item 5), docs commit on `feat/m5-copy-domain` |
| M6 | S7 | inline | done | `fda5594` (edge legal pages), `5c8a7c6` (consent v5, risk item 3), docs commit on `feat/m6-legal` |
| M7 | all | judges + inline | done | `a2150cd` (iOS privacy manifest), docs and comment commit on `feat/m7-final` |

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
- **L6 (2026-11-29, M2 done on `feat/m2-export`, based on `feat/m1-remove-triage`):**
  - Commits:
    - `d2bdd8d` adds `shared/export/ExportRules` and `export_columns.json` (16 field cases, 5 range cases), read by the Kotlin JVM tests and the XCTests.
    - `4c365cb` replaces the scanner and the gynecologist PDF with "Exportar mis registros" on Android and iOS, and removes ML Kit, CAMERA, the camera feature, `NSCameraUsageDescription`, `ScanRules`, `ReportTitle`, `ReportRules` and their vectors. Risk item 5.
    - `9c07c08` holds the stored-data change alone: Room schema 5 with `MIGRATION_4_5` and the iOS step 5, both `DROP TABLE IF EXISTS medical_report`. Risk item 1.
  - RED evidence:
    - `:shared:jvmTest` with stub rules: 306 tests, 9 failed (8 `ExportRulesTest`, `GoldenVectorTest.exportColumnsVectors`).
    - `AppDatabaseMigrationTest` before the migration: 5 tests, 4 failed (no `5.json`; the table was still there).
    - The Android export, file and scanner-removed tests were written before their code and failed to compile first.
  - Verification: `:shared:jvmTest` 286, Android unit tests 299, lint clean, `assembleDebug` OK; edge typecheck and 697 Vitest tests. iOS could not be compiled here; its XCTests run on CI.
  - Decisions:
    - The CSV ends every record with CRLF, the last one included. The formula guard runs before RFC 4180 quoting. The CSV uses the fixed English header and wire names; the PDF uses the screen labels.
    - The export screen shows no preview or count of the rows, so it holds no statistics. The old "Informes" hub is gone: Home and Settings open the export directly.
    - Android keeps the shared file until the next export, the next visit to the screen, app start or erase, because the receiving app may read it after the share sheet closes. iOS deletes it in the share-sheet completion handler as well.
    - The legacy `scans/` and `reports/` cache folders are deleted with the export folder.
    - `CivilDate` moves to `shared/export`; `list_separator` and every scan and report string are removed. The iOS catalog and key lists are regenerated from `strings.xml`: 30 keys added or changed, 76 removed.
    - The edge is untouched: it never read the scan or report vectors.
  - Left for later: the DPIA and launch checklists still describe the scanner and ML Kit; M6 rewrites them.
  - Next: M3.
- **L7 (2026-11-29, M3 done on `feat/m3-remove-supplements`, based on `feat/m2-export`):**
  - Commits:
    - `e174e83` (contract, risk item 3): `AgentRequestType` is `NUTRITION_PLAN | NUTRITION_REPLACE | WORKOUT_PLAN` and the request has no `profile` field, on the edge, in Kotlin and in Swift. The auditor widens SAF-6 into WEL-4 (`SUPPLEMENT_TERM`, `DRUG_TERM`, `DOSE_LANGUAGE`). The prompts ask for real foods only. The catalog gate loses its pregnancy check (`PREGNANCY_LOAD`).
    - `cdb5c73` (contract, risk item 3): removes `SupplementFactSheet`, `KnowledgeContent`, `RiskProfile`, `Disclaimer`, `OnDeviceSafety`, `catalog/knowledge/`, the guide on both apps, the onboarding and profile risk questions, and every SAF-5 disclaimer, including the general "not medical advice" lines on the menu and movement screens. The WEL-1 notice is untouched. The exercise library stays.
    - `81d834f` (stored data, risk item 1): Room schema 6 with `MIGRATION_5_6` and the iOS step 6 rebuild `profile` without `pregnant`, `breastfeeding` and `anticoagulants`, keeping the cycle data and every other table.
  - RED evidence:
    - Edge: `no_supplements.test.ts` and `agent_request.test.ts` before the change: 81 failed, 36 passed.
    - Kotlin `AgentRequestTest`: 1 failure, the request types still listed `SUPPLEMENT_INFO`.
    - Android `ProfileQuestionsTest` (onboarding and Ajustes > Editar perfil): 2 tests, 2 failures, the risk question was still on screen.
    - `AppDatabaseMigrationTest` before the migration: 6 tests, 2 failures (`expected:<6> but was:<5>`).
    - iOS `ProfileQuestionsTests` and the version 5 → 6 migration test are written but could not run here; they run on CI.
  - Verification: `:shared:jvmTest` 270 tests, Android unit tests 270, lint clean, `assembleDebug` OK; edge typecheck and 699 Vitest tests in 28 files. iOS could not be compiled here.
  - Decisions:
    - WEL-4 terms: `antiinflamatorio` alone and `cúrcuma` alone are allowed; only "antiinflamatorio no esteroideo" is a drug class. `dosis` and a number with mg, mcg, µg, UI or IU are rejected; g and ml are allowed.
    - A failed profile read no longer blocks "Personalizar": the movement request only leaves the phase out.
    - The privacy and consent copy now says only the check-in values and the cycle phases leave the phone. The consent version is unchanged; consent v5 comes in M6.
    - There never was a supplement favorites table, so the migration only rebuilds `profile`.
    - `docs/launch/clinical-review-checklist.md` is deleted, as its own note planned.
  - Left for later: the prompting preamble still names endometriosis (M5); the DPIA is redone in M6.
  - Next: M4.
- **L8 (2026-11-29, M4 done on `feat/m4-wellness-contracts`, based on `feat/m3-remove-supplements`):**
  - Commits:
    - `df4fe53` (contract, risk item 3): `BiologicalState` → `WellnessState` (`estimate_confidence`, `projected_low_energy_window` with `intensity`), `WorkoutPrescription` → `WorkoutPlan` (modality `GENTLE` | `STRENGTH`, `movement_notes`, `intensity_guidelines`), `CheckIn` with `discomfort` and `flow_level` (`FlowLevel`), on the edge, in Kotlin, in Swift and in the catalog. The schemas are regenerated; the artifact kind is `WORKOUT_PLAN`. No compatibility shim. New golden vectors `wellness_contracts.json` (rules_version "2"), read by Vitest, the Kotlin JVM tests and XCTest through the strict `SwiftInterop.canonicalContractJson`.
    - `0bdcdb8` (stored data, risk item 1): Room schema 7 with `MIGRATION_6_7` and the iOS step 7 rebuild `check_ins` with `discomfort` and `flow_level`, copying every row and value.
    - Docs commit: `docs/wellness/rules-v2.md` replaces `docs/safety/rules-v1.md`; CLAUDE.md §2 SAF-3/SAF-4/SAF-7 become WEL-2/WEL-3/WEL-5.
  - RED evidence:
    - Edge: `wellness_contracts.test.ts` and `workout_safety.test.ts` before the change: 29 failures, for example "expected 'RESTORATIVE' to be 'GENTLE'" and "expected [ 'pain_score:invalid_type' ] to deeply equal [ 'discomfort:invalid_type', … ]".
    - Kotlin `GoldenVectorTest` and `WorkoutSafetyTest` did not compile: "Unresolved reference 'GENTLE'", "'WorkoutPlan'", "'canonicalContractJson'".
    - `AppDatabaseMigrationTest` before the migration: `version6To7…` and the current-schema test failed (version 6, expected 7).
    - The iOS vector and version 6 → 7 tests are written but could not run here; they run on CI.
  - Verification: `:shared:jvmTest` 272 tests, Android unit tests 271, lint clean, `assembleDebug` OK; edge typecheck and 740 Vitest tests in 29 files. iOS could not be compiled here.
  - Decisions:
    - The wellness rules vectors move to rules_version "2" (`SharedInfo.WELLNESS_RULES_VERSION`); `cycle.json` and `export_columns.json` keep "1". `CONTRACTS_VERSION` stays "0.1.0".
    - `prescription` becomes `plan` everywhere, vector keys included. `RiskIntensity` → `Intensity`, `RiskWindow` → `LowEnergyWindow`.
    - Internal names that hold no removed concept stay for M5 copy work: `RiskModel`, `riskScore`, `riskStart`/`riskEnd`, `setPain`/`setBleeding` and the `home_risk_window_*`, `checkin_pain_*`, `bleeding_*` and `detail_*` string keys. The restorative string keys become `movement_modality_gentle` and `movement_gentle_guidance`; every user-facing value is unchanged.
    - No other table or stored JSON holds the renamed fields, and no `RESTORATIVE` value is stored, so the migration only rebuilds `check_ins`.
  - Left for later: the user-facing copy still says "dolor", "sangrado" and "Días con más riesgo" (M5).
  - Next: M5.
- **L9 (2026-11-29, M5 done on `feat/m5-copy-domain`, based on `feat/m4-wellness-contracts`):**
  - Commits:
    - `b444bc6`: the WEL-6 test `edge/tests/invariants/wellness_language.test.ts` reads the glossary table of `spec-delta.md` (`edge/tests/fixtures/glossary.ts`) and scans `strings.xml`, `Localizable.xcstrings`, the exercise catalog and `docs/store/*.md`. Every caught string is rewritten on both platforms ("molestia física", "flujo menstrual", "días de menor energía", R2 labels "Buen día", "Día moderado", "Día de descanso"); the consent screen lists no symptoms or emergencies. Keys renamed on both platforms: `checkin_pain_*` → `checkin_discomfort_*`, `checkin_bleeding_question` → `checkin_flow_question`, `bleeding_*` → `flow_*`, `home_risk_window_*` → `home_low_energy_*`, `detail_pain`/`detail_bleeding` → `detail_discomfort`/`detail_flow`, `consent_section_emergency_*` → `consent_section_help_*`. iOS strings regenerated with `l10ngen.js` and `l10nmerge.js` (the six hand-tuned unit plurals kept). New `docs/store/listing-es.md`. The edge workflow also runs on the strings, the listing and `spec-delta.md`.
    - `849d2db`: the system preamble names no condition; the trainer prompt and four catalog targets drop "pelvic floor down-training", "lumbopelvic decompression" and "myofascial". `CONDITION_TERMS` and `DIAGNOSTIC_TERMS` in `safety-patterns.ts`; the auditor reports `CONDITION_TERM:<path>` and `DIAGNOSTIC_TERM:<path>` and holds the replace echo to them. The WEL-6 test also scans the prompts and the edge notice messages.
    - `f5c540f` (risk item 5): `marea.services-nba.com` as a second custom-domain route, the old one kept; release URL defaults `https://marea.services-nba.com` on Android and iOS; application and bundle ID `com.servicesnba.marea`; iOS Keychain service `com.servicesnba.marea.database`.
    - Docs commit: ADR-0010, CLAUDE.md §1, §2 (WEL-6), §4, §7, §8, README, edge README, contracts README, rules-v2 §7, design audience, launch notes, ADR-0009 status and proposal decisions.
  - RED evidence:
    - WEL-6 on today's copy: `npx vitest run tests/invariants/wellness_language.test.ts`: 3 failures, "expected [ 'status_red: crisis', …(22) ] to deeply equal []" (Android), the same 22 on iOS, and `ENOENT … docs/store` (no listing yet). With the prompts input: "expected [ 'SYSTEM_PREAMBLE: endometriosis' ] to deeply equal []".
    - Auditor: `condition_language.test.ts`: 41 failures; the glossary coverage case "expected [ 'endometriosis', 'patología', …(25) ] to deeply equal []" (27 glossary terms approved).
    - Application ID: `PlatformConfigTest.theApplicationIdIsTheStoreIdAndKeysTheFileProvider`: "expected:<com.[servicesnba.marea]> but was:<com.[ayudaendo.app]>". Routes: `wrangler_routes.test.ts` failed on the single old route. The iOS `AppIdentityTests` are written but run only on CI.
  - Verification: `:shared:jvmTest` 272 tests, Android unit tests 272, lint "No issues found", `assembleDebug` OK; edge typecheck and 845 Vitest tests in 32 files. `generateReleaseBuildConfig` shows `APPLICATION_ID = "com.servicesnba.marea"`. iOS could not be compiled here.
  - Decisions:
    - The glossary is read straight from `spec-delta.md`, not mirrored. Terms with a parenthetical qualifier ("antiinflamatorio (as a treatment claim)") are context-dependent and skipped by the lexical scan.
    - Inflections: a word ending in `s` is invariant, `a`/`o` take either gender and the plural, `e` takes `s`, other consonants take `es`; words under four letters (`EVA`, `de`) match as written.
    - The only allowlisted key is `help_emergency`, and the test checks its exact text on both platforms.
    - One Vitest test covers every input, so `.github/workflows/edge.yml` now also triggers on `strings.xml`, `Localizable.xcstrings`, `docs/store/**` and `spec-delta.md`.
    - The auditor adds English disease and diagnostic words (`disease`, `symptoms`, `diagnosis`, `flare`, `triage`) and `diagnóstico`, beyond the glossary. Sprouts stay allowed (`brotes de soja`, `ensalada de brotes`, `brotes tiernos`).
    - The catalog stays at `catalog_version` "1": only English `target`/`summary` text changed, mirrored in `ExerciseCatalog.DEFAULT`.
    - Kept: the Kotlin namespace and packages, the Swift module, the Worker name `ayudaendo-edge` (not public; renaming it would create a new Worker), test tag `home_risk_window` and identifiers such as `riskStart`.
    - The consent version is unchanged; M6 bumps it with the legal texts.
  - Left for later: remove the `endometriosis.services-nba.com` route once no installed build uses it; deploy the new route (manual `wrangler deploy`); the user's `~/.gradle/gradle.properties` sets `marea.edgeBaseUrlRelease` to the old host and overrides the new default.
  - Next: M6.
- **L10 (2026-11-29, M6 done on `feat/m6-legal`, based on `feat/m5-copy-domain`):**
  - Commits:
    - `fda5594`: `edge/src/legal/` holds the privacy policy and the terms (with the wellness disclaimer at `#aviso-de-bienestar`) as one es-ES source, version v5, effective 2026-11-29. `GET /legal`, `/legal/privacidad` and `/legal/terminos` serve static HTML with `text/html; charset=utf-8`, a CSP of `default-src 'none'` plus one hashed style, no scripts, cookies or external assets, and the other security headers. A browser GET works whatever its Origin; preflights and the API keep the 403 Origin rule. A missing or blank `LEGAL_CONTROLLER_NAME` or `LEGAL_CONTACT_EMAIL` gives 503 `not configured`; a non-GET gives 405. WEL-6 scans the legal texts.
    - `5c8a7c6` (risk item 3, the consent contract): `ConsentRules.CURRENT_VERSION` = 5, `ConsentDocument` (wellness disclaimer, terms, privacy policy), `canAccept` and `documentUrl` built from the same edge base URL config as the gateway. Android and iOS show three checkboxes with summaries and links; accept is disabled until all three are checked. Both `HttpAgentGateway`s re-read the consent before every exchange, the install included; a failed read counts as none. Only the version integer is stored, so there is no migration.
    - Docs commit: the light DPIA (Gestiona EIPD sections), the art. 30 records, the three store forms, the launch README and checklist, README, CLAUDE.md §1 and §2.
  - RED evidence:
    - Edge: `npx vitest run tests/http/legal.test.ts`: 15 of 18 failed before the gateway wiring, for example "expected 403 to be 200".
    - Shared: 4 of 7 `ConsentRulesTest` cases failed, for example "expected:<5> but was:<4>" and "expected:<https://marea.services-nba.com/legal/privacidad> but was:<null>".
    - Android, with the guards stubbed: `HttpAgentGatewayTest.withAVersion4ConsentNothingIsSentUntilVersion5IsAccepted` "expected:<Failure(reason=UNAVAILABLE)> but was:<Success(...)>"; `ConsentViewModelTest.acceptingIsIgnoredUntilAllThreeDocumentsAreChecked` "expected:<0> but was:<1>".
  - Verification: `:shared:jvmTest` 275 tests, Android unit tests 278, lint and `assembleDebug` OK; edge typecheck and 864 Vitest tests in 33 files. iOS could not be compiled here.
  - Decisions:
    - The legal pages ignore the Origin header and serve GET only; `cache-control: no-store` is kept.
    - The privacy checkbox keeps the explicit health-data consent wording (art. 9.2.a) after "He leído la política de privacidad y ".
    - The legal vars are documented as Worker secrets, because the controller's name may be personal data; `wrangler.jsonc` holds no value.
    - The checkbox state lives in the ViewModel and the model, so a v5 accept cannot happen without all three.
  - Left for later: set the two Worker secrets and deploy (manual); the DPIA action plan (counsel review, a paid LLM tier, Cloudflare DPA and log retention); the iOS privacy manifest.
  - Next: M7.
- **L11 (2026-11-29, M7 done on `feat/m7-final`, based on main after the M6 merge):**
  - Judgment Day over the whole change (`e6461ff..54374b6`, 128 changed source files), two blind judges, two sweeps. The second sweep read every file the first one sampled past (edge planner, trainer, orchestrator, menu consensus, prompting; shared cycle and grocery; the iOS models and screens; the Android screens).
    - Verdict: APPROVED. No CRITICAL finding, and no WARNING that both judges confirmed.
    - Suspects (one judge each, both pre-existing, not auto-fixed):
      - A replace may come back unchanged when the stored plan has text that the edge hygiene normalizes (NFKC, double spaces): the edge sanitizes `current_plan`, while the device compares the candidate with its unsanitized copy.
      - The calendar fixes "today" when it is built, so an app left open past midnight at a month end cannot page to the new month until the screen is rebuilt.
    - Confirmed, minor: internal names from before the repositioning (`setPain`, `setBleeding`, `painSum`, `RiskModel`, `riskStart`). They are not user-visible, so they stay; the stale `HomeScreen` comment is fixed.
  - UI fit: `UiFitTest` (320 x 568 dp, font scale 2.0) already covers onboarding with consent v5, help, export, nutrition and movement, and `DialogFitTest` covers the dialogs; both pass on CI.
  - The iOS privacy manifest `PrivacyInfo.xcprivacy` matches the App Store privacy labels; `PrivacyManifestTests` pins it.
  - Release config: the local `marea.edgeBaseUrlRelease` now points to `https://marea.services-nba.com`. A new signed release APK was built and checked with apksigner.
  - Left for the owner, by design:
    - set the Worker secrets `LEGAL_CONTROLLER_NAME` and `LEGAL_CONTACT_EMAIL`, then `wrangler deploy`;
    - the real-phone test of check-in, calendar, export and menu: the new application ID installs as a separate app, so export the records from the old build first;
    - the DPIA action plan.
  - Next: none; the repositioning milestones are complete.
