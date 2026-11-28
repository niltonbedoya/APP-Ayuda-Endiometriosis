import { describe, expect, it, vi } from 'vitest';
import { createSpecialistRegistry, runAgentPipeline } from '../../src/agents/index.ts';
import { type AgentRequest, AgentRequestSchema, AgentResponseSchema } from '../../src/core/contracts/index.ts';
import { evaluateTriage } from '../../src/core/safety/index.ts';
import { fakeProvider, fakeSpecialist } from '../fixtures/agents.ts';
import { checkIn } from '../fixtures/contracts.ts';
import { triageCases } from '../fixtures/vectors.ts';

const emergencyVectors = triageCases.filter((vector) => vector.expected.status === 'EMERGENCY_REDIRECT');

describe('SAF-1 pipeline short-circuit', () => {
  it('has emergency vectors to replay', () => {
    expect(emergencyVectors.length).toBeGreaterThan(0);
  });

  it.each(emergencyVectors)('$name: answers with the emergency envelope and zero LLM calls', async ({ input }) => {
    const provider = fakeProvider(new Error('must not be called'));
    const providerFactory = vi.fn(() => provider);
    const request: AgentRequest = AgentRequestSchema.parse({ type: 'NUTRITION_PLAN', ...(input as object) });

    const outcome = await runAgentPipeline(request, {
      registry: createSpecialistRegistry([fakeSpecialist('NUTRITION_PLAN')]),
      provider: providerFactory,
    });

    expect(providerFactory).not.toHaveBeenCalled();
    expect(provider.requests).toHaveLength(0);
    expect(outcome.kind).toBe('response');
    if (outcome.kind !== 'response') return;
    expect(AgentResponseSchema.parse(outcome.response)).toStrictEqual(outcome.response);
    expect(outcome.response).toMatchObject({
      outcome: 'EMERGENCY_REDIRECT',
      safety: evaluateTriage(request),
      notice: { code: 'EMERGENCY_REDIRECT' },
    });
    expect(outcome.response).not.toHaveProperty('result');
  });

  it('runs triage before checking whether the request type has an agent', async () => {
    const providerFactory = vi.fn(() => fakeProvider());
    const outcome = await runAgentPipeline(
      { type: 'SUPPLEMENT_INFO', checkin: checkIn, message: 'Esta mañana me desmayé en el trabajo' },
      { registry: createSpecialistRegistry([]), provider: providerFactory },
    );
    expect(outcome).toMatchObject({ kind: 'response', response: { outcome: 'EMERGENCY_REDIRECT' } });
    expect(providerFactory).not.toHaveBeenCalled();
  });

  it('detects a red flag hidden with zero-width characters after sanitization', async () => {
    const providerFactory = vi.fn(() => fakeProvider());
    const outcome = await runAgentPipeline(
      { type: 'NUTRITION_PLAN', checkin: checkIn, message: 'tengo fie​bre' },
      { registry: createSpecialistRegistry([fakeSpecialist('NUTRITION_PLAN')]), provider: providerFactory },
    );
    expect(outcome).toMatchObject({ response: { outcome: 'EMERGENCY_REDIRECT', safety: { emergency_reasons: ['FEVER'] } } });
    expect(providerFactory).not.toHaveBeenCalled();
  });
});
