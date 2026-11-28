import { describe, expect, it } from 'vitest';
import {
  BleedingLevelSchema,
  PainOnsetSchema,
  SafetyEvaluationSchema,
  SymptomSchema,
  TriageInputSchema,
  type CheckIn,
  type Symptom,
} from '../../src/core/contracts/index.ts';
import { evaluateTriage } from '../../src/core/safety/index.ts';
import { checkIn, issues, safetyEvaluation } from '../fixtures/contracts.ts';
import { triageCases } from '../fixtures/vectors.ts';

describe('SafetyEvaluation contract', () => {
  it('accepts a valid evaluation', () => {
    expect(issues(SafetyEvaluationSchema, safetyEvaluation)).toEqual([]);
  });

  it('rejects unknown keys', () => {
    expect(issues(SafetyEvaluationSchema, { ...safetyEvaluation, score: 1 })).toEqual([':unrecognized_keys']);
  });

  it('rejects an unknown status', () => {
    expect(issues(SafetyEvaluationSchema, { ...safetyEvaluation, status: 'DANGER' })).toEqual([
      'status:invalid_value',
    ]);
  });

  it('rejects an unknown emergency reason code', () => {
    expect(issues(SafetyEvaluationSchema, { ...safetyEvaluation, emergency_reasons: ['HEADACHE'] })).toEqual([
      'emergency_reasons.0:invalid_value',
    ]);
  });

  it('requires warning_reasons', () => {
    const { warning_reasons: _omitted, ...withoutWarnings } = safetyEvaluation;
    expect(issues(SafetyEvaluationSchema, withoutWarnings)).toEqual(['warning_reasons:invalid_type']);
  });
});

describe('triage input contract', () => {
  it('accepts a check-in alone', () => {
    expect(issues(TriageInputSchema, { checkin: checkIn })).toEqual([]);
  });

  it('accepts a check-in with profile and message', () => {
    const input = { checkin: checkIn, profile: { pregnant: true }, message: 'hola' };
    expect(issues(TriageInputSchema, input)).toEqual([]);
  });

  it('defaults every missing profile flag to false', () => {
    expect(TriageInputSchema.parse({ checkin: checkIn, profile: { pregnant: true } }).profile).toStrictEqual({
      pregnant: true,
      breastfeeding: false,
      anticoagulants: false,
    });
  });

  it.each([
    ['pain above 10', { pain_score: 11 }, 'checkin.pain_score:too_big'],
    ['negative pain', { pain_score: -1 }, 'checkin.pain_score:too_small'],
    ['fractional pain', { pain_score: 2.5 }, 'checkin.pain_score:invalid_type'],
    ['energy below 1', { energy: 0 }, 'checkin.energy:too_small'],
    ['energy above 5', { energy: 6 }, 'checkin.energy:too_big'],
    ['bloating above 3', { bloating: 4 }, 'checkin.bloating:too_big'],
    ['unknown bleeding level', { bleeding_level: 'EXTREME' }, 'checkin.bleeding_level:invalid_value'],
    ['unknown pain onset', { pain_onset: 'SLOW' }, 'checkin.pain_onset:invalid_value'],
    ['unknown symptom', { symptoms: ['HEADACHE'] }, 'checkin.symptoms.0:invalid_value'],
    ['unknown check-in key', { mood: 'sad' }, 'checkin:unrecognized_keys'],
  ])('rejects %s', (_label, override, expected) => {
    expect(issues(TriageInputSchema, { checkin: { ...checkIn, ...override } })).toEqual([expected]);
  });

  it('requires pain_onset to be explicit (null means unknown)', () => {
    const { pain_onset: _omitted, ...withoutOnset } = checkIn;
    expect(issues(TriageInputSchema, { checkin: withoutOnset })).toEqual(['checkin.pain_onset:invalid_value']);
  });

  it('rejects unknown root and profile keys', () => {
    expect(issues(TriageInputSchema, { checkin: checkIn, session: 'x' })).toEqual([':unrecognized_keys']);
    expect(issues(TriageInputSchema, { checkin: checkIn, profile: { smoker: true } })).toEqual([
      'profile:unrecognized_keys',
    ]);
  });
});

describe('evaluateTriage output always satisfies the SafetyEvaluation contract', () => {
  it.each(triageCases)('vector: $name', ({ input }) => {
    expect(issues(SafetyEvaluationSchema, evaluateTriage(TriageInputSchema.parse(input)))).toEqual([]);
  });

  it('for every check-in in the grid of pain, onset, bleeding and symptoms', () => {
    const symptomSets: Symptom[][] = [[], ...SymptomSchema.options.map((symptom) => [symptom]), SymptomSchema.options];
    const profile = { pregnant: true, breastfeeding: false, anticoagulants: true };
    let evaluated = 0;
    for (let pain = 0; pain <= 10; pain += 1) {
      for (const onset of [...PainOnsetSchema.options, null]) {
        for (const bleeding of BleedingLevelSchema.options) {
          for (const symptoms of symptomSets) {
            const checkin: CheckIn = {
              ...checkIn,
              pain_score: pain,
              pain_onset: onset,
              bleeding_level: bleeding,
              symptoms,
            };
            expect(issues(SafetyEvaluationSchema, evaluateTriage({ checkin, profile }))).toEqual([]);
            evaluated += 1;
          }
        }
      }
    }
    expect(evaluated).toBe(11 * 3 * 6 * 5);
  });
});
