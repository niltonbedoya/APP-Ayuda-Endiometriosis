import { describe, expect, it } from 'vitest';
import { LoadTagSchema, ModalitySchema, type LoadTag } from '../../src/core/contracts/index.ts';
import { modalityFor, workoutViolations } from '../../src/core/safety/index.ts';
import { modalityCases, workoutViolationCases } from '../fixtures/vectors.ts';

/** Every non-empty subset of load tags. */
function loadTagSubsets(): LoadTag[][] {
  const tags = LoadTagSchema.options;
  return Array.from({ length: 2 ** tags.length - 1 }, (_, index) =>
    tags.filter((_tag, bit) => ((index + 1) & (1 << bit)) !== 0),
  );
}

describe('SAF-3 workout gate golden vectors', () => {
  it('loads the shared vectors', () => {
    expect(modalityCases.length).toBeGreaterThan(0);
    expect(workoutViolationCases.length).toBeGreaterThan(0);
  });

  it.each(modalityCases)('modality for $status is $expected', ({ status, expected }) => {
    expect(modalityFor(status)).toBe(expected);
  });

  it.each(workoutViolationCases)('$name', ({ status, prescription, expected }) => {
    expect(workoutViolations(prescription, status)).toStrictEqual(expected);
  });
});

describe('SAF-3 no RED prescription with loaded exercises passes', () => {
  it.each(ModalitySchema.options)('%s plans with any load tag are rejected on RED', (modality) => {
    for (const load_tags of loadTagSubsets()) {
      const violations = workoutViolations({ modality, exercises: [{ name: 'Ejercicio', load_tags }] }, 'RED');
      expect(violations, load_tags.join(',')).toContain('FORBIDDEN_LOAD_ON_RED:Ejercicio');
    }
  });

  it('a strength plan is rejected on RED even without loaded exercises', () => {
    expect(workoutViolations({ modality: 'STRENGTH', exercises: [] }, 'RED')).toStrictEqual(['STRENGTH_ON_RED']);
  });

  it('sorts codes by Unicode code point, not UTF-16 code unit', () => {
    // U+FF5E sorts before U+1F600 by code point; UTF-16 default sort would put the emoji first.
    const exercises = [
      { name: '\u{1F600}', load_tags: ['IMPACT' as const] },
      { name: '～', load_tags: ['IMPACT' as const] },
    ];
    expect(workoutViolations({ modality: 'RESTORATIVE', exercises }, 'RED')).toStrictEqual([
      'FORBIDDEN_LOAD_ON_RED:～',
      'FORBIDDEN_LOAD_ON_RED:\u{1F600}',
    ]);
  });

  it('YELLOW and GREEN never report violations', () => {
    const exercises = [{ name: 'Sentadilla', load_tags: LoadTagSchema.options }];
    for (const status of ['YELLOW', 'GREEN'] as const) {
      expect(workoutViolations({ modality: 'STRENGTH', exercises }, status)).toStrictEqual([]);
      expect(workoutViolations({ modality: 'RESTORATIVE', exercises }, status)).toStrictEqual([]);
    }
  });

  it('reports each loaded exercise once', () => {
    const exercise = { name: 'Burpees', load_tags: ['IMPACT' as const] };
    const violations = workoutViolations({ modality: 'RESTORATIVE', exercises: [exercise, exercise] }, 'RED');
    expect(violations).toStrictEqual(['FORBIDDEN_LOAD_ON_RED:Burpees']);
  });
});
