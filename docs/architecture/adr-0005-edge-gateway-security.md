# ADR-0005: Edge gateway security and agent pipeline

> **Update (M1, 2026-11-29, [ADR-0009](adr-0009-wellness-positioning.md)).** The pipeline no longer runs triage, and there is no `EMERGENCY_REDIRECT` envelope: after sanitizing the message, the orchestrator goes straight to the specialist. Every response carries `wellness_notice: 'WELLNESS_V1'` (WEL-1). The rest of the pipeline is unchanged: the auditor, the retry and the fallbacks.

> **Update (M4, 2026-11-29).** The contracts are `WellnessState` and `WorkoutPlan` (modality `GENTLE` or `STRENGTH`), and the check-in carries `discomfort` and `flow_level`. SAF-3, SAF-4 and SAF-7 are now WEL-2, WEL-3 and WEL-5, with the same gates; the rules live in `docs/wellness/rules-v2.md`.
>
> **Update (M3, 2026-11-29).** `SUPPLEMENT_INFO`, the request `profile` and the `fitoterapista` agent are gone, and the auditor attaches no disclaimers (SAF-5 is retired). SAF-6 is widened into WEL-4: the auditor rejects any string that names a supplement or dosage form (`SUPPLEMENT_TERM`), a drug (`DRUG_TERM`) or a dose (`DOSE_LANGUAGE`, including `dosis` and amounts in mg, mcg, µg, UI or IU; g and ml stay allowed). The catalog gate no longer checks pregnancy.

- Status: accepted (2026-11-28)
- Related: ADR-0002 (LLM provider port), ADR-0003 (config and secrets), `docs/wellness/rules-v2.md` (it replaced `rules-v1` in M4)

## Context

The edge Worker is the only component that holds LLM keys and talks to providers. It receives health-adjacent data from anonymous native apps, so it must stop abuse, keep identity out of prompts (PRIV-2) and never let model output reach a user without the deterministic safety gate (SAF-1..7).

## Decision

### Request path

`POST /v1/agent`: Origin check → route/method → signing secret and both rate limiters present (else 503, fail closed) → bearer install token → rate limit per install id → rate limit per client IP → `application/json` only → body ≤ 128 KiB read (Content-Length and streamed bytes), then ≤ 32 KiB for every type but `NUTRITION_REPLACE` (the larger of the declared and the read size, checked before Zod): only a replace carries the whole current 7-day plan, about 85 KB for a deliberately heavy one, so no other route gets the larger, costlier prompt → strict Zod `AgentRequest` → pipeline, under an overall deadline per route that ends in the deterministic `PROVIDER_UNAVAILABLE` fallback instead of a client-side timeout: `AGENT_DEADLINE_MS` (30 s) for every route except the planner (`NUTRITION_PLAN`, `NUTRITION_REPLACE`), which gets `PLANNER_DEADLINE_MS` (120 s) and a per-call provider timeout of `PLANNER_CALL_TIMEOUT_MS` (60 s; other specialists keep the chain default of 25 s).

Why the planner gets more time: a planner call thinks first (thinking is always on for Anthropic 5.5 models and counts as output) and then writes a 6–10k-token 7-day plan, and the gateway does not stream, so the whole answer must arrive before the response is sent; that routinely takes longer than 30 s. Cloudflare Workers limit CPU time, not the wall time a request spends waiting on a subrequest, so waiting for the provider costs no extra CPU budget. The per-call timeout is 100 s: a slow Anthropic Sonnet plan with thinking can need 60–100 s, and cutting a call that would have succeeded wastes its tokens and returns a fallback. 100 s plus `PLANNER_MIN_ATTEMPT_MS` fits in 120 s, so a call that fails fast still leaves time for a retry, while a hung call leaves less than the minimum and goes straight to the fallback instead of starting a retry the deadline would cut. Every attempt is deadline-aware: its timeout is the smaller of the per-call timeout and the time left, and no retry (provider retry, next provider or audit retry) starts with less than a minimum left (`PLANNER_MIN_ATTEMPT_MS` = 20 s for the planner, which cannot write a 7-day plan in less; `DEFAULT_MIN_ATTEMPT_MS` = 5 s for the other specialists); the request goes straight to its safe fallback instead. The first attempt always starts. A slow first answer that the auditor rejects gets no audit retry either; if that turns out to matter in practice, the fix is streaming or a longer deadline. The app must allow at least 120 s for planner requests.

Pipeline: sanitize message → deterministic triage (`evaluateTriage`). `EMERGENCY_REDIRECT` returns the emergency envelope at once; no provider is even constructed (SAF-1). Then specialist lookup (no agent → 422 `unsupported_request_type`), server-side traffic light, one provider call, auditor. A rejection is retried once with the violation codes as data; a second rejection, an exhausted provider chain or a missing configuration returns a deterministic fallback notice (`AUDIT_REJECTED`, `INVALID_MODEL_OUTPUT`, `PROVIDER_UNAVAILABLE`); for `NUTRITION_REPLACE` the fallback also carries the request's current plan unchanged (grocery list recomputed), so a failed replacement changes nothing; the echoed plan passes the same contract and dose-language audit (SAF-6) as model output, and is left out when it fails, so the edge never re-serves dosing text it received. Raw model output is never returned (SAF-7).

### Identity and abuse

- `POST /v1/install` issues `base64url(installId:issuedAtSeconds).base64url(HMAC-SHA256(payload, INSTALL_SIGNING_SECRET))`, with a random UUID and no personal data. Since Phase 10 a token expires 30 days after issue; an issue time more than 5 minutes ahead of the gateway clock, or a token without one, is refused. Every refused token gets the same 401, and the apps install again once. Verification uses `crypto.subtle.verify` (constant time) and accepts only the canonical base64url encoding, so each token has one spelling. The endpoint is rate limited by client IP, used only as a transient key.
- Workers Rate Limiting bindings behind a `RateLimiter` port: `RATE_LIMITER` (30/60 s) keyed by install id, and `IP_RATE_LIMITER` (300/60 s) keyed by client IP for `/v1/install` and `/v1/agent`, so minting fresh tokens does not reset the budget. The per-IP limit is sized for shared NAT egress and for every app re-installing after a secret rotation.
- CORS is closed: any request with an `Origin` header and every preflight gets 403, and no `Access-Control-*` header is ever sent. Native apps send no Origin.
  - M6 exception: the static legal pages (`GET /legal`, `/legal/privacidad`, `/legal/terminos`) are served to a browser whatever its `Origin`, because they hold no data, set no cookie, run no script and send no CORS header. Preflights to them are still refused. Their CSP allows only their hashed inline style.

### Auditor (pure, `src/agents/auditor.ts`)

Zod contract → SAF-6 dose language on every string, after NFKC folding and removal of invisible characters (data-driven patterns in `safety-patterns.ts`, number words up to twelve, daily frequencies; weekly frequencies are ordinary meal and training advice) → per kind: SAF-3 `workoutViolations` against the server-computed traffic light; SAF-4 grocery list always recomputed with `consolidateGroceries` (an LLM list is discarded); SAF-5 disclaimer topics present in supplement fact sheets. The envelope also carries `safety.required_disclaimers` for every request type.

### Providers

Per-call timeout (capped by the time left before the request deadline), up to 2 retries per provider with exponential backoff and equal jitter for retryable failures (429, 5xx, timeout, network, invalid JSON/schema). Auth, other 4xx and refusals are never retried on the same provider; the chain moves to the next configured provider. A caller abort stops the chain, and no retry or next provider starts with less than the request's `minAttemptMs` left (it fails as a `timeout`).

## Threat model: OWASP Top 10 for LLM Applications (2025)

| Risk | Mitigation here | Residual |
|---|---|---|
| LLM01 Prompt injection | System prompts are static per specialist; user text is NFKC-normalized, stripped of control/format characters, capped at 1000 chars and sent only inside a JSON `<request>` block with `<`/`>` escaped; the preamble declares block content as data. Output can only take the contract shape, and the auditor gates it. | Models can still be steered inside allowed fields; the auditor catches the safety-relevant cases, not tone. |
| LLM02 Sensitive information disclosure | Strict request contract (no names, emails, birth dates, history); keys only in Worker secrets and headers; errors and logs carry codes, never upstream bodies or user text. | The free-text message may contain identity the user typed. |
| LLM03 Supply chain | No provider SDKs: plain `fetch` adapters; one runtime dependency (Zod); lockfile and pinned toolchain. | Provider-side model changes behind `*-latest` aliases (pin models via vars if needed). |
| LLM04 Data and model poisoning | No training or fine-tuning; no retrieval in this phase. | Phase 7 RAG needs its own content review. |
| LLM05 Improper output handling | Every output is Zod-parsed twice (adapter, auditor), recomputed where derivable (grocery list) and never rendered as markup by the edge. | Apps must still treat strings as plain text. |
| LLM06 Excessive agency | Models have no tools with side effects; structured output uses each provider's JSON Schema response format (Anthropic `output_config.format`), with no tool calls at all. | — |
| LLM07 System prompt leakage | Prompts contain no secrets; responses never echo prompts or provider errors. | Prompts are assumed public. |
| LLM08 Vector and embedding weaknesses | Not applicable yet (no embeddings at the edge). | Revisit in Phase 7. |
| LLM09 Misinformation | Deterministic triage first; auditor rules for dosing, workout load and disclaimers; informational copy; not a medical device. | Factual quality of free text is not machine-checked. |
| LLM10 Unbounded consumption | Install-id and IP rate limits on both routes, a 30 s gateway deadline (120 s for the planner) with deadline-aware attempts and no futile retries, a 32 KiB body cap (128 KiB only for `NUTRITION_REPLACE`), content bounds on the nutrition plan (meals, ingredients, tags, notes, grocery items, text lengths), 1000-char message cap, per-call timeout, bounded retries (≤ 3 attempts per provider, ≤ 2 audit attempts), output token caps per specialist (planner: 16k, sized so thinking on Anthropic 5.5 and Gemini models, which counts against the cap, does not truncate a 7-day plan). | Worst case per request is 2 audit attempts × providers × 3 calls; keep `LLM_FALLBACKS` short. |

## Consequences

- Specialists (Phases 5–7) only supply a static system prompt, a tier and a de-identified input builder; they cannot bypass sanitization, schemas or the auditor.
- Install tokens do not expire; rotating the signing secret revokes all of them. Per-token revocation would need storage and is deferred.
- The dose-language rule is deliberately conservative: free text that states amounts (`200 g`) is rejected and retried; quantities belong in structured fields.
