import type { SpecialistAgent } from '../../src/agents/index.ts';
import type { AgentRequestType } from '../../src/core/contracts/index.ts';
import type { LlmProvider, StructuredRequest, StructuredResult } from '../../src/providers/index.ts';

export const FAKE_SYSTEM_PROMPT = 'FAKE-SPECIALIST-SYSTEM-PROMPT';

/** Typed test double for a Phase 5–7 specialist; production registers none yet. */
export function fakeSpecialist(requestType: AgentRequestType): SpecialistAgent {
  return {
    requestType,
    tier: 'pro',
    systemPrompt: FAKE_SYSTEM_PROMPT,
    buildInput: (context) => ({
      traffic_light_status: context.traffic_light_status,
      current_phase: context.request.current_phase ?? null,
      message: context.request.message ?? null,
    }),
  };
}

export interface FakeProvider extends LlmProvider {
  readonly requests: StructuredRequest<unknown>[];
}

/**
 * A provider that returns the given outputs in order without parsing them, so the auditor's own contract
 * check is exercised, or rejects when an output is an Error.
 */
export function fakeProvider(...outputs: Array<unknown>): FakeProvider {
  const requests: StructuredRequest<unknown>[] = [];
  return {
    id: 'fake',
    requests,
    generateStructured<T>(request: StructuredRequest<T>): Promise<StructuredResult<T>> {
      requests.push(request as StructuredRequest<unknown>);
      const output = outputs[Math.min(requests.length, outputs.length) - 1];
      if (output instanceof Error) return Promise.reject(output);
      return Promise.resolve({ data: output as T, provider: 'gemini', model: 'gemini-flash-latest' });
    },
  };
}
