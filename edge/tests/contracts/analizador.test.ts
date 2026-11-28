import { describe, expect, it } from 'vitest';
import { BiologicalStateSchema } from '../../src/core/contracts/index.ts';
import { biologicalState, issues } from '../fixtures/contracts.ts';

describe('BiologicalState contract', () => {
  it('accepts a valid state', () => {
    expect(issues(BiologicalStateSchema, biologicalState)).toEqual([]);
  });

  it.each([
    ['unknown phase', { current_phase: 'PREMENSTRUAL' }, 'current_phase:invalid_value'],
    ['unknown traffic light', { traffic_light_status: 'ORANGE' }, 'traffic_light_status:invalid_value'],
    ['cycle day 0', { cycle_day: 0 }, 'cycle_day:too_small'],
    ['confidence above 1', { confidence_score: 1.2 }, 'confidence_score:too_big'],
    ['negative confidence', { confidence_score: -0.1 }, 'confidence_score:too_small'],
    ['unknown key', { notes: 'x' }, ':unrecognized_keys'],
  ])('rejects %s', (_label, override, expected) => {
    expect(issues(BiologicalStateSchema, { ...biologicalState, ...override })).toEqual([expected]);
  });

  it('rejects a risk window that ends before it starts', () => {
    const window = { start_day: 10, end_day: 9, risk_intensity: 'LOW' };
    expect(issues(BiologicalStateSchema, { ...biologicalState, projected_risk_window: window })).toEqual([
      'projected_risk_window.end_day:custom',
    ]);
  });

  it('rejects an unknown risk intensity', () => {
    const window = { ...biologicalState.projected_risk_window, risk_intensity: 'EXTREME' };
    expect(issues(BiologicalStateSchema, { ...biologicalState, projected_risk_window: window })).toEqual([
      'projected_risk_window.risk_intensity:invalid_value',
    ]);
  });
});
