import { describe, expect, it } from 'vitest';
import { CheckInSchema, SymptomSchema } from '../../src/core/contracts/index.ts';
import { classifyTrafficLight } from '../../src/core/safety/index.ts';
import { checkIn } from '../fixtures/contracts.ts';
import { trafficLightCases } from '../fixtures/vectors.ts';

describe('traffic-light golden vectors', () => {
  it('loads the shared vectors', () => {
    expect(trafficLightCases.length).toBeGreaterThan(0);
  });

  it.each(trafficLightCases)('$name', ({ input, expected }) => {
    expect(classifyTrafficLight(CheckInSchema.parse(input))).toBe(expected);
  });
});

describe('traffic light follows triage', () => {
  it.each(SymptomSchema.options)('a %s red flag on an otherwise green day is RED', (symptom) => {
    expect(classifyTrafficLight({ ...checkIn, symptoms: [symptom] })).toBe('RED');
  });

  it('sudden 10/10 pain is RED', () => {
    expect(classifyTrafficLight({ ...checkIn, pain_score: 10, pain_onset: 'SUDDEN' })).toBe('RED');
  });
});
