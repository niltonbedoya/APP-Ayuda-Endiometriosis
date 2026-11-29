# Roadmap — Marea

Status: proposal v0 (2026-11-28), pending owner decision on where to start.

> **Repositioning (2026-11-28).** After Phase 10, Marea becomes a non-medical wellness app ([ADR-0009](architecture/adr-0009-wellness-positioning.md)). The next work is milestones M0–M7 in [`openspec/changes/wellness-repositioning/tasks.md`](../openspec/changes/wellness-repositioning/tasks.md). The phases below are the history of how the app was built.

## Key constraints

- **Native apps**: Android (Kotlin + Compose) and iOS (Swift + SwiftUI). This deviates from the bootstrap spec, which assumed React Native/Expo; the owner chose native explicitly.
- **iOS builds need macOS + Xcode.** Development happens on Windows, so iOS needs a Mac, a macOS CI runner (GitHub Actions `macos-*`) or a cloud Mac service. Android goes first.
- **Regulatory**: predicting risk windows and triaging symptoms may qualify as Software as a Medical Device under EU MDR (rule 11). Position as wellness/self-tracking, avoid diagnostic claims, and get an expert opinion before launch (Phase 10).

## Reuse from CardioNutri (port, not copy — it is React Native)

| CardioNutri source | Reuse as |
|---|---|
| `schemas/weeklyPlanner.schema.ts` — `consolidateShoppingList`, `scaleQuantity`, diner multiplier | Shared grocery consolidation (SAF-4), upgraded to numeric quantity + unit enum + name normalization |
| `schemas/menuChat.schema.ts` — chat → `MenuConsensus` | HITL pattern: free chat, then a validated structured decision |
| `schemas/allergies.schema.ts`, `kitchenEquipment.schema.ts` + prompt formatters | Profile constraints injected into planner prompts |
| `schemas/userProfile.schema.ts` — `MedicationSchema` | Medications/supplements in profile (anticoagulant flag for SAF-5) |
| `schemas/legalTerms.schema.ts` + `MedicalDisclaimerModal` | Versioned consent (GDPR art. 9), disclaimer texts |
| `utils/clinicalThresholds.ts` — green/yellow/red evaluation contract | Traffic-light classifier shape |
| `aiService.ts` prompt structure, `AIExecutionResult{data, usedModel, usedProvider}`, provider fallback chain | Edge planner prompts and dual-tier routing (moved server-side) |
| `labScan.schema.ts` `isLegible` flag | OCR "do not hallucinate" contract |
| `utils/medicalReportExport.ts` | Report for the gynecologist (as real PDF) |
| `docs/plan_desarrollo_y_comercializacion.md` | Freemium model, edge proxy + RevenueCat, cost model |
| `agent.md` (schema-first, safeParse + controlled fallback, strict TDD) | Conventions already folded into `CLAUDE.md` |
| `Nutricion/docs/modelo-datos.md` | Normalized `ingredients` / `shopping_list_items {quantity, unit}` / `legal_acceptances` |

Do **not** carry over: API keys in the client, plaintext AsyncStorage, the LLM-provided grocery list overriding the computed one, canned mock fallbacks shown silently, oversized components, hardcoded colors.

## Phases

Each phase ends with its tests green, docs updated and an Engram sync.

### Phase 0 — Foundations
- Toolchains: Gradle wrapper + Android Studio project in `android/`; Xcode project in `ios/` (on Mac/CI); Node + Vitest + Wrangler in `edge/`.
- `.gitattributes` (LF), `agent.cmd` (`doctor`, `sync`, `test`, `dev`), `gentle-ai doctor`, `engram sync`.
- CI: Android build + unit tests, edge tests, iOS on macOS runner when available.
- ADRs for the open decisions in `CLAUDE.md` §8.
- **Exit**: empty apps build, `agent.cmd test` runs all suites.

### Phase 1 — Contracts and safety core (TDD, RED first)
- Zod contracts in `edge/src/core/contracts/` + JSON Schema export to `shared/contracts/`.
- Shared deterministic domain: red-flag triage, traffic-light classifier, grocery consolidation.
- Golden test vectors (`shared/contracts/vectors/*.json`) run by Vitest, JUnit and XCTest alike.
- Invariant suites SAF-1..SAF-4.
- **Exit**: RED observed and recorded, then GREEN on all three runners.

### Phase 2 — Android MVP, fully offline
- "Marea" design system in Compose (`docs/design/`).
- Onboarding + versioned consent, profile (cycle length, last period, allergies, medications).
- Daily check-in < 30 s, encrypted SQLite (Room + SQLCipher), traffic-light calendar, cycle ring.
- On-device triage + emergency screen (SAF-1/2).
- Reminders (WorkManager). Optional Health Connect menstruation import.
- **Exit**: usable daily tracker with no network.

### Phase 3 — Predictive engine
- Cycle-phase estimation and 7–14 day risk window from the user's own history (deterministic statistics first, no LLM), with `confidence_score`.
- Cold start: low confidence messaging until 2–3 cycles exist.
- **Exit**: `BiologicalState` produced on-device, tested against synthetic cycles.

### Phase 4 — Edge gateway and agent pipeline
- Cloudflare Worker: key custody, auth, rate limiting, input sanitization, prompt-injection defenses (OWASP LLM Top 10).
- Orchestrator → triage → specialists → auditor, all outputs Zod-validated, structured output (`responseSchema`) on every call.
- Provider port (ADR-0002): Gemini default; Anthropic, OpenAI, OpenRouter adapters by config; base/pro tiers; provider telemetry; safe fallback, never silent mocks. No Ollama.
- De-identified payload (phase, status, constraints; no identity, no raw history).
- **Exit**: auditor rejects every fixture violation; no key in any app binary.

### Phase 5 — Nutrition (HITL)
- 7-day menu per projected phase, digestive-tolerance tags, seasonality notes.
- Grocery list always **derived on-device** from the menu (SAF-4).
- Chat replacements and batch cooking via the menu-consensus pattern.
- **Exit**: any mutation keeps parity; replacement flow under 3 taps + one message.

### Phase 6 — Movement
- Curated exercise library with video refs, posture cues and set timer.
- Modality chosen deterministically from status (SAF-3); LLM only personalizes within the allowed set.
- **Exit**: RED never yields strength or hyperpressure exercises.

### Phase 7 — Supplements and knowledge (removed in M3)
- Curated fact sheets (turmeric, magnesium bisglycinate, omega-3, NAC…) with evidence level and warnings; editorial review workflow.
- Local RAG (SQLite FTS5 + compact embeddings < 25 MB).
- **Exit**: SAF-5/SAF-6 pinned; no dose language passes the auditor.

### Phase 8 — iOS app
- SwiftUI port of Phases 2–7 consuming the KMP `Shared` framework and the same golden vectors. GRDB + SQLCipher, HealthKit cycle import, UNUserNotificationCenter.
- Can start in parallel with Phase 3 once a Mac/CI runner exists.
- **Exit**: feature parity with Android, same vectors green.

### Phase 9 — OCR and reports
- On-device OCR (ML Kit / Vision) for medical reports with the `isLegible` contract.
- PDF report for the gynecologist: cycles, pain trends, red days, adherence.

### Phase 10 — Hardening and launch
- Security review, GDPR art. 9 + DPIA, accessibility audit (WCAG 2.2 AA), regulatory opinion (MDR), clinical review of texts.
- Prepared in [docs/launch/](launch/README.md): the DPIA draft, the MDR positioning note, the security and accessibility reviews, the clinical review checklist and the launch checklist. Each lists the human sign-off still open.
- Closed beta, store listings, freemium via RevenueCat.
