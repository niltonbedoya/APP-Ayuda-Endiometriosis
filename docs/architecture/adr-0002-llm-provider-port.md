# ADR-0002: LLM provider port — Gemini by default, pluggable alternatives

- Status: accepted (2026-11-28)
- Supersedes: the Llama 3.x / Ollama base tier in the bootstrap spec.

## Context

The owner removed Ollama from the stack, chose Google Gemini as the provider with a configured key, and asked to keep the door open for Anthropic (Claude), OpenAI and OpenRouter keys.

## Decision

- The edge gateway defines one port, `LlmProvider` (`generateStructured(request) → result`), and the agent pipeline depends only on it.
- Adapters: `gemini` (default, implemented and tested first), `anthropic`, `openai`, `openrouter` (OpenAI-compatible). Each adapter is enabled by setting its secret: `GEMINI_API_KEY`, `ANTHROPIC_API_KEY`, `OPENAI_API_KEY`, `OPENROUTER_API_KEY`.
- Selection: `LLM_PROVIDER` picks the primary; `LLM_FALLBACKS` (comma separated) lists providers tried in order when the primary fails. Model names come from configuration (`*_MODEL_BASE`, `*_MODEL_PRO`), never hardcoded in agents.
- Tiers: `base` (routine, low latency) and `pro` (analysis, planning, tool calling) map to models per provider.
- Every response reports `{ provider, model }` for telemetry. Every structured output is validated with Zod and passes the auditor; a provider failure falls back to the next provider or to a deterministic safe response, never to silent mock content.
- Keys live only as Worker secrets (`wrangler secret put`) or in the git-ignored root `.env` for local dev. They are sent in headers, never in URLs.
- No Ollama adapter.

## Consequences

- Switching or adding a provider is configuration plus one adapter, with no change to agents.
- Contract tests run every adapter against recorded fixtures; no test touches the network.
