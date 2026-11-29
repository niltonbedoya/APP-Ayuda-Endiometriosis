# CLAUDE.md — APP Ayuda Endometriosis

Instructions for any AI coding agent working in this repository. `AGENTS.md` points here: this file is the single source of truth.

## 1. Product

A cycle-aware wellness assistant: energy across the cycle, real-food cooking and gentle, mindful movement. It tracks the user's own energy, physical discomfort and menstrual flow, shows their own patterns across the cycle, and adapts menus and movement to the day. The profile holds only cycle data. It is a lifestyle tool, not a medical device: it does not evaluate symptoms, name or predict any condition, read medical documents or talk about supplements or drugs, and its copy, prompts, store listing and legal texts follow the WEL-6 glossary. The wellness repositioning (ADR-0009) has landed: no new work may bring back triage, the report scanner, the supplement sheets, the guide, the risk profile or disease-specific copy.

Core features (original spec: `docs/architecture/bootstrap-spec.md`; wellness spec: `spec-delta.md`):

1. **Daily check-in (< 30 s)** — physical discomfort 0–10 (`discomfort`, "molestia física"), energy 1–5, bloating 0–3, menstrual flow (`flow_level`, "flujo menstrual").
2. **Traffic-light calendar (pattern heatmap)** — the user's own day (R2): GREEN "Buen día", YELLOW "Día moderado", RED "Día de descanso", always an icon and a word.
3. **Cycle patterns** — `WellnessState` from the on-device `CycleEngine`: phase, cycle day, `estimate_confidence` and the user's own lower-energy days 7–14 days ahead (`projected_low_energy_window`, M4).
4. **Weekly menu (HITL)** — real food in an anti-inflammatory style of cooking, a 7-day plan per projected phase, atomic grocery list, conversational replacements and batch cooking, digestive-tolerance tags (gluten, dairy/casein, histamine, legumes/lectins, FODMAP).
5. **Bimodal movement** — `WorkoutPlan` (M4). RED: `GENTLE` (breathing, gentle mobility, stretching, relaxation). GREEN/YELLOW: `STRENGTH`, progressive. Guided video, posture cues, set timer.
6. **Exportar mis registros** (M2) — a PDF ("Mis registros", a plain table) or a CSV of the user's own check-ins for a chosen range (the last 90 days by default), with no summary, average or interpretation. The CSV rules and columns live in `shared/export/ExportRules` (golden vector `shared/contracts/vectors/export_columns.json`). The file is written to one temporary folder, shared only through the system share sheet, and deleted before each export, when sharing ends (iOS), when the screen opens, at app start and on erase. There is no camera, OCR or saved medical document.
7. **Wellness notice and "Cuándo consultar"** (M1) — a calm note on the menu, movement and calendar screens, and a static, offline page of general guidance whose only action opens the dialer with 112. There is no symptom or triage evaluation: the only value derived from a check-in is its traffic light, which still drives the movement gate (WEL-2).
8. **Consent v5 and the legal pages** (M6) — the edge serves the privacy policy and the terms (with the wellness disclaimer) as static es-ES HTML at `/legal/privacidad` and `/legal/terminos`, from one source in `edge/src/legal/`. The controller's name and contact come only from the Worker vars `LEGAL_CONTROLLER_NAME` and `LEGAL_CONTACT_EMAIL`; without them the pages answer 503. Onboarding asks for three separate checkboxes (wellness disclaimer, terms, privacy policy, the last with the explicit health-data consent), each linking to its page; accept is disabled until all three are checked. `ConsentRules.CURRENT_VERSION` is 5: an older stored consent is asked again, and until v5 is accepted the use cases and both `HttpAgentGateway`s send nothing. Launch documents: `docs/launch/dpia.md`, `docs/launch/records-of-processing.md`, `docs/store/`.

## 2. Safety invariants (NON-NEGOTIABLE)

These rules outrank every feature request. Each one MUST be pinned by a deterministic test before the code it protects exists.

| ID | Invariant | Test location |
|----|-----------|---------------|
| WEL-1 | Every screen that shows a plan, a menu or a routine carries the wellness notice. The "Cuándo consultar" page is static, always reachable, works offline, and never reads the user's records. Every edge `AgentResponse` (completed or fallback) carries `wellness_notice: 'WELLNESS_V1'`; plain HTTP error bodies (`{error}`) are transport errors, not agent responses. | `edge/tests/invariants/wellness_notice`, `shared/.../invariants/WellnessInvariantTest`, `WellnessFlowTest` (Android), `WellnessFlowTests` (iOS) |
| WEL-2 | On a RED day, only `GENTLE` work: no heavy load, no abdominal hyperpressure, no high intensity, no impact. The workout gate and the `auditor` accept a GENTLE plan on RED and reject any load tag on RED. | `*/invariants/workout_safety` (`edge/tests/invariants/workout_safety`, `shared/.../invariants/WorkoutSafetyTest`), `MovementViewModelTest` (Android), `MovementFlowTests` (iOS) |
| WEL-3 | Every menu mutation recomputes the grocery list atomically: every ingredient appears in it, and nothing else does. | `*/invariants/grocery_parity` (`edge/tests/invariants/grocery_parity`, `shared/.../invariants/GroceryParityTest`) |
| WEL-4 | No supplement, drug or dose is named or recommended, in any form. The `auditor` rejects any plan or workout whose user-visible strings name one (retry or fallback, WEL-5). | `edge/tests/invariants/no_supplements`, `edge/tests/agents/auditor` |
| WEL-5 | Every LLM artifact passes the `auditor` (schema, wellness language WEL-6, WEL-2, WEL-3, WEL-4). Rejected output is retried or replaced by a safe fallback, never shown raw. | `edge/tests/agents/auditor`, `edge/tests/agents/orchestrator` |
| WEL-6 | No user-facing text, prompt, schema, store listing or public domain names a disease or uses diagnostic language. The glossary in `spec-delta.md` is the test's data; the only exception is the "Cuándo consultar" sentence "Si crees que se trata de una urgencia, llama al 112." (key `help_emergency`). The `auditor` rejects any plan or workout whose user-visible strings use a glossary term (`CONDITION_TERM`, `DIAGNOSTIC_TERM`). | `edge/tests/invariants/wellness_language` (strings.xml, Localizable.xcstrings, prompts, notices, exercise catalog, `docs/store/`, legal texts `edge/src/legal/`), `edge/tests/invariants/condition_language` |
| PRIV-1 | Wellness records live only on the device, encrypted at rest. Nothing about the user is stored centrally. | data layer tests (`AppDatabaseMigrationTest`, `RoomRepositoriesTest`, `EncryptedDatabaseTests`) |
| PRIV-2 | API keys never ship in the apps. All LLM calls go through the edge gateway, which receives the minimum, de-identified payload. | edge tests |

The app is **not a medical device** and does not diagnose. Copy must say so where relevant and must never sound alarming without giving a clear next step.

## 3. Architecture

```
 android/ (Kotlin + Jetpack Compose)      ios/ (Swift + SwiftUI)
        │  on-device: check-in, calendar, traffic light,
        │  cycle engine, encrypted SQLite, records export (PDF/CSV)
        └──────────────┬───────────────────────┘
                       ▼  HTTPS, de-identified payload
            edge/ (Cloudflare Worker, TypeScript + Zod)
            orchestrator → sanitize → analyzer / planner /
            trainer → auditor → response
                       │
     LlmProvider port: Gemini (default) · Anthropic · OpenAI · OpenRouter
```

- **Apps are native**: Android in Kotlin + Jetpack Compose, iOS in Swift + SwiftUI. Clean/hexagonal layering per app: `ui` → `domain` (pure, testable) → `data` (SQLite, network adapters).
- **Shared domain** (`shared/`): deterministic rules shared by both apps (traffic-light classification, cycle-phase engine, grocery consolidation). Kotlin Multiplatform module (ADR-0001).
- **Edge gateway** (`edge/`): holds API keys, rate limiting, OWASP LLM Top 10 defenses (prompt-injection filtering, input sanitization), runs the multi-agent pipeline and validates every artifact with Zod.
- **Contracts** (`edge/src/core/contracts/`, documented in `docs/contracts/`): `AgentResponse` (with `wellness_notice`), `CheckIn`, `WellnessState`, `WeeklyNutritionPlan`, `WorkoutPlan`, `AuditReport`. The deterministic rules they serve are `docs/wellness/rules-v2.md`. Zod is the source of truth; native apps mirror them as Kotlin/Swift types generated or checked against JSON Schema exported from Zod. A contract change is a breaking change: update all three sides and their tests in one change.

## 4. Repository layout

```
android/            Native Android app (Gradle, Kotlin, Compose)
ios/                Native iOS app (Xcode, Swift, SwiftUI)
shared/             Cross-platform deterministic domain + JSON Schemas
edge/               Cloudflare Worker gateway + agent pipeline (TS, Zod, Vitest)
docs/architecture/  ADRs and the original bootstrap spec
docs/contracts/     Human-readable contract docs
docs/wellness/      Deterministic rules v2 (traffic light, WEL-2 workout gate, WEL-3 grocery, WEL-4 language)
docs/design/        Design system (tokens, components, voice & tone)
docs/store/         Store listing drafts (es-ES), checked by the WEL-6 test
openspec/           Living specs (specs/) and change proposals (changes/)
.engram/            Versioned Engram memory sync (do not ignore)
```

## 5. Workflow

- **SDD**: no feature without a spec in `openspec/specs/<capability>.md`. Changes go through `openspec/changes/<change-id>/` (proposal, spec delta, tasks).
- **TDD (strict RED → GREEN → REFACTOR)**: write the failing test, observe RED, implement, refactor green. Safety invariants first.
  - Android: JUnit5 + Turbine (domain/viewmodels), Compose UI tests.
  - iOS: XCTest / Swift Testing, XCUITest.
  - Edge: Vitest; LLM and MCP calls use typed deterministic fixtures in `edge/tests/fixtures/` — tests never hit the network or spend tokens.
- **ODD**: large features get `odd/tasks/<feature>.md` before the first write.
- **RDD**: high-risk changes (data, security, contracts, safety invariants) get native review.
- **ADRs**: every architecture decision goes to `docs/architecture/adr-NNNN-<slug>.md` and to Engram (`mem_save`, type `decision`).

## 6. Conventions

- **Language**: code, identifiers, comments, tests, commits and docs in English. User-facing UI copy in Spanish (es-ES) through string resources (`strings.xml`, `Localizable.xcstrings`), never hardcoded; keep it i18n-ready.
- **Commits**: Conventional Commits. No AI attribution or `Co-Authored-By` lines.
- **Branches**: `main` is protected; work on `feat/…`, `fix/…`, `chore/…`, PRs ≤ ~400 changed lines (chain larger work).
- **Secrets**: only `.env.example` / `wrangler.example.toml` are committed. Never commit real keys, keystores or real health data. Fixtures use synthetic data.
- **Accessibility**: WCAG 2.2 AA minimum, Dynamic Type / font scaling, TalkBack/VoiceOver labels, touch targets ≥ 48dp / 44pt, never color alone for traffic-light status (always icon + label).

## 7. Design direction

Audience: women who want to follow their energy across the menstrual cycle, often checking in while tired or on a low-energy day. The interface must be calm, warm and fast, never clinical-cold nor childish-pink. See `docs/design/` for tokens and components. Key rules:

- One-thumb check-in, completable in < 30 s, large targets, no typing required.
- Traffic-light states use a soft, accessible palette plus icons and words.
- The wellness notice and "Cuándo consultar" stay calm: plain words, no alarm, one clear action (open the dialer with 112).
- Copy is plain, validating and specific; no guilt, no "you should".

## 8. Decisions (ADRs in `docs/architecture/`)

1. ADR-0001: Kotlin Multiplatform shared domain (`jvm` + iOS targets), XcodeGen for iOS. Gradle 9.9, AGP 9.5, Kotlin 2.4, compileSdk 37.2, minSdk 26, iOS 17.
2. ADR-0002: LLM provider port. Gemini by default; Anthropic, OpenAI and OpenRouter adapters selectable by config. No Ollama.
3. ADR-0003: `edge/wrangler.jsonc` committed without secrets; keys only in root `.env` (local) or Worker secrets.
4. Encrypted storage: Room + SQLCipher (Android), GRDB + SQLCipher (iOS) — ADR in Phase 2.
5. ADR-0010: bundle/application ID `com.servicesnba.marea` (permanent after the first store upload; the Kotlin namespace and packages `com.ayudaendo.*` and the Swift module `AyudaEndo` stay). Edge host `marea.services-nba.com`; `endometriosis.services-nba.com` stays as a second route until every installed build uses the new one.

## 9. Commands

| Command (Windows `agent.cmd`, POSIX `./agent.sh`) | What it does |
|---|---|
| `agent.cmd doctor` | gentle-ai doctor + Gradle and Node versions |
| `agent.cmd sync` | `engram sync` into `.engram/` |
| `agent.cmd test` | `:shared:jvmTest`, Android unit tests, edge Vitest |
| `agent.cmd dev` | `wrangler dev` for the edge, keys from root `.env` |

Other: `./gradlew :androidApp:lintDebug :androidApp:assembleDebug`; edge `npm run typecheck`; iOS only on macOS: `ios/scripts/ci-test.sh` (needs `xcodegen`, `xcbeautify`).
CI: `.github/workflows/{android,edge,ios}.yml`, path-filtered; iOS runs on `macos-latest`.

Never read, print or commit `.env`.

## 10. Memory (Engram)

Project name in Engram: `app ayuda endiometriosis`. Save decisions, discoveries and conventions proactively; sync with `engram sync` into `.engram/` after each milestone.
