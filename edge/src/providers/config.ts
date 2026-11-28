import { ANTHROPIC_DEFAULT_MODELS, createAnthropicProvider } from './anthropic.ts';
import { ProviderConfigError } from './errors.ts';
import { FallbackProvider, type FallbackOptions } from './fallback.ts';
import { createGeminiProvider, GEMINI_DEFAULT_MODELS } from './gemini.ts';
import { createOpenAiProvider, createOpenRouterProvider } from './openai-compatible.ts';
import {
  type AdapterSettings,
  type FetchLike,
  GEMINI_THINKING_LEVELS,
  type GeminiThinkingLevel,
  type LlmProvider,
  PROVIDER_IDS,
  type ProviderId,
  type TierModels,
} from './types.ts';

/** LLM-related Worker vars and secrets. Every key is optional: a provider is enabled by its API key. */
export interface ProviderEnv {
  readonly LLM_PROVIDER?: string;
  readonly LLM_FALLBACKS?: string;
  readonly LLM_TIMEOUT_MS?: string;
  readonly GEMINI_API_KEY?: string;
  readonly GEMINI_MODEL_BASE?: string;
  readonly GEMINI_MODEL_PRO?: string;
  /** minimal | low | medium | high. Lower thinking makes the long planner call finish well inside its deadline. */
  readonly GEMINI_THINKING_LEVEL?: string;
  readonly ANTHROPIC_API_KEY?: string;
  readonly ANTHROPIC_MODEL_BASE?: string;
  readonly ANTHROPIC_MODEL_PRO?: string;
  readonly OPENAI_API_KEY?: string;
  readonly OPENAI_MODEL_BASE?: string;
  readonly OPENAI_MODEL_PRO?: string;
  readonly OPENROUTER_API_KEY?: string;
  readonly OPENROUTER_MODEL_BASE?: string;
  readonly OPENROUTER_MODEL_PRO?: string;
}

interface AdapterSpec {
  readonly prefix: 'GEMINI' | 'ANTHROPIC' | 'OPENAI' | 'OPENROUTER';
  /** Defaults only where the vendor publishes stable aliases; otherwise models are required. */
  readonly defaults: TierModels | undefined;
  readonly create: (settings: AdapterSettings) => LlmProvider;
}

const ADAPTERS: Readonly<Record<ProviderId, AdapterSpec>> = {
  gemini: { prefix: 'GEMINI', defaults: GEMINI_DEFAULT_MODELS, create: createGeminiProvider },
  anthropic: { prefix: 'ANTHROPIC', defaults: ANTHROPIC_DEFAULT_MODELS, create: createAnthropicProvider },
  openai: { prefix: 'OPENAI', defaults: undefined, create: createOpenAiProvider },
  openrouter: { prefix: 'OPENROUTER', defaults: undefined, create: createOpenRouterProvider },
};

export const DEFAULT_PROVIDER: ProviderId = 'gemini';

export interface ProviderSettings {
  readonly id: ProviderId;
  readonly apiKey: string;
  readonly models: TierModels;
}

export interface ProviderConfig {
  /** Primary first, then fallbacks, keeping only providers whose key is set. */
  readonly chain: readonly ProviderSettings[];
  /** Listed providers skipped because their key is not set. */
  readonly unavailable: readonly ProviderId[];
}

function setting(env: ProviderEnv, name: keyof ProviderEnv): string | undefined {
  const value = env[name]?.trim();
  return value === undefined || value === '' ? undefined : value;
}

function providerId(name: string): ProviderId {
  const id = name.trim().toLowerCase();
  if (!(PROVIDER_IDS as readonly string[]).includes(id)) {
    throw new ProviderConfigError('unknown_provider', `unknown LLM provider; expected one of ${PROVIDER_IDS.join(', ')}`);
  }
  return id as ProviderId;
}

function listedProviders(env: ProviderEnv): ProviderId[] {
  const primary = providerId(setting(env, 'LLM_PROVIDER') ?? DEFAULT_PROVIDER);
  const fallbacks = (setting(env, 'LLM_FALLBACKS') ?? '')
    .split(',')
    .filter((name) => name.trim() !== '')
    .map(providerId);
  return [...new Set([primary, ...fallbacks])];
}

function models(env: ProviderEnv, id: ProviderId): TierModels {
  const { prefix, defaults } = ADAPTERS[id];
  const base = setting(env, `${prefix}_MODEL_BASE`) ?? defaults?.base;
  const pro = setting(env, `${prefix}_MODEL_PRO`) ?? defaults?.pro;
  if (base === undefined || pro === undefined) {
    throw new ProviderConfigError('missing_model', `${prefix}_MODEL_BASE and ${prefix}_MODEL_PRO are required`, id);
  }
  return { base, pro };
}

/** Reads `LLM_PROVIDER` (default gemini), `LLM_FALLBACKS` and the per-provider keys and models. */
export function loadProviderConfig(env: ProviderEnv): ProviderConfig {
  const chain: ProviderSettings[] = [];
  const unavailable: ProviderId[] = [];
  for (const id of listedProviders(env)) {
    const apiKey = setting(env, `${ADAPTERS[id].prefix}_API_KEY`);
    if (apiKey === undefined) {
      unavailable.push(id);
      continue;
    }
    chain.push({ id, apiKey, models: models(env, id) });
  }
  if (chain.length === 0) {
    throw new ProviderConfigError('no_provider_available', 'no listed LLM provider has an API key set');
  }
  return { chain, unavailable };
}

function geminiThinkingLevel(env: ProviderEnv): GeminiThinkingLevel | undefined {
  const raw = setting(env, 'GEMINI_THINKING_LEVEL')?.toLowerCase();
  if (raw === undefined) return undefined;
  if (!(GEMINI_THINKING_LEVELS as readonly string[]).includes(raw)) {
    throw new ProviderConfigError(
      'invalid_setting',
      `GEMINI_THINKING_LEVEL must be one of ${GEMINI_THINKING_LEVELS.join(', ')}`,
      'gemini',
    );
  }
  return raw as GeminiThinkingLevel;
}

function timeoutMs(env: ProviderEnv): number | undefined {
  const raw = setting(env, 'LLM_TIMEOUT_MS');
  if (raw === undefined) return undefined;
  const value = Number(raw);
  if (!Number.isInteger(value) || value < 1_000 || value > 120_000) {
    throw new ProviderConfigError('invalid_setting', 'LLM_TIMEOUT_MS must be an integer between 1000 and 120000');
  }
  return value;
}

export interface ProviderDeps {
  readonly fetch: FetchLike;
  readonly retry?: FallbackOptions;
}

/** Builds the configured provider chain behind one `FallbackProvider`. Throws `ProviderConfigError`. */
export function createProviderFromEnv(env: ProviderEnv, deps: ProviderDeps): LlmProvider {
  const timeout = timeoutMs(env);
  const providers = loadProviderConfig(env).chain.map(({ id, apiKey, models: tierModels }) => {
    // Read only for Gemini, so a stray value never blocks a chain without it.
    const thinkingLevel = id === 'gemini' ? geminiThinkingLevel(env) : undefined;
    return ADAPTERS[id].create({
      apiKey,
      models: tierModels,
      fetch: deps.fetch,
      ...(thinkingLevel === undefined ? {} : { thinkingLevel }),
    });
  });
  return new FallbackProvider(providers, { ...(timeout === undefined ? {} : { timeoutMs: timeout }), ...deps.retry });
}
