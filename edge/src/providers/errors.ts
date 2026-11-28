import type { ProviderId } from './types.ts';

/** Adapter ids, or another `LlmProvider.id` such as a test double. */
type ProviderName = ProviderId | (string & {});

export type ProviderErrorKind =
  | 'rate_limited'
  | 'server_error'
  | 'timeout'
  | 'network'
  | 'invalid_output'
  | 'auth'
  | 'bad_request'
  | 'refused'
  | 'aborted';

const RETRYABLE: ReadonlySet<ProviderErrorKind> = new Set([
  'rate_limited',
  'server_error',
  'timeout',
  'network',
  'invalid_output',
]);

/**
 * A failed provider call. The message holds only the provider, the kind and the HTTP status: upstream
 * bodies can echo prompts or keys, so they are never copied into errors, logs or responses.
 */
export class ProviderError extends Error {
  override readonly name = 'ProviderError';
  readonly provider: ProviderName;
  readonly kind: ProviderErrorKind;
  readonly status: number | undefined;
  readonly retryable: boolean;

  constructor(provider: ProviderName, kind: ProviderErrorKind, status?: number) {
    super(`${provider} request failed: ${kind}${status === undefined ? '' : ` (HTTP ${status})`}`);
    this.provider = provider;
    this.kind = kind;
    this.status = status;
    this.retryable = RETRYABLE.has(kind);
  }
}

export interface ProviderFailure {
  readonly provider: ProviderName;
  readonly kind: ProviderErrorKind;
}

/** Every provider in the chain failed; `failures` lists each attempt in order. */
export class ProviderExhaustedError extends Error {
  override readonly name = 'ProviderExhaustedError';
  readonly failures: readonly ProviderFailure[];
  readonly lastKind: ProviderErrorKind;

  constructor(failures: readonly ProviderFailure[]) {
    const last = failures.at(-1);
    if (last === undefined) throw new TypeError('ProviderExhaustedError needs at least one failure');
    super(`all LLM providers failed (${failures.length} attempts, last: ${last.kind})`);
    this.failures = failures;
    this.lastKind = last.kind;
  }
}

export type ProviderConfigErrorCode =
  | 'unknown_provider'
  | 'missing_model'
  | 'no_provider_available'
  | 'invalid_setting';

/** Invalid LLM configuration. Messages name variables, never their values. */
export class ProviderConfigError extends Error {
  override readonly name = 'ProviderConfigError';
  readonly code: ProviderConfigErrorCode;
  readonly provider: ProviderId | undefined;

  constructor(code: ProviderConfigErrorCode, message: string, provider?: ProviderId) {
    super(message);
    this.code = code;
    this.provider = provider;
  }
}
