import type { ZodType } from 'zod';

/** Adapters the gateway can use (ADR-0002). There is deliberately no Ollama adapter. */
export const PROVIDER_IDS = ['gemini', 'anthropic', 'openai', 'openrouter'] as const;
export type ProviderId = (typeof PROVIDER_IDS)[number];

/** `base`: routine, low latency. `pro`: analysis and planning. Each maps to a model per provider. */
export type LlmTier = 'base' | 'pro';

export interface TierModels {
  readonly base: string;
  readonly pro: string;
}

export interface LlmMessage {
  readonly role: 'user' | 'assistant';
  readonly content: string;
}

export interface StructuredRequest<T> {
  readonly tier: LlmTier;
  /** Static instructions. User text never goes here; it travels as delimited data in `messages`. */
  readonly system: string;
  readonly messages: readonly LlmMessage[];
  /** Output contract: always enforced with Zod after the provider answers. */
  readonly schema: ZodType<T>;
  /** Tool / schema name sent to the provider: `[A-Za-z0-9_-]{1,64}`. */
  readonly schemaName: string;
  readonly temperature?: number;
  readonly maxOutputTokens?: number;
  /** Per-call timeout for this request; overrides the chain's configured one (FallbackProvider). */
  readonly timeoutMs?: number;
  /** Absolute deadline (epoch ms, same clock as the chain's `now`): each attempt's timeout is capped by it. */
  readonly deadlineAt?: number;
  /** With `deadlineAt`: no retry or next provider starts when less than this is left. */
  readonly minAttemptMs?: number;
  readonly signal?: AbortSignal;
}

export interface LlmUsage {
  readonly inputTokens?: number;
  readonly outputTokens?: number;
}

/** Every result reports which provider and model produced it, for telemetry. */
export interface StructuredResult<T> {
  readonly data: T;
  readonly provider: ProviderId;
  readonly model: string;
  readonly usage?: LlmUsage;
}

/** The port the agent pipeline depends on. */
export interface LlmProvider {
  readonly id: string;
  generateStructured<T>(request: StructuredRequest<T>): Promise<StructuredResult<T>>;
}

/** The subset of `fetch` adapters use; injected so tests never touch the network. */
export type FetchLike = (url: string, init: RequestInit) => Promise<Response>;

export interface AdapterSettings {
  readonly apiKey: string;
  readonly models: TierModels;
  readonly fetch: FetchLike;
  /** Gemini only: `generationConfig.thinkingConfig.thinkingLevel`; unset leaves the model default. */
  readonly thinkingLevel?: GeminiThinkingLevel;
}

export const GEMINI_THINKING_LEVELS = ['minimal', 'low', 'medium', 'high'] as const;
export type GeminiThinkingLevel = (typeof GEMINI_THINKING_LEVELS)[number];
