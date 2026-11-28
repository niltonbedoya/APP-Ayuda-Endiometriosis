import { describe, expect, it } from 'vitest';
import {
  createProviderFromEnv,
  loadProviderConfig,
  ProviderConfigError,
  type ProviderEnv,
} from '../../src/providers/index.ts';
import { ProbeSchema, providerFixture, recordingFetch } from '../fixtures/providers.ts';

function configError(env: ProviderEnv): ProviderConfigError {
  try {
    loadProviderConfig(env);
  } catch (error) {
    if (error instanceof ProviderConfigError) return error;
    throw error;
  }
  throw new Error('expected a ProviderConfigError');
}

describe('loadProviderConfig', () => {
  it('defaults to gemini with the latest flash-lite (base) and flash (pro) aliases', () => {
    expect(loadProviderConfig({ GEMINI_API_KEY: 'g' }).chain).toStrictEqual([
      { id: 'gemini', apiKey: 'g', models: { base: 'gemini-flash-lite-latest', pro: 'gemini-flash-latest' } },
    ]);
  });

  it('lets GEMINI_MODEL_BASE and GEMINI_MODEL_PRO override the defaults', () => {
    const config = loadProviderConfig({ GEMINI_API_KEY: 'g', GEMINI_MODEL_BASE: 'b-model', GEMINI_MODEL_PRO: 'p-model' });
    expect(config.chain[0]?.models).toStrictEqual({ base: 'b-model', pro: 'p-model' });
  });

  it('uses the anthropic defaults when selected', () => {
    const config = loadProviderConfig({ LLM_PROVIDER: 'anthropic', ANTHROPIC_API_KEY: 'a' });
    expect(config.chain[0]?.models).toStrictEqual({ base: 'claude-haiku-5-5', pro: 'claude-sonnet-5-5' });
  });

  it.each(['openai', 'openrouter'] as const)('requires explicit models for %s', (provider) => {
    const prefix = provider.toUpperCase();
    const error = configError({ LLM_PROVIDER: provider, [`${prefix}_API_KEY`]: 'k' });
    expect(error).toMatchObject({ code: 'missing_model', provider });
    const config = loadProviderConfig({
      LLM_PROVIDER: provider,
      [`${prefix}_API_KEY`]: 'k',
      [`${prefix}_MODEL_BASE`]: 'm-base',
      [`${prefix}_MODEL_PRO`]: 'm-pro',
    });
    expect(config.chain[0]).toStrictEqual({ id: provider, apiKey: 'k', models: { base: 'm-base', pro: 'm-pro' } });
  });

  it.each(['ollama', 'llama', 'Gemini-Pro'])('rejects the unknown provider %j', (name) => {
    expect(configError({ LLM_PROVIDER: name, GEMINI_API_KEY: 'g' })).toMatchObject({ code: 'unknown_provider' });
  });

  it('rejects unknown fallbacks', () => {
    expect(configError({ GEMINI_API_KEY: 'g', LLM_FALLBACKS: 'anthropic,ollama' })).toMatchObject({
      code: 'unknown_provider',
    });
  });

  it('orders fallbacks after the primary, trimming, deduplicating and skipping providers without a key', () => {
    const config = loadProviderConfig({
      LLM_PROVIDER: ' Gemini ',
      LLM_FALLBACKS: ' openrouter, anthropic ,,gemini,openrouter, openai',
      GEMINI_API_KEY: 'g',
      ANTHROPIC_API_KEY: 'a',
      OPENROUTER_API_KEY: 'r',
      OPENROUTER_MODEL_BASE: 'r-base',
      OPENROUTER_MODEL_PRO: 'r-pro',
    });
    expect(config.chain.map((settings) => settings.id)).toStrictEqual(['gemini', 'openrouter', 'anthropic']);
    expect(config.unavailable).toStrictEqual(['openai']);
  });

  it('treats a blank key as not set and falls through to the next available provider', () => {
    const config = loadProviderConfig({ GEMINI_API_KEY: '  ', LLM_FALLBACKS: 'anthropic', ANTHROPIC_API_KEY: 'a' });
    expect(config.chain.map((settings) => settings.id)).toStrictEqual(['anthropic']);
    expect(config.unavailable).toStrictEqual(['gemini']);
  });

  it('fails when no listed provider has a key', () => {
    expect(configError({ LLM_FALLBACKS: 'anthropic' })).toMatchObject({ code: 'no_provider_available' });
  });

  it('never puts a key value in a config error message', () => {
    const error = configError({ LLM_PROVIDER: 'openai', OPENAI_API_KEY: 'sk-secret-value' });
    expect(error.message).not.toContain('sk-secret-value');
  });
});

describe('createProviderFromEnv', () => {
  it('builds the configured chain and reports the serving provider and model', async () => {
    const { fetch, calls } = recordingFetch(providerFixture('gemini', 'success'));
    const provider = createProviderFromEnv({ GEMINI_API_KEY: 'g' }, { fetch });
    const result = await provider.generateStructured({
      tier: 'base',
      system: 's',
      messages: [{ role: 'user', content: 'u' }],
      schema: ProbeSchema,
      schemaName: 'probe',
    });
    expect(result).toMatchObject({ provider: 'gemini', model: 'gemini-flash-lite-latest' });
    expect(calls[0]?.headers['x-goog-api-key']).toBe('g');
  });

  it('sends GEMINI_THINKING_LEVEL as the Gemini thinking level', async () => {
    const { fetch, calls } = recordingFetch(providerFixture('gemini', 'success'));
    const provider = createProviderFromEnv({ GEMINI_API_KEY: 'g', GEMINI_THINKING_LEVEL: 'LOW' }, { fetch });
    await provider.generateStructured({
      tier: 'pro',
      system: 's',
      messages: [{ role: 'user', content: 'u' }],
      schema: ProbeSchema,
      schemaName: 'probe',
    });
    expect(calls[0]?.body).toMatchObject({ generationConfig: { thinkingConfig: { thinkingLevel: 'low' } } });
  });

  it('rejects an unknown GEMINI_THINKING_LEVEL', () => {
    expect(() =>
      createProviderFromEnv({ GEMINI_API_KEY: 'g', GEMINI_THINKING_LEVEL: 'turbo' }, { fetch: () => Promise.reject() }),
    ).toThrow(ProviderConfigError);
  });

  it('ignores GEMINI_THINKING_LEVEL when Gemini is not in the chain', () => {
    expect(() =>
      createProviderFromEnv(
        { LLM_PROVIDER: 'anthropic', ANTHROPIC_API_KEY: 'a', GEMINI_THINKING_LEVEL: 'turbo' },
        { fetch: () => Promise.reject() },
      ),
    ).not.toThrow();
  });

  it('rejects an invalid LLM_TIMEOUT_MS', () => {
    expect(() =>
      createProviderFromEnv({ GEMINI_API_KEY: 'g', LLM_TIMEOUT_MS: 'soon' }, { fetch: () => Promise.reject() }),
    ).toThrow(ProviderConfigError);
  });
});
