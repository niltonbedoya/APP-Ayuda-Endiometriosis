import { describe, expect, it, vi } from 'vitest';
import { createSpecialistRegistry, PRODUCTION_SPECIALISTS, runAgentPipeline } from '../../src/agents/index.ts';
import { type AgentRequest, AgentRequestSchema, AgentResponseSchema } from '../../src/core/contracts/index.ts';
import { evaluateTriage } from '../../src/core/safety/index.ts';
import { fakeProvider, fakeSpecialist } from '../fixtures/agents.ts';
import { checkIn } from '../fixtures/contracts.ts';
import { currentPlan, replaceTarget } from '../fixtures/nutrition.ts';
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

  it.each(emergencyVectors)('$name: NUTRITION_REPLACE also short-circuits before any LLM call', async ({ input }) => {
    const provider = fakeProvider(new Error('must not be called'));
    const providerFactory = vi.fn(() => provider);
    const vector = input as { message?: string };
    const request: AgentRequest = AgentRequestSchema.parse({
      type: 'NUTRITION_REPLACE',
      current_plan: currentPlan,
      replace_target: replaceTarget,
      ...(input as object),
      message: vector.message ?? 'Cámbiame la cena por algo más ligero',
    });

    const outcome = await runAgentPipeline(request, {
      registry: createSpecialistRegistry(PRODUCTION_SPECIALISTS),
      provider: providerFactory,
    });

    expect(providerFactory).not.toHaveBeenCalled();
    expect(provider.requests).toHaveLength(0);
    if (outcome.kind !== 'response') throw new Error(`unexpected ${outcome.kind}`);
    expect(AgentResponseSchema.parse(outcome.response)).toStrictEqual(outcome.response);
    expect(outcome.response).toMatchObject({
      outcome: 'EMERGENCY_REDIRECT',
      request_type: 'NUTRITION_REPLACE',
      safety: evaluateTriage(request),
    });
    expect(outcome.response).not.toHaveProperty('result');
  });

  it.each(emergencyVectors)('$name: the production WORKOUT_PLAN trainer never runs', async ({ input }) => {
    const provider = fakeProvider(new Error('must not be called'));
    const providerFactory = vi.fn(() => provider);
    const request: AgentRequest = AgentRequestSchema.parse({ type: 'WORKOUT_PLAN', ...(input as object) });

    const outcome = await runAgentPipeline(request, {
      registry: createSpecialistRegistry(PRODUCTION_SPECIALISTS),
      provider: providerFactory,
    });

    expect(providerFactory).not.toHaveBeenCalled();
    expect(provider.requests).toHaveLength(0);
    if (outcome.kind !== 'response') throw new Error(`unexpected ${outcome.kind}`);
    expect(AgentResponseSchema.parse(outcome.response)).toStrictEqual(outcome.response);
    expect(outcome.response).toMatchObject({
      outcome: 'EMERGENCY_REDIRECT',
      request_type: 'WORKOUT_PLAN',
      safety: evaluateTriage(request),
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
      { type: 'NUTRITION_PLAN', checkin: checkIn, message: 'tengo fie\u200bbre' },
      { registry: createSpecialistRegistry([fakeSpecialist('NUTRITION_PLAN')]), provider: providerFactory },
    );
    expect(outcome).toMatchObject({ response: { outcome: 'EMERGENCY_REDIRECT', safety: { emergency_reasons: ['FEVER'] } } });
    expect(providerFactory).not.toHaveBeenCalled();
  });
});
