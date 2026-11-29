import { describe, expect, it } from 'vitest';
import { WellnessStateSchema } from '../../src/core/contracts/index.ts';
import { wellnessState, issues } from '../fixtures/contracts.ts';

describe('WellnessState contract', () => {
  it('accepts a valid state', () => {
    expect(issues(WellnessStateSchema, wellnessState)).toEqual([]);
  });

  it.each([
    ['unknown phase', { current_phase: 'PREMENSTRUAL' }, 'current_phase:invalid_value'],
    ['unknown traffic light', { traffic_light_status: 'ORANGE' }, 'traffic_light_status:invalid_value'],
    ['cycle day 0', { cycle_day: 0 }, 'cycle_day:too_small'],
    ['confidence above 1', { estimate_confidence: 1.2 }, 'estimate_confidence:too_big'],
    ['negative confidence', { estimate_confidence: -0.1 }, 'estimate_confidence:too_small'],
    ['unknown key', { notes: 'x' }, ':unrecognized_keys'],
  ])('rejects %s', (_label, override, expected) => {
    expect(issues(WellnessStateSchema, { ...wellnessState, ...override })).toEqual([expected]);
  });

  it('rejects a low energy window that ends before it starts', () => {
    const window = { start_day: 10, end_day: 9, intensity: 'LOW' };
    expect(issues(WellnessStateSchema, { ...wellnessState, projected_low_energy_window: window })).toEqual([
      'projected_low_energy_window.end_day:custom',
    ]);
  });

  it('rejects an unknown intensity', () => {
    const window = { ...wellnessState.projected_low_energy_window, intensity: 'EXTREME' };
    expect(issues(WellnessStateSchema, { ...wellnessState, projected_low_energy_window: window })).toEqual([
      'projected_low_energy_window.intensity:invalid_value',
    ]);
  });
});
