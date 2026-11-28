# Feature: endo-app-mvp — phases 0–10 end to end

Objective: build the native Android/iOS endometriosis assistant following `docs/roadmap.md`, one PR per phase.
Branches: `phase-N-<slug>` → PR to `main`, merged after green CI. Delivery strategy: one PR per phase (owner request). Runners: Gradle (JUnit/kotlin.test), Vitest (edge), XCTest (iOS on macOS CI).

## Specs

- S1. Provider policy: "quita a ollama de la ecuacion, y deja gemini para la api key, pero deja tambien la puerta abierta para usa otras api key como de cloude, openai y openrouter."
- S2. Order: "comienza con la fase 0 y cuando termines la fase y no veas que no haya errores pasa a la siguiente fase"
- S3. Delivery: "has un PR, por cada fase terminada y cuando lo veas factible crea la rama main en el repositorio con sus respectivos CI."
- S4. Autonomy: "no pares hasta terminar todo el proceso, confio en tus criterios para tomar decisiones considerando siempre la mas recomendada, confio tambien en los criterios de GENTLE AI a la hora de hacer revsiones y correcciones"
- S5. Review: "aplca en la fase 5 un judgemtent day, para ver como va todo"
- S6. Quality: "quiero tener la menor deuda tecnica posible, pero no quiero que te pares ante cualquier situacion que hubiera"
- S7. UI fit: "revisa bien al final los menus que esten siempre dentro de los cuadros que no esten sobredimensionados etc."
- S8. Secrets: "te dejo un fichero .env en la raiz del proyecto con la api key de gemini." — `.env` is git-ignored and never printed or committed.

## Tasks

| ID | Specs | Phase | Route | Status | Commit/PR |
|----|-------|-------|-------|--------|-----------|
| T0 | S1 S2 S3 S8 | 0 Foundations: Gradle/KMP, edge skeleton, provider ADR, CI, agent.cmd | inline | done | PR #1 merged (fb4bf7e..main) |
| T1 | S2 S6 | 1 Contracts + safety core (TDD) | delegated (parallel: shared Kotlin / edge TS, Writer trigger (a)) | done | PR #2 merged (32d1a08, 119e6ce, b703c32, 6916c2a) |
| T2 | S2 S6 S7 | 2 Android MVP offline | delegated (parallel worktree, trigger (a)) | done (PR #3) | 8cdd655..aba338b |
| T3 | S2 S6 | 3 Predictive engine | delegated (parallel worktree, trigger (a)) | done (PR pending #3) | 95bb567, cec81c7, ecacb01, c999481 |
| T4 | S1 S2 S6 | 4 Edge gateway + agents + multi-provider | delegated (parallel worktree, trigger (a)) | done (PR #4) | 3020e26..3c2fd07 |
| T5 | S2 S5 S6 P5-S1..S7 | 5 Nutrition HITL + judgment day (T5a edge contract+planner, T5b shared Kotlin mirror, T5c Android nutrition, T5d judgment day) | T5a+T5b delegated in parallel (trigger (a), disjoint edge/ vs shared/src), T5c delegated after (context backstop), T5d judgment-day skill; follow-ups delegated in parallel (edge vs android) | done | phase-5-nutrition 85a6f3f..b336916 |
| T6 | S2 S6 P6-S1..S6 | 6 Movement (T6a shared catalog + gate, T6b edge trainer, T6c Android Movimiento) | T6a+T6b delegated in parallel (trigger (a), disjoint shared/src vs edge/), T6c delegated after T6a (context backstop) | done (PR #8, merge 3c20081) | d5024b1 fd271fb 305c60e bca5b3a 62d6f3e 4169b39 a05d652 1d53975 + docs |
| T7 | S2 S6 P7-S1..S5 | 7 Supplements + knowledge (T7a curated content + checks, T7b Android Guía) | T7a then T7b delegated (context backstop; T7b needs T7a content) | done (PR #9, merge 0be4e90) | phase-7-knowledge: 74a1740 abdb158 75b0ed2 b5bb2d7 70b8194 df62618 d71b184 |
| T8 | S2 S6 S7 P8-S1..S7 | 8 iOS app (T8a shared rules to commonMain + Android rewire, T8b iOS data/edge/vectors, T8c iOS SwiftUI screens) | T8a+T8b delegated in parallel (trigger (a), disjoint shared/src+android vs ios/), T8c delegated after T8a (context backstop) | done | PR #10; cbb0e49 ff44f3b dd8ccba 3480911 7347061 d8b8902 35c56a5 b402e4c 0b8f8a3 f2b8fea 0454f39 397ddc3 9555650 0f6a413 |
| T9 | S2 S6 S7 P9-S1..S6 | 9 OCR + reports (T9a shared ScanRules/ReportRules + vectors, T9b Android, T9c iOS) | T9a inline; T9b+T9c delegated in parallel (trigger (a), disjoint android/ vs ios/) | done | PR #11; 153c61c (T9a), 891eef8 (T9b), e0dd707 (T9c), fixes aa9c1a7 c849c14 48356f8 c32c29f |
| T10 | S2 S6 S7 P10-S1..S6 | 10 Hardening + UI fit audit (T10a shared title rule, T10b Android, T10c iOS, T10d edge, T10e launch docs) | T10a inline; T10b+T10c+T10d delegated in parallel (trigger (a), disjoint android/ ios/ edge/); T10e inline | done | PR #12; 145e5b9 (T10a), 1bd47d7 ab0c163 (T10b), a48268c (T10c), e9db358 f66f44e (T10d), 585cebe (T10e) |

## Log

- L1 (2026-11-28, owner, verbatim): "antes de empezar quita a ollama de la ecuacion, y deja gemini para la api key, pero deja tambien la puerta abierta para usa otras api key como de cloude, openai y openrouter. comienza con la fase 0 y cuando termines la fase y no veas que no haya errores pasa a la siguiente fase, has un PR, por cada fase terminada y cuando lo veas factible crea la rama main en el repositorio con sus respectivos CI. asi que no pares hasta terminar todo el proceso, confio en tus criterios para tomar decisiones considerando siempre la mas recomendada, confio tambien en los criterios de GENTLE AI a la hora de hacer revsiones y correcciones, aplca en la fase 5 un judgemtent day, para ver como va todo, quiero tener la menor deuda tecnica posible, pero no quiero que te pares ante cualquier situacion que hubiera, revisa bien al final los menus que esten siempre dentro de los cuadros que no esten sobredimensionados etc. te dejo un fichero .env en la raiz del proyecto con la api key de gemini. asi que comienza"
- L2 (2026-11-28): Toolchain found: JDK 21, Android SDK platform 37 + build-tools 36, Node 24, Docker, Gradle 9.2 dist cached. Latest stable: AGP 9.5.3, Kotlin 2.4.21, Gradle 9.9.3, Compose BOM 2026.11.01, Room 2.8.5, SQLCipher 4.20.0.
- L3 decisions: shared domain = Kotlin Multiplatform (`jvm` consumed by Android, `iosArm64`/`iosSimulatorArm64` built on macOS CI) — one implementation of safety rules, less debt. iOS project generated with XcodeGen (no hand-edited pbxproj). LLM providers behind one port: Gemini default; Anthropic, OpenAI, OpenRouter adapters selectable by config. Ollama removed. Phase PRs are merged by the agent after green CI (owner delegated autonomy, S4).
- L4 (2026-11-28): Phase 0 done. Local: agent.cmd test green, lint+assemble green. CI: Android (after dropping broken android-actions/setup-android@v3; runner SDK suffices), Edge and iOS (macos-latest, XcodeGen + KMP embedAndSign) green. PR #1 merged with a merge commit. RDD: assess=high (CI/scripts, item 5); review START refused with lens_context_budget_exceeded (diff 4.8k lines incl. package-lock and wrapper jar) — terminal per contract; future phases use smaller work-unit commits so candidates fit. Branch protection unavailable (GitHub Free private repo, HTTP 403).
- L5 (2026-11-28): Phase 1 rules authored by parent in docs/safety/rules-v1.md + golden vectors (triage 22, traffic_light 12, grocery 4, workout_gate 3+5). Safety-first choice: message stem hemorragi* (plural matches) accepting nasal-bleed false positives. Grocery items carry display_name (first occurrence) besides normalized key.
- L6 (2026-11-28): Phase 1 done: Kotlin 95 tests, edge 225 tests, CI Android/Edge/iOS green; PR #2 merged. Kotlin vs TS divergences found and aligned (normalization fold table, binary-double rounding, parity codes, code-point order) and pinned by text_normalization.json; empty-key ingredient names rejected on both sides. RDD assess: all 4 units medium/under_budget, no review due.
- L7 (2026-11-28): Phases 2 (android/), 3 (shared cycle engine) and 4 (edge gateway/providers) launched in parallel isolated worktrees from 6916c2a; disjoint surfaces; PRs will land in order 2→3→4.
- L8 (2026-11-28): Phase 3 cycle engine ready on `phase-3-cycle-engine` (7dcede9, 41bbd72; 146 Kotlin tests); RDD review approved and acknowledged. Android wiring of `CycleEngine.forecast` lands after Phase 2.
- L9 (2026-11-28): Phase 4 ready on `phase-4-edge-gateway` (3020e26, 9137622, 008c340, a88f4b8, 3c2fd07; 483 edge tests, typecheck clean, wrangler dry-run binds RATE_LIMITER 30/60 and IP_RATE_LIMITER 300/60). Whole-candidate review exceeded the native budget, so the high-risk gateway slice (a88f4b8) was reviewed alone: approved, 5 advisories. Independent verifier: 2 blockers fixed in one batch (3c2fd07): SAF-6 dose patterns missed "cada ocho horas", "three times a day", "400 micrograms" and full-width/zero-width spellings; the Anthropic adapter forced `tool_choice` and sent `temperature`, which Claude Sonnet/Haiku 5.5 reject with 400 (now `output_config.format` json_schema, API version 2026-10-21). Same batch: per-IP limit on /v1/agent, 30 s gateway deadline to the fallback, canonical token encoding, variation selectors stripped. Correction commit reviewed (risk, reliability): approved. Phase 5 follow-ups: deadline test through the real FallbackProvider + fetch abort path; size specialist `maxOutputTokens` for thinking on Anthropic 5.5 models; keep artifact schemas free of records/maps (Anthropic closes every object).
- L10 (2026-11-28): Phase 2 is in PR #3 (reviews approved per slice: storage, screens, domain with one SAF-1 correction, hardening batch 4ede60d; follow-up aba338b). Phase 3 was rebased on Phase 2. Home now uses `CycleEngine.forecast` through `ObserveCycleForecastUseCase` (ecacb01, reviewed and approved; follow-up c999481). Phase 4 is in PR #4. Whole-branch candidates exceed the native lens budget; review goes per slice.
- L11 (2026-11-28): Phase 5 plan. The specs quote `docs/roadmap.md` Phase 5 verbatim; the owner's only Phase 5 words are S5.
  - P5-S1: "7-day menu per projected phase, digestive-tolerance tags, seasonality notes."
  - P5-S2: "Grocery list always **derived on-device** from the menu (SAF-4)."
  - P5-S3: "Chat replacements and batch cooking via the menu-consensus pattern."
  - P5-S4: "**Exit**: any mutation keeps parity; replacement flow under 3 taps + one message."
  - P5-S5 (HITL, from the phase title): a generated plan is a proposal the user accepts before it becomes the active plan.
  - P5-S6 (Phase 4 follow-ups): a deadline test through the real FallbackProvider and the fetch-abort path; size specialist `maxOutputTokens` for thinking on Anthropic 5.5 models.
  - P5-S7 = S5: judgment day at the end of the phase.
  - Contract decision (breaking: edge Zod, JSON Schema and Kotlin mirror change in one PR):
    - New request type `NUTRITION_REPLACE` with required `current_plan`, `replace_target {day_index, meal_index}` and `message`.
    - `NUTRITION_PLAN` gains optional `projected_phases` (1–7 phases, day 1 first) and `batch_cooking`.
    - Menu consensus: on replace, the auditor rejects any change outside the target meal, and the fallback returns the current plan unchanged.
- L12 (2026-11-28): T5a/T5b done and reviewed per commit (e92bc79, 2d21479, e7de1a1, 1c57d7e, 46ffdf6, 928910e, a8c9739; each RDD-granted and acknowledged). Review fixes:
  - Body cap of 128 KiB applies only to `NUTRITION_REPLACE`; plan content bounds are enforced in Zod and mirrored in Kotlin.
  - Attempts are deadline-aware (`PLANNER_MIN_ATTEMPT_MS` 20 s). The planner per-call timeout is 100 s, so a slow but successful answer (60–100 s) finishes; a hung call falls back with no retry.
  - `MAX_GROCERY_ITEMS` = 7 × 6 × 25 = 1050, so a recomputed list from any valid plan fits.
  - The replace fallback echo passes the dose audit (SAF-6).
- L13 (2026-11-28): T5c Android done (delegated, context backstop):
  - Room v1→v2 AutoMigration: `nutrition_plan`, `install_token`.
  - `HttpAgentGateway` over `UrlConnectionTransport`.
  - Nutrition HITL screen with accept/discard and meal replacement.
  - Consent version 2: the copy says what leaves the phone, and a test checks the note is never in a request body.
  - Verification: `:shared:jvmTest :androidApp:testDebugUnitTest :androidApp:lintDebug :androidApp:assembleDebug` exit 0 (182 Android tests).
  - Open legal question for the owner: naming the AI provider, and whether sending health data needs its own GDPR art. 9 consent.
- L14 (2026-11-28): T5d judgment day on 85a6f3f..b2d6414: two blind judges, no CRITICAL → JUDGMENT: APPROVED, no fix round.
  - Warnings both judges raised, fixed anyway (low technical debt, S5):
    - auditor PLAN_STRUCTURE (day count, day_index 1..n, meals per day);
    - seasonality_notes copied from current_plan on replace;
    - consent v3 names the external AI service, and the explicit consent covers sending;
    - one lock for accept/toggle, ticks carried over only on replacement.
  - Judge A alone: the planner now receives the three risk flags (SAF-5 food rules), and the nutrition screen shows the pregnancy/breastfeeding/anticoagulant disclaimers.
  - Commits: e504d47, 0229808, feb6120, b336916 (reviewed: e504d47, 0229808+feb6120; b336916 assessed medium/under_budget).
  - Left as info: 128 KiB replace cap below the contract maximum; SAF-6 AMOUNT_WITH_UNIT may flag "150 g" in meal names; neutral GREEN check-in when none today; planner rate limit.
  - Whole-branch RDD candidates hit lens_context_budget_exceeded (terminal); every commit was reviewed alone.
  - Open for the owner: the legal review of the consent copy (GDPR art. 9 / art. 13).
- L15 (2026-11-28): Phase 6 plan. Roadmap, verbatim: "Curated exercise library with video refs, posture cues and set timer." / "Modality chosen deterministically from status (SAF-3); LLM only personalizes within the allowed set." / "**Exit**: RED never yields strength or hyperpressure exercises."
  - P6-S1 catalog: `shared/contracts/catalog/exercises.json` (written by the parent) is the single source of truth. It holds 9 RESTORATIVE and 9 STRENGTH ids, each with modality, load_tags, dose (TIME/REPS), default_sets, max_sets, rest_seconds and video_ref, plus default sessions per modality. Names and posture cues are es-ES string resources keyed by id. There are no real videos yet; `video_ref` is a stable id.
  - P6-S2 contract (breaking: edge Zod, JSON Schema and Kotlin mirror): each `Exercise` gains a required `exercise_id`.
  - P6-S3 deterministic gate, the same on edge and device, given the status and the catalog:
    - The modality must equal `modalityFor(status)` (`MODALITY_MISMATCH`).
    - Every `exercise_id` must be in the catalog (`UNKNOWN_EXERCISE:<id>`).
    - Its catalog modality must equal the prescription's (`CATALOG_MODALITY:<id>`).
    - No repeated id (`DUPLICATE_EXERCISE:<id>`), and `sets` at most `max_sets` (`SETS_ABOVE_CATALOG:<id>`).
    - With `profile.pregnant`, no catalog exercise tagged HEAVY_LOAD or HIGH_INTRA_ABDOMINAL_PRESSURE (`PREGNANCY_LOAD:<id>`).
    - load_tags and video_ref are always overwritten from the catalog, never trusted from the model. STRENGTH_ON_RED and FORBIDDEN_LOAD_ON_RED then run on the catalog tags.
  - P6-S4 edge: a `WORKOUT_PLAN` specialist (the trainer) is registered in PRODUCTION_SPECIALISTS. Its input holds the status, the modality, the allowed catalog entries for that modality (minus pregnancy-excluded ones), the phase, the three risk flags and the sanitized message. It picks 3–6 ids and the sets.
  - P6-S5 Android "Movimiento":
    - An offline default session is built from the catalog for the day's modality. Without a check-in today it is RESTORATIVE (conservative), with a prompt to check in.
    - "Personalizar" calls the edge only with today's check-in. The client gate is checked on the answer; a rejected answer keeps the default session.
    - A set timer counts work and rest per set. Posture cues come from string resources.
    - SAF-5 disclaimers come from the profile. Large-font fit tests apply.
  - P6-S6 exit: RED never yields strength or hyperpressure exercises. Golden vectors are shared by both sides.
- L16 (2026-11-28): Phase 6 design decisions.
  - Shared vectors: `shared/contracts/vectors/catalog_gate.json` (written by the parent) is the contract both gates must pass.
  - The trainer model returns only `{exercises: [{exercise_id, sets}]}` (3–6 items). The edge composes the full `WorkoutPrescription` from the catalog: modality from `modalityFor(status)`, name = id, target, dose text, video_ref and load_tags from the catalog, empty safety_notes. No free model text reaches the user.
  - The apps render names, cues and dose from their own es-ES strings keyed by id. The model `name` is not shown.
  - Auditor fallback for a rejected workout: the catalog default session for the modality, minus pregnancy-excluded ids.
- L17 (2026-11-28): Phase 6 built and verified.
  - Seam fixes by the parent: the Kotlin envelope accepts a WORKOUT_PLAN fallback carrying a Workout result (the edge sends the audited default session); three more catalog vectors from the review (restorative id in a GREEN strength plan, heavy load hidden on RED, unknown loaded id on RED); the catalog is a jvmTest input; the edge logs `fallback_rejected` when a composer's safe artifact fails its own audit.
  - Consent v4: the Android writer found that v3 only covered sending for menus. Decision (recommended option, the user delegated decisions): v4 adds "personalizar tu sesión de movimiento" to the consent section, the explicit check and the Settings privacy text; everyone is asked again.
  - Checks: edge 738 tests and typecheck; `:shared:jvmTest` green; `:androidApp:testDebugUnitTest`, `lintDebug` and `assembleDebug` green (lint: no issues).
  - Reviews (Gentle AI): catalog+vectors (fd271fb) approved with 1 warning + 1 suggestion (vectors added); edge (305c60e) approved, 1 warning (catalog parsed at module load: kept, CI tests catch a bad catalog before deploy) + 2 suggestions (fallback logging done; envelope shape-only rule is info, the apps run their own gate); shared (bca5b3a) approved, 2 warnings were false positives (the vectors and catalog are in the base tree). From 2026-11-28 the user asked to always grant review consent without asking.
  - User note, verbatim: "Ya te dije que confío en Gentle AI también. Así que dile que sí siempre, no me preguntes."

- L18 (2026-11-28): Android review round. Domain (a05d652) and UI (1d53975) were approved with warnings, fixed in 23f922b:
  - SAF-1 triage now runs before the consent check.
  - Storage reads fail safe: a failed profile read means pregnant for the session and no send.
  - Timer no-op taps no longer restart the ticker, and a timer closes when the status or the session changes (SAF-3).
  - The fallback exercise title is "Ejercicio", and the guidance resource is renamed.
  - The fix review (23f922b) was approved with two suggestions, kept as info: a failed profile read latches the safe value until the screen collects again, and the timer close runs inside the subscribed state flow.
  - The whole-branch review cannot start: lens_context_budget_exceeded, so the branch was reviewed per commit.
  - Checks: `:androidApp:testDebugUnitTest` (249 tests) and `lintDebug` green.
- L19 (2026-11-28): Phase 7 plan. Roadmap, verbatim: "Curated fact sheets (turmeric, magnesium bisglycinate, omega-3, NAC…) with evidence level and warnings; editorial review workflow." / "Local RAG (SQLite FTS5 + compact embeddings < 25 MB)." / "**Exit**: SAF-5/SAF-6 pinned; no dose language passes the auditor."
  - P7-S1 curated content: `shared/contracts/catalog/knowledge/es-ES.json` is the single source of truth for every app.
    - Supplement sheets follow the existing `SupplementFactSheet` contract, plus id, the SAF-5 flags that apply (pregnancy, breastfeeding, anticoagulants), sources and an editorial review record.
    - Short knowledge articles have id, title, summary, paragraphs, tags, sources and a review record.
    - Content is user-facing es-ES and is a per-locale file, so it is i18n-ready.
  - P7-S2 editorial workflow: every item carries `review.status` DRAFT or REVIEWED, plus a reviewer and date when REVIEWED. The apps show DRAFT items with a visible "pending clinical review" label. Nothing is reviewed until Phase 10 clinical review, so everything ships as DRAFT.
  - P7-S3 safety gate (exit): a CI test runs every curated string through the edge auditor's SAF-6 dose-language check, and every sheet through the SAF-5 disclaimer rules for its flags. No sheet holds a dose.
  - P7-S4 no generated sheets: SUPPLEMENT_INFO stays unsupported on the edge (422). Fact sheets are curated only (ADR-0006).
  - P7-S5 local search, decided (ADR-0006): on-device full-text search over the curated content with accent and case folding. Compact embeddings are deferred: the corpus is under 50 short documents, keyword search covers it, and an on-device model would add megabytes and a second ranking path. Revisit above roughly 200 documents. Search queries are never stored or sent.
  - P7-S6 Android "Guía": a destination reachable from Home and Settings, not a 6th tab, because five is the bottom bar maximum (S7 fit). It holds the search, the article and sheet lists, and detail screens.
    - A sheet shows the evidence level as a word, the warnings and the mandatory disclaimer. The profile's SAF-5 notes appear first when its flags match the profile.
    - It works offline. Large-font fit tests apply.
- L20 (2026-11-28): Phase 7 built. T7a: 8 curated sheets + 6 articles (all DRAFT), Zod contract + JSON Schema + strict Kotlin mirror, CI dose gate (SAF-6) and disclaimer gate (SAF-5), ADR-0006. T7b: Android Guía (bundled asset, on-device search, list/sheet/article screens, entries from Home and Settings).
  - Review: content and mirror commits reviewed and acknowledged; findings fixed in b5bb2d7 (real calendar dates on both sides, Kotlin rejects explicit null, tests assert init messages, duplicate export). Android slice assessed medium/under_budget, no review due.
  - Checks: edge 788/788, typecheck, schema export clean, :shared:jvmTest, Android unit 274/274, lint clean, assembleDebug (APK holds assets/knowledge/es-ES.json only).
  - Deviation: guide profile notes use three new guide_profile_note_* strings (menu/exercise sentences would be wrong on a sheet). UI tests were written before the screens but not run RED on their own.
  - Next: Phase 8 iOS (plan in Engram odd/endo-app-mvp/phase-8-plan): move pure app rules to shared commonMain first, then data layer, edge client, SwiftUI screens, vectors on iOS.
- L21 (2026-11-28): Phase 8 plan. A read-only map found pure, safety-relevant rules in the Android app (set timer, replace-meal target check, on-device red flags, check-in draft, profile validation, outcome mapping, home ring). They move to shared commonMain so iOS reuses them instead of re-implementing. Storage decided in ADR-0007: SQLCipher.swift 4.20 over SPM with a thin wrapper, because GRDB needs a fork for SQLCipher over SPM. No Mac locally, so Swift is verified only on the iOS CI (macos-latest).
  - P8-S1 parity: SwiftUI port of every Android feature: consent gate v4, profile, check-in, home ring and predictions, calendar, nutrition HITL and grocery list, movement with set timer, emergency (112), settings (reminder, erase, consent review), guide. Roadmap exit, verbatim: "feature parity with Android, same vectors green".
  - P8-S2 shared rules: the pure app rules listed above live in shared commonMain; Android and iOS call the same code, and Android behaviour is unchanged (its tests stay green).
  - P8-S3 vectors: `shared/contracts/vectors` and `catalog/` run on iOS through the Shared framework in Swift tests.
  - P8-S4 storage per ADR-0007 (same schema as Android v2, Keychain passphrase, fail-safe erase, LOCKED vs TEMPORARY).
  - P8-S5 edge client parity per ADR-0007.
  - P8-S6 copy: es-ES strings in `Localizable.xcstrings`, mirrored from `strings.xml`, never hardcoded.
  - P8-S7 accessibility and fit: Dynamic Type, VoiceOver labels, 44 pt targets, traffic light always icon + word.
  - Deferred: HealthKit cycle import (beyond Android parity, adds an entitlement and a consent topic).
- L22 (2026-11-28): Phase 8 built. T8a moved the pure app rules to shared commonMain (cbb0e49) and rewired Android (ff44f3b), with plan helpers for Swift (dd8ccba, 3480911). T8b built the iOS data layer: SQLCipher wrapper, Keychain passphrase, migrations, erase, edge client, and the golden vectors on iOS. T8c built the SwiftUI screens, 421 es-ES keys in `Localizable.xcstrings`, Dynamic Type and VoiceOver labels.
  - Review: storage commits reviewed and acknowledged. Fixes landed in 7347061, d8b8902 and 35c56a5: transient SQLite codes, invalid schema version, real Keychain tests, a busy database at open, and a file in the way.
  - The view-model review (p8e) was acknowledged with 4 warnings. All were fixed in 397ddc3:
    - a menu request now re-checks the current consent on Android and iOS;
    - a cancelled request shows no notice;
    - reminder toggles apply in tap order;
    - the older-consent gate test now discriminates.
  - The fix was assessed medium and under budget, so no review was due.
  - Build fix 0454f39: Swift 6 rejects `@MainActor [weak self]` task-group children. The stream observers now hop to the main actor per element.
  - Advisories, kept as info:
    - CANTOPEN is treated as LOCKED, not TEMPORARY. Before it can happen, the Keychain AfterFirstUnlock read already fails as TEMPORARY.
    - The full-disk branch of `prepareDirectory` has no test.
    - Some view models have no tests of their own.
  - Whole-branch reviews hit `lens_context_budget_exceeded`, which is terminal, so the branch was reviewed per commit.
  - Deferred: HealthKit.
  - CI hardening 9555650: per-test time allowances on iOS. They exposed a real hang in 0f6a413: ThrowingTaskGroup.waitForAll() waits for every child before rethrowing, so a storage failure never reached the recovery gate. The group now stops at the first failure.
  - Checks: Android and iOS CI green on 0f6a413.
- L23 (2026-11-28): Phase 9 plan. Roadmap, verbatim: "On-device OCR (ML Kit / Vision) for medical reports with the `isLegible` contract." / "PDF report for the gynecologist: cycles, pain trends, red days, adherence." Reference: CardioNutri `labScan.schema.ts` (`isLegible` flag, "do not hallucinate"). Decided in ADR-0008: OCR and the report stay on the device. No report text or image is sent to the edge or an LLM (PRIV-1, PRIV-2), and the app never interprets values (not a medical device).
  - P9-S1 legibility contract (shared commonMain + golden vectors): a scan result is `isLegible` only when the recognizer returned enough text with enough confidence. The thresholds live in one shared rule. An illegible scan stores nothing, and the copy asks for a clearer photo. Nothing is guessed or filled in.
  - P9-S2 scan flow (Android ML Kit bundled Latin text recognition, iOS Vision `VNRecognizeTextRequest` accurate, es-ES): the user takes or picks a photo, sees the recognized text, sets a title and date, and saves. The date may be pre-filled from a date found in the text, and the user confirms it. No numeric value is extracted or judged.
  - P9-S3 storage: a `medical_report` table (id, title, report date, recognized text, created at) in the encrypted database. Android Room v3 and iOS user_version 3 use additive migrations, and the erase covers the table. The photo itself is not kept.
  - P9-S4 report summary (shared commonMain + golden vectors), for a chosen period (default the last 3 cycles or 90 days):
    - cycles: period starts and cycle lengths;
    - pain trend: mean and max VAS per week;
    - red, yellow and green day counts;
    - adherence: check-in days over days in the period;
    - the emergency-redirect days listed.
  - P9-S5 PDF for the gynecologist, generated on the device (Android `PdfDocument`, iOS `UIGraphicsPDFRenderer`) from P9-S4. It lists the saved report titles and dates, and states it is a self-tracking summary, not a diagnosis. The user shares it with the system share sheet, through a temporary file that is deleted afterwards. Text comes from string resources.
  - P9-S6 accessibility and fit as S7: the screens fit with large fonts, icon + word for traffic-light counts, and VoiceOver/TalkBack labels.
  - Tasks: T9a shared rules + vectors (inline). T9b Android and T9c iOS delegated in parallel (trigger (a): disjoint android/ vs ios/, each several files).
- L24 (2026-11-28): Phase 9 built. T9a shared `ScanRules` and `ReportRules` with golden vectors (153c61c). T9b Android: ML Kit bundled Latin OCR, Room v3 `medical_report`, `PdfDocument` report, FileProvider limited to two cache folders (891eef8). T9c iOS: Vision OCR, user_version 3, `UIGraphicsPDFRenderer` report (e0dd707).
  - Reviews (Gentle AI): T9b approved with one warning, fixed in aa9c1a7 (the shared PDF is kept for the receiving app and cleared on the next open). T9c went through one bounded correction and was approved; its warnings were fixed in 48356f8 (erase removes leftover PDFs, a new period drops the old summary). The whole-branch candidate hit the lens context budget, so the branch is covered by the per-commit reviews.
  - Verifier: P9-S1..S6 met. Its one blocker (a leftover iOS PDF survived erase) is fixed in 48356f8.
  - CI fix c32c29f: the PDF drawing closure runs outside the main actor, so its layout constants and text styles are `nonisolated`.
  - Advisories for Phase 10: ML Kit usage telemetry needs a DPIA decision; the share timing needs a real-device check; FileProvider sharing is not testable on Robolectric; some iOS failure paths (CANTOPEN, full disk) and view models are untested.
- L25 (2026-11-28): Phase 10 plan. Roadmap, verbatim: "Security review, GDPR art. 9 + DPIA, accessibility audit (WCAG 2.2 AA), regulatory opinion (MDR), clinical review of texts." / "Closed beta, store listings, freemium via RevenueCat." A read-only audit of both apps and the edge found UI fit in good shape, pinned by the fit tests at 320x568 dp and font scale 2.0, plus the gaps below. A legal opinion, a clinical review and store accounts need people, so this phase prepares them and does not claim them.
  - P10-S1 UI fit (S7): the Material 3 date picker dialog has a fixed 360 dp width, so it is cut on narrow windows and at large fonts. Narrow or large-font windows get a text-entry picker inside a scrollable dialog, pinned by a fit test. iOS targets iPhone only (`TARGETED_DEVICE_FAMILY` 1), because the app is portrait-only.
  - P10-S2 report title (shared rule + vectors): a title holds no line breaks or control characters, and at most 120 characters. Both apps apply the rule while the user types.
  - P10-S3 accessibility: the iOS checkbox rows read as toggles with their state, and a restricted camera is handled like a refused one.
  - P10-S4 privacy (PRIV-1): the app-switcher snapshot does not show health data (Android `setRecentsScreenshotEnabled(false)` on API 33+, iOS a neutral cover while the scene is not active).
  - P10-S5 edge hardening (OWASP LLM01): every client-supplied string in `current_plan` is sanitized like `message` before it reaches a prompt. Install tokens carry an issue time and expire. Emergency outcomes are not logged per request.
  - P10-S6 launch docs: a DPIA draft (GDPR art. 9), including the ML Kit telemetry decision; an MDR positioning note for the expert opinion; a security review summary; a WCAG 2.2 AA audit summary; a clinical review checklist; and a launch checklist (closed beta, store listings, RevenueCat deferred until accounts exist). Each one says which human sign-off is still open.
- L26 (2026-11-28): Phase 10 built (PR #12).
  - Commits: T10a shared `ReportTitle` with vectors (145e5b9). T10b Android (1bd47d7): text-entry date picker on narrow or large-font windows, pinned by a 320x568 dp, 2.0 fit test that opens it from Settings; recents screenshot off on API 33+; one-line titles; emergency bullet on the first baseline. T10c iOS (a48268c): iPhone only, one-line titles, toggle traits, restricted camera, privacy cover. T10d edge (e9db358, f66f44e): `current_plan` sanitized, install tokens expire after 30 days (ADR-0005 updated), no emergency outcome in telemetry. T10e `docs/launch/` (585cebe).
  - Reviews (Gentle AI): the edge, escalated for auth, was approved with three warnings. Fixed: the event-shape note and a grocery cleaning test. Documented: the 30-day re-install cohort, which spreads naturally by first use. iOS was medium and under budget.
  - Checks: shared jvmTest; Android 325 tests, lint, assemble; edge 805 tests and typecheck. iOS compiles only on CI.
  - Android review follow-up ab0c163: the text date picker keeps "Aceptar" disabled until a valid past date is typed, so input is never dropped silently. CI green on ab0c163 (Android, iOS, edge).
  - Open human sign-offs: MDR opinion, DPIA and consent v4 legal review, clinical review of DRAFT content, pentest, real-device checks, store listings, RevenueCat (`docs/launch/README.md`).
