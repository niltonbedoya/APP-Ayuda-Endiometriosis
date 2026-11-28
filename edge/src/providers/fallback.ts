import { ProviderError, ProviderExhaustedError, type ProviderFailure } from './errors.ts';
import type { LlmProvider, StructuredRequest, StructuredResult } from './types.ts';

export interface FallbackOptions {
  /** Retries per provider after the first attempt (default 2). */
  readonly maxRetries?: number;
  readonly baseDelayMs?: number;
  readonly maxDelayMs?: number;
  /** Per-call timeout (default 25 s); a request's own `timeoutMs` takes precedence. */
  readonly timeoutMs?: number;
  readonly random?: () => number;
  readonly sleep?: (ms: number) => Promise<void>;
  /** Injected for tests; defaults to `AbortSignal.timeout`. */
  readonly timeoutSignal?: (ms: number) => AbortSignal;
  /** Clock for a request's `deadlineAt`; defaults to `Date.now`. */
  readonly now?: () => number;
}

export const DEFAULT_TIMEOUT_MS = 25_000;

const defaultSleep = (ms: number): Promise<void> => new Promise((resolve) => setTimeout(resolve, ms));

/**
 * Tries each provider in order. A retryable failure (429, 5xx, timeout, network, invalid JSON/schema) is
 * retried on the same provider up to `maxRetries` times with exponential backoff and jitter. A
 * non-retryable failure (auth, other 4xx, refusal) is never retried on that provider: the chain moves to
 * the next one. A caller abort stops everything: no attempt starts once the caller's signal has aborted,
 * so retries never run past the caller's deadline. With `deadlineAt`, each attempt's timeout is the smaller
 * of the per-call timeout and the time left, and no attempt after the first (a retry or the next provider)
 * starts with less than `minAttemptMs` left: the chain fails with a `timeout` instead of a futile call.
 */
export class FallbackProvider implements LlmProvider {
  readonly id = 'fallback';
  readonly #providers: readonly LlmProvider[];
  readonly #maxRetries: number;
  readonly #baseDelayMs: number;
  readonly #maxDelayMs: number;
  readonly #timeoutMs: number;
  readonly #random: () => number;
  readonly #sleep: (ms: number) => Promise<void>;
  readonly #timeoutSignal: (ms: number) => AbortSignal;
  readonly #now: () => number;

  constructor(providers: readonly LlmProvider[], options: FallbackOptions = {}) {
    if (providers.length === 0) throw new TypeError('FallbackProvider needs at least one provider');
    this.#providers = providers;
    this.#maxRetries = options.maxRetries ?? 2;
    this.#baseDelayMs = options.baseDelayMs ?? 250;
    this.#maxDelayMs = options.maxDelayMs ?? 2_000;
    this.#timeoutMs = options.timeoutMs ?? DEFAULT_TIMEOUT_MS;
    this.#random = options.random ?? Math.random;
    this.#sleep = options.sleep ?? defaultSleep;
    this.#timeoutSignal = options.timeoutSignal ?? ((ms) => AbortSignal.timeout(ms));
    this.#now = options.now ?? (() => Date.now());
  }

  async generateStructured<T>(request: StructuredRequest<T>): Promise<StructuredResult<T>> {
    const failures: ProviderFailure[] = [];
    let started = false;
    for (const provider of this.#providers) {
      for (let attempt = 0; attempt <= this.#maxRetries; attempt += 1) {
        if (attempt > 0) await this.#sleep(this.#backoff(attempt - 1));
        if (request.signal?.aborted) {
          failures.push({ provider: provider.id, kind: 'aborted' });
          throw new ProviderError(provider.id, 'aborted');
        }
        const left = request.deadlineAt === undefined ? Number.POSITIVE_INFINITY : request.deadlineAt - this.#now();
        if (started && left < (request.minAttemptMs ?? 0)) {
          failures.push({ provider: provider.id, kind: 'timeout' });
          throw new ProviderExhaustedError(failures);
        }
        started = true;
        try {
          return await this.#attempt(provider, request, left);
        } catch (error) {
          if (!(error instanceof ProviderError)) throw error;
          failures.push({ provider: error.provider, kind: error.kind });
          if (error.kind === 'aborted') throw error;
          if (!error.retryable) break;
        }
      }
    }
    throw new ProviderExhaustedError(failures);
  }

  /** Equal jitter: a delay in [cap/2, cap] with cap = min(maxDelay, base * 2^retry). */
  #backoff(retry: number): number {
    const cap = Math.min(this.#maxDelayMs, this.#baseDelayMs * 2 ** retry);
    return cap / 2 + this.#random() * (cap / 2);
  }

  async #attempt<T>(provider: LlmProvider, request: StructuredRequest<T>, left: number): Promise<StructuredResult<T>> {
    const timeout = this.#timeoutSignal(Math.max(0, Math.min(request.timeoutMs ?? this.#timeoutMs, left)));
    const signal = request.signal === undefined ? timeout : AbortSignal.any([request.signal, timeout]);
    try {
      return await provider.generateStructured({ ...request, signal });
    } catch (error) {
      const id = error instanceof ProviderError ? error.provider : provider.id;
      if (request.signal?.aborted) throw new ProviderError(id, 'aborted');
      if (timeout.aborted) throw new ProviderError(id, 'timeout');
      throw error;
    }
  }
}
