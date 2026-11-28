import { describe, expect, it } from 'vitest';
import {
  type AgentRequest,
  AgentRequestSchema,
  type AgentResponse,
  AgentResponseSchema,
  CONTRACT_SCHEMAS,
  MAX_MESSAGE_CHARS,
} from '../../src/core/contracts/index.ts';
import { checkIn, weeklyNutritionPlan, workoutPrescription } from '../fixtures/contracts.ts';

const request: AgentRequest = {
  type: 'WORKOUT_PLAN',
  checkin: checkIn,
  profile: { pregnant: false, breastfeeding: false, anticoagulants: false },
  current_phase: 'FOLLICULAR',
  message: 'Hoy me noto con energía',
};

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
  request_type: 'WORKOUT_PLAN',
  wellness_notice: 'WELLNESS_V1',
  audit: {
    status: 'REJECTED_WITH_RETRY',
    contract_violations: [],
    safety_violations: ['STRENGTH_ON_RED'],
    atomic_parity_verified: false,
  },
  notice: { code: 'AUDIT_REJECTED', message: 'Inténtalo más tarde.' },
  provider: 'gemini',
  model: 'gemini-flash-latest',
};

function issueCodes(value: unknown): string[] {
  const parsed = AgentResponseSchema.safeParse(value);
  return parsed.success ? [] : parsed.error.issues.map((issue) => `${issue.path.join('.')}:${issue.message}`);
}

describe('AgentRequest contract (PRIV-2: de-identified payload)', () => {
  it('accepts a minimal and a full request', () => {
    expect(AgentRequestSchema.safeParse(request).success).toBe(true);
    expect(AgentRequestSchema.safeParse({ type: 'NUTRITION_PLAN', checkin: checkIn }).success).toBe(true);
  });

  it.each([
    ['a name', { name: 'Ana' }],
    ['an email', { email: 'ana@example.com' }],
    ['a date of birth', { date_of_birth: '1990-01-01' }],
    ['raw history', { history: [checkIn] }],
  ])('rejects %s as an unknown key', (_label, extra) => {
    const parsed = AgentRequestSchema.safeParse({ ...request, ...extra });
    expect(parsed.success).toBe(false);
    expect(parsed.error?.issues[0]?.code).toBe('unrecognized_keys');
  });

  it('rejects identity fields nested in the check-in', () => {
    expect(AgentRequestSchema.safeParse({ ...request, checkin: { ...checkIn, user_id: 'u1' } }).success).toBe(false);
  });

  it('caps the free-text message length', () => {
    expect(AgentRequestSchema.safeParse({ ...request, message: 'a'.repeat(MAX_MESSAGE_CHARS) }).success).toBe(true);
    expect(AgentRequestSchema.safeParse({ ...request, message: 'a'.repeat(MAX_MESSAGE_CHARS + 1) }).success).toBe(false);
  });

  it('rejects an unknown request type', () => {
    expect(AgentRequestSchema.safeParse({ ...request, type: 'DIAGNOSIS' }).success).toBe(false);
  });
});

describe('AgentResponse contract', () => {
  it.each([
    ['completed', completed],
    ['fallback', fallback],
  ])('accepts a %s envelope', (_label, envelope) => {
    expect(issueCodes(envelope)).toEqual([]);
  });

  it('rejects unknown keys, including a raw audit payload', () => {
    expect(AgentResponseSchema.safeParse({ ...completed, debug: true }).success).toBe(false);
    expect(
      AgentResponseSchema.safeParse({ ...fallback, audit: { ...fallback.audit, payload: 'raw model text' } }).success,
    ).toBe(false);
  });

  it.each([
    ['a completed envelope without result', { ...completed, result: undefined }],
    ['a completed envelope with a rejected audit', { ...completed, audit: fallback.audit }],
    ['a completed envelope without provider', { ...completed, provider: undefined }],
    ['a completed envelope with a notice', { ...completed, notice: fallback.notice }],
    ['a plan fallback with a result', { ...fallback, request_type: 'NUTRITION_PLAN', result: weeklyNutritionPlan }],
    ['a fallback without notice', { ...fallback, notice: undefined }],
    ['a completed envelope without the wellness notice', { ...completed, wellness_notice: undefined }],
  ])('rejects %s', (_label, envelope) => {
    expect(issueCodes(envelope)).not.toEqual([]);
  });

  it('is exported as JSON Schema for the native apps', () => {
    expect(Object.keys(CONTRACT_SCHEMAS)).toEqual(expect.arrayContaining(['AgentRequest', 'AgentResponse']));
  });
});

describe('AgentResponse contract: NUTRITION_REPLACE fallback (P5-S3)', () => {
  const replaceFallback: AgentResponse = {
    ...fallback,
    request_type: 'NUTRITION_REPLACE',
    result: weeklyNutritionPlan,
  };

  it('accepts a replace fallback carrying the unchanged current plan', () => {
    expect(issueCodes(replaceFallback)).toEqual([]);
    expect(issueCodes({ ...replaceFallback, audit: undefined, provider: undefined, model: undefined })).toEqual([]);
  });

  it('accepts a replace fallback without result (the echoed plan failed the dose audit)', () => {
    expect(issueCodes({ ...replaceFallback, result: undefined })).toEqual([]);
  });

  it('requires a replace fallback result to be a WeeklyNutritionPlan', () => {
    expect(issueCodes({ ...replaceFallback, result: workoutPrescription })).toEqual([
      'result:must be a WeeklyNutritionPlan for NUTRITION_REPLACE',
    ]);
  });

  it.each(['NUTRITION_PLAN', 'SUPPLEMENT_INFO'] as const)('still forbids a result on a %s fallback', (type) => {
    expect(issueCodes({ ...fallback, request_type: type, result: weeklyNutritionPlan })).toEqual(['result:must be absent']);
  });

  it('accepts a WORKOUT_PLAN fallback carrying the safe default session (P6-S4)', () => {
    expect(issueCodes({ ...fallback, result: workoutPrescription })).toEqual([]);
    expect(issueCodes(fallback)).toEqual([]);
  });

  it('requires a WORKOUT_PLAN fallback result to be a WorkoutPrescription', () => {
    expect(issueCodes({ ...fallback, result: weeklyNutritionPlan })).toEqual([
      'result:must be a WorkoutPrescription for WORKOUT_PLAN',
    ]);
  });
});
