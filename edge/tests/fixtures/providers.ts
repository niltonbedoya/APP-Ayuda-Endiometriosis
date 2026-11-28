import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { z } from 'zod';
import type { FetchLike, ProviderId } from '../../src/providers/index.ts';

export interface RecordedResponse {
  readonly status: number;
  readonly body: unknown;
}

export type FixtureCase =
  | 'success'
  | 'rate_limited'
  | 'server_error'
  | 'unauthorized'
  | 'malformed_json'
  | 'schema_mismatch'
  | 'refused'
  | 'truncated';

/** Recorded provider responses in `tests/fixtures/providers/<provider>.json`. */
export function providerFixture(provider: ProviderId, fixtureCase: FixtureCase): RecordedResponse {
  const file = resolve(import.meta.dirname, 'providers', `${provider}.json`);
  const cases = JSON.parse(readFileSync(file, 'utf8')) as Record<FixtureCase, RecordedResponse>;
  return cases[fixtureCase];
}

export interface RecordedCall {
  readonly url: string;
  readonly headers: Record<string, string>;
  readonly body: Record<string, unknown>;
  readonly signal: AbortSignal | null | undefined;
}

/** A fake `fetch` that records every request and replies with the given recorded responses in order. */
export function recordingFetch(...responses: RecordedResponse[]): { fetch: FetchLike; calls: RecordedCall[] } {
  const calls: RecordedCall[] = [];
  const fetch: FetchLike = async (url, init) => {
    calls.push({
      url,
      headers: Object.fromEntries(new Headers(init.headers).entries()),
      body: JSON.parse(String(init.body)) as Record<string, unknown>,
      signal: init.signal,
    });
    const next = responses[Math.min(calls.length, responses.length) - 1];
    if (next === undefined) throw new Error('no recorded response');
    return new Response(JSON.stringify(next.body), {
      status: next.status,
      headers: { 'content-type': 'application/json' },
    });
  };
  return { fetch, calls };
}

/** Tiny output schema shared by the adapter tests. */
export const ProbeSchema = z.strictObject({ answer: z.string(), score: z.int() });
