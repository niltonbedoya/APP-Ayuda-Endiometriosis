import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  FallbackProvider,
  type FallbackOptions,
  type LlmProvider,
  ProviderError,
  type ProviderErrorKind,
  ProviderExhaustedError,
  type ProviderId,
  type StructuredRequest,
  type StructuredResult,
} from '../../src/providers/index.ts';
import { ProbeSchema } from '../fixtures/providers.ts';

type Step = 'ok' | 'hang' | ProviderErrorKind;

interface ScriptedProvider extends LlmProvider {
  readonly signals: AbortSignal[];
  readonly calls: () => number;
}

/** A provider that plays a script of outcomes; `hang` waits until its signal aborts. */
function scripted(id: ProviderId, ...steps: Step[]): ScriptedProvider {
  const signals: AbortSignal[] = [];
  let index = 0;
  return {
    id,
    signals,
    calls: () => index,
    generateStructured<T>(request: StructuredRequest<T>): Promise<StructuredResult<T>> {
      const step = steps[Math.min(index, steps.length - 1)] ?? 'ok';
      index += 1;
      if (request.signal) signals.push(request.signal);
      if (step === 'ok') {
        return Promise.resolve({ data: request.schema.parse({ answer: id, score: index }), provider: id, model: `${id}-m` });
      }
      if (step === 'hang') {
        return new Promise((_resolve, reject) => {
          request.signal?.addEventListener('abort', () => reject(request.signal?.reason), { once: true });
        });
      }
      return Promise.reject(new ProviderError(id, step, step === 'rate_limited' ? 429 : undefined));
    },
  };
}

const request = {
  tier: 'base',
  system: 's',
  messages: [{ role: 'user', content: 'u' }],
  schema: ProbeSchema,
  schemaName: 'probe',
} as const;

/** Timeout signals driven by the (fake) global timers. */
function fakeTimeoutSignal(ms: number): AbortSignal {
  const controller = new AbortController();
  setTimeout(() => controller.abort(new DOMException('timed out', 'TimeoutError')), ms);
  return controller.signal;
}

const options: FallbackOptions = { random: () => 0, timeoutSignal: fakeTimeoutSignal, timeoutMs: 1_000 };

describe('FallbackProvider', () => {
  beforeEach(() => {
    vi.useFakeTimers();
  });
  afterEach(() => {
    vi.useRealTimers();
  });

  it('returns the primary result on the first success', async () => {
    const primary = scripted('gemini', 'ok');
    const result = await new FallbackProvider([primary], options).generateStructured(request);
    expect(result).toStrictEqual({ data: { answer: 'gemini', score: 1 }, provider: 'gemini', model: 'gemini-m' });
    expect(primary.calls()).toBe(1);
  });

  it('retries a retryable error at most twice with exponential backoff and jitter', async () => {
    const primary = scripted('gemini', 'rate_limited', 'server_error', 'ok');
    const settled = vi.fn();
    const promise = new FallbackProvider([primary], options).generateStructured(request).then(settled);

    await vi.advanceTimersByTimeAsync(124);
    expect(primary.calls()).toBe(1);
    await vi.advanceTimersByTimeAsync(1);
    expect(primary.calls()).toBe(2);
    await vi.advanceTimersByTimeAsync(249);
    expect(primary.calls()).toBe(2);
    await vi.advanceTimersByTimeAsync(1);
    await promise;
    expect(primary.calls()).toBe(3);
    expect(settled).toHaveBeenCalledWith(expect.objectContaining({ provider: 'gemini' }));
  });

  it('caps the backoff delay and applies jitter within [cap/2, cap]', async () => {
    const primary = scripted('gemini', 'server_error', 'ok');
    const promise = new FallbackProvider([primary], {
      ...options,
      random: () => 0.999,
      baseDelayMs: 10_000,
      maxDelayMs: 2_000,
    }).generateStructured(request);
    await vi.advanceTimersByTimeAsync(1_997);
    expect(primary.calls()).toBe(1);
    await vi.advanceTimersByTimeAsync(2);
    await promise;
    expect(primary.calls()).toBe(2);
  });

  it('moves to the next provider once the retries are exhausted', async () => {
    const primary = scripted('gemini', 'server_error');
    const fallback = scripted('anthropic', 'ok');
    const promise = new FallbackProvider([primary, fallback], options).generateStructured(request);
    await vi.runAllTimersAsync();
    const result = await promise;
    expect(primary.calls()).toBe(3);
    expect(fallback.calls()).toBe(1);
    expect(result).toMatchObject({ provider: 'anthropic', model: 'anthropic-m' });
  });

  it.each(['auth', 'bad_request', 'refused'] as const)(
    'never retries a %s error on the same provider but still tries the next one',
    async (kind) => {
      const primary = scripted('gemini', kind);
      const fallback = scripted('openrouter', 'ok');
      const result = await new FallbackProvider([primary, fallback], options).generateStructured(request);
      expect(primary.calls()).toBe(1);
      expect(result.provider).toBe('openrouter');
    },
  );

  it('stops everything when the caller aborts', async () => {
    const primary = scripted('gemini', 'aborted');
    const fallback = scripted('anthropic', 'ok');
    const error = await new FallbackProvider([primary, fallback], options)
      .generateStructured(request)
      .catch((caught: unknown) => caught);
    expect(error).toMatchObject({ kind: 'aborted' });
    expect(fallback.calls()).toBe(0);
  });

  it('times out a hanging call, classifies it as timeout and retries', async () => {
    const primary = scripted('gemini', 'hang', 'ok');
    const promise = new FallbackProvider([primary], options).generateStructured(request);
    await vi.advanceTimersByTimeAsync(1_000);
    expect(primary.signals[0]?.aborted).toBe(true);
    await vi.runAllTimersAsync();
    await expect(promise).resolves.toMatchObject({ provider: 'gemini' });
    expect(primary.calls()).toBe(2);
  });

  it('propagates the caller signal to every attempt', async () => {
    const controller = new AbortController();
    const primary = scripted('gemini', 'hang');
    const promise = new FallbackProvider([primary], options)
      .generateStructured({ ...request, signal: controller.signal })
      .catch((caught: unknown) => caught);
    controller.abort(new DOMException('client left', 'AbortError'));
    const error = await promise;
    expect(error).toBeInstanceOf(ProviderError);
    expect(error).toMatchObject({ kind: 'aborted', provider: 'gemini' });
    expect(primary.calls()).toBe(1);
  });

  it('throws a typed exhausted error listing every failure', async () => {
    const primary = scripted('gemini', 'invalid_output');
    const fallback = scripted('anthropic', 'auth');
    const promise = new FallbackProvider([primary, fallback], options)
      .generateStructured(request)
      .catch((caught: unknown) => caught);
    await vi.runAllTimersAsync();
    const error = await promise;
    expect(error).toBeInstanceOf(ProviderExhaustedError);
    expect(error).toMatchObject({
      lastKind: 'auth',
      failures: [
        { provider: 'gemini', kind: 'invalid_output' },
        { provider: 'gemini', kind: 'invalid_output' },
        { provider: 'gemini', kind: 'invalid_output' },
        { provider: 'anthropic', kind: 'auth' },
      ],
    });
  });

  it('uses the per-request timeout instead of the configured one', async () => {
    const primary = scripted('gemini', 'hang', 'ok');
    const promise = new FallbackProvider([primary], options).generateStructured({ ...request, timeoutMs: 5_000 });
    await vi.advanceTimersByTimeAsync(4_999);
    expect(primary.signals[0]?.aborted).toBe(false);
    await vi.advanceTimersByTimeAsync(1);
    expect(primary.signals[0]?.aborted).toBe(true);
    await vi.runAllTimersAsync();
    await expect(promise).resolves.toMatchObject({ provider: 'gemini' });
  });

  it('starts no attempt after the caller aborts during the backoff', async () => {
    const primary = scripted('gemini', 'server_error', 'ok');
    const controller = new AbortController();
    const promise = new FallbackProvider([primary], options)
      .generateStructured({ ...request, signal: controller.signal })
      .catch((caught: unknown) => caught);
    await vi.advanceTimersByTimeAsync(0);
    expect(primary.calls()).toBe(1);
    controller.abort();
    await vi.runAllTimersAsync();
    expect(await promise).toMatchObject({ kind: 'aborted' });
    expect(primary.calls()).toBe(1);
  });

  it('caps each attempt timeout at the time left before the deadline', async () => {
    const primary = scripted('gemini', 'hang', 'ok');
    const timeouts: number[] = [];
    const chain = new FallbackProvider([primary], { ...options, timeoutSignal: (ms) => (timeouts.push(ms), fakeTimeoutSignal(ms)) });
    const promise = chain.generateStructured({ ...request, timeoutMs: 5_000, deadlineAt: Date.now() + 8_000, minAttemptMs: 1_000 });
    await vi.runAllTimersAsync();
    await expect(promise).resolves.toMatchObject({ provider: 'gemini' });
    // 8 s - 5 s - 125 ms backoff = 2875 ms left for the retry.
    expect(timeouts).toStrictEqual([5_000, 2_875]);
  });

  it('starts no retry, and moves to no other provider, when less than the minimum is left', async () => {
    const primary = scripted('gemini', 'hang', 'ok');
    const fallback = scripted('anthropic', 'ok');
    const promise = new FallbackProvider([primary, fallback], options)
      .generateStructured({ ...request, timeoutMs: 5_000, deadlineAt: Date.now() + 6_000, minAttemptMs: 1_000 })
      .catch((caught: unknown) => caught);
    await vi.runAllTimersAsync();
    const error = await promise;
    expect(error).toBeInstanceOf(ProviderExhaustedError);
    expect(error).toMatchObject({ lastKind: 'timeout' });
    expect(primary.calls()).toBe(1);
    expect(fallback.calls()).toBe(0);
  });

  it('always starts the first attempt, with the time left as its timeout', async () => {
    const primary = scripted('gemini', 'ok');
    const timeouts: number[] = [];
    const chain = new FallbackProvider([primary], { ...options, timeoutSignal: (ms) => (timeouts.push(ms), fakeTimeoutSignal(ms)) });
    await chain.generateStructured({ ...request, deadlineAt: Date.now() + 300, minAttemptMs: 1_000 });
    expect(timeouts).toStrictEqual([300]);
  });

  it('rejects an empty provider list', () => {
    expect(() => new FallbackProvider([], options)).toThrow(TypeError);
  });
});
