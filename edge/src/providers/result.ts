import type { LlmUsage, ProviderId, StructuredResult } from './types.ts';

/** Assembles a result, omitting `usage` when the provider did not report it. */
export function structuredResult<T>(
  provider: ProviderId,
  data: T,
  model: string,
  usage: LlmUsage | undefined,
): StructuredResult<T> {
  return { data, provider, model, ...(usage === undefined ? {} : { usage }) };
}
