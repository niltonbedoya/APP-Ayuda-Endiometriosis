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
| T2 | S2 S6 S7 | 2 Android MVP offline | delegated (parallel worktree, trigger (a)) | in progress | |
| T3 | S2 S6 | 3 Predictive engine | delegated (parallel worktree, trigger (a)) | in progress | |
| T4 | S1 S2 S6 | 4 Edge gateway + agents + multi-provider | delegated (parallel worktree, trigger (a)) | in progress | |
| T5 | S2 S5 S6 | 5 Nutrition HITL + judgment day | pending | pending | |
| T6 | S2 S6 | 6 Movement | pending | pending | |
| T7 | S2 S6 | 7 Supplements + knowledge | pending | pending | |
| T8 | S2 S6 S7 | 8 iOS app | pending | pending | |
| T9 | S2 S6 | 9 OCR + reports | pending | pending | |
| T10 | S2 S6 S7 | 10 Hardening + UI fit audit | pending | pending | |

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
