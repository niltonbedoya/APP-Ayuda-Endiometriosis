import { describe, expect, it } from 'vitest';
import * as contracts from '../../src/core/contracts/index.ts';
import { CONTRACT_SCHEMAS } from '../../src/core/contracts/index.ts';
import { checkIn, issues, workoutPlan } from '../fixtures/contracts.ts';
import { wellnessContractCases } from '../fixtures/vectors.ts';

describe('M4 wellness contract golden vectors', () => {
  it('covers the check-in, the wellness state and the workout plan', () => {
    expect(new Set(wellnessContractCases.map((entry) => entry.contract))).toEqual(
      new Set(['CheckIn', 'WellnessState', 'WorkoutPlan']),
    );
  });

  it.each(wellnessContractCases)('$contract: $name', ({ contract, document, valid }) => {
    const schema = CONTRACT_SCHEMAS[contract];
    expect(schema, contract).toBeDefined();
    const parsed = schema!.safeParse(document);
    expect(parsed.success).toBe(valid);
    if (valid) expect(parsed.data).toStrictEqual(document);
  });
});

describe('renamed wellness contracts', () => {
  it('CheckIn rejects pain_score, alone or next to discomfort', () => {
    const { discomfort, ...rest } = checkIn;
    expect(issues(contracts.CheckInSchema, { ...rest, pain_score: discomfort })).toEqual([
      'discomfort:invalid_type',
      ':unrecognized_keys',
    ]);
    expect(issues(contracts.CheckInSchema, { ...checkIn, pain_score: discomfort })).toEqual([':unrecognized_keys']);
  });

  it('CheckIn rejects bleeding_level and takes flow_level', () => {
    const { flow_level, ...rest } = checkIn;
    expect(issues(contracts.CheckInSchema, { ...rest, bleeding_level: flow_level })).toEqual([
      'flow_level:invalid_value',
      ':unrecognized_keys',
    ]);
    expect(contracts.FlowLevelSchema.options).toEqual(['NONE', 'SPOTTING', 'LIGHT', 'MODERATE', 'HEAVY', 'VERY_HEAVY']);
  });

  it('WorkoutPlan rejects contraindicated_movements, alone or next to intensity_guidelines', () => {
    const { intensity_guidelines, ...rest } = workoutPlan;
    expect(issues(contracts.WorkoutPlanSchema, { ...rest, contraindicated_movements: intensity_guidelines })).toEqual([
      'intensity_guidelines:invalid_type',
      ':unrecognized_keys',
    ]);
    expect(issues(contracts.WorkoutPlanSchema, { ...workoutPlan, contraindicated_movements: [] })).toEqual([
      ':unrecognized_keys',
    ]);
  });

  it('WorkoutPlan modality is GENTLE or STRENGTH', () => {
    expect(contracts.ModalitySchema.options).toEqual(['GENTLE', 'STRENGTH']);
    expect(issues(contracts.WorkoutPlanSchema, { ...workoutPlan, modality: 'RESTORATIVE' })).toEqual([
      'modality:invalid_value',
    ]);
  });

  it('the retired contract names are gone', () => {
    const names = Object.keys(contracts);
    for (const retired of ['BiologicalStateSchema', 'WorkoutPrescriptionSchema', 'BleedingLevelSchema', 'RiskWindowSchema']) {
      expect(names, retired).not.toContain(retired);
    }
    expect(Object.keys(CONTRACT_SCHEMAS)).toEqual(expect.arrayContaining(['WellnessState', 'WorkoutPlan', 'CheckIn']));
    expect(Object.keys(CONTRACT_SCHEMAS)).not.toEqual(expect.arrayContaining(['BiologicalState']));
    expect(Object.keys(CONTRACT_SCHEMAS)).not.toEqual(expect.arrayContaining(['WorkoutPrescription']));
  });
});
