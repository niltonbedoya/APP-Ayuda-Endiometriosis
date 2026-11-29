# Edge gateway

Cloudflare Worker that holds the LLM keys and runs the agent pipeline. The native apps never see a key (PRIV-2).

```
POST /v1/install  →  anonymous install token
POST /v1/agent    →  specialist → auditor → AgentResponse envelope (wellness_notice WELLNESS_V1) (deadline 30 s; planner 120 s)
GET  /health
GET  /legal, /legal/privacidad, /legal/terminos  →  public es-ES HTML: privacy policy, terms and wellness disclaimer (v5)
```

Every `/v1/*` and `/health` request that carries an `Origin` header, and every preflight, is refused (403): the API is for the native apps only. The legal pages are the one exception to the Origin rule, because a browser opens them: they are static, set no cookie, run no script, load no external asset and send no CORS header. Their CSP is `default-src 'none'; style-src 'sha256-…'` (the hash of their one inline style), plus `base-uri`, `form-action` and `frame-ancestors` set to `'none'`; the other security headers are the API's. They answer only `GET`.

## Layout

| Path | What |
|---|---|
| `src/core/contracts/` | Zod contracts, exported as JSON Schema to `shared/contracts/schemas/` |
| `src/core/safety/` | Deterministic rules (rules-v2, workout catalog gate), mirrored by the Kotlin shared domain |
| `src/core/workout/` | The exercise catalog bundled from `shared/contracts/catalog/exercises.json`, validated at load |
| `src/http/` | Routing, install tokens, rate limiting, body limits, security headers |
| `src/legal/` | The privacy policy and the terms with the wellness disclaimer (`documents.ts`, the single source; scanned by the WEL-6 test), their HTML rendering and routes |
| `src/agents/` | Orchestrator, auditor (WEL-2..6, catalog gate, plan structure, menu consensus), specialist registry, nutrition planner (plan and replace mode), workout trainer (picks catalog ids and sets; the edge composes the plan), wellness-language patterns (`safety-patterns.ts`: WEL-4 and WEL-6), user-facing notices |
| `src/providers/` | `LlmProvider` port, Gemini / Anthropic / OpenAI / OpenRouter adapters, fallback chain |

Security design and threat model: `docs/architecture/adr-0005-edge-gateway-security.md`. Providers: ADR-0002.

## Configuration

Non-secret vars live in `wrangler.jsonc`. Secrets never go there.

| Name | Kind | Required | Meaning |
|---|---|---|---|
| `INSTALL_SIGNING_SECRET` | secret | yes | HMAC key for install tokens, at least 32 characters. Without it `/v1/*` answers 503. |
| `LLM_PROVIDER` | var | no | `gemini` (default), `anthropic`, `openai` or `openrouter` |
| `LLM_FALLBACKS` | var | no | Comma list tried in order on failure, e.g. `anthropic,openrouter` |
| `LLM_TIMEOUT_MS` | var | no | Per-call timeout, 1000–120000 (default 25000) |
| `GEMINI_API_KEY` | secret | for Gemini | Models default to `gemini-flash-lite-latest` / `gemini-flash-latest`; override with `GEMINI_MODEL_BASE` / `GEMINI_MODEL_PRO` |
| `ANTHROPIC_API_KEY` | secret | for Anthropic | Models default to `claude-haiku-5-5` / `claude-sonnet-5-5`; override with `ANTHROPIC_MODEL_BASE` / `ANTHROPIC_MODEL_PRO`. Uses structured outputs; `temperature` is not sent |
| `OPENAI_API_KEY` | secret | for OpenAI | `OPENAI_MODEL_BASE` and `OPENAI_MODEL_PRO` are required |
| `OPENROUTER_API_KEY` | secret | for OpenRouter | `OPENROUTER_MODEL_BASE` and `OPENROUTER_MODEL_PRO` are required |
| `RATE_LIMITER` | binding | yes | Workers Rate Limiting, 30 requests / 60 s per install id |
| `IP_RATE_LIMITER` | binding | yes | Workers Rate Limiting, 300 requests / 60 s per client IP (`/v1/install` and `/v1/agent`) |
| `LEGAL_CONTROLLER_NAME` | secret (or var) | for `/legal/*` | The data controller's name shown on the legal pages. Missing or blank: the legal pages answer 503 `not configured`. Never committed: it may be personal data |
| `LEGAL_CONTACT_EMAIL` | secret (or var) | for `/legal/*` | The contact address shown on the legal pages (as a `mailto:` link). Missing or blank: 503 `not configured` |

A provider is used only when its key is set; listed providers without a key are skipped. There is no Ollama adapter.

`GEMINI_THINKING_LEVEL` (`minimal`, `low`, `medium`, `high`; unset leaves the model default) sets Gemini's thinking level; `wrangler.jsonc` uses `low`. Gemini receives the schema without numeric bounds, lengths, patterns or item counts (`toGeminiJsonSchema`), because the full weekly-plan schema is otherwise refused as "too many states for serving". Zod and the auditor still enforce every constraint.

### Local development

Put the secrets in the git-ignored root `.env` (never commit or print it):

```dotenv
GEMINI_API_KEY=...
INSTALL_SIGNING_SECRET=...   # e.g. the output of: node -e "console.log(crypto.randomBytes(32).toString('base64url'))"
```

Then run `agent.cmd dev` (Windows) or `./agent.sh dev`, which starts `wrangler dev --env-file ../.env`.

### Production

The Worker answers on `marea.services-nba.com`, the host the release apps use by default ([ADR-0010](../docs/architecture/adr-0010-application-id-and-domain.md)). `endometriosis.services-nba.com` stays as a second custom-domain route in `wrangler.jsonc` until every installed build uses the new host. `workers.dev` is off. A deploy (`wrangler deploy`) creates the DNS record and certificate of a new route; it is a manual step, never run by CI.

```sh
npx wrangler secret put INSTALL_SIGNING_SECRET
npx wrangler secret put GEMINI_API_KEY
# optional: ANTHROPIC_API_KEY, OPENAI_API_KEY, OPENROUTER_API_KEY
npx wrangler secret put LEGAL_CONTROLLER_NAME   # the legal pages answer 503 until both are set
npx wrangler secret put LEGAL_CONTACT_EMAIL
```

The legal pages are public at `https://marea.services-nba.com/legal/privacidad` and `/legal/terminos`; the apps link to them from the consent screen. They show version `v5` and their effective date. A material change to them goes with a new consent version in `ConsentRules`.

An install token is `base64url(<install id>:<issued at, epoch seconds>).base64url(HMAC-SHA256)`. It expires 30 days after issue; an issue time more than 5 minutes ahead of the gateway clock, or a token without one, is refused. Every refused token gets the same 401, and the apps then call `/v1/install` again, once. Rotating `INSTALL_SIGNING_SECRET` invalidates every install token the same way.

## Commands

| Command | What it does |
|---|---|
| `npm run typecheck` | TypeScript, strict |
| `npm test` | Vitest; no test touches the network (adapters run against `tests/fixtures/providers/`) |
| `npm run export:schemas` | Regenerates `shared/contracts/schemas/*.schema.json` after a contract change |
| `npm run smoke:provider` | One live call to the configured provider with a tiny schema; prints only `{ provider, model, ok }`. Spends tokens: never run in CI. |
