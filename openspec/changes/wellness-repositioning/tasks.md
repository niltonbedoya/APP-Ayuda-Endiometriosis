# Milestones: wellness repositioning (TDD)

Each milestone is one PR of about 400 changed lines or fewer; larger ones are chained. Every milestone follows strict RED → GREEN → REFACTOR:

1. Write the failing tests named below and observe RED.
2. Implement until they pass.
3. Run the full suites: `:shared:jvmTest`, `:androidApp:testDebugUnitTest`, lint, edge `typecheck` and Vitest. iOS runs on CI.

**Risk items** use the high-risk list of the project workflow: item 1 is deleting or migrating stored data, item 3 is a contract others consume, and item 5 is delivery, a dependency or a deploy. A milestone with a risk item puts that change in its own commit, and that commit gets a native review.

Specs: [`spec-delta.md`](spec-delta.md). Decision: [ADR-0009](../../../docs/architecture/adr-0009-wellness-positioning.md).

## M0: Positioning and specs (docs only)
- This change folder, ADR-0009, and the README, `CLAUDE.md`, roadmap and launch docs pointing to it.
- **Exit:** docs merged. No code changes yet.

## M1: Remove triage, add the wellness notice
- **RED first:**
  - **Shared:** no `triage` package exists. A check-in with discomfort 10 and heavy flow classifies as RED, and nothing else happens.
  - **Edge:**
    - `AgentResponse` rejects `EMERGENCY_REDIRECT`;
    - the orchestrator calls the planner with no safety step;
    - every response carries `wellness_notice: 'WELLNESS_V1'`.
  - **Android and iOS UI:**
    - the check-in has no symptom checklist and no onset question;
    - "Cuándo consultar" opens from the home screen and from settings, offline;
    - the page does not change with the user's records (snapshot at discomfort 0 and 10);
    - the wellness notice shows on the menu, movement and calendar screens.
  - **Migration:** the red-flag events table is dropped, and the check-ins survive (Room and GRDB tests from the previous schema).
- Remove `SafetyEvaluation`, `TriageInput`, `PainOnset`, `symptoms`, the emergency screens and `vectors/triage.json`.
- Invariants: SAF-1 and SAF-2 are removed, and WEL-1 is added, in `CLAUDE.md`.
- **Risk:** item 1 (deleting stored data) gets its own commit and a native review.

## M2: Remove the report scanner, add "Exportar mis registros"
- **RED first:**
  - **Export:** produces a PDF and a CSV of the user's records for a chosen range, with no interpretation, shared through the system sheet, with the temporary file deleted afterwards.
  - **Android:** the merged manifest has no `CAMERA` permission, and no ML Kit class is in the APK.
  - **Migration:** the scanned reports table is dropped.
- Remove the scan screens, `data/scan`, `VisionTextRecognizer`, the scan and report-title vectors, and ADR-0008's scope. Add golden vectors for the export columns.
- **Risk:** item 1 (dropped table) and item 5 (a dependency removed).

## M3: Remove supplements and the risk profile
- **RED first:**
  - **Edge:** `AgentRequest` rejects `SUPPLEMENT_INFO` and `risk_profile`.
  - **Auditor:** rejects any plan naming a supplement, a drug or a dose; the test list includes NAC, cúrcuma en cápsulas, magnesio and "mg".
  - **Onboarding and profile:** they ask nothing about pregnancy, breastfeeding or medication.
  - **Migration:** the risk profile and supplement favorites are dropped.
- Remove `SupplementFactSheet`, `KnowledgeContent`, `RiskProfile`, `catalog/knowledge/`, the guide's supplement sheets and articles, and SAF-5. Widen SAF-6 into WEL-4.
- **Risk:** items 1 and 3 (a contract and stored data).

## M4: Wellness contracts
- **RED first:**
  - **Contracts:**
    - golden vectors for `WellnessState`, `WorkoutPlan` and the renamed check-in, shared by Vitest, JUnit and XCTest;
    - `CheckIn` rejects `pain_score`;
    - `WorkoutPlan` rejects `contraindicated_movements`.
  - **Migration:** `pain_score` becomes `discomfort` and `bleeding_level` becomes `flow_level`, with every value kept.
  - **WEL-2:** a GENTLE plan on RED passes, and any load tag on RED fails.
- Rename the Zod contracts, regenerate the JSON Schemas, update the Kotlin and Swift mirrors and `CycleEngine`, and set the exercise catalog modality to GENTLE | STRENGTH. Replace `docs/safety/rules-v1.md` with `docs/wellness/rules-v2.md`.
- **Risk:** item 3 (contracts across the three sides) and item 1 (migrated fields).

## M5: Copy, prompts, auditor language, domain
- **RED first:**
  - **WEL-6 test:** scans `strings.xml`, `Localizable.xcstrings`, the edge prompts, the exercise catalog and the store listing drafts for the glossary terms, and fails on any match. It starts RED on today's copy.
  - **Auditor:** rejects LLM output with disease or diagnostic language.
- Rewrite the es-ES copy, the traffic-light labels (R2), the prompts and the auditor messages.
- Move the edge to a new subdomain. Keep the old one until every installed build points to the new one.
- **Decide:** the application ID, before any store upload.
- **Risk:** item 5 (a domain and a deploy).

## M6: Legal and store readiness
- A privacy policy and the terms with the wellness disclaimer, in es-ES, served from a public URL by the edge Worker.
- Consent v5 in onboarding, with explicit acceptance of the three, re-asked of current users.
- **RED first:** a user whose stored consent is v4 is routed to consent v5, and nothing is sent until they accept.
- A light DPIA with the AEPD's Gestiona EIPD tool, and the records of processing. These replace `docs/launch/dpia.md`.
- The Google Play data safety form and health apps declaration, and the App Store privacy labels.
- **Risk:** item 3 (the consent contract).

## M7: Final check
- A Judgment Day over the whole change, and a UI fit review (menus and dialogs fit their boxes at 320 dp and font scale 2.0).
- A new signed APK. Real-phone testing of check-in, calendar, export and menu.
