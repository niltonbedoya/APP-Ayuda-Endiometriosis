import { describe, expect, it } from 'vitest';
import { CheckInSchema } from '../../src/core/contracts/index.ts';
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

describe('traffic light from the entries alone', () => {
  it('discomfort 10 with heavy flow is RED, from the thresholds alone', () => {
    expect(classifyTrafficLight({ ...checkIn, pain_score: 10, bleeding_level: 'HEAVY' })).toBe('RED');
  });

  it('keeps the RED thresholds unchanged: discomfort 7, heavy or very heavy flow, energy 1', () => {
    expect(classifyTrafficLight({ ...checkIn, pain_score: 7 })).toBe('RED');
    expect(classifyTrafficLight({ ...checkIn, pain_score: 6 })).toBe('YELLOW');
    expect(classifyTrafficLight({ ...checkIn, bleeding_level: 'VERY_HEAVY' })).toBe('RED');
    expect(classifyTrafficLight({ ...checkIn, energy: 1 })).toBe('RED');
  });
});
