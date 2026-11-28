import { describe, expect, it } from 'vitest';
import { z } from 'zod';
import {
  createAnthropicProvider,
  createGeminiProvider,
  createOpenAiProvider,
  createOpenRouterProvider,
  type FetchLike,
  type LlmProvider,
  ProviderError,
  type ProviderId,
  toAnthropicJsonSchema,
  toGeminiJsonSchema,
  toProviderJsonSchema,
} from '../../src/providers/index.ts';
import { type FixtureCase, ProbeSchema, providerFixture, recordingFetch } from '../fixtures/providers.ts';

const KEY = 'test-key-should-never-leak';

const FACTORIES: Readonly<Record<ProviderId, (fetch: FetchLike) => LlmProvider>> = {
  gemini: (fetch) =>
    createGeminiProvider({ apiKey: KEY, models: { base: 'gemini-flash-lite-latest', pro: 'gemini-flash-latest' }, fetch }),
  anthropic: (fetch) =>
    createAnthropicProvider({ apiKey: KEY, models: { base: 'claude-haiku-5-5', pro: 'claude-sonnet-5-5' }, fetch }),
  openai: (fetch) => createOpenAiProvider({ apiKey: KEY, models: { base: 'gpt-test-base', pro: 'gpt-test-pro' }, fetch }),
  openrouter: (fetch) =>
    createOpenRouterProvider({ apiKey: KEY, models: { base: 'vendor/model-base', pro: 'vendor/model-pro' }, fetch }),
};

const PROVIDERS = Object.keys(FACTORIES) as ProviderId[];

function probeRequest(overrides: { tier?: 'base' | 'pro'; temperature?: number; maxOutputTokens?: number } = {}) {
  return {
    tier: overrides.tier ?? 'base',
    system: 'SYSTEM-INSTRUCTIONS',
    messages: [
      { role: 'user', content: 'first' },
      { role: 'assistant', content: 'second' },
    ] as const,
    schema: ProbeSchema,
    schemaName: 'probe',
    ...(overrides.temperature === undefined ? {} : { temperature: overrides.temperature }),
    ...(overrides.maxOutputTokens === undefined ? {} : { maxOutputTokens: overrides.maxOutputTokens }),
  };
}

async function run(provider: ProviderId, fixtureCase: FixtureCase) {
  const { fetch, calls } = recordingFetch(providerFixture(provider, fixtureCase));
  const promise = FACTORIES[provider](fetch).generateStructured(probeRequest());
  return { promise, calls };
}

describe('gemini adapter', () => {
  it('posts generateContent with the key in a header and the JSON schema in generationConfig', async () => {
    const { fetch, calls } = recordingFetch(providerFixture('gemini', 'success'));
    const result = await FACTORIES.gemini(fetch).generateStructured(
      probeRequest({ temperature: 0.2, maxOutputTokens: 512 }),
    );

    expect(calls).toHaveLength(1);
    const [call] = calls;
    expect(call?.url).toBe(
      'https://generativelanguage.googleapis.com/v1beta/models/gemini-flash-lite-latest:generateContent',
    );
    expect(call?.headers).toMatchObject({ 'x-goog-api-key': KEY, 'content-type': 'application/json' });
    expect(call?.body).toStrictEqual({
      systemInstruction: { parts: [{ text: 'SYSTEM-INSTRUCTIONS' }] },
      contents: [
        { role: 'user', parts: [{ text: 'first' }] },
        { role: 'model', parts: [{ text: 'second' }] },
      ],
      generationConfig: {
        responseMimeType: 'application/json',
        responseJsonSchema: toGeminiJsonSchema(ProbeSchema),
        temperature: 0.2,
        maxOutputTokens: 512,
      },
    });
    expect(result).toStrictEqual({
      data: { answer: 'hola', score: 3 },
      provider: 'gemini',
      model: 'gemini-flash-lite-latest',
      usage: { inputTokens: 12, outputTokens: 7 },
    });
  });

  it('sends a schema without bounds, lengths, patterns or item counts, which Gemini serving rejects as too many states', () => {
    const schema = z.strictObject({
      n: z.int().min(1).max(10),
      tags: z.array(z.string().min(2).max(5).regex(/^[a-z]+$/)).min(1).max(3),
      kind: z.enum(['A', 'B']),
      inner: z.object({ x: z.number().gt(0) }),
    });
    expect(toGeminiJsonSchema(schema)).toStrictEqual({
      type: 'object',
      properties: {
        n: { type: 'integer' },
        tags: { type: 'array', items: { type: 'string' } },
        kind: { type: 'string', enum: ['A', 'B'] },
        inner: { type: 'object', properties: { x: { type: 'number' } }, required: ['x'], additionalProperties: false },
      },
      required: ['n', 'tags', 'kind', 'inner'],
      additionalProperties: false,
    });
  });

  it('keeps a property whose name is a dropped keyword', () => {
    const schema = z.strictObject({ minimum: z.int().min(0), pattern: z.string() });
    expect(Object.keys(toGeminiJsonSchema(schema).properties as object)).toStrictEqual(['minimum', 'pattern']);
  });

  it('adds the configured thinking level, and nothing when none is set', async () => {
    const { fetch, calls } = recordingFetch(providerFixture('gemini', 'success'));
    const models = { base: 'gemini-flash-lite-latest', pro: 'gemini-flash-latest' };
    await createGeminiProvider({ apiKey: KEY, models, fetch, thinkingLevel: 'low' }).generateStructured(probeRequest());
    expect(calls[0]?.body).toMatchObject({ generationConfig: { thinkingConfig: { thinkingLevel: 'low' } } });
    await createGeminiProvider({ apiKey: KEY, models, fetch }).generateStructured(probeRequest());
    expect((calls[1]?.body as { generationConfig: object }).generationConfig).not.toHaveProperty('thinkingConfig');
  });

  it('uses the pro model for the pro tier', async () => {
    const { fetch, calls } = recordingFetch(providerFixture('gemini', 'success'));
    await FACTORIES.gemini(fetch).generateStructured(probeRequest({ tier: 'pro' }));
    expect(calls[0]?.url).toContain('/models/gemini-flash-latest:generateContent');
  });
});

describe('anthropic adapter', () => {
  it('asks for JSON output constrained by output_config.format, never forcing a tool', async () => {
    const { fetch, calls } = recordingFetch(providerFixture('anthropic', 'success'));
    const result = await FACTORIES.anthropic(fetch).generateStructured(
      probeRequest({ temperature: 0.2, maxOutputTokens: 512 }),
    );

    const [call] = calls;
    expect(call?.url).toBe('https://api.anthropic.com/v1/messages');
    expect(call?.headers).toMatchObject({
      'x-api-key': KEY,
      'anthropic-version': '2026-10-21',
      'content-type': 'application/json',
    });
    expect(call?.body).toStrictEqual({
      model: 'claude-haiku-5-5',
      max_tokens: 512,
      system: 'SYSTEM-INSTRUCTIONS',
      messages: [
        { role: 'user', content: 'first' },
        { role: 'assistant', content: 'second' },
      ],
      output_config: {
        effort: 'low',
        format: { type: 'json_schema', schema: toAnthropicJsonSchema(ProbeSchema) },
      },
    });
    expect(result).toStrictEqual({
      data: { answer: 'hola', score: 3 },
      provider: 'anthropic',
      model: 'claude-haiku-5-5',
      usage: { inputTokens: 20, outputTokens: 9 },
    });
  });

  it('defaults max_tokens, uses the pro model for the pro tier and never sends sampling parameters', async () => {
    const { fetch, calls } = recordingFetch(providerFixture('anthropic', 'success'));
    await FACTORIES.anthropic(fetch).generateStructured(probeRequest({ tier: 'pro', temperature: 0.7 }));
    expect(calls[0]?.body).toMatchObject({ model: 'claude-sonnet-5-5', max_tokens: 4096 });
    expect(calls[0]?.body).not.toHaveProperty('temperature');
    expect(calls[0]?.body).not.toHaveProperty('tool_choice');
    expect(calls[0]?.body).not.toHaveProperty('tools');
  });

  it('sends a schema without the keywords structured outputs reject, and closes every object', () => {
    const schema = z.strictObject({
      n: z.int().min(1).max(10),
      tags: z.array(z.string().min(2).max(5).regex(/^[a-z]+$/)).max(3),
      inner: z.object({ x: z.number().gt(0) }),
    });
    expect(toAnthropicJsonSchema(schema)).toStrictEqual({
      type: 'object',
      properties: {
        n: { type: 'integer' },
        tags: { type: 'array', items: { type: 'string' } },
        inner: { type: 'object', properties: { x: { type: 'number' } }, required: ['x'], additionalProperties: false },
      },
      required: ['n', 'tags', 'inner'],
      additionalProperties: false,
    });
  });
});

describe.each([
  ['openai', 'https://api.openai.com/v1/chat/completions', 'max_completion_tokens', 'gpt-test-base-2026'],
  ['openrouter', 'https://openrouter.ai/api/v1/chat/completions', 'max_tokens', 'vendor/model-base'],
] as const)('%s adapter', (provider, url, tokenField, responseModel) => {
  it('posts chat completions with a strict json_schema response_format', async () => {
    const { fetch, calls } = recordingFetch(providerFixture(provider, 'success'));
    const result = await FACTORIES[provider](fetch).generateStructured(
      probeRequest({ temperature: 0.2, maxOutputTokens: 512 }),
    );

    const [call] = calls;
    expect(call?.url).toBe(url);
    expect(call?.headers).toMatchObject({ authorization: `Bearer ${KEY}`, 'content-type': 'application/json' });
    expect(call?.body).toStrictEqual({
      model: provider === 'openai' ? 'gpt-test-base' : 'vendor/model-base',
      messages: [
        { role: 'system', content: 'SYSTEM-INSTRUCTIONS' },
        { role: 'user', content: 'first' },
        { role: 'assistant', content: 'second' },
      ],
      response_format: {
        type: 'json_schema',
        json_schema: { name: 'probe', schema: toProviderJsonSchema(ProbeSchema), strict: true },
      },
      temperature: 0.2,
      [tokenField]: 512,
    });
    expect(result).toStrictEqual({
      data: { answer: 'hola', score: 3 },
      provider,
      model: responseModel,
      usage: { inputTokens: 15, outputTokens: 8 },
    });
  });

  it('turns strict mode off when the schema has optional properties', async () => {
    const { z } = await import('zod');
    const { fetch, calls } = recordingFetch(providerFixture(provider, 'success'));
    const schema = z.strictObject({ answer: z.string(), score: z.int(), note: z.string().optional() });
    await FACTORIES[provider](fetch).generateStructured({ ...probeRequest(), schema });
    expect(calls[0]?.body).toMatchObject({ response_format: { json_schema: { strict: false } } });
  });
});

describe.each(PROVIDERS)('%s adapter error mapping', (provider) => {
  it.each([
    ['rate_limited', 'rate_limited', true, 429],
    ['server_error', 'server_error', true, provider === 'openrouter' ? 502 : 500],
    ['unauthorized', 'auth', false, 401],
    ['malformed_json', 'invalid_output', true, undefined],
    ['schema_mismatch', 'invalid_output', true, undefined],
    ['refused', 'refused', false, undefined],
    ['truncated', 'invalid_output', true, undefined],
  ] as const)('maps %s to a typed %s error', async (fixtureCase, kind, retryable, status) => {
    const { promise } = await run(provider, fixtureCase);
    const error = await promise.catch((caught: unknown) => caught);
    expect(error).toBeInstanceOf(ProviderError);
    expect(error).toMatchObject({ provider, kind, retryable, status });
  });

  it('never echoes upstream error text', async () => {
    for (const fixtureCase of ['rate_limited', 'server_error', 'unauthorized', 'refused'] as const) {
      const { promise } = await run(provider, fixtureCase);
      const error = (await promise.catch((caught: unknown) => caught)) as Error;
      expect(error.message).not.toContain('UPSTREAM-DETAIL');
    }
  });

  it('keeps the API key out of the URL and the body', async () => {
    const { promise, calls } = await run(provider, 'success');
    await promise;
    expect(calls[0]?.url).not.toContain(KEY);
    expect(JSON.stringify(calls[0]?.body)).not.toContain(KEY);
  });

  it('forwards the abort signal to fetch', async () => {
    const { fetch, calls } = recordingFetch(providerFixture(provider, 'success'));
    const controller = new AbortController();
    await FACTORIES[provider](fetch).generateStructured({ ...probeRequest(), signal: controller.signal });
    expect(calls[0]?.signal).toBe(controller.signal);
  });
});

describe('transport failures', () => {
  it.each([
    ['a network error', new TypeError('fetch failed'), 'network', true],
    ['a timeout', new DOMException('timed out', 'TimeoutError'), 'timeout', true],
    ['a caller abort', new DOMException('aborted', 'AbortError'), 'aborted', false],
  ] as const)('maps %s to %s', async (_label, thrown, kind, retryable) => {
    const fetch: FetchLike = () => Promise.reject(thrown);
    const error = await FACTORIES.gemini(fetch)
      .generateStructured(probeRequest())
      .catch((caught: unknown) => caught);
    expect(error).toBeInstanceOf(ProviderError);
    expect(error).toMatchObject({ provider: 'gemini', kind, retryable });
  });

  it('maps a 200 response with a non-JSON body to a retryable server error', async () => {
    const fetch: FetchLike = () => Promise.resolve(new Response('<html>oops</html>', { status: 200 }));
    const error = await FACTORIES.openai(fetch)
      .generateStructured(probeRequest())
      .catch((caught: unknown) => caught);
    expect(error).toMatchObject({ kind: 'server_error', retryable: true });
  });

  it('maps other 4xx responses to a non-retryable bad_request', async () => {
    const { fetch } = recordingFetch({ status: 400, body: { error: { message: 'bad schema' } } });
    const error = await FACTORIES.anthropic(fetch)
      .generateStructured(probeRequest())
      .catch((caught: unknown) => caught);
    expect(error).toMatchObject({ kind: 'bad_request', retryable: false, status: 400 });
  });

  it('rejects schema names that providers cannot accept before any request', async () => {
    const { fetch, calls } = recordingFetch(providerFixture('gemini', 'success'));
    await expect(
      FACTORIES.gemini(fetch).generateStructured({ ...probeRequest(), schemaName: 'bad name!' }),
    ).rejects.toThrow(TypeError);
    expect(calls).toHaveLength(0);
  });
});
