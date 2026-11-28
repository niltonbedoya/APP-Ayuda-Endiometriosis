import type { ZodType } from 'zod';
import { ProviderError, type ProviderErrorKind } from './errors.ts';
import type { FetchLike, ProviderId } from './types.ts';

export interface PostJsonRequest {
  readonly fetch: FetchLike;
  readonly provider: ProviderId;
  readonly url: string;
  readonly headers: Readonly<Record<string, string>>;
  readonly body: unknown;
  readonly signal: AbortSignal | undefined;
}

function statusKind(status: number): ProviderErrorKind {
  if (status === 401 || status === 403) return 'auth';
  if (status === 408) return 'timeout';
  if (status === 429) return 'rate_limited';
  if (status >= 500) return 'server_error';
  return 'bad_request';
}

function transportKind(error: unknown): ProviderErrorKind {
  if (error instanceof DOMException && error.name === 'TimeoutError') return 'timeout';
  if (error instanceof DOMException && error.name === 'AbortError') return 'aborted';
  return 'network';
}

/** POSTs JSON and returns the parsed JSON body, mapping every failure to a typed `ProviderError`. */
export async function postJson(request: PostJsonRequest): Promise<unknown> {
  let response: Response;
  try {
    response = await request.fetch(request.url, {
      method: 'POST',
      headers: { 'content-type': 'application/json', ...request.headers },
      body: JSON.stringify(request.body),
      ...(request.signal === undefined ? {} : { signal: request.signal }),
    });
  } catch (error) {
    throw new ProviderError(request.provider, transportKind(error));
  }
  if (!response.ok) {
    await response.body?.cancel();
    throw new ProviderError(request.provider, statusKind(response.status), response.status);
  }
  try {
    return await response.json();
  } catch {
    throw new ProviderError(request.provider, 'server_error', response.status);
  }
}

/** Validates the model output with its Zod contract; a mismatch is a typed error, never a substitute. */
export function parseOutput<T>(provider: ProviderId, value: unknown, schema: ZodType<T>): T {
  const parsed = schema.safeParse(value);
  if (!parsed.success) throw new ProviderError(provider, 'invalid_output');
  return parsed.data;
}

/** Parses model text as JSON, then validates it. */
export function parseJsonOutput<T>(provider: ProviderId, text: string, schema: ZodType<T>): T {
  let value: unknown;
  try {
    value = JSON.parse(text);
  } catch {
    throw new ProviderError(provider, 'invalid_output');
  }
  return parseOutput(provider, value, schema);
}

export function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

export function optionalNumber(value: unknown): number | undefined {
  return typeof value === 'number' && Number.isFinite(value) ? value : undefined;
}

/** Builds `{ inputTokens, outputTokens }` without undefined members, or undefined when neither is known. */
export function usageOf(
  input: unknown,
  output: unknown,
): { readonly inputTokens?: number; readonly outputTokens?: number } | undefined {
  const inputTokens = optionalNumber(input);
  const outputTokens = optionalNumber(output);
  if (inputTokens === undefined && outputTokens === undefined) return undefined;
  return {
    ...(inputTokens === undefined ? {} : { inputTokens }),
    ...(outputTokens === undefined ? {} : { outputTokens }),
  };
}
