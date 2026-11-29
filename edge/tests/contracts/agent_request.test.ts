import { describe, expect, it } from 'vitest';
import {
  type AgentRequest,
  AgentRequestSchema,
  AgentRequestTypeSchema,
  MAX_PROJECTED_PHASES,
} from '../../src/core/contracts/index.ts';
import { checkIn, issues } from '../fixtures/contracts.ts';
import { currentPlan, replaceRequest } from '../fixtures/nutrition.ts';

const planRequest: AgentRequest = {
  type: 'NUTRITION_PLAN',
  checkin: checkIn,
  current_phase: 'LUTEAL',
  projected_phases: ['LUTEAL', 'LUTEAL', 'MENSTRUAL', 'MENSTRUAL', 'MENSTRUAL', 'FOLLICULAR', 'FOLLICULAR'],
  batch_cooking: true,
};

describe('AgentRequest: request types (WEL-4)', () => {
  it('has exactly the nutrition and workout request types', () => {
    expect(AgentRequestTypeSchema.options).toStrictEqual(['NUTRITION_PLAN', 'NUTRITION_REPLACE', 'WORKOUT_PLAN']);
  });

  it('rejects SUPPLEMENT_INFO', () => {
    expect(issues(AgentRequestSchema, { type: 'SUPPLEMENT_INFO', checkin: checkIn, message: '¿Qué sabemos de la cúrcuma?' })).toStrictEqual([
      'type:invalid_value',
    ]);
  });
});

describe('AgentRequest: no risk profile (SAF-5 removed)', () => {
  it.each(['profile', 'risk_profile'])('rejects a %s key on every request type', (key) => {
    for (const type of AgentRequestTypeSchema.options) {
      const request = type === 'NUTRITION_REPLACE' ? replaceRequest : { type, checkin: checkIn };
      const flags = { pregnant: true, breastfeeding: false, anticoagulants: true };
      expect(issues(AgentRequestSchema, { ...request, [key]: flags })).toStrictEqual([':unrecognized_keys']);
    }
  });
});

describe('AgentRequest: NUTRITION_PLAN options (P5-S1)', () => {
  it('accepts projected phases (index 0 = plan day 1) and batch cooking', () => {
    expect(AgentRequestSchema.parse(planRequest)).toStrictEqual(planRequest);
  });

  it.each([1, MAX_PROJECTED_PHASES])('accepts %i projected phases', (count) => {
    expect(issues(AgentRequestSchema, { ...planRequest, projected_phases: Array(count).fill('OVULATORY') })).toStrictEqual([]);
  });

  it.each([
    [0, 'projected_phases:too_small'],
    [MAX_PROJECTED_PHASES + 1, 'projected_phases:too_big'],
  ])('rejects %i projected phases', (count, issue) => {
    expect(issues(AgentRequestSchema, { ...planRequest, projected_phases: Array(count).fill('OVULATORY') })).toContain(issue);
  });

  it('rejects unknown phases and non-boolean batch cooking', () => {
    expect(issues(AgentRequestSchema, { ...planRequest, projected_phases: ['PREMENSTRUAL'] })).toStrictEqual([
      'projected_phases.0:invalid_value',
    ]);
    expect(issues(AgentRequestSchema, { ...planRequest, batch_cooking: 'yes' })).toStrictEqual(['batch_cooking:invalid_type']);
  });

  it.each(['NUTRITION_REPLACE', 'WORKOUT_PLAN'] as const)(
    'rejects projected_phases and batch_cooking on %s',
    (type) => {
      const request = { ...replaceRequest, type, projected_phases: ['LUTEAL'], batch_cooking: false };
      const found = issues(AgentRequestSchema, type === 'NUTRITION_REPLACE' ? request : withoutReplaceFields(request));
      expect(found).toContain('projected_phases:custom');
      expect(found).toContain('batch_cooking:custom');
    },
  );
});

function withoutReplaceFields(request: Record<string, unknown>): Record<string, unknown> {
  const { current_plan: _plan, replace_target: _target, ...rest } = request;
  return rest;
}

describe('AgentRequest: NUTRITION_REPLACE (P5-S3)', () => {
  it('accepts the current plan, the target meal and the user message', () => {
    expect(AgentRequestSchema.parse(replaceRequest)).toStrictEqual(replaceRequest);
  });

  it.each(['current_plan', 'replace_target', 'message'] as const)('requires %s', (field) => {
    const { [field]: _omitted, ...request } = replaceRequest;
    expect(issues(AgentRequestSchema, request)).toStrictEqual([`${field}:custom`]);
  });

  it.each([
    ['spaces', '   '],
    ['zero-width characters', '\u200b\u200d\u2060'],
    ['control characters and line separators', '\u0007\n\t\u2028'],
    ['variation selectors', '\ufe0f\u{E0100}'],
  ])('rejects a message that is blank after sanitizing (%s)', (_label, message) => {
    expect(issues(AgentRequestSchema, { ...replaceRequest, message })).toStrictEqual(['message:custom']);
  });

  it('still caps the message length', () => {
    expect(issues(AgentRequestSchema, { ...replaceRequest, message: 'a'.repeat(1001) })).toStrictEqual(['message:too_big']);
  });

  it('rejects a target day that is not in the plan', () => {
    expect(issues(AgentRequestSchema, { ...replaceRequest, replace_target: { day_index: 3, meal_index: 0 } })).toStrictEqual([
      'replace_target.day_index:custom',
    ]);
  });

  it('rejects a target meal past the end of its day', () => {
    // Day 2 has a single meal.
    expect(issues(AgentRequestSchema, { ...replaceRequest, replace_target: { day_index: 2, meal_index: 1 } })).toStrictEqual([
      'replace_target.meal_index:custom',
    ]);
  });

  it('rejects a target day that matches more than one day of the plan', () => {
    const duplicated = { ...currentPlan, days: [...currentPlan.days, { ...currentPlan.days[0]!, enabled: false }] };
    expect(issues(AgentRequestSchema, { ...replaceRequest, current_plan: duplicated })).toStrictEqual([
      'replace_target.day_index:custom',
    ]);
  });

  it('locates the target day by day_index, not by position', () => {
    const sparse = { ...currentPlan, days: [{ ...currentPlan.days[0]!, day_index: 4 }, { ...currentPlan.days[1]!, day_index: 6 }] };
    const request = { ...replaceRequest, current_plan: sparse };
    expect(issues(AgentRequestSchema, { ...request, replace_target: { day_index: 6, meal_index: 0 } })).toStrictEqual([]);
    expect(issues(AgentRequestSchema, { ...request, replace_target: { day_index: 1, meal_index: 0 } })).toStrictEqual([
      'replace_target.day_index:custom',
    ]);
  });

  it.each([
    [{ day_index: 0, meal_index: 0 }, 'replace_target.day_index:too_small'],
    [{ day_index: 8, meal_index: 0 }, 'replace_target.day_index:too_big'],
    [{ day_index: 1, meal_index: -1 }, 'replace_target.meal_index:too_small'],
    [{ day_index: 1, meal_index: 0.5 }, 'replace_target.meal_index:invalid_type'],
    [{ day_index: 1, meal_index: 0, meal: 'cena' }, 'replace_target:unrecognized_keys'],
  ])('validates the target shape %j', (replace_target, issue) => {
    expect(issues(AgentRequestSchema, { ...replaceRequest, replace_target })).toContain(issue);
  });

  it('validates the current plan with its own contract', () => {
    const broken = { ...currentPlan, days: [{ ...currentPlan.days[0]!, day_index: 9 }] };
    expect(issues(AgentRequestSchema, { ...replaceRequest, current_plan: broken })).toContain('current_plan.days.0.day_index:too_big');
  });

  it.each(['NUTRITION_PLAN', 'WORKOUT_PLAN'] as const)(
    'rejects current_plan and replace_target on %s',
    (type) => {
      const found = issues(AgentRequestSchema, { ...replaceRequest, type });
      expect(found).toContain('current_plan:custom');
      expect(found).toContain('replace_target:custom');
    },
  );
});

describe('AgentRequest: regression without the new fields', () => {
  it.each<AgentRequest>([
    { type: 'NUTRITION_PLAN', checkin: checkIn },
    { type: 'NUTRITION_PLAN', checkin: checkIn, current_phase: 'MENSTRUAL', message: 'Sin lácteos, por favor' },
    { type: 'WORKOUT_PLAN', checkin: checkIn },
    { type: 'WORKOUT_PLAN', checkin: checkIn, current_phase: 'FOLLICULAR', message: '   ' },
  ])('parses $type unchanged', (request) => {
    expect(AgentRequestSchema.parse(request)).toStrictEqual(request);
  });

  it('still rejects unknown keys', () => {
    expect(issues(AgentRequestSchema, { type: 'NUTRITION_PLAN', checkin: checkIn, name: 'Ana' })).toStrictEqual([
      ':unrecognized_keys',
    ]);
  });
});
