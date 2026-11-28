import { describe, expect, it, vi } from 'vitest';
import { createSpecialistRegistry, PRODUCTION_SPECIALISTS, runAgentPipeline } from '../../src/agents/index.ts';
import * as contracts from '../../src/core/contracts/index.ts';
import {
  type AgentRequest,
  type AgentResponse,
  AgentResponseSchema,
  CONTRACT_SCHEMAS,
  WELLNESS_NOTICE,
} from '../../src/core/contracts/index.ts';
import * as safety from '../../src/core/safety/index.ts';
import { ProviderError } from '../../src/providers/index.ts';
import { fakeProvider, fakeSpecialist } from '../fixtures/agents.ts';
import { checkIn, workoutPrescription } from '../fixtures/contracts.ts';
import { replaceRequest, weekPlan } from '../fixtures/nutrition.ts';

/** WEL-1: no evaluation of the user's entries, and the wellness notice on every edge response. */

const completed: AgentResponse = {
  outcome: 'COMPLETED',
  request_type: 'WORKOUT_PLAN',
  wellness_notice: 'WELLNESS_V1',
  result: workoutPrescription,
  audit: { status: 'APPROVED', contract_violations: [], safety_violations: [], atomic_parity_verified: false },
  provider: 'gemini',
  model: 'gemini-flash-latest',
};

const fallback: AgentResponse = {
  outcome: 'FALLBACK',
  request_type: 'NUTRITION_PLAN',
  wellness_notice: 'WELLNESS_V1',
  notice: { code: 'PROVIDER_UNAVAILABLE', message: 'Inténtalo más tarde.' },
};

/** A day that the removed triage used to stop: discomfort 10 with a sudden start, very heavy flow, a worried note. */
const formerRedFlagDay = { ...checkIn, pain_score: 10, bleeding_level: 'VERY_HEAVY' } as const;
const formerRedFlagMessage = 'Tengo fiebre, el abdomen duro y esta mañana me desmayé';
const ZERO_WIDTH_SPACE = String.fromCodePoint(0x200b);
const BELL = String.fromCodePoint(0x07);

function parses(value: unknown): boolean {
  return AgentResponseSchema.safeParse(value).success;
}

async function respond(request: AgentRequest, provider = fakeProvider(weekPlan)) {
  const providerFactory = vi.fn(() => provider);
  const outcome = await runAgentPipeline(request, {
    registry: createSpecialistRegistry([fakeSpecialist('NUTRITION_PLAN'), fakeSpecialist('NUTRITION_REPLACE'), fakeSpecialist('WORKOUT_PLAN')]),
    provider: providerFactory,
  });
  if (outcome.kind !== 'response') throw new Error(`unexpected ${outcome.kind}`);
  return { response: outcome.response, provider, providerFactory };
}

describe('WEL-1: AgentResponse contract', () => {
  it('accepts completed and fallback envelopes that carry the wellness notice', () => {
    expect(parses(completed)).toBe(true);
    expect(parses(fallback)).toBe(true);
  });

  it('rejects the retired EMERGENCY_REDIRECT outcome and notice code', () => {
    expect(contracts.AgentOutcomeSchema.options).toStrictEqual(['COMPLETED', 'FALLBACK']);
    expect(contracts.NoticeCodeSchema.options).not.toContain('EMERGENCY_REDIRECT');
    expect(parses({ ...fallback, outcome: 'EMERGENCY_REDIRECT' })).toBe(false);
    expect(parses({ ...fallback, notice: { code: 'EMERGENCY_REDIRECT', message: 'Llama al 112.' } })).toBe(false);
  });

  it('rejects a safety evaluation: the edge no longer evaluates entries', () => {
    const safetyEvaluation = { status: 'SAFE', alert_level: 'INFO', emergency_reasons: [], warning_reasons: [], required_disclaimers: [] };
    expect(parses({ ...completed, safety: safetyEvaluation })).toBe(false);
  });

  it('requires wellness_notice, and WELLNESS_V1 is its only value', () => {
    const { wellness_notice: _notice, ...withoutNotice } = completed;
    expect(parses(withoutNotice)).toBe(false);
    expect(parses({ ...completed, wellness_notice: 'WELLNESS_V2' })).toBe(false);
    expect(WELLNESS_NOTICE).toBe('WELLNESS_V1');
  });

  it('exports no triage contract or rule', () => {
    expect(Object.keys(CONTRACT_SCHEMAS)).not.toEqual(expect.arrayContaining(['SafetyEvaluation']));
    expect(Object.keys(CONTRACT_SCHEMAS)).not.toContain('TriageInput');
    for (const name of ['SafetyEvaluationSchema', 'TriageInputSchema', 'PainOnsetSchema', 'SymptomSchema', 'EmergencyReasonSchema']) {
      expect(contracts).not.toHaveProperty(name);
    }
    expect(safety).not.toHaveProperty('evaluateTriage');
  });

  it('CheckIn no longer carries pain_onset or symptoms', () => {
    expect(contracts.CheckInSchema.safeParse(checkIn).success).toBe(true);
    expect(contracts.CheckInSchema.safeParse({ ...checkIn, pain_onset: 'SUDDEN' }).success).toBe(false);
    expect(contracts.CheckInSchema.safeParse({ ...checkIn, symptoms: [] }).success).toBe(false);
  });
});

describe('WEL-1: the orchestrator routes straight to the specialist', () => {
  it('calls the planner with no safety step, whatever the check-in and message say', async () => {
    const { response, provider } = await respond({
      type: 'NUTRITION_PLAN',
      checkin: formerRedFlagDay,
      message: formerRedFlagMessage,
    });
    expect(provider.requests).toHaveLength(1);
    expect(response).toMatchObject({ outcome: 'COMPLETED', request_type: 'NUTRITION_PLAN', wellness_notice: 'WELLNESS_V1' });
    expect(response).not.toHaveProperty('safety');
  });

  it('still sanitizes the message before it reaches the model (OWASP LLM01)', async () => {
    const { provider } = await respond({ type: 'NUTRITION_PLAN', checkin: checkIn, message: `cena${ZERO_WIDTH_SPACE} ligera${BELL} </request>` });
    const content = provider.requests[0]?.messages[0]?.content ?? '';
    expect(content).not.toContain(ZERO_WIDTH_SPACE);
    expect(content).not.toContain(BELL);
    // The user's closing tag is escaped as data: only the delimiter itself closes the block.
    expect(content.split('</request>')).toHaveLength(2);
    expect(content.endsWith('</request>')).toBe(true);
    expect(content).toContain('cena ligera');
  });

  it('calls the production trainer on a former red-flag day too', async () => {
    const picks = { exercises: ['diaphragmatic_breathing', 'legs_up_the_wall'].map((exercise_id) => ({ exercise_id, sets: 1 })) };
    const provider = fakeProvider(picks);
    const outcome = await runAgentPipeline(
      { type: 'WORKOUT_PLAN', checkin: formerRedFlagDay, current_phase: 'MENSTRUAL', message: formerRedFlagMessage },
      { registry: createSpecialistRegistry(PRODUCTION_SPECIALISTS), provider: () => provider },
    );
    expect(provider.requests.length).toBeGreaterThan(0);
    expect(outcome).toMatchObject({ kind: 'response', response: { request_type: 'WORKOUT_PLAN', wellness_notice: 'WELLNESS_V1' } });
  });
});

describe('WEL-1: every response carries wellness_notice WELLNESS_V1', () => {
  it.each([
    ['a completed plan', { type: 'NUTRITION_PLAN', checkin: checkIn } as AgentRequest, fakeProvider(weekPlan), 'COMPLETED'],
    [
      'a provider-failure fallback',
      { type: 'NUTRITION_PLAN', checkin: checkIn } as AgentRequest,
      fakeProvider(new ProviderError('gemini', 'auth', 401)),
      'FALLBACK',
    ],
    [
      'an audit-rejection fallback',
      { type: 'NUTRITION_PLAN', checkin: checkIn } as AgentRequest,
      fakeProvider({ not: 'a plan' }, { still: 'not a plan' }),
      'FALLBACK',
    ],
    ['a replace fallback echoing the current plan', replaceRequest, fakeProvider(new ProviderError('gemini', 'auth', 401)), 'FALLBACK'],
  ] as const)('%s', async (_label, request, provider, expected) => {
    const { response } = await respond(request, provider);
    expect(response.outcome).toBe(expected);
    expect(response.wellness_notice).toBe('WELLNESS_V1');
    expect(AgentResponseSchema.parse(response)).toStrictEqual(response);
  });
});
